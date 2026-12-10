package ai.gcodeflow

import ai.gcodeflow.UberTapTracker.Decision
import ai.gcodeflow.UberTapTracker.Signal
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uber: "Aceitar"/"Tenho interesse" só vira corrida quando a Uber dá a viagem (06/12: R$ 55,92 pagos, app somava 78,20). */
class UberTapConfirmTest {
    private val day = 1_796_558_400_000L // 06/12/2026 00:00 (-03)
    private fun at(hms: String): Long {
        val (h, m, s) = hms.split(":").map { it.toLong() }
        return day + (h * 3600 + m * 60 + s) * 1000
    }
    private val free = Store.OpenTrips(toPickup = false, onTrip = false)
    private val onTrip = Store.OpenTrips(toPickup = false, onTrip = true)
    private val toPickup = Store.OpenTrips(toPickup = true, onTrip = false)

    private fun accepted(d: Decision): Double = (d as Decision.AcceptTap).tap.price

    @Test
    fun dia0612DaUber() {
        val tr = UberTapTracker()
        // 09:51:37 "Aceitar" R$ 22,09 → 09:51:45 a Uber abre a navegação ao embarque (Nath): viagem dada
        tr.onTap(22.09, at("09:51:37"), "Aceitar")
        assertEquals(22.09, accepted(tr.onSignal(Signal.NAV, at("09:51:45"), free)), 0.0)

        // 10:12:47 "Aceitar" R$ 30,03 → 10:12:56 outra oferta (R$ 11,07): a Uber NÃO deu a viagem
        tr.onTap(30.03, at("10:12:47"), "Aceitar")
        assertEquals(30.03, tr.onNewOffer(11.07)!!.price, 0.0)
        assertNull(tr.pending())
        // 11:19 "Iniciar" da corrida do aeroporto não pode cair na R$ 30,03
        assertEquals(Decision.None, tr.onSignal(Signal.START_STRONG, at("11:19:03"), free))

        // 11:00:30 "Tenho interesse" R$ 46,06 → 11:04:52 nova oferta R$ 26,08: não foi dada
        tr.onTap(46.06, at("11:00:30"), "Tenho interesse")
        assertEquals(46.06, tr.onNewOffer(26.08)!!.price, 0.0)
        // 11:04:56 "Tenho interesse" R$ 26,08 → 11:05:07 "Viagem encontrada | UberX | R$ 26,08 | Encontro com Gabriella"
        tr.onTap(26.08, at("11:04:56"), "Tenho interesse")
        assertNull(tr.onNewOffer(26.08)) // a mesma oferta relida não descarta
        assertEquals(26.08, accepted(tr.onSignal(Signal.ASSIGNED, at("11:05:07"), free, screenPrice = 26.08)), 0.0)

        // 11:43:06 "Tenho interesse" R$ 14,22 → 11:43:11 nova oferta R$ 18,02: não foi dada
        tr.onTap(14.22, at("11:43:06"), "Tenho interesse")
        assertEquals(14.22, tr.onNewOffer(18.02)!!.price, 0.0)
        // 11:44:42 "Tenho interesse" R$ 7,75 → 11:44:49 "Encontro com Eduarda" (a R$ 26,08 já terminou às 11:42)
        tr.onTap(7.75, at("11:44:42"), "Tenho interesse")
        assertEquals(7.75, accepted(tr.onSignal(Signal.ASSIGNED, at("11:44:49"), free)), 0.0)

        // Pagas pela Uber no dia: 22,09 + 26,08 + 7,75
        assertEquals(55.92, 22.09 + 26.08 + 7.75, 0.001)
    }

    @Test
    fun pinConfirmaInteresseSemTelaDeEncontro() {
        // 02/12 13:28 "Tenho interesse" e 13:35 PIN de Lavinia, sem "Encontro com" no diário: a corrida não ficou de fora
        val tr = UberTapTracker()
        tr.onTap(19.5, at("13:28:11"), "Tenho interesse")
        assertEquals(19.5, accepted(tr.onSignal(Signal.START_STRONG, at("13:35:42"), free)), 0.0)
    }

