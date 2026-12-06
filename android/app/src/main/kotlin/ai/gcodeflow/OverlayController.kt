package ai.gcodeflow

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.ConcurrentHashMap

/**
 * Overlay flutuante ("Tarja / Semáforo") exibido no topo da tela sobre os apps de corrida.
 * Suporta TELA DIVIDIDA (Multi-Window / Split Screen):
 * Cada tarja é dimensionada e posicionada exatamente dentro do espaço da respectiva plataforma.
 */
class OverlayController(private val context: Context) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())

    // Armazena as visualizações ativas indexadas pela plataforma (ex: "uber", "99", "indrive")
    private val activeViews = ConcurrentHashMap<String, View>()
    private val hideRunnables = ConcurrentHashMap<String, Runnable>()
    private val dismissCallbacks = ConcurrentHashMap<String, () -> Unit>()
    private val bannerExpireAt = ConcurrentHashMap<String, Long>()
    // Todas as views já adicionadas ao WindowManager (inclusive substituídas), para nunca deixar tarja órfã na tela
    private val attachedViews = java.util.Collections.newSetFromMap(ConcurrentHashMap<View, Boolean>())
    /** Área de cada tarja na tela: o OCR (99/inDrive) pinta essas áreas de preto para não ler a própria tarja. */
    private val screenRects = ConcurrentHashMap<View, Rect>()

    /** Retângulos (coordenadas de tela) das tarjas visíveis agora. */
    fun visibleOverlayRects(): List<Rect> = screenRects.values.map { Rect(it) }

    fun isShowing(source: String? = null): Boolean {
        return if (source != null) {
            activeViews.containsKey(source.lowercase().trim())
        } else {
            activeViews.isNotEmpty()
        }
    }

    fun show(
        source: String,
        offer: Offer,
        e: Evaluation,
        windowBounds: Rect? = null,
        durationSeconds: Int = 5,
        preferAccessibilityOverlay: Boolean = false,
        onDismiss: (() -> Unit)? = null,
    ) {
        val platformKey = source.lowercase().trim()

        val task = Runnable {
            // Remove a tarja anterior ANTES de registrar o novo callback
            // (hideNow limpa o callback antigo da plataforma para não haver sobreposição)
            hideNow(platformKey)
            if (onDismiss != null) {
                dismissCallbacks[platformKey] = onDismiss
            }

            // Dimensões da tela e cálculo para tela dividida (split screen)
            val displayMetrics = context.resources.displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            val isValidBounds = windowBounds != null &&
                !windowBounds.isEmpty &&
                windowBounds.width() >= dp(180) &&
                windowBounds.height() >= dp(180)

            val isSplitScreen = isValidBounds &&
                (windowBounds!!.width() < screenWidth * 0.90 || windowBounds.height() < screenHeight * 0.90)

            val isCompact = isSplitScreen && windowBounds!!.width() < dp(360)

            var bannerWidth: Int
            var posX: Int
            val posY: Int

            if (isSplitScreen && windowBounds != null) {
                // Tarja perfeitamente contida no espaço da janela da plataforma ofertada
                val marginH = dp(8)
                bannerWidth = (windowBounds.width() - marginH * 2).coerceAtLeast(dp(200))
                posX = windowBounds.left + marginH
                posY = (windowBounds.top + dp(68)).coerceAtLeast(dp(28))
            } else {
                // Modo tela cheia padrão: centralizado no topo, abaixo da status bar e cabeçalho
                bannerWidth = (screenWidth - dp(24)).coerceAtLeast(dp(280))
                posX = (screenWidth - bannerWidth) / 2
                posY = dp(56)
            }

            // Tarja 20% menor, centralizada no espaço que ocuparia
            val reducedWidth = (bannerWidth * SIZE_SCALE).toInt().coerceAtLeast(dp(170))
            posX += (bannerWidth - reducedWidth) / 2
            bannerWidth = reducedWidth

            // Garante que a tarja nunca ultrapasse a tela (bounds de janelas flutuantes podem sair dos limites)
            bannerWidth = bannerWidth.coerceAtMost(screenWidth - dp(8))
            posX = posX.coerceIn(0, (screenWidth - bannerWidth).coerceAtLeast(0))

            // Cor de fundo dinâmica do Filtro (Roxo / Marrom / Vermelho / Amarelo / Verde)
            val isPurpleBg = e.hasUnwantedLocation && e.unwantedLocationEffect.equals("purple_bg", ignoreCase = true)
            val isBrownBg = !isPurpleBg && e.isPickupExcessive && e.inDrivePickupExcessEffect.equals("brown_bg", ignoreCase = true)
            val isPurpleBorder = e.hasUnwantedLocation && e.unwantedLocationEffect.equals("purple_border", ignoreCase = true)
            val isBrownBorder = !isPurpleBorder && e.isPickupExcessive && e.inDrivePickupExcessEffect.equals("brown_border", ignoreCase = true)

            val isYellow = e.overallStatus == SemaforoStatus.REGULAR && !isPurpleBg && !isBrownBg
            val bgColor = when {
                isPurpleBg -> Color.parseColor("#7C3AED") // Roxo vibrante (Endereço Indesejado)
                isBrownBg -> Color.parseColor("#78350F")  // Marrom intenso (Embarque Longo inDrive)
                e.overallStatus == SemaforoStatus.BAD -> Color.parseColor("#991B1B")     // Vermelho intenso e sóbrio
                e.overallStatus == SemaforoStatus.REGULAR -> Color.parseColor("#FFCC00") // Amarelo (#FFCC00)
                e.overallStatus == SemaforoStatus.GOOD -> Color.parseColor("#15803D")    // Verde floresta (bom)
                else -> Color.parseColor("#1F2937")
            }
            val fgColor = if (isYellow) Color.parseColor("#111827") else Color.WHITE
            val strokeColor = if (isYellow) Color.parseColor("#111827") else Color.WHITE
            val boxBgColor = if (isYellow) Color.parseColor("#14000000") else Color.parseColor("#1FFFFFFF")

            // Fundo roxo: contorno na cor da corrida (vermelho ruim, amarelo atenção, verde boa)
            val purpleBgStroke = if (!isPurpleBg) null else when (e.baseStatus) {
                SemaforoStatus.BAD -> Color.parseColor("#EF4444")
                SemaforoStatus.REGULAR -> Color.parseColor("#FACC15")
                SemaforoStatus.GOOD -> Color.parseColor("#22C55E")
                else -> null
            }
            val cardStrokeWidth = when {
                isPurpleBorder || isBrownBorder -> dp(8)
                purpleBgStroke != null -> dp(6)
                else -> dp(1)
            }
            val cardStroke = when {
                purpleBgStroke != null -> purpleBgStroke
                isPurpleBorder -> Color.parseColor("#C084FC") // Contorno grosso roxo vibrante
                isBrownBorder -> Color.parseColor("#F59E0B")  // Contorno grosso âmbar/marrom vibrante
                isYellow -> Color.parseColor("#33000000")
                else -> Color.parseColor("#44FFFFFF")
            }

            val card = object : LinearLayout(context) {
                private var dismissed = false

                // Intercepta QUALQUER toque na tarja (inclusive nos filhos) e destrói imediatamente.
                override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
                    val action = ev?.actionMasked
                    if (action == MotionEvent.ACTION_DOWN) {
                        if (!dismissed) {
                            dismissed = true
                            android.util.Log.i("amigão", "Tarja de $platformKey tocada. Destruindo imediatamente!")
                            dismissByTouch(platformKey, this)
                        }
                        return true
                    }
                    // Consome o restante do gesto (MOVE/UP) para não vazar para a view já removida
                    return true
                }
            }.apply {
                orientation = LinearLayout.VERTICAL
                val padH = sdp(if (isCompact) 10f else 14f)
                val padV = sdp(if (isCompact) 8f else 10f)
                setPadding(padH, padV, padH, padV)
                background = GradientDrawable().apply {
                    setColor(bgColor)
                    cornerRadius = sdp(16f).toFloat()
                    setStroke(cardStrokeWidth, cardStroke)
                }
                elevation = sdp(10f).toFloat()
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                isClickable = true
                isFocusable = false
            }

            // ===== Layout estilo inDrive (fonte Inter): R$/HORA em destaque, R$/km ao lado =====
            val subColor = if (isYellow) Color.parseColor("#B3111827") else Color.parseColor("#D9FFFFFF")

            // --- 1. Cabeçalho: [App] [★ nota] [alertas] ............ [✕]
            val headerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = sdp(4f) }
            }
            headerRow.addView(createAppBadge(offer.source))

            if (offer.rating != null) {
                val ratingFormatted = if (offer.rating % 1.0 == 0.0) "%.1f".format(offer.rating) else "%.2f".format(offer.rating)
                val ratingColor = if (isYellow) Color.parseColor("#111827") else when (e.ratingStatus) {
                    SemaforoStatus.BAD -> Color.parseColor("#FCA5A5")
                    SemaforoStatus.GOOD -> Color.parseColor("#BBF7D0")
                    else -> Color.WHITE
                }
                headerRow.addView(TextView(context).apply {
                    text = "★ ${ratingFormatted.replace('.', ',')}"
                    setTextColor(ratingColor)
                    textSize = ssp(14f)
                    typeface = interBold
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginStart = sdp(7f) }
                })
            }
            if (e.hasUnwantedLocation) {
                headerRow.addView(createPill(e.matchedBlacklist?.let { "🚫 ${it.uppercase()}" } ?: "🚫 ÁREA DE RISCO",
                    Color.parseColor("#4C1D95"), Color.parseColor("#C084FC"), Color.WHITE))
            }
            if (e.isPickupExcessive) {
                headerRow.addView(createPill("⏳ ${e.inDrivePickupMin} MIN",
                    Color.parseColor("#451A03"), Color.parseColor("#F59E0B"), Color.parseColor("#FDE68A")))
            }
            headerRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            headerRow.addView(TextView(context).apply {
                text = "✕"
                setTextColor(fgColor)
                textSize = ssp(15f)
                typeface = interBold
                gravity = Gravity.CENTER
                setPadding(sdp(8f), sdp(1f), sdp(8f), sdp(1f))
                background = GradientDrawable().apply {
                    setColor(if (isYellow) Color.parseColor("#25000000") else Color.parseColor("#33FFFFFF"))
                    cornerRadius = sdp(12f).toFloat()
                }
            })
            card.addView(headerRow)

            // --- 2. Destaque: "R$48/h" grande + "R$ 1,70/km" ao lado (como "R$34  R$ 1,7/km" do inDrive)
            val heroRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
                isBaselineAligned = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            heroRow.addView(heroText("R$", ssp(20f), interBold, fgColor))
            if (e.perHour > 0.0) {
                heroRow.addView(heroText("%.0f".format(e.perHour), ssp(46f), interBlack, fgColor).apply {
                    includeFontPadding = false
                    letterSpacing = -0.03f
                })
                heroRow.addView(heroText("/h", ssp(18f), interBold, subColor).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = sdp(12f)
                })
                heroRow.addView(heroText("R$ ${"%.2f".format(e.perKm).replace('.', ',')}/km", ssp(19f), interMedium, fgColor))
            } else {
                // Minutos da viagem desconhecidos (card compacto da 99): destaque no R$/km
                heroRow.addView(heroText("%.2f".format(e.perKm).replace('.', ','), ssp(46f), interBlack, fgColor).apply {
                    includeFontPadding = false
                    letterSpacing = -0.03f
                })
                heroRow.addView(heroText("/km", ssp(18f), interBold, subColor))
            }
            card.addView(heroRow)

            // --- 3. Detalhes: "5,5 km • 12 min • R$ 10,00"
            val timeDisplay = if (e.totalMin >= 60) {
                "${e.totalMin / 60}h${(e.totalMin % 60).toString().padStart(2, '0')}"
            } else {
                "${e.totalMin} min"
            }
            val priceStr = "R$ " + (if (offer.price % 1.0 == 0.0) offer.price.toInt().toString() else "%.2f".format(offer.price).replace('.', ','))
            val timePart = if (offer.tripMinUnknown) "embarque ${offer.pickupMin} min" else timeDisplay
            card.addView(TextView(context).apply {
                text = "${"%.1f".format(e.totalKm).replace('.', ',')} km  •  $timePart  •  $priceStr"
                setTextColor(subColor)
                textSize = ssp(15f)
                typeface = interMedium
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = sdp(2f) }
            })

            // --- 3b. Custo da corrida (Settings → Custos do Veículo): deslocamento total × custo operacional/km
            try {
                val costJson = Store(context).settings().costConfigJson
                val perKm = VehicleCost.perKm(costJson)
                if (perKm != null && VehicleCost.showOnOverlay(costJson) && e.totalKm > 0.0) {
                    // Somente: deslocamento total da corrida (embarque + viagem) × custo operacional por km
                    val cost = e.totalKm * perKm
                    card.addView(TextView(context).apply {
                        text = "Custo R$ " + "%.2f".format(cost).replace('.', ',')
                        setTextColor(subColor)
                        textSize = ssp(14f)
                        typeface = interMedium
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { topMargin = sdp(2f) }
                    })
                }
            } catch (_: Exception) {}

            // --- 4. Corrida negociável (inDrive / 99 Negocia): contra-ofertas (Oferta mínima / Valor ideal)
            // Contraofertas: inDrive e 99 "Negocia" (o motor só calcula para corridas negociáveis)
            if (e.inDriveMinOffer != null && e.inDriveIdealOffer != null) {
                val metricsRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = sdp(8f) }
                }
                val minPrice = kotlin.math.ceil(e.inDriveMinOffer).toInt()
                val minPerKm = e.inDriveMinPerKm ?: (minPrice / e.totalKm)
                val idealPrice = kotlin.math.ceil(e.inDriveIdealOffer).toInt()
                val idealPerKm = e.inDriveIdealPerKm ?: (idealPrice / e.totalKm)
                metricsRow.addView(createOfferBox("Oferta mín.", minPrice, minPerKm, fgColor, subColor,
                    if (isYellow) strokeColor else Color.parseColor("#F59E0B"), boxBgColor, endMargin = true))
                metricsRow.addView(createOfferBox("Valor ideal", idealPrice, idealPerKm, fgColor, subColor,
                    if (isYellow) strokeColor else Color.parseColor("#22C55E"), boxBgColor, endMargin = false))
                card.addView(metricsRow)
            }

            // TYPE_ACCESSIBILITY_OVERLAY fica ACIMA das janelas flutuantes das plataformas (ex: card de oferta
            // da Uber/99 desenhado por cima da tela dividida) e não é ocultado por HIDE_OVERLAY_WINDOWS.
            // Sem isso, o toque pode cair no card da plataforma e a tarja parece "travada".
            val canDrawOverlays = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && android.provider.Settings.canDrawOverlays(context)
            val preferredType = if (preferAccessibilityOverlay || !canDrawOverlays) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }

            // Layout Params para posicionar a janela no WindowManager com aceleração de hardware e 0ms de animação
            val params = WindowManager.LayoutParams(
                bannerWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                preferredType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = posX
                y = posY
                windowAnimations = 0
            }

            val nowMs = System.currentTimeMillis()
            val existingExpire = bannerExpireAt[platformKey]
            val displayMs = if (existingExpire != null && existingExpire > nowMs) {
                (existingExpire - nowMs).coerceAtLeast(1000L)
            } else {
                val fullDuration = (durationSeconds.coerceIn(3, 10)) * 1000L
                bannerExpireAt[platformKey] = nowMs + fullDuration
                fullDuration
            }

            val added = tryAddView(card, params, preferredType)
            if (added) {
                activeViews[platformKey] = card
                // Área provisória (antes do layout) e, após o desenho, a área exata na tela
                screenRects[card] = Rect(params.x, params.y, params.x + bannerWidth, params.y + dp(260))
                card.post {
                    try {
                        val loc = IntArray(2)
                        card.getLocationOnScreen(loc)
                        if (card.width > 0 && card.height > 0 && attachedViews.contains(card)) {
                            screenRects[card] = Rect(loc[0], loc[1], loc[0] + card.width, loc[1] + card.height)
                        }
                    } catch (_: Exception) {}
                }
                // Timer ligado a ESTA view: mesmo que a chave tenha sido substituída, a view é removida.
                val hideTask = Runnable {
                    android.util.Log.i("amigão", "Duração da tarja de $source expirou (${displayMs}ms). Fechando automaticamente.")
                    if (activeViews[platformKey] === card) hideNow(platformKey) else removeViewSafely(card)
                }
                hideRunnables[platformKey] = hideTask
                handler.postDelayed(hideTask, displayMs)
                android.util.Log.i("amigão", "Tarja de $source exibida (type=${params.type}): bounds=$windowBounds, pos=($posX,$posY), w=$bannerWidth, tempo=${displayMs}ms")
            } else {
                dismissCallbacks.remove(platformKey)
                bannerExpireAt.remove(platformKey)
            }
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run()
        } else {
            handler.post(task)
        }
    }

    /**
     * Aquece o pipeline de renderização (contexto GL, shaders de cantos arredondados/borda/texto)
     * desenhando uma vez uma janela invisível. Sem isso, a 1ª tarja após o serviço iniciar
     * bloqueava a main thread por ~1s no primeiro desenho.
     */
    fun warmUp() {
        handler.post {
            try {
                val probe = LinearLayout(context).apply {
                    alpha = 0.01f
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#15803D"))
                        cornerRadius = dp(14).toFloat()
                        setStroke(dp(1), Color.WHITE)
                    }
                    addView(TextView(context).apply {
                        text = "R$ 0.00 ★"
                        textSize = 15f
                        typeface = interBlack
                        setTextColor(Color.WHITE)
                    })
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                }
                val params = WindowManager.LayoutParams(
                    dp(40),
                    dp(20),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 0
                    y = 0
                    windowAnimations = 0
                }
                wm.addView(probe, params)
                val started = android.os.SystemClock.uptimeMillis()
                handler.postDelayed({
                    try {
                        wm.removeViewImmediate(probe)
                    } catch (_: Exception) {}
                    android.util.Log.i("amigão", "Renderização da tarja aquecida (${android.os.SystemClock.uptimeMillis() - started}ms)")
                }, 1500L)
            } catch (e: Exception) {
                android.util.Log.w("amigão", "Falha ao aquecer renderização da tarja: ${e.message}")
            }
        }
    }

    fun hide(source: String? = null) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (source != null) {
                hideNow(source.lowercase().trim())
            } else {
                hideAll()
            }
        } else {
            handler.post {
                if (source != null) {
                    hideNow(source.lowercase().trim())
                } else {
                    hideAll()
                }
            }
        }
    }

    private fun hideNow(platformKey: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { hideNow(platformKey) }
            return
        }
        hideRunnables.remove(platformKey)?.let { handler.removeCallbacks(it) }
        dismissCallbacks.remove(platformKey)
        bannerExpireAt.remove(platformKey)
        activeViews.remove(platformKey)?.let { removeViewSafely(it) }
    }

    /**
     * Toque na tarja: some visualmente no mesmo frame e a janela é removida fora do
     * dispatch do próprio evento de toque (remover a janela dentro do dispatch pode travar o input).
     */
    private fun dismissByTouch(platformKey: String, view: View) {
        try {
            view.visibility = View.INVISIBLE
        } catch (_: Exception) {}
        val callback = dismissCallbacks[platformKey]
        handler.post {
            try {
                callback?.invoke()
            } catch (e: Exception) {
                android.util.Log.w("amigão", "Erro no callback de dismiss da tarja: ${e.message}")
            }
            if (activeViews[platformKey] === view) hideNow(platformKey) else removeViewSafely(view)
        }
    }

    private fun tryAddView(view: View, params: WindowManager.LayoutParams, preferredType: Int): Boolean {
        val types = if (preferredType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) {
            listOf(preferredType, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        } else {
            listOf(preferredType, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        }
        for (type in types) {
            try {
                params.type = type
                wm.addView(view, params)
                attachedViews.add(view)
                return true
            } catch (e: Exception) {
                android.util.Log.w("amigão", "Falha ao exibir tarja com type=$type: ${e.message}")
            }
        }
        android.util.Log.e("amigão", "Falha fatal ao exibir tarja: nenhum tipo de janela aceito")
        return false
    }

    private fun removeViewSafely(v: View) {
        screenRects.remove(v)
        if (!attachedViews.remove(v)) return
        try {
            v.visibility = View.GONE
        } catch (_: Exception) {}
        try {
            wm.removeViewImmediate(v)
        } catch (e: Exception) {
            try {
                wm.removeView(v)
            } catch (e2: Exception) {
                android.util.Log.w("amigão", "Falha ao remover tarja: ${e.message} / ${e2.message}")
            }
        }
    }

    fun hideAll() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { hideAll() }
            return
        }
        for (key in activeViews.keys.toList()) {
            hideNow(key)
        }
        // Remove qualquer tarja órfã (substituída sem remoção) que tenha ficado presa na tela
        for (v in attachedViews.toList()) {
            removeViewSafely(v)
        }
    }

    private fun heroText(value: String, size: Float, face: Typeface, color: Int): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            typeface = face
            setTextColor(color)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

    private fun createPill(label: String, bg: Int, stroke: Int, fg: Int): TextView =
        TextView(context).apply {
            text = label
            setTextColor(fg)
            textSize = ssp(11f)
            typeface = interBold
            maxLines = 1
            setPadding(sdp(6f), sdp(1f), sdp(6f), sdp(1f))
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = sdp(8f).toFloat()
                setStroke(dp(1), stroke)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = sdp(6f) }
        }

    /** Caixa de contra-oferta do inDrive: "R$34" (estilo inDrive) + "R$ 1,7/km". */
    private fun createOfferBox(
        label: String,
        price: Int,
        perKm: Double,
        fg: Int,
        sub: Int,
        stroke: Int,
        bg: Int,
        endMargin: Boolean,
    ): LinearLayout {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sdp(8f), sdp(5f), sdp(8f), sdp(5f))
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = sdp(10f).toFloat()
                setStroke(dp(1.5f), stroke)
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (endMargin) marginEnd = sdp(6f)
            }
        }
        box.addView(TextView(context).apply {
            text = label
            setTextColor(sub)
            textSize = ssp(11.5f)
            typeface = interMedium
        })
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = true
        }
        row.addView(heroText("R$", ssp(13f), interBold, fg))
        row.addView(heroText("$price", ssp(24f), interBlack, fg).apply { includeFontPadding = false })
        row.addView(heroText("  ${"%.2f".format(perKm).replace('.', ',')}/km", ssp(12.5f), interMedium, sub))
        box.addView(row)
        return box
    }

    // Fonte Inter (OFL) — sans-serif geométrica no estilo do inDrive. Fallback: Roboto do sistema.
    private fun loadFont(file: String, fallback: Typeface): Typeface = try {
        Typeface.createFromAsset(context.assets, "fonts/$file")
    } catch (_: Exception) {
        fallback
    }
    private val interMedium: Typeface by lazy { loadFont("Inter-Medium.ttf", Typeface.create("sans-serif-medium", Typeface.NORMAL)) }
    private val interBold: Typeface by lazy { loadFont("Inter-Bold.ttf", Typeface.DEFAULT_BOLD) }
    private val interBlack: Typeface by lazy { loadFont("Inter-Black.ttf", Typeface.create("sans-serif-black", Typeface.NORMAL)) }

    /** Dimensão/texto da tarja já reduzidos em 30%. */
    private fun sdp(v: Float): Int = dp(v * SIZE_SCALE)
    private fun ssp(v: Float): Float = v * SIZE_SCALE

    private fun createAppBadge(source: String): View {
        return TextView(context).apply {
            gravity = Gravity.CENTER
            typeface = interBlack
            layoutParams = LinearLayout.LayoutParams(sdp(26f), sdp(26f))
            when (source.lowercase().trim()) {
                "indrive" -> {
                    text = "D"
                    textSize = ssp(15f)
                    setTextColor(Color.parseColor("#2E6800"))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#76BC21"))
                        cornerRadius = sdp(6f).toFloat()
                    }
                }
                "99" -> {
                    text = "99"
                    textSize = ssp(12f)
                    setTextColor(Color.parseColor("#801500"))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#FFC800"))
                        cornerRadius = sdp(6f).toFloat()
                    }
                }
                "uber" -> {
                    text = "U"
                    textSize = ssp(14f)
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.BLACK)
                        cornerRadius = sdp(6f).toFloat()
                        setStroke(dp(1), Color.WHITE)
                    }
                }
                else -> {
                    text = source.take(1).uppercase()
                    textSize = ssp(13f)
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#333333"))
                        cornerRadius = sdp(6f).toFloat()
                    }
                }
            }
        }
    }

    private fun dp(v: Float): Int = (v * context.resources.displayMetrics.density).toInt()
    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    private companion object {
        const val DISPLAY_MS = 10_000L
        /** Tarja 20% menor (largura, fontes e espaçamentos). */
        const val SIZE_SCALE = 0.8f
    }
}
