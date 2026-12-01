package ai.gcodeflow

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Lê os textos visíveis dos apps de corrida (Uber, 99, inDrive), extrai a oferta,
 * avalia com o Semáforo configurado e exibe a tarja de recomendação.
 * Suporta TELA DIVIDIDA (multi-window): a tarja fica contida no espaço de cada app.
 * Salva automaticamente capturas de tela organizadas por plataforma.
 * Destrói a tarja imediatamente ao recusar ou aceitar a corrida ou quando a oferta sumir da tela.
 */
class OfferAccessibilityService : AccessibilityService() {
    private lateinit var store: Store
    private lateinit var overlay: OverlayController
    private lateinit var notificationController: OfferNotificationController

    @Volatile
    private var lastScanAt = 0L
    private var lastWindowScanAt = 0L
    private val lastSignatures = ConcurrentHashMap<String, String>()
    private val dismissedSignatures = ConcurrentHashMap<String, String>()
    private val dismissedPrices = ConcurrentHashMap<String, Double>()
    private val dismissedUntil = ConcurrentHashMap<String, Long>()
    private val nullScansCount = ConcurrentHashMap<String, Int>()
    private val lastPrices = ConcurrentHashMap<String, Double>()
    private val lastOffers = ConcurrentHashMap<String, Offer>()
    private val lastEvaluations = ConcurrentHashMap<String, Evaluation>()
    private val lastOfferTimes = ConcurrentHashMap<String, Long>()
    // Última vez que QUALQUER leitura encontrou uma oferta na plataforma (inclusive repetidas/deduplicadas)
    private val lastOfferSeenAt = ConcurrentHashMap<String, Long>()
    private val lastNotifiedOfferTime = ConcurrentHashMap<String, Long>()

    private val windowBoundsCache = ConcurrentHashMap<String, Rect>()
    // Controle de carga na main thread: throttle por plataforma + varredura final (trailing) agendada
    private val lastFullScanAt = ConcurrentHashMap<String, Long>()
    private val pendingTrailingScans = ConcurrentHashMap<String, Runnable>()
    // Corrida em andamento: última vez que a tela de navegação/embarque foi vista e se a oferta atual chegou durante ela
    private val lastTripScreenAt = ConcurrentHashMap<String, Long>()
    private val offerDuringTrip = ConcurrentHashMap<String, Boolean>()
    private val lastTripEndedHandledAt = ConcurrentHashMap<String, Long>()
    private val lastTripStartHandledAt = ConcurrentHashMap<String, Long>()
    private val lastArrivedHandledAt = ConcurrentHashMap<String, Long>()
    private val lastCancelClickAt = ConcurrentHashMap<String, Long>()
    /** Última vez que a tela de motivo do cancelamento ("Aconteceu alguma coisa?") apareceu. */
    private val lastCancelFlowAt = ConcurrentHashMap<String, Long>()
    private val lastCanceledHandledAt = ConcurrentHashMap<String, Long>()
    private val lastScanLogSig = ConcurrentHashMap<String, Int>()
    /** Último instante em que o botão "Viagem concluída" do inDrive estava na tela (viagem em andamento). */
    @Volatile
    private var inDriveFinishButtonSeenAt = 0L
    // Reservas (Uber Descubra): oferta aberta por toque do motorista logo após a lista do Descubra
    @Volatile
    private var uberDescubraSeenAt = 0L
    private val lastUserClickAt = ConcurrentHashMap<String, Long>()
    private val lastOfferIsReservation = ConcurrentHashMap<String, Boolean>()

    /** Corrida do inDrive tocada na lista (dados do próprio card), usada quando o passageiro aceita antes do OCR. */
    private data class PendingInDriveRide(
        val price: Double,
        val pickupKm: Double?,
        val perKm: Double?,
        val rating: Double?,
        val pickupAddress: String?,
        val dropoffAddress: String?,
        val at: Long,
    )
    @Volatile
    private var pendingInDriveRide: PendingInDriveRide? = null
    private val loggedOfferTextSigs = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    // Ofertas (pelo "time" do histórico) que já geraram notificação de corrida aceita
    private val notifiedAcceptedItems = java.util.Collections.newSetFromMap(ConcurrentHashMap<Long, Boolean>())
    @Volatile
    private var tabletModeActive = false
    @Volatile
    private var watchdogRunning = false
    private val windowBoundsCacheTime = ConcurrentHashMap<String, Long>()

    private val mainHandler = Handler(Looper.getMainLooper())
    // Thread dedicada às varreduras da árvore de acessibilidade (cada getChild()/getRoot() é IPC com o app
    // da plataforma e pode levar segundos quando ele está ocupado). Nunca na main thread: lá trava a tarja.
    private val scanThread = android.os.HandlerThread("CoPilot-Scan").apply { start() }
    private val scanHandler = Handler(scanThread.looper)
    private val scanInFlight = ConcurrentHashMap<String, Boolean>()
    // Ofertas lidas por OCR (inDrive/99) são decididas aqui, sem esperar varreduras lentas na fila do scanHandler
    private val offerThread = android.os.HandlerThread("CoPilot-Offer").apply { start() }
    private val offerHandler = Handler(offerThread.looper)
    // 99 (Print-First): fila e thread de OCR exclusivas — antes dividia fila com as varreduras lentas da
    // Uber/inDrive e a thread de OCR com o inDrive e a gravação de prints (tarja atrasava ~4,6s)
    private val ocr99Thread = android.os.HandlerThread("CoPilot-OCR99").apply { start() }
    private val ocr99Handler = Handler(ocr99Thread.looper)
    private val ocr99Executor = Executors.newSingleThreadExecutor()
    private val ioExecutor = Executors.newSingleThreadExecutor()
    @Volatile
    private var isCapturingScreenshot = false
    private var lastScreenshotTime = 0L

    // Reconhecimento de texto ML Kit para apps em Flutter (99)
    private val textRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    @Volatile
    private var isScanning99Ocr = false
    @Volatile
    private var hasPending99Scan = false
    @Volatile
    private var last99OcrScanAt = 0L
    private var last99CapturedSignature = ""
    private var last99CaptureTime = 0L
    @Volatile
    private var isScanningInDriveOcr = false
    private var lastInDriveOcrScanAt = 0L
    private var lastCapturedSignature: String? = null
    @Volatile
    private var lastDebugLogAt = 0L

    // Controle de espera para ajuste de zoom no inDrive (3 segundos a partir da seleção da corrida)
    @Volatile
    private var inDriveRideSelectedAt = 0L
    @Volatile
    private var currentInDriveRideKey: String? = null
    @Volatile
    private var inDrivePendingScanRunnable: Runnable? = null

    // Varredura pós-animação para cards da Uber
    @Volatile
    private var uberPendingScanRunnable: Runnable? = null
    @Volatile
    private var lastUberPartialScanAt = 0L