    @Test
    fun encadeadaSoConfirmaDepoisDaCorridaAtual() {
        // 28/11 15:32 "Aceitar" R$ 14,39 durante a corrida de Carrillo: a tela e a navegação da viagem atual não confirmam
        val tr = UberTapTracker()
        tr.onTap(14.39, at("15:32:50"), "Aceitar")
        assertEquals(Decision.Blocked, tr.onSignal(Signal.START_WEAK, at("15:33:07"), onTrip))
        assertEquals(Decision.Blocked, tr.onSignal(Signal.NAV, at("15:34:00"), onTrip))
        assertEquals(Decision.Blocked, tr.onSignal(Signal.ARRIVED, at("15:35:00"), onTrip))
        // 15:36:39 fim de Carrillo; 15:36:41 "Encontro com Carolyne"
        assertEquals(14.39, accepted(tr.onSignal(Signal.ASSIGNED, at("15:36:41"), free)), 0.0)
    }

    @Test
    fun corridaNaIdaAoEmbarqueBloqueiaTudo() {
        val tr = UberTapTracker()
        tr.onTap(9.0, at("10:00:00"), "Tenho interesse")
        for (s in Signal.values()) assertEquals(Decision.Blocked, tr.onSignal(s, at("10:00:10"), toPickup))
        assertEquals(9.0, tr.pending()!!.price, 0.0)
    }

    @Test
    fun pinDaSeguinteComFimAnteriorPerdidoConfirma() {
        // A corrida anterior ficou sem fim (em viagem): o PIN/"Encontro com" da seguinte confirma o toque
        val tr = UberTapTracker()
        tr.onTap(12.0, at("12:00:00"), "Aceitar")
        assertEquals(12.0, accepted(tr.onSignal(Signal.START_STRONG, at("12:06:00"), onTrip)), 0.0)
    }

    @Test
    fun toqueExpira() {
        val tr = UberTapTracker(maxAgeMs = 30 * 60_000L)
        tr.onTap(15.0, at("08:00:00"), "Aceitar")
        assertTrue(tr.onSignal(Signal.ASSIGNED, at("08:31:00"), free) is Decision.Expired)
        assertNull(tr.pending())
    }

    @Test
    fun telaComOutroValorEhOutraViagem() {
        val tr = UberTapTracker()
        tr.onTap(14.22, at("11:43:06"), "Tenho interesse")
        val d = tr.onSignal(Signal.ASSIGNED, at("11:43:30"), free, screenPrice = 26.08) as Decision.AcceptScreenPrice
        assertEquals(26.08, d.price, 0.0)
        assertEquals(14.22, d.droppedTap!!.price, 0.0)
        assertNull(tr.pending())
    }

    @Test
    fun semToqueSoATelaComValorAceita() {
        val tr = UberTapTracker()
        assertEquals(Decision.None, tr.onSignal(Signal.ASSIGNED, at("09:00:00"), free))
        assertEquals(26.08, (tr.onSignal(Signal.ASSIGNED, at("09:00:00"), free, screenPrice = 26.08) as Decision.AcceptScreenPrice).price, 0.0)
    }

    // ---------------------------------------------------------------- Store (funções puras)

    private fun card(time: Long, price: Double, accepted: Boolean = false, tapAt: Long? = null, acceptedAt: Long? = null,
                     started: Long? = null, ended: Long? = null, canceled: Long? = null) =
        JSONObject().put("time", time).put("source", "Uber").put("price", price).put("accepted", accepted)
            .put("acceptedAt", acceptedAt ?: (if (accepted) time else JSONObject.NULL))
            .put("tripStartedAt", started ?: JSONObject.NULL).put("tripEndedAt", ended ?: JSONObject.NULL)
            .put("canceledAt", canceled ?: JSONObject.NULL).apply { if (tapAt != null) put("tapAt", tapAt) }

    @Test
    fun ofertaTocadaPeloValorEHorario() {
        val arr = JSONArray()
            .put(card(at("10:12:56"), 11.07))
            .put(card(at("10:12:36"), 30.03))
            .put(card(at("10:12:05"), 6.03))
        assertEquals(30.03, Store.findTappedOffer(arr, "Uber", 30.03, at("10:12:47"))!!.getDouble("price"), 0.0)
        // Oferta lida mais de 2 min antes do toque não é a tocada
        assertNull(Store.findTappedOffer(arr, "Uber", 30.03, at("10:15:00")))
        // Oferta lida depois do toque (+5 s) não é a tocada
        assertNull(Store.findTappedOffer(arr, "Uber", 11.07, at("10:12:47")))
    }

