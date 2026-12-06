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
    private const val ACK_BYTE = 0x06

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

    /** Todos os IPv4 privados do aparelho (Wi-Fi e hotspot: 192.168.x, 10.x, 172.16-31.x). */
    fun getLocalIpAddresses(): List<String> {
        return try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { !it.isLoopback && it.isUp }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress && !it.isLoopbackAddress }
                .mapNotNull { it.hostAddress }
                .distinct()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun getLocalIpAddress(): String? = getLocalIpAddresses().firstOrNull { it.startsWith("192.168.") }
        ?: getLocalIpAddresses().firstOrNull()

    @Suppress("unused")
    private fun getLocalIpAddressLegacy(): String? {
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
            val outcome = Outcome(callback)
            val syncCompleted = object {
                fun get() = outcome.isDone
            }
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
                            if (socket != null) {
                                // Toda conexão recebida é atendida (antes, a 2ª era ignorada sem fechar e o outro
                                // aparelho ficava esperando para sempre quando as conexões se cruzavam)
                                handleSocketExchange(socket.inputStream, socket.outputStream, store, "Bluetooth") { res ->
                                    try { socket.close() } catch (_: Throwable) {}
                                    outcome.report(res)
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
                    outcome.report(
                        mapOf(
                            "success" to false,
                            "message" to "Nenhum celular ou tablet pareado encontrado no Bluetooth. Pareie o celular e o tablet no Bluetooth do Android."
                        )
                    )
                    outcome.finish("")
                    return@thread
                }
                // Descoberta ativa deixa a conexão RFCOMM lenta/instável
                try { adapter.cancelDiscovery() } catch (_: Throwable) {}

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
                                if (clientSocket.isConnected) {
                                    connectedClient = true
                                    handleSocketExchange(clientSocket.inputStream, clientSocket.outputStream, store, "Bluetooth") { res ->
                                        try { clientSocket.close() } catch (_: Throwable) {}
                                        outcome.report(res)
                                    }
                                    if (outcome.isDone) break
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
                if (!syncCompleted.get()) {
                    val startWait = System.currentTimeMillis()
                    while (!syncCompleted.get() && (System.currentTimeMillis() - startWait) < TIMEOUT_MS) {
                        Thread.sleep(500)
                    }
                }
                try { serverSocket1?.close() } catch (_: Throwable) {}
                try { serverSocket2?.close() } catch (_: Throwable) {}
                outcome.finish("Tempo esgotado. Verifique se o outro aparelho também abriu o Amigão e tocou em Sincronizar.")
            } catch (t: Throwable) {
                Log.e(TAG, "Erro geral no Bluetooth Sync: ${t.message}", t)
                try { serverSocket1?.close() } catch (_: Throwable) {}
                try { serverSocket2?.close() } catch (_: Throwable) {}
                outcome.report(mapOf("success" to false, "message" to "Erro ao sincronizar via Bluetooth: ${t.message}"))
                outcome.finish("")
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
            val outcome = Outcome(callback)
            var serverSocket: ServerSocket? = null
            val pool = Executors.newFixedThreadPool(32)

            fun exchange(socket: Socket, remember: Boolean) {
                try { socket.soTimeout = TIMEOUT_MS } catch (_: Throwable) {}
                val remoteIp = socket.inetAddress?.hostAddress
                handleSocketExchange(socket.getInputStream(), socket.getOutputStream(), store, "Wi-Fi") { res ->
                    try { socket.close() } catch (_: Throwable) {}
                    if (res["success"] == true && remember && !remoteIp.isNullOrEmpty()) {
                        // Guarda o IP do outro aparelho para conexões instantâneas nas próximas vezes
                        store.save(store.settings().copy(peerSyncIp = remoteIp))
                    }
                    outcome.report(res)
                }
            }

            try {
                // 1. Servidor: atende TODA conexão recebida (conexões cruzadas não ficam penduradas)
                try {
                    serverSocket = ServerSocket().apply {
                        reuseAddress = true
                        soTimeout = 1000
                        bind(InetSocketAddress(WIFI_SYNC_PORT))
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Falha ao criar ServerSocket Wi-Fi: ${e.message}")
                }
                serverSocket?.let { ss ->
                    thread(name = "WifiServerAccept") {
                        val start = System.currentTimeMillis()
                        while (!outcome.isDone && System.currentTimeMillis() - start < TIMEOUT_MS + 15000) {
                            try {
                                val socket = ss.accept()
                                thread(name = "WifiServerExchange") { exchange(socket, remember = true) }
                            } catch (_: java.net.SocketTimeoutException) {
                            } catch (t: Throwable) {
                                Log.d(TAG, "Wifi accept encerrado: ${t.message}")
                                break
                            }
                        }
                    }
                }

                // 2. Candidatos: IP salvo/informado, hotspot, gateway e a sub-rede /24 INTEIRA (em paralelo)
                val localIps = getLocalIpAddresses()
                val targetIps = linkedSetOf<String>()
                val configuredPeerIp = peerIpHint?.trim()?.takeIf { it.isNotBlank() } ?: store.settings().peerSyncIp
                if (!configuredPeerIp.isNullOrEmpty()) targetIps.add(configuredPeerIp)
                targetIps.add("192.168.43.1")
                getGatewayIp(context)?.let { targetIps.add(it) }
                for (ip in localIps) {
                    val prefix = ip.substringBeforeLast(".") + "."
                    for (i in 1..254) targetIps.add(prefix + i)
                }
                targetIps.removeAll(localIps.toSet())
                Log.i(TAG, "Wi-Fi sync: IPs locais=$localIps, ${targetIps.size} candidatos")

                // 3. Cliente: varre todos os candidatos em paralelo, repetindo até ~15s
                val startClient = System.currentTimeMillis()
                while (!outcome.isDone && System.currentTimeMillis() - startClient < 15000) {
                    val futures = targetIps.map { ip ->
                        pool.submit {
                            if (outcome.isDone) return@submit
                            try {
                                val socket = Socket()
                                socket.connect(InetSocketAddress(ip, WIFI_SYNC_PORT), 350)
                                exchange(socket, remember = true)
                            } catch (_: Throwable) {}
                        }
                    }
                    futures.forEach { f -> try { f.get(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS) } catch (_: Throwable) {} }
                    if (!outcome.isDone) Thread.sleep(800)
                }

                // 4. Sem sucesso como cliente: o outro aparelho ainda pode conectar no servidor
                val startWait = System.currentTimeMillis()
                while (!outcome.isDone && System.currentTimeMillis() - startWait < TIMEOUT_MS) {
                    Thread.sleep(500)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Erro no Wi-Fi Sync: ${t.message}", t)
                outcome.report(mapOf("success" to false, "message" to "Erro na sincronização Wi-Fi: ${t.message}"))
            } finally {
                try { serverSocket?.close() } catch (_: Throwable) {}
                pool.shutdownNow()
                outcome.finish(
                    "Tempo esgotado no Wi-Fi. Os dois aparelhos precisam estar na mesma rede e tocar em 'Sincronizar' " +
                        "quase ao mesmo tempo (ou informe o IP do outro aparelho)."
                )
            }
        }
    }

    /**
     * Troca os históricos. O ENVIO roda numa thread própria enquanto esta lê o histórico remoto:
     * antes os dois lados enviavam tudo antes de ler e, com histórico maior que o buffer da conexão
     * (Bluetooth: poucos KB), ambos travavam escrevendo para sempre.
     */
    private fun handleSocketExchange(
        inputStream: java.io.InputStream,
        outputStream: java.io.OutputStream,
        store: Store,
        methodLabel: String,
        callback: (Map<String, Any?>) -> Unit
    ) {
        try {
            val dis = DataInputStream(java.io.BufferedInputStream(inputStream))
            val dos = DataOutputStream(java.io.BufferedOutputStream(outputStream))

            val localBytes = store.getHistoryRawJson().toByteArray(Charsets.UTF_8)
            val sendError = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
            val sender = thread(name = "SyncSender") {
                try {
                    dos.write(MAGIC_HEADER.toByteArray(Charsets.UTF_8))
                    dos.writeInt(localBytes.size)
                    dos.write(localBytes)
                    dos.flush()
                } catch (t: Throwable) {
                    sendError.set(t)
                }
            }

            // Lê e valida cabeçalho mágico
            val magicBytes = ByteArray(MAGIC_HEADER.length)
            dis.readFully(magicBytes)
            val remoteMagic = String(magicBytes, Charsets.UTF_8)
            if (remoteMagic != MAGIC_HEADER) {
                throw java.io.IOException("Dispositivo remoto não é compatível com o Amigão.")
            }

            // Lê o tamanho remoto com verificação estrita de segurança (máx 5 MB)
            val remoteLength = dis.readInt()
            if (remoteLength <= 0 || remoteLength > MAX_PAYLOAD_BYTES) {
                throw java.io.IOException("Tamanho de dados inválido: $remoteLength bytes")
            }

            val remoteBytes = ByteArray(remoteLength)
            dis.readFully(remoteBytes)
            val remoteJson = String(remoteBytes, Charsets.UTF_8)

            sender.join(TIMEOUT_MS.toLong())
            sendError.get()?.let { throw it }

            // Confirmação final: avisa que recebeu tudo e só fecha depois do aviso do outro lado.
            // Sem isso, quem terminava de ler primeiro fechava a conexão com os dados do outro ainda
            // em trânsito ("bt socket closed" no meio da leitura).
            dos.write(ACK_BYTE)
            dos.flush()
            val peerAck = dis.read()
            if (peerAck != ACK_BYTE) {
                Log.w(TAG, "Confirmação final não recebida do outro aparelho (ack=$peerAck)")
            }

            // Mescla os dois históricos no Store local
            val (newMerged, total) = store.mergeHistoryJson(remoteJson)
            Log.i(TAG, "Sync $methodLabel: enviados ${localBytes.size} bytes, recebidos $remoteLength bytes, $newMerged novos")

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

    /** Resultado único por sincronização: a 1ª troca BEM-SUCEDIDA responde; falhas só se nenhuma der certo. */
    private class Outcome(private val callback: (Map<String, Any?>) -> Unit) {
        private val done = AtomicBoolean(false)
        private val lastFailure = java.util.concurrent.atomic.AtomicReference<Map<String, Any?>?>(null)
        val isDone: Boolean get() = done.get()
        fun report(res: Map<String, Any?>) {
            if (res["success"] == true) {
                if (done.compareAndSet(false, true)) callback(res)
            } else {
                lastFailure.set(res)
            }
        }
        fun finish(timeoutMessage: String) {
            if (done.compareAndSet(false, true)) {
                callback(lastFailure.get() ?: mapOf("success" to false, "message" to timeoutMessage))
            }
        }
    }

    fun getGatewayIpPublic(context: Context): String? = getGatewayIp(context)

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
