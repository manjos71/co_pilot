package ai.gcodeflow

import org.junit.Assert.assertNull
import org.junit.Test

class OfferParserSanityTest {
    // 10/11/26 08:59 — tela de histórico do próprio Amigão lida por OCR como oferta da 99 (130 km / 3000 min)
    @Test
    fun telaDoProprioAppNaoViraOferta99() {
        val texts = listOf(
            "08:59 ter., 10 de nov. A 99 •", "Pesquisar", "Preço dinâmico", "no São Paulo!",
            "Você pode ganhar mais e solicitar", "HISTÓRIco", "- Todas 2)Boas a Atençao2 Ruins", "rdi pera",
            "R$ 30.00 inDrive) an:1n", ". R$ 2.00 s/ra R$ 50h", "130 km- 3000 min", "0,9 km 10 min", "R$ 14,00",
        )
        assertNull(OfferParser.parse(texts, "99"))
    }
}
