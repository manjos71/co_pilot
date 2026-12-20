package ai.gcodeflow

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * Histórico em tempo real entre os aparelhos (10/12): cada card gravado, editado ou excluído num aparelho vai ao
 * outro logo em seguida — só os cards que mudaram desde o último envio que deu certo, não o histórico inteiro.
 *
 * - Toda gravação local do histórico ([Store.saveHistory] com carimbo) chama [changed]; espera 1,5 s para juntar
 *   gravações seguidas (ex.: card + bairro dos Correios) num envio só.
 * - O outro aparelho mescla (vale a edição mais recente) e devolve a versão final dos mesmos cards, que mesclamos
 *   aqui: os dois ficam iguais, inclusive com o que só um deles tinha.
 * - Fora de alcance: tenta de novo com espera crescente (1, 2, 4… até 15 min). Como o envio é "tudo desde o último
 *   que deu certo", nada se perde. Ao receber um envio do outro, o que ficou pendente aqui sai na hora.
 * - Modo "Só este aparelho": nada a fazer.
 */
object HistoryPush {
    private const val DEBOUNCE_MS = 1_500L
    private const val FIRST_RETRY_MS = 60_000L
    private const val MAX_RETRY_MS = 15 * 60_000L

    /** Depois de uma falha, novas gravações esperam isto antes de tentar de novo (não insiste a cada oferta). */
    private const val AFTER_FAIL_MS = 30_000L

    /** Primeiro envio (sem marca anterior): só as últimas horas; o resto vem na sincronização completa. */
    private const val FIRST_WINDOW_MS = 6 * 3_600_000L

    private val handler = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()
    private var pending: Runnable? = null // só na main thread
    @Volatile private var failures = 0
    @Volatile private var lastFailAt = 0L

    /** O histórico deste aparelho mudou: envia ao outro em instantes. */
    fun changed(context: Context) {
        val wait = if (failures > 0) (lastFailAt + AFTER_FAIL_MS - System.currentTimeMillis()) else 0L
        schedule(context.applicationContext, maxOf(DEBOUNCE_MS, wait))
    }

    /** O outro aparelho acabou de falar com este: se há mudança daqui ainda não enviada, envia agora. */
    fun peerSeen(context: Context) {
        val st = Store(context)
        if (pendingSend(st.historyLocalChangeAt(), st.historyPushAt())) schedule(context.applicationContext, 500L)
    }

    /** Há mudança local depois do último envio que deu certo? Pura, para teste. */
    fun pendingSend(localChangeAt: Long, pushAt: Long): Boolean = localChangeAt > pushAt

    /** Espera antes da [n]-ésima nova tentativa (1, 2, 4… até 15 min). Pura, para teste. */
    fun retryDelay(n: Int): Long {
        if (n <= 1) return FIRST_RETRY_MS
        val shift = (n - 1).coerceAtMost(10)
        return (FIRST_RETRY_MS shl shift).coerceAtMost(MAX_RETRY_MS)
    }

    private fun schedule(app: Context, delayMs: Long) {
        handler.post {
            pending?.let { handler.removeCallbacks(it) }
            val r = Runnable {
                pending = null
                exec.execute { push(app) }
            }
            pending = r
            handler.postDelayed(r, delayMs)
        }
    }

    private fun push(app: Context) {
        try {
            val st = Store(app)
            if (st.settings().workMode == DeviceRole.SOLO) return
            val snapshot = System.currentTimeMillis()
            val since = st.historyPushAt().takeIf { it > 0 } ?: (snapshot - FIRST_WINDOW_MS)
            val (cards, deleted) = st.historyChangesSince(since)
            if (cards.length() == 0 && deleted.length() == 0) {
                st.setHistoryPushAt(snapshot)
                return
            }
            // Ganhos guardados no "Limpar histórico" vão junto com as exclusões (o mês do outro aparelho não perde nada)
            val archive = if (deleted.length() > 0) st.earningsArchiveSince(since) else org.json.JSONArray()
            val r = try { LinkManager.pushHistory(app, cards, deleted, archive) } catch (_: Exception) { null }
            val what = "${cards.length()} card(s)" + if (deleted.length() > 0) " e ${deleted.length()} exclusão(ões)" else ""
            if (r?.success == true) {
                st.setHistoryPushAt(snapshot)
                st.setHistoryPushPeer(r.device, r.via)
                failures = 0
                DiagLog.log("SYNC", "tempo real: $what enviado(s) ao ${r.device} (${r.via})")
            } else {
                failures++
                lastFailAt = System.currentTimeMillis()
                val wait = retryDelay(failures)
                DiagLog.log("SYNC", "tempo real: $what pendente(s) — o outro aparelho não respondeu; nova tentativa em ${wait / 60_000} min")
                schedule(app, wait)
            }
        } catch (e: Exception) {
            DiagLog.log("SYNC", "tempo real: erro ${e.message}")
        }
    }
}
