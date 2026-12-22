package ai.gcodeflow

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Pop-up "Preencher card": o Amigão viu o aceite de uma corrida mas não leu a oferta (encadeada, oferta aceita antes
 * da leitura) e criou o card vazio. O motorista informa valor, distância percorrida e tempo total — agora ou depois;
 * no fim da corrida, se ainda faltar algo, o pop-up volta uma vez ([Store.cardToAskAfterEnd]).
 *
 * Vidro no tema do app: o fundo é a tela de antes do pop-up, desfocada ([backdrop]). No celular o formulário ocupa a
 * metade de cima e os prints recentes ([RecentPrints]) ficam embaixo; no tablet, formulário à esquerda e prints à
 * direita. Os prints mostram ofertas e etapas: a janela é segura (FLAG_SECURE) e, no celular, a leitura por imagem
 * pausa enquanto ela está na tela ([visible]), para nada daqui virar oferta ou marcador.
 */
class FillCardActivity : Activity() {
    private var time = 0L
    private lateinit var p: NativeTheme.Pal
    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private var prints: List<RecentPrints.Item> = emptyList()
    private var printIdx = 0
    private var loadSeq = 0
    private var loadedSeq = -1
    private var shownBitmap: Bitmap? = null
    private var printView: ZoomImageView? = null
    private var printCounter: TextView? = null
    private var printCaption: TextView? = null
    private var stateBox: LinearLayout? = null
    private var stateText: TextView? = null
    private var stateRetry: TextView? = null
    private var hintText: TextView? = null
    private var olderBtn: TextView? = null
    private var newerBtn: TextView? = null
    private var printNav: View? = null
    private var useBtn: TextView? = null

