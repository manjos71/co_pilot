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

    /** 03/12: falsos positivos da tarja roxa vistos nos prints do celular. */
    @Test fun bairroOuMapaComOMesmoNomeNaoVale() {
        // inDrive: o nome do bairro no mapa ("Chácara Santa Fé e Terrenos do Remanso") não é a Rua Santa Fé
        assertFalse(AddressRule("Rua Santa Fé", city = "Guarulhos").matchesOffer(norm(
            "Chácara Santa Fé e Terrenos do Remanso", "R$13,10", "6 min (662 m)", "Rua Gesulmina Vita Júcio, 244,",
            "Parque Flamengo", "19 min (6,1 km)", "TOP 3 estética automotiva, Rua", "José Campanella, 46 - Macedo")))
        // 99: o bairro "Vila Sao Joao Batista" não é a Rua João Batista
        assertFalse(AddressRule("Rua João Batista", city = "Guarulhos").matchesOffer(norm(
            "7 min (895 m)", "Rua Imbituba, 108, Vila Sao Joao", "Batista", "5 min (2,1 km)", "Conselho Tutelar - Região", "Taboão, Rua Ipaucu, 192")))
        // Bairro depois da vírgula, sem número: não é a rua
        assertFalse(AddressRule("Rua Santa Fé").matchesOffer(norm("Rua Pedro Lopes, 12, Santa Fé, Guarulhos")))
        assertFalse(AddressRule("Rua Santa Fé").matchesOffer(norm("Rua Pedro Lopes, 12 - Jardim Santa Fé")))
    }

    @Test fun valorDaCorridaNaoViraRua() {
        // 99: o valor "R$19,20" não é a Rua 19
        assertFalse(AddressRule("Rua 19", city = "Guarulhos").matchesOffer(norm(
            "R$19,20", "x1,3", "R$2,23/km", "(6 min 1,2 km) Rua Dr. Domingos", "Paschoal Benedito Graciano, 61,",
            "Parque Santo Antonio", "(28 min 7,4 km) Rua Dr. Nelson da", "Veiga, 68 - Portão Principal")))
        assertTrue(AddressRule("Rua 19").matchesOffer(norm("Rua 19, 230 - Jardim Presidente Dutra")))
    }

    @Test fun ruaNaoEAvenida() {
        val rua = AddressRule("Rua da Paz")
        assertFalse(rua.matchesOffer(norm("Avenida da Paz, 100")))
        assertFalse(rua.matchesOffer(norm("Av. da Paz, 100")))
        assertTrue(rua.matchesOffer(norm("Rua da Paz, 100")))
        assertTrue(rua.matchesOffer(norm("R. da Paz, 100")))
        val av = AddressRule("Avenida da Paz")
        assertFalse(av.matchesOffer(norm("Rua da Paz, 100")))
        assertFalse(av.matchesOffer(norm("R. da Paz, 100")))
        assertTrue(av.matchesOffer(norm("Av. da Paz, 100")))
    }

    @Test fun ruaSemOTipoNoComecoDoEnderecoContinuaValendo() {
        assertTrue(AddressRule("Rua João Batista").matchesOffer(norm("João Batista, 120 - Centro")))
        assertTrue(AddressRule("Rua João Batista").matchesOffer(norm("Rua João Batista, 120 - Centro")))
        assertTrue(AddressRule("Rua Santa Fé").matchesOffer(norm("Embarque: Santa Fé, 45")))
    }

    /** Mapa Zona Norte: bairro real Jardim Hebron; a Uber às vezes o chama de Tremembé ou Jaçanã. */
    private val hebron = AddressRule("Rua Ida Berlet", city = "São Paulo", neighborhoods = listOf("Jardim Hebron", "Tremembé", "Jaçanã"))

    @Test fun bairroRealOuFicticioDoMapaVale() {
        assertTrue(hebron.matchesOffer(norm("Rua Ida Berlet, 120 - Jardim Hebron, São Paulo - SP")))
        assertTrue(hebron.matchesOffer(norm("Rua Ida Berlet, Tremembé, São Paulo")))          // nome fictício da Uber
        assertTrue(hebron.matchesOffer(norm("R. Ida Berlet, 120 (Jaçanã, São Paulo - SP)")))  // inDrive
        assertTrue(hebron.matchesOffer(norm("Rua Ida Berlet, 120 - Jd. Hebron")))             // abreviado
        assertTrue(hebron.matchesOffer(norm("Rua Ida Berlet, 120, São Paulo - SP")))          // sem bairro: vale a rua
        assertTrue(hebron.matchesOffer(norm("Rua Ida Berlet, 120 - Bloco 2 - Jardim Hebron")))
        // Bairro no item seguinte do OCR
        assertTrue(hebron.matchesOffer(norm("6 min (1,2 km)", "Rua Ida Berlet, 120,", "Jardim Hebron", "19 min (6,1 km)")))
    }

    @Test fun mesmaRuaEmOutroBairroEhCoincidencia() {
        assertFalse(hebron.matchesOffer(norm("Rua Ida Berlet, 120 - Vila Mariana, São Paulo - SP")))
        assertFalse(hebron.matchesOffer(norm("6 min (1,2 km)", "Rua Ida Berlet, 120,", "Parque Novo Mundo", "19 min (6,1 km)")))
    }

    @Test fun mapaSemBairrosNaoConfereBairro() {
        assertTrue(AddressRule("Rua Ida Berlet").matchesOffer(norm("Rua Ida Berlet, 120 - Vila Mariana")))
    }
}
