package ai.gcodeflow

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Botão "Amigão" por cima de outros apps: aparece quando o app está em segundo plano (ex.: Waze ou Maps cobriram
 * a corrida) e um toque o traz de volta à frente. Some quando o app volta a ser exibido. Pode ser arrastado.
 * Arrasta para o canto inferior direito para fechar até o app ser aberto de novo.
 */
object AmigaoBubble {
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var closed = false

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
        val label = TextView(app).apply {
            text = "Amigão"
            setTextColor(Color.BLACK)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
        }
        val tv = LinearLayout(app).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(label)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#C1F11D"))
                cornerRadius = 18 * d
                setStroke((2 * d).toInt(), Color.BLACK)
            }
            elevation = 8 * d
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (8 * d).toInt()
            y = (app.resources.displayMetrics.heightPixels * 0.2).toInt()
        }
        val displayWidth = app.resources.displayMetrics.widthPixels
        val displayHeight = app.resources.displayMetrics.heightPixels
        val closeZoneThreshold = (150 * d).toInt()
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
                        val endX = lp.x + tv.width / 2
                        val endY = lp.y + tv.height / 2
                        if (endX > displayWidth - closeZoneThreshold && endY > displayHeight - closeZoneThreshold) {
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
