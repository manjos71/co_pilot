package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Balões do mapa do inDrive: pareamento por posição e escolha do embarque (prints reais de 12/11/26). */
class InDriveBubblePairingTest {
    private fun w(t: String, l: Int, top: Int, r: Int, b: Int) = OfferParser.OcrWord(t, l, top, r, b)

    @Test
    fun baloesLadoALadoLidosNaMesmaLinhaNaoTrocamMinutos() {
        // "2 min 8 min" e "483 m 2,9 km" vieram cada um numa linha só do OCR
        val lines = listOf(
            listOf(w("2", 188, 108, 205, 136), w("min", 212, 108, 270, 136), w("8", 346, 108, 362, 136), w("min", 370, 108, 428, 136)),
            listOf(w("483", 182, 160, 236, 188), w("m", 244, 160, 276, 188), w("2,9", 338, 160, 384, 188), w("km", 390, 160, 438, 188)),
            listOf(w("R$", 88, 298, 130, 328), w("2,9/km", 136, 298, 244, 328), w("~2,9", 262, 298, 336, 328), w("km", 344, 298, 400, 328)),
            listOf(w("2", 12, 440, 24, 458), w("min.", 28, 440, 72, 458)),
        )
        val legs = OfferParser.pairInDriveBubbles(lines)
        assertEquals(listOf(0.483 to 2, 2.9 to 8), legs.map { it.km to it.min })
        val card = OfferParser.inDriveCardPickupKmFromOcr("R$ 2,9/km ~2,9 km | R$ 10 Preço justo")
        assertEquals(2.9, card!!, 0.001)
        // Embarque = balão de 2,9 km / 8 min (o do "~2,9 km"), viagem = 483 m / 2 min
        assertEquals((2.9 to 8) to (0.483 to 2), OfferParser.assignInDriveLegs(legs.map { it.km to it.min }, listOf(null, null), card))
    }

    @Test
    fun embarqueEmMetrosNaoViraViagem() {
        // "88 min / 43,0 km" (viagem) e "3 min / 821 m" (embarque); card "R$ 2,1/km ~821 m"
        val lines = listOf(
            listOf(w("88", 150, 145, 190, 175), w("min", 198, 145, 256, 175)),
            listOf(w("43,0", 140, 197, 210, 227), w("km", 218, 197, 266, 227)),
            listOf(w("3", 388, 172, 404, 202), w("min", 412, 172, 470, 202)),
            listOf(w("821", 386, 224, 440, 254), w("m", 448, 224, 472, 254)),
        )
        val legs = OfferParser.pairInDriveBubbles(lines).map { it.km to it.min }
        assertEquals(listOf(43.0 to 88, 0.821 to 3), legs)
        val card = OfferParser.inDriveCardPickupKmFromOcr("R$ 2,1/km ~821 m | R$ 90 Preço justo | Rua Vênus | PIX")
        assertEquals(0.821, card!!, 0.001)
        assertEquals((0.821 to 3) to (43.0 to 88), OfferParser.assignInDriveLegs(legs, listOf('L', 'B'), card))
        // Sem o card, vale a cor: azul = embarque
        assertEquals((0.821 to 3) to (43.0 to 88), OfferParser.assignInDriveLegs(legs, listOf('L', 'B'), null))
        assertEquals((0.821 to 3) to (43.0 to 88), OfferParser.assignInDriveLegs(legs, listOf('L', null), null))
        // Sem card e sem cor: não chuta
        assertNull(OfferParser.assignInDriveLegs(legs, listOf(null, null), null))
    }

    @Test
    fun viagemLongaComHoras() {
        val lines = listOf(
            listOf(w("1", 100, 100, 112, 130), w("h", 118, 100, 132, 130), w("5", 140, 100, 152, 130), w("min", 158, 100, 210, 130)),
            listOf(w("62,4", 105, 150, 170, 180), w("km", 176, 150, 220, 180)),
        )
        assertEquals(listOf(62.4 to 65), OfferParser.pairInDriveBubbles(lines).map { it.km to it.min })
    }
}
