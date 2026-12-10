package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 09/12: aceite visto sem oferta lida (encadeada na 99/Uber, tela "Cancelar viagem" da inDrive sem valor) vira card
 * vazio a preencher pelo pop-up; no fim da corrida, se ainda faltar dado, o pop-up volta uma vez.
 */
class EmptyCardFillTest {
    private val t0 = 1_796_817_600_000L
    private val min = 60_000L

    private fun card(time: Long, source: String = "99", started: Long? = null, ended: Long? = null, canceled: Long? = null,
                     pickup: String? = null, price: Double = 20.0, km: Double = 8.0, mins: Int = 20) =
        JSONObject().put("time", time).put("source", source).put("accepted", true).put("acceptedAt", time)
            .put("tripStartedAt", started ?: JSONObject.NULL).put("tripEndedAt", ended ?: JSONObject.NULL)
            .put("canceledAt", canceled ?: JSONObject.NULL).put("pickupAddress", pickup ?: JSONObject.NULL)
            .put("price", price).put("pickupKm", 0.0).put("tripKm", km).put("pickupMin", 0).put("tripMin", mins)

    private fun hist(vararg c: JSONObject) = JSONArray().apply { c.forEach { put(it) } }

    // ---------- encadeada: só com passageiro a bordo ----------

    @Test fun passageiroABordoHaMaisDe2MinEhEncadeada() {
        val arr = hist(card(t0, started = t0 + 5 * min))
        assertTrue(Store.isChainedAcceptIn(arr, "99", t0 + 12 * min))
    }

    @Test fun logoNoInicioAindaEhAPropriaCorrida() {
        val arr = hist(card(t0, started = t0 + 5 * min))
        assertFalse(Store.isChainedAcceptIn(arr, "99", t0 + 6 * min))
    }

    @Test fun aCaminhoDoEmbarqueATelaEhDaCorridaAtual() {
        assertFalse(Store.isChainedAcceptIn(hist(card(t0)), "99", t0 + 10 * min))
    }

    @Test fun corridaEncerradaNaoEhAtiva() {
        assertFalse(Store.isChainedAcceptIn(hist(card(t0, started = t0 + 5 * min, ended = t0 + 20 * min)), "99", t0 + 25 * min))
    }

    @Test fun outraPlataformaNaoConta() {
        assertFalse(Store.isChainedAcceptIn(hist(card(t0, source = "Uber", started = t0 + 5 * min)), "99", t0 + 12 * min))
    }

    @Test fun cardVazioRecemCriadoBloqueiaOutro() {
        // A encadeada criada vira a mais recente (antes do início): o próximo aceite visto é dela, não outro card
        val arr = hist(card(t0 + 12 * min, price = 0.0, km = 0.0, mins = 0), card(t0, started = t0 + 5 * min))
        assertFalse(Store.isChainedAcceptIn(arr, "99", t0 + 13 * min))
    }

    // ---------- inDrive: card aberto sem embarque recebe os endereços ----------

    @Test fun cardAbertoSemEmbarqueEhAdotado() {
        val arr = hist(card(t0, source = "inDrive", price = 0.0))
        assertEquals(t0, Store.openAcceptedWithoutPickupIn(arr, "inDrive", t0 + 3 * min))
    }

    @Test fun cardComEmbarqueOuIniciadoNaoEhAdotado() {
        assertNull(Store.openAcceptedWithoutPickupIn(hist(card(t0, source = "inDrive", pickup = "Rua A, 10 (Centro)")), "inDrive", t0 + min))
        assertNull(Store.openAcceptedWithoutPickupIn(hist(card(t0, source = "inDrive", started = t0 + 5 * min)), "inDrive", t0 + 6 * min))
        assertNull(Store.openAcceptedWithoutPickupIn(hist(card(t0, source = "inDrive")), "inDrive", t0 + 50 * min))
    }

    // ---------- fim da corrida: pede de novo uma vez ----------

    @Test fun fimComCardVazioPedeDeNovo() {
        val c = card(t0, started = t0 + 5 * min, ended = t0 + 30 * min, price = 0.0, km = 0.0, mins = 0).put("needsFill", true)
        assertEquals(t0, Store.cardToAskAfterEndIn(hist(c), t0 + 31 * min)?.optLong("time"))
    }

