package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Ícone do trecho lido como dígito colado ao tempo pelo OCR da 99 ("917 min (6,3 km)" = 17 min). */
class Offer99IconDigitTest {

    // 27/11 15:15 — descartada como "leitura absurda" (917 min); a corrida ficou com R$ 0 no histórico
    @Test
    fun iconeLidoComoDigitoNoTempoDoTrecho() {
        val texts = listOf(
            "IF", "15:15", "Fe e Terrenos do Remanso", "Poto. no app", "RS2100R", "RS305/km", "9Recor", "Corrida aceita",
            "Carregando..", "6Atademand", "sestino", "Buscando", "1493 45 corridas", "3CPFe Cartao verif", "6min (617 m)",
            "Rua Jose Santino da Sivajll6", "JerdimAdrana", "917 min (6,3 km)", "Cemeg Centro de Especialidades",
            "Medicas de Guerulhos", "Avenida", "UDUIIIUUUU", "Campo", "X", "MAT",
        )
        val offer = OfferParser.parse(texts, "99")
        assertNotNull("Oferta deveria ser lida: ${OfferParser.lastRejectReason}", offer)
        assertEquals(21.00, offer!!.price, 0.01)
        assertEquals(0.6, offer.pickupKm, 0.05)
        assertEquals(6, offer.pickupMin)
        assertEquals(6.3, offer.tripKm, 0.05)
        assertEquals(17, offer.tripMin)
    }
}
