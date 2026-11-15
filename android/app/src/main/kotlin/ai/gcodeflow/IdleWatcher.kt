package ai.gcodeflow

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/**
 * Conta o tempo sem corridas (nenhuma oferta lida e nenhuma corrida em andamento). Ao atingir o tempo definido
 * pelo usuário, abre o [IdlePopupActivity]. Com "repetir" ligado, se o popup for fechado e continuar sem corridas,
 * um novo popup aparece a cada mesmo intervalo.
 */
object IdleWatcher {
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var lastActivityAt = System.currentTimeMillis()
    @Volatile private var lastPopupAt = 0L
    @Volatile private var popupOpen = false
    private var appContext: Context? = null
    private var store: Store? = null

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, 30_000L)
        }
    }

    fun start(context: Context, store: Store) {
        appContext = context.applicationContext
        this.store = store
        lastActivityAt = System.currentTimeMillis()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 30_000L)
    }

    fun stop() {
        handler.removeCallbacks(tick)
    }

    /** Estado lido de cada plataforma: true online, false offline. Sem leitura = desconhecido. */
    private val online = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /**
     * Uber "Você está online"/"Procurando viagens", 99 "Buscando" = online; Uber "Você está offline"/"Ficar
     * offline", 99 "Conectar" = offline. O tempo sem corridas só conta com alguma plataforma online.
     */
    fun setOnline(platform: String, isOnline: Boolean) {
        val key = platform.lowercase()
        val prev = online.put(key, isOnline)
        if (prev != isOnline) {
            DiagLog.log("IDLE", "$platform ${if (isOnline) "ONLINE" else "offline"}")
            // Ficou online agora: a contagem começa daqui, não do tempo em que estava desligado
            if (isOnline && !anyOnlineExcept(key)) lastActivityAt = System.currentTimeMillis()
        }
    }

    private fun anyOnlineExcept(key: String) = online.any { (k, v) -> k != key && v }

    /** Todas as plataformas com estado conhecido estão offline (e há pelo menos uma conhecida). */
    private fun allKnownOffline() = online.isNotEmpty() && online.values.none { it }

    /** Oferta lida ou corrida em andamento: zera a contagem. */
    fun markActivity() {
        lastActivityAt = System.currentTimeMillis()
        lastPopupAt = 0L
    }

    fun onPopupClosed() {
        popupOpen = false
    }

    private fun check() {
        val ctx = appContext ?: return
        val s = store?.settings() ?: return
        if (!s.idlePopupEnabled || popupOpen) return
        val now = System.currentTimeMillis()
        // Plataformas desligadas: não é "tempo sem corridas" — o relógio fica parado
        if (allKnownOffline()) {
            lastActivityAt = now
            lastPopupAt = 0L
            return
        }
        val intervalMs = s.idlePopupMinutes * 60_000L
        if (now - lastActivityAt < intervalMs) return
        // Já mostrou neste período: só repete se a opção estiver ligada e passou mais um intervalo
        if (lastPopupAt > 0L && (!s.idlePopupRepeat || now - lastPopupAt < intervalMs)) return
        lastPopupAt = now
        popupOpen = true
        val minutes = ((now - lastActivityAt) / 60_000L).toInt()
        try {
            ctx.startActivity(
                Intent(ctx, IdlePopupActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(IdlePopupActivity.EXTRA_MINUTES, minutes),
            )
            DiagLog.log("IDLE", "popup aberto após $minutes min sem corridas")
        } catch (e: Exception) {
            popupOpen = false
            android.util.Log.w("CoPilot", "Popup de tempo sem corridas falhou: ${e.message}")
        }
    }
}
