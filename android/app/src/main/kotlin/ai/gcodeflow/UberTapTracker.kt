package ai.gcodeflow

import kotlin.math.abs

/**
 * Uber: toque em "Aceitar"/"Tenho interesse" ainda não é corrida — a Uber pode dar a viagem a outro motorista (06/12:
 * 10:12 "Aceitar" R$ 30,03; "Tenho interesse" 11:00 R$ 46,06 e 11:43 R$ 14,22, nenhum virou viagem). O toque espera um
 * sinal de viagem dada; uma oferta nova antes disso o descarta (a Uber não oferece outra a quem acabou de receber uma).
 *
 * Toque SEM oferta lida ([Tap.unread], 09/12 06:49: Uber aberta da janela minimizada e aceite em segundos, antes de
 * qualquer leitura do card): também espera a confirmação — e aí o card da corrida nasce (valor pelos ganhos do dia).
 */
class UberTapTracker(private val maxAgeMs: Long = 30 * 60_000L) {
    data class Tap(val price: Double, val at: Long, val via: String, val unread: Boolean = false)

    /**
     * Sinais de viagem dada. A tela "Encontro com"/"Viagem encontrada" e o PIN/"Iniciar" valem com uma corrida ainda em
     * viagem (a seguinte começou e o fim da anterior não foi visto); a navegação, a chegada e a tela de viagem em
     * andamento, não (podem ser da corrida atual). Com uma corrida na ida ao embarque, nenhum vale: são dela.
     */
    enum class Signal { ASSIGNED, START_STRONG, ARRIVED, NAV, START_WEAK }

    sealed class Decision {
        object None : Decision()
        object Blocked : Decision()
        data class Expired(val tap: Tap) : Decision()
        data class AcceptTap(val tap: Tap) : Decision()
        /** A tela mostra outro valor: a viagem dada é a oferta lida com esse valor, não a tocada. */
        data class AcceptScreenPrice(val price: Double, val droppedTap: Tap?) : Decision()
    }

    private var tap: Tap? = null

    /**
     * Novo toque. Na mesma oferta (toque repetido) fica o primeiro — o aceite foi gravado no instante dele; sem oferta
     * lida, só conta como repetido logo em seguida ([UNREAD_REPEAT_MS]). Retorna o toque anterior ainda sem confirmação
     * que o novo substitui (outra oferta), se houver.
     */
    @Synchronized
    fun onTap(price: Double, at: Long, via: String, unread: Boolean = false): Tap? {
        val prev = tap
        if (prev != null && prev.unread == unread && abs(prev.price - price) < 0.15 &&
            at - prev.at < (if (unread) UNREAD_REPEAT_MS else maxAgeMs)) return null
        tap = Tap(price, at, via, unread)
        return prev
    }

    @Synchronized
    fun pending(): Tap? = tap

    /**
     * Oferta nova com outro valor: a viagem tocada foi para outro motorista. Retorna o toque descartado. Toque sem oferta
     * lida: a oferta lida logo depois dele (até [UNREAD_LATE_READ_MS]) é a própria tocada, lida atrasada — o toque fica.
     */
    @Synchronized
    fun onNewOffer(price: Double, at: Long = System.currentTimeMillis()): Tap? {
        val t = tap ?: return null
        if (t.unread) {
            if (at - t.at in 0..UNREAD_LATE_READ_MS) return null
        } else if (abs(price - t.price) < 0.15) return null
        tap = null
        return t
    }

    /** Decide o que o sinal confirma; consome o toque ao aceitar ou expirar. */
    @Synchronized
    fun onSignal(signal: Signal, at: Long, open: Store.OpenTrips, screenPrice: Double? = null): Decision {
        val t = tap
        if (t != null && at - t.at > maxAgeMs) {
            tap = null
            return Decision.Expired(t)
        }
        if (t == null && screenPrice == null) return Decision.None
        val blocked = when (signal) {
            Signal.ASSIGNED, Signal.START_STRONG -> open.toPickup
            Signal.ARRIVED, Signal.NAV, Signal.START_WEAK -> open.toPickup || open.onTrip
        }
        if (blocked) return Decision.Blocked
        tap = null
        // Sem oferta lida, o valor da tela ("Viagem encontrada") é o da viagem tocada
        if (t != null && t.unread) return Decision.AcceptTap(if (screenPrice != null) t.copy(price = screenPrice) else t)
        if (t != null && (screenPrice == null || abs(screenPrice - t.price) < 0.15)) return Decision.AcceptTap(t)
        return Decision.AcceptScreenPrice(screenPrice!!, t)
    }

    companion object {
        /** Oferta lida até esse tempo depois de um toque sem oferta lida: é a tocada (o card ainda na tela). */
        const val UNREAD_LATE_READ_MS = 20_000L
        /** Dois toques sem oferta lida nesse intervalo: o mesmo toque repetido. */
        const val UNREAD_REPEAT_MS = 60_000L
    }
}
