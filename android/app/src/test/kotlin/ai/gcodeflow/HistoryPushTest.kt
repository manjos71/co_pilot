package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Histórico em tempo real: só o que mudou desde o último envio confirmado vai ao outro aparelho. */
class HistoryPushTest {
    private fun card(time: Long, updatedAt: Long?, price: Double = 10.0) = JSONObject().put("time", time).put("price", price)
        .apply { if (updatedAt != null) put("updatedAt", updatedAt) }

    @Test
    fun soOsCardsAlteradosDesdeOUltimoEnvio() {
        val arr = JSONArray().put(card(1, 100)).put(card(2, 500)).put(card(3, null)).put(card(4, 1000))
        val out = Store.changedSince(arr, 500)
        assertEquals(listOf(2L, 4L), (0 until out.length()).map { out.getJSONObject(it).getLong("time") })
    }

    @Test
    fun cardSemCarimboNaoVaiNoTempoReal() {
        // Cards antigos sem "updatedAt" ficam para a sincronização completa
        assertEquals(0, Store.changedSince(JSONArray().put(card(1, null)), 0).length())
    }

    @Test
    fun exclusoesDesdeOUltimoEnvio() {
        val del = JSONObject().put("1", 100L).put("2", 600L).put("3", 900L)
        val out = Store.deletedSince(del, 600)
        assertEquals(setOf("2", "3"), out.keys().asSequence().toSet())
    }

    @Test
    fun respostaDevolveSoOsCardsPedidos() {
        val arr = JSONArray().put(card(1, 1)).put(card(2, 2)).put(card(3, 3))
        val out = Store.pickCards(arr, setOf(1L, 3L))
        assertEquals(listOf(1L, 3L), (0 until out.length()).map { out.getJSONObject(it).getLong("time") })
    }

    @Test
    fun pendenteQuandoHaMudancaDepoisDoUltimoEnvio() {
        assertTrue(HistoryPush.pendingSend(localChangeAt = 2000, pushAt = 1000))
        assertFalse(HistoryPush.pendingSend(localChangeAt = 1000, pushAt = 1000))
        assertFalse(HistoryPush.pendingSend(localChangeAt = 0, pushAt = 0))
    }

    @Test
    fun novaTentativaComEsperaCrescenteAte15Minutos() {
        assertEquals(60_000L, HistoryPush.retryDelay(1))
        assertEquals(120_000L, HistoryPush.retryDelay(2))
        assertEquals(240_000L, HistoryPush.retryDelay(3))
        assertEquals(15 * 60_000L, HistoryPush.retryDelay(10))
        assertEquals(15 * 60_000L, HistoryPush.retryDelay(100))
    }

    @Test
    fun edicaoMaisRecenteVenceNoOutroAparelho() {
        // Tablet editou o valor (mais recente); o celular tinha o card com o bairro que o tablet não tinha
        val phone = card(7, 1000, price = 20.0).put("pickupBairroCorreios", "Tremembé")
        val tabletEdit = card(7, 2000, price = 25.0)
        val merged = Store.mergeCard(phone, tabletEdit)
        assertEquals(25.0, merged.getDouble("price"), 0.001)
        assertEquals("Tremembé", merged.optString("pickupBairroCorreios"))
    }
}
