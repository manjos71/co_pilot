package ai.gcodeflow

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

/**
 * Tablet (método do Send_Adress): botão flutuante "📍 GPS" que o motorista arrasta para cima da janela da plataforma
 * (Uber, 99 ou inDrive na tela dividida). Um toque lê, NAQUELA janela, a linha do destino abaixo da rota e envia o
 * endereço ao popup do GPS do celular. Aparece só no tablet com celular pareado (Configurações).
 */
object AddressButton {
    private var view: TextView? = null
    private var lp: WindowManager.LayoutParams? = null

    fun shouldShow(service: AccessibilityService, store: Store): Boolean {
        val s = store.settings()
        if (!s.autoGpsBridge) return false
        val tablet = service.resources.configuration.smallestScreenWidthDp >= 600
        // Caminho inverso: quem lê as corridas é o celular, então o botão fica nele (e some do tablet, que só navega)
        return if (s.phoneReadsMode) !tablet else tablet
    }

    fun sync(service: AccessibilityService, store: Store, onTap: (x: Int, y: Int) -> Unit) {
        if (shouldShow(service, store)) show(service, onTap) else hide(service)
    }

    fun setBusy(busy: Boolean) {
        view?.post { view?.text = if (busy) "⏳" else "📍\nGPS" }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show(service: AccessibilityService, onTap: (Int, Int) -> Unit) {
        if (view != null) return
        val wm = service.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager
        val d = service.resources.displayMetrics.density
        val prefs = service.getSharedPreferences("copilot", AccessibilityService.MODE_PRIVATE)
        val tv = TextView(service).apply {
            text = "📍\nGPS"
            setTextColor(Color.BLACK)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            val size = (58 * d).toInt()
            width = size; height = size
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#C1F11D"))
                setStroke((2 * d).toInt(), Color.BLACK)
            }
            elevation = 10 * d
            alpha = 0.92f
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("gps_button_x", (service.resources.displayMetrics.widthPixels * 0.30).toInt())
            y = prefs.getInt("gps_button_y", (service.resources.displayMetrics.heightPixels * 0.45).toInt())
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        tv.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    if (moved) {
                        p.x = (startX + dx).toInt(); p.y = (startY + dy).toInt()
                        try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) prefs.edit().putInt("gps_button_x", p.x).putInt("gps_button_y", p.y).apply()
                    else {
                        val loc = IntArray(2)
                        v.getLocationOnScreen(loc)
                        onTap(loc[0] + v.width / 2, loc[1] + v.height / 2)
                    }
                }
            }
            true
        }
        try {
            wm.addView(tv, p)
            view = tv; lp = p
        } catch (e: Exception) {
            DiagLog.log("BOTAO-GPS", "botão não abriu: ${e.message}")
        }
    }

    fun hide(service: AccessibilityService) {
        val v = view ?: return
        try { (service.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
        view = null; lp = null
    }
}
