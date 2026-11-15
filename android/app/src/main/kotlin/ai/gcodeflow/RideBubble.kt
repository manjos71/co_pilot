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
import android.widget.TextView
import kotlin.math.abs

/**
 * Celular: botão flutuante "GPS 1/3" por cima do mapa enquanto houver corrida na fila. Ao enviar um endereço
 * ao GPS o popup fica atrás do Maps; um toque aqui o traz de volta para os outros endereços (parada, destino).
 * Pode ser arrastado.
 */
object RideBubble {
    private val main = Handler(Looper.getMainLooper())
    private var view: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    fun refresh(context: Context, popupVisible: Boolean) {
        val app = context.applicationContext
        main.post {
            val cur = RideBuffer.current(app)
            if (popupVisible || cur == null) hide(app) else show(app, cur)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show(app: Context, ride: org.json.JSONObject) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(app)) return
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val d = app.resources.displayMetrics.density
        val n = ride.optJSONArray("addresses")?.length() ?: 0
        val sent = ride.optJSONArray("sent")
        val done = (0 until n).count { sent?.optBoolean(it, false) == true }
        val label = "📍 ${ride.optString("source")}\nGPS ${minOf(done + 1, n)}/$n"
        val v = view
        if (v != null) {
            v.text = label
            return
        }
        val tv = TextView(app).apply {
            text = label
            setTextColor(Color.BLACK)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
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
            y = (app.resources.displayMetrics.heightPixels * 0.35).toInt()
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    if (moved) {
                        lp.x = (startX - dx).toInt()  // gravidade END: x cresce para a esquerda
                        lp.y = (startY + dy).toInt()
                        try { wm.updateViewLayout(tv, lp) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) {
                    try {
                        app.startActivity(Intent(app, RidePopupActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    } catch (_: Exception) {}
                }
            }
            true
        }
        try {
            wm.addView(tv, lp)
            view = tv
            params = lp
        } catch (e: Exception) {
            android.util.Log.w("RideBubble", "Botão flutuante não abriu: ${e.message}")
        }
    }

    private fun hide(app: Context) {
        val v = view ?: return
        try { (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
        view = null
        params = null
    }
}
