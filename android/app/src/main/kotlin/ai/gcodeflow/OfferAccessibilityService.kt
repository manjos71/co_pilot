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
    private val lastNotifiedOfferTime = ConcurrentHashMap<String, Long>()

    private val windowBoundsCache = ConcurrentHashMap<String, Rect>()
    private val windowBoundsCacheTime = ConcurrentHashMap<String, Long>()

    private val mainHandler = Handler(Looper.getMainLooper())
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
    private var last99OcrScanAt = 0L
    private var last99CapturedSignature = ""
    private var last99CaptureTime = 0L
    @Volatile
    private var isScanningInDriveOcr = false
    private var lastInDriveOcrScanAt = 0L
    private var lastCapturedSignature: String? = null
    private var lastDebugLogAt = 0L

    // Controle de espera para ajuste de zoom no inDrive (3 segundos a partir da seleção da corrida)
    private var inDriveRideSelectedAt = 0L
    private var currentInDriveRideKey: String? = null
    private var inDrivePendingScanRunnable: Runnable? = null

    // Varredura pós-animação para cards da Uber
    private var uberPendingScanRunnable: Runnable? = null
    private var lastUberPartialScanAt = 0L

    private val testReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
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
                    baseEval.copy(
                        overallStatus = SemaforoStatus.PURPLE,
                        kmStatus = SemaforoStatus.PURPLE,
                        hourStatus = SemaforoStatus.PURPLE,
                        matchedBlacklist = matchedBlacklist,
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

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = Store(this)
        overlay = OverlayController(this)
        notificationController = OfferNotificationController(this)
        instance = this

        try {
            val filter = IntentFilter().apply {
                addAction("ai.gcodeflow.TEST_OVERLAY")
                addAction("ai.gcodeflow.copilot.TEST_OVERLAY")
                addAction("ai.gcodeflow.TEST_NOTIFICATION")
                addAction("ai.gcodeflow.NOTIFY_ACCEPTED_ITEM")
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
            info.eventTypes = AccessibilityEvent.TYPES_ALL_MASK
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            info.flags = info.flags or
                    AccessibilityServiceInfo.DEFAULT or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            info.notificationTimeout = 16
            serviceInfo = info
            ScreenshotHelper.ensureFoldersExist(this)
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
        val pkg = event.packageName?.toString() ?: ""
        if (isOurApp(pkg)) return

        val settings = store.settings()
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
        if (source != null && (System.currentTimeMillis() - lastDebugLogAt > 1500L)) {
            android.util.Log.d("CoPilot", "Evento $source recebido: pkg=$pkg, type=${AccessibilityEvent.eventTypeToString(event.eventType)}")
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

        // 1. DETECÇÃO IMEDIATA DE CLIQUE EM "RECUSAR" OU "ACEITAR" ("Tenho interesse", "X", etc):
        // Destrói a tarja no exato instante do toque (0ms) sem esperar o timer de scan!
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val isDecline = isDeclineClick(event)
            val isAccept = isAcceptClick(event)
            if (isDecline || isAccept) {
                val actionName = if (isDecline) "Recusar" else "Aceitar"
                android.util.Log.i("CoPilot", "Toque em '$actionName' detectado em $source. Destruindo tarja imediatamente!")
                if (isAccept) {
                    if (isReservaEventOrWindow(event)) {
                        android.util.Log.i("CoPilot", "Clique de aceite detectado em tela/evento com 'reserva'/'reserve'. Não registrando no histórico!")
                    } else {
                        store.markLastOfferAccepted(source, lastPrices[platformKey])
                        store.markTripStarted(source)
                        notifyAcceptedRide(platformKey, source)
                    }
                }
                if (source.equals("inDrive", ignoreCase = true)) {
                    inDrivePendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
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

            // Captura contra-oferta enviada pelo motorista no inDrive ("R$ 22", "R$ 24", etc):
            if (source.equals("inDrive", ignoreCase = true)) {
                val clickedTexts = event.text.joinToString(" ")
                val resId = event.source?.viewIdResourceName?.lowercase() ?: ""
                if (resId.contains("bid_btn_price") || clickedTexts.contains("R$")) {
                    Regex("""R\$\s*(\d+(?:[.,]\d+)?)""").find(clickedTexts)?.let { m ->
                        val bidVal = m.groupValues[1].replace(',', '.').toDoubleOrNull()
                        if (bidVal != null && bidVal > 0.0) {
                            lastPrices[platformKey] = bidVal
                            android.util.Log.i("CoPilot", "Contra-oferta inDrive registrada pelo motorista: R$ $bidVal")
                        }
                    }
                }
            }
        }

        // 2. ARQUITETURA PRINT-FIRST DEDICADA À 99 MOTORISTA:
        // Como o app da 99 é construído em Flutter e não expõe nós de texto na árvore de acessibilidade nativa,
        // o print da tela é a FONTE PRIMÁRIA E ABSOLUTA de todas as informações.
        // Captura a tela, grava o print visual e extrai os dados via OCR para alimentar o overlay.
        if (source.equals("99", ignoreCase = true) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val nowOcr = System.currentTimeMillis()
            val ocrDismissedUntil = dismissedUntil["99"] ?: 0L
            if (nowOcr >= ocrDismissedUntil) {
                if (!isScanning99Ocr && (nowOcr - last99OcrScanAt > 350L)) {
                    last99OcrScanAt = nowOcr
                    scan99ViaOcr(findPlatformWindowBounds("99"))
                    // Se for notificação ou mudança de estado de janela da 99, agenda scan secundário para compensar a animação de subida do card
                    if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED ||
                        event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                        mainHandler.postDelayed({
                            if (!isScanning99Ocr) {
                                scan99ViaOcr(findPlatformWindowBounds("99"))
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

        val isShowing = ::overlay.isInitialized && overlay.isShowing(source)
        val now = System.currentTimeMillis()

        // Se a tarja da plataforma já está visível na tela:
        // Throttling de 800ms para estabilidade absoluta (evita que múltiplos eventos do mesmo card reiniciem a tarja)
        // Se a tarja NÃO estiver visível, processa com latência ZERO (0ms) para subir instantaneamente!
        if (isShowing && (now - lastScanAt < 800L)) return

        // 2. Coleta de textos e extração com hierarquia de 3 níveis em cascata:
        var offer: Offer? = null
        val texts = ArrayList<String>(128)
        var detectedBounds: Rect? = null

        // Nível 1: Nó raiz do próprio evento (<1ms fast path)
        val eventNode = event.source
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
                for (window in windows) {
                    val r = Rect()
                    window.getBoundsInScreen(r)
                    if (r.width() < dp(180) || r.height() < dp(180)) continue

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
                    android.util.Log.i("CoPilot", "Nova corrida inDrive selecionada ($inDriveKey). Aguardando 3s para ajuste do zoom...")

                    inDrivePendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
                    val runnable = Runnable {
                        android.util.Log.i("CoPilot", "3s decorridos após seleção da corrida no inDrive. Escaneando com pinos estabilizados...")
                        inDrivePendingScanRunnable = null
                        scanInDriveNow()
                    }
                    inDrivePendingScanRunnable = runnable
                    mainHandler.postDelayed(runnable, 3000L)
                }

                // Se ainda estamos dentro da janela de 3s para o motorista ajustar o zoom:
                if (now - inDriveRideSelectedAt < 3000L) {
                    return
                }
            } else {
                // Não está com corrida selecionada (voltou para a lista geral)
                if (currentInDriveRideKey != null) {
                    currentInDriveRideKey = null
                    inDrivePendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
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
        } else if (texts.isNotEmpty() && (now - lastDebugLogAt > 1000L)) {
            lastDebugLogAt = now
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
                    scanInDriveViaOcr(detectedBounds ?: findPlatformWindowBounds("inDrive"))
                }
            }

            // Se a tela atual é a tela de corrida ativa / a caminho / embarque, marca a oferta anterior como aceita
            if (isTripActiveScreen(texts)) {
                val lastPrice = lastPrices[platformKey]
                if (lastPrice != null && lastPrice > 0.0) {
                    store.markLastOfferAccepted(source, lastPrice)
                }
                store.markTripStarted(source)
                if (::overlay.isInitialized && overlay.isShowing(source)) {
                    overlay.hide(source)
                    lastSignatures.remove(platformKey)
                }
                // Dispara a notificação da corrida aceita (com botões de Street View)
                notifyAcceptedRide(platformKey, source)
            } else if (isTripEndedScreen(texts)) {
                store.markTripEnded(source)
                if (::notificationController.isInitialized) {
                    notificationController.cancel()
                }
                lastNotifiedOfferTime.remove(platformKey)
            }

            val count = (nullScansCount[platformKey] ?: 0) + 1
            nullScansCount[platformKey] = count
            // Quando a oferta sumir da tela por 5 scans consecutivos, liberamos lastSignatures
            // para que caso a mesma oferta reapareça (ex: redispacho da Uber), ela possa ser lida sem travar.
            if (count >= 5) {
                lastSignatures.remove(platformKey)
                nullScansCount[platformKey] = 0
            }
            return
        }

        handleDetectedOffer(source, offer, detectedBounds)
    }

    private fun scanInDriveNow() {
        if (!store.settings().overlayEnabled || !store.settings().inDriveEnabled) return
        val activeRoot = rootInActiveWindow ?: return
        val rootPkg = activeRoot.packageName?.toString() ?: ""
        if (!isSameApp(rootPkg, "inDrive")) return

        val texts = ArrayList<String>(128)
        collect(activeRoot, texts, 0)
        if (texts.isEmpty()) return

        var detectedBounds: Rect? = null
        var offer = OfferParser.parse(texts, "inDrive")
        if (offer != null) {
            val r = Rect()
            activeRoot.getBoundsInScreen(r)
            if (r.width() >= dp(180) && r.height() >= dp(180)) {
                detectedBounds = r
            }
        } else {
            val collectedRoots = HashSet<Int>()
            for (window in windows) {
                val r = Rect()
                window.getBoundsInScreen(r)
                if (r.width() < dp(180) || r.height() < dp(180)) continue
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
            scanInDriveViaOcr(detectedBounds ?: findPlatformWindowBounds("inDrive"))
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
                uberPendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
                val runnable = Runnable {
                    uberPendingScanRunnable = null
                    scanUberNow(bounds)
                }
                uberPendingScanRunnable = runnable
                mainHandler.postDelayed(runnable, 150L)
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
            for (window in windows) {
                val r = Rect()
                window.getBoundsInScreen(r)
                if (r.width() < dp(180) || r.height() < dp(180)) continue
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

                                    val softwareBitmap = croppedBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    if (croppedBitmap !== bitmap) {
                                        croppedBitmap.recycle()
                                    }

                                    val image = InputImage.fromBitmap(softwareBitmap, 0)
                                    textRecognizer.process(image)
                                        .addOnSuccessListener { visionText ->
                                            val ocrTexts = ArrayList<String>()
                                            for (block in visionText.textBlocks) {
                                                for (line in block.lines) {
                                                    val t = line.text.trim()
                                                    if (t.isNotEmpty()) ocrTexts.add(t)
                                                }
                                            }

                                            // Identificação por cor dos balões do mapa no inDrive:
                                            // Balão Azul (círculo com ponto A) = Embarque (Pickup)
                                            // Balão Verde-Limão (círculo com ponto B) = Viagem (Trip)
                                            var blueLeg: Pair<Double, Int>? = null
                                            var limeLeg: Pair<Double, Int>? = null

                                            for (block in visionText.textBlocks) {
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

                                            if (blueLeg != null && limeLeg != null) {
                                                android.util.Log.i("CoPilot", "🎨 Balões do mapa inDrive detectados: Azul (Embarque A)=${blueLeg.first}km/${blueLeg.second}min | Verde-Limão (Viagem B)=${limeLeg.first}km/${limeLeg.second}min")
                                            }

                                            if (ocrTexts.isNotEmpty()) {
                                                android.util.Log.i("CoPilot", "🔍 inDrive OCR (${ocrTexts.size} textos): ${ocrTexts.take(15)}")
                                                val parsedOffer = OfferParser.parse(
                                                    texts = ocrTexts,
                                                    source = "inDrive",
                                                    explicitPickupKm = blueLeg?.first,
                                                    explicitPickupMin = blueLeg?.second,
                                                    explicitTripKm = limeLeg?.first,
                                                    explicitTripMin = limeLeg?.second,
                                                )
                                                if (parsedOffer != null) {
                                                    android.util.Log.i("CoPilot", "✅ Oferta inDrive lida via OCR com sucesso: R$ ${parsedOffer.price}, ${(parsedOffer.pickupKm + parsedOffer.tripKm)}km, ${(parsedOffer.pickupMin + parsedOffer.tripMin)}min")
                                                    val settings = store.settings()
                                                    if (settings.saveScreenshots) {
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
                                                    mainHandler.post {
                                                        handleDetectedOffer("inDrive", parsedOffer, bounds)
                                                    }
                                                } else {
                                                    android.util.Log.w("CoPilot", "inDrive OCR: leitura parcial ou incompleta dos 2 pinos")
                                                }
                                            }
                                            softwareBitmap.recycle()
                                            isScanningInDriveOcr = false
                                        }
                                        .addOnFailureListener {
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

    private fun extractInDriveRideKey(texts: List<String>): String? {
        val joined = texts.joinToString(" ")
        // Na lista geral de pedidos NÃO há botão "Aceitar por" nem marcadores PointA/PointB:
        val hasSelectedIndicators = joined.contains("Aceitar por", ignoreCase = true) ||
                texts.any { it.contains("PointA") || it.contains("PointB") }
        if (!hasSelectedIndicators) return null

        val name = texts.firstOrNull { it.matches(Regex("""^[A-ZÁÉÍÓÚÂÊÎÔÛÃÕÇ][a-záéíóúâêîôûãõç]{1,15}(?:\s+[A-ZÁÉÍÓÚÂÊÎÔÛÃÕÇ][a-záéíóúâêîôûãõç]{1,15})?$""")) } ?: ""
        val price = Regex("""R\$\s*(\d+)""").find(joined)?.value ?: ""
        val street = texts.firstOrNull { it.contains("Rua", ignoreCase = true) || it.contains("Av", ignoreCase = true) || it.contains("Avenida", ignoreCase = true) || it.contains("Praça", ignoreCase = true) } ?: ""

        val key = "${name}_${price}_${street.take(20)}".trim('_')
        return if (key.isNotEmpty()) key else "indrive_selected_ride"
    }

    private fun handleDetectedOffer(source: String, offer: Offer, detectedBounds: Rect?) {
        val platformKey = source.lowercase().trim()
        val settings = store.settings()
        val now = System.currentTimeMillis()

        nullScansCount[platformKey] = 0
        val sig = offer.signature()

        // VERIFICAÇÃO DE DISPENSAS (Toque para fechar ou botão recusar):
        // Se a oferta foi dispensada pelo motorista tocando na tarja, NÃO reabre a MESMA oferta por 15s!
        val until = dismissedUntil[platformKey] ?: 0L
        if (now < until) {
            val dSig = dismissedSignatures[platformKey]
            val dPrice = dismissedPrices[platformKey]
            val isSamePrice = dPrice != null && kotlin.math.abs(offer.price - dPrice) < 0.10
            if (sig == dSig || isSamePrice) {
                return
            }
        }

        if (sig == dismissedSignatures[platformKey]) return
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
                    return
                }
            }
        }

        lastSignatures[platformKey] = sig
        lastPrices[platformKey] = offer.price
        lastOffers[platformKey] = offer
        lastOfferTimes[platformKey] = now
        lastScanAt = now

        val evaluation = DecisionEngine.evaluate(offer, settings)
        lastEvaluations[platformKey] = evaluation

        // 3. Obtém com precisão absoluta as coordenadas da janela da aplicação ofertante (suporte a tela dividida)
        if (detectedBounds != null) {
            windowBoundsCache[platformKey] = detectedBounds
            windowBoundsCacheTime[platformKey] = now
        }
        val windowBounds = detectedBounds ?: findPlatformWindowBounds(source)

        // 4. SOBE A TARJA IMEDIATAMENTE (0ms) no thread principal
        if (settings.overlayEnabled) {
            overlay.show(
                source = source,
                offer = offer,
                e = evaluation,
                windowBounds = windowBounds,
                durationSeconds = settings.overlayDurationSeconds,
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

        // 5. Salva histórico em segundo plano (ioExecutor) para não travar a UI!
        ioExecutor.execute {
            store.addHistory(offer, evaluation)
        }

        // Salva captura de tela com delay de apenas 200ms para layout estar renderizado (exceto 99 cujo print já foi salvo diretamente pelo pipeline Print-First)!
        if (!source.equals("99", ignoreCase = true) && settings.saveScreenshots && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cropRect = if (windowBounds != null && !windowBounds.isEmpty) Rect(windowBounds) else null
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
                            ioExecutor.execute {
                                try {
                                    val softwareBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    val image = InputImage.fromBitmap(softwareBitmap, 0)
                                    textRecognizer.process(image)
                                        .addOnSuccessListener { visionText ->
                                            val ocrTexts = ArrayList<String>()
                                            val bitmapHeight = softwareBitmap.height
                                            for (block in visionText.textBlocks) {
                                                for (line in block.lines) {
                                                    val t = line.text.trim()
                                                    if (t.isEmpty()) continue

                                                    val lineBox = line.boundingBox
                                                    // Em modo tela dividida (Split-Screen), filtra textos que pertencem ao outro app (ex: Uber ao lado)
                                                    if (bounds != null && !bounds.isEmpty && lineBox != null) {
                                                        if (!Rect.intersects(bounds, lineBox)) {
                                                            continue
                                                        }
                                                    }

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
                                                val parsedOffer = OfferParser.parse(ocrTexts, "99")
                                                if (parsedOffer != null) {
                                                    val now = System.currentTimeMillis()
                                                    val sig = parsedOffer.signature()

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

                                                    // ALIMENTAÇÃO DIRETA DO OVERLAY A PARTIR DAS INFORMAÇÕES DO PRINT
                                                    mainHandler.post {
                                                        handleDetectedOffer("99", parsedOffer, bounds)
                                                    }
                                                } else {
                                                    // Se não é oferta, verifica se é corrida ativa (a caminho / embarque)
                                                    if (isTripActiveScreen(ocrTexts)) {
                                                        val lastPrice = lastPrices["99"]
                                                        if (lastPrice != null && lastPrice > 0.0) {
                                                            store.markLastOfferAccepted("99", lastPrice)
                                                        }
                                                        store.markTripStarted("99")
                                                        if (::overlay.isInitialized && overlay.isShowing("99")) {
                                                            overlay.hide("99")
                                                            lastSignatures.remove("99")
                                                        }
                                                        notifyAcceptedRide("99", "99")
                                                    } else if (isTripEndedScreen(ocrTexts)) {
                                                        store.markTripEnded("99")
                                                        if (::notificationController.isInitialized) {
                                                            notificationController.cancel()
                                                        }
                                                        lastNotifiedOfferTime.remove("99")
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
                                        .addOnFailureListener {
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
            mainHandler.postDelayed({
                if (!isScanning99Ocr) {
                    scan99ViaOcr(findPlatformWindowBounds("99"))
                }
            }, 300L)
        }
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

    private fun isReservaEventOrWindow(event: AccessibilityEvent): Boolean {
        val eventTexts = ArrayList<String>()
        for (t in event.text) {
            eventTexts.add(t.toString())
        }
        event.contentDescription?.let {
            eventTexts.add(it.toString())
        }
        if (eventTexts.isNotEmpty() && isReservaScreen(eventTexts)) return true

        try {
            val node = event.source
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

    private fun isTripActiveScreen(texts: List<String>): Boolean {
        if (isReservaScreen(texts)) return false
        // Se a tela contém um card com preço de nova oferta, NÃO é apenas navegação: é uma corrida encadeada/nova oferta!
        if (hasOfferCard(texts)) return false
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
                s.startsWith("iniciar viagem") ||
                s.startsWith("iniciar corrida") ||
                s.contains("para embarque")) {
                return true
            }
        }
        return false
    }

    private fun isTripEndedScreen(texts: List<String>): Boolean {
        for (t in texts) {
            val s = t.lowercase().trim()
            if (s.contains("viagem concluída") ||
                s.contains("viagem concluida") ||
                s.contains("corrida finalizada") ||
                s.contains("finalizar viagem") ||
                s.contains("finalizar corrida") ||
                s.contains("avaliar passageir") ||
                s.contains("recibo da viagem") ||
                s.contains("ganhos da viagem") ||
                s.contains("receber pagamento")) {
                return true
            }
        }
        return false
    }

    private fun notifyAcceptedRide(platformKey: String, source: String) {
        var offer = lastOffers[platformKey]
        var eval = lastEvaluations[platformKey]
        if (offer == null || eval == null) {
            val recents = store.history().filter { (it["source"] as? String)?.equals(source, ignoreCase = true) == true }
            val lastItem = recents.firstOrNull()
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
            val lastNotified = lastNotifiedOfferTime[platformKey] ?: 0L
            val offerTime = lastOfferTimes[platformKey] ?: 0L
            if (offerTime != lastNotified || System.currentTimeMillis() - lastNotified > 60_000L) {
                lastNotifiedOfferTime[platformKey] = if (offerTime > 0L) offerTime else System.currentTimeMillis()
                mainHandler.post {
                    notificationController.show(offer, eval)
                    android.util.Log.i("Amigão", "🔔 Notificação de corrida aceita exibida: $source R$ ${offer.price}")
                }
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

    private fun findPlatformWindowBounds(source: String): Rect {
        val platformKey = source.lowercase().trim()
        val now = System.currentTimeMillis()
        val cached = windowBoundsCache[platformKey]
        if (cached != null && !cached.isEmpty && (now - (windowBoundsCacheTime[platformKey] ?: 0L) < 60000L)) {
            return cached
        }

        val bounds = Rect()
        try {
            var maxArea = 0
            for (w in windows) {
                val r = Rect()
                w.getBoundsInScreen(r)
                // Ignora barras de sistema ou janelas espúrias menores que 150dp antes de tocar no root
                if (r.width() < dp(150) || r.height() < dp(150)) continue

                val root = w.root ?: continue
                val rootPkg = root.packageName?.toString() ?: ""
                if (isOurApp(rootPkg)) continue
                if (!isSameApp(rootPkg, source)) continue

                val area = r.width() * r.height()
                if (area > maxArea) {
                    maxArea = area
                    bounds.set(r)
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("CoPilot", "Erro ao obter bounds da janela de $source: ${e.message}")
        }
        if (!bounds.isEmpty) {
            windowBoundsCache[platformKey] = Rect(bounds)
            windowBoundsCacheTime[platformKey] = now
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
        val isTopBar = r.top < dp(100) && r.bottom < dp(160)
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

    override fun onDestroy() {
        try {
            unregisterReceiver(testReceiver)
        } catch (_: Exception) {}
        uberPendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
        uberPendingScanRunnable = null
        if (::overlay.isInitialized) overlay.hideAll()
        if (::notificationController.isInitialized) notificationController.cancel()
        if (instance === this) instance = null
        lastSignatures.clear()
        nullScansCount.clear()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: OfferAccessibilityService? = null

        private const val SCAN_INTERVAL_MS = 250L
        private const val MAX_DEPTH = 35
        private const val MAX_TEXTS = 400
    }
}
