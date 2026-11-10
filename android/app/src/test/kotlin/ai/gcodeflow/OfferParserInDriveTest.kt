package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Leituras reais de OCR do inDrive (tablet em tela dividida, 10/11/26). */
class OfferParserInDriveTest {

    // 05:09:09 — corrida R$ 10, pinos "5 min / 2,0 km" e "7 min / 3,5 km", sem o botão "Aceitar por" no OCR.
    // O card mostra "R$ 1,8/km ~3,5 km": ~3,5 km é a distância até o embarque.
    private val ocrDenis = listOf(
        "Google", "Denis", "(100\\", "5 min.", "478", "5 min", "2,0 km", "7 min", "R$ 1,8/km ~3,5 km", "3,5 km",
        "R$ 10 o Preço justo", "•Santos", "Avenida Brigadeiro Faria", "Lima 964 (Jardim Cocaia)", "SP)", "PIX",
        "Rua Haroldo Lôbo, 125,", "(Jardim Pinhal, Guarulhos -",
    )

    @Test
    fun ocrSemBotaoAceitarPor_comSelecaoConfirmada_leOferta() {
        val offer = OfferParser.parse(ocrDenis, "inDrive", inDriveSelectionConfirmed = true)
        assertNotNull("Oferta deveria ser lida", offer)
        assertEquals(10.0, offer!!.price, 0.01)
        assertEquals(5.5, offer.pickupKm + offer.tripKm, 0.05)
        assertEquals(12, offer.pickupMin + offer.tripMin)
        // Embarque = pino cuja distância bate com o "~3,5 km" do card
        assertEquals(3.5, offer.pickupKm, 0.05)
        assertEquals(7, offer.pickupMin)
        assertEquals(2.0, offer.tripKm, 0.05)
        assertEquals(5, offer.tripMin)
    }

    @Test
    fun iconeDeRadioLidoComoZero_naoContaminaPreco() {
        val texts = ocrDenis.map { if (it.startsWith("R$ 10 o")) "R$ 10 0 Preço justo" else it }
        val offer = OfferParser.parse(texts, "inDrive", inDriveSelectionConfirmed = true)
        assertNotNull(offer)
        assertEquals(10.0, offer!!.price, 0.01)
    }

    @Test
    fun semSelecaoConfirmada_eSemAceitarPor_continuaIgnorandoListaGeral() {
        assertNull(OfferParser.parse(ocrDenis, "inDrive"))
    }

    @Test
    fun comBotaoAceitarPor_funcionaComoAntes() {
        val texts = ocrDenis + "Aceitar por R$ 10"
        val offer = OfferParser.parse(texts, "inDrive")
        assertNotNull(offer)
        assertEquals(10.0, offer!!.price, 0.01)
    }

    @Test
    fun cifraoLidoComoRS_leOPreco() {
        val texts = ocrDenis.map { if (it.startsWith("R$ 10 o")) "RS 10 o Preço justo" else it }
        val offer = OfferParser.parse(texts, "inDrive", inDriveSelectionConfirmed = true)
        assertNotNull(offer)
        assertEquals(10.0, offer!!.price, 0.01)
    }

    // 05:15:55 — cronômetro de espera "(189) | 11 min." lido como "(100\ | 11 min." (nota perdida)
    @Test
    fun cronometroDeEsperaDegradado_naoEntraComoTempoDeTrecho() {
        val texts = listOf(
            "Google", "Denis", "(100\\", "11 min.", "Pedido de viagem", "478", "5 min", "2,0 km", "101", "PIX",
            "R$ 1,8/km ~3,5 km", "SP)", "7 min", "R$ 10 o Preço justo", "3,5 km",
        )
        val offer = OfferParser.parse(texts, "inDrive", inDriveSelectionConfirmed = true)
        assertNotNull(offer)
        assertEquals(10.0, offer!!.price, 0.01)
        assertEquals(12, offer.pickupMin + offer.tripMin)
        assertEquals(3.5, offer.pickupKm, 0.05)
        assertEquals(7, offer.pickupMin)
        assertEquals(2.0, offer.tripKm, 0.05)
        assertEquals(5, offer.tripMin)
    }
}