    // "Usar este print": os campos do formulário, o aviso do que veio do print e os endereços que entram ao salvar
    private var priceField: EditText? = null
    private var kmField: EditText? = null
    private var minField: EditText? = null
    private var printNote: TextView? = null
    private var fromPrint: PrintFill.Result? = null
    private var reading = false
    private var acceptedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window.setDecorFitsSystemWindows(false)
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
        }
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        safeBuild(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        safeBuild(intent)
    }

    /**
     * O pop-up roda no mesmo processo do serviço de leitura: um erro aqui derrubava os dois no meio da corrida. Falhou,
     * fecha e fica no diagnóstico.
     */
    private fun safeBuild(intent: Intent) {
        try {
            build(intent)
            shownLogged = false
        } catch (e: Exception) {
            DiagLog.log("PREENCHER", "pop-up NÃO abriu (card ${Store.formatDateTime(intent.getLongExtra(EXTRA_TIME, 0L))}): " +
                "${e.javaClass.simpleName}: ${e.message}")
            finish()
        }
    }

    private var shownLogged = false

    override fun onStart() {
        super.onStart()
        visibleSince = System.currentTimeMillis()
    }

    override fun onResume() {
        super.onResume()
        // Confirma que apareceu de fato ("aberto" só diz que foi pedido ao Android)
        if (!shownLogged && time > 0L) {
            shownLogged = true
            DiagLog.log("PREENCHER", "pop-up na tela (card ${Store.formatDateTime(time)})")
        }
    }

    override fun onStop() {
        super.onStop()
        visibleSince = 0L
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdownNow()
        printView?.setImageDrawable(null)
        shownBitmap?.recycle()
        shownBitmap = null
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()
    private fun font(w: String) = NativeTheme.inter(this, w)

    private fun text(s: String, sp: Float, color: Int, weight: String = "Regular") = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        typeface = font(weight)
        includeFontPadding = false
    }

    private fun roundOutline(radiusPx: Float) = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
    }

    private fun shape(fill: Int, radiusPx: Float, strokeW: Int = 0, stroke: Int = 0) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radiusPx
        if (strokeW > 0) setStroke(strokeW, stroke)
    }

    private enum class Kind { PRIMARY, SECONDARY, TEXT_DANGER, DANGER }

    /** Botão do app: 48 dp de altura, cantos de 16 dp, mola no toque (escala 0,97) e vibração leve. */
    @SuppressLint("ClickableViewAccessibility")
    private fun button(label: String, kind: Kind, onClick: () -> Unit): TextView = text(label, 15f, when (kind) {
        Kind.PRIMARY -> p.onAccent
        Kind.SECONDARY -> p.text
        Kind.TEXT_DANGER -> p.red
        Kind.DANGER -> Color.WHITE
    }, "SemiBold").apply {
        gravity = Gravity.CENTER
        minHeight = dp(48f)
        minWidth = dp(64f)
        setPadding(dp(18f), 0, dp(18f), 0)
        val r = dp(16f).toFloat()
        val bg = when (kind) {
            Kind.PRIMARY -> shape(p.accent, r)
            Kind.DANGER -> shape(p.red, r)
            Kind.SECONDARY -> shape(NativeTheme.insetFill(p), r, maxOf(1, dp(1f)), NativeTheme.hairline(p))
            Kind.TEXT_DANGER -> shape(Color.TRANSPARENT, r)
        }
        background = RippleDrawable(ColorStateList.valueOf(NativeTheme.alpha(if (kind == Kind.PRIMARY || kind == Kind.DANGER) Color.WHITE else p.text, 0.14f)),
            bg, shape(Color.WHITE, r))
        isClickable = true
        isFocusable = true
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator(2.2f)).start()
            }
            false
        }
        setOnClickListener {
            if (!isEnabled) return@setOnClickListener
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onClick()
        }
    }

    private fun setEnabledLook(v: View?, enabled: Boolean) {
        v ?: return
        v.isEnabled = enabled
        v.alpha = if (enabled) 1f else 0.4f
    }

    private fun build(intent: Intent) {
        time = intent.getLongExtra(EXTRA_TIME, 0L)
        val store = Store(applicationContext)
        val card = store.historyItemJson(time)
        if (card == null) { finish(); return }
        p = NativeTheme.of(this)
        fun num(v: Double) = if (v <= 0.0) "" else if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(v).trimEnd('0').trimEnd(',', '.')

        val source = card.optString("source", "")
        val acc = card.optLong("acceptedAt", 0L).takeIf { it > 0L } ?: card.optLong("time")
        acceptedAt = acc
        val hhmm = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(acc))
        val atEnd = intent.getBooleanExtra(EXTRA_AT_END, false)
        val cfg = resources.configuration
        val sideBySide = cfg.smallestScreenWidthDp >= 600 || cfg.screenWidthDp > cfg.screenHeightDp

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Pelo decorView (que cria a janela): "window.insetsController" antes dela existir derrubava o pop-up — e o
            // serviço junto — no Android 12 e 16 (13/12 no tablet; 15/12 no celular, nas 6 vezes: nunca apareceu)
            val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            try {
                window.decorView.windowInsetsController?.setSystemBarsAppearance(if (p.light) light else 0, light)
            } catch (e: Exception) {
                android.util.Log.w("amigão", "Pop-up: cor das barras do sistema não aplicada: ${e.message}")
            }
        }

        val root = FrameLayout(this)
        // Fundo: a tela de antes do pop-up, desfocada (vidro fosco). Sem ela, um véu do tema sobre o app da corrida.
        val bd = backdrop?.takeIf { !it.isRecycled && System.currentTimeMillis() - backdropAt < 60_000L }
        val strength: Float
        if (bd != null) {
            root.addView(ImageView(this).apply {
                setImageBitmap(bd)
                scaleType = ImageView.ScaleType.CENTER_CROP
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val r = dp(28f).toFloat()
                    setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
                }
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            root.addView(View(this).apply {
                setBackgroundColor(if (p.light) NativeTheme.alpha(p.bg, 0.35f) else NativeTheme.alpha(Color.BLACK, 0.45f))
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            strength = 1f
        } else {
            root.setBackgroundColor(NativeTheme.alpha(if (p.light) p.bg else Color.BLACK, 0.82f))
            strength = 1.25f
        }

        val margin = dp(10f)
        val container = LinearLayout(this).apply {
            orientation = if (sideBySide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setPadding(margin, margin, margin, margin)
        }
        root.addView(container, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val radius = dp(22f).toFloat()
        val stroke = maxOf(1, dp(1f))

        // ---------- Formulário ----------
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        }
        val formCard = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            background = NativeTheme.glassPanel(p, radius, stroke, strength)
            outlineProvider = roundOutline(radius)
            clipToOutline = true
            addView(form)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        logoFor(source)?.let { res ->
            header.addView(ImageView(this).apply {
                setImageResource(res)
                scaleType = ImageView.ScaleType.CENTER_CROP
                outlineProvider = roundOutline(dp(10f).toFloat())
                clipToOutline = true
            }, LinearLayout.LayoutParams(dp(38f), dp(38f)).apply { marginEnd = dp(12f) })
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(text("Preencher card", 19f, p.text, "Bold").apply { letterSpacing = -0.01f })
        titles.addView(text(listOfNotNull(platformName(source), "aceite às $hhmm", if (atEnd) "viagem encerrada" else null).joinToString(" · "),
            13f, p.textDim, "Medium").apply { setPadding(0, dp(3f), 0, 0) })
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        form.addView(header)

        val where = if (sideBySide) "ao lado" else "abaixo"
        form.addView(text(if (atEnd) "A viagem terminou e este card ainda está sem dados. Escolha o print $where com o valor e toque em \"Usar este print\", ou informe à mão."
            else "O Amigão viu o aceite, mas não leu a oferta. Escolha o print $where e toque em \"Usar este print\", ou informe à mão.",
            14f, p.textDim).apply {
            setLineSpacing(0f, 1.18f)
            setPadding(0, dp(10f), 0, 0)
        })

        val from = card.optString("pickupAddress", "").takeIf { it.isNotBlank() && it != "null" }
        val to = card.optString("dropoffAddress", "").takeIf { it.isNotBlank() && it != "null" }
        for ((label, addr) in listOf("De" to from, "Para" to to)) {
            if (addr == null) continue
            form.addView(text("$label: $addr", 13f, p.textDim).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(6f), 0, 0)
            })
        }

        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14f), 0, 0)
        }
        val price = field(fields, "Valor", num(card.optDouble("price", 0.0)), "0,00", "R$", null, decimal = true, first = true, last = false)
        val km = field(fields, "Distância", num(card.optDouble("pickupKm", 0.0) + card.optDouble("tripKm", 0.0)), "0,0", null, "km",
            decimal = true, first = false, last = false)
        val min = field(fields, "Tempo", (card.optInt("pickupMin", 0) + card.optInt("tripMin", 0)).takeIf { it > 0 }?.toString() ?: "",
            "0", null, "min", decimal = false, first = false, last = true)
        form.addView(fields)
        form.addView(text("Distância e tempo do aceite ao fim.", 12f, NativeTheme.alpha(p.textDim, 0.85f)).apply {
            setPadding(dp(4f), dp(6f), 0, 0)
        })
        priceField = price; kmField = km; minField = min
        printNote = text("", 13f, p.text, "Medium").apply {
            setLineSpacing(0f, 1.15f)
            setPadding(dp(4f), dp(8f), 0, 0)
            visibility = View.GONE
        }.also { form.addView(it) }
        form.addView(Space(this), LinearLayout.LayoutParams(1, 0, 1f))

        fun parse(e: EditText): Double? = e.text?.toString()?.trim()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0.0 }

        // Ações: Excluir pede confirmação na própria linha (sem janela por cima do pop-up)
        val actions = FrameLayout(this).apply { setPadding(0, dp(14f), 0, 0) }
        val normal = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val confirm = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        normal.addView(button("Excluir", Kind.TEXT_DANGER) {
            normal.visibility = View.GONE
            confirm.visibility = View.VISIBLE
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f)))
        normal.addView(Space(this), LinearLayout.LayoutParams(0, 1, 1f))
        normal.addView(button("Depois", Kind.SECONDARY) { finish() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f)))
        normal.addView(button("Salvar", Kind.PRIMARY) {
            val pv = parse(price)
            val kv = parse(km)
            val mv = parse(min)?.let { Math.round(it).toInt() }?.takeIf { it > 0 }
            if (pv == null && kv == null && mv == null) {
                Toast.makeText(applicationContext, "Informe ao menos um dos campos (ou toque em Depois)", Toast.LENGTH_SHORT).show()
                return@button
            }
            val fp = fromPrint
            if (store.fillCard(time, pv, kv, mv, fp?.pickup, fp?.dropoff, if (fp != null) "print" else "pop-up")) {
                DiagLog.log("PREENCHER", "card ${Store.formatDateTime(time)} preenchido${if (fp != null) " pelo print (${fp.what})" else ""}: " +
                    "valor ${pv ?: "-"}, distância ${kv ?: "-"}, tempo ${mv ?: "-"}")
                Toast.makeText(applicationContext, "Card salvo", Toast.LENGTH_SHORT).show()
            }
            finish()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f)).apply { marginStart = dp(8f) })
        confirm.addView(text("Não houve viagem? O card sai dos dois aparelhos.", 13f, p.red, "Medium").apply {
            setLineSpacing(0f, 1.1f)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8f) })
        confirm.addView(button("Voltar", Kind.SECONDARY) {
            confirm.visibility = View.GONE
            normal.visibility = View.VISIBLE
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f)))
        confirm.addView(button("Excluir", Kind.DANGER) {
            if (store.deleteHistoryItem(time)) {
                DiagLog.log("PREENCHER", "card ${Store.formatDateTime(time)} excluído pelo pop-up (não houve viagem)")
            }
            finish()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f)).apply { marginStart = dp(8f) })
        actions.addView(normal)
        actions.addView(confirm)
        form.addView(actions)

        // ---------- Prints recentes ----------
        val printCard = buildPrintCard(radius, stroke, strength)

        if (sideBySide) {
            container.addView(formCard, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            container.addView(printCard, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = margin })
        } else {
            container.addView(formCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            container.addView(printCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = margin })
        }

        // Barras do sistema e teclado: o conteúdo fica entre elas. No celular o formulário vai até o meio da tela; com o
        // teclado aberto ele encolhe (o campo em foco continua à vista) e o print fica no espaço que sobra, sem os botões
        // de navegação (arrastar para os lados ainda troca)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val (l, t, r, b) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                listOf(i.left, i.top, i.right, i.bottom)
            } else {
                @Suppress("DEPRECATION")
                listOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            container.setPadding(margin + l, margin + t, margin + r, margin + b)
            if (!sideBySide) {
                val fullH = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) windowManager.currentWindowMetrics.bounds.height()
                    else resources.displayMetrics.heightPixels
                val typing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && insets.isVisible(WindowInsets.Type.ime())
                val h = if (typing) ((fullH - t - b - 3 * margin) * 0.45f).toInt().coerceAtLeast(dp(150f))
                    else (fullH / 2 - t - margin).coerceAtLeast(dp(220f))
                (formCard.layoutParams as LinearLayout.LayoutParams).let { lp -> if (lp.height != h) { lp.height = h; formCard.layoutParams = lp } }
                printNav?.visibility = if (typing) View.GONE else View.VISIBLE
            }
            insets
        }

        setContentView(root)
        root.requestApplyInsets()
        // Entrada: sobe e aparece (posição com mola; opacidade sem overshoot)
        container.alpha = 0f
        container.translationY = dp(18f).toFloat()
        container.animate().alpha(1f).setDuration(200).setInterpolator(DecelerateInterpolator()).start()
        container.animate().translationY(0f).setDuration(320).setInterpolator(OvershootInterpolator(0.9f)).start()

        loadPrints(source)
    }

    /** Campo numérico com rótulo em cima e unidade dentro da caixa (a caixa inteira foca o campo). */
    private fun field(row: LinearLayout, label: String, value: String, hint: String, prefix: String?, suffix: String?,
                      decimal: Boolean, first: Boolean, last: Boolean): EditText {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(label, 12f, p.textDim, "Medium").apply { setPadding(dp(4f), 0, 0, dp(6f)) })
        val r = dp(14f).toFloat()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48f)
            setPadding(dp(12f), 0, dp(10f), 0)
            setAddStatesFromChildren(true)
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), shape(NativeTheme.insetFill(p), r, dp(1.5f).coerceAtLeast(2), p.accent))
                addState(intArrayOf(), shape(NativeTheme.insetFill(p), r, maxOf(1, dp(1f)), NativeTheme.hairline(p)))
            }
        }
        prefix?.let { box.addView(text(it, 13f, p.textDim, "Medium").apply { setPadding(0, 0, dp(6f), 0) }) }
        val e = EditText(this).apply {
            setText(value)
            this.hint = hint
            background = null
            setPadding(0, dp(10f), 0, dp(10f))
            setTextColor(p.text)
            setHintTextColor(NativeTheme.alpha(p.textDim, 0.55f))
            textSize = 17f
            typeface = font("SemiBold")
            inputType = if (decimal) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_NUMBER
            setSelectAllOnFocus(true)
            isSingleLine = true
            imeOptions = if (last) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                textCursorDrawable = GradientDrawable().apply { setColor(p.accent); setSize(dp(2f), 0) }
            }
        }
        box.addView(e, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        suffix?.let { box.addView(text(it, 13f, p.textDim, "Medium").apply { setPadding(dp(4f), 0, 0, 0) }) }
        box.setOnClickListener {
            e.requestFocus()
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(e, InputMethodManager.SHOW_IMPLICIT)
        }
        col.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (!first) marginStart = dp(8f) })
        return e
    }

    private fun buildPrintCard(radius: Float, stroke: Int, strength: Float): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = NativeTheme.glassPanel(p, radius, stroke, strength)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(text("Prints recentes", 15f, p.text, "SemiBold"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        printCounter = text("", 13f, p.textDim, "Medium").also { head.addView(it) }
        card.addView(head)
        printCaption = text("", 12f, p.textDim).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3f), 0, dp(8f))
        }.also { card.addView(it) }

        // Moldura do print (raio concêntrico: 22 − 14 = 8)
        val inner = dp(8f).toFloat()
        val frame = FrameLayout(this).apply {
            background = shape(NativeTheme.insetFill(p), inner, maxOf(1, dp(1f)), NativeTheme.hairline(p))
            outlineProvider = roundOutline(inner)
            clipToOutline = true
        }
        val zoom = ZoomImageView(this).apply {
            onSwipe = { dir -> step(dir) }
            onZoomed = { hintSeen() }
        }
        printView = zoom
        frame.addView(zoom, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
            visibility = View.GONE
        }
        stateText = text("", 14f, p.textDim, "Medium").apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.18f)
        }.also { box.addView(it) }
        stateRetry = button("Tentar de novo", Kind.SECONDARY) { showPrint() }.also {
            box.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f)).apply { topMargin = dp(12f) })
        }
        stateBox = box
        frame.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        card.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Dica uma vez só: some no primeiro zoom ou troca de print
        if (!getSharedPreferences("copilot", MODE_PRIVATE).getBoolean(HINT_PREF, false)) {
            hintText = text("Toque no print para ampliar e arraste para os lados para trocar.", 12f, p.textDim).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8f), 0, 0)
            }.also { card.addView(it) }
        }

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10f), 0, 0)
        }
        olderBtn = button("‹  Anterior", Kind.SECONDARY) { step(+1) }.also {
            nav.addView(it, LinearLayout.LayoutParams(0, dp(48f), 1f))
        }
        newerBtn = button("Mais novo  ›", Kind.SECONDARY) { step(-1) }.also {
            nav.addView(it, LinearLayout.LayoutParams(0, dp(48f), 1f).apply { marginStart = dp(8f) })
        }
        val navBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        navBox.addView(nav)
        useBtn = button("Usar este print", Kind.SECONDARY) { usePrint() }.also {
            navBox.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f)).apply { topMargin = dp(8f) })
        }
        card.addView(navBox)
        printNav = navBox
        return card
    }

    private fun hintSeen() {
        val h = hintText ?: return
        hintText = null
        h.animate().alpha(0f).setDuration(180).withEndAction { h.visibility = View.GONE }.start()
        getSharedPreferences("copilot", MODE_PRIVATE).edit().putBoolean(HINT_PREF, true).apply()
    }

    private fun loadPrints(source: String) {
        showState("", retry = false, delayed = true)
        io.execute {
            val list = try { RecentPrints.forSource(RecentPrints.list(this), source) } catch (_: Exception) { emptyList() }
            ui.post {
                if (isFinishing || isDestroyed) return@post
                prints = list
                printIdx = startIndex(list, acceptedAt)
                showPrint()
            }
        }
    }

    /**
     * "Usar este print": lê o print à vista (OCR só agora, no toque) e põe o que achar nos campos. Nada é gravado: o
     * motorista confere e toca em Salvar.
     */
    private fun usePrint() {
        if (reading) return
        val item = prints.getOrNull(printIdx) ?: return
        val source = item.source
        reading = true
        useBtn?.text = "Lendo o print…"
        setEnabledLook(useBtn, false)
        io.execute {
            val r = try {
                val uri = Uri.fromFile(item.file)
                PrintFill.read(ListPrintReader.read(this, uri), ListPrintReader.height(this, uri), source)
            } catch (e: Exception) {
                android.util.Log.w("amigão", "Usar este print: ${e.message}")
                null
            }
            ui.post {
                if (isFinishing || isDestroyed) return@post
                reading = false
                useBtn?.text = "Usar este print"
                setEnabledLook(useBtn, prints.isNotEmpty())
                applyPrint(item, r)
            }
        }
    }

    private fun applyPrint(item: RecentPrints.Item, r: PrintFill.Result?) {
        val note = printNote ?: return
        note.visibility = View.VISIBLE
        if (r == null || r.isEmpty) {
            note.setTextColor(p.textDim)
            note.text = "Não achei valor, distância ou tempo neste print. Tente outro ou informe à mão."
            return
        }
        fun num(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(Locale("pt", "BR"), v).trimEnd('0').trimEnd(',')
        r.price?.let { priceField?.setText(num(it)) }
        r.km?.let { kmField?.setText(num(it)) }
        r.min?.let { minField?.setText(it.toString()) }
        fromPrint = r
        val clock = SimpleDateFormat("HH:mm:ss", Locale("pt", "BR")).format(Date(item.at))
        note.setTextColor(p.text)
        note.text = "Do print das $clock (${r.what}): ${PrintFill.summary(r)}. Confira e toque em Salvar." +
            if (r.pickup != null || r.dropoff != null) " Endereço só entra se o card estiver sem." else ""
        DiagLog.log("PREENCHER", "card ${Store.formatDateTime(time)}: print das $clock (${item.kind}) leu ${r.what} — " +
            "valor ${r.price ?: "-"}, distância ${r.km ?: "-"}, tempo ${r.min ?: "-"}")
    }

    /** [dir] +1 = mais antigo, −1 = mais novo. */
    private fun step(dir: Int) {
        val next = printIdx + dir
        if (next !in prints.indices) return
        printIdx = next
        hintSeen()
        showPrint()
    }

    /** Estado sobre a moldura: [delayed] (carregando) só aparece depois de 300 ms, para não piscar. */
    private fun showState(msg: String, retry: Boolean, delayed: Boolean = false) {
        val seq = loadSeq
        val apply = Runnable {
            if (delayed && (seq != loadSeq || loadedSeq == seq)) return@Runnable
            stateText?.text = msg.ifEmpty { "Carregando…" }
            stateRetry?.visibility = if (retry) View.VISIBLE else View.GONE
            stateBox?.visibility = View.VISIBLE
        }
        if (delayed) ui.postDelayed(apply, 300L) else apply.run()
    }

    private fun hideState() {
        stateBox?.visibility = View.GONE
    }

    private fun showPrint() {
        val view = printView ?: return
        val n = prints.size
        setEnabledLook(olderBtn, printIdx < n - 1)
        setEnabledLook(newerBtn, printIdx > 0)
        val seq = ++loadSeq
        setEnabledLook(useBtn, n > 0 && !reading)
        if (n == 0) {
            printCounter?.text = ""
            printCaption?.text = "Nenhum print recente"
            view.setImage(null)
            shownBitmap?.recycle()
            shownBitmap = null
            showState("O Amigão guarda a tela da oferta lida, a do aceite e a do fim da viagem. Os próximos aparecem aqui.", retry = false)
            return
        }
        val item = prints[printIdx]
        printCounter?.text = "${printIdx + 1} de $n"
        val clock = SimpleDateFormat("HH:mm:ss", Locale("pt", "BR")).format(Date(item.at))
        val agoMin = ((System.currentTimeMillis() - item.at) / 60_000L).toInt()
        val ago = when {
            agoMin < 1 -> "agora"
            agoMin < 60 -> "há $agoMin min"
            else -> "há ${agoMin / 60} h"
        }
        printCaption?.text = listOfNotNull(platformName(item.source), item.kindLabel, "$clock ($ago)").joinToString(" · ")
        showState("", retry = false, delayed = true)
        val w = (view.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels) * 2
        val h = (view.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels) * 2
        io.execute {
            val bmp = try { RecentPrints.decode(item, w, h) } catch (_: Throwable) { null }
            ui.post {
                if (seq != loadSeq || isFinishing || isDestroyed) { bmp?.recycle(); return@post }
                loadedSeq = seq
                if (bmp == null) {
                    view.setImage(null)
                    shownBitmap?.recycle()
                    shownBitmap = null
                    showState("Não foi possível abrir este print.", retry = true)
                    return@post
                }
                val old = shownBitmap
                view.setImage(bmp)
                shownBitmap = bmp
                old?.recycle()
                hideState()
            }
        }
    }

    companion object {
        const val EXTRA_TIME = "time"
        const val EXTRA_AT_END = "atEnd"
        private const val HINT_PREF = "fill_print_hint_seen"

        /** Pop-up na tela desde (0 = fora). A leitura por imagem pausa enquanto ele aparece. */
        @Volatile var visibleSince = 0L
        val visible: Boolean get() = visibleSince > 0L && System.currentTimeMillis() - visibleSince < 30 * 60_000L

        /** Tela de antes do pop-up, bem reduzida: o fundo desfocado. Guardada pelo serviço logo antes de abrir. */
        @Volatile var backdrop: Bitmap? = null
        @Volatile var backdropAt = 0L

        /**
         * Print que o pop-up mostra primeiro: o do toque em Aceitar (a oferta ainda na tela) mais perto do aceite, depois a
         * oferta lida; senão o mais novo. Pura, para teste.
         */
        fun startIndex(list: List<RecentPrints.Item>, acceptedAt: Long): Int {
            if (acceptedAt <= 0L) return 0
            for (kind in listOf("toque", "oferta")) {
                val i = list.withIndex().filter { it.value.kind == kind && abs(it.value.at - acceptedAt) <= 90_000L }
                    .minByOrNull { abs(it.value.at - acceptedAt) }?.index
                if (i != null) return i
            }
            return 0
        }

        fun platformName(source: String): String = when (source.lowercase().trim()) {
            "uber" -> "Uber"
            "indrive" -> "inDrive"
            "99" -> "99"
            else -> source
        }

        fun logoFor(source: String): Int? = when (source.lowercase().trim()) {
            "uber" -> R.drawable.ic_uber
            "indrive" -> R.drawable.ic_indrive
            "99" -> R.drawable.ic_99
            else -> null
        }

        /** Abre o pop-up do card [time] (do serviço de acessibilidade: nova tarefa). */
        fun show(ctx: Context, time: Long, atEnd: Boolean = false) {
            try {
                ctx.startActivity(Intent(ctx, FillCardActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_TIME, time)
                    .putExtra(EXTRA_AT_END, atEnd))
                DiagLog.log("PREENCHER", "pop-up pedido ao Android para o card ${Store.formatDateTime(time)}" + if (atEnd) " (fim da viagem)" else "")
            } catch (e: Exception) {
                android.util.Log.w("amigão", "Pop-up de preencher card falhou: ${e.message}")
            }
        }
    }
}

