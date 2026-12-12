package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** 11/12 13:01: a 99 pagou R$ 23,80 pela corrida estimada em R$ 19,80 ("Ganhos aumentados") e o card ficou com 19,80. */
class AdjustedEarnings99Test {
    private val min = 60_000L
    private val end = 1797004894000L // 11/12 13:01:34, fim da corrida das 12:26

    private fun ride(time: Long, price: Double, endedAt: Long?, canceledAt: Long? = null) = JSONObject()
        .put("time", time).put("source", "99").put("accepted", true).put("acceptedAt", time + 5_000L).put("price", price)
        .put("tripStartedAt", time + 7 * min).put("tripEndedAt", endedAt ?: JSONObject.NULL)
        .apply { if (canceledAt != null) put("canceledAt", canceledAt) }

    @Test
    fun telaDeGanhosAumentados() {
        // Leituras reais do celular (13:01:44 e 13:01:45)
        assertEquals(19.8 to 23.8, OfferParser.adjustedEarnings99(
            "13:01 | Ganhos aumentados | ,9X- | +R\$23,80 | O In-M | Estinade: R\$19,80 | Carro Fase 3 | Faltam 1.047 par... | 8X-2,2X"))
        assertEquals(19.8 to 23.8, OfferParser.adjustedEarnings99(
            "13:01 | ,9X- | ↑Ganhos aumentados | +R\$23,80 | O In-M | Estimade: R\$19,80 | Faltam 1.047 par... | 8X-2,2X"))
        // Estimado lido antes do valor pago
        assertEquals(19.8 to 23.8, OfferParser.adjustedEarnings99(
            "Ganhos aumentados | Estimado: R\$19,80 | +R\$23,80 | 7% extra por solicitação | Começa às 18:00"))
        // Tela final comum, tela de saque e painel sem o estimado não são ajuste
        assertNull(OfferParser.adjustedEarnings99("12:04 | Valor da corrida | +R\$7,50 | MEMBE | Pendências (2)"))
        assertNull(OfferParser.adjustedEarnings99("< X Sacar | Valor do resgate | Horário estimado do depósito | R\$0,00"))
        assertNull(OfferParser.adjustedEarnings99("Ganhos aumentados | +R\$23,80 | Carro Fase 3"))
    }

    @Test
    fun ajusteVaiParaAUltimaCorridaEncerrada() {
        val r1226 = ride(end - 35 * min, 19.8, end)
        val canceled = ride(end - 46 * min, 14.7, null, canceledAt = end - 36 * min)
        val r1154 = ride(end - 67 * min, 7.5, end - 55 * min)
        val arr = JSONArray().put(r1226).put(canceled).put(r1154)
        // 10 s depois do fim e no print das 17:56 (o painel segue na tela inicial da 99)
        assertSame(r1226, Store.adjustedPriceTargetIn(arr, "99", 19.8, 23.8, end + 10_000L))
        assertSame(r1226, Store.adjustedPriceTargetIn(arr, "99", 19.8, 23.8, end + 295 * min))
        // Outro estimado: não é desta corrida
        assertNull(Store.adjustedPriceTargetIn(arr, "99", 13.9, 15.0, end + 10_000L))
        // Já ajustada: não grava de novo nem desfaz a edição do motorista
        r1226.put("listedPrice", 19.8).put("finalValue", 23.8).put("price", 25.0)
        assertNull(Store.adjustedPriceTargetIn(arr, "99", 19.8, 23.8, end + min))
        // Corrida mais nova encerrada: o painel visto é dela, não da anterior
        r1226.remove("finalValue"); r1226.put("price", 19.8)
        val next = ride(end + 20 * min, 9.9, end + 40 * min)
        assertNull(Store.adjustedPriceTargetIn(JSONArray().put(next).put(r1226), "99", 19.8, 23.8, end + 45 * min))
        // Card sem valor lido: só logo depois do fim
        val unread = ride(end - 35 * min, 0.0, end)
        assertSame(unread, Store.adjustedPriceTargetIn(JSONArray().put(unread), "99", 19.8, 23.8, end + 5 * min))
        assertNull(Store.adjustedPriceTargetIn(JSONArray().put(unread), "99", 19.8, 23.8, end + 30 * min))
    }

    @Test
    fun valorAjustadoLancadoAMao() {
        // 11/12: a 99 R$ 13,90 das 11:20 pagou R$ 15,02 e a tela final não foi lida
        val o = ride(end - 101 * min, 13.9, end - 73 * min)
        Store.setAdjustedPrice(o, 13.9, 15.02)
        assertEquals(15.02, o.getDouble("price"), 0.001); assertEquals(13.9, o.getDouble("listedPrice"), 0.001)
        // Salvar de novo sem mexer (o formulário reenvia os dois) não muda nada
        Store.setAdjustedPrice(o, 13.9, 15.02)
        assertEquals(15.02, o.getDouble("price"), 0.001); assertEquals(13.9, o.getDouble("listedPrice"), 0.001)
        // Campo esvaziado ou igual ao valor da corrida: sem ajuste
        Store.setAdjustedPrice(o, 13.9, null)
        assertEquals(13.9, o.getDouble("price"), 0.001); assertFalse(o.has("listedPrice"))
        Store.setAdjustedPrice(o, 13.9, 13.9)
        assertEquals(13.9, o.getDouble("price"), 0.001); assertFalse(o.has("listedPrice"))
        // Sem o valor da corrida no pedido: usa o original guardado
        val auto = ride(end - 35 * min, 23.8, end).put("listedPrice", 19.8)
        Store.setAdjustedPrice(auto, null, 25.0)
        assertEquals(25.0, auto.getDouble("price"), 0.001); assertEquals(19.8, auto.getDouble("listedPrice"), 0.001)
    }
}