    private val testReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == "ai.gcodeflow.LINK_TEST") {
                // Diagnóstico: testa a ligação com o outro aparelho (só "hello": não abre nada lá).
                // adb shell am broadcast -a ai.gcodeflow.LINK_TEST -p ai.gcodeflow.copilot --es transport bluetooth
                val transport = intent.getStringExtra("transport")
                Thread {
                    val r = LinkManager.test(this@OfferAccessibilityService, transport)
                    android.util.Log.i("CoPilot", "🔗 Teste de ligação (${transport ?: "preferência"}): ${if (r.success) "OK" else "FALHOU"} — ${r.message}")
                    DiagLog.log("LINK", "teste ${transport ?: "preferência"}: ${r.message}")
                }.start()
                return
            }
            if (action == "ai.gcodeflow.HISTORY_FIX") {
                // Diagnóstico: corrige um card do histórico (mesmos campos da edição)
                // adb shell am broadcast -a ai.gcodeflow.HISTORY_FIX -p ai.gcodeflow.copilot --el time N --el tripEndedAt MS --es note "…" --es pickupAddress "…"
                val time = intent.getLongExtra("time", 0L)
                if (time > 0L) ioExecutor.execute {
                    val m = HashMap<String, Any?>()
                    for (k in listOf("acceptedAt", "arrivedAt", "tripStartedAt", "tripEndedAt")) {
                        if (intent.hasExtra(k)) m[k] = intent.getLongExtra(k, 0L)
                    }
                    for (k in listOf("note", "pickupAddress", "dropoffAddress")) {
                        intent.getStringExtra(k)?.let { m[k] = it }
                    }
                    for (k in listOf("price", "pickupKm", "tripKm", "pickupMin", "tripMin")) {
                        intent.getStringExtra(k)?.replace(',', '.')?.toDoubleOrNull()?.let { m[k] = it }
                    }
                    var ok = if (m.isNotEmpty()) store.updateHistoryItem(time, m) else true
                    // --es stops "Parada 1|Parada 2" ("" = sem paradas)
                    intent.getStringExtra("stops")?.let { st ->
                        ok = store.setStops(time, st.split('|').map { it.trim() }.filter { it.isNotEmpty() }) && ok
                    }
                    // --ez unaccept true: desfaz um aceite falso (limpa as etapas)
                    if (intent.getBooleanExtra("unaccept", false)) {
                        val accepted = store.history().firstOrNull { (it["time"] as? Long) == time }?.get("accepted") == true
                        if (accepted) store.toggleAccepted(time)
                    }
                    // --ez uncancel true: desfaz um cancelamento falso
                    if (intent.getBooleanExtra("uncancel", false)) {
                        val canceled = store.history().firstOrNull { (it["time"] as? Long) == time }?.get("canceledAt") != null
                        if (canceled) ok = !store.toggleCanceled(time) && ok
                    }
                    DiagLog.log("HISTORICO", "correção do card $time ${m.keys}${if (intent.getBooleanExtra("uncancel", false)) " +uncancel" else ""}: ${if (ok) "ok" else "não encontrado"}")
                }
                return
            }
            if (action == "ai.gcodeflow.HISTORY_IMPORT") {
                // Diagnóstico: mescla cards de um backup (files/import.json) — recupera dias cortados pelo limite antigo
                ioExecutor.execute {
                    try {
                        val f = java.io.File(filesDir, "import.json")
                        val (n, total) = store.mergeHistoryJson(f.readText())
                        DiagLog.log("HISTORICO", "importação: $n card(s) recuperado(s), total $total")
                        f.delete()
                    } catch (e: Exception) { DiagLog.log("HISTORICO", "importação falhou: ${e.message}") }
                }
                return
            }
            if (action == "ai.gcodeflow.HISTORY_REBUILD") {
                // Recuperação: recria cards a partir do diário (files/rebuild.json), sem mexer nos cards existentes
                ioExecutor.execute {
                    try {
                        val f = java.io.File(filesDir, "rebuild.json")
                        val (n, total) = store.rebuildFromLog(org.json.JSONArray(f.readText()))
                        DiagLog.log("HISTORICO", "recuperação pelo diário: $n card(s) recriado(s), total $total")
                        f.delete()
                    } catch (e: Exception) { DiagLog.log("HISTORICO", "recuperação falhou: ${e.message}") }
                }
                return
            }
            if (action == "ai.gcodeflow.HISTORY_DELETE") {
                // Diagnóstico: exclui cards duplicados (vira exclusão sincronizada com o outro aparelho)
                // adb shell am broadcast -a ai.gcodeflow.HISTORY_DELETE -p ai.gcodeflow.copilot --es times "N1,N2"
                val times = intent.getStringExtra("times")?.split(',')?.mapNotNull { it.trim().toLongOrNull() }.orEmpty()
                if (times.isNotEmpty()) ioExecutor.execute {
                    for (t in times) DiagLog.log("HISTORICO", "exclusão do card $t: ${if (store.deleteHistoryItem(t)) "ok" else "não encontrado"}")
                }
                return
            }
            if (action == "ai.gcodeflow.SYNC_TEST") {
                // Diagnóstico: a mesma sincronização do botão (um toque), pela ligação entre os aparelhos
                Thread {
                    val tr = intent.getStringExtra("transport") // "wifi" | "bluetooth" | null (preferência)
                    val r = try { LinkManager.syncHistory(this@OfferAccessibilityService, store, tr) } catch (e: Exception) { null }
                    DiagLog.log("SYNC", "teste: ${r?.message ?: "sem resposta do outro aparelho"}")
                }.start()
                return
            }
            if (action == "ai.gcodeflow.PROMPT_ADD") {
                // Diagnóstico/configuração: salva um prompt favorito do Assistente (e valores iniciais dos campos)
                intent.getStringExtra("prompt")?.takeIf { it.isNotBlank() }?.let { store.savePrompt(it) }
                intent.getStringExtra("vars")?.let { v ->
                    val prefs = getSharedPreferences("copilot", Context.MODE_PRIVATE)
                    val cur = try { org.json.JSONObject(prefs.getString("prompt_vars", "{}") ?: "{}") } catch (_: Exception) { org.json.JSONObject() }
                    val add = try { org.json.JSONObject(v) } catch (_: Exception) { org.json.JSONObject() }
                    add.keys().forEach { k -> if (!cur.has(k)) cur.put(k, add.get(k)) }
                    prefs.edit().putString("prompt_vars", cur.toString()).apply()
                }
                DiagLog.log("ASSISTENTE", "prompt favorito adicionado")
                return
            }
            if (action == "ai.gcodeflow.HISTORY_ADD") {
                // Diagnóstico: cria um card de corrida que o app não registrou (mesmo formato dos automáticos)
                val m = HashMap<String, Any?>()
                m["type"] = intent.getStringExtra("type") ?: "ride"; m["auto"] = true // --es type bonus: recompensa
                m["source"] = intent.getStringExtra("source") ?: "inDrive"
                m["price"] = (intent.getStringExtra("price") ?: "0").replace(',', '.').toDoubleOrNull() ?: 0.0
                for (k in listOf("time", "acceptedAt", "arrivedAt", "tripStartedAt", "tripEndedAt")) {
                    if (intent.hasExtra(k)) m[k] = intent.getLongExtra(k, 0L)
                }
                for (k in listOf("pickupAddress", "dropoffAddress", "note", "acceptedVia")) intent.getStringExtra(k)?.let { m[k] = it }
                ioExecutor.execute {
                    val t = store.addManualEntry(m)
                    DiagLog.log("HISTORICO", "card criado $t: ${m["source"]} R$ ${m["price"]}")
                }
                return
            }
            if (action == "ai.gcodeflow.GPS_TEST") {
                // Diagnóstico da janela do GPS: adb shell am broadcast -a ai.gcodeflow.GPS_TEST -p ai.gcodeflow.copilot
                //   --es address "Av. Paulista, 1000" [--es window popup|split|full] [--es act navigate|streetview]
                val address = intent.getStringExtra("address") ?: "Avenida Paulista, 1000, São Paulo"
                val window = intent.getStringExtra("window")
                val act = intent.getStringExtra("act") ?: "navigate"
                ioExecutor.execute {
                    val ok = LinkManager.openLocal(this@OfferAccessibilityService, act, address, window)
                    DiagLog.log("GPS-JANELA", "teste $act \"$address\" janela=${window ?: "ajuste"} → ${if (ok) "aberto" else "falhou"}")
                }
                return
            }
            if (action == "ai.gcodeflow.RIDE_TEST") {
                // Diagnóstico: envia ao celular a corrida do histórico com "time" (ou a última com endereços);
                // com --ez cancel true, manda apagá-la da fila.
                // adb shell am broadcast -a ai.gcodeflow.RIDE_TEST -p ai.gcodeflow.copilot [--el time N] [--ez cancel true]
                val time = intent.getLongExtra("time", 0L)
                val cancel = intent.getBooleanExtra("cancel", false)
                ioExecutor.execute {
                    val item = store.history().firstOrNull { (it["time"] as? Long) == time }
                        ?: store.history().firstOrNull { RideRelay.addressesOf(it).size >= 2 }
                    if (item != null) {
                        if (cancel) RideRelay.cancelRide(this@OfferAccessibilityService, item["time"] as Long, item["source"] as? String)
                        else RideRelay.sendRide(this@OfferAccessibilityService, item)
                    }
                }
                return
            }
            if (action == "ai.gcodeflow.NOTIFY_ACCEPTED_ITEM") {
                val time = intent.getLongExtra("time", 0L)
                if (time > 0L) {
                    notifyAcceptedFromHistory(time)
                }
                return
            } else if (action == "ai.gcodeflow.CANCEL_NOTIFICATION") {
                if (::notificationController.isInitialized) {
                    notificationController.cancel()
                }
                return
            }

            if (action == "ai.gcodeflow.TEST_OVERLAY" || action == "ai.gcodeflow.copilot.TEST_OVERLAY" || action == "ai.gcodeflow.TEST_NOTIFICATION") {
                val source = intent.getStringExtra("source") ?: "Uber"
                val extras = intent.extras
                val price = (extras?.get("price") as? Number)?.toDouble() ?: 15.21
                val totalKm = (extras?.get("totalKm") as? Number)?.toDouble() ?: 7.10
                val totalMin = (extras?.get("totalMin") as? Number)?.toInt() ?: 25
                val rating = if (extras?.containsKey("rating") == true) (extras.get("rating") as? Number)?.toDouble() else 4.90
                val matchedBlacklist = extras?.getString("matchedBlacklist")
                val rawTexts = extras?.getStringArrayList("rawTexts") ?: (extras?.getString("address")?.let { arrayListOf(it) } ?: arrayListOf())
                if (matchedBlacklist != null && !rawTexts.contains(matchedBlacklist)) {
                    rawTexts.add(matchedBlacklist)
                }

                val pKm = (extras?.get("pickupKm") as? Number)?.toDouble() ?: 1.8
                val pMin = (extras?.get("pickupMin") as? Number)?.toInt() ?: 5
                val pAddr = extras?.getString("pickupAddress") ?: OfferParser.extractAddresses(rawTexts, source).first ?: "Av. Silvestre Pires de Freitas, Taboão, Guarulhos | parada M cal"
                val dAddr = extras?.getString("dropoffAddress") ?: OfferParser.extractAddresses(rawTexts, source).second ?: "Avenida Palmira Rossi, 3606, Cabuçu, Guarulhos Tenho interesse TOTA IHA"

                val offer = Offer(
                    source = source,
                    price = price,
                    pickupKm = pKm,
                    pickupMin = pMin,
                    tripKm = (totalKm - pKm).coerceAtLeast(0.1),
                    tripMin = (totalMin - pMin).coerceAtLeast(1),
                    rating = rating,
                    rawTexts = rawTexts,
                    pickupAddress = pAddr,
                    dropoffAddress = dAddr,
                )
                val settings = store.settings()
                val baseEval = DecisionEngine.evaluate(offer, settings)
                val evaluation = if (matchedBlacklist != null) {
                    // Igual ao fluxo real: --es effect purple_border mantém a cor da corrida (verde/amarela/vermelha)
                    // e só põe o contorno roxo; purple_bg pinta a tarja inteira de roxo. Sem extra usa o efeito configurado.
                    val effect = extras?.getString("effect") ?: settings.unwantedLocationEffect
                    val bg = effect.equals("purple_bg", ignoreCase = true)
                    baseEval.copy(
                        overallStatus = if (bg) SemaforoStatus.PURPLE else baseEval.overallStatus,
                        matchedBlacklist = matchedBlacklist,
                        hasUnwantedLocation = true,
                        unwantedLocationEffect = effect,
                    )
                } else {
                    baseEval
                }

                if (action == "ai.gcodeflow.TEST_NOTIFICATION") {
                    if (::notificationController.isInitialized) {
                        notificationController.show(offer, evaluation)
                    }
                }

                if (action != "ai.gcodeflow.TEST_NOTIFICATION") {
                    scanHandler.post {
                    val windowBounds = findPlatformWindowBounds(source)
                    android.util.Log.i("Amigão", "Disparando teste de tarja via Broadcast: $source R$$price, bounds=$windowBounds, status=${evaluation.overallStatus}")
                    overlay.show(
                        source = source,
                        offer = offer,
                        e = evaluation,
                        windowBounds = windowBounds,
                        durationSeconds = settings.overlayDurationSeconds,
                    ) {
                        android.util.Log.i("Amigão", "Tarja de teste destruída ao toque do motorista.")
                    }
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = Store(this)
        DiagLog.init(this)
        // Ligação permanente com o outro aparelho (mapas/GPS enviados do tablet ao celular e vice-versa)
        LinkManager.start(this)
        IdleWatcher.start(this, store)
        overlay = OverlayController(this)
        notificationController = OfferNotificationController(this)
        instance = this
        syncAddressButton()

        try {
            val filter = IntentFilter().apply {
                addAction("ai.gcodeflow.TEST_OVERLAY")
                addAction("ai.gcodeflow.copilot.TEST_OVERLAY")
                addAction("ai.gcodeflow.TEST_NOTIFICATION")
                addAction("ai.gcodeflow.NOTIFY_ACCEPTED_ITEM")
                addAction("ai.gcodeflow.LINK_TEST")
                addAction("ai.gcodeflow.RIDE_TEST")
                addAction("ai.gcodeflow.GPS_TEST")
                addAction("ai.gcodeflow.HISTORY_FIX")
                addAction("ai.gcodeflow.HISTORY_ADD")
                addAction("ai.gcodeflow.HISTORY_DELETE")
                addAction("ai.gcodeflow.HISTORY_IMPORT")
                addAction("ai.gcodeflow.HISTORY_REBUILD")
                addAction("ai.gcodeflow.PROMPT_ADD")
                addAction("ai.gcodeflow.SYNC_TEST")
                addAction("ai.gcodeflow.CANCEL_NOTIFICATION")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(testReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(testReceiver, filter)
            }
        } catch (e: Exception) {
            android.util.Log.w("CoPilot", "Erro ao registrar testReceiver: ${e.message}")
        }

        try {
            val info = serviceInfo ?: AccessibilityServiceInfo()
            // Só os eventos usados: foco/seleção/texto fazem o cache do framework buscar nós via IPC na main thread
            info.eventTypes = SUBSCRIBED_EVENT_TYPES
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            info.flags = info.flags or
                    AccessibilityServiceInfo.DEFAULT or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            info.notificationTimeout = 16
            serviceInfo = info
            ScreenshotHelper.ensureFoldersExist(this)
            startMainThreadWatchdog()
            overlay.warmUp()
            touchWatcher = TouchWatcher(this) { at -> onScreenTouch(at) }.also { it.start() }
            android.util.Log.i("CoPilot", "Serviço de Acessibilidade do Co-Pilot conectado com sucesso!")
        } catch (_: Exception) {}
    }

    fun showTestOverlay(offer: Offer, e: Evaluation) {
        if (::overlay.isInitialized) {
            val settings = store.settings()
            val platformKey = offer.source.lowercase().trim()
            val sig = offer.signature()
            overlay.show(
                source = offer.source,
                offer = offer,
                e = e,
                durationSeconds = settings.overlayDurationSeconds,
            ) {
                val dismissTime = System.currentTimeMillis()
                dismissedSignatures[platformKey] = sig
                dismissedPrices[platformKey] = offer.price
                dismissedUntil[platformKey] = dismissTime + 15000L
                android.util.Log.i("CoPilot", "Tarja de teste destruída ao toque do usuário.")
            }
            if (settings.saveScreenshots && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                captureScreenshot(offer.source, offer)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // Botão flutuante do tablet aparece/some conforme Configurações (celular pareado)
        if (System.currentTimeMillis() - lastButtonSyncAt > 15_000L) syncAddressButton()
        val pkg = event.packageName?.toString() ?: ""
        if (isOurApp(pkg)) return

        val settings = store.settings()
        tabletModeActive = settings.tabletSplitMode
        // Se a leitura de tarja foi desativada no app pelo motorista, fecha tudo e não processa nada!
        if (!settings.overlayEnabled) {
            if (::overlay.isInitialized && overlay.isShowing()) {
                overlay.hideAll()
                lastSignatures.clear()
                nullScansCount.clear()
            }
            return
        }

        val source = resolveSource(pkg)
        if (source != null && event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            // Diagnóstico de aceite/início/fim: textos de cada toque nas plataformas
            android.util.Log.d("CoPilot", "🖱 Toque em $source: ${event.text} desc=${event.contentDescription}")
        }
        if (source == null) {
            // Se o usuário foi para a tela inicial (Launcher), fecha todas as tarjas ativas
            if (isLauncher(pkg) && ::overlay.isInitialized && overlay.isShowing()) {
                overlay.hideAll()
                lastSignatures.clear()
                nullScansCount.clear()
            }
            return
        }

        // Verifica se a respectiva plataforma está ativada nas configurações
        if (source.equals("99", ignoreCase = true) && !settings.app99Enabled) return
        if (source.equals("Uber", ignoreCase = true) && !settings.uberEnabled) return
        if (source.equals("inDrive", ignoreCase = true) && !settings.inDriveEnabled) return

        val platformKey = source.lowercase().trim()

        if (platformKey == "uber" && event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED &&
            event.text.any { it.toString().trim().equals("Ficar offline", ignoreCase = true) }) {
            IdleWatcher.setOnline("Uber", false)
        }

        // 99 offline: toque (ex.: "Conectar"), troca de tela ou notificação da 99 libera a leitura na hora
        if (platformKey == "99" && (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED)) {
            offline99Until = 0L
        }

        // 1. DETECÇÃO IMEDIATA DE CLIQUE EM "RECUSAR" OU "ACEITAR" ("Tenho interesse", "X", etc):
        // Destrói a tarja no exato instante do toque (0ms) sem esperar o timer de scan!
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            lastUserClickAt[platformKey] = System.currentTimeMillis()
            // Caminho rápido SEM IPC: só os textos do próprio evento. Some com a tarja no mesmo instante.
            val clickTexts = ArrayList<String>().apply {
                event.text.forEach { add(it.toString()) }
                event.contentDescription?.let { add(it.toString()) }
            }
            val fastDecline = clickTexts.any { matchesDecline(it) }
            val fastAccept = !fastDecline && clickTexts.any { matchesAccept(it) }
            if ((fastDecline || fastAccept) && ::overlay.isInitialized && overlay.isShowing(source)) {
                overlay.hide(source)
            }
            // Verificação completa (nó, filhos, resource-id, tela de reserva) envolve IPC: thread de varredura.
            val clickCopy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                AccessibilityEvent(event)
            } else {
                @Suppress("DEPRECATION") AccessibilityEvent.obtain(event)
            }
            scanHandler.post { handleClick(source, platformKey, clickTexts, clickCopy) }
            if (fastDecline || fastAccept) return
        }

        // Aviso "Corrida aceita" (Toast/mensagem central sobre as janelas): o texto chega no próprio evento de
        // acessibilidade. É o sinal mais direto de aceite — a 99 (Flutter) nem gera evento de clique no card.
        if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val evText = (event.text.joinToString(" ") + " " + (event.contentDescription ?: "")).lowercase()
            if (isCanceledNotice(evText)) {
                android.util.Log.i("CoPilot", "📣 Aviso de cancelamento em $source: \"${evText.trim().take(80)}\"")
                val t = evText
                scanHandler.post { handleCanceled(source, t) }
            } else if (isAcceptedNotice(evText)) {
                android.util.Log.i("CoPilot", "📣 Aviso de aceite em $source: \"${evText.trim().take(80)}\"")
                val noticeTexts = listOf(evText)
                scanHandler.post { handleAcceptedNotice(source, noticeTexts) }
            }
        }

        // 2. ARQUITETURA PRINT-FIRST DEDICADA À 99 MOTORISTA:
        // Como o app da 99 é construído em Flutter e não expõe nós de texto na árvore de acessibilidade nativa,
        // o print da tela é a FONTE PRIMÁRIA E ABSOLUTA de todas as informações.
        // Captura a tela, grava o print visual e extrai os dados via OCR para alimentar o overlay.
        if (source.equals("99", ignoreCase = true) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val nowOcr = System.currentTimeMillis()
            val ocrDismissedUntil = dismissedUntil["99"] ?: 0L
            // 99 offline (botão "Conectar" na tela): sem oferta possível, lê só a cada 8 s. Qualquer toque na 99
            // (ex.: "Conectar"), troca de tela ou notificação dela libera a leitura NA HORA — uma oferta que chegue
            // logo depois de ficar online não pode esperar a pausa.
            if (nowOcr >= ocrDismissedUntil && nowOcr >= offline99Until) {
                if (!isScanning99Ocr && (nowOcr - last99OcrScanAt > 350L)) {
                    last99OcrScanAt = nowOcr
                    ocr99Handler.post { scan99ViaOcr(ocrBoundsFor("99")) }
                    // Se for notificação ou mudança de estado de janela da 99, agenda scan secundário para compensar a animação de subida do card
                    if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED ||
                        event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                        ocr99Handler.postDelayed({
                            if (!isScanning99Ocr) {
                                scan99ViaOcr(ocrBoundsFor("99"))
                            } else {
                                hasPending99Scan = true
                            }
                        }, 450L)
                    }
                } else if (isScanning99Ocr) {
                    hasPending99Scan = true
                }
            }
            return
        }

        // 2. Varredura com controle de carga da main thread:
        // - Sem tarja visível: no máximo 1 varredura completa a cada MIN_SCAN_GAP_MS (a 1ª é imediata, 0ms)
        // - Com tarja visível: no máximo 1 a cada 800ms (evita reiniciar a tarja e libera a UI para o toque)
        // Eventos descartados pelo throttle geram uma varredura final agendada, para nunca perder o estado final do card.
        val nowScan = System.currentTimeMillis()
        val minGap = if (::overlay.isInitialized && overlay.isShowing(source)) 800L else MIN_SCAN_GAP_MS
        val lastFull = lastFullScanAt[platformKey] ?: 0L
        if (nowScan - lastFull < minGap || scanInFlight[platformKey] == true) {
            scheduleTrailingScan(source, pkg, (minGap - (nowScan - lastFull)).coerceAtLeast(MIN_SCAN_GAP_MS))
            return
        }
        lastFullScanAt[platformKey] = nowScan
        // Cópia do evento: o original é reciclado ao retornar, e event.source é IPC (pode levar >1s)
        // — por isso o nó é obtido na thread de varredura, nunca aqui na main thread.
        val eventCopy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            AccessibilityEvent(event)
        } else {
            @Suppress("DEPRECATION") AccessibilityEvent.obtain(event)
        }
        scanInFlight[platformKey] = true
        scanHandler.post {
            try {
                val eventNode = try { eventCopy.source } catch (_: Exception) { null }
                performScan(source, pkg, eventNode)
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro na varredura de $source: ${e.message}")
            } finally {
                scanInFlight[platformKey] = false
            }
        }
    }

    private fun scheduleTrailingScan(source: String, pkg: String, delayMs: Long) {
        val platformKey = source.lowercase().trim()
        if (pendingTrailingScans.containsKey(platformKey)) return
        val runnable = Runnable {
            pendingTrailingScans.remove(platformKey)
            if (!::overlay.isInitialized || !store.settings().overlayEnabled) return@Runnable
            lastFullScanAt[platformKey] = System.currentTimeMillis()
            scanInFlight[platformKey] = true
            try {
                performScan(source, pkg, null)
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro na varredura agendada de $source: ${e.message}")
            } finally {
                scanInFlight[platformKey] = false
            }
        }
        pendingTrailingScans[platformKey] = runnable
        scanHandler.postDelayed(runnable, delayMs.coerceAtLeast(16L))
    }

    /** Varredura completa da plataforma (nó do evento -> janela ativa -> todas as janelas do app). */
    private fun performScan(source: String, pkg: String, eventNode: AccessibilityNodeInfo?) {
        val settings = store.settings()
        val platformKey = source.lowercase().trim()
        val isShowing = ::overlay.isInitialized && overlay.isShowing(source)
        val now = System.currentTimeMillis()

        // 2. Coleta de textos e extração com hierarquia de 3 níveis em cascata:
        var offer: Offer? = null
        val texts = ArrayList<String>(128)
        var detectedBounds: Rect? = null

        // Nível 1: Nó raiz do próprio evento (<1ms fast path)
        if (eventNode != null) {
            try {
                var p: AccessibilityNodeInfo? = eventNode
                while (p?.parent != null) {
                    p = p.parent
                }
                val pPkg = p?.packageName?.toString() ?: ""
                val isValidPkg = pPkg.isEmpty() || pPkg == pkg || isSameApp(pPkg, source)
                if (p != null && isValidPkg && !isOurApp(pPkg)) {
                    collect(p, texts, 0)
                    if (texts.isNotEmpty()) {
                        offer = OfferParser.parse(texts, source)
                        if (offer != null) {
                            val r = Rect()
                            p.getBoundsInScreen(r)
                            if (r.width() >= dp(180) && r.height() >= dp(180)) {
                                detectedBounds = r
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        // Nível 2: Se o nó do evento não continha a oferta completa, busca na janela ativa (<2ms)
        if (offer == null) {
            val activeRoot = rootInActiveWindow
            if (activeRoot != null) {
                val rootPkg = activeRoot.packageName?.toString() ?: ""
                val isValidPkg = rootPkg.isEmpty() || rootPkg == pkg || isSameApp(rootPkg, source)
                if (isValidPkg && !isOurApp(rootPkg)) {
                    texts.clear()
                    collect(activeRoot, texts, 0)
                    if (texts.isNotEmpty()) {
                        offer = OfferParser.parse(texts, source)
                        if (offer != null) {
                            val r = Rect()
                            activeRoot.getBoundsInScreen(r)
                            if (r.width() >= dp(180) && r.height() >= dp(180)) {
                                detectedBounds = r
                            }
                        }
                    }
                }
            }
        }

        // Nível 3: Janelas do sistema (ignora janelas de sistema ou handles multi-window menores que 180dp)
        if (offer == null) {
            texts.clear()
            val collectedRoots = HashSet<Int>()
            val allSourceTexts = ArrayList<String>(256)
            var bestBounds: Rect? = null
            try {
                val minWin = minWindowSizePx()
                for (window in windows) {
                    val r = Rect()
                    window.getBoundsInScreen(r)
                    if (r.width() < minWin || r.height() < minWin) continue

                    val root = window.root ?: continue
                    val rootPkg = root.packageName?.toString() ?: ""
                    if (isOurApp(rootPkg)) continue
                    if (rootPkg.isNotEmpty() && !isSameApp(rootPkg, source)) continue
                    if (!collectedRoots.add(root.hashCode())) continue

                    if (bestBounds == null) bestBounds = r

                    val winTexts = ArrayList<String>(128)
                    collect(root, winTexts, 0)
                    if (winTexts.isNotEmpty()) {
                        allSourceTexts.addAll(winTexts)
                        if (texts.isEmpty()) {
                            texts.addAll(winTexts)
                        }
                        val parsed = OfferParser.parse(winTexts, source)
                        if (parsed != null) {
                            offer = parsed
                            detectedBounds = r
                            texts.clear()
                            texts.addAll(winTexts)
                            break
                        }
                    }
                }

                // Se nenhuma janela isolada conteve a oferta completa, tenta com a soma de todas as janelas do app:
                if (offer == null && allSourceTexts.isNotEmpty()) {
                    val parsed = OfferParser.parse(allSourceTexts, source)
                    if (parsed != null) {
                        offer = parsed
                        detectedBounds = bestBounds
                        texts.clear()
                        texts.addAll(allSourceTexts)
                    } else if (texts.isEmpty()) {
                        texts.addAll(allSourceTexts)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro no Nível 3 (windows): ${e.message}")
            }
        }

        // Lista do Descubra da Uber (reservas agendadas) visível
        if (offer == null && source.equals("Uber", ignoreCase = true) && isUberDescubraList(texts)) {
            uberDescubraSeenAt = now
        }

        // Regra de Exclusão: Telas de Reserva (Uber Reserve / Próxima reserva / Viagens reservadas)
        // Telas de reservas não devem exibir overlay nem ser tratadas como corridas ativas/embarque!
        // Apenas aplica se nenhuma oferta instantânea foi detectada e a tela é comprovadamente de corrida agendada:
        if (offer == null && isReservaScreen(texts)) {
            if (now - lastDebugLogAt > 2000L) {
                lastDebugLogAt = now
                android.util.Log.i("CoPilot", "Tela de corrida agendada/reserva detectada em $source. Ignorando.")
            }
            if (::overlay.isInitialized && overlay.isShowing(source)) {
                overlay.hide(source)
                lastSignatures.remove(platformKey)
            }
            return
        }

        // 3. Controle Especial de Espera do inDrive (3 segundos para ajuste de zoom pelo motorista):
        // Quando uma corrida é selecionada no inDrive, o mapa inicializa e o motorista usa o botão de zoom
        // para enquadrar os dois retângulos (Embarque azul e Viagem verde). Aguardamos 3s para leitura estável.
        if (source.equals("inDrive", ignoreCase = true)) {
            val inDriveKey = extractInDriveRideKey(texts)
            if (inDriveKey != null) {
                if (inDriveKey != currentInDriveRideKey) {
                    currentInDriveRideKey = inDriveKey
                    inDriveRideSelectedAt = now
                    // Nova seleção (inclusive reabrir a mesma corrida): novas tentativas de OCR recomeçam do zero
                    inDriveOcrRetryKey = null
                    inDriveOcrRetries = 0
                    android.util.Log.i("CoPilot", "Nova corrida inDrive selecionada ($inDriveKey). Aguardando 3s para ajuste do zoom...")

                    inDrivePendingScanRunnable?.let { scanHandler.removeCallbacks(it) }
                    val runnable = Runnable {
                        android.util.Log.i("CoPilot", "3s decorridos após seleção da corrida no inDrive. Escaneando com pinos estabilizados...")
                        inDrivePendingScanRunnable = null
                        scanInDriveNow()
                    }
                    inDrivePendingScanRunnable = runnable
                    scanHandler.postDelayed(runnable, 3000L)
                }

                // Se ainda estamos dentro da janela de 3s para o motorista ajustar o zoom:
                if (now - inDriveRideSelectedAt < 3000L) {
                    return
                }
            } else {
                // Não está com corrida selecionada (voltou para a lista geral)
                if (currentInDriveRideKey != null) {
                    currentInDriveRideKey = null
                    inDrivePendingScanRunnable?.let { scanHandler.removeCallbacks(it) }
                    inDrivePendingScanRunnable = null
                    if (isShowing) {
                        overlay.hide("inDrive")
                    }
                }
            }
        }

        // Log de diagnóstico detalhado para monitoramento live via Logcat
        if (offer != null) {
            android.util.Log.i("CoPilot", "✅ Oferta detectada em $source: R$ ${offer.price}, ${(offer.tripKm + offer.pickupKm)}km, ${(offer.tripMin + offer.pickupMin)}min, rating=${offer.rating}")
        } else if (texts.isNotEmpty() && (now - lastDebugLogAt > 1000L) &&
            lastScanLogSig[platformKey] != texts.take(12).hashCode()) {
            // Só registra quando o conteúdo muda (o buffer de 5 MB do logcat se esgotava em menos de 1h)
            lastDebugLogAt = now
            lastScanLogSig[platformKey] = texts.take(12).hashCode()
            android.util.Log.i("CoPilot", "🔍 Scan $source (${texts.size} textos): ${texts.take(12)}")
        }

        // Se após todos os níveis nenhuma oferta foi identificada:
        if (offer == null) {
            // Suporte especial para cards da Uber em animação / leitura parcial:
            // Se detectamos o cabeçalho do card sem os trechos completos, agenda varredura rápida em 150ms:
            if (source.equals("Uber", ignoreCase = true)) {
                checkUberPartialScan(source, texts, detectedBounds ?: findPlatformWindowBounds("Uber"))
            }

            // Suporte visual ao inDrive:
            // Como os retângulos de embarque e viagem do Google Maps são desenhados diretamente no Canvas
            // e não expostos na árvore de acessibilidade, aciona OCR imediato da tela quando os 3s de zoom já passaram
            // e uma corrida está ativamente selecionada:
            if (source.equals("inDrive", ignoreCase = true) && currentInDriveRideKey != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val nowOcr = System.currentTimeMillis()
                val ocrDismissedUntil = dismissedUntil["indrive"] ?: 0L
                if (nowOcr >= ocrDismissedUntil && (nowOcr - inDriveRideSelectedAt >= 3000L) && !isScanningInDriveOcr && (nowOcr - lastInDriveOcrScanAt > 1500L)) {
                    lastInDriveOcrScanAt = nowOcr
                    scanInDriveViaOcr(if (tabletModeActive) ocrBoundsFor("inDrive") else (detectedBounds ?: findPlatformWindowBounds("inDrive")))
                }
            }

            // Se a tela atual é a tela de corrida ativa / a caminho / embarque, marca a oferta anterior como aceita
            val isInDrive = source.equals("inDrive", ignoreCase = true)
            // Cancelamento (motorista ou passageiro) em qualquer plataforma
            val joinedLower = texts.joinToString(" | ").lowercase()
            if (isCanceledNotice(joinedLower)) handleCanceled(source, joinedLower)
            if (!source.equals("inDrive", ignoreCase = true)) fillStopFromNavHeader(source, texts)
            // Depois do "Encerrar/Finalizar": guarda no diário o que a tela mostra por 2 min — se a avaliação não for
            // reconhecida, o texto real fica registrado para ajustar a regra
            if (System.currentTimeMillis() - (lastFinishTapAt[platformKey] ?: 0L) < 120_000L) {
                val snap = texts.take(30).joinToString(" | ")
                if (snap != lastPostFinishSnapshot[platformKey]) {
                    lastPostFinishSnapshot[platformKey] = snap
                    val rated = texts.any { OfferParser.isPassengerRatingRequest(it) }
                    DiagLog.log("POS-FIM", "$source${if (rated) " [avaliação reconhecida]" else ""}: ${snap.take(600)}")
                }
            }
            if (source.equals("Uber", ignoreCase = true)) {
                logUberTripScreen(texts)
                OfferParser.uberDayEarnings(texts)?.let { v ->
                    if (v != lastUberEarnings) {
                        lastUberEarnings = v
                        ioExecutor.execute {
                            try {
                                store.onDayEarnings("Uber", v)?.let { (delta, t) ->
                                    DiagLog.log("GANHOS", "Uber: ganhos de hoje R$ ${"%.2f".format(v)} (+R$ ${"%.2f".format(delta)}) → ${if (t != null) "corrida ${Store.formatDateTime(t)} confirmada REALIZADA (paga)" else "nenhuma corrida aceita com esse valor (gorjeta/ajuste?)"}")
                                }
                            } catch (_: Exception) {}
                        }
                    }
                }
                if (joinedLower.contains("você está online") || joinedLower.contains("voce esta online") ||
                    joinedLower.contains("procurando viagens")) IdleWatcher.setOnline("Uber", true)
                else if (joinedLower.contains("você está offline") || joinedLower.contains("voce esta offline")) IdleWatcher.setOnline("Uber", false)
            }
            if (joinedLower.contains("aconteceu alguma coisa")) {
                lastCancelFlowAt[source.lowercase().trim()] = System.currentTimeMillis()
            }
            // Chegada ao embarque pode aparecer em qualquer tela da corrida (ex: Uber "Embarque em ...")
            if (isArrivedScreen(texts)) handleArrivedScreen(source)
            // Pedido do PIN do passageiro (Uber/99): substitui "Iniciar viagem" — é o INÍCIO da viagem
            if (!isInDrive && texts.any { OfferParser.isPinRequest(it) }) handlePinRequest(source, texts)
            if (isTripEndedScreen(texts, source)) {
                handleTripEndedScreen(source)
                if (isInDrive) inDriveFinishButtonSeenAt = 0L
            } else if (isTripInProgressScreen(texts, source)) {
                if (isInDrive && texts.any { val t = it.lowercase().trim(); t == "viagem concluída" || t == "viagem concluida" }) {
                    inDriveFinishButtonSeenAt = now
                }
                handleTripInProgressScreen(source)
            } else if (isTripActiveScreen(texts, source)) {
                handleTripActiveScreen(source, texts)
            } else if (isInDrive && inDriveFinishButtonSeenAt > 0L && now - inDriveFinishButtonSeenAt < 20 * 60_000L &&
                isInDriveIdleScreen(texts)) {
                // Encerramento automático do inDrive (barra decrescente "Viagem concluída"): a tela da corrida
                // deu lugar à lista de pedidos / avaliação
                // Não é fim: o fim só vale com o pedido de avaliação do passageiro
                DiagLog.log("FIM", "inDrive saiu da tela da corrida após \"Viagem concluída\": aguardando o pedido de avaliação")
                inDriveFinishButtonSeenAt = 0L
            }

            val count = (nullScansCount[platformKey] ?: 0) + 1
            nullScansCount[platformKey] = count
            // Libera lastSignatures só quando a oferta sumiu da tela por OFFER_GONE_RELEASE_MS seguidos
            // (ex: redespacho da Uber). Contar leituras falhava: leituras parciais durante a animação do card
            // somavam 5 em ~0,6s e a mesma oferta piscava/reabria a cada ~2s.
            val seenAt = lastOfferSeenAt[platformKey] ?: 0L
            // inDrive: a oferta é lida por OCR — a árvore de acessibilidade nunca a "vê". Enquanto a mesma
            // corrida continuar selecionada, não libera (antes a tarja reabria a cada ~5s para a mesma corrida).
            val inDriveRideStillSelected = source.equals("inDrive", ignoreCase = true) && currentInDriveRideKey != null
            if (count >= 5 && now - seenAt >= OFFER_GONE_RELEASE_MS && !inDriveRideStillSelected) {
                lastSignatures.remove(platformKey)
                nullScansCount[platformKey] = 0
            }
            return
        }

        handleDetectedOffer(source, offer, detectedBounds)
    }

    private fun scanInDriveNow() {
        if (!store.settings().overlayEnabled || !store.settings().inDriveEnabled) return
        // Em tela dividida o inDrive normalmente NÃO é a janela ativa (o foco fica no outro app):
        // nesse caso segue direto para a busca em todas as janelas, em vez de desistir em silêncio.
        val activeRoot = rootInActiveWindow
        val activeIsInDrive = activeRoot != null && isSameApp(activeRoot.packageName?.toString() ?: "", "inDrive")

        val texts = ArrayList<String>(128)
        var detectedBounds: Rect? = null
        var offer: Offer? = null
        if (activeIsInDrive) {
            collect(activeRoot, texts, 0)
            offer = if (texts.isNotEmpty()) OfferParser.parse(texts, "inDrive") else null
        }
        if (offer != null) {
            val r = Rect()
            activeRoot!!.getBoundsInScreen(r)
            if (r.width() >= dp(180) && r.height() >= dp(180)) {
                detectedBounds = r
            }
        } else {
            val collectedRoots = HashSet<Int>()
            val minWin = minWindowSizePx()
            for (window in windows) {
                val r = Rect()
                window.getBoundsInScreen(r)
                if (r.width() < minWin || r.height() < minWin) continue
                val root = window.root ?: continue
                val p = root.packageName?.toString() ?: ""
                if (!isSameApp(p, "inDrive") || !collectedRoots.add(root.hashCode())) continue
                val winTexts = ArrayList<String>(128)
                collect(root, winTexts, 0)
                if (winTexts.isNotEmpty()) {
                    val parsed = OfferParser.parse(winTexts, "inDrive")
                    if (parsed != null) {
                        offer = parsed
                        detectedBounds = r
                        texts.clear()
                        texts.addAll(winTexts)
                        break
                    }
                }
            }
        }

        if (offer != null) {
            android.util.Log.i("CoPilot", "✅ Oferta inDrive lida após os 3s de zoom: R$ ${offer.price}, ${(offer.pickupKm + offer.tripKm)}km, ${(offer.pickupMin + offer.tripMin)}min")
            handleDetectedOffer("inDrive", offer, detectedBounds)
        } else {
            android.util.Log.i("CoPilot", "Pinos do inDrive desenhados no canvas do mapa. Acionando OCR na tela...")
            scanInDriveViaOcr(if (tabletModeActive) ocrBoundsFor("inDrive") else (detectedBounds ?: findPlatformWindowBounds("inDrive")))
        }
    }

    private fun checkUberPartialScan(source: String, texts: List<String>, bounds: Rect?) {
        if (!source.equals("Uber", ignoreCase = true)) return
        val joined = texts.joinToString(" | ")
        val hasCategory = Regex("""\b(uberx|comfort|black|flash|prioridade|exclusivo|radar)\b""", RegexOption.IGNORE_CASE).containsMatchIn(joined)
        val hasPriceOrEst = joined.contains("R$") || joined.contains("Est. de", ignoreCase = true)
        if (hasCategory && hasPriceOrEst) {
            val now = System.currentTimeMillis()
            if (now - lastUberPartialScanAt > 800L) {
                lastUberPartialScanAt = now
                android.util.Log.i("CoPilot", "Card Uber em animação/leitura parcial detectado (${texts.size} textos). Agendando varredura rápida em 150ms...")
                uberPendingScanRunnable?.let { scanHandler.removeCallbacks(it) }
                val runnable = Runnable {
                    uberPendingScanRunnable = null
                    scanUberNow(bounds)
                }
                uberPendingScanRunnable = runnable
                scanHandler.postDelayed(runnable, 150L)
            }
        }
    }

    private fun scanUberNow(targetBounds: Rect?) {
        if (!::overlay.isInitialized) return
        val settings = store.settings()
        if (!settings.overlayEnabled || !settings.uberEnabled) return

        var offer: Offer? = null
        val texts = ArrayList<String>(128)
        var detectedBounds = targetBounds

        val activeRoot = rootInActiveWindow
        if (activeRoot != null) {
            val rootPkg = activeRoot.packageName?.toString() ?: ""
            if (isSameApp(rootPkg, "Uber") && !isOurApp(rootPkg)) {
                collect(activeRoot, texts, 0)
                if (texts.isNotEmpty()) {
                    offer = OfferParser.parse(texts, "Uber")
                    if (offer != null) {
                        val r = Rect()
                        activeRoot.getBoundsInScreen(r)
                        if (r.width() >= dp(180) && r.height() >= dp(180)) {
                            detectedBounds = r
                        }
                    }
                }
            }
        }

        if (offer == null) {
            val collectedRoots = HashSet<Int>()
            val allSourceTexts = ArrayList<String>(256)
            val minWin = minWindowSizePx()
            for (window in windows) {
                val r = Rect()
                window.getBoundsInScreen(r)
                if (r.width() < minWin || r.height() < minWin) continue
                val root = window.root ?: continue
                val p = root.packageName?.toString() ?: ""
                if (!isSameApp(p, "Uber") || isOurApp(p) || !collectedRoots.add(root.hashCode())) continue

                if (detectedBounds == null) detectedBounds = r

                val winTexts = ArrayList<String>(128)
                collect(root, winTexts, 0)
                if (winTexts.isNotEmpty()) {
                    allSourceTexts.addAll(winTexts)
                    val parsed = OfferParser.parse(winTexts, "Uber")
                    if (parsed != null) {
                        offer = parsed
                        detectedBounds = r
                        texts.clear()
                        texts.addAll(winTexts)
                        break
                    }
                }
            }

            if (offer == null && allSourceTexts.isNotEmpty()) {
                val parsed = OfferParser.parse(allSourceTexts, "Uber")
                if (parsed != null) {
                    offer = parsed
                    texts.clear()
                    texts.addAll(allSourceTexts)
                }
            }
        }

        if (offer != null) {
            android.util.Log.i("CoPilot", "✅ Oferta Uber detectada via varredura pós-animação (+150ms): R$ ${offer.price}, ${(offer.pickupKm + offer.tripKm)}km, ${(offer.pickupMin + offer.tripMin)}min")
            handleDetectedOffer("Uber", offer, detectedBounds)
        }
    }

    private enum class InDriveBubbleType { BLUE_PICKUP, LIME_TRIP, UNKNOWN }

    /**
     * Detecta se um balão do mapa no inDrive é o balão azul de Embarque (Ponto A)
     * ou o balão verde-limão de Viagem (Ponto B), amostrando pixels do fundo.
     */
    private fun detectBubbleType(bitmap: Bitmap, box: Rect?): InDriveBubbleType {
        if (box == null || bitmap.isRecycled) return InDriveBubbleType.UNKNOWN

        val pad = 12
        val left = (box.left - pad).coerceIn(0, bitmap.width - 1)
        val right = (box.right + pad).coerceIn(0, bitmap.width - 1)
        val top = (box.top - pad).coerceIn(0, bitmap.height - 1)
        val bottom = (box.bottom + pad).coerceIn(0, bitmap.height - 1)

        if (right <= left || bottom <= top) return InDriveBubbleType.UNKNOWN

        var blueVotes = 0
        var limeVotes = 0
        val hsv = FloatArray(3)

        val stepX = ((right - left) / 12).coerceAtLeast(1)
        val stepY = ((bottom - top) / 12).coerceAtLeast(1)

        for (x in left..right step stepX) {
            for (y in top..bottom step stepY) {
                val pixel = bitmap.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)

                Color.colorToHSV(pixel, hsv)
                val hue = hsv[0]
                val sat = hsv[1]
                val value = hsv[2]

                // Balão Azul (Ponto A - Embarque)
                if ((hue in 190f..255f && sat >= 0.30f && value >= 0.30f) || (b >= 120 && b > r * 1.25 && b > g)) {
                    blueVotes++
                }
                // Balão Verde-Limão (Ponto B - Viagem)
                else if ((hue in 60f..135f && sat >= 0.30f && value >= 0.30f) || (g >= 120 && r >= 90 && b < 120 && g > b * 1.3)) {
                    limeVotes++
                }
            }
        }

        return when {
            blueVotes >= 4 && blueVotes > limeVotes * 1.5 -> InDriveBubbleType.BLUE_PICKUP
            limeVotes >= 4 && limeVotes > blueVotes * 1.5 -> InDriveBubbleType.LIME_TRIP
            else -> InDriveBubbleType.UNKNOWN
        }
    }

    private fun scanInDriveViaOcr(bounds: Rect?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (bounds == null || bounds.isEmpty) return
        if (isScanningInDriveOcr) return
        isScanningInDriveOcr = true

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshotResult: ScreenshotResult) {
                        val hwBuffer = screenshotResult.hardwareBuffer
                        val colorSpace = screenshotResult.colorSpace
                        val bitmap = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                        if (bitmap != null) {
                            ioExecutor.execute {
                                try {
                                    val croppedBitmap: Bitmap = if (bounds != null && !bounds.isEmpty) {
                                        val left = bounds.left.coerceIn(0, bitmap.width)
                                        val top = bounds.top.coerceIn(0, bitmap.height)
                                        val width = bounds.width().coerceAtMost(bitmap.width - left)
                                        val height = bounds.height().coerceAtMost(bitmap.height - top)
                                        if (width > 50 && height > 50) {
                                            Bitmap.createBitmap(bitmap, left, top, width, height)
                                        } else bitmap
                                    } else bitmap

                                    val softwareBitmap = croppedBitmap.copy(Bitmap.Config.ARGB_8888, true)
                                    if (croppedBitmap !== bitmap) {
                                        croppedBitmap.recycle()
                                    }
                                    // Não ler a própria tarja do Amigão que está sobre o mapa
                                    maskOwnOverlays(softwareBitmap, if (croppedBitmap !== bitmap) bounds else null)

                                    val image = InputImage.fromBitmap(softwareBitmap, 0)
                                    textRecognizer.process(image)
                                        .addOnSuccessListener(ioExecutor) { visionText ->
                                            val ocrTexts = ArrayList<String>()
                                            for (block in visionText.textBlocks) {
                                                for (line in block.lines) {
                                                    val t = line.text.trim()
                                                    if (t.isNotEmpty() && !isOwnOverlayText(t)) ocrTexts.add(t)
                                                }
                                            }

                                            // Identificação por cor dos balões do mapa no inDrive:
                                            // Balão Azul (círculo com ponto A) = Embarque (Pickup)
                                            // Balão Verde-Limão (círculo com ponto B) = Viagem (Trip)
                                            var blueLeg: Pair<Double, Int>? = null
                                            var limeLeg: Pair<Double, Int>? = null

                                            // 1º: pareia tempo+distância pela POSIÇÃO na tela (distância logo abaixo do tempo) e
                                            // decide o embarque pelo "~X km" do card e pela cor do balão
                                            var legsVia = "antigo"
                                            var geoAddresses: List<String> = emptyList()
                                            try {
                                                val wordLines = visionText.textBlocks.flatMap { b -> b.lines }.map { ln ->
                                                    ln.elements.mapNotNull { e ->
                                                        val bx = e.boundingBox ?: return@mapNotNull null
                                                        OfferParser.OcrWord(e.text, bx.left, bx.top, bx.right, bx.bottom)
                                                    }
                                                }
                                                // Endereços do card (embarque … destino) pela posição: alimentam os botões de mapa
                                                geoAddresses = OfferParser.extractInDriveAddressesByGeometry(wordLines, softwareBitmap.width)
                                                // 1ª regra: a COR do fundo de cada "N min"/"X km" — azul = embarque, verde-limão = viagem
                                                val legTokens = OfferParser.inDriveLegTokens(wordLines)
                                                val tokenColors = legTokens.map { tk ->
                                                    when (detectBubbleType(softwareBitmap, Rect(tk.nl, tk.nt, tk.nr, tk.nb))) {
                                                        InDriveBubbleType.BLUE_PICKUP -> 'B'
                                                        InDriveBubbleType.LIME_TRIP -> 'L'
                                                        else -> null
                                                    }
                                                }
                                                val byColor = OfferParser.assignInDriveLegsByColor(legTokens, tokenColors)
                                                if (byColor != null) {
                                                    blueLeg = byColor.first
                                                    limeLeg = byColor.second
                                                    legsVia = "cor"
                                                }
                                                val bubbles = if (byColor != null) emptyList() else OfferParser.pairInDriveBubbles(wordLines)
                                                if (bubbles.size == 2) {
                                                    val hints = bubbles.map { bl ->
                                                        when (detectBubbleType(softwareBitmap, Rect(bl.left, bl.top, bl.right, bl.bottom))) {
                                                            InDriveBubbleType.BLUE_PICKUP -> 'B'
                                                            InDriveBubbleType.LIME_TRIP -> 'L'
                                                            else -> null
                                                        }
                                                    }
                                                    val cardKm = OfferParser.inDriveCardPickupKmFromOcr(ocrTexts.joinToString(" | "))
                                                    val assigned = OfferParser.assignInDriveLegs(bubbles.map { it.km to it.min }, hints, cardKm)
                                                    if (assigned != null) {
                                                        blueLeg = assigned.first
                                                        limeLeg = assigned.second
                                                        legsVia = "posição (card ~${cardKm ?: "?"} km, cores $hints)"
                                                    }
                                                }
                                            } catch (e: Exception) {
                                                android.util.Log.w("CoPilot", "Pareamento dos balões inDrive falhou: ${e.message}")
                                            }

                                            if (blueLeg == null || limeLeg == null) for (block in visionText.textBlocks) {
                                                val leg = OfferParser.extractLeg(block.text)
                                                if (leg != null) {
                                                    val bType = detectBubbleType(softwareBitmap, block.boundingBox)
                                                    if (bType == InDriveBubbleType.BLUE_PICKUP && blueLeg == null) {
                                                        blueLeg = leg
                                                    } else if (bType == InDriveBubbleType.LIME_TRIP && limeLeg == null) {
                                                        limeLeg = leg
                                                    }
                                                }
                                            }

                                            if (blueLeg == null || limeLeg == null) {
                                                for (block in visionText.textBlocks) {
                                                    for (line in block.lines) {
                                                        val leg = OfferParser.extractLeg(line.text)
                                                        if (leg != null) {
                                                            val bType = detectBubbleType(softwareBitmap, line.boundingBox)
                                                            if (bType == InDriveBubbleType.BLUE_PICKUP && blueLeg == null) {
                                                                blueLeg = leg
                                                            } else if (bType == InDriveBubbleType.LIME_TRIP && limeLeg == null) {
                                                                limeLeg = leg
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            // Cor dos balões não identificada: pareia tempo+km pelo BLOCO do balão (não pela
                                            // ordem das linhas do OCR, que invertia embarque e viagem) e decide o embarque
                                            // pelo "~X km" do card
                                            if (blueLeg == null || limeLeg == null) {
                                                val bubbleLegs = visionText.textBlocks.mapNotNull { b ->
                                                    val t = b.text
                                                    if (Regex("""\d\s*min""", RegexOption.IGNORE_CASE).containsMatchIn(t) &&
                                                        Regex("""\d\s*(km|m)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t) &&
                                                        !t.contains("/km")) OfferParser.extractLeg(t) else null
                                                }
                                                OfferParser.assignInDriveBubbleLegs(bubbleLegs, ocrTexts.joinToString(" | "))?.let { (p, t) ->
                                                    blueLeg = p
                                                    limeLeg = t
                                                    android.util.Log.i("CoPilot", "📍 Pinos inDrive pareados por bloco: embarque ${p.first}km/${p.second}min, viagem ${t.first}km/${t.second}min")
                                                }
                                            }

                                            if (blueLeg != null && limeLeg != null) {
                                                android.util.Log.i("CoPilot", "🎨 Balões do mapa inDrive detectados: Azul (Embarque A)=${blueLeg.first}km/${blueLeg.second}min | Verde-Limão (Viagem B)=${limeLeg.first}km/${limeLeg.second}min")
                                            }

                                            if (ocrTexts.isNotEmpty()) {
                                                android.util.Log.i("CoPilot", "🔍 inDrive OCR (${ocrTexts.size} textos): ${ocrTexts.take(15)}")
                                                var parsedOffer = OfferParser.parse(
                                                    texts = ocrTexts,
                                                    source = "inDrive",
                                                    explicitPickupKm = blueLeg?.first,
                                                    explicitPickupMin = blueLeg?.second,
                                                    explicitTripKm = limeLeg?.first,
                                                    explicitTripMin = limeLeg?.second,
                                                    inDriveSelectionConfirmed = currentInDriveRideKey != null,
                                                )
                                                if (parsedOffer != null && geoAddresses.size >= 2) {
                                                    parsedOffer = parsedOffer.copy(
                                                        pickupAddress = geoAddresses.first(),
                                                        dropoffAddress = geoAddresses.last(),
                                                        stopAddresses = geoAddresses.subList(1, geoAddresses.size - 1).toList(),
                                                    )
                                                }
                                                val diagLine = if (parsedOffer != null) {
                                                    "OFERTA R$ ${parsedOffer.price} emb ${parsedOffer.pickupKm}km/${parsedOffer.pickupMin}min + viagem ${parsedOffer.tripKm}km/${parsedOffer.tripMin}min via $legsVia | endereços $geoAddresses"
                                                } else "DESCARTADA (${OfferParser.lastRejectReason ?: "leitura parcial"})"
                                                if (diagLine != lastInDriveDiagLine) {
                                                    lastInDriveDiagLine = diagLine
                                                    DiagLog.log("inDrive-OCR", "$diagLine | ${ocrTexts.take(40)}")
                                                }
                                                if (parsedOffer != null) {
                                                    android.util.Log.i("CoPilot", "✅ Oferta inDrive lida via OCR com sucesso: R$ ${parsedOffer.price}, ${(parsedOffer.pickupKm + parsedOffer.tripKm)}km, ${(parsedOffer.pickupMin + parsedOffer.tripMin)}min")
                                                    // Tarja primeiro; o print em disco vem depois
                                                    offerHandler.post {
                                                        handleDetectedOffer("inDrive", parsedOffer, bounds)
                                                    }
                                                    val settings = store.settings()
                                                    // Um print por oferta: antes a mesma oferta parada na tela gerava um arquivo a cada ~2 s
                                                    val samePrint = parsedOffer.signature() == lastCapturedSignature &&
                                                        System.currentTimeMillis() - lastScreenshotTime < 90_000L
                                                    if (settings.saveScreenshots && !samePrint) {
                                                        try {
                                                            val savedUri = ScreenshotHelper.saveBitmap(
                                                                this@OfferAccessibilityService,
                                                                softwareBitmap,
                                                                "inDrive",
                                                                parsedOffer
                                                            )
                                                            lastCapturedSignature = parsedOffer.signature()
                                                            lastScreenshotTime = System.currentTimeMillis()
                                                            android.util.Log.i("CoPilot", "Screenshot da oferta inDrive (OCR) salvo: $savedUri")
                                                        } catch (e: Exception) {
                                                            android.util.Log.w("CoPilot", "Erro ao salvar screenshot inDrive OCR: ${e.message}")
                                                        }
                                                    }
                                                } else {
                                                    android.util.Log.w("CoPilot", "inDrive OCR: leitura parcial ou incompleta dos 2 pinos")
                                                    scheduleInDriveOcrRetry()
                                                }
                                            }
                                            softwareBitmap.recycle()
                                            isScanningInDriveOcr = false
                                        }
                                        .addOnFailureListener(ioExecutor) {
                                            softwareBitmap.recycle()
                                            isScanningInDriveOcr = false
                                        }
                                } catch (e: Exception) {
                                    isScanningInDriveOcr = false
                                } finally {
                                    hwBuffer.close()
                                }
                            }
                        } else {
                            hwBuffer.close()
                            isScanningInDriveOcr = false
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        isScanningInDriveOcr = false
                        android.util.Log.w("CoPilot", "Falha no takeScreenshot do inDrive (código $errorCode)")
                    }
                }
            )
        } catch (e: Exception) {
            isScanningInDriveOcr = false
            android.util.Log.w("CoPilot", "Falha na chamada takeScreenshot para inDrive: ${e.message}")
        }
    }

    @Volatile
    private var offline99Until = 0L
    /** Último estado lido da 99: true com "Conectar" na tela, false ao ver "Buscando". */
    @Volatile
    private var is99Offline = false
    @Volatile
    private var lastInDriveDiagLine: String? = null
    @Volatile
    private var inDriveOcrRetryKey: String? = null
    @Volatile
    private var inDriveOcrRetries = 0
    @Volatile
    private var inDriveRecordedFromCardKey: String? = null

    /**
     * Leitura parcial dos pinos (mapa ainda desenhando): tenta de novo sozinho, sem depender de novos
     * eventos do inDrive — com o mapa parado quase não chegam eventos e a tarja demorava ~20s.
     */
    private fun scheduleInDriveOcrRetry() {
        val key = currentInDriveRideKey ?: return
        if (key != inDriveOcrRetryKey) {
            inDriveOcrRetryKey = key
            inDriveOcrRetries = 0
        }
        if (inDriveOcrRetries >= INDRIVE_OCR_MAX_RETRIES) {
            recordInDriveFromCard(key)
            return
        }
        inDriveOcrRetries++
        val attempt = inDriveOcrRetries
        scanHandler.postDelayed({
            if (currentInDriveRideKey != key) return@postDelayed
            if (System.currentTimeMillis() < (dismissedUntil["indrive"] ?: 0L)) return@postDelayed
            if (::overlay.isInitialized && overlay.isShowing("inDrive")) return@postDelayed
            if (isScanningInDriveOcr) return@postDelayed
            android.util.Log.i("CoPilot", "inDrive OCR: nova tentativa $attempt/$INDRIVE_OCR_MAX_RETRIES")
            lastInDriveOcrScanAt = System.currentTimeMillis()
            scanInDriveViaOcr(if (tabletModeActive) ocrBoundsFor("inDrive") else findPlatformWindowBounds("inDrive"))
        }, INDRIVE_OCR_RETRY_MS)
    }

    /**
     * OCR não leu os pinos (tempo/distância) após todas as tentativas: grava a oferta no histórico com os dados
     * do card tocado (valor, ~km do embarque, R$/km, nota, endereços), para não perder ofertas sem aceite.
     * Minutos desconhecidos ficam em branco (R$/hora não é inventado).
     */
    private fun recordInDriveFromCard(rideKey: String) {
        val pending = pendingInDriveRide ?: return
        if (System.currentTimeMillis() - pending.at > 5 * 60_000L) return
        if (inDriveRecordedFromCardKey == rideKey) return
        inDriveRecordedFromCardKey = rideKey
        val totalKm = pending.perKm?.takeIf { it > 0.0 }?.let { pending.price / it }
        val pickupKm = pending.pickupKm ?: 0.0
        val tripKm = totalKm?.let { (it - pickupKm).coerceAtLeast(0.1) } ?: 0.1
        ioExecutor.execute {
            try {
                store.addManualEntry(mapOf(
                    "type" to "ride", "auto" to true, "offerOnly" to true, "source" to "inDrive",
                    "price" to pending.price, "time" to pending.at,
                    "pickupKm" to pickupKm, "tripKm" to tripKm, "rating" to pending.rating,
                    "pickupAddress" to pending.pickupAddress, "dropoffAddress" to pending.dropoffAddress,
                ))
                android.util.Log.i("CoPilot", "📝 Oferta inDrive gravada a partir do card (OCR incompleto): R$ ${pending.price}")
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro ao gravar oferta inDrive do card: ${e.message}")
            }
        }
    }

    private fun extractInDriveRideKey(texts: List<String>): String? {
        val joined = texts.joinToString(" ")
        // Corrida já ACEITA (tela com "Cancelar viagem"/"Navegar") não é seleção de oferta
        if (isInDriveAcceptedTripScreen(texts)) return null
        // Na lista geral de pedidos NÃO há botão "Aceitar por" nem marcadores PointA/PointB:
        val hasSelectedIndicators = joined.contains("Aceitar por", ignoreCase = true) ||
                texts.any { it.contains("PointA") || it.contains("PointB") }
        if (!hasSelectedIndicators) return null

        val name = texts.firstOrNull { it.matches(Regex("""^[A-ZÁÉÍÓÚÂÊÎÔÛÃÕÇ][a-záéíóúâêîôûãõç]{1,15}(?:\s+[A-ZÁÉÍÓÚÂÊÎÔÛÃÕÇ][a-záéíóúâêîôûãõç]{1,15})?$""")) } ?: ""
        val price = Regex("""R\$\s*(\d+)(?![\d.,]*\s*/\s*km)""", RegexOption.IGNORE_CASE).find(joined)?.value ?: ""
        val street = texts.firstOrNull { it.contains("Rua", ignoreCase = true) || it.contains("Av", ignoreCase = true) || it.contains("Avenida", ignoreCase = true) || it.contains("Praça", ignoreCase = true) } ?: ""

        val key = "${name}_${price}_${street.take(20)}".trim('_')
        return if (key.isNotEmpty()) key else "indrive_selected_ride"
    }

    private fun handleDetectedOffer(source: String, offer: Offer, detectedBounds: Rect?) {
        val platformKey = source.lowercase().trim()
        val settings = store.settings()
        val now = System.currentTimeMillis()

        nullScansCount[platformKey] = 0
        lastOfferSeenAt[platformKey] = now
        IdleWatcher.markActivity()
        // Assinatura essencial (sem endereços): os textos de endereço variam entre leituras do mesmo card
        // e faziam a mesma oferta ser reexibida (e re-printada) a cada varredura.
        val sig = coreSignature(offer)
        val t0 = android.os.SystemClock.elapsedRealtime()

        // VERIFICAÇÃO DE DISPENSAS (Toque para fechar ou botão recusar):
        // Se a oferta foi dispensada pelo motorista tocando na tarja, NÃO reabre a MESMA oferta por 15s!
        val until = dismissedUntil[platformKey] ?: 0L
        if (now < until) {
            val dSig = dismissedSignatures[platformKey]
            val dPrice = dismissedPrices[platformKey]
            val isSamePrice = dPrice != null && kotlin.math.abs(offer.price - dPrice) < 0.10
            if (sig == dSig || isSamePrice) {
                if (source == "99") DiagLog.log("99-OFERTA", "ignorada: dispensada há pouco (R$ ${offer.price})")
                return
            }
        }

        if (sig == dismissedSignatures[platformKey]) {
            if (source == "99") DiagLog.log("99-OFERTA", "ignorada: mesma oferta já dispensada (R$ ${offer.price})")
            return
        }
        // Se a corrida com esta assinatura já foi exibida, não reabre enquanto ela permanecer na tela!
        if (sig == lastSignatures[platformKey]) return

        // Proteção contra leitura parcial/degradada (ex: card começou a fechar e perdeu o segundo trecho):
        val prevPrice = lastPrices[platformKey]
        val prevOffer = lastOffers[platformKey]
        val prevTime = lastOfferTimes[platformKey] ?: 0L
        if (prevPrice != null && prevOffer != null && (now - prevTime < 35_000L)) {
            if (kotlin.math.abs(prevPrice - offer.price) < 0.05) {
                val prevTotalKm = prevOffer.pickupKm + prevOffer.tripKm
                val curTotalKm = offer.pickupKm + offer.tripKm
                if (curTotalKm < prevTotalKm * 0.7) {
                    android.util.Log.w("CoPilot", "Ignorando leitura parcial/degradada de $source: ${curTotalKm}km vs anterior ${prevTotalKm}km")
                    if (source == "99") DiagLog.log("99-OFERTA", "ignorada: leitura degradada ${curTotalKm}km vs ${prevTotalKm}km")
                    return
                }
            }
        }

        lastSignatures[platformKey] = sig
        // Oferta encadeada: chegou com a corrida JÁ em andamento (tela de navegação vista há pouco)
        offerDuringTrip[platformKey] = now - (lastTripScreenAt[platformKey] ?: 0L) < TRIP_SCREEN_GRACE_MS
        lastPrices[platformKey] = offer.price
        lastOffers[platformKey] = offer
        lastOfferTimes[platformKey] = now
        lastScanAt = now

        val evaluation = DecisionEngine.evaluate(offer, settings)
        lastEvaluations[platformKey] = evaluation
        val tEval = android.os.SystemClock.elapsedRealtime()

        // 3. Obtém com precisão absoluta as coordenadas da janela da aplicação ofertante (suporte a tela dividida)
        // Reserva? Mencionada na tela, ou aberta por toque logo após a lista do Descubra
        // (ofertas comuns chegam sozinhas; as do Descubra só abrem quando o motorista toca nelas)
        val reservation = isReservationOffer(source, offer, now)
        lastOfferIsReservation[platformKey] = reservation
        if (reservation) {
            android.util.Log.i("CoPilot", "📅 Oferta de $source identificada como RESERVA: R$ ${offer.price}")
        }
        logOfferTextsOnce(source, sig, offer)

        // 5. Salva histórico ANTES das decisões da tarja (painel visível etc.): toda oferta lida é registrada
        ioExecutor.execute {
            val result = store.addHistory(offer, evaluation, reservation)
            // Notificação da oferta LIDA (silenciosa): fica só a última de cada plataforma
            if (::notificationController.isInitialized) {
                mainHandler.post { notificationController.show(offer, evaluation, accepted = false) }
            }
            DiagLog.log("$source-OFERTA", "histórico: $result (R$ ${offer.price}, ${evaluation.totalKm}km, ${evaluation.totalMin}min)")
        }

        // No modo Tablet, o card pode estar numa janela flutuante que ultrapassa o painel da plataforma:
        // a tarja é posicionada no painel principal (maior janela do app) e o print cobre toda a região do app.
        val tablet = settings.tabletSplitMode
        if (detectedBounds != null && !tablet) {
            windowBoundsCache[platformKey] = detectedBounds
            windowBoundsCacheTime[platformKey] = now
        }
        val windowBounds = if (tablet) {
            findPlatformWindowBounds(source).takeIf { !it.isEmpty } ?: detectedBounds
        } else {
            findPlatformWindowBounds(source).takeIf { !it.isEmpty } ?: detectedBounds
        }
        // Sem painel da plataforma na tela, a tarja não pode se espalhar pela tela inteira
        if (tablet && (windowBounds == null || windowBounds.isEmpty)) {
            android.util.Log.w("CoPilot", "Painel de $source não visível: tarja não exibida")
            DiagLog.log("TARJA", "$source R$ ${offer.price}: NÃO exibida (painel da plataforma não visível)")
            lastSignatures.remove(platformKey)
            return
        }

        val tBounds = android.os.SystemClock.elapsedRealtime()
        android.util.Log.i("CoPilot", "⏱ handleDetectedOffer $source: evaluate=${tEval - t0}ms, bounds=${tBounds - tEval}ms")

        // 4. SOBE A TARJA IMEDIATAMENTE (0ms) no thread principal
        DiagLog.log("TARJA", if (settings.overlayEnabled) "$source R$ ${offer.price}: exibida" else "$source R$ ${offer.price}: NÃO exibida (tarja desativada)")
        if (settings.overlayEnabled) {
            overlay.show(
                source = source,
                offer = offer,
                e = evaluation,
                windowBounds = windowBounds,
                durationSeconds = settings.overlayDurationSeconds,
                preferAccessibilityOverlay = tablet,
            ) {
                // Motorista tocou na tarja para fechar: bloqueia reabertura desta oferta por 15s!
                val dismissTime = System.currentTimeMillis()
                val dismissDuration = if (source.equals("99", ignoreCase = true)) 2500L else 15000L
                dismissedSignatures[platformKey] = sig
                dismissedPrices[platformKey] = offer.price
                dismissedUntil[platformKey] = dismissTime + dismissDuration
                android.util.Log.i("Amigão", "Tarja de $source destruída ao toque do motorista. Bloqueando reabertura por ${dismissDuration}ms.")
            }
        }


        // Salva captura de tela com delay de apenas 200ms para layout estar renderizado (exceto 99 cujo print já foi salvo diretamente pelo pipeline Print-First)!
        if (!source.equals("99", ignoreCase = true) && settings.saveScreenshots && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cropSource = if (tablet) findPlatformRegion(source) else windowBounds
            val cropRect = if (cropSource != null && !cropSource.isEmpty) Rect(cropSource) else null
            mainHandler.postDelayed({
                captureScreenshot(source, offer, cropRect)
            }, 200L)
        }
    }

    /**
     * Pipeline Print-First à prova de falhas para o app da 99 Motorista:
     * O print da tela é a FONTE PRIMÁRIA de todas as informações:
     * 1. Captura a janela inteira da 99 (sem recortes arriscados que cortem partes do card).
     * 2. Lê todo o conteúdo textual via Google ML Kit Text Recognition.
     * 3. Filtra a pílula de saldo no topo da tela para evitar contaminação do valor.
     * 4. Identifica se a tela contém uma oferta válida da 99.
     * 5. Garante a geração e salvamento do print visual em disco (Pictures/CoPilot/99/).
     * 6. Alimenta imediatamente o overlay CoPilot a partir dos dados do print.
     */
    private fun scan99ViaOcr(bounds: Rect?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        // 99 fora da tela/coberta: NÃO lê a tela inteira (antes lia até o histórico do próprio Amigão como oferta)
        if (bounds == null || bounds.isEmpty) return
        if (isScanning99Ocr) {
            hasPending99Scan = true
            return
        }
        isScanning99Ocr = true
        hasPending99Scan = false

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshotResult: ScreenshotResult) {
                        val hwBuffer = screenshotResult.hardwareBuffer
                        val colorSpace = screenshotResult.colorSpace
                        val bitmap = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                        if (bitmap != null) {
                            ocr99Executor.execute {
                                try {
                                    // OCR só no painel da 99 (≈1/3 da tela no tablet): reconhecimento bem mais rápido
                                    // e nenhum texto dos outros apps da tela dividida
                                    val cropped: Bitmap = if (bounds != null && !bounds.isEmpty) {
                                        val left = bounds.left.coerceIn(0, bitmap.width - 1)
                                        val top = bounds.top.coerceIn(0, bitmap.height - 1)
                                        val width = bounds.width().coerceAtMost(bitmap.width - left)
                                        val height = bounds.height().coerceAtMost(bitmap.height - top)
                                        if (width > 50 && height > 50) Bitmap.createBitmap(bitmap, left, top, width, height) else bitmap
                                    } else bitmap
                                    val softwareBitmap = cropped.copy(Bitmap.Config.ARGB_8888, true)
                                    if (cropped !== bitmap) cropped.recycle()
                                    // Não ler a própria tarja do Amigão (lia "7,9 km • 30 min • R$ 18,88", "Valor ideal R$ 14"
                                    // como oferta: tarjas sem oferta e preços errados)
                                    maskOwnOverlays(softwareBitmap, if (cropped !== bitmap) bounds else null)
                                    val image = InputImage.fromBitmap(softwareBitmap, 0)
                                    textRecognizer.process(image)
                                        .addOnSuccessListener(ocr99Executor) { visionText ->
                                            val ocrTexts = ArrayList<String>()
                                            val bitmapHeight = softwareBitmap.height
                                            for (block in visionText.textBlocks) {
                                                for (line in block.lines) {
                                                    val t = line.text.trim()
                                                    if (t.isEmpty()) continue

                                                    val lineBox = line.boundingBox
                                                    // Imagem já recortada no painel da 99: não há textos de outros apps
                                                    if (isOwnOverlayText(t)) continue

                                                    // Filtra pílula de saldo no topo da tela (ex: "R$ 25,96" na barra superior)
                                                    // para não contaminar o valor da oferta de corrida:
                                                    val isTopBar = lineBox != null && lineBox.top < (bitmapHeight * 0.12)
                                                    val isPriceOnly = t.startsWith("R$") || t.startsWith("R\$") || Regex("""^\d+([.,]\d{2})?$""").matches(t)
                                                    if (isTopBar && isPriceOnly && !t.lowercase().contains("pop") && !t.lowercase().contains("plus") && !t.lowercase().contains("km")) {
                                                        continue
                                                    }

                                                    ocrTexts.add(t)
                                                }
                                            }

                                            if (ocrTexts.isNotEmpty()) {
                                                // Endereços pela posição (logo abaixo de cada "N min (X km)"), não pela ordem do OCR
                                                val parsedOffer: Offer? = OfferParser.parse(ocrTexts, "99")?.let { po ->
                                                    try {
                                                        val lineBoxes = visionText.textBlocks.flatMap { it.lines }.mapNotNull { ln ->
                                                            val b = ln.boundingBox ?: return@mapNotNull null
                                                            OfferParser.OcrWord(ln.text, b.left, b.top, b.right, b.bottom)
                                                        }
                                                        OfferParser.extract99AddressesByGeometry(lineBoxes)?.let { (pa, da) ->
                                                            po.copy(pickupAddress = pa ?: po.pickupAddress, dropoffAddress = da ?: po.dropoffAddress)
                                                        } ?: po
                                                    } catch (_: Exception) { po }
                                                }
                                                val offline99 = parsedOffer == null && ocrTexts.any { it.trim().equals("Conectar", ignoreCase = true) }
                                                if (offline99) {
                                                    hasPending99Scan = false
                                                    if (System.currentTimeMillis() >= offline99Until + 60_000L) {
                                                        DiagLog.log("99-OCR", "99 offline (Conectar): leitura reduzida a 1 a cada 8 s")
                                                    }
                                                    offline99Until = System.currentTimeMillis() + 8_000L
                                                    is99Offline = true
                                                    IdleWatcher.setOnline("99", false)
                                                } else {
                                                    offline99Until = 0L
                                                    // "Conectar" → "Buscando": a 99 ficou ONLINE — leitura normal a partir de agora
                                                    if (is99Offline && ocrTexts.any { it.contains("buscando", ignoreCase = true) }) {
                                                        is99Offline = false
                                                        DiagLog.log("99-OCR", "99 online (Buscando): leitura normal")
                                                    }
                                                    if (ocrTexts.any { it.contains("buscando", ignoreCase = true) }) IdleWatcher.setOnline("99", true)
                                                }
                                                if (parsedOffer == null) fillStopFromNavHeader("99", ocrTexts)
                                                if (parsedOffer == null && OfferParser.lastRejectReason?.startsWith("99: tela de navegação") == true) track99Navigation()
                                                if (parsedOffer == null) {
                                                    // Tela final da 99: "Valor da corrida | +R$8,40" e depois "Isenção da Taxa99 | +R$10,6" (acréscimo)
                                                    val joinedFinal = ocrTexts.joinToString(" | ")
                                                    // Corrida em dinheiro: "Cobrar do passageiro | R$21,50 | Seus ganhos" (27/11 06:37)
                                                    val finalV = (Regex("""valor da corrida\s*(?:\|\s*)?\+?\s*R\$\s*(\d+[.,]\d{2})""", RegexOption.IGNORE_CASE).find(joinedFinal)
                                                        ?: Regex("""cobrar do passageiro\s*(?:\|\s*)?R\$\s*(\d+[.,]\d{2})""", RegexOption.IGNORE_CASE).find(joinedFinal))
                                                        ?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
                                                    val exemptV = Regex("""isen[cç][aã]o da taxa\s*(?:99)?\s*(?:\|\s*)?\+?\s*R\$\s*(\d+(?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE)
                                                        .find(joinedFinal)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
                                                    if (finalV != null || exemptV != null) ioExecutor.execute {
                                                        store.fixFinalPrice("99", finalV, exemptV)?.let { p ->
                                                            DiagLog.log("ENDERECO", "99: valor da corrida MAIOR pela tela final → R$ $p" +
                                                                (finalV?.let { " (valor da corrida R$ $it)" } ?: "") + (exemptV?.let { " (isenção da taxa R$ $it)" } ?: ""))
                                                        }
                                                    }
                                                }
                                                if (!offline99) DiagLog.log("99-OCR", if (parsedOffer != null) {
                                                    "OFERTA R$ ${parsedOffer.price} ${parsedOffer.pickupKm}km/${parsedOffer.pickupMin}min + ${parsedOffer.tripKm}km/${parsedOffer.tripMin}min | ${ocrTexts.take(40)}"
                                                } else {
                                                    "DESCARTADA (${OfferParser.lastRejectReason}) | ${ocrTexts.take(40)}"
                                                })
                                                if (parsedOffer != null) {
                                                    val now = System.currentTimeMillis()
                                                    val sig = parsedOffer.signature()
                                                    // ALIMENTAÇÃO DIRETA DO OVERLAY (antes de gravar o print em disco)
                                                    offerHandler.post {
                                                        handleDetectedOffer("99", parsedOffer, bounds)
                                                    }

                                                    // GARANTIA DE GERAÇÃO DO PRINT:
                                                    // Todo print de corrida da 99 é gerado e salvo como fonte primária da verdade!
                                                    val settings = store.settings()
                                                    if (settings.saveScreenshots && (sig != last99CapturedSignature || now - last99CaptureTime > 12000L)) {
                                                        try {
                                                            val savedUri = ScreenshotHelper.saveBitmap(
                                                                this@OfferAccessibilityService,
                                                                softwareBitmap,
                                                                "99",
                                                                parsedOffer
                                                            )
                                                            last99CapturedSignature = sig
                                                            last99CaptureTime = now
                                                            lastCapturedSignature = sig
                                                            lastScreenshotTime = now
                                                            android.util.Log.i("CoPilot", "📸 PRINT DA OFERTA 99 GARANTIDO E SALVO: $sig -> $savedUri")
                                                        } catch (e: Exception) {
                                                            android.util.Log.w("CoPilot", "Erro ao salvar print 99: ${e.message}")
                                                        }
                                                    }

                                                } else {
                                                    // Se não é oferta, verifica se é corrida ativa (a caminho / embarque)
                                                    if (System.currentTimeMillis() - (lastUserClickAt["99"] ?: 0L) < 20_000L) {
                                                        // Diagnóstico: o que a 99 mostra logo após um toque (aceite = toque no card)
                                                        android.util.Log.d("CoPilot", "📋 99 após toque: ${ocrTexts.take(40)}")
                                                    }
                                                    val ocrLower = ocrTexts.joinToString(" | ").lowercase()
                                                    track99Finalizar(ocrTexts)
                                                    track99IniciarPin(ocrTexts, OfferParser.lastRejectReason?.startsWith("99: tela de navegação") == true)
                                                    if (isCanceledNotice(ocrLower)) {
                                                        mainHandler.post { handleCanceled("99", ocrLower) }
                                                    }
                                                    record99RideHistory(OfferParser.rideHistory99(ocrTexts))
                                                    OfferParser.dayEarnings99(ocrLower)?.let { record99Rewards(it) }
                                                    OfferParser.cancelFee99(ocrLower)?.let { (at, v) -> record99CancelFee(at, v, false) }
                                                        ?: OfferParser.cancelScreenFee99(ocrLower)?.let { v -> record99CancelFee(System.currentTimeMillis(), v, true) }
                                                    if (isArrivedScreen(ocrTexts)) {
                                                        mainHandler.post { handleArrivedScreen("99") }
                                                    }
                                                    if (ocrTexts.any { OfferParser.isPinRequest(it) }) {
                                                        mainHandler.post { handlePinRequest("99", ocrTexts) }
                                                    }
                                                    if (isTripEndedScreen(ocrTexts, "99")) {
                                                        mainHandler.post { handleTripEndedScreen("99") }
                                                    } else if (ocrTexts.any { is99ThanksText(it) }) {
                                                        mainHandler.post { handle99ThanksScreen() }
                                                    } else if (isTripInProgressScreen(ocrTexts, "99")) {
                                                        mainHandler.post { handleTripInProgressScreen("99") }
                                                    } else if (isTripActiveScreen(ocrTexts)) {
                                                        val tripTexts = ArrayList(ocrTexts)
                                                        mainHandler.post { handleTripActiveScreen("99", tripTexts) }
                                                    } else {
                                                        // GARANTIA DE PRINT RESIDUAL DA 99:
                                                        // Se o parser ainda não extraiu todos os campos (ex: animação parcial do card ou OCR truncado),
                                                        // mas a tela contém indícios explícitos de corrida da 99, SALVA O PRINT IMEDIATAMENTE!
                                                        val nowFallback = System.currentTimeMillis()
                                                        val settingsFallback = store.settings()
                                                        val joined = ocrTexts.joinToString(" ").lowercase()
                                                        val has99OfferClues = (joined.contains("r$") || joined.contains("99") || joined.contains("corrida") || joined.contains("pop") || joined.contains("plus") || joined.contains("negocia")) &&
                                                                (joined.contains("km") || joined.contains("min") || joined.contains("aceitar") || joined.contains("recusar") || joined.contains("desconto"))
                                                        if (has99OfferClues && settingsFallback.saveScreenshots && (nowFallback - last99CaptureTime > 6000L)) {
                                                            try {
                                                                val savedUri = ScreenshotHelper.saveBitmap(
                                                                    this@OfferAccessibilityService,
                                                                    softwareBitmap,
                                                                    "99",
                                                                    null
                                                                )
                                                                last99CaptureTime = nowFallback
                                                                lastScreenshotTime = nowFallback
                                                                android.util.Log.i("CoPilot", "📸 PRINT 99 SALVO (Card detectado por OCR, parsing parcial): $savedUri | Linhas OCR: $ocrTexts")
                                                            } catch (e: Exception) {
                                                                android.util.Log.w("CoPilot", "Erro ao salvar print diagnóstico 99: ${e.message}")
                                                            }
                                                        }

                                                        val count = (nullScansCount["99"] ?: 0) + 1
                                                        nullScansCount["99"] = count
                                                        if (count >= 3 && ::overlay.isInitialized && overlay.isShowing("99")) {
                                                            mainHandler.post {
                                                                if (overlay.isShowing("99")) {
                                                                    overlay.hide("99")
                                                                    lastSignatures.remove("99")
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            softwareBitmap.recycle()
                                            isScanning99Ocr = false
                                            checkPending99Scan()
                                        }
                                        .addOnFailureListener(ocr99Executor) {
                                            softwareBitmap.recycle()
                                            isScanning99Ocr = false
                                            checkPending99Scan()
                                        }
                                } catch (e: Exception) {
                                    isScanning99Ocr = false
                                    checkPending99Scan()
                                } finally {
                                    hwBuffer.close()
                                }
                            }
                        } else {
                            hwBuffer.close()
                            isScanning99Ocr = false
                            checkPending99Scan()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        isScanning99Ocr = false
                        checkPending99Scan()
                    }
                }
            )
        } catch (e: Exception) {
            isScanning99Ocr = false
            checkPending99Scan()
        }
    }

    private fun checkPending99Scan() {
        if (hasPending99Scan) {
            hasPending99Scan = false
            if (System.currentTimeMillis() < offline99Until) return
            ocr99Handler.postDelayed({
                if (!isScanning99Ocr) {
                    scan99ViaOcr(ocrBoundsFor("99"))
                }
            }, 300L)
        }
    }

    /** Tratamento completo de clique (executa na thread de varredura: acessa nós via IPC). */
    private fun handleClick(source: String, platformKey: String, clickTexts: List<String>, event: AccessibilityEvent) {
        val clickNode = try { event.source } catch (_: Exception) { null }
        val isUber = source.equals("Uber", ignoreCase = true)
        val isDecline = clickTexts.any { matchesDecline(it) } || (clickNode != null && checkNodeForDecline(clickNode))
        // Uber: só o toque no PRÓPRIO botão de aceitar. O clique no card/X chega com os textos do card inteiro, e o
        // "Aceitar" do botão no meio deles virava aceite (27/11 10:04, R$ 9,02 recusada no X).
        val isAccept = !isDecline && if (isUber) isUberAcceptButton(clickTexts, clickNode)
            else (clickTexts.any { matchesAccept(it) } || (clickNode != null && checkNodeForAccept(clickNode)))
        if (isUber && (isAccept || isDecline || clickTexts.any { matchesAccept(it) })) {
            DiagLog.log("UBER-CLIQUE", "${if (isAccept) "aceite" else if (isDecline) "recusa" else "ignorado (não é o botão de aceitar)"}: " +
                "textos=${clickTexts.joinToString(" | ").take(200)} nó=\"${clickNode?.text ?: clickNode?.contentDescription ?: ""}\"")
        }
        if (isDecline || isAccept) {
            val actionName = if (isDecline) "Recusar" else "Aceitar"
            android.util.Log.i("CoPilot", "Toque em '$actionName' detectado em $source. Destruindo tarja imediatamente!")
            if (isAccept && source.equals("inDrive", ignoreCase = true)) {
                // inDrive: "Aceitar por R$ X" só ENVIA a proposta — o passageiro ainda escolhe o motorista. O aceite
                // é registrado pela tela ("Cancelar viagem" + contador / "Estou aqui").
                DiagLog.log("inDrive-ACEITE", "proposta enviada (${clickTexts.joinToString(" ").take(60)}): aguardando o passageiro")
            } else if (isAccept) {
                val isReservation = lastOfferIsReservation[platformKey] == true || isReservaEventOrWindow(clickTexts, clickNode)
                if (isReservation) {
                    // Reserva aceita: registra no histórico (aceite com data/hora), SEM notificação
                    val acceptedAt = System.currentTimeMillis()
                    val acceptedItem = store.markAccepted(source, lastPrices[platformKey], acceptedAt, "clique")
                    if (acceptedItem != null) store.markReservation(acceptedItem)
                    android.util.Log.i("CoPilot", "📅 RESERVA aceita registrada no histórico (sem notificação): $source R$ ${lastPrices[platformKey]}")
                } else {
                    val acceptedAt = System.currentTimeMillis()
                    val acceptedItem = store.markAccepted(source, lastPrices[platformKey], acceptedAt, "clique")
                    // Aceite explícito: a corrida está em andamento (próximas ofertas serão encadeadas)
                    lastTripScreenAt[platformKey] = acceptedAt
                    offerDuringTrip[platformKey] = false
                    // Notificação SOMENTE quando um aceite novo foi de fato registrado
                    if (acceptedItem != null) notifyAcceptedRide(platformKey, source, acceptedItem)
                }
            }
            if (source.equals("inDrive", ignoreCase = true)) {
                inDrivePendingScanRunnable?.let { scanHandler.removeCallbacks(it) }
                inDrivePendingScanRunnable = null
                currentInDriveRideKey = null
            }
            val clickTime = System.currentTimeMillis()
            val dismissDuration = if (source.equals("99", ignoreCase = true)) 2500L else 15000L
            dismissedUntil[platformKey] = clickTime + dismissDuration
            lastPrices[platformKey]?.let { dismissedPrices[platformKey] = it }
            lastSignatures[platformKey]?.let { dismissedSignatures[platformKey] = it }
            if (::overlay.isInitialized && overlay.isShowing(source)) {
                overlay.hide(source)
            }
            lastSignatures.remove(platformKey)
            nullScansCount[platformKey] = 0
            return
        }

        // Clique em "Iniciar viagem" (passageiro embarcou): instante exato do INÍCIO da corrida
        val nodeText = clickNode?.text?.toString()
        val allClickTexts = if (nodeText != null) clickTexts + nodeText else clickTexts
        // Toque em cancelar (motorista): o cancelamento é confirmado pela tela/aviso seguinte
        if (allClickTexts.any { t -> val l = t.lowercase().trim(); l.contains("cancelar corrida") || l.contains("cancelar viagem") ||
                l.contains("sim, cancelar") || l.contains("confirmar cancelamento") }) {
            val clickAt = System.currentTimeMillis()
            lastCancelClickAt[platformKey] = clickAt
            // O cancelamento do motorista não mostra aviso "você cancelou": a tela só volta ao início. Então o
            // toque de CONFIRMAÇÃO é o registro: "Sim, cancelar"/"Confirmar cancelamento", ou "Cancelar viagem"
            // na tela "Aconteceu alguma coisa?" (Uber: motivo → CANCELAR VIAGEM). O botão "Cancelar viagem" do
            // inDrive só abre a confirmação — sem a tela de motivo não conta.
            val confirmed = allClickTexts.any { t -> val l = t.lowercase().trim(); l.contains("sim, cancelar") || l.contains("confirmar cancelamento") } ||
                (clickAt - (lastCancelFlowAt[platformKey] ?: 0L) < 180_000L)
            if (confirmed) {
                DiagLog.log("CANCELAMENTO", "$source: toque de confirmação do motorista")
                scanHandler.post { handleCanceled(source, "você cancelou") }
            }
        }
        // "Estou aqui" (inDrive) / "Cheguei" (Uber/99): CHEGADA ao embarque
        if (allClickTexts.any { matchesArrived(it) }) {
            val arrivedAt = System.currentTimeMillis()
            lastArrivedHandledAt[platformKey] = arrivedAt
            val okArr = store.markArrived(source, arrivedAt, "clique")
            DiagLog.log("ETAPA", "$source: toque em chegada → ${if (okArr) "chegada registrada" else "sem corrida aceita para marcar"}")
            return
        }
        if (allClickTexts.any { matchesTripStart(it) }) {
            onTripStartTap(source, platformKey, System.currentTimeMillis(), "clique")
            return
        }
        if (allClickTexts.any { matchesTripEnd(it) }) {
            // Toque em "Finalizar"/"Encerrar"/"Viagem concluída": ainda não é fim — vale só o pedido de avaliação
            if (source.equals("inDrive", ignoreCase = true)) inDriveFinishButtonSeenAt = 0L
            val endTap = allClickTexts.firstOrNull { matchesTripEnd(it) }
            lastFinishTapAt[platformKey] = System.currentTimeMillis()
            lastPostFinishSnapshot.remove(platformKey)
            // Uber: "Encerrar UberX"/"Finalizar viagem" é o botão de finalizar da própria plataforma e vale como
            // fim — a avaliação pode ser feita depois, até com o app offline (pedidos pausados), sem a tela ser
            // vista (16/11 15:47, R$ 6,03). Só para corrida já INICIADA. inDrive "Viagem concluída" também: depois
            // dele o inDrive pode ir direto a novos pedidos sem pedir avaliação (19/11 12:35, R$ 114).
            if (source.equals("Uber", ignoreCase = true) || source.equals("inDrive", ignoreCase = true)) {
                DiagLog.log("FIM", "$source: toque em \"$endTap\" (botão de finalizar da plataforma)")
                handleTripEndedScreen(source, byTap = true)
            } else {
                DiagLog.log("FIM", "$source: toque em \"$endTap\": aguardando o pedido de avaliação")
            }
            return
        }

        // inDrive: toque no card da lista (nome, nota, "R$ 2,9/km", "~1,6 km", "R$ 16", endereços)
        if (source.equals("inDrive", ignoreCase = true) && clickTexts.size >= 5) {
            parseInDriveCardTap(clickTexts)?.let {
                pendingInDriveRide = it
                android.util.Log.i("CoPilot", "📌 Corrida inDrive tocada: R$ ${it.price}, embarque ~${it.pickupKm} km, ${it.pickupAddress} → ${it.dropoffAddress}")
            }
        }

        // Captura contra-oferta enviada pelo motorista no inDrive ("R$ 22", "R$ 24", etc):
        if (source.equals("inDrive", ignoreCase = true)) {
            val clickedTexts = clickTexts.joinToString(" ")
            val resId = clickNode?.viewIdResourceName?.lowercase() ?: ""
            if (resId.contains("bid_btn_price") || clickedTexts.contains("R$")) {
                // Ignora o valor por km ("R$ 1,9/km"): não é contra-oferta
                Regex("""R\$\s*(\d+(?:[.,]\d+)?)(?![\d.,]*\s*/\s*km)""", RegexOption.IGNORE_CASE).find(clickedTexts)?.let { m ->
                    val bidVal = m.groupValues[1].replace(',', '.').toDoubleOrNull()
                    if (bidVal != null && bidVal > 0.0) {
                        lastPrices[platformKey] = bidVal
                        android.util.Log.i("CoPilot", "Contra-oferta inDrive registrada pelo motorista: R$ $bidVal")
                    }
                }
            }
        }
    }

    /** Uber: o nó tocado é o botão "Aceitar" (texto/descrição dele próprio, ou o evento traz só esse texto). */
    private fun isUberAcceptButton(clickTexts: List<String>, node: AccessibilityNodeInfo?): Boolean {
        fun acc(s: String?) = s?.lowercase()?.trim()?.startsWith("aceitar") == true
        if (node != null && (acc(node.text?.toString()) || acc(node.contentDescription?.toString()))) return true
        val resId = node?.viewIdResourceName?.lowercase() ?: ""
        if (resId.contains("button_accept") || resId.contains("btn_accept")) return true
        val own = clickTexts.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return own.size == 1 && acc(own[0])
    }

    private fun checkNodeForAccept(node: AccessibilityNodeInfo): Boolean {
        val text = node.text?.toString()
        if (text != null && matchesAccept(text)) return true
        val desc = node.contentDescription?.toString()
        if (desc != null && matchesAccept(desc)) return true
        val resId = node.viewIdResourceName?.lowercase() ?: ""
        return resId.contains("order_button_accept") || resId.contains("btn_accept") || resId.contains("button_accept")
    }

    private fun isDeclineClick(event: AccessibilityEvent): Boolean {
        for (t in event.text) {
            if (matchesDecline(t.toString())) return true
        }
        event.contentDescription?.let {
            if (matchesDecline(it.toString())) return true
        }
        try {
            val node = event.source ?: return false
            if (checkNodeForDecline(node)) return true
        } catch (_: Exception) {}
        return false
    }

    private fun checkNodeForDecline(node: AccessibilityNodeInfo): Boolean {
        val text = node.text?.toString()
        if (text != null && matchesDecline(text)) return true

        val desc = node.contentDescription?.toString()
        if (desc != null && matchesDecline(desc)) return true

        val resId = node.viewIdResourceName?.lowercase() ?: ""
        if (resId.contains("close") || resId.contains("dismiss") ||
            resId.contains("reject") || resId.contains("decline") ||
            resId.contains("recusar")) {
            return true
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val cText = child.text?.toString()
            if (cText != null && matchesDecline(cText)) return true
            val cDesc = child.contentDescription?.toString()
            if (cDesc != null && matchesDecline(cDesc)) return true
            val cId = child.viewIdResourceName?.lowercase() ?: ""
            if (cId.contains("close") || cId.contains("dismiss") || cId.contains("reject") || cId.contains("decline")) return true
        }

        return false
    }

    private fun matchesDecline(raw: String): Boolean {
        val s = raw.lowercase().trim()
        if (s.isEmpty()) return false
        return s == "recusar" ||
               s == "rejeitar" ||
               s == "descartar" ||
               s == "fechar" ||
               s == "close" ||
               s == "decline" ||
               s == "reject" ||
               s == "dismiss" ||
               s == "ignorar" ||
               s == "não aceitar" ||
               s == "nao aceitar" ||
               s == "x" ||
               s == "✕" ||
               s == "×" ||
               s == "✕ fechar" ||
               s.contains("recusar") ||
               s.contains("rejeitar") ||
               s.contains("descartar") ||
               s.contains("não aceitar") ||
               s.contains("nao aceitar")
    }

    private fun isAcceptClick(event: AccessibilityEvent): Boolean {
        for (t in event.text) {
            if (matchesAccept(t.toString())) return true
        }
        event.contentDescription?.let {
            if (matchesAccept(it.toString())) return true
        }
        try {
            val node = event.source ?: return false
            val text = node.text?.toString()
            if (text != null && matchesAccept(text)) return true
            val desc = node.contentDescription?.toString()
            if (desc != null && matchesAccept(desc)) return true
            val resId = node.viewIdResourceName?.lowercase() ?: ""
            if (resId.contains("order_button_accept") || resId.contains("btn_accept") || resId.contains("button_accept")) return true
        } catch (_: Exception) {}
        return false
    }

    private fun matchesAccept(raw: String): Boolean {
        val s = raw.lowercase().trim()
        if (s.isEmpty()) return false
        return s == "aceitar" ||
               s.startsWith("aceitar") ||
               s == "fazer viagem" ||
               s.startsWith("fazer viagem") ||
               s.contains("tenho interesse") ||
               s.contains("pegar corrida") ||
               s.contains("confirmar")
    }

    private fun isReservaScreen(texts: List<String>): Boolean {
        return OfferParser.isScheduledReservation(texts)
    }

    private fun isReservaEventOrWindow(eventTexts: List<String>, node: AccessibilityNodeInfo?): Boolean {
        if (eventTexts.isNotEmpty() && isReservaScreen(eventTexts)) return true

        try {
            if (node != null) {
                var p: AccessibilityNodeInfo? = node
                while (p?.parent != null) {
                    p = p.parent
                }
                if (p != null) {
                    val texts = ArrayList<String>(64)
                    collect(p, texts, 0)
                    if (isReservaScreen(texts)) return true
                }
            }
        } catch (_: Exception) {}
        try {
            val root = rootInActiveWindow
            if (root != null) {
                val texts = ArrayList<String>(64)
                collect(root, texts, 0)
                if (isReservaScreen(texts)) return true
            }
        } catch (_: Exception) {}
        return false
    }

    private fun hasAcceptButton(texts: List<String>): Boolean = texts.any { t ->
        val s = t.lowercase().trim()
        s.startsWith("aceitar") || s.contains("tenho interesse") || s.contains("pegar corrida") || s.contains("aceitar por")
    }

    private fun hasOfferCard(texts: List<String>): Boolean {
        var hasPrice = false
        var hasActionOrLeg = false
        for (t in texts) {
            val s = t.lowercase().trim()
            if (s.contains("r$") || Regex("""\b\d+[.,]\d{2}\b""").containsMatchIn(s)) {
                hasPrice = true
            }
            if (s.contains("aceitar") ||
                s.contains("tenho interesse") ||
                s.contains("pedido de viagem") ||
                s.contains("preço justo") ||
                s.contains("oferta") ||
                s.contains("km") ||
                s.contains("min")) {
                hasActionOrLeg = true
            }
        }
        return hasPrice && hasActionOrLeg
    }

    // Palavra inteira: "pedido de viagem aceitar por R$ 32" (inDrive) NÃO é aviso de aceite
    private val acceptedNoticeRe = Regex("""\b(?:corrida|viagem)\s+aceita\b|\bcorrida\s+confirmada\b|\bpedido\s+aceito\b""")
    private fun handleArrivedScreen(source: String) {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        if (now - (lastArrivedHandledAt[platformKey] ?: 0L) <= 10_000L) return
        lastArrivedHandledAt[platformKey] = now
        ioExecutor.execute {
            try {
                val okArr = store.markArrived(source, now, "tela")
                if (okArr) DiagLog.log("ETAPA", "$source: tela de chegada → chegada registrada")
            } catch (_: Exception) {}
        }
    }

    // Cancelamento concluído (não o botão "Cancelar corrida", que só abre a confirmação)
    private val canceledNoticeRe = Regex(
        """você cancelou|voce cancelou|cancelad[oa] pel[oa] (?:passageir|usuári|usuari|cliente)|""" +
            """(?:passageir[oa]|usuári[oa]|usuari[oa]|cliente) cancelou|\b(?:corrida|viagem|pedido) cancelad[oa]\b"""
    )
    private fun isCanceledNotice(lowerText: String): Boolean = canceledNoticeRe.containsMatchIn(lowerText)

    /** Registra o cancelamento, apaga a notificação da plataforma e zera o estado da corrida em andamento. */
    private fun handleCanceled(source: String, lowerText: String) {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        // Só cancela se houver corrida EM ANDAMENTO nesta plataforma (tela de corrida vista há pouco).
        // Ex: "Pedido cancelado" do inDrive avisa que um pedido da LISTA (onde o motorista ofertou) foi
        // cancelado — não é a corrida aceita.
        val tripSeenAt = lastTripScreenAt[platformKey] ?: 0L
        if (now - tripSeenAt > 20 * 60_000L) {
            android.util.Log.i("CoPilot", "Aviso de cancelamento em $source ignorado: nenhuma corrida em andamento")
            return
        }
        if (now - (lastCanceledHandledAt[platformKey] ?: 0L) < 30_000L) return
        val explicitDriver = lowerText.contains("você cancelou") || lowerText.contains("voce cancelou")
        // Oferta/pedido lido há pouco na mesma plataforma durante a corrida: o "cancelado" é desse PEDIDO (lista do
        // inDrive, oferta encadeada da 99), não da corrida em andamento (17/11: 99 07:57 e 08:11, inDrive 12:40 —
        // as três foram realizadas e avaliadas segundos depois)
        val offerAt = lastOfferTimes[platformKey] ?: 0L
        if (!explicitDriver && now - offerAt < 90_000L) {
            DiagLog.log("CANCELAMENTO", "$source: ignorado — oferta lida há ${(now - offerAt) / 1000}s (o aviso é do pedido): \"${lowerText.trim().take(100)}\"")
            return
        }
        lastCanceledHandledAt[platformKey] = now
        val by = when {
            lowerText.contains("você cancelou") || lowerText.contains("voce cancelou") -> "motorista"
            Regex("""passageir|usuári|usuari|cliente""").containsMatchIn(lowerText) -> "passageiro"
            now - (lastCancelClickAt[platformKey] ?: 0L) < 120_000L -> "motorista"
            else -> "desconhecido"
        }
        lastTripScreenAt.remove(platformKey)
        offerDuringTrip.remove(platformKey)
        if (source.equals("inDrive", ignoreCase = true)) {
            inDriveFinishButtonSeenAt = 0L
            pendingInDriveRide = null
        }
        if (::notificationController.isInitialized) notificationController.cancel(source)
        ioExecutor.execute {
            try {
                // "…antes de chegar ao local de embarque" não é de corrida já iniciada (22/11 16:00, 99)
                val canceledTime = store.markCanceled(source, now, by, beforePickup = lowerText.contains("antes de chegar"))
                DiagLog.log("CANCELAMENTO", "$source: ${if (canceledTime != null) "corrida cancelada ($by)" else "sem corrida aceita para cancelar"}: \"${lowerText.trim().take(100)}\"")
                // Tablet + celular: a corrida sai da fila do celular (o histórico mantém os endereços)
                if (canceledTime != null && store.settings().autoGpsBridge) RideRelay.cancelRide(this, canceledTime, source)
            } catch (_: Exception) {}
        }
    }

    private fun isAcceptedNotice(lowerText: String): Boolean = acceptedNoticeRe.containsMatchIn(lowerText)

    /**
     * Aviso explícito de aceite ("Corrida aceita"). Registra o aceite imediatamente (via "aviso"), mesmo sem
     * transição de tela ainda — com proteção contra duplicidade (markAccepted só aceita uma vez por oferta).
     */
    private fun handleAcceptedNotice(source: String, texts: List<String>) {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        // inDrive: texto de aviso NÃO basta (aparecia com a contraproposta ainda sem resposta do passageiro e
        // marcou aceite falso em 16/11 09:46). O aceite vem só da tela: "Cancelar viagem" + contador / "Estou aqui".
        if (source.equals("inDrive", ignoreCase = true)) {
            DiagLog.log("inDrive-ACEITE", "aviso ignorado (só a tela confirma): \"${texts.joinToString(" ").trim().take(120)}\"")
            return
        }
        if (source.equals("Uber", ignoreCase = true)) {
            DiagLog.log("UBER-CLIQUE", "aviso ignorado (aceite só pelo botão Aceitar): \"${texts.joinToString(" ").trim().take(120)}\"")
            return
        }
        if (::overlay.isInitialized && overlay.isShowing(source)) overlay.hide(source)
        lastTripScreenAt[platformKey] = now
        offerDuringTrip[platformKey] = false
        val lastPrice = lastPrices[platformKey]
        val offerTime = lastOfferTimes[platformKey] ?: 0L
        if (lastPrice == null || lastPrice <= 0.0 || now - offerTime > 120_000L) {
            android.util.Log.w("CoPilot", "Aviso de aceite em $source sem oferta recente para registrar")
            return
        }
        ioExecutor.execute {
            try {
                val acceptedItem = store.markAccepted(source, lastPrice, now, "aviso", windowMs = 120_000L)
                if (acceptedItem != null) {
                    if (lastOfferIsReservation[platformKey] == true) {
                        store.markReservation(acceptedItem)
                    } else {
                        notifyAcceptedRide(platformKey, source, acceptedItem)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro ao registrar aceite (aviso) de $source: ${e.message}")
            }
        }
    }

    /** inDrive fora de corrida: lista de pedidos (abas inferiores) ou avaliação do passageiro. */
    private fun isInDriveIdleScreen(texts: List<String>): Boolean {
        val lower = texts.map { it.lowercase().trim() }
        val listTabs = lower.count { it == "pedidos de viagem" || it == "demanda" || it == "desempenho" }
        return listTabs >= 2 || lower.any { it.contains("avalie") || it.contains("avaliar") || it.contains("como foi a viagem") }
    }

    /** inDrive: corrida aceita pelo passageiro — "Cancelar viagem" + "Navegar" (sem botão de aceitar). */
    /**
     * inDrive ACEITO pelo passageiro: "Cancelar viagem" no topo e, abaixo, o contador regressivo ("0:43"), ou o
     * botão "Estou aqui" (só existe com a corrida aceita). Só "Cancelar viagem" + "Navegar" não basta: aparecia
     * com a contraproposta do motorista ainda sem resposta e marcava aceite falso (16/11 09:46, R$ 17).
     */
    private val inDriveCountdownRe = Regex("""^\d{1,2}:[0-5]\d$""")
    private fun isInDriveAcceptedTripScreen(texts: List<String>): Boolean {
        val lower = texts.map { it.lowercase().trim() }
        val hasCancel = lower.any { it == "cancelar viagem" || it == "cancelar corrida" }
        if (!hasCancel || hasAcceptButton(texts)) return false
        val hasCountdown = lower.any { inDriveCountdownRe.matches(it) }
        val hasArriveButton = lower.any { it == "estou aqui" || it.startsWith("estou a caminho") }
        return hasCountdown || hasArriveButton
    }

    private fun isTripActiveScreen(texts: List<String>, source: String = ""): Boolean {
        if (isReservaScreen(texts)) return false
        // inDrive: só a regra própria (contraproposta à espera do passageiro tem textos parecidos com corrida)
        if (source.equals("inDrive", ignoreCase = true)) return isInDriveAcceptedTripScreen(texts)
        if (isInDriveAcceptedTripScreen(texts)) return true
        // Card de NOVA oferta (preço + trechos + botão de aceitar) sobre a navegação: é oferta encadeada, não aceite.
        // Sem botão de aceitar, preço/km na tela são da própria corrida em andamento (comum na 99).
        if (hasOfferCard(texts) && hasAcceptButton(texts)) return false
        for (t in texts) {
            val s = t.lowercase().trim()
            if (s.contains("a caminho") ||
                s.contains("buscar passageir") ||
                s.contains("ir ao local de embarque") ||
                s.contains("dirija-se ao") ||
                s.contains("dirija-se à") ||
                s == "cheguei" ||
                s.startsWith("cheguei") ||
                s.contains("cheguei ao local") ||
                s.contains("embarque de") ||
                s.contains("embarcar passageiro") ||
                s.contains("local de embarque") ||
                s.contains("corrida aceita") ||
                s.contains("viagem aceita") ||
                s.startsWith("chegue antes de") ||
                s == "cancelar corrida" ||
                s.contains("ponto de embarque") ||
                s.contains("deslize para avisar") ||
                s.contains("deslize quando chegar") ||
                s.startsWith("iniciar viagem") ||
                s.startsWith("iniciar corrida") ||
                s.contains("para embarque")) {
                return true
            }
        }
        return false
    }

    /**
     * FIM da corrida = a plataforma PEDE A AVALIAÇÃO DO PASSAGEIRO. É o único sinal definitivo de corrida
     * realizada (regra do motorista): "Finalizar viagem", "Viagem concluída", recibo, ganhos ou sair da tela
     * da corrida NÃO contam — podem acontecer sem a corrida ter sido feita.
     */
    private fun isTripEndedScreen(texts: List<String>, source: String = ""): Boolean =
        texts.any { OfferParser.isPassengerRatingRequest(it) }

    /** Passageiro a bordo: botões/estados que só existem DEPOIS do início da viagem. */
    private fun isTripInProgressScreen(texts: List<String>, source: String = ""): Boolean {
        if (isReservaScreen(texts) || (hasOfferCard(texts) && hasAcceptButton(texts))) return false
        val isInDrive = source.equals("inDrive", ignoreCase = true)
        for (t in texts) {
            val s = t.lowercase().trim()
            if ((isInDrive && (s == "viagem concluída" || s == "viagem concluida")) ||
                s.contains("deslize para finalizar") ||
                tripEndRe.containsMatchIn(s) ||
                s.contains("finalizar viagem") ||
                s.contains("finalizar corrida") ||
                s.contains("encerrar viagem") ||
                s.contains("encerrar corrida") ||
                s.contains("concluir viagem") ||
                s.contains("concluir corrida") ||
                s.contains("deixar passageir") ||
                // Uber: "Deixar Thiago" / "Desembarque de Thiago" durante a viagem
                (s.startsWith("deixar ") && s.length <= 40) ||
                s.startsWith("desembarque de") ||
                s.contains("a caminho do destino") ||
                s.contains("levando passageir") ||
                s == "em viagem" ||
                s.startsWith("em viagem")) {
                return true
            }
        }
        return false
    }

    // Botões de início/fim: "Iniciar viagem", "Iniciar UberX" (reservas), "Encerrar UberX", "Finalizar corrida"...
    private val tripTargetPattern = """(?:viagem|corrida|uber\s*\w*|comfort|black|flash|moto|x)\b"""
    private val tripStartRe = Regex("""^(?:iniciar|começar|comecar)\s+""" + tripTargetPattern, RegexOption.IGNORE_CASE)
    private val tripEndRe = Regex("""^(?:finalizar|encerrar|concluir)\s+""" + tripTargetPattern, RegexOption.IGNORE_CASE)

    private fun onTripStartTap(source: String, platformKey: String, startedAt: Long, via: String) {
        lastTripStartHandledAt[platformKey] = startedAt
        lastTripScreenAt[platformKey] = startedAt
        // Toque em "Iniciar" é sinal forte: se havia corrida iniciada aberta há mais de 2 min, ela terminou
        val r = store.markTripStartedChained(source, startedAt, via, strong = true, passenger = null)
        val startedItem = r.started
        if (r.closedPrevious != null) DiagLog.log("FIM", "$source: corrida anterior (${Store.formatDateTime(r.closedPrevious)}) encerrada — a seguinte começou (toque em iniciar)")
        DiagLog.log("ETAPA", "$source: toque em iniciar ($via) → ${if (startedItem != null) "início registrado" else "nenhuma corrida aceita sem início"}")
        // Reserva: a notificação sai no INÍCIO da corrida (o aceite foi registrado sem notificar)
        if (startedItem != null && store.isReservation(startedItem)) {
            notifyAcceptedRide(platformKey, source, startedItem)
        }
    }

    private fun matchesTripStart(raw: String): Boolean {
        val s = raw.lowercase().trim()
        return tripStartRe.containsMatchIn(s) ||
            s.contains("passageiro embarcou") || s.startsWith("embarcar passageiro")
    }

    private fun matchesTripEnd(raw: String): Boolean {
        val s = raw.lowercase().trim()
        // inDrive: toque no botão "Viagem concluída" encerra a corrida
        return tripEndRe.containsMatchIn(s) || s == "viagem concluída" || s == "viagem concluida"
    }

    private fun matchesArrived(raw: String): Boolean {
        val s = raw.lowercase().trim()
        return s == "estou aqui" || s == "cheguei" || s.startsWith("cheguei ao") || s.startsWith("cheguei no")
    }

    /** Já no embarque: esperando o passageiro / pronto para iniciar (pedido de PIN, "Iniciar corrida"). */
    private fun isArrivedScreen(texts: List<String>): Boolean = texts.any { t ->
        val s = t.lowercase().trim()
        // Uber: chegada detectada pelo GPS → "Embarque em <local>" (sem botão "Cheguei")
        s.startsWith("embarque em ") ||
        s.contains("aguardando passageir") || s.contains("esperando passageir") || s.contains("esperando o passageir") ||
            s.contains("passageiro foi avisado") || s.contains("passageiro notificado") ||
            s.contains("pin do passageiro") || s.contains("código do passageiro") || s.contains("codigo do passageiro") ||
            s.contains("digite o pin") || s.contains("insira o pin")
    }

    /**
     * Notificação de corrida ACEITA. Chamada apenas quando o histórico registrou um aceite novo
     * ([acceptedItemTime] = "time" da oferta aceita): os dados exibidos são os DESSA oferta.
     */
    private val sentToPhone = java.util.Collections.synchronizedSet(HashSet<Long>())

    /**
     * Uber/99 com paradas: o endereço da parada aparece na tela da corrida (abaixo das instruções de
     * navegação). Preenche a vaga reservada no histórico e reenvia a corrida ao celular (o popup atualiza
     * mantendo o que já foi enviado ao GPS).
     */
    private val lastNavHeaderAddress = ConcurrentHashMap<String, String>()
    private val lastFinishTapAt = ConcurrentHashMap<String, Long>()
    private val lastTapEndAt = ConcurrentHashMap<String, Long>()
    private val lastRatingEndAt = ConcurrentHashMap<String, Long>()
    @Volatile private var lastUberEarnings = -1.0
    private val lastPostFinishSnapshot = ConcurrentHashMap<String, String>()

    /**
     * Topo da tela de navegação da Uber/99 = endereço da etapa atual (embarque → parada(s) → destino). Só com
     * corrida em andamento; o Store decide se é parada (passageiro a bordo e não é o destino).
     */
    private fun fillStopFromNavHeader(source: String, texts: List<String>) {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        if (now - (lastTripScreenAt[platformKey] ?: 0L) > 3 * 3600_000L) return
        val explicit = texts.firstNotNullOfOrNull { OfferParser.extractStopAddress(it) }
        val address = (explicit?.second ?: OfferParser.extractNavHeaderAddress(texts) ?: return)
            .replace(Regex("""^perto\s+de\s+""", RegexOption.IGNORE_CASE), "")
        if (lastNavHeaderAddress[platformKey] == address) return // mesma etapa, já tratada
        lastNavHeaderAddress[platformKey] = address
        // Topo da navegação confirma embarque (antes do início) / destino (depois): corrige o card e o celular
        if (explicit == null && OfferParser.isStrongAddress(address)) {
            ioExecutor.execute {
                try {
                    store.confirmNavAddress(source, address)?.let { (t, k) ->
                        DiagLog.log("ENDERECO", "$source: ${if (k == "pickupAddress") "embarque" else "destino"} corrigido pela navegação → $address")
                        if (store.settings().autoGpsBridge) store.history().firstOrNull { (it["time"] as? Long) == t }?.let { RideRelay.sendRide(this, it) }
                    }
                } catch (_: Exception) {}
            }
        }
        val found = (explicit?.first) to address
        ioExecutor.execute {
            try {
                val time = store.setStopAddress(source, found.first, found.second)
                DiagLog.log("PARADA", "$source topo da navegação: \"$address\" → ${if (time != null) "parada registrada" else "não é parada (embarque/destino/sem vaga)"}")
                if (time == null) return@execute
                if (store.settings().autoGpsBridge) {
                    store.history().firstOrNull { (it["time"] as? Long) == time }?.let { RideRelay.sendRide(this, it) }
                }
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Parada não registrada: ${e.message}")
            }
        }
    }

    /**
     * Tablet + celular pareado (Settings): a corrida aceita vai ao celular com plataforma, valor e endereços;
     * lá abre o popup com um botão por endereço para o GPS (multimídia). Reserva chega aqui no início.
     */
    private fun sendRideToPhone(itemTime: Long) {
        ioExecutor.execute {
            try {
                if (!store.settings().autoGpsBridge) return@execute
                if (!sentToPhone.add(itemTime)) return@execute
                val item = store.history().firstOrNull { (it["time"] as? Long) == itemTime } ?: return@execute
                RideRelay.sendRide(this, item)
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Envio da corrida ao celular falhou: ${e.message}")
            }
        }
    }

    private fun notifyAcceptedRide(platformKey: String, source: String, acceptedItemTime: Long) {
        if (!notifiedAcceptedItems.add(acceptedItemTime)) return
        sendRideToPhone(acceptedItemTime)
        var offer: Offer? = null
        var eval: Evaluation? = null
        val memOffer = lastOffers[platformKey]
        val item = store.history().firstOrNull { (it["time"] as? Long) == acceptedItemTime }
        if (memOffer != null && item != null && kotlin.math.abs(((item["price"] as? Double) ?: -1.0) - memOffer.price) < 0.15) {
            offer = memOffer
            eval = lastEvaluations[platformKey]
        }
        if (offer == null || eval == null) {
            val lastItem = item
            if (lastItem != null) {
                val price = (lastItem["price"] as? Double) ?: 0.0
                val pKm = (lastItem["pickupKm"] as? Double) ?: 0.0
                val pMin = (lastItem["pickupMin"] as? Int) ?: 0
                val tKm = (lastItem["tripKm"] as? Double) ?: 0.0
                val tMin = (lastItem["tripMin"] as? Int) ?: 0
                val rating = lastItem["rating"] as? Double
                val pickup = lastItem["pickupAddress"] as? String
                val dropoff = lastItem["dropoffAddress"] as? String
                offer = Offer(
                    source = source,
                    price = price,
                    pickupKm = pKm,
                    pickupMin = pMin,
                    tripKm = tKm,
                    tripMin = tMin,
                    rating = rating,
                    pickupAddress = pickup,
                    dropoffAddress = dropoff,
                    rawTexts = emptyList(),
                )
                eval = DecisionEngine.evaluate(offer, store.settings())
            }
        }

        if (offer != null && eval != null && ::notificationController.isInitialized) {
            val o = offer
            val e = eval
            lastNotifiedOfferTime[platformKey] = acceptedItemTime
            mainHandler.post {
                notificationController.show(o, e)
                android.util.Log.i("Amigão", "🔔 Notificação de corrida ACEITA exibida: $source R$ ${o.price}")
            }
        }
    }

    private fun notifyAcceptedFromHistory(time: Long) {
        val historyList = store.history()
        val item = historyList.firstOrNull { (it["time"] as? Long) == time } ?: return
        val source = (item["source"] as? String) ?: "Uber"
        val price = (item["price"] as? Double) ?: 0.0
        val pKm = (item["pickupKm"] as? Double) ?: 0.0
        val pMin = (item["pickupMin"] as? Int) ?: 0
        val tKm = (item["tripKm"] as? Double) ?: 0.0
        val tMin = (item["tripMin"] as? Int) ?: 0
        val rating = item["rating"] as? Double
        val pickup = item["pickupAddress"] as? String
        val dropoff = item["dropoffAddress"] as? String

        val offer = Offer(
            source = source,
            price = price,
            pickupKm = pKm,
            pickupMin = pMin,
            tripKm = tKm,
            tripMin = tMin,
            rating = rating,
            pickupAddress = pickup,
            dropoffAddress = dropoff,
            rawTexts = emptyList(),
        )
        val eval = DecisionEngine.evaluate(offer, store.settings())
        if (::notificationController.isInitialized) {
            mainHandler.post {
                notificationController.show(offer, eval)
                android.util.Log.i("Amigão", "🔔 Notificação exibida para corrida aceita manualmente: $source R$ $price")
            }
        }
    }

    /**
     * Tela de corrida ativa (a caminho / embarque / navegação).
     * Só infere aceite na TRANSIÇÃO para a corrida, e nunca para uma oferta que chegou com a corrida
     * já em andamento (oferta encadeada) — essa tarja permanece até o toque, o timer ou o clique em Aceitar/Recusar.
     * Operações de histórico (parse/gravação de JSON) rodam fora da main thread.
     */
    private fun handleTripActiveScreen(source: String, texts: List<String> = emptyList()) {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        if (isArrivedScreen(texts)) handleArrivedScreen(source)
        val prevTripSeen = lastTripScreenAt[platformKey] ?: 0L
        lastTripScreenAt[platformKey] = now
        IdleWatcher.markActivity() // corrida em andamento não conta como tempo sem corridas

        val offerTime = lastOfferTimes[platformKey] ?: 0L
        val chainedOfferActive = offerDuringTrip[platformKey] == true && now - offerTime < CHAINED_OFFER_WINDOW_MS
        if (chainedOfferActive) return

        if (::overlay.isInitialized && overlay.isShowing(source)) {
            overlay.hide(source)
            lastSignatures.remove(platformKey)
        }

        if (source == "99" && texts.any { it.lowercase().trim().startsWith("chegue antes de") }) {
            confirm99AcceptByDeadline(now, offerTime)
            return
        }

        val isTransition = now - prevTripSeen > TRIP_SCREEN_GRACE_MS
        if (!isTransition) return

        if (source.equals("inDrive", ignoreCase = true)) {
            DiagLog.log("inDrive-ACEITE", "tela de corrida aceita: ${texts.take(25)}")
            handleInDriveAccepted(now, texts)
            return
        }

        // Uber: aceite só pelo toque no botão "Aceitar" (o último toque podia ser o X da oferta recusada)
        if (source.equals("Uber", ignoreCase = true)) return

        // Transição para a tela "a caminho do embarque" logo após uma oferta = ACEITE.
        // 99: o aceite é um toque em QUALQUER região do card (sem texto "Aceitar") — o instante exato é o do
        // toque que antecedeu a navegação para o embarque.
        val lastPrice = lastPrices[platformKey]
        val offerIsRecent = offerTime > 0L && now - offerTime < 75_000L
        if (!offerIsRecent || lastPrice == null || lastPrice <= 0.0) return
        val tapAt = lastUserClickAt[platformKey] ?: 0L
        val acceptedByTap = tapAt >= offerTime && now - tapAt < 20_000L
        val acceptedAt = if (acceptedByTap) tapAt else now
        val via = if (acceptedByTap) "clique" else "tela"
        ioExecutor.execute {
            try {
                val acceptedItem = store.markAccepted(source, lastPrice, acceptedAt, via, windowMs = 75_000L + (now - acceptedAt))
                // Notificação SOMENTE quando um aceite novo foi de fato registrado
                if (acceptedItem != null) notifyAcceptedRide(platformKey, source, acceptedItem)
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro ao registrar aceite de corrida $source: ${e.message}")
            }
        }
    }

    @Volatile private var lastChegue99At = 0L

    /**
     * 99: "Chegue antes de HH:MM" só existe com corrida ACEITA, do aceite até a chegada ao embarque (26/11: em todas
     * as aceitas). 2ª via do aceite quando "Corrida aceita" não foi lido: corrida aceita em curso → é ela; oferta lida
     * há até 2 min → aceita essa; senão a oferta não foi lida (26/11 09:08 e 13:35) → cria o card aceito.
     */
    private fun confirm99AcceptByDeadline(now: Long, offerTime: Long) {
        if (now - lastChegue99At < 20_000L) return
        lastChegue99At = now
        val price = lastPrices["99"]?.takeIf { it > 0.0 && offerTime > 0L && now - offerTime < 120_000L }
        val tapAt = lastUserClickAt["99"] ?: 0L
        val acceptedAt = if (price != null && tapAt >= offerTime && now - tapAt < 20_000L) tapAt else now
        ioExecutor.execute {
            try {
                if (store.hasActiveAcceptedTrip("99", now)) return@execute
                // Card encadeado tocado guardado vale mais que a última oferta só lida (pode ser outra, não tocada)
                val item = price?.takeIf { store.chainedTap99() == null }?.let { store.markAccepted("99", it, acceptedAt, "chegue antes de", windowMs = 120_000L + (now - acceptedAt)) }
                if (item != null) {
                    DiagLog.log("99-ACEITE", "\"Chegue antes de\" sem aceite registrado → oferta R$ $price aceita")
                    if (lastOfferIsReservation["99"] == true) store.markReservation(item) else notifyAcceptedRide("99", "99", item)
                    return@execute
                }
                val tapped = store.chainedTap99()?.optDouble("price", 0.0)
                val t = store.addAcceptedWithoutOffer("99", now, "chegue antes de", "Corrida aceita sem oferta lida (\"Chegue antes de\" visto) — confira o valor")
                if (tapped != null && tapped > 0.0) notifyAcceptedRide("99", "99", t)
                DiagLog.log("99-ACEITE", if (tapped != null && tapped > 0.0) "\"Chegue antes de\" sem aceite → card encadeado tocado R$ $tapped aceito"
                    else "\"Chegue antes de\" sem aceite e sem oferta recente → card criado (valor pela tela final)")
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro ao registrar aceite 99 (chegue antes de): ${e.message}")
            }
        }
    }

    /**
     * inDrive: o aceite vem do PASSAGEIRO (depois da contra-oferta), muitas vezes antes de o OCR ler a oferta.
     * Registra o aceite com o VALOR COMBINADO (última contra-oferta) na oferta lida; se ela não foi lida,
     * cria o registro a partir do card tocado na lista. Depois mostra a notificação com os mapas.
     */
    private fun handleInDriveAccepted(now: Long, texts: List<String> = emptyList()) {
        val pending = pendingInDriveRide?.takeIf { now - it.at < 10 * 60_000L }
        // Valor COMBINADO exibido na tela da corrida aceita ("R$ 20 · Dinheiro"); senão, última contra-oferta
        val screenPrice = parseInDriveAgreedPrice(texts)
        val bid = screenPrice ?: lastPrices["indrive"]
        val prices = listOfNotNull(pending?.price, bid, lastOffers["indrive"]?.price)
        if (prices.isEmpty()) {
            // Sem nenhum valor de referência (ex: app reiniciado com a corrida já em andamento):
            // não arrisca marcar outra oferta como aceita
            android.util.Log.w("CoPilot", "Corrida inDrive aceita, mas sem valor de referência para identificar a oferta")
            return
        }
        ioExecutor.execute {
            try {
                // A TELA da corrida aceita é a verdade: embarque, paradas e destino. Casa a oferta pelo EMBARQUE; o
                // preço só quando a tela não trouxe endereço.
                val screenAddrs = texts.map { it.trim() }.filter { t ->
                    !t.startsWith("sinet.") && t.length >= 8 && t.contains("(") && OfferParser.isLikelyAddress(t)
                }.map { OfferParser.cleanAddress(it) }
                // A tela de corrida aceita reaparece (voltar ao app, chat, mapa) até o embarque: se já há uma corrida
                // aceita ativa com o mesmo embarque/destino (ou, sem endereço, o mesmo valor), é ELA — não um novo aceite
                val active = store.findActiveAccepted("inDrive", screenAddrs.firstOrNull(),
                    screenAddrs.drop(1).lastOrNull(), screenPrice, now)
                if (active != null) {
                    if (screenAddrs.size > 2) store.setStops(active, screenAddrs.subList(1, screenAddrs.size - 1))
                    DiagLog.log("inDrive-ACEITE", "tela de corrida aceita reapareceu: mesma corrida (${Store.formatDateTime(active)}), sem novo card")
                    return@execute
                }
                var item = if (screenAddrs.isNotEmpty()) {
                    store.markAcceptedByPickup("inDrive", screenAddrs.first(), now, "tela", 15 * 60_000L,
                        screenAddrs.drop(1).lastOrNull())
                } else {
                    store.markAccepted("inDrive", null, now, "tela", 10 * 60_000L, prices)
                }
                if (item != null) DiagLog.log("inDrive-ACEITE", "oferta casada pelo ${if (screenAddrs.isNotEmpty()) "embarque (${screenAddrs.first()})" else "preço"}")
                if (item == null && pending != null && (screenAddrs.isEmpty() || OfferParser.sameAddress(pending.pickupAddress, screenAddrs.first()))) {
                    val totalKm = pending.perKm?.takeIf { it > 0.0 }?.let { pending.price / it }
                    val pickupKm = pending.pickupKm ?: 0.0
                    val tripKm = totalKm?.let { (it - pickupKm).coerceAtLeast(0.1) } ?: 0.1
                    item = store.addManualEntry(mapOf(
                        "type" to "ride", "auto" to true, "source" to "inDrive",
                        "price" to pending.price, "time" to pending.at,
                        "pickupKm" to pickupKm, "tripKm" to tripKm,
                        "rating" to pending.rating,
                        "pickupAddress" to pending.pickupAddress, "dropoffAddress" to pending.dropoffAddress,
                        "acceptedAt" to now, "acceptedVia" to "tela",
                    ))
                    android.util.Log.i("CoPilot", "✅ ACEITE da corrida registrado: inDrive R$ ${pending.price} (criado do card tocado) em ${Store.formatDateTime(now)} (via tela)")
                }
                if (item == null && screenPrice != null) {
                    // Oferta não lida (17/11 08:12, R$ 27): cria o card a partir da tela de corrida aceita — valor
                    // "R$ 27 · PIX" e endereços (embarque, paradas, destino) que ela mostra
                    val addrs = screenAddrs
                    item = store.addManualEntry(mapOf(
                        "type" to "ride", "auto" to true, "source" to "inDrive",
                        "price" to screenPrice, "time" to now,
                        "pickupAddress" to addrs.firstOrNull(), "dropoffAddress" to addrs.drop(1).lastOrNull(),
                        "acceptedAt" to now, "acceptedVia" to "tela",
                    ))
                    DiagLog.log("inDrive-ACEITE", "oferta não lida: card criado da tela de aceite (R$ $screenPrice, ${addrs.size} endereço(s))")
                }
                if (item == null) {
                    DiagLog.log("inDrive-ACEITE", "aceite visto, mas sem oferta lida, card tocado ou valor na tela para registrar")
                    return@execute
                }
                if (bid != null && bid > 0.0) store.updateAgreedPrice(item, bid)
                // Endereços da tela de aceite substituem os da oferta (embarque, paradas, destino)
                if (screenAddrs.isNotEmpty()) {
                    val fixMap = HashMap<String, Any?>()
                    fixMap["pickupAddress"] = screenAddrs.first()
                    if (screenAddrs.size >= 2) fixMap["dropoffAddress"] = screenAddrs.last()
                    store.updateHistoryItem(item, fixMap)
                    store.setStops(item, if (screenAddrs.size > 2) screenAddrs.subList(1, screenAddrs.size - 1) else emptyList())
                }
                lastOffers.remove("indrive") // notificação usa os dados do histórico (valor combinado)
                notifyAcceptedRide("indrive", "inDrive", item)
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro ao registrar aceite inDrive: ${e.message}")
            }
        }
    }

    private val inDriveAgreedPriceRe = Regex(
        """R\$\s*(\d+(?:[.,]\d{1,2})?)\s*[·•.\-–|]\s*(?:dinheiro|pix|cart[ãa]o)""", RegexOption.IGNORE_CASE
    )

    private fun parseInDriveAgreedPrice(texts: List<String>): Double? =
        inDriveAgreedPriceRe.find(texts.joinToString(" | "))?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()

    private fun parseInDriveCardTap(texts: List<String>): PendingInDriveRide? {
        val joined = texts.joinToString(" | ")
        val price = Regex("""R\$\s*(\d+(?:[.,]\d{1,2})?)(?![\d.,]*\s*/\s*km)""", RegexOption.IGNORE_CASE)
            .findAll(joined).mapNotNull { it.groupValues[1].replace(',', '.').toDoubleOrNull() }.firstOrNull { it >= 4.0 }
            ?: return null
        val perKm = Regex("""R\$\s*(\d+(?:[.,]\d+)?)\s*/\s*km""", RegexOption.IGNORE_CASE).find(joined)
            ?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        val pickupKm = Regex("""~\s*(\d+(?:[.,]\d+)?)\s*km""", RegexOption.IGNORE_CASE).find(joined)
            ?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        val rating = texts.firstNotNullOfOrNull { t -> t.trim().takeIf { Regex("""^[345][.,]\d{1,2}$""").matches(it) }?.replace(',', '.')?.toDoubleOrNull() }
        val addresses = texts.map { it.trim() }.filter { OfferParser.isLikelyAddress(it) }
        return PendingInDriveRide(price, pickupKm, perKm, rating, addresses.getOrNull(0), addresses.getOrNull(1), System.currentTimeMillis())
    }

    /**
     * Tela de corrida EM VIAGEM (passageiro a bordo: "Finalizar viagem", "Encerrar viagem"...).
     * Registra o INÍCIO caso o clique em "Iniciar viagem" não tenha sido capturado (ex: botão de deslizar).
     */
    /** PIN do passageiro pedido: chegada (se faltou) + INÍCIO da viagem. */
    private fun handlePinRequest(source: String, texts: List<String>) {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        if (now - (lastTripStartHandledAt[platformKey] ?: 0L) < 10_000L) return
        val pinText = texts.firstOrNull { OfferParser.isPinRequest(it) }
        val passenger = OfferParser.pinPassengerName(pinText)
        DiagLog.log("ETAPA", "$source: pedido de PIN do passageiro (${pinText?.take(60)}) → início da viagem")
        handleArrivedScreen(source)
        handleTripInProgressScreen(source, strong = true, passenger = passenger)
    }

    private fun handleTripInProgressScreen(source: String, strong: Boolean = false, passenger: String? = null) {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        lastTripScreenAt[platformKey] = now
        val offerTime = lastOfferTimes[platformKey] ?: 0L
        val chainedOfferActive = offerDuringTrip[platformKey] == true && now - offerTime < CHAINED_OFFER_WINDOW_MS
        if (!chainedOfferActive && ::overlay.isInitialized && overlay.isShowing(source)) {
            overlay.hide(source)
            lastSignatures.remove(platformKey)
        }
        if (now - (lastTripStartHandledAt[platformKey] ?: 0L) < 10_000L) return
        lastTripStartHandledAt[platformKey] = now
        ioExecutor.execute {
            try {
                val r = store.markTripStartedChained(source, now, if (strong) "PIN" else "tela", strong, passenger)
                val startedItem = r.started
                if (r.closedPrevious != null) DiagLog.log("FIM", "$source: corrida anterior (${Store.formatDateTime(r.closedPrevious)}) encerrada — a seguinte começou${if (passenger != null) " (PIN de $passenger)" else ""}")
                when {
                    r.created -> DiagLog.log("ETAPA", "$source: PIN de $passenger sem corrida aceita → card criado (corrida encadeada sem oferta lida)")
                    startedItem != null -> DiagLog.log("ETAPA", "$source: ${if (strong) "PIN" else "tela de viagem em andamento"} → início registrado")
                    !strong -> DiagLog.log("ETAPA", "$source: tela de viagem em andamento → é a corrida já iniciada (nada a marcar)")
                }
                if (startedItem != null && store.isReservation(startedItem)) {
                    notifyAcceptedRide(platformKey, source, startedItem)
                }
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro ao registrar início de corrida $source: ${e.message}")
            }
        }
    }

    /**
     * 99: "Agradecemos" / "Ótima corrida!" logo depois de concluir — aparece em TODA corrida encerrada (22/11: 12 vezes,
     * sempre no fim; Camilla, Lucimara, Danie e Rogério ficaram sem fim porque o pedido de avaliação não foi lido).
     * Vale como o "Encerrar": só fecha corrida já iniciada, e não repete um fim registrado há menos de 3 min.
     */
    @Volatile private var lastButtonSyncAt = 0L
    private fun syncAddressButton() {
        lastButtonSyncAt = System.currentTimeMillis()
        mainHandler.post { try { AddressButton.sync(this, store) { x, y -> captureDestinationAt(x, y) } } catch (_: Exception) {} }
    }

    private fun toastMain(msg: String) = mainHandler.post {
        try { android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show() } catch (_: Exception) {}
    }

    /**
     * Botão flutuante do tablet: lê a janela da plataforma sob o botão e envia o DESTINO ao celular. Texto da
     * acessibilidade primeiro; se a janela não expõe texto (99), OCR só dela.
     */
    private fun captureDestinationAt(x: Int, y: Int) {
        var win: android.view.accessibility.AccessibilityWindowInfo? = null
        var bounds = Rect()
        var source: String? = null
        try {
            val cands = ArrayList<Triple<android.view.accessibility.AccessibilityWindowInfo, Rect, String>>()
            for (w in windows) {
                if (w.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val pkg = w.root?.packageName?.toString() ?: continue
                if (isOurApp(pkg)) continue
                val src = resolveSource(pkg) ?: continue
                val r = Rect(); w.getBoundsInScreen(r)
                if (r.width() < dp(120) || r.height() < dp(120)) continue
                cands.add(Triple(w, r, src))
            }
            // A janela sob o botão; senão, a de centro mais próximo na horizontal (tela dividida)
            val pick = cands.firstOrNull { it.second.contains(x, y) } ?: cands.minByOrNull { kotlin.math.abs(it.second.centerX() - x) }
            if (pick != null) { win = pick.first; bounds = pick.second; source = pick.third }
        } catch (_: Exception) {}
        val src = source
        if (win == null || src == null) {
            toastMain("📍 Arraste o botão para cima da janela da Uber, 99 ou inDrive")
            DiagLog.log("BOTAO-GPS", "toque em ($x,$y): nenhuma janela de plataforma")
            return
        }
        val texts = ArrayList<String>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 40 || texts.size > 400) return
            n.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.add(it) }
            n.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != texts.lastOrNull() }?.let { texts.add(it) }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        try { walk(win.root, 0) } catch (_: Exception) {}
        val fromTree = OfferParser.destinationLine(src, texts)
        if (fromTree != null) { sendButtonDestination(src, fromTree, "texto"); return }
        AddressButton.setBusy(true)
        ocrWindowLines(bounds) { lines ->
            AddressButton.setBusy(false)
            val addr = OfferParser.destinationLine(src, lines)
            if (addr != null) sendButtonDestination(src, addr, "OCR")
            else {
                toastMain("📍 $src: destino não encontrado na tela (linha com número abaixo da rota)")
                DiagLog.log("BOTAO-GPS", "$src: destino não encontrado | ${lines.take(20).joinToString(" | ").take(400)}")
            }
        }
    }

    private fun sendButtonDestination(source: String, address: String, via: String) {
        DiagLog.log("BOTAO-GPS", "$source: destino lido ($via) → \"$address\"")
        ioExecutor.execute { try { store.confirmNavAddress(source, address) } catch (_: Exception) {} }
        RideRelay.sendAddress(this, source, "DESTINO", address) { ok, msg ->
            toastMain(if (ok) "📲 Destino enviado ao celular: $address" else "Destino NÃO enviado: $msg")
        }
    }

    /** OCR de uma região da tela; linhas de cima para baixo (callback na main thread). */
    private fun ocrWindowLines(bounds: Rect, cb: (List<String>) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || bounds.isEmpty) { cb(emptyList()); return }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(res: ScreenshotResult) {
                    val hw = res.hardwareBuffer
                    val bmp = Bitmap.wrapHardwareBuffer(hw, res.colorSpace)
                    if (bmp == null) { hw.close(); cb(emptyList()); return }
                    ocr99Executor.execute {
                        try {
                            val left = bounds.left.coerceIn(0, bmp.width - 1); val top = bounds.top.coerceIn(0, bmp.height - 1)
                            val w = bounds.width().coerceAtMost(bmp.width - left); val h = bounds.height().coerceAtMost(bmp.height - top)
                            val crop = Bitmap.createBitmap(bmp, left, top, w, h).copy(Bitmap.Config.ARGB_8888, true)
                            hw.close()
                            maskOwnOverlays(crop, bounds)
                            textRecognizer.process(InputImage.fromBitmap(crop, 0))
                                .addOnSuccessListener(ocr99Executor) { vt ->
                                    val lines = vt.textBlocks.flatMap { it.lines }
                                        .sortedBy { it.boundingBox?.top ?: 0 }
                                        .map { it.text.trim() }.filter { it.isNotEmpty() && !isOwnOverlayText(it) }
                                    mainHandler.post { cb(lines) }
                                }
                                .addOnFailureListener { mainHandler.post { cb(emptyList()) } }
                        } catch (_: Exception) { mainHandler.post { cb(emptyList()) } }
                    }
                }
                override fun onFailure(errorCode: Int) { cb(emptyList()) }
            })
        } catch (_: Exception) { cb(emptyList()) }
    }

    @Volatile private var lastUberSnapAt = 0L
    @Volatile private var lastUberSnap = ""

    /**
     * Diagnóstico: com corrida da Uber aceita e aberta, guarda no diário os textos da tela (quando mudam, no máximo a
     * cada 15 s). 27/11 a corrida de 08:52 (R$ 54,89, até o Terminal 2) não teve início nem fim reconhecidos e o
     * diário não tinha o que a Uber mostrou.
     */
    private fun logUberTripScreen(texts: List<String>) {
        val now = System.currentTimeMillis()
        if (now - lastUberSnapAt < 15_000L) return
        val snap = texts.take(40).joinToString(" | ").take(700)
        if (snap.isBlank() || snap == lastUberSnap) return
        lastUberSnapAt = now
        lastUberSnap = snap
        ioExecutor.execute {
            try { if (store.hasOpenAccepted("Uber", now)) DiagLog.log("UBER-TELA", snap) } catch (_: Exception) {}
        }
    }

    /** Pares (horário, valor) do "Histórico de corridas" da 99 vistos uma vez: só valem quando a 2ª leitura confirma. */
    private val history99Seen = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun record99RideHistory(pairs: List<Pair<Long, Double>>) {
        if (pairs.isEmpty()) return
        val now = System.currentTimeMillis()
        history99Seen.entries.removeIf { now - it.value > 10 * 60_000L }
        val confirmed = pairs.filter { (at, v) ->
            val key = "$at/$v"
            val first = history99Seen.putIfAbsent(key, now)
            first != null && first > 0L
        }
        if (confirmed.isEmpty()) return
        ioExecutor.execute {
            for ((at, v) in confirmed) {
                try {
                    store.fillPriceFromHistory99(at, v)?.let { t ->
                        history99Seen["$at/$v"] = -1L // aplicado: não repete
                        DiagLog.log("HISTORICO", "99: valor R$ ${"%.2f".format(v)} da corrida de ${Store.formatDateTime(at)} (Histórico de corridas da 99) → card ${Store.formatDateTime(t)} sem valor")
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private var last99RewardsAt = 0L
    /** Central de ganhos da 99 → card de recompensas do dia com o que falta para o total da plataforma. */
    private fun record99Rewards(e: OfferParser.DayEarnings99) {
        val now = System.currentTimeMillis()
        if (now - last99RewardsAt < 20_000L) return
        last99RewardsAt = now
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.MONTH, e.month - 1); cal.set(java.util.Calendar.DAY_OF_MONTH, e.day)
        if (cal.timeInMillis > now + 24 * 3600_000L) cal.add(java.util.Calendar.YEAR, -1)
        ioExecutor.execute {
            try {
                store.upsertDayRewards99(cal.timeInMillis, e.total, e.rewards)?.let { v ->
                    DiagLog.log("GANHOS", "99: central de ganhos ${e.day}/${e.month} total R$ ${"%.2f".format(e.total)}, " +
                        "recompensas R$ ${"%.2f".format(e.rewards)} → card de recompensas R$ ${"%.2f".format(v)} (o que falta no dia)")
                }
            } catch (_: Exception) {}
        }
    }

    private var last99CancelFeeAt = 0L
    /**
     * Taxa de deslocamento paga pela 99 em cancelamento julgado justo (tela do cancelamento ou "Detalhes") → no card
     * da corrida cancelada, que passa a contar nos ganhos. Postado no main: roda DEPOIS do handleCanceled da mesma
     * leitura (mesmo ioExecutor de uma thread).
     */
    private fun record99CancelFee(at: Long, value: Double, cancelScreen: Boolean) {
        val now = System.currentTimeMillis()
        if (now - last99CancelFeeAt < 15_000L) return
        last99CancelFeeAt = now
        mainHandler.post {
            ioExecutor.execute {
                try {
                    store.applyCancelFee("99", at, value, cancelOpen = cancelScreen)?.let { r ->
                        DiagLog.log("GANHOS", "99: taxa de deslocamento R$ ${"%.2f".format(value)} (${Store.formatDateTime(at)}) → " +
                            if (r == "aplicada") "no card da corrida cancelada" else "card da corrida cancelada criado (aceite não lido)")
                    }
                } catch (_: Exception) {}
            }
        }
    }

    /** "Agradecemos" / "Ótima corrida!" / "Deixe um elogio" (o OCR traz "Ótima corrida!" entre aspas: 25/11 11:43). */
    private fun is99ThanksText(raw: String): Boolean {
        val t = raw.trim().trim('"', '“', '”', '\'', ' ').lowercase()
        return t == "agradecemos" || t.startsWith("ótima corrida") || t.startsWith("otima corrida") || t == "deixe um elogio"
    }

    private fun handle99ThanksScreen() {
        val now = System.currentTimeMillis()
        val lastEnd = maxOf(lastRatingEndAt["99"] ?: 0L, lastTapEndAt["99"] ?: 0L)
        if (now - lastEnd < 3 * 60_000L) return
        DiagLog.log("FIM", "99: tela \"Agradecemos\" após concluir a corrida")
        handleTripEndedScreen("99", byTap = true)
    }

    /** Último momento em que o botão deslizante "Finalizar corrida" da 99 estava na tela (0 = não visto). */
    @Volatile private var finalizar99SeenAt = 0L

    /** Último momento em que o botão "Iniciar com PIN" da 99 estava na tela (0 = não visto). */
    @Volatile private var iniciarPin99SeenAt = 0L

    /**
     * 99: "Iniciar com PIN" é o botão da tela de espera no embarque (26/11 13:39: só ele, sem "Digite o PIN de…", e o
     * início da corrida se perdeu). Visto = CHEGADA. Quando some e a tela seguinte é a navegação/corrida em andamento,
     * é o INÍCIO. O diálogo "Digite o PIN de…" ou um cancelamento resolvem por conta própria.
     */
    private fun track99IniciarPin(texts: List<String>, isNavigation: Boolean) {
        val now = System.currentTimeMillis()
        if (texts.any { it.lowercase().contains("iniciar com pin") }) {
            if (iniciarPin99SeenAt == 0L) mainHandler.post { handleArrivedScreen("99") }
            iniciarPin99SeenAt = now
            return
        }
        val seen = iniciarPin99SeenAt
        if (seen == 0L) return
        val lower = texts.joinToString(" | ").lowercase()
        if (now - seen > 10 * 60_000L || texts.any { OfferParser.isPinRequest(it) } || isCanceledNotice(lower)) {
            iniciarPin99SeenAt = 0L
            return
        }
        if (!isNavigation && !isTripInProgressScreen(texts, "99")) return
        if (lower.contains("por favor, aguarde") || lower.contains("cobrar uma taxa de")) return // ainda na espera
        iniciarPin99SeenAt = 0L
        DiagLog.log("ETAPA", "99: \"Iniciar com PIN\" (visto até ${Store.formatDateTime(seen)}) seguido da navegação → início da viagem")
        mainHandler.post { handleTripInProgressScreen("99", strong = true) }
    }

    /** 1ª tela de navegação da 99 depois do último fim (≈ aceite) e a mais recente; 15 min sem navegação recomeça. */
    @Volatile private var nav99Since = 0L
    @Volatile private var nav99LastAt = 0L

    private fun track99Navigation() {
        val now = System.currentTimeMillis()
        if (nav99Since == 0L || now - nav99LastAt > 15 * 60_000L) nav99Since = now
        nav99LastAt = now
    }

    /**
     * 99: o fim da corrida é o botão deslizante "Finalizar corrida" — a 99 é lida por imagem, então deslizar não gera
     * toque. Enquanto a corrida anda, o botão aparece em toda leitura; quando some e a tela seguinte é outro estado da
     * 99 (chegada da próxima, navegação até o embarque, "Buscando", avaliação…), a corrida acabou na última vez em que
     * o botão estava visível. Antes o fim só vinha da avaliação, que a 99 não mostra entre corridas encadeadas:
     * em 25/11 a maioria só "terminava" no PIN da corrida seguinte (até 40 min depois) e uma ficou aberta.
     */
    private fun track99Finalizar(texts: List<String>) {
        val now = System.currentTimeMillis()
        if (texts.any { it.lowercase().contains("finalizar corrida") }) {
            finalizar99SeenAt = now
            return
        }
        val seen = finalizar99SeenAt
        if (seen == 0L) return
        if (now - seen > 3 * 60_000L) { finalizar99SeenAt = 0L; return } // sumiu há muito tempo: não dá para afirmar
        if (!is99AfterFinalizar(texts)) return // leitura parcial/ruído: espera um estado conhecido
        finalizar99SeenAt = 0L
        mainHandler.post { handle99Finalized(seen) }
    }

    /**
     * Estado seguinte ao "Finalizar corrida". Fortes (só existem depois do fim): chegada/PIN/embarque da próxima,
     * avaliação, agradecimento, cobrança em dinheiro. Fracos ("buscando", "solicitações", "corrida aceita"…) só valem
     * SEM a navegação na tela: 27/11 05:58 o banner do inDrive ("…perder as melhores solicitações") entrou na leitura
     * da 99 com a navegação ainda aberta e encerrou a corrida da Elisa 4 min antes; a encadeada herdou início e fim
     * falsos. O "Corrida aceita" da encadeada também aparece com a corrida atual andando.
     */
    private fun is99AfterFinalizar(texts: List<String>): Boolean {
        if (isArrivedScreen(texts) || isTripEndedScreen(texts, "99") || texts.any { OfferParser.isPinRequest(it) }) return true
        val j = texts.joinToString(" | ").lowercase()
        if (listOf(
                "iniciar com pin", "por favor, aguarde", "agradecemos", "ótima corrida", "deixe um elogio", "você ganhou", "voce ganhou",
                "avalie", "como foi", "chegue antes", "a caminho do embarque", "cobrar do passageiro",
            ).any { j.contains(it) }) return true
        val navigating = j.contains("km/h") || texts.any { it.trim().lowercase().let { t -> t == "a ir" || t.startsWith("a ir ") } }
        if (navigating) return false
        return listOf("corrida aceita", "buscando", "conectar", "solicitações", "solicitacoes").any { j.contains(it) }
    }

    private fun handle99Finalized(seenAt: Long) {
        val now = System.currentTimeMillis()
        // A avaliação que vier em seguida é desta mesma corrida (não pode fechar a encadeada)
        lastTapEndAt["99"] = now
        lastTripEndedHandledAt["99"] = now
        lastTripScreenAt.remove("99")
        val navSince = nav99Since
        nav99Since = 0L
        ioExecutor.execute {
            try {
                val r = store.markFinalized99(seenAt, navSince)
                DiagLog.log("FIM", "99: \"Finalizar corrida\" deslizado (${Store.formatDateTime(seenAt)}) → " + when (r) {
                    "realizada" -> "corrida REALIZADA"
                    "inferida" -> "corrida aceita sem início visto → REALIZADA (início inferido)"
                    "repetida" -> "mesma corrida finalizada de novo (fim anterior há até 5 min) → fim atualizado, nenhum card criado"
                    else -> "sem corrida aceita (oferta não lida) → card criado, aceite/início inferidos em ${Store.formatDateTime(if (navSince > 0L) navSince else seenAt)}, valor pela tela final"
                })
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro ao registrar fim 99: ${e.message}")
            }
        }
    }

    private fun handleTripEndedScreen(source: String, byTap: Boolean = false) {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        lastTripScreenAt.remove(platformKey)
        offerDuringTrip.remove(platformKey)
        if (platformKey == "99") nav99Since = 0L
        if (now - (lastTripEndedHandledAt[platformKey] ?: 0L) < 10_000L) return
        // A avaliação que vem logo depois do "Encerrar" é da MESMA corrida: não pode fechar a próxima (encadeada)
        if (!byTap && now - (lastTapEndAt[platformKey] ?: 0L) < 3 * 60_000L) {
            DiagLog.log("FIM", "$source: pedido de avaliação logo após \"Encerrar\" — mesma corrida, nada a fazer")
            return
        }
        // Pedido de avaliação repetido logo após outro que já encerrou uma corrida: é a MESMA tela (22/11 99 12:13 e
        // 12:14 — o 2º encerrava a corrida encadeada recém-aceita)
        if (!byTap && now - (lastRatingEndAt[platformKey] ?: 0L) < 3 * 60_000L) {
            DiagLog.log("FIM", "$source: pedido de avaliação repetido — mesma corrida, nada a fazer")
            return
        }
        if (byTap) lastTapEndAt[platformKey] = now
        lastTripEndedHandledAt[platformKey] = now
        ioExecutor.execute {
            try {
                val ok = store.markTripEnded(source, now, onlyStarted = byTap)
                if (ok && !byTap) lastRatingEndAt[platformKey] = now
                DiagLog.log("FIM", "$source: ${if (byTap) "toque em Encerrar" else "pedido de avaliação do passageiro"} → ${if (ok) "corrida REALIZADA" else "nenhuma corrida ${if (byTap) "iniciada" else "aceita em andamento"} para encerrar"}")
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Erro ao registrar fim de corrida $source: ${e.message}")
            }
        }
        if (::notificationController.isInitialized) {
            // Só apaga a notificação se ela for desta plataforma (outra corrida pode estar em andamento)
            notificationController.cancel(source)
        }
        lastNotifiedOfferTime.remove(platformKey)
    }

    /**
     * Diagnóstico (somente builds debuggable): registra a pilha da main thread quando ela fica
     * bloqueada por mais de 700ms — causa de tarja "congelada" (toque e timer não processados).
     */
    private fun startMainThreadWatchdog() {
        val debuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable || watchdogRunning) return
        watchdogRunning = true
        Thread({
            val mainThread = Looper.getMainLooper().thread
            while (watchdogRunning) {
                val answered = java.util.concurrent.atomic.AtomicBoolean(false)
                val pingAt = android.os.SystemClock.uptimeMillis()
                mainHandler.post { answered.set(true) }
                var reported = false
                while (!answered.get() && watchdogRunning) {
                    try { Thread.sleep(100) } catch (_: InterruptedException) { return@Thread }
                    val blockedMs = android.os.SystemClock.uptimeMillis() - pingAt
                    if (!reported && blockedMs > 700) {
                        val trace = mainThread.stackTrace
                        // Main thread OCIOSA (esperando mensagem): o atraso é do próprio watchdog (tela desligada /
                        // economia de energia), não um travamento — não reporta
                        // Ociosa = só o laço de mensagens do Android no topo (MessageQueue.next, nativePollOnce, ou
                        // PerfettoTrace dentro do Looper no Android 16), nenhum código do app ou de UI
                        val idle = trace.take(3).any { it.className == "android.os.MessageQueue" && it.methodName.startsWith("next") } ||
                            trace.firstOrNull()?.methodName == "nativePollOnce" ||
                            trace.take(4).all { it.className.startsWith("android.os.") }
                        if (idle) continue
                        reported = true
                        val stack = trace.take(25).joinToString("\n    at ")
                        android.util.Log.w("CoPilot", "🐢 MAIN THREAD BLOQUEADA >700ms. Pilha:\n    at $stack")
                    }
                }
                if (reported) {
                    android.util.Log.w("CoPilot", "🐢 Main thread liberada após ${android.os.SystemClock.uptimeMillis() - pingAt}ms")
                }
                try { Thread.sleep(250) } catch (_: InterruptedException) { return@Thread }
            }
        }, "CoPilot-Watchdog").apply { isDaemon = true }.start()
    }

    private fun isUberDescubraList(texts: List<String>): Boolean {
        if (texts.none { it.equals("Descubra", ignoreCase = true) }) return false
        return texts.any { t ->
            val s = t.trim().lowercase()
            s == "lembretes" || s == "aeroportos" || s == "promoções" || s == "promocoes" || s.contains("reservas")
        }
    }

    private fun isReservationOffer(source: String, offer: Offer, now: Long): Boolean {
        val joined = offer.rawTexts.joinToString(" | ").lowercase()
        if (joined.contains("reserva") || joined.contains("reserve") || joined.contains("agendad")) return true
        if (!source.equals("Uber", ignoreCase = true)) return false
        val fromDescubra = now - uberDescubraSeenAt < 120_000L
        val openedByTap = now - (lastUserClickAt["uber"] ?: 0L) < 5_000L
        return fromDescubra && openedByTap
    }

    /** Diagnóstico (debug): textos completos da 1ª leitura de cada oferta, para calibrar regras. */
    private fun logOfferTextsOnce(source: String, sig: String, offer: Offer) {
        val debuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable || !loggedOfferTextSigs.add(sig)) return
        android.util.Log.d("CoPilot", "📋 Textos da oferta $source R$ ${offer.price}: ${offer.rawTexts.take(60)}")
    }

    /** Pinta de preto as tarjas do próprio app no print (coordenadas de tela → recorte [cropBounds]). */
    private fun maskOwnOverlays(bmp: Bitmap, cropBounds: Rect?) {
        if (!::overlay.isInitialized || !bmp.isMutable) return
        val rects = overlay.visibleOverlayRects()
        if (rects.isEmpty()) return
        try {
            val canvas = android.graphics.Canvas(bmp)
            val paint = android.graphics.Paint().apply { color = Color.BLACK }
            val dx = cropBounds?.left ?: 0
            val dy = cropBounds?.top ?: 0
            for (r in rects) {
                canvas.drawRect((r.left - dx).toFloat(), (r.top - dy).toFloat(), (r.right - dx).toFloat(), (r.bottom - dy).toFloat(), paint)
            }
        } catch (_: Exception) {}
    }

    /** Linhas com a assinatura da tarja do Amigão (reserva caso a máscara falhe). */
    private val ownOverlayTextRe = Regex(
        """\d\s*min\s*•\s*R|oferta\s*m[ií]n|valor\s*ideal|/h\s*R\$|embarque\s*\d+\s*min\s*•""",
        RegexOption.IGNORE_CASE,
    )
    private fun isOwnOverlayText(t: String): Boolean = ownOverlayTextRe.containsMatchIn(t)

    private fun coreSignature(offer: Offer): String =
        "${offer.source}|${offer.price}|${offer.pickupKm}|${offer.pickupMin}|${offer.tripKm}|${offer.tripMin}"

    private fun minWindowSizePx(): Int = if (tabletModeActive) dp(64) else dp(180)

    /** Limites usados pelo OCR: no modo Tablet, toda a região do app (painel + cards flutuantes que ultrapassam). */
    private fun ocrBoundsFor(source: String): Rect =
        if (tabletModeActive) findPlatformRegion(source) else findPlatformWindowBounds(source)

    /**
     * União de todas as janelas da plataforma (painel da tela dividida + janelas flutuantes do card de oferta).
     * Cobre o card que ultrapassa o espaço delimitado do app na tela dividida.
     */
    private fun findPlatformRegion(source: String): Rect {
        // Plataforma não visível (coberta / fora da tela): nada a ler
        val pane = findPlatformWindowBounds(source)
        if (pane.isEmpty) return pane
        val region = Rect(pane)
        try {
            for (w in windows) {
                val r = Rect()
                w.getBoundsInScreen(r)
                if (r.width() < dp(64) || r.height() < dp(48)) continue
                val root = w.root ?: continue
                val rootPkg = root.packageName?.toString() ?: ""
                if (isOurApp(rootPkg) || !isSameApp(rootPkg, source)) continue
                region.union(r)
            }
        } catch (e: Exception) {
            android.util.Log.w("CoPilot", "Erro ao obter região de $source: ${e.message}")
        }
        return region
    }

    /**
     * Painel da plataforma na tela: a janela PRINCIPAL do app (activity, com título — ex: "99 Motorista"),
     * nunca janelas flutuantes (ex: card expandido da 99 que se estende sobre as outras janelas divididas).
     * Retorna vazio se a plataforma não está visível (sem janela, ou coberta por outro app — ex: o próprio
     * Amigão em tela cheia). Cache curto (5s) para não usar limites de uma janela que já saiu da tela.
     */
    private fun findPlatformWindowBounds(source: String): Rect {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        val cached = windowBoundsCache[platformKey]
        if (cached != null && !cached.isEmpty && (now - (windowBoundsCacheTime[platformKey] ?: 0L) < 5_000L)) {
            return cached
        }

        val bounds = Rect()
        try {
            val all = windows
            data class Cand(val w: android.view.accessibility.AccessibilityWindowInfo, val r: Rect, val titled: Boolean)
            val candidates = ArrayList<Cand>()
            val otherApps = ArrayList<Pair<android.view.accessibility.AccessibilityWindowInfo, Rect>>()
            for (w in all) {
                if (w.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val r = Rect()
                w.getBoundsInScreen(r)
                if (r.width() < dp(150) || r.height() < dp(150)) continue
                val rootPkg = w.root?.packageName?.toString() ?: continue
                if (isSameApp(rootPkg, source) && !isOurApp(rootPkg)) {
                    candidates.add(Cand(w, r, !w.title.isNullOrBlank()))
                } else {
                    otherApps.add(w to r)
                }
            }
            // Prefere a janela da activity (com título); flutuantes só se não houver outra
            val pool = candidates.filter { it.titled }.ifEmpty { candidates }
            val best = pool
                .filter { c -> otherApps.none { (o, or) -> o.layer > c.w.layer && or.contains(c.r) } } // não coberta
                .maxByOrNull { it.r.width() * it.r.height() }
            if (best != null) bounds.set(best.r)
        } catch (e: Exception) {
            android.util.Log.w("CoPilot", "Erro ao obter bounds da janela de $source: ${e.message}")
        }
        if (!bounds.isEmpty) {
            windowBoundsCache[platformKey] = Rect(bounds)
            windowBoundsCacheTime[platformKey] = now
        } else {
            windowBoundsCache.remove(platformKey)
        }
        return bounds
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun isOurApp(pkg: String): Boolean {
        val p = pkg.lowercase().trim()
        return p == packageName.lowercase() || p == "ai.gcodeflow" || p == "ai.gcodeflow.copilot"
    }

    private fun isLauncher(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p.contains("launcher") || p.contains("home") || p.contains("trebuchet")
    }

    private fun isSameApp(pkg: String, source: String): Boolean {
        val p = pkg.lowercase()
        return when (source.lowercase().trim()) {
            "uber" -> p.contains("uber")
            "99" -> p.contains("99") || p.contains("didi")
            "indrive" -> p.contains("indrive") || p.contains("sinet")
            else -> false
        }
    }

    private fun resolveSource(pkg: String): String? {
        val p = pkg.lowercase()
        if (p.contains("ubercab") || p.contains("uber")) return "Uber"
        if (p.contains("app99") || p.contains("taxis99") || p.contains("didi") || p.contains("99")) return "99"
        if (p.contains("indriver") || p.contains("indrive") || p.contains("sinet")) return "inDrive"
        return null
    }

    private fun captureScreenshot(source: String, offer: Offer, cropBounds: Rect? = null) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

        val sig = offer.signature()
        val now = System.currentTimeMillis()

        // Evita capturar a mesma oferta repetidamente
        if (sig == lastCapturedSignature && (now - lastScreenshotTime < 10000L)) {
            return
        }

        // Se já está capturando ou intervalo mínimo do Android (< 1500ms), agenda retry
        if (isCapturingScreenshot || (now - lastScreenshotTime < 1500L)) {
            mainHandler.postDelayed({
                if (sig != lastCapturedSignature && !isCapturingScreenshot) {
                    captureScreenshot(source, offer, cropBounds)
                }
            }, 800L)
            return
        }

        isCapturingScreenshot = true
        lastCapturedSignature = sig
        lastScreenshotTime = now

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                ioExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshotResult: ScreenshotResult) {
                        isCapturingScreenshot = false
                        lastScreenshotTime = System.currentTimeMillis()
                        try {
                            val hwBuffer = screenshotResult.hardwareBuffer
                            val colorSpace = screenshotResult.colorSpace
                            val bitmap = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                            if (bitmap != null) {
                                // Se estiver em tela dividida, recorta EXATAMENTE a divisão da janela do app lido
                                val processedBitmap: Bitmap = if (cropBounds != null && !cropBounds.isEmpty) {
                                    val left = cropBounds.left.coerceIn(0, bitmap.width)
                                    val top = cropBounds.top.coerceIn(0, bitmap.height)
                                    val width = cropBounds.width().coerceAtMost(bitmap.width - left)
                                    val height = cropBounds.height().coerceAtMost(bitmap.height - top)
                                    if (width > 50 && height > 50) {
                                        Bitmap.createBitmap(bitmap, left, top, width, height)
                                    } else {
                                        bitmap
                                    }
                                } else {
                                    bitmap
                                }

                                // Redimensiona para metade para salvar rapidamente e economizar espaço
                                val targetWidth = (processedBitmap.width / 2).coerceAtLeast(1)
                                val targetHeight = (processedBitmap.height / 2).coerceAtLeast(1)
                                val scaledBitmap = Bitmap.createScaledBitmap(processedBitmap, targetWidth, targetHeight, true)
                                val softwareBitmap = scaledBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                scaledBitmap.recycle()
                                if (processedBitmap !== bitmap) {
                                    processedBitmap.recycle()
                                }

                                val savedUri = ScreenshotHelper.saveBitmap(
                                    this@OfferAccessibilityService,
                                    softwareBitmap,
                                    source,
                                    offer
                                )
                                android.util.Log.i("CoPilot", "Screenshot da oferta $source salvo com sucesso (recorte=${cropBounds != null}): $savedUri")
                            } else {
                                android.util.Log.w("CoPilot", "Bitmap nulo ao capturar screenshot")
                            }
                            hwBuffer.close()
                        } catch (e: Exception) {
                            android.util.Log.w("CoPilot", "Erro ao processar screenshot: ${e.message}")
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        isCapturingScreenshot = false
                        android.util.Log.w("CoPilot", "Falha ao capturar screenshot automático (código $errorCode)")
                        // Se erro for intervalo muito curto (código 3), tenta novamente após 1s
                        if (errorCode == 3) {
                            mainHandler.postDelayed({
                                if (sig == lastCapturedSignature) {
                                    lastScreenshotTime = 0L
                                    captureScreenshot(source, offer, cropBounds)
                                }
                            }, 1000L)
                        }
                    }
                }
            )
        } catch (e: Exception) {
            isCapturingScreenshot = false
            android.util.Log.w("CoPilot", "Falha na chamada takeScreenshot: ${e.message}")
        }
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > MAX_DEPTH || out.size >= MAX_TEXTS) return
        val nodePkg = node.packageName?.toString() ?: ""
        if (isOurApp(nodePkg)) return

        val txt = node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val desc = node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }

        // Filtra a pílula de saldo diário da Uber/99 no topo da tela (ex: "R$ 25,96" na barra superior)
        // O card de corrida NUNCA fica no topo da tela (y < 100dp); apenas o saldo diário do motorista fica lá.
        val r = Rect()
        node.getBoundsInScreen(r)
        // No modo Tablet, nós recortados/fora da área visível (card que ultrapassa a janela) não são a pílula de saldo
        val isClipped = tabletModeActive && (r.isEmpty || !node.isVisibleToUser)
        val isTopBar = !isClipped && r.top < dp(100) && r.bottom < dp(160)
        val isPriceOnly = (txt != null && isStandalonePrice(txt)) || (desc != null && isStandalonePrice(desc))
        if (isTopBar && isPriceOnly) {
            // Ignora o saldo acumulado no topo da tela para não contaminar o valor da corrida
            for (i in 0 until node.childCount) {
                collect(node.getChild(i), out, depth + 1)
            }
            return
        }

        if (txt != null) {
            out.add(txt)
        }
        if (desc != null && desc != txt) {
            out.add(desc)
        }
        for (i in 0 until node.childCount) {
            collect(node.getChild(i), out, depth + 1)
        }
    }

    private fun isStandalonePrice(t: String): Boolean {
        val s = t.trim()
        return (s.startsWith("R$") || s.startsWith("R\$")) && Regex("""^R\$\s*\d+([.,]\d{2})?$""", RegexOption.IGNORE_CASE).matches(s)
    }

    /**
     * Rotação, tela dividida ou mudança de tamanho de janela: os limites cacheados deixam de valer.
     * Fecha a tarja e limpa caches para reposicionar na nova geometria imediatamente.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        windowBoundsCache.clear()
        windowBoundsCacheTime.clear()
        if (::overlay.isInitialized) overlay.hideAll()
        lastSignatures.clear()
        nullScansCount.clear()
    }

    override fun onInterrupt() {
        if (::overlay.isInitialized) overlay.hideAll()
        lastSignatures.clear()
        nullScansCount.clear()
    }

    fun notifySettingsChanged(newSettings: Settings) {
        android.util.Log.i("CoPilot", "Configurações atualizadas no serviço: ${newSettings.blacklistedAddresses.size} endereços indesejados")
        lastSignatures.clear()
        dismissedSignatures.clear()
        dismissedPrices.clear()
        dismissedUntil.clear()
    }

    private var touchWatcher: TouchWatcher? = null
    @Volatile private var lastTouch99At = 0L

    /**
     * Toque na tela (instante, sem posição) com card da 99 visível. Com corrida em andamento, o card tocado fica
     * guardado como o aceite encadeado (ver [Store.setChainedTap99]); outro card tocado depois o substitui.
     */
    /**
     * Toque na tela (sem posição): a janela que fica em FOCO depois dele diz de quem é o toque — na tela dividida o
     * Android passa o foco à janela tocada. 99: card da oferta. Uber: botão preto de iniciar/encerrar (a Uber 4.607,
     * de 26/11, deixou de gerar o clique nesses botões; 27/11 R$ 54,89 sem início nem fim).
     */
    private fun onScreenTouch(at: Long) {
        scanHandler.post {
            val uberBefore = try { uberTripButtons() } catch (_: Exception) { null }
            scanHandler.postDelayed({
                val focused = try { focusedPlatform() } catch (_: Exception) { null }
                when (focused) {
                    "99" -> on99Touch(at)
                    "Uber" -> if (uberBefore != null && (uberBefore.first != null || uberBefore.second != null)) {
                        scanHandler.postDelayed({ checkUberButtonTap(at, uberBefore) }, 2_000L)
                    }
                }
            }, 350L)
        }
    }

    /** Plataforma da janela de app em foco (ou ativa). */
    private fun focusedPlatform(): String? {
        val apps = windows.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
        val w = apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive } ?: return null
        val pkg = w.root?.packageName?.toString() ?: return null
        return if (isOurApp(pkg)) null else resolveSource(pkg)
    }

    /** Botões de iniciar/encerrar visíveis na janela da Uber: (início, fim). Null se a Uber não está na tela. */
    private fun uberTripButtons(): Pair<String?, String?>? {
        val w = windows.firstOrNull { w ->
            w.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION &&
                w.root?.packageName?.toString()?.let { resolveSource(it) == "Uber" } == true
        } ?: return null
        val texts = ArrayList<String>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 40 || texts.size > 400) return
            n.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.add(it) }
            n.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.add(it) }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(w.root, 0)
        fun slide(t: String, verb: String) = t.lowercase().let { it.startsWith("deslize") && it.contains(verb) }
        return texts.firstOrNull { matchesTripStart(it) || slide(it, "inici") } to
            texts.firstOrNull { matchesTripEnd(it) || slide(it, "encerr") || slide(it, "finaliz") }
    }

    /** Toque na janela da Uber com o botão na tela: se o botão sumiu, o toque foi nele. */
    private fun checkUberButtonTap(at: Long, before: Pair<String?, String?>) {
        val after = try { uberTripButtons() } catch (_: Exception) { null } ?: return
        val (startBtn, endBtn) = before
        when {
            startBtn != null && after.first == null -> {
                if (at - (lastTripStartHandledAt["uber"] ?: 0L) < 10_000L) return // o clique já registrou
                DiagLog.log("UBER-TOQUE", "toque na janela da Uber com \"$startBtn\" na tela e o botão sumiu → início")
                onTripStartTap("Uber", "uber", at, "toque")
            }
            endBtn != null && after.second == null -> {
                DiagLog.log("UBER-TOQUE", "toque na janela da Uber com \"$endBtn\" na tela e o botão sumiu → fim")
                handleTripEndedScreen("Uber", byTap = true)
            }
            else -> DiagLog.log("UBER-TOQUE", "toque na janela da Uber com \"${startBtn ?: endBtn}\" na tela, botão continua (não foi nele)")
        }
    }

    private fun on99Touch(at: Long) {
        val seenAt = lastOfferSeenAt["99"] ?: 0L
        if (at - seenAt > 3_000L) return
        val offer = lastOffers["99"] ?: return
        val offerAt = lastOfferTimes["99"] ?: return
        if (offer.price <= 0.0 || seenAt - offerAt > 90_000L) return
        if (at - lastTouch99At < 1_500L) return
        lastTouch99At = at
        val duringTrip = offerDuringTrip["99"] == true
        ioExecutor.execute {
            try {
                if (duringTrip || store.hasActiveAcceptedTrip("99", at)) {
                    store.setChainedTap99(offer, offerAt, at)
                    DiagLog.log("99-TOQUE", "toque com o card R$ ${offer.price} na tela e corrida em andamento → guardado até a próxima corrida aceita")
                } else {
                    DiagLog.log("99-TOQUE", "toque com o card R$ ${offer.price} na tela (sem corrida em andamento)")
                }
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        touchWatcher?.stop()
        touchWatcher = null
        watchdogRunning = false
        LinkManager.stop()
        IdleWatcher.stop()
        try {
            unregisterReceiver(testReceiver)
        } catch (_: Exception) {}
        uberPendingScanRunnable = null
        pendingTrailingScans.clear()
        scanHandler.removeCallbacksAndMessages(null)
        scanThread.quitSafely()
        offerHandler.removeCallbacksAndMessages(null)
        offerThread.quitSafely()
        ocr99Handler.removeCallbacksAndMessages(null)
        ocr99Thread.quitSafely()
        ocr99Executor.shutdown()
        if (::overlay.isInitialized) overlay.hideAll()
        // A notificação da corrida aceita NÃO é apagada aqui: o serviço reinicia (atualização, falta de
        // memória) e a notificação sumia com a corrida ainda em andamento
        if (instance === this) instance = null
        lastSignatures.clear()
        nullScansCount.clear()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: OfferAccessibilityService? = null

        private const val SCAN_INTERVAL_MS = 250L
        private const val MIN_SCAN_GAP_MS = 120L
        private const val INDRIVE_OCR_RETRY_MS = 1_200L
        private const val INDRIVE_OCR_MAX_RETRIES = 6
        private const val SUBSCRIBED_EVENT_TYPES =
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_WINDOWS_CHANGED or
                AccessibilityEvent.TYPE_VIEW_CLICKED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED or
                AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
        private const val OFFER_GONE_RELEASE_MS = 3_000L
        private const val TRIP_SCREEN_GRACE_MS = 30_000L
        private const val CHAINED_OFFER_WINDOW_MS = 60_000L
        private const val MAX_DEPTH = 35
        private const val MAX_TEXTS = 400
    }
}
