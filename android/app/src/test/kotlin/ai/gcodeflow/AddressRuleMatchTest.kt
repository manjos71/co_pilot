package ai.gcodeflow

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressRuleMatchTest {
    private fun norm(vararg l: String) = l.map { DecisionEngine.normalizeForSearch(it) }
    private val taboao = AddressRule("Rua Leovergília Rodrigues da Conceição", city = "Guarulhos")

    /** inDrive no tablet, 01/12 12:51: o OCR quebrou o endereço em duas linhas e a tarja roxa não subiu. */
    private val ofertaInDrive = norm(
        "Google", "Juan", "6 min.", "Pedido de viagem", "10 min", "2,9 km", "R$ 14,50 Preço justo",
        "Instituto Embelleze Guarulhos", "Praça 8 Taboão (Praça Oito de", "Dezembro - Jardim Santa", "Vicencia, Guarulhos - Estado",
        "de São Paulo)", "Rua Leovergília Rodrigues da", "Conceição, 331 (Jardim Santa", "Lidia, Guarulhos - Estado de",
        "São Paulo)", "Aceitar por R$ 14,50",
    )

    @Test fun enderecoQuebradoEmDuasLinhas() = assertTrue(taboao.matchesOffer(ofertaInDrive))

    @Test fun numeroDoEnderecoQuebradoVale() {
        assertTrue(AddressRule("Rua Leovergília Rodrigues da Conceição", operator = ">", number = 300).matchesOffer(ofertaInDrive))
        assertFalse(AddressRule("Rua Leovergília Rodrigues da Conceição", operator = "<", number = 300).matchesOffer(ofertaInDrive))
    }

    @Test fun letraTrocadaEAbreviacao() {
        assertTrue(taboao.matchesOffer(norm("Rua Leovirgília Rodrigues da Conceição, 331")))
        assertTrue(taboao.matchesOffer(norm("R. Leovergília Rodrigues da Conceição, 12 - Jardim Santa Lídia")))
        assertTrue(taboao.matchesOffer(norm("Leovergília Rodrigues da Conceição, 12")))
        assertTrue(AddressRule("Avenida Benjamin Harris Hunicutt").matchesOffer(norm("Av. Benjamin Harris Hunnicutt, 1200")))
    }

    @Test fun naoConfundeRuasParecidas() {
        assertFalse(AddressRule("Rua Davi").matchesOffer(norm("Rua Dava, 10")))
        assertFalse(AddressRule("Rua A").matchesOffer(norm("Rua Anhumas, 10")))
        assertFalse(taboao.matchesOffer(norm("Rua Rodrigues da Conceição, 10")))
    }

    @Test fun cidadeSoReprovaQuandoAOfertaCitaOutra() {
        assertTrue(taboao.matchesOffer(norm("Rua Leovergília Rodrigues da Conceição, 331")))
        assertFalse(taboao.matchesOffer(norm("Rua Leovergília Rodrigues da Conceição, 331 - Centro, São Paulo - SP")))
        assertTrue(taboao.matchesOffer(norm("Rua Leovergília Rodrigues da Conceição, 331 - Jd Santa Lídia, Guarulhos - SP")))
    }

    @Test fun regraExataContinuaEstrita() =
        assertFalse(AddressRule("Rua Leovergília Rodrigues da Conceição", matchType = "exact").matchesOffer(norm("Rua Leovirgília Rodrigues da Conceição, 5")))
}
