package ai.gcodeflow

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * Botões de mapa das notificações quando configurados para abrir no OUTRO aparelho:
 * envia o endereço pela ligação e mostra o resultado num aviso rápido.
 */
class LinkActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.getStringExtra(EXTRA_ACTION) ?: "map"
        val address = intent.getStringExtra(EXTRA_ADDRESS) ?: return
        val pending = goAsync()
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        LinkManager.sendAsync(context, action, address) { r ->
            main.post {
                Toast.makeText(context.applicationContext, r.message, Toast.LENGTH_LONG).show()
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_SEND = "ai.gcodeflow.LINK_SEND"
        const val EXTRA_ACTION = "linkAction"
        const val EXTRA_ADDRESS = "address"
    }
}
