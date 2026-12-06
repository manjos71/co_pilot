package ai.gcodeflow

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.abs

/**
 * Botão redondo com o rosto do Amigão por cima de outros apps: aparece quando o app está em segundo plano (ex.: Waze ou Maps cobriram
 * a corrida) e um toque o traz de volta à frente. Some quando o app volta a ser exibido. Pode ser arrastado.
 * Arrasta para o canto inferior direito para fechar até o app ser aberto de novo.
 */
object AmigaoBubble {
    private const val SIZE_OF_SHORT_SIDE = 0.1506f
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var closed = false
    /** Tela do Amigão visível (MainActivity entre onStart e onStop). */
    @Volatile var uiVisible = false

    fun refresh(context: Context, visible: Boolean) {
        val app = context.applicationContext
        main.post {
            if (visible) {
                if (!closed) show(app)
            } else {
                closed = false
                hide(app)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show(app: Context) {
        if (view != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(app)) return
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val d = app.resources.displayMetrics.density
        // Proporcional à tela: no celular de referência (lado menor 1080 px) o botão tem 51 dp ≈ 15% do lado menor
        val shortSide = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) wm.maximumWindowMetrics.bounds.let { minOf(it.width(), it.height()) }
            else minOf(app.resources.displayMetrics.widthPixels, app.resources.displayMetrics.heightPixels)
        val size = (shortSide * SIZE_OF_SHORT_SIDE).toInt()
        val ring = (size * 0.06f).toInt().coerceAtLeast(2)
        val tv = FrameLayout(app).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1E3A8A"))
                setStroke(ring, Color.parseColor("#C1F11D"))
            }
            setPadding(ring, ring, ring, ring)
            addView(ImageView(app).apply {
                setImageResource(R.drawable.amigao_bubble)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (8 * d).toInt()
            y = (app.resources.displayMetrics.heightPixels * 0.2).toInt()
        }
        val closeZone = 120 * d
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    if (moved) {
                        lp.x = (startX - dx).toInt()
                        lp.y = (startY + dy).toInt()
                        try { wm.updateViewLayout(tv, lp) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        // Dedo solto no canto inferior direito da tela (medida na hora: o tablet pode ter girado)
                        val screen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) wm.currentWindowMetrics.bounds
                            else android.graphics.Rect(0, 0, app.resources.displayMetrics.widthPixels, app.resources.displayMetrics.heightPixels)
                        if (e.rawX > screen.width() - closeZone && e.rawY > screen.height() - closeZone) {
                            closed = true
                            hide(app)
                        }
                    } else {
                        try {
                            app.startActivity(Intent(app, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                        } catch (_: Exception) {}
                    }
                }
            }
            true
        }
        try {
            wm.addView(tv, lp)
            view = tv
        } catch (e: Exception) {
            android.util.Log.w("AmigaoBubble", "Botão não abriu: ${e.message}")
        }
    }

    private fun hide(app: Context) {
        val v: View = view ?: return
        try { (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
        view = null
    }
}
