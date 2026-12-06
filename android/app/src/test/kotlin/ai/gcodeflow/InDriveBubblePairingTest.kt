package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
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

    @Test
    fun enderecosDoCardPelaPosicao() {
        // Card real (630 px de largura): passageiro à esquerda, endereços à direita, parada no meio
        val lines = listOf(
            listOf(w("Pauli", 250, 150, 330, 180)),
            listOf(w("R$", 88, 298, 130, 328), w("2,1/km", 136, 298, 244, 328), w("~821", 262, 298, 336, 328), w("m", 344, 298, 372, 328)),
            listOf(w("R$", 88, 365, 150, 410), w("90", 160, 365, 236, 410), w("Preço", 284, 370, 380, 405), w("justo", 388, 370, 490, 405)),
            listOf(w("7", 12, 440, 24, 458), w("min.", 28, 440, 72, 458), w("Rua", 122, 446, 190, 480), w("Manuel", 198, 446, 320, 480), w("Gadelho", 328, 446, 462, 480), w("36", 470, 446, 518, 480)),
            listOf(w("(Penha", 122, 492, 234, 526), w("de", 242, 492, 284, 526), w("França)", 292, 492, 420, 526)),
            listOf(w("Avenida", 122, 562, 252, 596), w("Piedade", 260, 562, 392, 596)),
            listOf(w("Osasco", 122, 654, 240, 688), w("-", 248, 654, 262, 688), w("SP)", 270, 654, 334, 688)),
            listOf(w("García", 122, 608, 232, 642), w("Arcos,", 240, 608, 346, 642), w("9", 354, 608, 372, 642)),
            listOf(w("Rua", 122, 724, 190, 758), w("Vênus,", 198, 724, 310, 758), w("137", 318, 724, 372, 758)),
            listOf(w("PIX", 96, 832, 146, 858)),
            listOf(w("Aceitar", 136, 960, 280, 1004), w("por", 290, 960, 360, 1004), w("R$", 370, 960, 420, 1004), w("90", 430, 960, 498, 1004)),
            listOf(w("Ofereça", 150, 1064, 290, 1098), w("sua", 300, 1064, 360, 1098), w("tarifa", 370, 1064, 484, 1098)),
        )
        assertEquals(
            listOf("Rua Manuel Gadelho 36 (Penha de França)", "Avenida Piedade García Arcos, 9 Osasco - SP)", "Rua Vênus, 137"),
            OfferParser.extractInDriveAddressesByGeometry(lines, 630),
        )
    }

    @Test
    fun cardComVirgulaPerdida() {
        // "~73 km" no lugar de "~7,3 km": ainda decide o embarque pelo card
        assertEquals((7.3 to 18) to (59.4 to 81), OfferParser.assignInDriveLegs(listOf(59.4 to 81, 7.3 to 18), listOf(null, null), 73.0))
    }

    @Test
    fun kmGrudadoNoMapaEMinComLetraSobrando() {
        // 14/11 19:58: "8 min ps Cam +" | "21 min" | "7,8 kmSẽ 2,6 km" (card ~2,6 km) — antes não lia a viagem
        val lines = listOf(
            listOf(w("21", 160, 100, 196, 130), w("min", 202, 100, 262, 130)),
            listOf(w("8", 352, 100, 368, 130), w("min", 374, 100, 432, 130), w("ps", 440, 100, 470, 130), w("Cam", 478, 100, 540, 130), w("+", 548, 100, 560, 130)),
            listOf(w("7,8", 152, 152, 200, 182), w("kmSẽ", 206, 152, 290, 182), w("2,6", 344, 152, 390, 182), w("km", 396, 152, 440, 182)),
            listOf(w("R$", 88, 298, 130, 328), w("1,6/km", 136, 298, 244, 328), w("~2,6", 262, 298, 336, 328), w("km", 344, 298, 400, 328)),
        )
        val legs = OfferParser.pairInDriveBubbles(lines).map { it.km to it.min }
        assertEquals(listOf(7.8 to 21, 2.6 to 8), legs)
        assertEquals((2.6 to 8) to (7.8 to 21), OfferParser.assignInDriveLegs(legs, listOf(null, null), 2.6))
        // "21 mine" (19:50)
        val l2 = listOf(
            listOf(w("21", 160, 100, 196, 130), w("mine", 202, 100, 270, 130)),
            listOf(w("9,3", 152, 152, 200, 182), w("km", 206, 152, 250, 182)),
        )
        assertEquals(listOf(9.3 to 21), OfferParser.pairInDriveBubbles(l2).map { it.km to it.min })
    }

    @Test
    fun regraDaCorAzulEmbarqueLimaoViagem() {
        // OCR misturou os balões numa linha só: "21 min 8 min" / "7,8 kmSẽ 2,6 km"; a cor decide
        val lines = listOf(
            listOf(w("21", 160, 100, 196, 130), w("min", 202, 100, 262, 130), w("8", 352, 100, 368, 130), w("min", 374, 100, 432, 130)),
            listOf(w("7,8", 152, 152, 200, 182), w("kmSẽ", 206, 152, 290, 182), w("2,6", 344, 152, 390, 182), w("km", 396, 152, 440, 182)),
            listOf(w("2", 12, 440, 24, 458), w("min.", 28, 440, 72, 458)), // espera do passageiro, fundo do card
        )
        val tokens = OfferParser.inDriveLegTokens(lines)
        assertEquals(listOf('T' to 21.0, 'T' to 8.0, 'T' to 2.0, 'D' to 7.8, 'D' to 2.6), tokens.map { it.kind to it.value }.sortedBy { if (it.first == 'T') 0 else 1 })
        val colors = tokens.map { tk -> when {
            tk.kind == 'T' && tk.value == 21.0 -> 'L'
            tk.kind == 'T' && tk.value == 8.0 -> 'B'
            tk.kind == 'D' && tk.value == 7.8 -> 'L'
            tk.kind == 'D' && tk.value == 2.6 -> 'B'
            else -> null
        } }
        assertEquals((2.6 to 8) to (7.8 to 21), OfferParser.assignInDriveLegsByColor(tokens, colors))
        // Faltou a cor de um dos números: não decide pela cor (cai nas outras regras)
        assertNull(OfferParser.assignInDriveLegsByColor(tokens, colors.map { if (it == 'L') null else it }))
    }

    @Test
    fun noventaENoveEnderecosPelaPosicao() {
        // 17/11 05:55: OCR misturou "VILA GALVAO" (mapa) e a linha do trecho como endereços
        val lines = listOf(
            w("VILA GALVAO", 300, 120, 480, 150),
            w("R$17,60 1,8x", 40, 900, 300, 960),
            w("•6 min (1,1 km)", 40, 1100, 330, 1140),
            w("Rua Conceição do Rio Verde, 267, Vila Sitio dos Morros", 70, 1150, 1000, 1190),
            w("11 min (5,2 km)", 40, 1230, 330, 1270),
            w("Assaí Atacadista - Bosque Maia, Avenida Salgado Filho, 1301", 70, 1280, 1010, 1320),
            w("CUMBICA", 700, 1300, 820, 1330),
        )
        assertEquals(
            "Rua Conceição do Rio Verde, 267, Vila Sitio dos Morros" to "Assaí Atacadista - Bosque Maia, Avenida Salgado Filho, 1301",
            OfferParser.extract99AddressesByGeometry(lines),
        )
    }

    @Test
    fun avenidaNaoPerdeOA() {
        assertEquals("Avenida José Maria Fernandes, Vila Maria", OfferParser.cleanAddress("Avenida José Maria Fernandes, Vila Maria"))
        assertEquals("Rua Platina, 43", OfferParser.cleanAddress("B Rua Platina, 43"))
        assertEquals("Avenida Francisco Matarazzo, 1705", OfferParser.cleanAddress("A Avenida Francisco Matarazzo, 1705"))
        assertEquals("Rua Cláudio Agostinho, 24, Macedo, Guarulhos", OfferParser.cleanAddress("Rua Cláudio Agostinho, 24, Macedo, Guarulhos, 15 minutos do destino"))
        assertFalse(OfferParser.isLikelyAddress("+R$ 10,50 incluído"))
        assertFalse(OfferParser.isLikelyAddress("o Recompensa combinada: R$3,18 na 2ª corrida"))
    }
}
