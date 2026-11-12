package ai.gcodeflow

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * Ligação PERMANENTE entre os aparelhos (tablet ↔ celular no carro), pela rede local (Wi-Fi / roteador do celular).
 * Cada aparelho mantém um servidor na porta [PORT] enquanto o serviço de acessibilidade estiver ativo.
 *
 * Comandos (1 linha JSON por conexão):
 *  - {"cmd":"hello"}                                       → {"ok":true,"app":"amigao","device":"SM-S711B"}
 *  - {"cmd":"open","action":"navigate"|"map","address":"…"} → abre o GPS padrão (navegação) ou o mapa/Street View
 *
 * A navegação aberta no celular aparece no Android Auto (o Waze/Google Maps do celular é o que roda na multimídia).
 */
object LinkManager {
    private const val TAG = "AmigaoLink"
    const val PORT = 8989
    private const val CONNECT_TIMEOUT_MS = 300
    private const val READ_TIMEOUT_MS = 4000

    @Volatile
    private var server: ServerSocket? = null
    @Volatile
    private var serverThread: Thread? = null
    @Volatile
    private var cachedPeer: String? = null
    private val pool = Executors.newCachedThreadPool()

    // ---------------------------------------------------------------- servidor

    fun start(context: Context) {
        if (serverThread?.isAlive == true) return
        val app = context.applicationContext
        serverThread = Thread({
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(PORT))
                }
                server = ss
                Log.i(TAG, "Servidor de ligação ativo na porta $PORT")
                while (!ss.isClosed) {
                    val socket = try { ss.accept() } catch (_: Exception) { break }
                    pool.execute { handleClient(app, socket) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Servidor de ligação não iniciou: ${e.message}")
            }
        }, "AmigaoLinkServer").apply { isDaemon = true; start() }
    }

    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        server = null
        serverThread = null
    }

    private fun handleClient(context: Context, socket: Socket) {
        socket.use { s ->
            try {
                s.soTimeout = READ_TIMEOUT_MS
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                val writer = PrintWriter(s.getOutputStream().bufferedWriter(Charsets.UTF_8), true)
                val line = reader.readLine() ?: return
                val req = JSONObject(line)
                val resp = JSONObject().put("ok", true).put("app", "amigao").put("device", Build.MODEL)
                when (req.optString("cmd")) {
                    "hello" -> Unit
                    "open" -> {
                        val action = req.optString("action", "navigate")
                        val address = req.optString("address", "")
                        val opened = openLocal(context, action, address)
                        resp.put("ok", opened)
                        Log.i(TAG, "📲 Pedido recebido de ${s.inetAddress?.hostAddress}: $action \"$address\" → ${if (opened) "aberto" else "falhou"}")
                        DiagLog.log("LINK", "recebido $action \"$address\" de ${s.inetAddress?.hostAddress}: ${if (opened) "aberto" else "falhou"}")
                    }
                    else -> resp.put("ok", false).put("error", "comando desconhecido")
                }
                writer.println(resp.toString())
            } catch (e: Exception) {
                Log.w(TAG, "Erro ao atender ligação: ${e.message}")
            }
        }
    }

    // ---------------------------------------------------------------- ações locais

    /**
     * Abre neste aparelho: "navigate" → GPS padrão (Waze/Google Maps) em navegação; "map" → mapa/Street View.
     * Abrir Activity a partir de segundo plano é permitido porque o app tem a permissão de sobreposição.
     */
    fun openLocal(context: Context, action: String, address: String): Boolean {
        if (address.isBlank()) return false
        val enc = Uri.encode(address)
        val gps = Store(context).settings().gpsApp
        val candidates: List<Intent> = if (action == "navigate") {
            if (gps == "waze") {
                listOf(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=$enc&navigate=yes")).setPackage("com.waze"),
                    Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$enc")).setPackage("com.google.android.apps.maps"),
                )
            } else {
                listOf(
                    Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$enc")).setPackage("com.google.android.apps.maps"),
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=$enc&navigate=yes")).setPackage("com.waze"),
                )
            }
        } else {
            listOf(
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$enc")).setPackage("com.google.android.apps.maps"),
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$enc")),
            )
        }
        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(context.packageManager) == null) continue
                context.startActivity(intent)
                return true
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao abrir ${intent.data}: ${e.message}")
            }
        }
        return false
    }

    // ---------------------------------------------------------------- cliente

    data class Result(val success: Boolean, val message: String, val peer: String? = null, val device: String? = null)

    /** Envia ao OUTRO aparelho. Chame fora da main thread (ou use [sendAsync]). */
    fun send(context: Context, action: String, address: String): Result {
        if (address.isBlank()) return Result(false, "Endereço vazio")
        val peer = findPeer(context) ?: return Result(
            false,
            "Outro aparelho não encontrado na rede. Os dois precisam estar no mesmo Wi-Fi (ou o tablet no roteador do celular) com o Amigão ativo.",
        )
        val resp = request(peer, JSONObject().put("cmd", "open").put("action", action).put("address", address))
            ?: return Result(false, "Sem resposta do outro aparelho ($peer)").also { cachedPeer = null }
        val ok = resp.optBoolean("ok", false)
        val device = resp.optString("device", "outro aparelho")
        DiagLog.log("LINK", "enviado $action \"$address\" para $device ($peer): ${if (ok) "ok" else "falhou"}")
        return if (ok) {
            Result(true, if (action == "navigate") "Navegação enviada ao GPS do $device" else "Mapa aberto no $device", peer, device)
        } else {
            Result(false, "O $device não conseguiu abrir o ${if (action == "navigate") "GPS" else "mapa"} (app instalado?)", peer, device)
        }
    }

    fun sendAsync(context: Context, action: String, address: String, callback: (Result) -> Unit) {
        pool.execute { callback(send(context.applicationContext, action, address)) }
    }

    /** Testa a ligação: encontra o outro aparelho e devolve o modelo dele. */
    fun test(context: Context): Result {
        val peer = findPeer(context) ?: return Result(false, "Outro aparelho não encontrado na rede local")
        val resp = request(peer, JSONObject().put("cmd", "hello"))
        return if (resp != null) Result(true, "Ligado ao ${resp.optString("device")} ($peer)", peer, resp.optString("device"))
        else Result(false, "Sem resposta de $peer")
    }

    private fun request(ip: String, req: JSONObject): JSONObject? = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(ip, PORT), 1500)
            s.soTimeout = READ_TIMEOUT_MS
            PrintWriter(s.getOutputStream().bufferedWriter(Charsets.UTF_8), true).println(req.toString())
            val line = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8)).readLine()
            line?.let { JSONObject(it) }?.takeIf { it.optString("app") == "amigao" }
        }
    } catch (_: Exception) {
        null
    }

    private fun isPeer(ip: String): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(ip, PORT), CONNECT_TIMEOUT_MS)
            s.soTimeout = 1500
            PrintWriter(s.getOutputStream().bufferedWriter(Charsets.UTF_8), true).println("""{"cmd":"hello"}""")
            BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8)).readLine()?.contains("\"amigao\"") == true
        }
    } catch (_: Exception) {
        false
    }

    /** IP do outro aparelho: cache → IP salvo na sincronização → gateway (roteador do celular) → varredura /24. */
    private fun findPeer(context: Context): String? {
        val localIps = DeviceSyncManager.getLocalIpAddresses().toSet()
        val store = Store(context)
        val ordered = linkedSetOf<String>()
        cachedPeer?.let { ordered.add(it) }
        store.settings().peerSyncIp?.let { ordered.add(it) }
        DeviceSyncManager.getGatewayIpPublic(context)?.let { ordered.add(it) }
        ordered.removeAll(localIps)
        for (ip in ordered) {
            if (isPeer(ip)) return ip.also { remember(store, it) }
        }
        // Varredura paralela da sub-rede
        val found = AtomicReference<String?>(null)
        val scan = Executors.newFixedThreadPool(32)
        try {
            val tasks = localIps.flatMap { lip ->
                val prefix = lip.substringBeforeLast(".") + "."
                (1..254).map { prefix + it }
            }.filter { it !in localIps && it !in ordered }
            tasks.map { ip ->
                scan.submit { if (found.get() == null && isPeer(ip)) found.compareAndSet(null, ip) }
            }.forEach { f -> try { f.get() } catch (_: Exception) {} }
        } finally {
            scan.shutdownNow()
        }
        return found.get()?.also { remember(store, it) }
    }

    private fun remember(store: Store, ip: String) {
        cachedPeer = ip
        val s = store.settings()
        if (s.peerSyncIp != ip) store.save(s.copy(peerSyncIp = ip))
    }
}