/**
 * Print com zoom: toque amplia no ponto tocado (e volta), pinça ajusta, arrastar move o print ampliado. Sem zoom,
 * arrastar para os lados troca de print ([onSwipe]: +1 = mais antigo, −1 = mais novo).
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class ZoomImageView(context: Context) : ImageView(context) {
    var onSwipe: ((Int) -> Unit)? = null
    var onZoomed: (() -> Unit)? = null
    private val m = Matrix()
    private var zoom = 1f

    init {
        scaleType = ScaleType.MATRIX
    }

    fun setImage(b: Bitmap?) {
        setImageBitmap(b)
        fit()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fit()
    }

    private fun fit() {
        val d = drawable ?: return
        if (width == 0 || height == 0 || d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0) return
        val s = minOf(width.toFloat() / d.intrinsicWidth, height.toFloat() / d.intrinsicHeight)
        m.reset()
        m.postScale(s, s)
        m.postTranslate((width - d.intrinsicWidth * s) / 2f, (height - d.intrinsicHeight * s) / 2f)
        zoom = 1f
        imageMatrix = m
    }

    private fun clampAndApply() {
        val d = drawable ?: return
        val r = RectF(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        m.mapRect(r)
        var dx = 0f
        var dy = 0f
        if (r.width() <= width) dx = (width - r.width()) / 2f - r.left
        else if (r.left > 0) dx = -r.left
        else if (r.right < width) dx = width - r.right
        if (r.height() <= height) dy = (height - r.height()) / 2f - r.top
        else if (r.top > 0) dy = -r.top
        else if (r.bottom < height) dy = height - r.bottom
        m.postTranslate(dx, dy)
        imageMatrix = m
    }

    private fun toggle(x: Float, y: Float) {
        if (zoom > 1.01f) { fit(); return }
        val f = 2.5f
        zoom = f
        m.postScale(f, f, x, y)
        clampAndApply()
        onZoomed?.invoke()
    }

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val target = (zoom * d.scaleFactor).coerceIn(1f, 6f)
            val f = target / zoom
            zoom = target
            m.postScale(f, f, d.focusX, d.focusY)
            clampAndApply()
            onZoomed?.invoke()
            return true
        }
    })

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { toggle(e.x, e.y); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean { toggle(e.x, e.y); return true }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (zoom <= 1.01f) return false
            m.postTranslate(-dx, -dy)
            clampAndApply()
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (zoom > 1.01f || e1 == null) return false
            val dx = e2.x - e1.x
            if (abs(dx) > width * 0.15f && abs(dx) > abs(e2.y - e1.y) * 1.5f) {
                onSwipe?.invoke(if (dx > 0) +1 else -1)
                return true
            }
            return false
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (drawable == null) return false
        scaler.onTouchEvent(event)
        if (!scaler.isInProgress) gestures.onTouchEvent(event)
        parent?.requestDisallowInterceptTouchEvent(zoom > 1.01f)
        return true
    }
}
