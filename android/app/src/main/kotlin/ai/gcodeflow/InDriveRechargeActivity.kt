package ai.gcodeflow

import android.app.Activity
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
 * Pop-up "Recarga do inDrive": aberto pelo aviso da tarja ("saldo ficará negativo") ou pela notificação da corrida.
 * O motorista informa o valor que recarregou e o saldo da carteira atualiza na hora (e vai para o outro aparelho).
 *
 * Como o [FillCardActivity], os textos evitam "R$", "km" e as palavras das ofertas: no celular a 99 é lida por
 * imagem, e o pop-up por cima dela não pode virar leitura de oferta.
 */
class InDriveRechargeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        window.setGravity(Gravity.TOP)
        build(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        build(intent)
    }

    private fun reais(v: Double): String =
        (if (v < 0) "menos " else "") + "%.2f".format(java.util.Locale("pt", "BR"), kotlin.math.abs(v)) + " reais"

    private fun build(intent: Intent) {
        val store = Store(applicationContext)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val status = store.inDriveWalletStatus()
        val balance = (status["balance"] as? Double) ?: 0.0
        val projected = (status["projected"] as? Double) ?: balance
        val suggest = intent.getDoubleExtra(EXTRA_SUGGEST, 0.0).takeIf { it > 0.0 }
            ?: (-projected).takeIf { it > 0.0 }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181829"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(2), Color.parseColor("#B8F02E"))
            }
        }
        root.addView(TextView(this).apply {
            text = "Recarga do inDrive"
            setTextColor(Color.parseColor("#B8F02E"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = buildString {
                append("Saldo agora: ${reais(balance)}")
                if (projected != balance) append("\nDepois da viagem em andamento: ${reais(projected)}")
            }
            setTextColor(if (projected < 0) Color.parseColor("#FFB4A8") else Color.parseColor("#C8C8DA"))
            textSize = 13f
            setPadding(0, dp(4), 0, dp(8))
        })
        root.addView(TextView(this).apply {
            text = "Quanto você recarregou (reais)"
            setTextColor(Color.parseColor("#E0E0F0"))
            textSize = 13f
        })
        val amount = EditText(this).apply {
            setText(suggest?.let { "%.2f".format(java.util.Locale("pt", "BR"), it) } ?: "")
            hint = "ex.: 20"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#6A6A83"))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSelectAllOnFocus(true)
            setSingleLine()
        }
        root.addView(amount, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(10), 0, 0)
        }
        buttons.addView(Button(this).apply {
            text = "Cancelar"
            setOnClickListener { finish() }
        })
        buttons.addView(Button(this).apply {
            text = "Salvar recarga"
            setOnClickListener {
                val v = InDriveWallet.parseAmount(amount.text?.toString())
                if (v == null) {
                    Toast.makeText(applicationContext, "Informe o valor da recarga", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                store.addInDriveRecharge(v)
                val after = store.inDriveProjected() ?: 0.0
                DiagLog.log("CARTEIRA", "recarga inDrive de $v registrada; saldo após viagens em andamento $after")
                Toast.makeText(applicationContext, "Recarga registrada. Saldo: ${reais(after)}", Toast.LENGTH_LONG).show()
                finish()
            }
        })
        root.addView(buttons)
        setContentView(root)
        window.setLayout((resources.displayMetrics.widthPixels * 0.92).toInt().coerceAtMost(dp(480)), ViewGroup.LayoutParams.WRAP_CONTENT)
        setFinishOnTouchOutside(false)
    }

    companion object {
        const val EXTRA_SUGGEST = "suggest"

        fun intent(ctx: Context, suggest: Double?): Intent =
            Intent(ctx, InDriveRechargeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply { if (suggest != null && suggest > 0.0) putExtra(EXTRA_SUGGEST, suggest) }

        /** Abre o pop-up (do serviço de acessibilidade ou da tarja: nova tarefa). */
        fun show(ctx: Context, suggest: Double?) {
            try {
                ctx.startActivity(intent(ctx, suggest))
            } catch (e: Exception) {
                android.util.Log.w("amigão", "Pop-up de recarga do inDrive falhou: ${e.message}")
            }
        }
    }
}
