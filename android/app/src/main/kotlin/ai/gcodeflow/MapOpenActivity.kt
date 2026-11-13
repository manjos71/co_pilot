package ai.gcodeflow

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/**
 * Sem tela: recebe o toque do botão de mapa da notificação, abre o Street View/mapa do endereço neste aparelho
 * e se fecha. Existe porque o Street View exige converter o endereço em coordenada antes de abrir.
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
            val ok = LinkManager.openLocal(this, "map", address)
            runOnUiThread {
                if (!ok) Toast.makeText(applicationContext, "Não foi possível abrir o mapa", Toast.LENGTH_LONG).show()
                finish()
            }
        }.start()
    }

    companion object {
        const val EXTRA_ADDRESS = "address"
    }
}
