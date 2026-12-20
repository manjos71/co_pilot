package ai.gcodeflow

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Ligação PERMANENTE entre os aparelhos (tablet ↔ celular no carro). Dois caminhos para o MESMO protocolo:
 *  - Wi-Fi / rede local: servidor TCP na porta [PORT] (rápido; exige os dois na mesma rede)
 *  - Bluetooth: servidor RFCOMM com UUID próprio (funciona sem Wi-Fi, só com os aparelhos pareados)
 * Cada aparelho mantém os dois servidores enquanto o serviço de acessibilidade estiver ativo.
 *
 * Comandos (1 linha JSON por conexão):
 *  - {"cmd":"hello"}                                        → {"ok":true,"app":"amigao","device":"SM-S711B"}
 *  - {"cmd":"open","action":"navigate"|"map","address":"…"} → abre o GPS padrão (navegação) ou o mapa/Street View
 *  - {"cmd":"nav","source":"Uber","lat":…,"lng":…,"query":"…"} → navegação pedida pelo app da corrida ([NavRelay])
 *
 * A navegação aberta no celular aparece no Android Auto (o Waze/Google Maps do celular é o que roda na multimídia).
 */
object LinkManager {
    private const val TAG = "AmigaoLink"
    const val PORT = 8989
    private const val CONNECT_TIMEOUT_MS = 300
    private const val READ_TIMEOUT_MS = 4000
    private const val BT_TOTAL_TIMEOUT_MS = 9000L

    /** UUID exclusivo da ligação (diferente do UUID da sincronização de histórico). */
    private val LINK_UUID: UUID = UUID.fromString("5b0f6d3a-7c1e-4d52-9a3b-1e8c4f2a9d70")

    const val TRANSPORT_AUTO = "auto"
    const val TRANSPORT_WIFI = "wifi"
    const val TRANSPORT_BLUETOOTH = "bluetooth"

    @Volatile private var server: ServerSocket? = null
    @Volatile private var serverThread: Thread? = null
    @Volatile private var btServer: BluetoothServerSocket? = null
    @Volatile private var btThread: Thread? = null
    @Volatile private var keeper: Thread? = null
    @Volatile private var running = false
    @Volatile private var cachedPeer: String? = null
    @Volatile private var cachedBtAddress: String? = null
    /** Último caminho que funcionou: tentado primeiro no modo automático. */
    @Volatile private var lastTransport: String = TRANSPORT_WIFI

    private val pool = Executors.newCachedThreadPool()
    private val closer = Executors.newSingleThreadScheduledExecutor()

    // ---------------------------------------------------------------- servidores

    /**
     * Inicia a ligação. Um vigia reinicia os servidores se caírem e liga o do Bluetooth assim que o Bluetooth/a
     * permissão ficarem disponíveis (o motorista pode ligar o Bluetooth depois de abrir o app).
     */
    fun start(context: Context) {
        running = true
        val app = context.applicationContext
        startWifiServer(app)
        startBluetoothServer(app)
        if (keeper?.isAlive == true) return
        keeper = Thread({
            while (running) {
                try { Thread.sleep(30_000L) } catch (_: InterruptedException) { break }
                if (serverThread?.isAlive != true) startWifiServer(app)
                if (btThread?.isAlive != true) startBluetoothServer(app)
            }
        }, "AmigaoLinkKeeper").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        try { server?.close() } catch (_: Exception) {}
        try { btServer?.close() } catch (_: Exception) {}
        server = null
        btServer = null
        serverThread = null
        btThread = null
        keeper?.interrupt()
        keeper = null
    }

    private fun startWifiServer(app: Context) {
        if (serverThread?.isAlive == true) return
        serverThread = Thread({
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(PORT))
                }
                server = ss
                Log.i(TAG, "Servidor Wi-Fi da ligação ativo na porta $PORT")
                while (!ss.isClosed) {
                    val socket = try { ss.accept() } catch (_: Exception) { break }
                    pool.execute {
                        socket.use { s ->
                            // Histórico inteiro pode levar alguns segundos para chegar
                            s.soTimeout = 30_000
                            handleStreams(app, s.getInputStream(), s.getOutputStream(), "Wi-Fi ${s.inetAddress?.hostAddress}")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Servidor Wi-Fi da ligação não iniciou: ${e.message}")
            }
        }, "AmigaoLinkWifi").apply { isDaemon = true; start() }
    }

