package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Card "Negocia" da 99 (10/11/26): mostra oferta mínima e valor ideal como no inDrive. */
class Offer99NegociaTest {
    private val card = listOf(
        "Corrida longa", "Negocia • Dinheiro", "R$38,55", "4,90 • +999 corridas • Perfil Premium",
        "3min (662m)", "BLOCO D, SHCS SQS 316 BL D", "48min (50,2km)",
        "Hospital Regional de Planaltina, Avenida", "St. Hospitalar QD 1 - Planaltina, Brasília",
        "Aceitar por 38,55", "40,48", "42,41", "44,33",
    )

    @Test
    fun cardNegociaDa99TemOfertaMinimaEValorIdeal() {
        val offer = OfferParser.parse(card, "99")
        assertNotNull("Oferta deveria ser lida", offer)
        assertEquals(38.55, offer!!.price, 0.01)
        assertEquals(0.662, offer.pickupKm, 0.01)
        assertEquals(3, offer.pickupMin)
        assertEquals(50.2, offer.tripKm, 0.05)
        assertEquals(48, offer.tripMin)
        assertTrue(DecisionEngine.isNegotiable(offer))

        val e = DecisionEngine.evaluate(offer, Settings())
        assertNotNull(e.inDriveMinOffer)
        assertNotNull(e.inDriveIdealOffer)
        // 51 min de corrida: mínima = R$/h ruim × 0,85h; ideal = R$/h bom × 0,85h
        assertEquals(43.0 * 51 / 60.0, e.inDriveMinOffer!!, 0.01)
        assertEquals(48.0 * 51 / 60.0, e.inDriveIdealOffer!!, 0.01)
    }

    @Test
    fun cardComumDa99NaoTemContraoferta() {
        val comum = card.filterNot { it.startsWith("Negocia") }
        val offer = OfferParser.parse(comum, "99")
        assertNotNull(offer)
        val e = DecisionEngine.evaluate(offer!!, Settings())
        assertNull(e.inDriveMinOffer)
    }
}
