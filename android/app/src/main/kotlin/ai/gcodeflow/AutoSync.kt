package ai.gcodeflow

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Sincronização automática com o outro aparelho (09/12): o que muda em um aparece no outro sem "Sincronizar tudo".
 *
 * - [AFTER_SAVE]: qualquer coisa salva pelo usuário (configurações, marcadores, mapas, edição/exclusão de card, card
 *   manual): sincroniza 3 s depois do último salvamento (vários salvamentos seguidos viram uma sincronização só).
 * - [AFTER_END]: fim/cancelamento de corrida: 90 s depois (dá tempo da tela final da 99 com o valor).
 *
 * Outro aparelho fora de alcance: tenta de novo a cada 2 min, até 3 vezes. Uma sincronização por vez: pedido que
 * chega durante uma em andamento roda logo depois dela. Modo "Só este aparelho": nada a fazer.
 */
object AutoSync {
    const val AFTER_SAVE = 3_000L
    const val AFTER_END = 90_000L
    private const val RETRY_MS = 120_000L
    private const val MAX_RETRIES = 3

    private val handler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    @Volatile private var again = false
    private val pending = HashMap<Long, Runnable>()

    fun afterSave(context: Context, reason: String) = request(context, reason, AFTER_SAVE)

    fun afterEnd(context: Context, reason: String) = request(context, reason, AFTER_END)

    fun request(context: Context, reason: String, delayMs: Long) {
        val app = context.applicationContext
        handler.post {
            // Mesmo tipo de pedido: o novo substitui o anterior (conta o tempo a partir do último salvamento)
            pending.remove(delayMs)?.let { handler.removeCallbacks(it) }
            val r = Runnable {
                pending.remove(delayMs)
                run(app, reason, 0)
            }
            pending[delayMs] = r
            handler.postDelayed(r, delayMs)
        }
    }

    private fun run(app: Context, reason: String, attempt: Int) {
        if (!running.compareAndSet(false, true)) {
            again = true // roda de novo quando a atual terminar
            return
        }
        Thread {
            var ok = true
            try {
                val store = Store(app)
                if (store.settings().workMode != "solo") {
                    val r = try { LinkManager.syncHistory(app, store) } catch (_: Exception) { null }
                    ok = r?.success == true
                    val tail = when {
                        ok -> r!!.message
                        attempt < MAX_RETRIES -> "o outro aparelho não respondeu — nova tentativa em 2 min"
                        else -> "o outro aparelho não respondeu — fica para a próxima sincronização"
                    }
                    DiagLog.log("SYNC", "automática ($reason${if (attempt > 0) ", tentativa ${attempt + 1}" else ""}): $tail")
                }
            } catch (_: Exception) {
            } finally {
                running.set(false)
            }
            if (!ok && attempt < MAX_RETRIES) handler.postDelayed({ run(app, reason, attempt + 1) }, RETRY_MS)
            if (again) {
                again = false
                handler.post { run(app, "pedido durante a anterior", 0) }
            }
        }.start()
    }
}
