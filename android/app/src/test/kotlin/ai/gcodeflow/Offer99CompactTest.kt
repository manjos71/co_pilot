package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Card compacto "Solicitações (1) Nova" da 99 e "RS" no lugar de "R$" (diário de 10-11/11/26). */
class Offer99CompactTest {

    // 11/11 12:10 — descartada como "R$/km absurdo (>12)": embarque tomado como a corrida inteira
    @Test
    fun cardCompactoUsaTrechoComoEmbarqueEKmDoCard() {
        val texts = listOf(
            "doanelMário Covas", "CRAS Morros", "Pon", "*1,1X-1,3X", "MORROS", "Solicitações (1) Nova",
            "R$24.80 ox1,3 R$1,98/km", "o (8 min 1,4 km) Rua Roberto Correa", "Vianna, 124, Morros", "Buscando", "A", "Mais >",
        )
        val offer = OfferParser.parse(texts, "99")
        assertNotNull("Oferta deveria ser lida: ${OfferParser.lastRejectReason}", offer)
        assertEquals(24.80, offer!!.price, 0.01)
        assertEquals(1.4, offer.pickupKm, 0.05)
        assertEquals(8, offer.pickupMin)
        assertEquals(24.80 / 1.98, offer.pickupKm + offer.tripKm, 0.05) // 12,5 km
        assertTrue(offer.tripMinUnknown)

        val e = DecisionEngine.evaluate(offer, Settings())
        assertEquals(1.98, e.perKm, 0.01)
        assertEquals(0.0, e.perHour, 0.0) // R$/hora desconhecido: não é inventado
    }

    // OCR com "1 4 km" sem vírgula
    @Test
    fun cardCompactoComDecimalPerdidoPeloOcr() {
        val texts = listOf("Solicitações (1) Nova", "R$24,80 ox1,3 R$1,98/km", "o (8 min 1 4 km) Rua Roberto Correa", "Buscando")
        val offer = OfferParser.parse(texts, "99")
        assertNotNull(offer)
        assertEquals(1.4, offer!!.pickupKm, 0.05)
    }

    // 11/11 12:23 — antes registrada como 1,2 km / 8 min (tarja mostrou R$ 7,83/km)
    @Test
    fun cardCompactoR940() {
        val texts = listOf("Solicitações (1) Nova", "R$9,40 R$1,88/km", "o (8 min, 1,2 km) Rua Capela", "Buscando")
        val offer = OfferParser.parse(texts, "99")
        assertNotNull(offer)
        assertEquals(9.40 / 1.88, offer!!.pickupKm + offer.tripKm, 0.05) // 5,0 km
        assertEquals(1.88, DecisionEngine.evaluate(offer, Settings()).perKm, 0.01)
    }

    // 10/11 19:34:56 — descartada como "preço não encontrado": OCR leu "R$" como "RS"
    @Test
    fun cifraoLidoComoRSNa99() {
        val texts = listOf(
            "Pgto. no app", "RS7,80", "RS2,65/km", "* 4,95 403 corridas", "Perfil Essencial",
            "5 min (807 m)", "Rua Benedito Caetano da Cruz, 100", "6min (2,1 km)", "Rua Dois, 122, Vila Bremen",
        )
        val offer = OfferParser.parse(texts, "99")
        assertNotNull("Oferta deveria ser lida: ${OfferParser.lastRejectReason}", offer)
        assertEquals(7.80, offer!!.price, 0.01)
    }

    // Card completo (2 trechos) continua no caminho normal
    @Test
    fun cardCompletoNaoEhCompacto() {
        val texts = listOf(
            "Pgto. no app", "R$10,92 *1,1x", "R$2,23/km", "* 4,91 539 corridas",
            "5 min (948 m)", "Padaria Donna", "11 min (3,9 km)", "Hospital Bom Clima",
        )
        val offer = OfferParser.parse(texts, "99")
        assertNotNull(offer)
        assertTrue(!offer!!.tripMinUnknown)
        assertEquals(11, offer.tripMin)
    }
}
