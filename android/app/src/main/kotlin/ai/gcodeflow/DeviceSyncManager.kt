package ai.gcodeflow

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

object DeviceSyncManager {
    private const val TAG = "SmartDriverSync"

    // UUID exclusivo do Smart Driver (evita interceptar fones Buds, som do carro, relógios, etc.)
    private val SMART_DRIVER_UUID: UUID = UUID.fromString("0a7e8f50-4820-4b82-93cb-39871e84df20")
    private const val MAGIC_HEADER = "SMARTDRV1"
    private const val MAX_PAYLOAD_BYTES = 5 * 1024 * 1024 // 5 MB máx (permite > 5.000 corridas com folga)
    private const val WIFI_SYNC_PORT = 8988
    private const val TIMEOUT_MS = 25000

    private val isSyncing = AtomicBoolean(false)

    fun sync(
        context: Context,
        store: Store,
        method: String,
        callback: (Map<String, Any?>) -> Unit
    ) {
        if (!isSyncing.compareAndSet(false, true)) {
            callback(mapOf("success" to false, "message" to "Já existe uma sincronização em andamento."))
            return
        }

        val mode = method.lowercase().trim()
        if (mode == "wifi" || mode == "hotspot") {
            performWifiSync(context, store) { res ->
                isSyncing.set(false)
                callback(res)
            }
        } else {
            performBluetoothSync(context, store) { res ->
                isSyncing.set(false)
                callback(res)
            }
        }
    }

