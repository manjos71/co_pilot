package ai.gcodeflow

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/**
 * Celular: popup com os endereços da corrida aceita no tablet. Um botão por endereço (1/3 EMBARQUE,
 * 2/3 PARADA, 3/3 DESTINO) envia ao GPS — que aparece na multimídia pelo Android Auto. Os botões podem ser
 * usados em qualquer ordem (no inDrive o passageiro pode pedir o destino antes da parada). Corridas aceitas
 * durante a corrida atual ficam na fila e entram depois que todos os endereços da atual forem enviados;
 * ◀ e ▶ alternam entre a corrida anterior e a vigente.
 */
class RidePopupActivity : Activity() {
    private lateinit var root: LinearLayout
    private val d by lazy { resources.displayMetrics.density }
    private fun dp(v: Int) = (v * d).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(14))
        }
        setContentView(ScrollView(this).apply { addView(root) })
        window.setLayout((resources.displayMetrics.widthPixels * 0.94).toInt().coerceAtMost(dp(560)), ViewGroup.LayoutParams.WRAP_CONTENT)
        setFinishOnTouchOutside(false)
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        render()
    }

    override fun onResume() {
        super.onResume()
        RideBuffer.listener = { render() }
        RideBubble.refresh(this, popupVisible = true)
        render()
    }

    override fun onPause() {
        // Popup saiu da frente (GPS abriu): o botão flutuante traz ele de volta para os outros endereços
        RideBuffer.listener = { RideBubble.refresh(this, popupVisible = false) }
        RideBubble.refresh(this, popupVisible = false)
        super.onPause()
    }

    private fun platformColors(source: String): Pair<Int, Int> = when (source.lowercase()) {
        "uber" -> Color.parseColor("#000000") to Color.WHITE
        "99" -> Color.parseColor("#FFDD00") to Color.BLACK
        "indrive" -> Color.parseColor("#C1F11D") to Color.BLACK
        else -> Color.parseColor("#38BDF8") to Color.BLACK
    }

    private fun render() {
        val (rides, curIdx) = RideBuffer.snapshot(this)
        if (rides.length() == 0) {
            RideRelay.cancelNotification(this)
            finish()
            return
        }
        val cur = curIdx.coerceIn(0, rides.length() - 1)
        val ride = rides.getJSONObject(cur)
        val source = ride.optString("source")
        val (bg, fg) = platformColors(source)
        root.removeAllViews()
        root.background = GradientDrawable().apply {
            setColor(Color.parseColor("#181829"))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(3), if (source.equals("uber", true)) Color.WHITE else bg)
        }

        // Cabeçalho: plataforma, valor, posição na fila
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = " ${if (source.isBlank()) "?" else source} "
            setTextColor(fg)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(bg); cornerRadius = dp(8).toFloat()
                if (source.equals("uber", true)) setStroke(dp(1), Color.WHITE)
            }
        })
        header.addView(TextView(this).apply {
            text = if (ride.optDouble("price", 0.0) > 0) "  R$ %.2f".format(ride.optDouble("price", 0.0)).replace('.', ',') else "  destino do botão GPS"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "Corrida ${cur + 1} de ${rides.length()}"
            setTextColor(Color.parseColor("#C8C8DA"))
            textSize = 13f
        })
        root.addView(header)

        val queued = rides.length() - 1 - cur
        root.addView(TextView(this).apply {
            text = if (queued > 0) "⏭ $queued corrida(s) na fila: entram depois do último endereço desta."
            else "Toque no endereço para abrir no GPS (multimídia)."
            setTextColor(if (queued > 0) Color.parseColor("#FFC53D") else Color.parseColor("#8A8AA3"))
            textSize = 12.5f
            setPadding(0, dp(8), 0, dp(6))
        })

        // Um botão por endereço
        val addrs = ride.optJSONArray("addresses")
        val sent = ride.optJSONArray("sent")
        val n = addrs?.length() ?: 0
        for (k in 0 until n) {
            val a: JSONObject = addrs!!.getJSONObject(k)
            val done = sent?.optBoolean(k, false) == true
            val label = a.optString("label")
            val pending = a.optString("text").isBlank()
            val stopNo = (0 until k).count { addrs.getJSONObject(it).optString("label") == "PARADA" } + 1
            val accent = when (label) {
                "EMBARQUE" -> Color.parseColor("#3B82F6")
                "DESTINO" -> Color.parseColor("#22C55E")
                else -> Color.parseColor("#F59E0B")
            }
            // Endereço sem número: campo "Nº / complemento" (o que for digitado vai junto para o GPS)
            val needsNumber = !pending && !RideRelay.hasNumber(a.optString("text"))
            val numberField = if (!needsNumber) null else android.widget.EditText(this).apply {
                hint = "Nº / complemento (endereço veio sem número)"
                setText(a.optString("extra"))
                setTextColor(Color.WHITE)
                setHintTextColor(Color.parseColor("#8A8AA3"))
                textSize = 15f
                setSingleLine(true)
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1B1B2E"))
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), accent)
                }
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a2: Int) {}
                    override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) {
                        RideBuffer.setExtra(this@RidePopupActivity, cur, k, s?.toString().orEmpty())
                    }
                })
            }
            root.addView(Button(this).apply {
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                text = if (pending) "${k + 1}/$n · $label $stopNo\n(aguardando endereço — aparece quando a plataforma mostrar)"
                else "${if (done) "✓ " else ""}${k + 1}/$n · $label${if (label == "PARADA") " $stopNo" else ""}\n${a.optString("text")}"
                isEnabled = !pending
                alpha = if (pending) 0.55f else 1f
                setTextColor(if (done) Color.parseColor("#9CA3AF") else Color.WHITE)
                textSize = 15f
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = GradientDrawable().apply {
                    setColor(if (done) Color.parseColor("#26263A") else Color.parseColor("#232340"))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(2), if (done) Color.parseColor("#4B5563") else accent)
                }
                setOnClickListener {
                    sendToGps(cur, k, RideRelay.withNumber(a.optString("text"), numberField?.text?.toString()))
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            })
            numberField?.let {
                root.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(4)
                })
            }
        }

        // Navegação entre corridas e fechar
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        fun navButton(t: String, enabled: Boolean, onClick: () -> Unit) = Button(this).apply {
            text = t
            isAllCaps = false
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.35f
            setOnClickListener { onClick() }
        }
        nav.addView(navButton("◀ Anterior", cur > 0) { RideBuffer.move(this, -1) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        nav.addView(navButton("Próxima ▶", cur < rides.length() - 1) { RideBuffer.move(this, +1) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        nav.addView(navButton("Fechar", true) { finish() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(nav)
        root.addView(TextView(this).apply {
            text = "Limpar todas"
            setTextColor(Color.parseColor("#8A8AA3"))
            textSize = 12f
            gravity = Gravity.END
            setPadding(0, dp(6), 0, 0)
            setOnClickListener {
                RideBuffer.clear(this@RidePopupActivity)
            }
        })
    }

    private fun sendToGps(rideIdx: Int, addrIdx: Int, address: String) {
        Thread {
            val ok = try { LinkManager.openLocal(this, "navigate", address) } catch (_: Exception) { false }
            runOnUiThread {
                if (ok) {
                    RideBuffer.markSent(this, rideIdx, addrIdx)
                    DiagLog.log("CORRIDA-LINK", "GPS: ${addrIdx + 1}º endereço enviado")
                } else {
                    Toast.makeText(applicationContext, "Não foi possível abrir o GPS", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}
