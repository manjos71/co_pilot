package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sincronização (08/12): vale a versão do card alterada por último, completada com o que só a outra tem. */
class HistorySyncCompleteTest {
    private val t0 = 1_796_742_000_000L

    @Test
    fun versaoAlteradaPorUltimoVale() {
        val tablet = JSONObject().put("time", t0).put("price", 13.0).put("pickupAddress", "Rua B, 2").put("updatedAt", t0 + 100)
        val celular = JSONObject().put("time", t0).put("price", 11.0).put("pickupAddress", "Rua A, 1").put("updatedAt", t0 + 900)
        val noTablet = Store.mergeCard(tablet, celular)
        assertEquals(11.0, noTablet.optDouble("price"), 0.001)
        assertEquals("Rua A, 1", noTablet.optString("pickupAddress"))
        // Do lado de quem alterou por último, nada muda
        val noCelular = Store.mergeCard(celular, tablet)
        assertEquals(11.0, noCelular.optDouble("price"), 0.001)
    }

    @Test
    fun vencedoraECompletadaComOQueSoAOutraTem() {
        // Celular leu o fim; depois o tablet editou o valor (mais recente) — o fim não se perde
        val celular = JSONObject().put("time", t0).put("price", 18.0).put("accepted", true).put("acceptedAt", t0 + 1000)
            .put("tripStartedAt", t0 + 300_000).put("tripEndedAt", t0 + 900_000).put("updatedAt", t0 + 900_000)
        val tablet = JSONObject().put("time", t0).put("price", 18.5).put("accepted", true).put("acceptedAt", t0 + 1000)
            .put("updatedAt", t0 + 950_000)
        val r = Store.mergeCard(celular, tablet)
        assertEquals(18.5, r.optDouble("price"), 0.001)
        assertEquals(t0 + 900_000, r.optLong("tripEndedAt"))
    }

    @Test
    fun aceiteDesmarcadoPorUltimoNaoVolta() {
        val desmarcado = JSONObject().put("time", t0).put("accepted", false).put("acceptEditedAt", t0 + 5000)
            .put("updatedAt", t0 + 5000)
        val antigo = JSONObject().put("time", t0).put("accepted", true).put("acceptedAt", t0 + 1000)
            .put("tripStartedAt", t0 + 2000).put("tripEndedAt", t0 + 3000).put("updatedAt", t0 + 3000)
        for (r in listOf(Store.mergeCard(antigo, desmarcado), Store.mergeCard(JSONObject(desmarcado.toString()), antigo))) {
            assertFalse(r.optBoolean("accepted"))
            assertTrue(!r.has("tripEndedAt") || r.isNull("tripEndedAt"))
        }
    }

    @Test
    fun cardsAntigosSemHoraSoCompletam() {
        val local = JSONObject().put("time", t0).put("price", 0.0).put("pickupAddress", "Rua A, 1")
        val remote = JSONObject().put("time", t0).put("price", 20.0).put("pickupAddress", "Rua Z, 9").put("dropoffAddress", "Rua C, 3")
        val r = Store.mergeCard(local, remote)
        assertEquals(20.0, r.optDouble("price"), 0.001)
        assertEquals("Rua A, 1", r.optString("pickupAddress"))
        assertEquals("Rua C, 3", r.optString("dropoffAddress"))
    }

    @Test
    fun soCardNovoOuAlteradoGanhaHora() {
        val prev = JSONArray().put(JSONObject().put("time", t0).put("price", 10.0).put("updatedAt", t0 + 1))
            .put(JSONObject().put("time", t0 + 1).put("price", 12.0).put("updatedAt", t0 + 2))
        val arr = JSONArray().put(JSONObject().put("time", t0).put("price", 10.0).put("updatedAt", t0 + 1))
            .put(JSONObject().put("time", t0 + 1).put("price", 15.0).put("updatedAt", t0 + 2))
            .put(JSONObject().put("time", t0 + 2).put("price", 9.0))
        Store.stampUpdated(prev, arr, t0 + 500)
        assertEquals(t0 + 1, arr.getJSONObject(0).optLong("updatedAt"))
        assertEquals(t0 + 500, arr.getJSONObject(1).optLong("updatedAt"))
        assertEquals(t0 + 500, arr.getJSONObject(2).optLong("updatedAt"))
    }
}
