package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exclusão em lote no Histórico (09/12): só saem os cards marcados, na ordem em que estavam. */
class HistoryBatchDeleteTest {
    private val t0 = 1_796_817_600_000L

    private fun hist(vararg times: Long) = JSONArray().apply { times.forEach { put(JSONObject().put("time", it)) } }

    @Test
    fun saemSoOsMarcadosEAOrdemSeMantem() {
        val (out, gone) = Store.withoutTimes(hist(t0 + 4, t0 + 3, t0 + 2, t0 + 1), listOf(t0 + 3, t0 + 1))
        assertEquals(listOf(t0 + 4, t0 + 2), (0 until out.length()).map { out.getJSONObject(it).getLong("time") })
        assertEquals(listOf(t0 + 3, t0 + 1), gone)
    }

    @Test
    fun cardQueJaNaoExisteNaoContaComoExcluido() {
        // Excluído antes no outro aparelho: a contagem mostrada ao usuário é só do que saiu de fato
        val (out, gone) = Store.withoutTimes(hist(t0 + 2, t0 + 1), listOf(t0 + 9, t0 + 1))
        assertEquals(1, out.length())
        assertEquals(listOf(t0 + 1), gone)
    }

    @Test
    fun semMarcadosNadaMuda() {
        val (out, gone) = Store.withoutTimes(hist(t0 + 2, t0 + 1), emptyList())
        assertEquals(2, out.length())
        assertTrue(gone.isEmpty())
    }
}
