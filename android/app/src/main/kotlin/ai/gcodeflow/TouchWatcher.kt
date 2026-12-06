package ai.gcodeflow

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * Janela de 1 px que recebe o aviso de cada toque na tela (ACTION_OUTSIDE). A 99 (Flutter) não gera evento de clique
 * no card da oferta; este é o único sinal do toque. O Android não informa a posição de toque em outro app, só o instante.
 */
class TouchWatcher(private val context: Context, private val onTouch: (Long) -> Unit) {
    private var view: View? = null

    @SuppressLint("ClickableViewAccessibility")
    fun start() {
        if (view != null) return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val v = View(context)
        v.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) onTouch(System.currentTimeMillis())
            false
        }
        val lp = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSPARENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        try {
            wm.addView(v, lp)
            view = v
        } catch (e: Exception) {
            DiagLog.log("99-TOQUE", "detector de toque não iniciou: ${e.message}")
        }
    }

    fun stop() {
        val v = view ?: return
        view = null
        try { (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
    }
}
