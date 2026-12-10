package ai.gcodeflow

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 10/12: aceite à mão pela hora da leitura e card tocado guardado que não vale para sempre. */
class ManualAcceptAndStaleTapTest {
    private val base = 1_797_000_000_000L
    private fun min(m: Long) = base + m * 60_000L

    @Test
    fun aceiteAMaoUsaAHoraDaLeitura() {
        // 99 R$ 12,00 lida às 14:29: o toque longo às 15:10 marca o aceite às 14:29, não às 15:10
        val card = JSONObject().put("time", min(0)).put("price", 12.0)
        assertEquals(min(0), Store.manualAcceptAt(card, now = min(41)))
    }

    @Test
    fun aceiteAMaoSemHoraDeLeituraUsaAgora() {
        assertEquals(min(5), Store.manualAcceptAt(JSONObject(), now = min(5)))
    }

    @Test
    fun fimFalsoDoInDriveEhAchadoAte20s() {
        // 13:21:47 "Viagem concluída" (era o Iniciar) e 13:21:52 "Aperte o cinto"
        val end = min(10)
        val card = JSONObject().put("time", min(0)).put("source", "inDrive").put("accepted", true)
            .put("tripStartedAt", min(1)).put("tripEndedAt", end).put("canceledAt", JSONObject.NULL)
        val arr = org.json.JSONArray().put(card)
        assertEquals(min(0), Store.falseEndIn(arr, "inDrive", end + 5_000L)!!.getLong("time"))
        org.junit.Assert.assertNull(Store.falseEndIn(arr, "inDrive", end + 25_000L))
        org.junit.Assert.assertNull(Store.falseEndIn(arr, "Uber", end + 5_000L))
    }

    @Test
    fun avisoDeCancelamentoEhDaCorridaAceitaDaOfertaLida() {
        // 15:27:14 oferta lida; card 15:27:17 aceito 15:27:20; "viagem cancelada" 15:27:53 → é dela
        val offerAt = min(0)
        val card = JSONObject().put("time", offerAt + 3_000L).put("source", "inDrive").put("accepted", true)
            .put("acceptedAt", offerAt + 6_000L).put("tripEndedAt", JSONObject.NULL).put("canceledAt", JSONObject.NULL)
        val arr = org.json.JSONArray().put(card)
        assertTrue(Store.acceptedFromOfferIn(arr, "inDrive", offerAt))
        // Outra oferta lida da lista (2 min depois): o aviso pode ser do pedido
        assertFalse(Store.acceptedFromOfferIn(arr, "inDrive", min(2)))
        // Corrida já concluída: não é dela
        card.put("tripEndedAt", min(1))
        assertFalse(Store.acceptedFromOfferIn(arr, "inDrive", offerAt))
    }

    @Test
    fun inicioFalsoPeloBotaoQueSumiuEhDesfeito() {
        // Uber 06:38 aceita; 06:40:11 início falso (abriu o chat); 06:41:24 o "Iniciar Priority" voltou
        val start = min(2)
        val card = JSONObject().put("time", min(0)).put("source", "Uber").put("accepted", true)
            .put("tripStartedAt", start).put("tripEndedAt", JSONObject.NULL).put("canceledAt", JSONObject.NULL)
        assertEquals(min(0), Store.falseStartIn(org.json.JSONArray().put(card), "Uber", start)!!.getLong("time"))
        // Outra corrida aceita depois: o botão de início é dela
        val newer = JSONObject().put("time", min(3)).put("source", "Uber").put("accepted", true)
        org.junit.Assert.assertNull(Store.falseStartIn(org.json.JSONArray().put(newer).put(card), "Uber", start))
        // Já encerrada: nada a desfazer
        card.put("tripEndedAt", min(10))
        org.junit.Assert.assertNull(Store.falseStartIn(org.json.JSONArray().put(card), "Uber", start))
    }

    @Test
    fun cardTocadoDeOntemNaoVale() {
        // Toque guardado 09/12 14:33 travou o aceite de 10/12 14:30
        assertFalse(Store.chainedTapFresh(tapAt = min(0), now = min(24 * 60 - 3)))
    }

    @Test
    fun cardTocadoDuranteACorridaVale() {
        assertTrue(Store.chainedTapFresh(tapAt = min(0), now = min(25)))
        assertTrue(Store.chainedTapFresh(tapAt = min(0), now = min(90)))
        assertFalse(Store.chainedTapFresh(tapAt = min(0), now = min(91)))
        assertFalse(Store.chainedTapFresh(tapAt = 0L, now = min(1)))
    }
}