    @Test fun jaPedidoOuCompletoOuAntigoNaoPede() {
        val vazio = { card(t0, ended = t0 + 30 * min, price = 0.0, km = 0.0, mins = 0).put("needsFill", true) }
        assertNull(Store.cardToAskAfterEndIn(hist(vazio().put("fillAskedAtEnd", true)), t0 + 31 * min))
        assertNull(Store.cardToAskAfterEndIn(hist(card(t0, ended = t0 + 30 * min).put("needsFill", true)), t0 + 31 * min))
        assertNull(Store.cardToAskAfterEndIn(hist(vazio()), t0 + 45 * min))
        // Card comum (oferta lida) sem km não é card vazio
        assertNull(Store.cardToAskAfterEndIn(hist(card(t0, ended = t0 + 30 * min, km = 0.0)), t0 + 31 * min))
    }

    @Test fun canceladaNaoPedeDados() {
        val c = card(t0, ended = t0 + 30 * min, canceled = t0 + 10 * min, price = 0.0).put("needsFill", true)
        assertFalse(Store.missingData(c))
        assertNull(Store.cardToAskAfterEndIn(hist(c), t0 + 31 * min))
    }

    // ---------- totais do pop-up → trechos ----------

    @Test fun totaisViramViagemQuandoNaoHaEmbarque() {
        val l = Store.splitTotals(0.0, 0, 12.4, 31, 0.0, 0)
        assertEquals(Store.Companion.Legs(0.0, 0, 12.4, 31), l)
    }

    @Test fun embarqueJaLidoFicaEOrestoEhViagem() {
        // Uber: "Encontro com" leu o trecho até o embarque (1,6 km, 5 min)
        val l = Store.splitTotals(1.6, 5, 12.4, 31, 0.0, 0)
        assertEquals(Store.Companion.Legs(1.6, 5, 10.8, 26), l)
    }

    @Test fun embarqueMaiorQueOTotalEhDescartado() {
        assertEquals(Store.Companion.Legs(0.0, 0, 3.0, 4), Store.splitTotals(5.0, 10, 3.0, 4, 0.0, 0))
    }

    @Test fun campoEmBrancoNaoMexe() {
        assertEquals(Store.Companion.Legs(1.0, 3, 7.0, 15), Store.splitTotals(1.0, 3, null, null, 7.0, 15))
    }

    // ---------- início visto sem aceite: card vazio já iniciado ----------

    @Test fun inicioSemCorridaAbertaViraCard() {
        // Última corrida terminou há 10 min: o início visto agora é de uma corrida que o Amigão não pegou
        assertTrue(Store.canStartWithoutAcceptIn(hist(card(t0, started = t0 + 5 * min, ended = t0 + 20 * min)), "99", t0 + 30 * min))
        assertTrue(Store.canStartWithoutAcceptIn(hist(), "inDrive", t0))
    }

    @Test fun telaDaViagemLogoDepoisDoFimNaoViraCard() {
        assertFalse(Store.canStartWithoutAcceptIn(hist(card(t0, started = t0 + 5 * min, ended = t0 + 20 * min)), "99", t0 + 21 * min))
    }

    @Test fun comCorridaAbertaNaoCriaOutra() {
        assertFalse(Store.canStartWithoutAcceptIn(hist(card(t0, started = t0 + 5 * min)), "99", t0 + 30 * min))
        assertFalse(Store.canStartWithoutAcceptIn(hist(card(t0)), "99", t0 + 10 * min))
    }

    @Test fun fimDaPlataformaFechaOCardVazioDela() {
        // Card vazio (sem valor) iniciado na 99; corrida da Uber também aberta: cada fim fecha a da própria plataforma
        val vazio99 = card(t0 + 10 * min, source = "99", started = t0 + 10 * min, price = 0.0, km = 0.0, mins = 0).put("needsFill", true)
        val uber = card(t0, source = "Uber", started = t0 + 4 * min)
        val arr = hist(vazio99, uber)
        assertEquals(t0 + 10 * min, Store.pickTripToEnd(arr, "99", t0 + 40 * min)?.optLong("time"))
        assertEquals(t0, Store.pickTripToEnd(arr, "Uber", t0 + 40 * min)?.optLong("time"))
        assertNull(Store.pickTripToEnd(arr, "inDrive", t0 + 40 * min))
    }

    @Test fun tempoPelosHorarios() {
        val c = card(t0, started = t0 + 6 * min, ended = t0 + 31 * min, mins = 0)
        assertEquals(6 to 25, Store.minutesFromStamps(c))
        // Aceite não visto (card criado no início): todo o tempo é viagem
        val semAceite = card(t0 + 6 * min, started = t0 + 6 * min, ended = t0 + 31 * min, mins = 0)
        assertEquals(0 to 25, Store.minutesFromStamps(semAceite))
        assertNull(Store.minutesFromStamps(card(t0, started = t0 + 6 * min)))
    }
}
