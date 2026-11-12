package ai.gcodeflow

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Popup "Sem corridas há X min": o motorista digita (ou mantém) o local de maior demanda e envia ao GPS do
 * outro aparelho (celular no Android Auto) ou abre aqui. Aberto pelo [IdleWatcher].
 */
class IdlePopupActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        val prefs = getSharedPreferences("copilot", MODE_PRIVATE)
        val minutes = intent.getIntExtra(EXTRA_MINUTES, 5)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181829"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(2), Color.parseColor("#FFC53D"))
            }
        }
        root.addView(TextView(this).apply {
            text = "⏳ Sem corridas há $minutes min"
            setTextColor(Color.parseColor("#FFC53D"))
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "Para onde ir? Informe o local de maior demanda e envie ao GPS do celular (Android Auto)."
            setTextColor(Color.parseColor("#C8C8DA"))
            textSize = 14f
            setPadding(0, dp(6), 0, dp(10))
        })
        val input = EditText(this).apply {
            setText(prefs.getString(PREF_LAST_ADDRESS, "") ?: "")
            hint = "Ex: Aeroporto de Guarulhos, Terminal 2"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#8A8AA3"))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setSelectAllOnFocus(true)
        }
        root.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(12), 0, 0)
        }
        fun address(): String? = input.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.also {
            prefs.edit().putString(PREF_LAST_ADDRESS, it).apply()
        }
        buttons.addView(Button(this).apply {
            text = "Fechar"
            setOnClickListener { finish() }
        })
        buttons.addView(Button(this).apply {
            text = "Abrir aqui"
            setOnClickListener {
                val a = address() ?: return@setOnClickListener
                LinkManager.openLocal(this@IdlePopupActivity, "navigate", a)
                finish()
            }
        })
        buttons.addView(Button(this).apply {
            text = "Enviar ao celular"
            setOnClickListener {
                val a = address() ?: return@setOnClickListener
                isEnabled = false
                text = "Enviando…"
                LinkManager.sendAsync(this@IdlePopupActivity, "navigate", a) { r ->
                    runOnUiThread {
                        Toast.makeText(applicationContext, r.message, Toast.LENGTH_LONG).show()
                        if (r.success) finish() else { isEnabled = true; text = "Enviar ao celular" }
                    }
                }
            }
        })
        root.addView(buttons)
        setContentView(root)
        window.setLayout((resources.displayMetrics.widthPixels * 0.9).toInt().coerceAtMost(dp(560)), ViewGroup.LayoutParams.WRAP_CONTENT)
        setFinishOnTouchOutside(false)
    }

    override fun onDestroy() {
        IdleWatcher.onPopupClosed()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_MINUTES = "minutes"
        const val PREF_LAST_ADDRESS = "idle_last_address"
    }
}
