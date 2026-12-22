package ai.gcodeflow

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Navegação da 99/Uber/inDrive repassada ao GPS do outro aparelho com as coordenadas EXATAS.
 *
 * TABLET: ao tocar em "navegar" no app da corrida, ele abre o Google Maps com `google.navigation:q=lat,lng`
 * (endereçado direto ao Maps — nenhum app consegue receber esse pedido). Lemos essa abertura no sistema, descobrimos
 * o app que a pediu e mandamos a coordenada ao celular:
 *  - até o Android 12L: no log ("START u0 {... dat=google.navigation:q=-23.55,-46.63 ...} from uid N"), com a
 *    permissão READ_LOGS (`adb shell pm grant ai.gcodeflow.copilot android.permission.READ_LOGS`);
 *  - Android 13+: o log esconde a coordenada ("dat=google.navigation:"), mas o registro da última abertura do sistema
 *    (`dumpsys activity starter`) a mostra inteira, com o pacote que abriu. Lido a cada toque na tela e quando o GPS
 *    entra em foco ([poke]), com a permissão DUMP (`adb shell pm grant ai.gcodeflow.copilot android.permission.DUMP`)
 *    e o acesso de uso (`adb shell appops set --uid ai.gcodeflow.copilot GET_USAGE_STATS allow` — sem o --uid o
 *    Android 16 do A11 seguia negando).
 *
 * CELULAR: abre o GPS escolhido nas Configurações navegando até a coordenada (vai para a multimídia pelo Android Auto).
 *
 * Nos dois aparelhos a coordenada também vai ao card da corrida ([onTarget] → [NavPoints]), para preencher o endereço que a
 * leitura da tela errou (pedido de 21/12). No celular é só isso ([captureOnly]): a 99 abre o Waze dele com
 * `waze://?ll=lat,lng&navigate=yes`, e nada é repassado.
 */
object NavRelay {
    private const val TAG = "NavRelay"
    private val main = Handler(Looper.getMainLooper())
    private val sender = Executors.newSingleThreadExecutor()

    @Volatile private var thread: Thread? = null
    @Volatile private var process: Process? = null
    @Volatile private var running = false
    private var lastKey = ""
    private var lastAt = 0L

    private val startRe = Regex("""START u0 \{.*?\bdat=(\S+).*?\}.*?\bfrom uid (\d+)""")
    private val coordRe = Regex("""(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)""")
    private val navUriRe = Regex("""^(google\.navigation:|waze://\?|https?://(www\.)?google\.[^/]+/maps/dir/|https?://maps\.google\.[^/]+/maps\?)""", RegexOption.IGNORE_CASE)

    data class Target(val lat: Double?, val lng: Double?, val query: String, val text: String? = null)

    /** Até o Android 12L o log mostra a coordenada da abertura; do 13 em diante só o registro do sistema (dumpsys). */
    fun logShowsCoords(sdk: Int = android.os.Build.VERSION.SDK_INT): Boolean = sdk <= android.os.Build.VERSION_CODES.S_V2

    private fun permissionFor(sdk: Int = android.os.Build.VERSION.SDK_INT) =
        if (logShowsCoords(sdk)) Manifest.permission.READ_LOGS else Manifest.permission.DUMP

    /** Permissão de ler as aberturas do sistema já liberada pelo adb (READ_LOGS até o 12L, DUMP do 13 em diante)? */
    fun ready(context: Context): Boolean =
        context.checkSelfPermission(permissionFor()) == PackageManager.PERMISSION_GRANTED

    /** Plataforma pelo pacote do app que pediu a navegação; null = não é app de corrida (ex.: o próprio Amigão). */
    fun sourceOf(pkg: String?): String? {
        val p = pkg?.lowercase() ?: return null
        return when {
            p.startsWith("com.ubercab") -> "Uber"
            p.startsWith("com.app99") || p.startsWith("com.taxis99") || p.contains("didi") -> "99"
            p.startsWith("sinet.startup") || p.contains("indrive") -> "inDrive"
            else -> null
        }
    }

    /**
     * Linha do log → (dado aberto, uid) quando é um pedido de navegação. Ex.:
     * `I ActivityTaskManager: START u0 {act=android.intent.action.VIEW dat=google.navigation:q=-23.5,-46.6 flg=0x10000000 pkg=com.google.android.apps.maps} from uid 10234`
     */
    fun parseStart(line: String): Pair<String, Int>? {
        val m = startRe.find(line) ?: return null
        val dat = m.groupValues[1]
        if (!navUriRe.containsMatchIn(dat)) return null
        return dat to (m.groupValues[2].toIntOrNull() ?: return null)
    }