    @Test
    fun corridasEmAberto() {
        val now = at("11:44:49")
        // 26,08 terminada às 11:42 e 7,75 ainda só tocada: nada em aberto
        assertEquals(free, Store.openTrips(JSONArray()
            .put(card(at("11:44:40"), 7.75, tapAt = at("11:44:42")))
            .put(card(at("11:04:52"), 26.08, accepted = true, acceptedAt = at("11:04:56"), started = at("11:19:03"), ended = at("11:42:03"))),
            "Uber", now))
        // Iniciada sem fim: em viagem
        assertEquals(onTrip, Store.openTrips(JSONArray()
            .put(card(at("11:04:52"), 26.08, accepted = true, started = at("11:19:03"))), "Uber", at("11:30:00")))
        // Aceita sem início há 10 min: ida ao embarque; há 50 min: não prende
        assertEquals(toPickup, Store.openTrips(JSONArray().put(card(at("11:20:00"), 9.0, accepted = true)), "Uber", at("11:30:00")))
        assertEquals(free, Store.openTrips(JSONArray().put(card(at("10:40:00"), 9.0, accepted = true)), "Uber", at("11:30:00")))
        // Encadeada aceita durante a viagem: os dois estados
        val both = Store.openTrips(JSONArray()
            .put(card(at("11:25:00"), 9.0, accepted = true))
            .put(card(at("11:04:52"), 26.08, accepted = true, started = at("11:19:03"))), "Uber", at("11:30:00"))
        assertTrue(both.toPickup && both.onTrip)
    }

    /** 07/12: o marcador de toque já grava o aceite no "Aceitar"; até a Uber confirmar, esse card não é corrida em aberto. */
    @Test
    fun cardAceitoNoToqueNaoPrendeAConfirmacao() {
        val tap = at("10:12:47")
        val arr = JSONArray().put(card(at("10:12:36"), 30.03, accepted = true, acceptedAt = tap))
        assertEquals(toPickup, Store.openTrips(arr, "Uber", at("10:13:30")))
        assertEquals(free, Store.openTrips(arr, "Uber", at("10:13:30"), excludeAcceptedAt = tap))
        // A tela "Encontro com" confirma o toque (não fica bloqueada pela própria corrida tocada)
        val tr = UberTapTracker()
        tr.onTap(30.03, tap, "Aceitar")
        assertEquals(30.03, accepted(tr.onSignal(Signal.ASSIGNED, at("10:13:30"), Store.openTrips(arr, "Uber", at("10:13:30"), tap))), 0.0)
    }

    @Test
    fun toqueRepetidoFicaOPrimeiroEOutraOfertaDevolveOAnterior() {
        val tr = UberTapTracker()
        assertNull(tr.onTap(30.03, at("10:12:47"), "Aceitar"))
        // Toque repetido na mesma oferta: o aceite foi gravado no 1º
        assertNull(tr.onTap(30.03, at("10:12:49"), "Aceitar"))
        assertEquals(at("10:12:47"), tr.pending()!!.at)
        // Outra oferta tocada antes da confirmação: o toque anterior volta para ter o aceite desfeito
        assertEquals(30.03, tr.onTap(14.22, at("10:14:00"), "Tenho interesse")!!.price, 0.0)
        assertEquals(14.22, tr.pending()!!.price, 0.0)
    }

    @Test
    fun ganhosDoDiaAchamAOfertaTocadaQuandoAConfirmacaoFalhou() {
        // 11:44:49 ganhos +R$ 26,08: a R$ 26,08 foi pega por "Tenho interesse" e a confirmação não foi vista
        val arr = JSONArray()
            .put(card(at("11:44:40"), 7.75))
            .put(card(at("11:04:52"), 26.08, tapAt = at("11:04:56")))
            .put(card(at("10:12:36"), 30.03, tapAt = at("10:12:47")))
        assertEquals(26.08, Store.pickByEarningsDelta(arr, "Uber", 26.08, at("11:44:49"))!!.getDouble("price"), 0.0)
        // Oferta só LIDA (sem toque) com o mesmo valor não conta
        val read = JSONArray().put(card(at("11:04:52"), 26.08))
        assertNull(Store.pickByEarningsDelta(read, "Uber", 26.08, at("11:44:49")))
        // A aceita com o valor vence a tocada
        val both = JSONArray()
            .put(card(at("11:30:00"), 26.08, tapAt = at("11:30:02")))
            .put(card(at("11:04:52"), 26.08, accepted = true, started = at("11:19:03")))
        assertTrue(Store.pickByEarningsDelta(both, "Uber", 26.08, at("11:44:49"))!!.getBoolean("accepted"))
        assertFalse(Store.pickByEarningsDelta(arr, "Uber", 30.03, at("11:44:49"))!!.getBoolean("accepted"))
    }
}
