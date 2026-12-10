package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 08/12 12:07: contraproposta de R$ 13 aceita, a corrida que veio foi outra (R$ 11) e o embarque caiu na de R$ 13. */
class InDriveBidNotTakenTest {
    private val t0 = 1_796_742_429_015L

    private fun card(time: Long, price: Double, pickup: String, acceptedAt: Long? = null) = JSONObject()
        .put("time", time).put("source", "inDrive").put("price", price).put("pickupAddress", pickup)
        .put("entryType", "offer").apply {
            if (acceptedAt != null) put("accepted", true).put("acceptedAt", acceptedAt).put("acceptedVia", "tela")
        }

    /** Histórico do mais novo para o mais antigo, como no Store. */
    private fun history(vararg c: JSONObject) = JSONArray().apply { c.forEach { put(it) } }

    @Test
    fun corridaConfirmadaMarcaAContrapropostaQueNaoVeio() {
        val bid = card(t0, 13.0, "Rua Birauçu-Mirim 27 (Eng. Goulart)", acceptedAt = t0 + 9_000)
        val real = card(t0 + 34_000, 11.0, "Rua Vicente José Cabral 138", acceptedAt = t0 + 47_000)
        val arr = history(real, bid)
        assertEquals(listOf(t0), Store.markBidsNotTakenIn(arr, "inDrive", t0 + 34_000, t0 + 47_000))
        assertFalse(Store.liveAccepted(bid))
        assertTrue(bid.optBoolean("accepted"))  // continua aceita (contraproposta = aceite no valor)
        assertTrue(Store.liveAccepted(real))

        // O embarque vai para a corrida real, nunca para a contraproposta
        val (target, _) = Store.pickTripToStart(arr, "inDrive", t0 + 60_000, strong = false, passenger = null)
        assertEquals(t0 + 34_000, target?.optLong("time"))
    }

    @Test
    fun corridaJaComEmbarqueOuDepoisNaoEMarcada() {
        val started = card(t0, 20.0, "Rua A 1", acceptedAt = t0 + 5_000).put("tripStartedAt", t0 + 60_000)
        val later = card(t0 + 200_000, 15.0, "Rua C 3", acceptedAt = t0 + 300_000)
        val confirmed = card(t0 + 100_000, 18.0, "Rua B 2", acceptedAt = t0 + 120_000)
        val arr = history(later, confirmed, started)
        assertEquals(emptyList<Long>(), Store.markBidsNotTakenIn(arr, "inDrive", t0 + 100_000, t0 + 120_000))
        assertTrue(Store.liveAccepted(started))
        assertTrue(Store.liveAccepted(later))
    }

    @Test
    fun telaCancelarViagemDuranteAViagemEDaMesmaCorrida() {
        val onTrip = card(t0, 18.0, "Rua do Oratório, 645 (Mooca)", acceptedAt = t0 + 5_000)
            .put("tripStartedAt", t0 + 300_000)
        val arr = history(onTrip)
        assertEquals(t0, Store.startedSameIn(arr, "inDrive", "Rua do Oratório, 645 (Mooca, São Paulo - SP)", t0 + 600_000))
        assertEquals(t0, Store.startedSameIn(arr, "inDrive", null, t0 + 600_000))
        // Outra corrida (encadeada) com outro embarque: é aceite novo
        assertNull(Store.startedSameIn(arr, "inDrive", "Avenida Paulista, 1000", t0 + 600_000))
        // Depois do fim, não segura mais
        onTrip.put("tripEndedAt", t0 + 900_000)
        assertNull(Store.startedSameIn(arr, "inDrive", null, t0 + 950_000))
    }
}
