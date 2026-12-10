package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Cards da Uber 4.608 no tablet SM-X133 (Android 16), lidos pelo uiautomator em 04/12 12:30. */
class UberTabletA16CardsTest {
    @Test
    fun comfortExclusivo() {
        val texts = listOf(
            "Comfort", "Exclusivo", "R$ 47,07", "1 h • 17.8 km • Est. de R$2,64/km", "4,88 (73)",
            "+R$ 5,25 incluído", "16 min (5.0 km)", "Rua Conceição Araguaia, Cabuçu, Guarulhos",
            "44 minutos (12.8 km)", "R. Bailão, Jardim Palmares (Zona Norte), São Paulo", "Aceitar",
        )
        val o = OfferParser.parse(texts, "Uber")
        assertNotNull("Oferta deveria ser lida: ${OfferParser.lastRejectReason}", o)
        assertEquals(47.07, o!!.price, 0.01)
        assertEquals(5.0, o.pickupKm, 0.01)
        assertEquals(16.0, o.pickupMin.toDouble(), 0.01)
        assertEquals(12.8, o.tripKm, 0.01)
        assertEquals(44.0, o.tripMin.toDouble(), 0.01)
    }

    @Test
    fun uberXViagemLongaComHoras() {
        val texts = listOf(
            "Novas solicitações", "UberX", "R$ 54,68", "1 h e 14 min • 27.6 km • Est. de R$1,98/km", "4,92 (783)",
            "+R$ 2,00 incluído", "6 min (1.7 km)", "Rua Vicenta Robles, Morros, Guarulhos",
            "1 h e 8 min (25.9 km)", "R. Santo Amaro, 503, Bela Vista, São Paulo", "Viagem longa (mais de 45 min)",
            "Tenho interesse",
        )
        val o = OfferParser.parse(texts, "Uber")
        assertNotNull("Oferta deveria ser lida: ${OfferParser.lastRejectReason}", o)
        assertEquals(54.68, o!!.price, 0.01)
        assertEquals(1.7, o.pickupKm, 0.01)
        assertEquals(6.0, o.pickupMin.toDouble(), 0.01)
        assertEquals(25.9, o.tripKm, 0.01)
        assertEquals(68.0, o.tripMin.toDouble(), 0.01)
    }
}