    private fun startBluetoothServer(app: Context) {
        if (btThread?.isAlive == true) return
        if (!btReady(app)) return
        val adapter = btAdapter(app) ?: return
        btThread = Thread({
            try {
                val ss = adapter.listenUsingInsecureRfcommWithServiceRecord("AmigaoLink", LINK_UUID)
                btServer = ss
                Log.i(TAG, "Servidor Bluetooth da ligação ativo")
                while (running) {
                    val socket = try { ss.accept() } catch (_: Exception) { break }
                    pool.execute { handleBluetoothClient(app, socket) }
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Sem permissão de Bluetooth para a ligação: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "Servidor Bluetooth da ligação não iniciou: ${e.message}")
            } finally {
                try { btServer?.close() } catch (_: Exception) {}
                btServer = null
            }
        }, "AmigaoLinkBluetooth").apply { isDaemon = true; start() }
    }

    private fun handleBluetoothClient(context: Context, socket: BluetoothSocket) {
        // BluetoothSocket não tem timeout de leitura: fecha à força se travar. 60 s: a sincronização manda o histórico
        // inteiro nos dois sentidos pelo Bluetooth (com 10 s a conexão era derrubada no meio)
        val killer = closer.schedule({ try { socket.close() } catch (_: Exception) {} }, 60, TimeUnit.SECONDS)
        try {
            val who = try { "Bluetooth ${socket.remoteDevice?.name ?: socket.remoteDevice?.address}" } catch (_: SecurityException) { "Bluetooth" }
            handleStreams(context, socket.inputStream, socket.outputStream, who)
        } finally {
            killer.cancel(false)
            try { socket.close() } catch (_: Exception) {}
        }
    }

