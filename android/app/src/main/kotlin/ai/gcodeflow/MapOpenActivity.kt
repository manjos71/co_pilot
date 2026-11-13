package ai.gcodeflow

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/**
 * Sem tela: recebe o toque do botão de mapa da notificação, abre o Street View/mapa do endereço no celular
 * ligado ou neste aparelho (conforme as Settings) e se fecha.
 */
class MapOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val address = intent?.getStringExtra(EXTRA_ADDRESS)
        if (address.isNullOrBlank()) {
            finish()
            return
        }
        Thread {
            val r = try { LinkManager.openMap(this, address) } catch (e: Exception) { LinkManager.Result(false, "Não foi possível abrir o mapa") }
            runOnUiThread {
                if (r.message.isNotBlank()) Toast.makeText(applicationContext, r.message, Toast.LENGTH_LONG).show()
                finish()
            }
        }.start()
    }

    companion object {
        const val EXTRA_ADDRESS = "address"
    }
}
