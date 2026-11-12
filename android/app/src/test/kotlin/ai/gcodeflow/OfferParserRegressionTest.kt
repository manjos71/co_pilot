package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Casos reais do diário de 11-12/11/26 (tarjas erradas / sem oferta). */
class OfferParserRegressionTest {

    // 12/11 08:42 — "3 min (814 m) | 17 min (4 km)": 2º trecho era descartado como "duplicado" → R$ 230/h
    @Test
    fun segundoTrechoColadoNaoEhDuplicata() {
        val texts = listOf(
            "Pato. no app", "R$11,50", "R$2,37/km", "R$2,26 Tarifa base dinâ", "* 4,88- +999 corridas", "Perfil Premium",
            "3 min (814 m)", "17 min (4 km)", "incl.", "Rua Cândido Figueiredo, 140, Vila", "Rua Conselheiro", "Saraiva, 207 - Santana",
        )
        val o = OfferParser.parse(texts, "99")
        assertNotNull("deveria ler: ${OfferParser.lastRejectReason}", o)
        assertEquals(3, o!!.pickupMin)
        assertEquals(0.814, o.pickupKm, 0.01)
        assertEquals(17, o.tripMin)
        assertEquals(4.0, o.tripKm, 0.01)
    }

    // 11/11 16:57 — "•3 min (689 m) | INVERNA | 13 min (3,4 km)"
    @Test
    fun cardDa99ComTextoEntreOsTrechos() {
        val texts = listOf(
            "Pato. no app", "R$7,90", "R$1,91/km", "* 4,94- +999 corridas", "CPF e Cartão verif.", "R$1,22 Tarifa base dinâmica incl.",
            "•3 min (689 m)", "INVERNA", "13 min (3,4 km)", "Rua Rubens Alves Tavares, 375,",
        )
        val o = OfferParser.parse(texts, "99")
        assertNotNull("deveria ler: ${OfferParser.lastRejectReason}", o)
        assertEquals(16, o!!.pickupMin + o.tripMin)
    }

    // 12/11 08:34 — navegação de corrida já aceita virou tarja sem oferta
    @Test
    fun navegacaoDa99NaoEhOferta() {
        val texts = listOf(
            "• Rua Anacleto, 65, Vila lsolina Mazzei", "km/h", "M", "A Ir", "5 min 1,5 km", "Chegue antes de 08:44", "A",
            "Preço dinâm", "vigente", "+R$ 6,25", "R$ 14", "Corrida aceita", "+R$ 9", "Página inicial Descubra",
        )
        assertNull(OfferParser.parse(texts, "99"))
    }

    // 12/11 11:16 — minutos mal lidos: 0,22 km em 92 min
    @Test
    fun minutosImplausiveisSaoDescartados() {
        val texts = listOf("Pato. no app", "R$7,80", "R$5,82/km", "* 4,95-363 corridas", "92 min (224 m)", "43 min (1,1 km)", "Rua José")
        assertNull(OfferParser.parse(texts, "99"))
    }

    // Só o embarque visível (card animando): não é a corrida inteira
    @Test
    fun umTrechoSoNaoEhCorridaInteira() {
        val texts = listOf("Pato. no app", "R$7,90", "* 4,94 +999 corridas", "3 min (689 m)", "Rua Rubens Alves Tavares, 375")
        assertNull(OfferParser.parse(texts, "99"))
    }

    // inDrive: pinos pareados por balão, independente da ordem das linhas do OCR
    @Test
    fun pinosInDrivePorBalaoNaoInvertem() {
        val joined = "Denis | R$ 1,8/km ~3,5 km | R$ 10 Preço justo"
        val a = OfferParser.assignInDriveBubbleLegs(listOf(2.0 to 5, 3.5 to 7), joined)
        val b = OfferParser.assignInDriveBubbleLegs(listOf(3.5 to 7, 2.0 to 5), joined)
        assertEquals((3.5 to 7) to (2.0 to 5), a)
        assertEquals(a, b)
    }
}
