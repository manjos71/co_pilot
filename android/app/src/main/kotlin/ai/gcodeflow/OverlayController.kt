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

            val cardStrokeWidth = when {
                isPurpleBorder || isBrownBorder -> dp(4)
                else -> dp(1)
            }
            val cardStroke = when {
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
                            android.util.Log.i("CoPilot", "Tarja de $platformKey tocada. Destruindo imediatamente!")
                            dismissByTouch(platformKey, this)
                        }
                        return true
                    }
                    // Consome o restante do gesto (MOVE/UP) para não vazar para a view já removida
                    return true
                }
            }.apply {
                orientation = LinearLayout.VERTICAL
                val padH = if (isCompact) dp(10) else dp(14)
                val padV = if (isCompact) dp(8) else dp(10)
                setPadding(padH, padV, padH, padV)
                background = GradientDrawable().apply {
                    setColor(bgColor)
                    cornerRadius = dp(14).toFloat()
                    setStroke(cardStrokeWidth, cardStroke)
                }
                elevation = dp(10).toFloat()
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                isClickable = true
                isFocusable = false
            }

            // --- 1. Linha Superior (Header): [Logo] [Distância - Tempo] [Nota ★] ---
            val headerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = dp(if (isCompact) 6 else 8)
                }
            }

            // Badge do Aplicativo (inDrive, 99, Uber)
            val appBadge = createAppBadge(offer.source)
            headerRow.addView(appBadge)

            // Badge da Nota do Passageiro (se detectada) - posicionado logo ao lado do logo do app
            if (offer.rating != null) {
                val ratingBadge = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(6), dp(2), dp(6), dp(2))
                    background = GradientDrawable().apply {
                        val ratingColor = if (isYellow) {
                            Color.parseColor("#111827")
                        } else {
                            when (e.ratingStatus) {
                                SemaforoStatus.BAD -> Color.parseColor("#7F1D1D")
                                SemaforoStatus.REGULAR -> Color.parseColor("#78350F")
                                SemaforoStatus.GOOD -> Color.parseColor("#14532D")
                                SemaforoStatus.PURPLE -> Color.parseColor("#581C87")
                                SemaforoStatus.BROWN -> Color.parseColor("#78350F")
                            }
                        }
                        val stroke = if (isYellow) Color.parseColor("#FFCC00") else Color.parseColor("#55FFFFFF")
                        setColor(ratingColor)
                        cornerRadius = dp(8).toFloat()
                        setStroke(dp(1), stroke)
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        marginStart = dp(if (isCompact) 4 else 6)
                    }
                }
                val ratingFormatted = if (offer.rating % 1.0 == 0.0) {
                    "%.1f".format(offer.rating)
                } else {
                    "%.2f".format(offer.rating)
                }
                val ratingText = TextView(context).apply {
                    text = "★ $ratingFormatted"
                    setTextColor(if (isYellow) Color.parseColor("#FFCC00") else Color.WHITE)
                    textSize = if (isCompact) 11.5f else 13f
                    typeface = Typeface.DEFAULT_BOLD
                }
                ratingBadge.addView(ratingText)
                headerRow.addView(ratingBadge)
            }

            // Badge de Local Indesejado (se aplicável)
            if (e.hasUnwantedLocation) {
                val warnBadge = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(6), dp(2), dp(6), dp(2))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#4C1D95")) // Roxo escuro
                        cornerRadius = dp(8).toFloat()
                        setStroke(dp(1), Color.parseColor("#C084FC"))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        marginStart = dp(if (isCompact) 4 else 6)
                    }
                }
                val warnLabel = e.matchedBlacklist?.let { "🚫 ${it.uppercase()}" } ?: "🚫 LOCAL INDESEJADO"
                val warnTv = TextView(context).apply {
                    text = warnLabel
                    setTextColor(Color.WHITE)
                    textSize = if (isCompact) 11f else 12f
                    typeface = Typeface.DEFAULT_BOLD
                }
                warnBadge.addView(warnTv)
                headerRow.addView(warnBadge)
            }

            // Badge de Embarque Longo (se aplicável para inDrive)
            if (e.isPickupExcessive) {
                val pickupBadge = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(6), dp(2), dp(6), dp(2))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#451A03")) // Marrom bem escuro
                        cornerRadius = dp(8).toFloat()
                        setStroke(dp(1), Color.parseColor("#F59E0B"))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        marginStart = dp(if (isCompact) 4 else 6)
                    }
                }
                val pickupTv = TextView(context).apply {
                    text = "⏳ EMBARQUE ${e.inDrivePickupMin} MIN"
                    setTextColor(Color.parseColor("#FDE68A"))
                    textSize = if (isCompact) 11f else 12f
                    typeface = Typeface.DEFAULT_BOLD
                }
                pickupBadge.addView(pickupTv)
                headerRow.addView(pickupBadge)
            }

            // Espaçador flexível único para empurrar o botão de fechar para o canto direito
            val headerSpacer = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            }
            headerRow.addView(headerSpacer)

            // Botão [✕] explícito para fechar a tarja imediatamente ao toque
            val closeBtn = TextView(context).apply {
                text = "✕"
                setTextColor(if (isYellow) Color.parseColor("#111827") else Color.WHITE)
                textSize = if (isCompact) 13f else 15f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(2), dp(8), dp(2))
                background = GradientDrawable().apply {
                    setColor(if (isYellow) Color.parseColor("#25000000") else Color.parseColor("#33FFFFFF"))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), if (isYellow) Color.parseColor("#44000000") else Color.parseColor("#55FFFFFF"))
                }
            }
            headerRow.addView(closeBtn)

            card.addView(headerRow)

            // --- 2. Linha Intermediária: Informações da Corrida (Largura Total sem quebra vertical) ---
            val timeDisplay = if (e.totalMin >= 60) {
                "${e.totalMin / 60}h${(e.totalMin % 60).toString().padStart(2, '0')}m"
            } else {
                "${e.totalMin}min"
            }
            val isInDrive = source.equals("inDrive", ignoreCase = true)
            val infoText = TextView(context).apply {
                val routeStr = "${"%.1f".format(e.totalKm).replace(',', '.')} km • $timeDisplay"
                text = if (isInDrive) {
                    val pOffer = if (offer.price % 1.0 == 0.0) offer.price.toInt().toString() else "%.1f".format(offer.price).replace(',', '.')
                    "$routeStr  (Oferta R$ $pOffer • ${"%.2f".format(e.perKm).replace(',', '.')}/km)"
                } else {
                    routeStr
                }
                setTextColor(fgColor)
                textSize = if (isCompact) 13f else 15f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = dp(if (isCompact) 6 else 8)
                }
            }
            card.addView(infoText)

            // --- 2. Linha Inferior: Caixas de Métricas ($/Km e $/Hora ou InDrive: $/Km, Oferta Mínima e Valor Ideal) ---
            val metricsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }

            if (isInDrive && e.inDriveMinOffer != null && e.inDriveIdealOffer != null) {
                // Para inDrive: Exibe 2 caixas de contra-ofertas (Oferta Mínima e Valor Ideal),
                // cada uma acompanhada do seu respectivo $/Km sob a cifra em R$.
                val minPrice = kotlin.math.ceil(e.inDriveMinOffer).toInt()
                val minPerKm = e.inDriveMinPerKm ?: (minPrice / e.totalKm)
                val minPerKmStr = "%.2f/km".format(minPerKm).replace(',', '.')

                val minBox = createMetricBox(
                    label = "Oferta Mín.",
                    value = "R$ $minPrice",
                    subValue = minPerKmStr,
                    weight = 1.0f,
                    marginEndDp = if (isCompact) 3 else 4,
                    isCompact = isCompact,
                    fgColor = fgColor,
                    strokeColor = if (isYellow) strokeColor else Color.parseColor("#F59E0B"),
                    boxBgColor = boxBgColor,
                    labelTextSize = if (isCompact) 10.5f else 12f,
                    valueTextSize = if (isCompact) 17f else 20f,
                    subValueTextSize = if (isCompact) 11f else 12f,
                )
                metricsRow.addView(minBox)

                val idealPrice = kotlin.math.ceil(e.inDriveIdealOffer).toInt()
                val idealPerKm = e.inDriveIdealPerKm ?: (idealPrice / e.totalKm)
                val idealPerKmStr = "%.2f/km".format(idealPerKm).replace(',', '.')

                val idealBox = createMetricBox(
                    label = "Valor Ideal",
                    value = "R$ $idealPrice",
                    subValue = idealPerKmStr,
                    weight = 1.0f,
                    marginStartDp = if (isCompact) 3 else 4,
                    isCompact = isCompact,
                    fgColor = fgColor,
                    strokeColor = if (isYellow) strokeColor else Color.parseColor("#22C55E"),
                    boxBgColor = boxBgColor,
                    labelTextSize = if (isCompact) 10.5f else 12f,
                    valueTextSize = if (isCompact) 17f else 20f,
                    subValueTextSize = if (isCompact) 11f else 12f,
                )
                metricsRow.addView(idealBox)
            } else {
                val kmBox = createMetricBox(
                    label = "$/Km",
                    value = "%.2f".format(e.perKm).replace(',', '.'),
                    weight = 1f,
                    marginEndDp = if (isCompact) 4 else 6,
                    isCompact = isCompact,
                    fgColor = fgColor,
                    strokeColor = strokeColor,
                    boxBgColor = boxBgColor,
                )
                metricsRow.addView(kmBox)

                val hourBox = createMetricBox(
                    label = "$/Hora",
                    value = "%.2f".format(e.perHour).replace(',', '.'),
                    weight = 1f,
                    marginStartDp = if (isCompact) 4 else 6,
                    isCompact = isCompact,
                    fgColor = fgColor,
                    strokeColor = strokeColor,
                    boxBgColor = boxBgColor,
                )
                metricsRow.addView(hourBox)
            }

            card.addView(metricsRow)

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
                // Timer ligado a ESTA view: mesmo que a chave tenha sido substituída, a view é removida.
                val hideTask = Runnable {
                    android.util.Log.i("CoPilot", "Duração da tarja de $source expirou (${displayMs}ms). Fechando automaticamente.")
                    if (activeViews[platformKey] === card) hideNow(platformKey) else removeViewSafely(card)
                }
                hideRunnables[platformKey] = hideTask
                handler.postDelayed(hideTask, displayMs)
                android.util.Log.i("CoPilot", "Tarja de $source exibida (type=${params.type}): bounds=$windowBounds, pos=($posX,$posY), w=$bannerWidth, tempo=${displayMs}ms")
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
                        typeface = Typeface.DEFAULT_BOLD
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
                    android.util.Log.i("CoPilot", "Renderização da tarja aquecida (${android.os.SystemClock.uptimeMillis() - started}ms)")
                }, 1500L)
            } catch (e: Exception) {
                android.util.Log.w("CoPilot", "Falha ao aquecer renderização da tarja: ${e.message}")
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
                android.util.Log.w("CoPilot", "Erro no callback de dismiss da tarja: ${e.message}")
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
                android.util.Log.w("CoPilot", "Falha ao exibir tarja com type=$type: ${e.message}")
            }
        }
        android.util.Log.e("CoPilot", "Falha fatal ao exibir tarja: nenhum tipo de janela aceito")
        return false
    }

    private fun removeViewSafely(v: View) {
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
                android.util.Log.w("CoPilot", "Falha ao remover tarja: ${e.message} / ${e2.message}")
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

    private fun createMetricBox(
        label: String,
        value: String,
        weight: Float,
        subValue: String? = null,
        marginStartDp: Int = 0,
        marginEndDp: Int = 0,
        isCompact: Boolean = false,
        fgColor: Int = Color.WHITE,
        strokeColor: Int = Color.WHITE,
        boxBgColor: Int = Color.parseColor("#1FFFFFFF"),
        labelTextSize: Float? = null,
        valueTextSize: Float? = null,
        subValueTextSize: Float? = null,
    ): LinearLayout {
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
                marginStart = dp(marginStartDp)
                marginEnd = dp(marginEndDp)
            }
        }

        val labelTv = TextView(context).apply {
            text = label
            setTextColor(fgColor)
            textSize = labelTextSize ?: (if (isCompact) 11.5f else 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(if (isCompact) 2 else 3)
            }
        }
        col.addView(labelTv)

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val padH = if (isCompact) dp(6) else dp(8)
            val padV = if (isCompact) dp(4) else dp(6)
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(boxBgColor)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1.8f), strokeColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        val valueTv = TextView(context).apply {
            text = value
            setTextColor(fgColor)
            textSize = valueTextSize ?: (if (isCompact) 18f else 22f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        box.addView(valueTv)

        if (!subValue.isNullOrBlank()) {
            val subTv = TextView(context).apply {
                text = subValue
                setTextColor(fgColor)
                textSize = subValueTextSize ?: (if (isCompact) 10.5f else 12f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                alpha = 0.85f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = dp(if (isCompact) 1 else 2)
                }
            }
            box.addView(subTv)
        }

        col.addView(box)

        return col
    }

    private fun createAppBadge(source: String): View {
        return TextView(context).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
            when (source.lowercase().trim()) {
                "indrive" -> {
                    text = "D"
                    textSize = 15f
                    setTextColor(Color.parseColor("#2E6800"))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#76BC21"))
                        cornerRadius = dp(6).toFloat()
                    }
                }
                "99" -> {
                    text = "99"
                    textSize = 12f
                    setTextColor(Color.parseColor("#801500"))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#FFC800"))
                        cornerRadius = dp(6).toFloat()
                    }
                }
                "uber" -> {
                    text = "U"
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.BLACK)
                        cornerRadius = dp(6).toFloat()
                        setStroke(dp(1), Color.WHITE)
                    }
                }
                else -> {
                    text = source.take(1).uppercase()
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#333333"))
                        cornerRadius = dp(6).toFloat()
                    }
                }
            }
        }
    }

    private fun dp(v: Float): Int = (v * context.resources.displayMetrics.density).toInt()
    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    private companion object {
        const val DISPLAY_MS = 10_000L
    }
}
