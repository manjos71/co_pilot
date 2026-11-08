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
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

object DeviceSyncManager {
    private const val TAG = "SmartDriverSync"

    // UUID SerialPort padrão e UUID exclusivo
    private val SMART_DRIVER_UUID: UUID = UUID.fromString("0a7e8f50-4820-4b82-93cb-39871e84df20")
    private val STANDARD_SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private const val MAGIC_HEADER = "SMARTDRV1"
    private const val MAX_PAYLOAD_BYTES = 5 * 1024 * 1024 // 5 MB máx
    private const val WIFI_SYNC_PORT = 8988
    private const val TIMEOUT_MS = 25000

    private val isSyncing = AtomicBoolean(false)

    fun sync(
        context: Context,
        store: Store,
        method: String,
        peerIp: String? = null,
        callback: (Map<String, Any?>) -> Unit
    ) {
        if (!isSyncing.compareAndSet(false, true)) {
            callback(mapOf("success" to false, "message" to "Já existe uma sincronização em andamento."))
            return
        }

        val mode = method.lowercase().trim()
        if (mode == "wifi" || mode == "hotspot") {
            performWifiSync(context, store, peerIp) { res ->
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

    fun getLocalIpAddress(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()
            for (ni in interfaces) {
                if (ni.isLoopback || !ni.isUp) continue
                for (addr in ni.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress
                        if (host != null && host.startsWith("192.168.")) {
                            return host
                        }
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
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
            var serverSocket1: BluetoothServerSocket? = null
            var serverSocket2: BluetoothServerSocket? = null

            try {
                // 1. Inicia escuta como Servidor em background em duas portas (exclusiva e standard SPP)
                try {
                    serverSocket1 = adapter.listenUsingInsecureRfcommWithServiceRecord("SmartDriverSync", SMART_DRIVER_UUID)
                } catch (e: Throwable) {
                    Log.w(TAG, "listenRfcomm UUID1 falhou: ${e.message}")
                }
                try {
                    serverSocket2 = adapter.listenUsingInsecureRfcommWithServiceRecord("SmartDriverSPP", STANDARD_SPP_UUID)
                } catch (e: Throwable) {
                    Log.w(TAG, "listenRfcomm UUID2 falhou: ${e.message}")
                }

                fun startAcceptThread(ss: BluetoothServerSocket?, name: String) {
                    if (ss == null) return
                    thread(name = name) {
                        try {
                            val socket = ss.accept(TIMEOUT_MS)
                            if (socket != null && syncCompleted.compareAndSet(false, true)) {
                                handleSocketExchange(socket.inputStream, socket.outputStream, store, "Bluetooth") { res ->
                                    try { socket.close() } catch (_: Throwable) {}
                                    try { serverSocket1?.close() } catch (_: Throwable) {}
                                    try { serverSocket2?.close() } catch (_: Throwable) {}
                                    callback(res)
                                }
                            }
                        } catch (t: Throwable) {
                            Log.d(TAG, "$name accept encerrado: ${t.message}")
                        }
                    }
                }

                startAcceptThread(serverSocket1, "BTServerAccept1")
                startAcceptThread(serverSocket2, "BTServerAccept2")

                // 2. Filtra aparelhos pareados (bonded) ignorando fones, multimídia veicular e relógios
                val bonded = try {
                    adapter.bondedDevices?.toList() ?: emptyList()
                } catch (_: Throwable) {
                    emptyList<BluetoothDevice>()
                }

                val targetDevices = bonded.filter { device ->
                    val major = device.bluetoothClass?.majorDeviceClass ?: -1
                    val name = (device.name ?: "").lowercase()
                    // Ignora dispositivos claramente de áudio/veicular/wearable
                    major != BluetoothClass.Device.Major.AUDIO_VIDEO &&
                    major != BluetoothClass.Device.Major.WEARABLE &&
                    major != BluetoothClass.Device.Major.PERIPHERAL &&
                    !name.contains("citroen") &&
                    !name.contains("fiat") &&
                    !name.contains("buds") &&
                    !name.contains("fone")
                }.sortedByDescending { dev ->
                    // Prioriza aparelhos com nomes típicos de Celular / Tablet Android
                    val n = (dev.name ?: "").lowercase()
                    if (n.contains("tab") || n.contains("galaxy") || n.contains("s23") || n.contains("motorola") || n.contains("xiaomi")) 1 else 0
                }

                if (targetDevices.isEmpty() && serverSocket1 == null && serverSocket2 == null) {
                    callback(
                        mapOf(
                            "success" to false,
                            "message" to "Nenhum celular ou tablet pareado encontrado no Bluetooth. Pareie o celular e o tablet no Bluetooth do Android."
                        )
                    )
                    return@thread
                }

                // 3. Tenta conexão como cliente em loop por até 15 segundos ou até conectar
                val startClient = System.currentTimeMillis()
                var connectedClient = false

                while (!syncCompleted.get() && (System.currentTimeMillis() - startClient) < 15000) {
                    for (device in targetDevices) {
                        if (syncCompleted.get()) break
                        for (uuid in listOf(SMART_DRIVER_UUID, STANDARD_SPP_UUID)) {
                            if (syncCompleted.get()) break
                            try {
                                Log.d(TAG, "Tentando conectar ao aparelho Bluetooth: ${device.name} (${device.address}) com UUID $uuid")
                                val clientSocket = try {
                                    device.createInsecureRfcommSocketToServiceRecord(uuid)
                                } catch (_: Throwable) {
                                    device.createRfcommSocketToServiceRecord(uuid)
                                }
                                clientSocket.connect()
                                if (clientSocket.isConnected && syncCompleted.compareAndSet(false, true)) {
                                    connectedClient = true
                                    try { serverSocket1?.close() } catch (_: Throwable) {}
                                    try { serverSocket2?.close() } catch (_: Throwable) {}
                                    handleSocketExchange(clientSocket.inputStream, clientSocket.outputStream, store, "Bluetooth") { res ->
                                        try { clientSocket.close() } catch (_: Throwable) {}
                                        callback(res)
                                    }
                                    break
                                }
                            } catch (t: Throwable) {
                                Log.d(TAG, "Tentativa em ${device.name} falhou: ${t.message}")
                            }
                        }
                    }
                    if (connectedClient || syncCompleted.get()) break
                    Thread.sleep(1500)
                }

                // Se o cliente não conectou e o servidor ainda está aguardando, espera até TIMEOUT_MS
                if (!connectedClient && !syncCompleted.get()) {
                    val startWait = System.currentTimeMillis()
                    while (!syncCompleted.get() && (System.currentTimeMillis() - startWait) < TIMEOUT_MS) {
                        Thread.sleep(500)
                    }
                    if (syncCompleted.compareAndSet(false, true)) {
                        try { serverSocket1?.close() } catch (_: Throwable) {}
                        try { serverSocket2?.close() } catch (_: Throwable) {}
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
                    try { serverSocket1?.close() } catch (_: Throwable) {}
                    try { serverSocket2?.close() } catch (_: Throwable) {}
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
        peerIpHint: String?,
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
                                val remoteIp = socket.inetAddress?.hostAddress
                                if (!remoteIp.isNullOrEmpty()) {
                                    // Salva automaticamente o IP do outro aparelho para próximas conexões instantâneas
                                    store.save(store.settings().copy(peerSyncIp = remoteIp))
                                }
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

                // 2. Determina IP local, Gateway e candidatos a conectar
                val localIp = getLocalIpAddress()
                val gatewayIp = getGatewayIp(context)
                val targetIps = linkedSetOf<String>()

                // Dica manual informada pelo usuário ou IP previamente salvo
                val configuredPeerIp = peerIpHint?.trim()?.takeIf { it.isNotBlank() } ?: store.settings().peerSyncIp
                if (!configuredPeerIp.isNullOrEmpty() && configuredPeerIp != localIp) {
                    targetIps.add(configuredPeerIp)
                }

                // Hotspot padrão Android
                if (localIp != "192.168.43.1") {
                    targetIps.add("192.168.43.1")
                }

                // Gateway
                if (!gatewayIp.isNullOrEmpty() && gatewayIp != localIp) {
                    targetIps.add(gatewayIp)
                }

                // Se temos local IP (ex: 192.168.15.3), adiciona também varredura inteligente da sub-rede local
                if (localIp != null && localIp.contains(".")) {
                    val prefix = localIp.substringBeforeLast(".") + "."
                    // Adiciona IPs mais comuns de celulares na rede doméstica/automotiva
                    for (i in 2..20) {
                        val cand = prefix + i
                        if (cand != localIp) targetIps.add(cand)
                    }
                    for (i in 100..115) {
                        val cand = prefix + i
                        if (cand != localIp) targetIps.add(cand)
                    }
                }

                // Tenta conectar como cliente aos candidatos em loop por até 12 segundos
                val startClient = System.currentTimeMillis()
                var connectedClient = false

                val executor = Executors.newFixedThreadPool(8)
                while (!syncCompleted.get() && (System.currentTimeMillis() - startClient) < 12000) {
                    for (ip in targetIps) {
                        if (syncCompleted.get()) break
                        try {
                            val socket = Socket()
                            socket.connect(InetSocketAddress(ip, WIFI_SYNC_PORT), 400)
                            if (socket.isConnected && syncCompleted.compareAndSet(false, true)) {
                                connectedClient = true
                                // Salva IP com sucesso
                                store.save(store.settings().copy(peerSyncIp = ip))
                                try { serverSocket?.close() } catch (_: Throwable) {}
                                handleSocketExchange(socket.getInputStream(), socket.getOutputStream(), store, "Wi-Fi") { res ->
                                    try { socket.close() } catch (_: Throwable) {}
                                    callback(res)
                                }
                                break
                            }
                        } catch (_: Throwable) {}
                    }
                    if (connectedClient || syncCompleted.get()) break
                    Thread.sleep(1000)
                }
                executor.shutdown()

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
                                "message" to "Tempo esgotado no Wi-Fi. Certifique-se de que ambos aparelhos tocaram em 'Sincronizar' ou informe o IP do outro aparelho."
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
