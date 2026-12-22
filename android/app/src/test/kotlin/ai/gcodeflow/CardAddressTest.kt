package ai.gcodeflow

import ai.gcodeflow.CardAddress.Kind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regra do endereço pedida em 21/12: tipo de logradouro + nome + número, ou o nome de um lugar; senão "Endereço não lido". */
class CardAddressTest {
    private fun k(s: String?, source: String = "99") = CardAddress.classify(source, s)

    @Test fun ruaNomeENumeroValem() {
        for (a in listOf("Rua Dourado, 236, Vila Operária", "Avenida Brasil, 1500", "Alameda Santos, 45, Cerqueira César, São Paulo - SP",
            "R. Augusta, 100 - Consolação", "Estrada das Furnas, 350, Jardim Bananal", "Travessa do Sol, 12A", "Avenida Sapopemba, s/n",
            "Rodovia Presidente Dutra, km 225")) assertEquals(a, Kind.NUMBERED, k(a))
        assertEquals(Kind.NUMBERED, k("Rua Açucena 951 (Jardim das Flores)", "inDrive"))
    }

    @Test fun nomeDeLugarVale() {
        for (a in listOf("Shopping Aricanduva, Av. Aricanduva", "EE Pedro Roberto Vaghi", "Academia Marra Fit", "UPA Taboão",
            "Praça Oito de Dezembro, Jardim São Geraldo", "Condomínio Maria Eugênia, Rua José")) assertEquals(a, Kind.PLACE, k(a))
    }

    @Test fun ruaSemNumeroNaoEAMesmaCoisaQueNaoLido() {
        assertEquals(Kind.STREET_ONLY, k("Rua das Oliveiras, Vila Rio de Janeiro", "Uber"))
    }

    @Test fun pedacoDeTelaNaoEEndereco() {
        for (a in listOf("iusto", "30 o Preço justo", "do serviço 19%", "94,93 • 201 corridePerfil Essencial", "Av. Ma 4", "Jussa", "", "null"))
            assertEquals(a, Kind.INVALID, k(a, "inDrive"))
        // Só o bairro e a cidade, ou o nome sem o tipo de logradouro
        assertEquals(Kind.INVALID, k("Itapegica, Guarulhos", "Uber"))
        assertEquals(Kind.INVALID, k("Improta, 817, Vila Maria"))
        val r = CardAddress.forCard("99", "Improta, 817, Vila Maria")
        assertNull(r.text)
        assertEquals("Improta, 817, Vila Maria", r.rejected)
    }

    @Test fun virgulasDaQuebraDeLinhaSaem() {
        fun t(s: String) = CardAddress.tidy(s)
        assertEquals("Shopping Aricanduva, Av. Aricanduva, 5555 - Aricanduva", t("Shopping Aricanduva, Av., Aricanduva, 5555 - Aricanduva"))
        assertEquals("Avenida Benjamin Harris Hunicutt, 1750, Jardim Adriana", t("Avenida Benjamin Harris, Hunicutt, 1750, Jardim Adriana"))
        assertEquals("Rua Teresa Caseiro, 126, Jardim Ema", t("Rua Teresa Caseiro, 126, Jardim, Ema"))
        assertEquals("Rua Dourado, 236", t("Rua Dourado, 236 Rua Dourado, 236"))
        assertEquals("Rua Granito, 337, Vila União", t("Rua Granito, 337., Vila União"))
        assertEquals("Rua Anton Philips, 375", t("-ir SAN Rua Anton Philips, 375, ."))
        assertEquals("Rua Júlio Parigot, 823, Vila Antonieta", t("Rua Júlio Parigot, 823, Vila, Antonieta, O 1 parada(s)"))
        // Nome do lugar com número, ou sigla curta, não é ruído
        assertEquals("Mix 82, Rua dos Arcos, 84, Vila Medeiros", t("Mix 82, Rua dos Arcos, 84, Vila, Medeiros"))
        assertEquals("EE Pedro Vaghi, Rua Falcão Dourado, 77", t("EE Pedro Vaghi, Rua Falcão Dourado, 77"))
        // Endereço certo fica igual
        assertEquals("Rua Dourado, 236, Vila Operária, Guarulhos - SP", t("Rua Dourado, 236, Vila Operária, Guarulhos - SP"))
    }

    @Test fun topoDaNavegacaoSoAceitaOEnderecoCompleto() {
        fun n(s: String) = CardAddress.navHeader(s)
        assertEquals("Rua Pais de Linhares, 135", n("Rua Pais de Linhares, 135, Jardim"))
        assertEquals("Rua Dourado, 236", n("ORua Dourado, 236 Rua Dourado, 236"))
        assertEquals("Rua Granito, 337, Vila União", n("Rua Granito, 337. Vila União"))
        // Nomes que o mapa escreve nas ruas, os que trocaram os endereços de 21/12
        for (a in listOf("R. São Manoel 3", "AV. Aricandtva 9", "R. Neomuceno 0", "R. Adolfo Noromai 3 100", "R. Lud9 9", "R. Benedicta de Almeida Fraco 7",
            "R. Lúcia T, 5:!100", "RUd grano, 337", "Av. Aricanduva", "UPA paraiso Guarulhos, Avenida")) assertNull(a, n(a))
    }

