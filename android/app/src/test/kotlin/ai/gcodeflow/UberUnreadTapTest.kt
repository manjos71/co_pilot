package ai.gcodeflow

import ai.gcodeflow.UberTapTracker.Decision
import ai.gcodeflow.UberTapTracker.Signal
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 09/12 06:49: Uber aberta da janela minimizada e "Aceitar" tocado em segundos, antes de qualquer leitura do card — a
 * Priority da Suzana (R$ 7,32) se perdia inteira: "Iniciar Priority" e "Encerrar Priority" sem corrida, +R$ 7,32 nos
 * ganhos sem card. Ganhos reais da Uber no dia: R$ 30,39 = 16,05 + 7,32 + 7,02.
 */
class UberUnreadTapTest {
    private val day = 1_796_817_600_000L // 09/12/2026 00:00 (-03)
    private fun at(hms: String): Long {
        val (h, m, s) = hms.split(":").map { it.toLong() }
        return day + (h * 3600 + m * 60 + s) * 1000
    }
    private val free = Store.OpenTrips(toPickup = false, onTrip = false)
    private val onTrip = Store.OpenTrips(toPickup = false, onTrip = true)
    private val meetLabel = Regex("""^encontro com\s""", RegexOption.IGNORE_CASE)
    private val destLabel = Regex("""^destino de\s""", RegexOption.IGNORE_CASE)

    @Test
    fun toqueSemOfertaLidaEsperaAConfirmacaoDaEncadeada() {
        val tr = UberTapTracker()
        assertNull(tr.onTap(0.0, at("06:49:10"), "Aceitar", unread = true))
        // Ainda na viagem da Alexandra: a navegação é dela
        assertEquals(Decision.Blocked, tr.onSignal(Signal.NAV, at("06:50:00"), onTrip))
        // 06:53:31 "Encontro com Suzana", logo após o fim da anterior: a viagem tocada foi dada
        val d = tr.onSignal(Signal.ASSIGNED, at("06:53:31"), free) as Decision.AcceptTap
        assertTrue(d.tap.unread)
        assertEquals(at("06:49:10"), d.tap.at)
        assertNull(tr.pending())
    }

    @Test
    fun telaViagemEncontradaDaOValorAoToqueSemOferta() {
        val tr = UberTapTracker()
        tr.onTap(0.0, at("08:00:00"), "Aceitar", unread = true)
        val d = tr.onSignal(Signal.ASSIGNED, at("08:00:03"), free, screenPrice = 12.5) as Decision.AcceptTap
        assertTrue(d.tap.unread)
        assertEquals(12.5, d.tap.price, 0.0)
    }

    @Test
    fun ofertaLidaLogoDepoisDoToqueNaoDescartaOToque() {
        val tr = UberTapTracker()
        tr.onTap(0.0, at("08:00:00"), "Aceitar", unread = true)
        // A leitura atrasada do próprio card (até 20 s) não descarta o toque
        assertNull(tr.onNewOffer(9.5, at("08:00:04")))
        assertNotNull(tr.pending())
        // Oferta nova bem depois: a viagem foi para outro motorista
        assertEquals(at("08:00:00"), tr.onNewOffer(11.0, at("08:01:00"))!!.at)
        assertNull(tr.pending())
    }

    @Test
    fun toqueSemOfertaRepetidoFicaOPrimeiro() {
        val tr = UberTapTracker()
        assertNull(tr.onTap(0.0, at("08:00:00"), "Aceitar", unread = true))
        assertNull(tr.onTap(0.0, at("08:00:02"), "Aceitar", unread = true))
        assertEquals(at("08:00:00"), tr.pending()!!.at)
        // Bem depois é outro toque: o anterior volta (nada a desfazer no histórico)
        assertTrue(tr.onTap(0.0, at("08:05:00"), "Aceitar", unread = true)!!.unread)
        assertEquals(at("08:05:00"), tr.pending()!!.at)
        // Toque numa oferta lida substitui o sem oferta
        assertTrue(tr.onTap(14.22, at("08:06:00"), "Aceitar")!!.unread)
        assertEquals(14.22, tr.pending()!!.price, 0.0)
    }

    @Test
    fun toqueSemOfertaExpiraSemSinal() {
        val tr = UberTapTracker()
        tr.onTap(0.0, at("08:00:00"), "Aceitar", unread = true)
        val d = tr.onSignal(Signal.ASSIGNED, at("08:31:00"), free) as Decision.Expired
        assertTrue(d.tap.unread)
    }

    // ---------------------------------------------------------------- Store (funções puras)

    private fun card(time: Long, price: Double, accepted: Boolean = false, acceptedAt: Long? = null,
                     started: Long? = null, ended: Long? = null, canceled: Long? = null) =
        JSONObject().put("time", time).put("source", "Uber").put("price", price).put("accepted", accepted)
            .put("acceptedAt", acceptedAt ?: (if (accepted) time else JSONObject.NULL))
            .put("tripStartedAt", started ?: JSONObject.NULL).put("tripEndedAt", ended ?: JSONObject.NULL)
            .put("canceledAt", canceled ?: JSONObject.NULL)

