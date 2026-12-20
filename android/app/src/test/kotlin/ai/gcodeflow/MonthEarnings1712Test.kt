package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** 17/12: ganhos do mês guardados no "Limpar histórico" e card sem distância/tempo (campos não obrigatórios). */
class MonthEarnings1712Test {
    private fun at(y: Int, mo: Int, d: Int) = Calendar.getInstance().apply { clear(); set(y, mo - 1, d, 10, 0) }.timeInMillis

    @Test
    fun soCorridaAceitaERecompensaSaoGuardadas() {
        assertTrue(Store.earningsCard(JSONObject().put("accepted", true)))
        assertTrue(Store.earningsCard(JSONObject().put("entryType", "bonus")))
        assertFalse(Store.earningsCard(JSONObject().put("accepted", false))) // só lida
    }

    @Test
    fun copiaEnxutaLevaOValorPagoESemOsTextosDaTela() {
        val m = mapOf("time" to 5L, "source" to "inDrive", "price" to 20.0, "netPrice" to 18.5, "accepted" to true,
            "tripEndedAt" to 9L, "pickupAddress" to "Rua A, 1", "passengerName" to "Ana", "rating" to null)
        val o = Store.slimArchive(m, 77L)
        assertEquals(18.5, o.getDouble("netPrice"), 0.0)
        assertEquals(9L, o.getLong("tripEndedAt"))
        assertEquals(77L, o.getLong("archivedAt"))
        assertFalse(o.has("pickupAddress"))
        assertFalse(o.has("passengerName"))
        assertFalse(o.has("rating"))
    }

    @Test
    fun guardaOMesAtualEOsDoisAnteriores() {
        val floor = Store.archiveFloor(at(2026, 12, 17))
        assertEquals(at(2026, 10, 1) - 10 * 3_600_000L, floor) // 01/10 00:00
        val janeiro = Store.archiveFloor(at(2027, 1, 5))
        assertEquals(at(2026, 11, 1) - 10 * 3_600_000L, janeiro)
    }

    @Test
    fun juntaSemRepetirOCardEValeAGuardadaPorUltimo() {
        val floor = at(2026, 10, 1)
        val mine = JSONArray().put(JSONObject().put("time", at(2026, 12, 1)).put("price", 10.0).put("archivedAt", 1L))
            .put(JSONObject().put("time", at(2026, 9, 30)).put("price", 99.0).put("archivedAt", 1L)) // velho: sai
        val other = JSONArray().put(JSONObject().put("time", at(2026, 12, 1)).put("price", 12.0).put("archivedAt", 2L))
            .put(JSONObject().put("time", at(2026, 12, 2)).put("price", 30.0).put("archivedAt", 2L))
        val out = Store.mergeArchive(mine, other, floor)
        assertEquals(2, out.length())
        assertEquals(12.0, out.getJSONObject(0).getDouble("price"), 0.0)
        assertEquals(30.0, out.getJSONObject(1).getDouble("price"), 0.0)
    }

    private val settings = Settings(greenTriggers = listOf("km", "hour"), redTriggers = listOf("km", "hour"))

    @Test
    fun cardSemDistanciaNaoInventaRPorKmNemCor() {
        val e = DecisionEngine.evaluate(Offer(source = "Uber", price = 25.0, pickupKm = 0.0, pickupMin = 5, tripKm = 0.0, tripMin = 20, rating = null), settings)
        assertEquals(0.0, e.perKm, 0.0)
        assertEquals(SemaforoStatus.REGULAR, e.kmStatus)
        assertTrue(e.perHour > 0.0)
        assertNull(e.badReason?.takeIf { it.contains("Km") })
    }

    @Test
    fun cardSemTempoNaoInventaRPorHora() {
        val e = DecisionEngine.evaluate(Offer(source = "Uber", price = 25.0, pickupKm = 1.0, pickupMin = 0, tripKm = 7.0, tripMin = 0, rating = null), settings)
        assertEquals(0.0, e.perHour, 0.0)
        assertEquals(SemaforoStatus.REGULAR, e.hourStatus)
        assertTrue(e.perKm > 0.0)
    }

    @Test
    fun ofertaComDistanciaETempoNaoMuda() {
        val e = DecisionEngine.evaluate(Offer(source = "Uber", price = 8.0, pickupKm = 1.0, pickupMin = 5, tripKm = 7.0, tripMin = 20, rating = null), settings)
        assertEquals(1.0, e.perKm, 0.001)
        assertEquals(19.2, e.perHour, 0.001)
    }
}