    @Test fun numeroComZeroNaFrente() {
        // Corrida das 14:21 de 21/12: a oferta e o topo da navegação, como o OCR devolveu
        val offer = "EPG Pedrinho e Narizinho, Rua, Águas Vermelhas, 03 - Jardim .."
        assertEquals("EPG Pedrinho e Narizinho, Rua Águas Vermelhas, 03 - Jardim ..", CardAddress.tidy(offer))
        assertEquals(CardAddress.Kind.NUMBERED, CardAddress.classify("99", offer))
        assertEquals("Rua Águas Vermelhas, 03, Jardim Bela Vista", CardAddress.navHeader("Rua Águas, Vermelhas, 03 -Jardim Bela Vista"))
        assertTrue(CardAddress.sameAddress("99", "Rua Águas Vermelhas, 03", "Rua Águas Vermelhas, 3, Jardim Bela Vista"))
        assertFalse(CardAddress.sameAddress("99", "Rua Águas Vermelhas, 03", "Rua Águas Vermelhas, 40"))
        // Hora e zero sozinho continuam não sendo número de casa
        for (a in listOf("Rua X da Silva, 08:32", "Rua X da Silva, 0", "Rua X da Silva, 000")) assertNull(a, CardAddress.street("99", a)?.number)
    }

    @Test fun mesmaRuaComLetraTrocadaENumeroCortado() {
        fun same(a: String, b: String) = CardAddress.sameAddress("99", a, b)
        assertTrue(same("Rua Júlio Parigot, 823, Vila Antonieta", "Rua Júlio Pariaot, 823"))
        assertTrue(same("Rua Dourado, 236, Vila Operária", "Rua Dourado, 23"))
        assertTrue(same("Avenida Benjamin Harris Hunnicutt, 1111", "Avenida Benjamin Harris Hunicutt, 1111"))
        assertFalse(same("Rua Dourado, 236", "Rua Falcão Dourado, 77"))
        assertFalse(same("Rua Mar de Rosas, 76", "Rua Mar de Rosas, 90"))
        assertFalse(same("Rua Jonas Ranter, 129", "Rua Rochedo de Minas, 343"))
    }

    @Test fun textoMaisCompletoSoQuandoAcrescenta() {
        fun more(a: String, b: String, onScreen: Boolean = false) = CardAddress.moreComplete("99", a, b, onScreen)
        assertTrue(more("Rua Dourado, 23", "Rua Dourado, 236"))
        assertFalse(more("Rua Dourado, 236", "Rua Dourado, 23"))
        assertTrue(more("Rua X da Silva, 10, Vila União", "Rua X da Silva, 10, Vila União, Guarulhos - SP"))
        // No topo da navegação entram pedaços do mapa: só vale se o bairro do card estava cortado
        assertFalse(more("Rua Teresa Caseiro, 126, Jardim Ema", "Rua Teresa Caseiro, 126, Jardim Ema ndré z", onScreen = true))
        assertTrue(more("Rua Mar de Rosas, 76, Conjunto", "Rua Mar de Rosas, 76, Conjunto Promorar Sapopemba", onScreen = true))
    }

    @Test fun enderecoDaCoordenada() {
        assertEquals("Avenida Paulista, 1578, Bela Vista, São Paulo - SP",
            CardAddress.fromGeocoder("Av. Paulista", "1578", "Bela Vista", "São Paulo", "São Paulo", "Av. Paulista, 1578 - Bela Vista, São Paulo - SP, 01310-200, Brasil"))
        assertEquals("Rua X da Paz, 45, Centro, Guarulhos - SP",
            CardAddress.fromGeocoder(null, null, null, null, null, "R. X da Paz, 45 - Centro, Guarulhos - SP, 07000-000, Brasil"))
        // Sem número não preenche
        assertNull(CardAddress.fromGeocoder("Rodovia Ayrton Senna", null, null, "Guarulhos", "SP", "Rod. Ayrton Senna, Guarulhos - SP, Brasil"))
        // Como o Android 16 devolveu no emulador (21/12): sem "locality", a cidade vem em "subAdminArea" (NavPoints usa a que vier)
        assertEquals("Rua Plínio Figueiredo, 31, Bela Vista, São Paulo - SP",
            CardAddress.fromGeocoder("Rua Plínio Figueiredo", "31", "Bela Vista", "São Paulo", "São Paulo",
                "R. Plínio Figueiredo, 31 - Bela Vista, São Paulo - SP, 01308-080, Brasil"))
    }

    @Test fun noCardALeituraRecusadaFicaAParte() {
        val o = JSONObject().put("source", "99")
        CardAddress.put(o, "pickupAddress", "99", "94,93 • 201 corridePerfil Essencial")
        assertTrue(o.isNull("pickupAddress"))
        assertEquals("94,93 • 201 corridePerfil Essencial", o.getString("pickupAddressRaw"))
        assertTrue(CardAddress.isReading(o, "pickupAddress", "94,93 • 201 corridePerfil Essencial"))
        assertFalse(CardAddress.isReading(o, "pickupAddress", "Rua Dourado, 236"))
        CardAddress.put(o, "pickupAddress", "99", "Rua Teresa Caseiro, 126, Jardim, Ema")
        assertEquals("Rua Teresa Caseiro, 126, Jardim Ema", o.getString("pickupAddress"))
        assertFalse(o.has("pickupAddressRaw"))
        assertTrue(CardAddress.isReading(o, "pickupAddress", "Rua Teresa Caseiro, 126, Jardim, Ema"))
        // O que o motorista escreve entra como está e fica protegido
        CardAddress.putTyped(o, "pickupAddress", "Casa da Dona Rita")
        assertEquals("Casa da Dona Rita", o.getString("pickupAddress"))
        assertTrue(CardAddress.isProtected(o, "pickupAddress"))
        CardAddress.putTyped(o, "pickupAddress", null)
        assertFalse(CardAddress.isProtected(o, "pickupAddress"))
    }
}