    @Test
    fun ofertaLidaDepoisDoToqueEhATocada() {
        val tap = at("08:00:00")
        val arr = JSONArray()
            .put(card(at("08:00:30"), 15.0)) // 30 s depois: outra oferta
            .put(card(at("08:00:04"), 9.5)) // a tocada, lida atrasada
            .put(card(at("07:59:00"), 6.0)) // antes do toque: não
        assertEquals(9.5, Store.findOfferReadAfterTap(arr, "Uber", tap)!!.getDouble("price"), 0.0)
        // Com o valor da tela, só a do mesmo valor
        assertNull(Store.findOfferReadAfterTap(arr, "Uber", tap, screenPrice = 20.0))
        // Já aceita não serve
        assertNull(Store.findOfferReadAfterTap(JSONArray().put(card(at("08:00:04"), 9.5, accepted = true)), "Uber", tap))
    }

    @Test
    fun ganhosDoDiaDaoOValorDaCorridaSemOferta() {
        // 07:01:38 +R$ 7,32: a Suzana (sem valor, encerrada 07:01:10); o Marcelo (R$ 7,02) acabou de ser aceito
        val suzana = card(at("06:49:10"), 0.0, accepted = true, started = at("06:56:28"), ended = at("07:01:10"))
        val arr = JSONArray()
            .put(card(at("07:01:23"), 7.02, accepted = true, acceptedAt = at("07:01:30")))
            .put(card(at("06:59:07"), 6.01))
            .put(card(at("06:58:18"), 6.07))
            .put(suzana)
            .put(card(at("06:33:15"), 16.05, accepted = true, started = at("06:41:48"), ended = at("06:53:29"))
                .put("paidConfirmedAt", at("06:53:41")))
        assertSame(suzana, Store.pickByEarningsDelta(arr, "Uber", 7.32, at("07:01:38")))
        // O valor exato de outra corrida vence a sem valor
        assertEquals(7.02, Store.pickByEarningsDelta(arr, "Uber", 7.02, at("07:01:38"))!!.getDouble("price"), 0.0)
    }

    @Test
    fun corridaSemValorSoRecebeOsGanhosEmViagemOuRecemEncerrada() {
        val now = at("07:01:38")
        fun pick(c: JSONObject) = Store.pickByEarningsDelta(JSONArray().put(c), "Uber", 7.32, now)
        // Em viagem (fim não visto): recebe
        assertNotNull(pick(card(at("06:49:10"), 0.0, accepted = true, started = at("06:56:28"))))
        // Só aceita, sem início: o aumento não é dela
        assertNull(pick(card(at("06:49:10"), 0.0, accepted = true)))
        // Encerrada há mais de 30 min
        assertNull(pick(card(at("05:00:00"), 0.0, accepted = true, started = at("05:10:00"), ended = at("05:30:00"))))
        // Já paga, ou cancelada
        assertNull(pick(card(at("06:49:10"), 0.0, accepted = true, started = at("06:56:28"), ended = at("07:01:10"))
            .put("paidConfirmedAt", at("07:01:20"))))
        assertNull(pick(card(at("06:49:10"), 0.0, accepted = true, started = at("06:56:28"), canceled = at("06:58:00"))))
    }

    @Test
    fun trechosDaTelaDaUber() {
        // Textos reais de 09/12 (Encontro com Suzana às 06:53:31; Destino de Suzana às 06:56:28)
        val meet = listOf("Barra de legendas do app Uber Driver.", "Página inicial", "R$ 16,05", "Pesquisar locais", "15 m",
            "Rua Manaus", "Rua Prudente de Morais, 36 - Fátima", "Guarulhos - SP, 07191-000", "30", "LIMITE",
            "Recursos de segurança", "Navegar", "Uber Pro Azul", "Preferências", "1 min", "0,4 km", "Encontro com Suzana",
            "Agenda de viagens", "Conteúdo", "Entrega", "•  Priority", "Suzana")
        assertEquals(0.4 to 1, Store.uberLegBefore(meet, meetLabel))
        val dest = listOf("Navegar", "Uber Pro Azul", "Preferências", "4 min", "1,7 km", "Destino de Suzana", "Recomendado para você")
        assertEquals(1.7 to 4, Store.uberLegBefore(dest, destLabel))
        // Metros e horas
        assertEquals(0.375 to 65, Store.uberLegBefore(listOf("1 h e 5 min", "375 m", "Destino de Ana"), destLabel))
        // Sem trecho logo antes do rótulo
        assertNull(Store.uberLegBefore(listOf("Navegar", "Encontro com Ana"), meetLabel))
        assertNull(Store.uberLegBefore(listOf("Destino de Ana"), destLabel))
    }
}