    private fun performBluetoothSync(
        context: Context,
        store: Store,
        callback: (Map<String, Any?>) -> Unit
    ) {
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter ?: BluetoothAdapter.getDefaultAdapter()

        if (adapter == null || !adapter.isEnabled) {
            callback(
                mapOf(
                    "success" to false,
                    "message" to "Bluetooth desligado ou indisponível. Ligue o Bluetooth no celular e tablet."
                )
            )
            return
        }

        thread(name = "BTSyncThread") {
            val syncCompleted = AtomicBoolean(false)
            var serverSocket: BluetoothServerSocket? = null

            try {
                // 1. Inicia escuta como Servidor em background
                try {
                    serverSocket = adapter.listenUsingInsecureRfcommWithServiceRecord("SmartDriverSync", SMART_DRIVER_UUID)
                } catch (_: Throwable) {
                    try {
                        serverSocket = adapter.listenUsingRfcommWithServiceRecord("SmartDriverSync", SMART_DRIVER_UUID)
                    } catch (e: Throwable) {
                        Log.w(TAG, "listenRfcomm falhou: ${e.message}")
                    }
                }

                if (serverSocket != null) {
                    val ss = serverSocket
                    thread(name = "BTServerAccept") {
                        try {
                            val socket = ss.accept(TIMEOUT_MS)
                            if (socket != null && syncCompleted.compareAndSet(false, true)) {
                                handleSocketExchange(socket.inputStream, socket.outputStream, store, "Bluetooth") { res ->
                                    try { socket.close() } catch (_: Throwable) {}
                                    try { ss.close() } catch (_: Throwable) {}
                                    callback(res)
                                }
                            }
                        } catch (t: Throwable) {
                            Log.d(TAG, "Server socket accept encerrado: ${t.message}")
                        }
                    }
                }

                // 2. Filtra aparelhos pareados (bonded) ignorando fones de ouvido, multimídia veicular e relógios
                val bonded = try {
                    adapter.bondedDevices?.toList() ?: emptyList()
                } catch (_: Throwable) {
                    emptyList<BluetoothDevice>()
                }

                val targetDevices = bonded.filter { device ->
                    val major = device.bluetoothClass?.majorDeviceClass ?: -1
                    major != BluetoothClass.Device.Major.AUDIO_VIDEO &&
                    major != BluetoothClass.Device.Major.WEARABLE &&
                    major != BluetoothClass.Device.Major.PERIPHERAL
                }

                if (targetDevices.isEmpty() && serverSocket == null) {
                    callback(
                        mapOf(
                            "success" to false,
                            "message" to "Nenhum celular ou tablet pareado encontrado no Bluetooth. Pareie o celular e o tablet no Bluetooth do Android."
                        )
                    )
                    return@thread
                }

                var connectedClient = false
                for (device in targetDevices) {
                    if (syncCompleted.get()) break
                    try {
                        Log.d(TAG, "Tentando conectar ao aparelho Smart Driver: ${device.name} (${device.address})")
                        val clientSocket = try {
                            device.createInsecureRfcommSocketToServiceRecord(SMART_DRIVER_UUID)
                        } catch (_: Throwable) {
                            device.createRfcommSocketToServiceRecord(SMART_DRIVER_UUID)
                        }
                        clientSocket.connect()
                        if (clientSocket.isConnected && syncCompleted.compareAndSet(false, true)) {
                            connectedClient = true
                            try { serverSocket?.close() } catch (_: Throwable) {}
                            handleSocketExchange(clientSocket.inputStream, clientSocket.outputStream, store, "Bluetooth") { res ->
                                try { clientSocket.close() } catch (_: Throwable) {}
                                callback(res)
                            }
                            break
                        }
                    } catch (t: Throwable) {
                        Log.d(TAG, "Tentativa de conexão cliente em ${device.name} falhou: ${t.message}")
                    }
                }

                // Se o cliente não conectou e o servidor ainda está aguardando, espera até TIMEOUT_MS
                if (!connectedClient && !syncCompleted.get()) {
                    val startWait = System.currentTimeMillis()
                    while (!syncCompleted.get() && (System.currentTimeMillis() - startWait) < TIMEOUT_MS) {
                        Thread.sleep(500)
                    }
                    if (syncCompleted.compareAndSet(false, true)) {
                        try { serverSocket?.close() } catch (_: Throwable) {}
                        callback(
                            mapOf(
                                "success" to false,
                                "message" to "Tempo esgotado. Verifique se o outro aparelho também abriu o Smart Driver e tocou em Sincronizar."
                            )
                        )
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Erro geral no Bluetooth Sync: ${t.message}", t)
                if (syncCompleted.compareAndSet(false, true)) {
                    try { serverSocket?.close() } catch (_: Throwable) {}
                    callback(
                        mapOf(
                            "success" to false,
                            "message" to "Erro ao sincronizar via Bluetooth: ${t.message}"
                        )
                    )
                }
            }
        }
    }

    private fun performWifiSync(
        context: Context,
        store: Store,
        callback: (Map<String, Any?>) -> Unit
    ) {
        thread(name = "WifiSyncThread") {
            val syncCompleted = AtomicBoolean(false)
            var serverSocket: ServerSocket? = null

            try {
                // 1. Inicia ServerSocket na porta 8988
                try {
                    serverSocket = ServerSocket(WIFI_SYNC_PORT).apply { soTimeout = TIMEOUT_MS }
                } catch (e: Throwable) {
                    Log.w(TAG, "Falha ao criar ServerSocket Wi-Fi: ${e.message}")
                }

                if (serverSocket != null) {
                    val ss = serverSocket
                    thread(name = "WifiServerAccept") {
                        try {
                            val socket = ss.accept()
                            if (socket != null && syncCompleted.compareAndSet(false, true)) {
                                handleSocketExchange(socket.getInputStream(), socket.getOutputStream(), store, "Wi-Fi") { res ->
                                    try { socket.close() } catch (_: Throwable) {}
                                    try { ss.close() } catch (_: Throwable) {}
                                    callback(res)
                                }
                            }
                        } catch (t: Throwable) {
                            Log.d(TAG, "Wifi accept encerrado: ${t.message}")
                        }
                    }
                }

                // 2. Concomitantemente, tenta conectar como Cliente ao Gateway do Hotspot ou IP local
                val gatewayIp = getGatewayIp(context)
                val targetIps = mutableListOf<String>()
                if (!gatewayIp.isNullOrEmpty()) targetIps.add(gatewayIp)
                if (!targetIps.contains("192.168.43.1")) targetIps.add("192.168.43.1") // IP padrão Hotspot Android

                var connectedClient = false
                for (ip in targetIps) {
                    if (syncCompleted.get()) break
                    try {
                        Log.d(TAG, "Tentando conectar cliente Wi-Fi no IP $ip:$WIFI_SYNC_PORT")
                        val socket = Socket()
                        socket.connect(InetSocketAddress(ip, WIFI_SYNC_PORT), 3000)
                        if (socket.isConnected && syncCompleted.compareAndSet(false, true)) {
                            connectedClient = true
                            try { serverSocket?.close() } catch (_: Throwable) {}
                            handleSocketExchange(socket.getInputStream(), socket.getOutputStream(), store, "Wi-Fi") { res ->
                                try { socket.close() } catch (_: Throwable) {}
                                callback(res)
                            }
                            break
                        }
                    } catch (t: Throwable) {
                        Log.d(TAG, "Falha ao conectar no IP $ip: ${t.message}")
                    }
                }

                // Aguarda o servidor caso a conexão de cliente não tenha encontrado
                if (!connectedClient && !syncCompleted.get()) {
                    val startWait = System.currentTimeMillis()
                    while (!syncCompleted.get() && (System.currentTimeMillis() - startWait) < TIMEOUT_MS) {
                        Thread.sleep(500)
                    }
                    if (syncCompleted.compareAndSet(false, true)) {
                        try { serverSocket?.close() } catch (_: Throwable) {}
                        callback(
                            mapOf(
                                "success" to false,
                                "message" to "Tempo esgotado no Wi-Fi. Verifique se ambos estão na mesma rede ou com Roteador ligado."
                            )
                        )
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Erro no Wi-Fi Sync: ${t.message}", t)
                if (syncCompleted.compareAndSet(false, true)) {
                    try { serverSocket?.close() } catch (_: Throwable) {}
                    callback(
                        mapOf(
                            "success" to false,
                            "message" to "Erro na sincronização Wi-Fi: ${t.message}"
                        )
                    )
                }
            }
        }
    }

    private fun handleSocketExchange(
        inputStream: java.io.InputStream,
        outputStream: java.io.OutputStream,
        store: Store,
        methodLabel: String,
        callback: (Map<String, Any?>) -> Unit
    ) {
        try {
            val dis = DataInputStream(inputStream)
            val dos = DataOutputStream(outputStream)

            // Envia cabeçalho mágico + tamanho + JSON local de histórico
            val localJson = store.getHistoryRawJson()
            val localBytes = localJson.toByteArray(Charsets.UTF_8)
            dos.write(MAGIC_HEADER.toByteArray(Charsets.UTF_8))
            dos.writeInt(localBytes.size)
            dos.write(localBytes)
            dos.flush()

            // Lê e valida cabeçalho mágico
            val magicBytes = ByteArray(MAGIC_HEADER.length)
            dis.readFully(magicBytes)
            val remoteMagic = String(magicBytes, Charsets.UTF_8)
            if (remoteMagic != MAGIC_HEADER) {
                throw java.io.IOException("Dispositivo remoto não é compatível com o Smart Driver.")
            }

            // Lê o tamanho remoto com verificação estrita de segurança (máx 5 MB)
            val remoteLength = dis.readInt()
            if (remoteLength <= 0 || remoteLength > MAX_PAYLOAD_BYTES) {
                throw java.io.IOException("Tamanho de dados inválido: $remoteLength bytes")
            }

            val remoteBytes = ByteArray(remoteLength)
            dis.readFully(remoteBytes)
            val remoteJson = String(remoteBytes, Charsets.UTF_8)

            // Mescla os dois históricos no Store local
            val (newMerged, total) = store.mergeHistoryJson(remoteJson)

            val msg = if (newMerged > 0) {
                "Sincronização via $methodLabel concluída! $newMerged novas corridas mescladas (Total: $total)."
            } else {
                "Sincronização via $methodLabel concluída! Histórico já estava atualizado (Total: $total)."
            }

            callback(
                mapOf(
                    "success" to true,
                    "merged" to newMerged,
                    "total" to total,
                    "message" to msg
                )
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Falha na troca de dados do socket: ${t.message}", t)
            callback(
                mapOf(
                    "success" to false,
                    "message" to "Erro durante a sincronização: ${t.message ?: "Conexão interrompida"}"
                )
            )
        }
    }

    private fun getGatewayIp(context: Context): String? {
        return try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val dhcp = wifi?.dhcpInfo
            if (dhcp != null && dhcp.gateway != 0) {
                val ip = dhcp.gateway
                "%d.%d.%d.%d".format(
                    ip and 0xFF,
                    ip shr 8 and 0xFF,
                    ip shr 16 and 0xFF,
                    ip shr 24 and 0xFF
                )
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}