    /** Atende UM pedido (1 linha JSON) e responde (1 linha JSON) — igual nos dois caminhos. */
    private fun handleStreams(context: Context, input: InputStream, output: OutputStream, who: String) {
        try {
            val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
            val writer = PrintWriter(output.bufferedWriter(Charsets.UTF_8), true)
            val line = reader.readLine() ?: return
            val req = JSONObject(line)
            val resp = JSONObject().put("ok", true).put("app", "amigao").put("device", Build.MODEL)
            when (req.optString("cmd")) {
                "hello" -> Unit
                "ride", "ride_cancel" -> RideRelay.handlePeerCommand(context, req)
                "nav" -> resp.put("ok", NavRelay.handlePeer(context, req, who))
                "history_sync" -> {
                    // Sincronização iniciada pelo OUTRO aparelho: mescla o histórico dele e devolve o nosso (já
                    // mesclado), então basta apertar o botão em um aparelho só
                    val st = Store(context)
                    // Ganhos guardados lá (histórico limpo): antes das exclusões, para o mês daqui continuar certo
                    st.mergeEarningsArchive(req.optJSONArray("archive"))
                    st.applyDeleted(req.optString("deleted", "{}"))
                    val (n, total) = st.mergeHistoryJson(req.optString("history", "[]"))
                    // "Sincronizar tudo": configurações (a mais recente vence) e prompts salvos (somados)
                    val gotSettings = req.optJSONObject("shared")?.let { st.applySharedSettings(it, req.optLong("sharedAt", 0L)) } ?: false
                    val gotPrompts = req.optJSONArray("prompts")?.let { st.mergePrompts(it) } ?: 0
                    resp.put("history", st.getHistoryRawJson()).put("deleted", st.deletedJson()).put("merged", n).put("total", total)
                        .put("archive", st.earningsArchiveSince(0L))
                        .put("shared", st.sharedSettingsJson()).put("sharedAt", st.sharedSettingsAt())
                        .put("prompts", st.savedPromptsJson()).put("settingsUpdated", gotSettings).put("promptsAdded", gotPrompts)
                    HistoryPush.peerSeen(context)
                    DiagLog.log("SYNC", "histórico recebido de $who: $n novo(s), total $total" +
                        "${if (gotSettings) "; configurações atualizadas" else ""}${if (gotPrompts > 0) "; $gotPrompts prompt(s)" else ""}")
                }
                "history_push" -> {
                    // Tempo real: o outro aparelho mandou só os cards que mudaram lá. Mescla (vale a edição mais
                    // recente) e devolve a versão final deles, para os dois ficarem iguais
                    val st = Store(context)
                    val deleted = req.optJSONObject("deleted") ?: JSONObject()
                    st.mergeEarningsArchive(req.optJSONArray("archive"))
                    if (deleted.length() > 0) st.applyDeleted(deleted.toString())
                    val cards = req.optJSONArray("cards") ?: JSONArray()
                    var n = 0
                    if (cards.length() > 0) n = st.mergeHistoryJson(cards.toString()).first
                    val times = HashSet<Long>()
                    for (i in 0 until cards.length()) cards.optJSONObject(i)?.optLong("time")?.let { times.add(it) }
                    resp.put("cards", st.historyCards(times)).put("merged", n)
                    DiagLog.log("SYNC", "tempo real: ${cards.length()} card(s) recebido(s) de $who ($n novo(s))" +
                        if (deleted.length() > 0) ", ${deleted.length()} exclusão(ões)" else "")
                    HistoryPush.peerSeen(context)
                }
                "indrive_wallet" -> {
                    // Recarga ou saldo informado no outro aparelho: soma aqui na hora
                    val changed = req.optJSONObject("wallet")?.let { Store(context).mergeInDriveWallet(it) } ?: false
                    resp.put("ok", true)
                    DiagLog.log("SYNC", "carteira inDrive recebida de $who${if (changed) "" else " (já igual)"}")
                }
                "odometer_log" -> {
                    val changed = req.optJSONArray("log")?.let { Store(context).mergeOdometerLog(it) } ?: false
                    resp.put("ok", true)
                    DiagLog.log("SYNC", "odômetro recebido de $who${if (changed) "" else " (já igual)"}")
                }
                "fuel_log" -> {
                    val changed = req.optJSONArray("log")?.let { Store(context).mergeFuelLog(it) } ?: false
                    resp.put("ok", true)
                    DiagLog.log("SYNC", "abastecimentos recebidos de $who${if (changed) "" else " (já iguais)"}")
                }
                "campaign_99", "indrive_campaign", "uber_missions" -> {
                    val st = Store(context)
                    val changed = req.optJSONObject("campaign")?.let {
                        when (req.optString("cmd")) {
                            "campaign_99" -> st.mergeCampaign99(it)
                            "uber_missions" -> st.mergeUberMissions(it)
                            else -> st.mergeInDriveCampaign(it)
                        }
                    } ?: false
                    resp.put("ok", true)
                    DiagLog.log("SYNC", "campanha (${req.optString("cmd")}) recebida de $who${if (changed) "" else " (já igual)"}")
                }
                // Hora de chegada da navegação do outro aparelho (corrida em andamento no Início): só na memória
                "nav_eta" -> NavEta.applyPeer(req.optJSONObject("eta"))
                "shared_settings" -> {
                    // Modo de trabalho trocado no outro aparelho: vale aqui na hora
                    val changed = req.optJSONObject("shared")?.let { Store(context).applySharedSettings(it, req.optLong("sharedAt", 0L)) } ?: false
                    DiagLog.log("SYNC", "modo de trabalho recebido de $who: ${req.optJSONObject("shared")}${if (changed) "" else " (já igual)"}")
                }
                "open" -> {
                    val action = req.optString("action", "navigate")
                    val address = req.optString("address", "")
                    val opened = openAction(context, action, address, windowFor(context, action))
                    resp.put("ok", opened)
                    Log.i(TAG, "📲 Pedido recebido de $who: $action \"$address\" → ${if (opened) "aberto" else "falhou"}")
                    DiagLog.log("LINK", "recebido $action \"$address\" de $who: ${if (opened) "aberto" else "falhou"}")
                }
                else -> resp.put("ok", false).put("error", "comando desconhecido")
            }
            writer.println(resp.toString())
            // Pedido com confirmação (sincronização): só fecha depois que o outro aparelho disser que recebeu tudo.
            // Fechar logo após escrever descartava a resposta ainda em trânsito no Bluetooth (o histórico do tablet
            // não chegava ao celular em 18/11).
            if (req.optBoolean("ack", false)) {
                try { reader.readLine() } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            Log.w(TAG, "Erro ao atender ligação ($who): ${e.message}")
        }
    }

    // ---------------------------------------------------------------- ações locais

    /**
     * Abre neste aparelho: "navigate" → GPS padrão (Waze/Google Maps) em navegação; "map" → mapa/Street View.
     * Abrir Activity a partir de segundo plano é permitido porque o app tem a permissão de sobreposição.
     */
    fun openLocal(context: Context, action: String, address: String, window: String? = null): Boolean {
        val a = if (action == "map") mapAction(context) else action
        return openAction(context, a, address, window ?: windowFor(context, a))
    }

    /**
     * Janela onde abrir: com aparelhos pareados, Street View/Rota abrem em tela cheia no celular e em pop-up no
     * tablet; o GPS (e tudo no modo "Só este aparelho") segue a janela escolhida em Configurações.
     */
    fun windowFor(context: Context, action: String): String {
        val s = Store(context).settings()
        if (action == "navigate" || s.workMode == DeviceRole.SOLO) return s.gpsWindow
        return if (isTablet(context)) "popup" else "full"
    }

    /**
     * GPS/Street View em janela (Configurações): "popup" = janela livre da Samsung no lado direito; "split" = metade
     * da tela ao lado do que estiver aberto. Sem suporte do aparelho, o Android abre em tela cheia.
     */
    private fun windowOptions(context: Context, intent: Intent, window: String): android.os.Bundle? {
        if (window != "popup" && window != "split") return null
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val land = w >= h
        val bounds = when {
            window == "split" && land -> Rect(w / 2, 0, w, h)
            window == "split" -> Rect(0, h / 2, w, h)
            land -> Rect((w * 0.42).toInt(), (h * 0.07).toInt(), (w * 0.98).toInt(), (h * 0.95).toInt())
            else -> Rect((w * 0.03).toInt(), (h * 0.40).toInt(), (w * 0.97).toInt(), (h * 0.96).toInt())
        }
        if (window == "split") intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        return ActivityOptions.makeBasic().setLaunchBounds(bounds).toBundle()
    }

    /** Tablet = menor lado da tela ≥ 600dp (configuração do app, não da janela em tela dividida). */
    fun isTablet(context: Context): Boolean =
        context.applicationContext.resources.configuration.smallestScreenWidthDp >= 600

    /**
     * Botão de mapa: decide ONDE abrir pelo modo de trabalho ([DeviceRole.Role.mapsToPeer]); se o outro aparelho
     * não responder, abre aqui.
     * Chame fora da main thread.
     */
    fun openMap(context: Context, address: String): Result {
        if (address.isBlank()) return Result(false, "Endereço vazio")
        val s = Store(context).settings()
        // Modo de trabalho: abre no outro aparelho quando o papel deste manda para lá; sem resposta, abre aqui
        if (DeviceRole.of(s.workMode, isTablet(context)).mapsToPeer) {
            val r = send(context, "map", address)
            if (r.success) return r
            DiagLog.log("LINK", "mapa: outro aparelho não respondeu, abrindo neste")
            val ok = openLocal(context, "map", address)
            return Result(ok, if (ok) "Outro aparelho não encontrado: aberto neste" else "Não foi possível abrir o mapa")
        }
        val ok = openLocal(context, "map", address)
        return Result(ok, if (ok) "" else "Não foi possível abrir o mapa")
    }

    /** Ação dos botões de mapa conforme as Settings DESTE aparelho (quem pede decide): "streetview" ou "route". */
    fun mapAction(context: Context): String = if (Store(context).settings().mapMode == "route") "route" else "streetview"

    /** Endereço → coordenadas (o Street View só abre por coordenada). Espera no máximo 3 s. */
    private fun geocode(context: Context, address: String): Pair<Double, Double>? {
        var out: Pair<Double, Double>? = null
        val t = Thread {
            try {
                @Suppress("DEPRECATION")
                val r = android.location.Geocoder(context, java.util.Locale("pt", "BR")).getFromLocationName(address, 1)
                r?.firstOrNull()?.let { out = it.latitude to it.longitude }
            } catch (e: Exception) {
                Log.w(TAG, "Geocodificação falhou: ${e.message}")
            }
        }
        t.start()
        try { t.join(3000) } catch (_: InterruptedException) {}
        return out
    }

    /** GPS padrão navegando até a coordenada exata (pedido do app da corrida no outro aparelho). */
    fun openCoords(context: Context, lat: Double, lng: Double): Boolean {
        val ll = "$lat,$lng"
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$ll")).setPackage("com.google.android.apps.maps")
        val waze = Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?ll=$ll&navigate=yes")).setPackage("com.waze")
        val candidates = if (Store(context).settings().gpsApp == "waze") listOf(waze, maps) else listOf(maps, waze)
        return startFirst(context, "navigate", candidates, windowFor(context, "navigate"))
    }

    private fun openAction(context: Context, action: String, address: String, window: String = "full"): Boolean {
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
        } else if (action == "route") {
            // Trajeto até o endereço (prévia, sem iniciar a navegação); sem Google Maps, o mapa do endereço
            listOf(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$enc&travelmode=driving"))
                    .setPackage("com.google.android.apps.maps"),
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$enc")),
            )
        } else {
            val mapOnly = listOf(
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$enc")).setPackage("com.google.android.apps.maps"),
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$enc")),
            )
            // Street View de verdade (imagem da rua); sem coordenada ou sem Google Maps, cai no mapa do endereço
            val ll = if (action == "streetview") geocode(context, address) else null
            if (ll != null) {
                listOf(
                    Intent(Intent.ACTION_VIEW, Uri.parse("google.streetview:cbll=${ll.first},${ll.second}"))
                        .setPackage("com.google.android.apps.maps"),
                ) + mapOnly
            } else mapOnly
        }
        return startFirst(context, action, candidates, window)
    }