    /**
     * Destino dentro do dado aberto: coordenada quando houver, senão o texto (endereço) pedido. A 99 pode mandar os dois ao
     * Waze ("waze://?q=Rua X, 123&ll=-23.5,-46.6"): vale a coordenada, e o texto fica em [Target.text].
     */
    fun targetOf(dat: String): Target? {
        val decoded = try { java.net.URLDecoder.decode(dat, "UTF-8") } catch (_: Exception) { dat }
        val values = Regex("""[?:&](?:q|ll|daddr|destination)=([^&]+)""").findAll(decoded).map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }.toList()
        val text = values.firstOrNull { coordRe.find(it) == null && it.any(Char::isLetter) }
        for (q in values) {
            val c = coordRe.find(q) ?: continue
            val lat = c.groupValues[1].toDouble()
            val lng = c.groupValues[2].toDouble()
            if (lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)) return Target(lat, lng, q, text)
        }
        return Target(null, null, values.firstOrNull() ?: return null, text)
    }

    // ------------------------------------------------------------------ tablet

    @Volatile private var wanted = false
    private var warned = false

    /** Celular: a coordenada só vai ao card da corrida; nada é repassado a outro aparelho. */
    @Volatile private var captureOnly = false

    fun start(context: Context, captureOnly: Boolean = false) {
        val app = context.applicationContext
        wanted = true
        this.captureOnly = captureOnly
        if (running) return
        if (!ready(app)) {
            if (!warned) {
                warned = true
                DiagLog.log("NAV-LINK", "sem permissão de ler as aberturas do sistema: " +
                    (if (captureOnly) "a coordenada que o app da corrida manda ao GPS não chega ao card " else "navegação dos apps não vai ao celular ") +
                    "(adb shell pm grant ai.gcodeflow.copilot ${permissionFor()})")
            }
            // Liberada pelo adb com o serviço já rodando: começa sozinho, sem reiniciar o app
            main.postDelayed({ if (wanted) start(app, captureOnly) }, 60_000L)
            return
        }
        running = true
        if (logShowsCoords()) {
            thread = Thread({ loop(app) }, "NavRelay").apply { isDaemon = true; start() }
            DiagLog.log("NAV-LINK", "acompanhando a navegação dos apps de corrida (log do sistema)")
        } else {
            // A abertura que já estava no registro (de antes do serviço) não é reenviada
            checker.execute { lastStarterKey = readLastStart()?.key }
            DiagLog.log("NAV-LINK", "acompanhando a navegação dos apps de corrida (registro de aberturas do Android ${android.os.Build.VERSION.RELEASE})")
        }
    }

    fun stop() {
        wanted = false
        running = false
        try { process?.destroy() } catch (_: Exception) {}
        process = null
        thread?.interrupt()
        thread = null
    }

    private fun loop(app: Context) {
        while (running) {
            try {
                // -T 1: só o que vier daqui para frente (aberturas antigas não são reenviadas)
                val p = ProcessBuilder("logcat", "-v", "brief", "-T", "1", "ActivityTaskManager:I", "*:S")
                    .redirectErrorStream(true).start()
                process = p
                p.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (!running) break
                        if (line.contains("START u0")) onStart(app, line)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "logcat parou: ${e.message}")
            }
            if (running) try { Thread.sleep(3_000L) } catch (_: InterruptedException) { break }
        }
    }

    private fun onStart(app: Context, line: String) {
        val (dat, uid) = parseStart(line) ?: return
        val pkg = try { app.packageManager.getNameForUid(uid) } catch (_: Exception) { null }
        onNavigation(app, dat, pkg?.substringBefore(':'), "uid $uid")
    }

    // ------------------------------------------------------------- Android 13+

    private val checker = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var lastStarterKey: String? = null
    @Volatile private var lastCheckAt = 0L
    @Volatile private var dumpFailWarned = false

    data class LastStart(val time: String, val fromPackage: String?, val dat: String) {
        val key get() = "$time|$dat"
    }

    private val starterTimeRe = Regex("""mLastStartActivityTimeMs=(.+)""")
    private val starterFromRe = Regex("""launchedFromPackage=(\S+)""")
    private val starterDatRe = Regex("""Intent \{[^}]*?\bdat=(\S+)""")

    /** Bloco "mLastStarter" do `dumpsys activity starter`: quando, quem abriu e o dado aberto. */
    fun parseLastStarter(dump: String): LastStart? {
        val i = dump.indexOf("mLastStarter:")
        if (i < 0) return null
        val block = dump.substring(i)
        val time = starterTimeRe.find(block)?.groupValues?.get(1)?.trim() ?: return null
        val act = block.indexOf("mStartActivity:").takeIf { it >= 0 } ?: return null
        val rec = block.substring(act)
        val from = starterFromRe.find(rec)?.groupValues?.get(1)?.takeIf { it != "null" }
        // Só a linha da abertura registrada (o "mIntent=" de baixo traz o dado escondido)
        val intentLine = rec.lineSequence().firstOrNull { it.trimStart().startsWith("Intent {") } ?: return LastStart(time, from, "")
        val dat = starterDatRe.find(intentLine)?.groupValues?.get(1) ?: ""
        return LastStart(time, from, dat)
    }

    /** "activity" do sistema, para pedir o registro sem criar um processo a cada leitura ([readFast]). */
    private val activityBinder: android.os.IBinder? by lazy {
        try {
            Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "activity") as? android.os.IBinder
        } catch (_: Throwable) { null }
    }

    /** O mesmo texto do `dumpsys activity starter`, pedido direto ao sistema (poucos ms); null = este Android não deixa. */
    private fun readFast(): String? {
        val b = activityBinder ?: return null
        return try {
            val pipe = android.os.ParcelFileDescriptor.createPipe()
            try {
                // O texto tem uns 6 KB e cabe no cano (64 KB): escreve tudo antes de alguém ler
                b.dump(pipe[1].fileDescriptor, arrayOf("starter"))
            } finally { pipe[1].close() }
            android.os.ParcelFileDescriptor.AutoCloseInputStream(pipe[0]).bufferedReader().use { it.readText() }.takeIf { it.isNotBlank() }
        } catch (_: Throwable) { null }
    }

    private fun readLastStart(): LastStart? = try {
        val fast = readFast()?.takeIf { it.contains("mLastStarter:") }
        val out = fast ?: run {
            val p = ProcessBuilder("dumpsys", "activity", "starter").redirectErrorStream(true).start()
            p.inputStream.bufferedReader().use { it.readText() }.also { p.waitFor(3, TimeUnit.SECONDS) }
        }
        parseLastStarter(out).also {
            if (it == null && !dumpFailWarned) {
                dumpFailWarned = true
                DiagLog.log("NAV-LINK", "registro de aberturas ilegível: ${out.take(160).replace('\n', ' ')}" +
                    if (out.contains("PACKAGE_USAGE_STATS")) " (adb shell appops set --uid ai.gcodeflow.copilot GET_USAGE_STATS allow)" else "")
            }
        }
    } catch (e: Exception) {
        if (!dumpFailWarned) { dumpFailWarned = true; DiagLog.log("NAV-LINK", "registro de aberturas falhou: ${e.message}") }
        null
    }

    /**
     * Android 13+: pode ter havido uma abertura (toque na tela, GPS em foco) — lê o registro depois de [delayMs].
     * Leituras com menos de 700 ms de intervalo são ignoradas; a mesma abertura nunca é repassada duas vezes.
     */
    fun poke(context: Context, delayMs: Long = 0L) {
        if (!running || logShowsCoords()) return
        val app = context.applicationContext
        checker.schedule({
            val now = System.currentTimeMillis()
            if (now - lastCheckAt < 700L) return@schedule
            checkStarter(app)
        }, delayMs, TimeUnit.MILLISECONDS)
    }

    /** Lê a última abertura; true = era uma navegação nova. */
    @Synchronized
    private fun checkStarter(app: Context): Boolean {
        lastCheckAt = System.currentTimeMillis()
        val ls = readLastStart() ?: return false
        if (ls.key == lastStarterKey) return false
        lastStarterKey = ls.key
        if (ls.dat.isEmpty() || !navUriRe.containsMatchIn(ls.dat)) return false
        onNavigation(app, ls.dat, ls.fromPackage, "registro do sistema")
        return true
    }

    // Rajada depois de um toque: o sistema só guarda a ÚLTIMA abertura, e o Waze abre a própria tela logo depois da que a
    // 99 pediu — lendo de vez em quando, a coordenada já teria sumido
    private const val BURST_MS = 4_000L
    private const val BURST_GAP_MS = 35L
    private val burster = Executors.newSingleThreadExecutor()
    @Volatile private var burstUntil = 0L
    @Volatile private var bursting = false

    /** App de corrida à frente no último toque (plataforma, instante): dono da navegação que o próprio GPS repassou. */
    @Volatile private var rideTouched: Pair<String, Long>? = null

    /**
     * Android 13+: toque na tela com a corrida da [source] à vista — pode ser o botão que abre o GPS. Lê o registro em rajada por
     * [BURST_MS] ou até achar a navegação; outro toque durante a rajada só a prolonga.
     */
    fun watchTouch(context: Context, source: String) {
        if (!running || logShowsCoords()) return
        val now = System.currentTimeMillis()
        rideTouched = source to now
        burstUntil = now + BURST_MS
        if (bursting) return
        bursting = true
        val app = context.applicationContext
        burster.execute {
            try {
                while (running && System.currentTimeMillis() < burstUntil) {
                    if (checkStarter(app)) break
                    Thread.sleep(BURST_GAP_MS)
                }
            } catch (_: InterruptedException) {
            } finally { bursting = false }
        }
    }

    /** App de corrida abriu a navegação (ex.: a Uber deu a viagem e foi ao embarque): avisa o serviço de leitura. */
    @Volatile var onPlatformNavigation: ((String) -> Unit)? = null

    /** Destino que o app da corrida mandou ao GPS: vai ao card da corrida ([NavPoints]). */
    @Volatile var onTarget: ((String, Target) -> Unit)? = null

    /**
     * Quem pediu a navegação: o app da corrida, ou — quando o registro já mostra o próprio GPS abrindo a tela dele com o
     * mesmo destino — o app de corrida tocado há até 10 s ([touched]). Pura, para teste.
     */
    fun ownerOf(pkg: String?, touched: Pair<String, Long>?, now: Long): String? = sourceOf(pkg)
        ?: touched?.takeIf { (pkg == "com.waze" || pkg == "com.google.android.apps.maps") && now - it.second in 0..10_000L }?.first

    private fun onNavigation(app: Context, dat: String, pkg: String?, who: String) {
        val source = ownerOf(pkg, rideTouched, System.currentTimeMillis())
        if (source == null) {
            if (pkg != app.packageName) DiagLog.log("NAV-LINK", "navegação aberta por ${pkg ?: "$who (app não visível)"}: não é app de corrida ($dat)")
            return
        }
        try { onPlatformNavigation?.invoke(source) } catch (_: Exception) {}
        targetOf(dat)?.let { t -> try { onTarget?.invoke(source, t) } catch (_: Exception) {} }
        if (captureOnly) return
        if (!DeviceRole.of(app).navRelay) {
            DiagLog.log("NAV-LINK", "$source abriu navegação, mas o modo de trabalho não repassa ao celular ($dat)")
            return
        }
        val t = targetOf(dat) ?: run { DiagLog.log("NAV-LINK", "$source: destino não reconhecido em $dat"); return }
        val key = "$source|${t.query}"
        val now = System.currentTimeMillis()
        // O app às vezes abre o Maps duas vezes seguidas para o mesmo ponto
        if (key == lastKey && now - lastAt < 30_000L) return
        lastKey = key
        lastAt = now
        send(app, source, t)
    }

    private fun send(app: Context, source: String, t: Target) {
        val req = JSONObject().put("cmd", "nav").put("source", source).put("query", t.query)
        if (t.lat != null && t.lng != null) req.put("lat", t.lat).put("lng", t.lng)
        val where = if (t.lat != null) "${t.lat},${t.lng}" else "\"${t.query}\""
        sender.execute {
            var r = LinkManager.request(app, req)
            if (!r.success) {
                try { Thread.sleep(3_000L) } catch (_: InterruptedException) {}
                r = LinkManager.request(app, req)
            }
            DiagLog.log("NAV-LINK", "$source navegação $where → ${r.message}")
            toast(app, if (r.success) "Navegação da $source enviada ao ${r.device ?: "celular"}"
                else "Navegação da $source não chegou ao celular: ${r.message}")
        }
    }

    private fun toast(context: Context, msg: String) {
        main.post { Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
    }

    // ------------------------------------------------------------------ celular

    /** Pedido "nav" recebido do tablet: abre o GPS padrão navegando até lá. */
    fun handlePeer(context: Context, req: JSONObject, who: String): Boolean {
        val source = req.optString("source", "?")
        val query = req.optString("query", "")
        val lat = if (req.has("lat")) req.optDouble("lat") else null
        val lng = if (req.has("lng")) req.optDouble("lng") else null
        val ok = if (lat != null && lng != null && !lat.isNaN() && !lng.isNaN()) LinkManager.openCoords(context, lat, lng)
        else LinkManager.openLocal(context, "navigate", query)
        DiagLog.log("NAV-LINK", "recebida navegação da $source de $who (${if (lat != null) "$lat,$lng" else query}): ${if (ok) "GPS aberto" else "falhou"}")
        return ok
    }
}
