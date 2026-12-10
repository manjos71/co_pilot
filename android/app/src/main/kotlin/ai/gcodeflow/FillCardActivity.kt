package ai.gcodeflow

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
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
 * Pop-up "Preencher card": o Amigão viu o aceite de uma corrida mas não leu a oferta (encadeada, oferta aceita antes
 * da leitura) e criou o card vazio. O motorista informa valor, distância percorrida e tempo total — agora ou depois;
 * no fim da corrida, se ainda faltar algo, o pop-up volta uma vez ([Store.cardToAskAfterEnd]).
 *
 * Os textos evitam as palavras dos marcadores e das ofertas ("corrida aceita", "R$", "km"…): no celular a 99 é lida
 * por imagem, e o pop-up por cima dela não pode virar leitura de oferta nem de etapa.
 */
class FillCardActivity : Activity() {
    private var time = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Não prende a tela: o toque fora do pop-up vai para o app da corrida (que volta para a frente)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        window.setGravity(Gravity.TOP)
        build(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        build(intent)
    }

    private fun build(intent: Intent) {
        time = intent.getLongExtra(EXTRA_TIME, 0L)
        val store = Store(applicationContext)
        val card = store.historyItemJson(time)
        if (card == null) { finish(); return }
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun num(v: Double) = if (v <= 0.0) "" else if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(v).trimEnd('0').trimEnd(',', '.')

        val source = card.optString("source", "")
        val acc = card.optLong("acceptedAt", 0L).takeIf { it > 0L } ?: card.optLong("time")
        val hhmm = java.text.SimpleDateFormat("HH:mm", java.util.Locale("pt", "BR")).format(java.util.Date(acc))
        val atEnd = intent.getBooleanExtra(EXTRA_AT_END, false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181829"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(2), Color.parseColor("#00E5FF"))
            }
        }
        root.addView(TextView(this).apply {
            text = "📝 Preencher card — $source, $hhmm"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = if (atEnd) "A viagem terminou e este card ainda está sem dados. Informe o que souber."
                else "O Amigão viu o aceite, mas não conseguiu ler a oferta. Informe agora ou depois — o card fica no histórico."
            setTextColor(Color.parseColor("#C8C8DA"))
            textSize = 13f
            setPadding(0, dp(4), 0, dp(6))
        })
        val from = card.optString("pickupAddress", "").takeIf { it.isNotBlank() && it != "null" }
        val to = card.optString("dropoffAddress", "").takeIf { it.isNotBlank() && it != "null" }
        if (from != null || to != null) root.addView(TextView(this).apply {
            text = listOfNotNull(from?.let { "De: $it" }, to?.let { "Para: $it" }).joinToString("\n")
            setTextColor(Color.parseColor("#8A8AA3"))
            textSize = 12f
            setPadding(0, 0, 0, dp(6))
        })

        fun field(label: String, value: String, hint: String, decimal: Boolean): EditText {
            root.addView(TextView(this).apply {
                text = label
                setTextColor(Color.parseColor("#E0E0F0"))
                textSize = 13f
                setPadding(0, dp(6), 0, 0)
            })
            val e = EditText(this).apply {
                setText(value)
                this.hint = hint
                setTextColor(Color.WHITE)
                setHintTextColor(Color.parseColor("#6A6A83"))
                inputType = if (decimal) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_NUMBER
                setSelectAllOnFocus(true)
                setSingleLine()
            }
            root.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return e
        }
        val price = field("Valor (reais)", num(card.optDouble("price", 0.0)), "ex.: 18,50", true)
        val km = field("Distância percorrida (quilômetros)",
            num(card.optDouble("pickupKm", 0.0) + card.optDouble("tripKm", 0.0)), "ex.: 7,4 — do aceite ao fim", true)
        val min = field("Tempo total (minutos)",
            (card.optInt("pickupMin", 0) + card.optInt("tripMin", 0)).takeIf { it > 0 }?.toString() ?: "", "ex.: 25 — do aceite ao fim", false)

        fun parse(e: EditText): Double? = e.text?.toString()?.trim()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0.0 }

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(10), 0, 0)
        }
        buttons.addView(Button(this).apply {
            text = "Excluir"
            setTextColor(Color.parseColor("#FF6B6B"))
            setOnClickListener {
                AlertDialog.Builder(this@FillCardActivity)
                    .setTitle("Excluir este card?")
                    .setMessage("Use se não houve viagem (o Amigão se enganou). O card sai dos dois aparelhos.")
                    .setNegativeButton("Voltar", null)
                    .setPositiveButton("Excluir") { _, _ ->
                        if (store.deleteHistoryItem(time)) {
                            DiagLog.log("PREENCHER", "card ${Store.formatDateTime(time)} excluído pelo pop-up (não houve viagem)")
                        }
                        finish()
                    }
                    .show()
            }
        })
        buttons.addView(Button(this).apply {
            text = "Depois"
            setOnClickListener { finish() }
        })
        buttons.addView(Button(this).apply {
            text = "Salvar"
            setOnClickListener {
                val p = parse(price)
                val k = parse(km)
                val m = parse(min)?.let { Math.round(it).toInt() }?.takeIf { it > 0 }
                if (p == null && k == null && m == null) {
                    Toast.makeText(applicationContext, "Informe ao menos um dos campos (ou toque em Depois)", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (store.fillCard(time, p, k, m)) {
                    DiagLog.log("PREENCHER", "card ${Store.formatDateTime(time)} preenchido: valor ${p ?: "-"}, distância ${k ?: "-"}, tempo ${m ?: "-"}")
                    Toast.makeText(applicationContext, "Card salvo", Toast.LENGTH_SHORT).show()
                }
                finish()
            }
        })
        root.addView(buttons)
        setContentView(root)
        window.setLayout((resources.displayMetrics.widthPixels * 0.92).toInt().coerceAtMost(dp(520)), ViewGroup.LayoutParams.WRAP_CONTENT)
        setFinishOnTouchOutside(false)
    }

    companion object {
        const val EXTRA_TIME = "time"
        const val EXTRA_AT_END = "atEnd"

        /** Abre o pop-up do card [time] (do serviço de acessibilidade: nova tarefa). */
        fun show(ctx: Context, time: Long, atEnd: Boolean = false) {
            try {
                ctx.startActivity(Intent(ctx, FillCardActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_TIME, time)
                    .putExtra(EXTRA_AT_END, atEnd))
                DiagLog.log("PREENCHER", "pop-up aberto para o card ${Store.formatDateTime(time)}" + if (atEnd) " (fim da viagem)" else "")
            } catch (e: Exception) {
                android.util.Log.w("amigão", "Pop-up de preencher card falhou: ${e.message}")
            }
        }
    }
}