    private fun startFirst(context: Context, action: String, candidates: List<Intent>, window: String): Boolean {
        // Abre direto e trata a falha. NÃO usa resolveActivity: no Android 11+ ele não enxerga outros apps sem
        // <queries> no manifesto e dizia "nenhum app" com o Google Maps instalado ("não foi possível abrir o mapa").
        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val opts = windowOptions(context, intent, window)
                context.startActivity(intent, opts)
                if (opts != null) DiagLog.log("GPS-JANELA", "$action aberto em ${if (window == "popup") "janela pop-up" else "tela dividida"} (${intent.`package` ?: "app padrão"})")
                return true
            } catch (e: android.content.ActivityNotFoundException) {
                Log.w(TAG, "App não instalado para ${intent.data} (${intent.`package`})")
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao abrir ${intent.data}: ${e.message}")
            }
        }
        return false
    }

    // ---------------------------------------------------------------- cliente

    data class Result(
        val success: Boolean,
        val message: String,
        val peer: String? = null,
        val device: String? = null,
        /** "Wi-Fi" ou "Bluetooth": por onde a ligação respondeu. */
        val via: String? = null,
    )

    private class Reply(val json: JSONObject, val via: String, val peer: String?)

    /** Caminhos a tentar, na ordem, conforme a preferência (Automático / Wi-Fi / Bluetooth). */
    private fun transportsFor(preference: String): List<String> = when (preference) {
        TRANSPORT_WIFI -> listOf(TRANSPORT_WIFI)
        TRANSPORT_BLUETOOTH -> listOf(TRANSPORT_BLUETOOTH)
        else -> if (lastTransport == TRANSPORT_BLUETOOTH) listOf(TRANSPORT_BLUETOOTH, TRANSPORT_WIFI)
        else listOf(TRANSPORT_WIFI, TRANSPORT_BLUETOOTH)
    }

    /** Envia o pedido ao OUTRO aparelho pelo primeiro caminho que responder. */
    private fun requestPeer(context: Context, req: JSONObject, preference: String, timeoutMs: Int = READ_TIMEOUT_MS): Reply? {
        for (t in transportsFor(preference)) {
            val reply = if (t == TRANSPORT_WIFI) requestWifi(context, req, timeoutMs) else requestBluetooth(context, req, timeoutMs)
            if (reply != null) {
                lastTransport = t
                return reply
            }
        }
        return null
    }

    /** Envia ao OUTRO aparelho. Chame fora da main thread (ou use [sendAsync]). */
    fun send(context: Context, action: String, address: String, transport: String? = null): Result {
        if (address.isBlank()) return Result(false, "Endereço vazio")
        @Suppress("NAME_SHADOWING")
        val action = if (action == "map") mapAction(context) else action
        val pref = transport ?: Store(context).settings().linkTransport
        val reply = requestPeer(context, JSONObject().put("cmd", "open").put("action", action).put("address", address), pref)
            ?: return Result(false, notFoundMessage(pref))
        val ok = reply.json.optBoolean("ok", false)
        val device = reply.json.optString("device", "outro aparelho")
        DiagLog.log("LINK", "enviado $action \"$address\" para $device via ${reply.via}: ${if (ok) "ok" else "falhou"}")
        return if (ok) {
            Result(true, when (action) {
                "navigate" -> "Navegação enviada ao GPS do $device (${reply.via})"
                "streetview" -> "Street View aberto no $device (${reply.via})"
                "route" -> "Rota aberta no $device (${reply.via})"
                else -> "Mapa aberto no $device (${reply.via})"
            }, reply.peer, device, reply.via)
        } else {
            Result(false, "O $device não conseguiu abrir o ${if (action == "navigate") "GPS" else "mapa"} (app instalado?)", reply.peer, device, reply.via)
        }
    }

    /** Envia um comando JSON qualquer ao OUTRO aparelho (fora da main thread). */
    /** Envia ao outro aparelho o modo de trabalho, o Street View/Rota e o GPS padrão (fora da main thread). */
    fun pushRoleSettings(context: Context, s: Settings) {
        val app = context.applicationContext
        val shared = JSONObject().put("workMode", s.workMode).put("mapMode", s.mapMode).put("gpsApp", s.gpsApp)
        val at = Store(app).sharedSettingsAt().coerceAtLeast(System.currentTimeMillis())
        Thread {
            val r = try { request(app, JSONObject().put("cmd", "shared_settings").put("shared", shared).put("sharedAt", at)) }
            catch (e: Exception) { Result(false, e.message ?: "erro") }
            DiagLog.log("SYNC", "modo de trabalho enviado ($shared): ${r.message}")
        }.start()
    }

    /**
     * Envia ao outro aparelho os mapas de risco (uma rua incluída automaticamente por [RiskLearn]). Os mapas se juntam pela
     * última edição ("updatedAt"), então só vale o que for mais novo lá. Fora da main thread.
     */
    fun pushMaps(context: Context, mapsJson: String) {
        val app = context.applicationContext
        val at = Store(app).sharedSettingsAt().coerceAtLeast(System.currentTimeMillis())
        Thread {
            val r = try { request(app, JSONObject().put("cmd", "shared_settings").put("shared", JSONObject().put("zoneMapsJson", mapsJson)).put("sharedAt", at)) }
            catch (e: Exception) { Result(false, e.message ?: "erro") }
            DiagLog.log("SYNC", "mapas de risco enviados: ${r.message}")
        }.start()
    }

    /** Envia ao outro aparelho uma campanha ([cmd]: "campaign_99" ou "indrive_campaign"), fora da main thread. */
    fun pushCampaign(context: Context, cmd: String, campaign: JSONObject) {
        val app = context.applicationContext
        Thread {
            val r = try { request(app, JSONObject().put("cmd", cmd).put("campaign", campaign)) }
            catch (e: Exception) { Result(false, e.message ?: "erro") }
            DiagLog.log("SYNC", "campanha ($cmd) enviada: ${r.message}")
        }.start()
    }

    /** Envia ao outro aparelho a carteira do inDrive (saldo informado e recargas), fora da main thread. */
    fun pushInDriveWallet(context: Context, wallet: JSONObject) {
        val app = context.applicationContext
        Thread {
            val r = try { request(app, JSONObject().put("cmd", "indrive_wallet").put("wallet", wallet)) }
            catch (e: Exception) { Result(false, e.message ?: "erro") }
            DiagLog.log("SYNC", "carteira inDrive enviada: ${r.message}")
        }.start()
    }

    fun pushFuelLog(context: Context, log: JSONArray) {
        val app = context.applicationContext
        Thread {
            val r = try { request(app, JSONObject().put("cmd", "fuel_log").put("log", log)) }
            catch (e: Exception) { Result(false, e.message ?: "erro") }
            DiagLog.log("SYNC", "abastecimentos enviados: ${r.message}")
        }.start()
    }

    /** Hora de chegada (ou {"ended":true}) ao outro aparelho. Chamar fora da main thread ([NavEta] já faz). */
    fun pushNavEta(context: Context, eta: JSONObject) {
        try { request(context, JSONObject().put("cmd", "nav_eta").put("eta", eta)) } catch (_: Exception) {}
    }

    fun pushOdometerLog(context: Context, log: JSONArray) {
        val app = context.applicationContext
        Thread {
            val r = try { request(app, JSONObject().put("cmd", "odometer_log").put("log", log)) }
            catch (e: Exception) { Result(false, e.message ?: "erro") }
            DiagLog.log("SYNC", "odômetro enviado: ${r.message}")
        }.start()
    }

    fun request(context: Context, req: JSONObject): Result {
        val pref = Store(context).settings().linkTransport
        val reply = requestPeer(context, req, pref) ?: return Result(false, notFoundMessage(pref))
        val ok = reply.json.optBoolean("ok", false)
        val device = reply.json.optString("device", "celular")
        return Result(ok, if (ok) "recebido pelo $device (${reply.via})" else "o $device recusou", reply.peer, device, reply.via)
    }

    /**
     * Envio em tempo real ([HistoryPush]): manda só os cards que mudaram e as exclusões; o outro mescla e devolve a
     * versão final desses cards, que mesclamos aqui. Null = o outro aparelho não respondeu.
     */
    fun pushHistory(context: Context, cards: JSONArray, deleted: JSONObject, archive: JSONArray = JSONArray()): Result? {
        val req = JSONObject().put("cmd", "history_push").put("ack", true).put("cards", cards).put("deleted", deleted)
        if (archive.length() > 0) req.put("archive", archive)
        val reply = requestPeer(context, req, Store(context).settings().linkTransport, 20_000) ?: return null
        val device = reply.json.optString("device", "outro aparelho")
        if (!reply.json.optBoolean("ok", false)) return Result(false, "O $device recusou", reply.peer, device, reply.via)
        reply.json.optJSONArray("cards")?.takeIf { it.length() > 0 }?.let { Store(context).mergeHistoryJson(it.toString()) }
        return Result(true, "enviado ao $device", reply.peer, device, reply.via)
    }

    /**
     * Sincroniza o histórico com o outro aparelho apertando o botão em UM só: envia o histórico, o outro mescla e
     * devolve o dele, que mesclamos aqui. Retorna null se o outro aparelho não respondeu (cai no método antigo).
     */
    fun syncHistory(context: Context, store: Store, transport: String? = null): Result? {
        val snapshot = System.currentTimeMillis() // o histórico enviado abaixo já leva tudo até aqui
        val req = JSONObject().put("cmd", "history_sync").put("ack", true)
            .put("history", store.getHistoryRawJson()).put("deleted", store.deletedJson())
            .put("archive", store.earningsArchiveSince(0L))
            .put("shared", store.sharedSettingsJson()).put("sharedAt", store.sharedSettingsAt())
            .put("prompts", store.savedPromptsJson())
        val pref = transport ?: Store(context).settings().linkTransport
        val reply = requestPeer(context, req, pref, 40_000) ?: run {
            DiagLog.log("SYNC", "sincronização com um toque: o outro aparelho não respondeu (ou a resposta não chegou) — usando o método antigo")
            return null
        }
        if (!reply.json.optBoolean("ok", false)) return Result(false, "O outro aparelho recusou a sincronização")
        val device = reply.json.optString("device", "outro aparelho")
        if (store.historyPushAt() < snapshot) store.setHistoryPushAt(snapshot)
        store.setHistoryPushPeer(device, reply.via)
        store.mergeEarningsArchive(reply.json.optJSONArray("archive"))
        store.applyDeleted(reply.json.optString("deleted", "{}"))
        val (n, total) = store.mergeHistoryJson(reply.json.optString("history", "[]"))
        val theirs = reply.json.optInt("merged", 0)
        // Configurações: se as de lá são mais novas, valem aqui; se as daqui eram mais novas, o outro já aplicou
        val gotSettings = reply.json.optJSONObject("shared")?.let { store.applySharedSettings(it, reply.json.optLong("sharedAt", 0L)) } ?: false
        val gotPrompts = reply.json.optJSONArray("prompts")?.let { store.mergePrompts(it) } ?: 0
        val sentSettings = reply.json.optBoolean("settingsUpdated", false)
        val cfg = when {
            gotSettings -> " Configurações (semáforo, mapas, custos, IA) atualizadas com as do $device."
            sentSettings -> " Configurações daqui enviadas ao $device."
            else -> " Configurações já iguais."
        }
        val pr = (gotPrompts + reply.json.optInt("promptsAdded", 0)).let { if (it > 0) " $it prompt(s) salvo(s) copiado(s)." else "" }
        DiagLog.log("SYNC", "histórico sincronizado com $device via ${reply.via}: $n novo(s) aqui, $theirs novo(s) lá, total $total;$cfg$pr")
        val msg = "Sincronizado com o $device (${reply.via}): $n corrida(s) nova(s) aqui, $theirs no outro aparelho. Total: $total.$cfg$pr"
        return Result(true, msg, reply.peer, device, reply.via)
    }

    fun sendAsync(context: Context, action: String, address: String, callback: (Result) -> Unit) {
        pool.execute { callback(send(context.applicationContext, action, address)) }
    }

    /** Testa a ligação: encontra o outro aparelho e informa o modelo e o caminho (Wi-Fi ou Bluetooth). */
    fun test(context: Context, transport: String? = null): Result {
        val pref = transport ?: Store(context).settings().linkTransport
        val reply = requestPeer(context, JSONObject().put("cmd", "hello"), pref) ?: return Result(false, notFoundMessage(pref))
        val device = reply.json.optString("device")
        return Result(true, "Ligado ao $device por ${reply.via}", reply.peer, device, reply.via)
    }

    private fun notFoundMessage(pref: String) = when (pref) {
        TRANSPORT_WIFI -> "Outro aparelho não encontrado no Wi-Fi. Os dois precisam estar na mesma rede, com o Amigão ativo."
        TRANSPORT_BLUETOOTH -> "Outro aparelho não encontrado por Bluetooth. Pareie os dois no Bluetooth do Android, deixe o Bluetooth ligado e o Amigão ativo."
        else -> "Outro aparelho não encontrado (Wi-Fi e Bluetooth). Mesma rede Wi-Fi ou aparelhos pareados no Bluetooth, com o Amigão ativo nos dois."
    }

    // ---------------------------------------------------------------- cliente: Wi-Fi

    private fun requestWifi(context: Context, req: JSONObject, timeoutMs: Int = READ_TIMEOUT_MS): Reply? {
        val peer = findWifiPeer(context) ?: return null
        val json = try {
            Socket().use { s ->
                s.connect(InetSocketAddress(peer, PORT), 1500)
                s.soTimeout = timeoutMs
                val out = PrintWriter(s.getOutputStream().bufferedWriter(Charsets.UTF_8), true)
                out.println(req.toString())
                val line = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8)).readLine()
                if (line != null && req.optBoolean("ack", false)) out.println("ack") // recebi tudo: o outro pode fechar
                line?.let { JSONObject(it) }?.takeIf { it.optString("app") == "amigao" }
            }
        } catch (_: Exception) {
            null
        }
        if (json == null) cachedPeer = null
        return json?.let { Reply(it, "Wi-Fi", peer) }
    }

    private fun isWifiPeer(ip: String): Boolean = try {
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
    private fun findWifiPeer(context: Context): String? {
        val localIps = DeviceSyncManager.getLocalIpAddresses().toSet()
        if (localIps.isEmpty()) return null // sem Wi-Fi: não varre nada
        val store = Store(context)
        val ordered = linkedSetOf<String>()
        cachedPeer?.let { ordered.add(it) }
        store.settings().peerSyncIp?.let { ordered.add(it) }
        DeviceSyncManager.getGatewayIpPublic(context)?.let { ordered.add(it) }
        ordered.removeAll(localIps)
        for (ip in ordered) {
            if (isWifiPeer(ip)) return ip.also { rememberWifi(store, it) }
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
                scan.submit { if (found.get() == null && isWifiPeer(ip)) found.compareAndSet(null, ip) }
            }.forEach { f -> try { f.get() } catch (_: Exception) {} }
        } finally {
            scan.shutdownNow()
        }
        return found.get()?.also { rememberWifi(store, it) }
    }

    private fun rememberWifi(store: Store, ip: String) {
        cachedPeer = ip
        val s = store.settings()
        if (s.peerSyncIp != ip) store.save(s.copy(peerSyncIp = ip))
    }

    // ---------------------------------------------------------------- cliente: Bluetooth

    private fun btAdapter(context: Context): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    /** Bluetooth ligado e permissão concedida (Android 12+ exige BLUETOOTH_CONNECT em tempo de execução). */
    fun btReady(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return false
        return try { btAdapter(context)?.isEnabled == true } catch (_: SecurityException) { false }
    }

    /**
     * Tenta TODOS os aparelhos pareados em paralelo (computador e multimídia recusam na hora; o aparelho com o
     * Amigão responde) e devolve a primeira resposta válida. O endereço vencedor fica em cache.
     */
    private fun requestBluetooth(context: Context, req: JSONObject, timeoutMs: Int = READ_TIMEOUT_MS): Reply? {
        if (!btReady(context)) return null
        val adapter = btAdapter(context) ?: return null
        val candidates = try {
            adapter.bondedDevices.orEmpty().filter { d ->
                val major = d.bluetoothClass?.majorDeviceClass ?: -1
                major != BluetoothClass.Device.Major.AUDIO_VIDEO &&
                    major != BluetoothClass.Device.Major.WEARABLE &&
                    major != BluetoothClass.Device.Major.PERIPHERAL
            }.sortedByDescending { it.address == cachedBtAddress }
        } catch (_: SecurityException) {
            return null
        }
        if (candidates.isEmpty()) return null
        try { adapter.cancelDiscovery() } catch (_: SecurityException) {} // descoberta ativa deixa a conexão lenta

        val winner = AtomicReference<Pair<JSONObject, BluetoothDevice>?>(null)
        val latch = CountDownLatch(candidates.size)
        val sockets = CopyOnWriteArrayList<BluetoothSocket>()
        val workers = Executors.newFixedThreadPool(candidates.size)
        try {
            candidates.forEach { dev ->
                workers.execute {
                    try {
                        val sock = dev.createInsecureRfcommSocketToServiceRecord(LINK_UUID)
                        sockets.add(sock)
                        sock.connect()
                        val out = PrintWriter(sock.outputStream.bufferedWriter(Charsets.UTF_8), true)
                        out.println(req.toString())
                        val line = BufferedReader(InputStreamReader(sock.inputStream, Charsets.UTF_8)).readLine()
                        if (line != null && req.optBoolean("ack", false)) out.println("ack") // recebi tudo: o outro pode fechar
                        val json = line?.let { JSONObject(it) }?.takeIf { it.optString("app") == "amigao" }
                        if (json != null) winner.compareAndSet(null, json to dev)
                    } catch (_: Throwable) {
                    } finally {
                        latch.countDown()
                    }
                }
            }
            val deadline = System.currentTimeMillis() + BT_TOTAL_TIMEOUT_MS + (timeoutMs - READ_TIMEOUT_MS)
            while (winner.get() == null && latch.count > 0 && System.currentTimeMillis() < deadline) {
                try { Thread.sleep(50) } catch (_: InterruptedException) { break }
            }
        } finally {
            sockets.forEach { try { it.close() } catch (_: Exception) {} }
            workers.shutdownNow()
        }
        val (json, dev) = winner.get() ?: return null
        cachedBtAddress = try { dev.address } catch (_: SecurityException) { null }
        return Reply(json, "Bluetooth", cachedBtAddress)
    }
}
