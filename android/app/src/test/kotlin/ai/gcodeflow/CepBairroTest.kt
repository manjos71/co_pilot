package ai.gcodeflow

import ai.gcodeflow.CepBairro.Entry
import ai.gcodeflow.CepBairro.Query
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bairro dos Correios (base de CEP) para o endereço da oferta. Respostas reais do ViaCEP de 09/12. */
class CepBairroTest {

    @Test fun leEnderecosDasTresPlataformas() {
        assertEquals(Query("Avenida Emilio Ribas", 2051, "Guarulhos"), CepBairro.parse("Av. Emilio Ribas, 2.051, Jd Tranquilidade, Guarulhos"))
        assertEquals(Query("Avenida Silvestre Pires de Freitas", null, "Guarulhos"),
            CepBairro.parse("Avenida Silvestre Pires de Freitas, Taboão, Guarulhos"))
        assertEquals(Query("Rua Ibitiba", 355, "Guarulhos"), CepBairro.parse("Rua Ibitiba, 355, Lavras, Guarulhos"))
        assertEquals(Query("Rua Endres", null, "Guarulhos"), CepBairro.parse("R. Endres, Vila Endres, Guarulhos"))
        assertEquals(Query("Avenida Presidente Humberto De Alencar Castelo Branco", null, "Guarulhos"),
            CepBairro.parse("Av. Pres. Humberto De Alencar Castelo Branco, Vila Augusta, Guarulhos"))
        // 99 (OCR): sem cidade, nome quebrado em vírgulas, loja antes
        assertEquals(Query("Avenida Manoel Isidoro Martins", 693, null), CepBairro.parse("Avenida Manoel Isidoro Martins, 693, Cidade Martins"))
        assertEquals(Query("Avenida Brigadeiro Faria Lima", 1361, null),
            CepBairro.parse("UBS Jovaia, Avenida Brigadeiro, Faria Lima, 1361 - Jardim Cocaia"))
        // inDrive
        assertEquals(Query("Rua Jaboticabeira", 168, "Guarulhos"), CepBairro.parse("Rua Jaboticabeira, 168 (Vila Sirena, Guarulhos- SP)"))
        assertEquals(Query("Avenida Jovita", 100, null), CepBairro.parse("Avenida Jovita 100 (Vila Rio de Janeiro)"))
        // "Avenida São Paulo" é rua, não a cidade
        assertEquals(Query("Avenida São Paulo", 379, null), CepBairro.parse("Avenida São Paulo 379 (Vila Itapegica)"))
        // Sem rua: loja/lugar, trecho de OCR
        assertNull(CepBairro.parse("Só Marcas Outlet Guarulhos, Porto da Igreja, Guarulhos"))
        assertNull(CepBairro.parse("de cartão"))
    }

    @Test fun faixaDeNumeracao() {
        assertEquals(true, CepBairro.complementMatches("até 1085/1086", 900))
        assertEquals(false, CepBairro.complementMatches("até 1085/1086", 1100))
        assertEquals(true, CepBairro.complementMatches("de 1087/1088 a 2410/2411", 2051))
        assertEquals(true, CepBairro.complementMatches("de 1281 a 2053 - lado ímpar", 2051))
        assertEquals(false, CepBairro.complementMatches("de 1282 a 2040 - lado par", 2051))
        assertEquals(true, CepBairro.complementMatches("de 3298 ao fim - lado par", 4000))
        assertEquals(false, CepBairro.complementMatches("de 3643 ao fim - lado ímpar", 4000))
        assertEquals(false, CepBairro.complementMatches("3272", 3270))
        assertNull(CepBairro.complementMatches("", 10))
    }

    private val emilioRibas = listOf(
        Entry("07050-000", "Avenida Emílio Ribas", "de 1282 a 2040 - lado par", "Jardim Eugênia"),
        Entry("07051-001", "Avenida Emílio Ribas", "de 2055 ao fim - lado ímpar", "Jardim Vila Galvão"),
        Entry("07050-001", "Avenida Emílio Ribas", "de 2042 ao fim - lado par", "Jardim Vila Galvão"),
        Entry("07051-000", "Avenida Emílio Ribas", "de 1281 a 2053 - lado ímpar", "Jardim Tranqüilidade"),
        Entry("07020-010", "Avenida Emílio Ribas", "até 1279/1280", "Jardim Tijuco"),
    )
    private val silvestre = listOf(
        Entry("07144-000", "Avenida Silvestre Pires de Freitas", "", "Jardim Paraíso"),
        Entry("07144-485", "Avenida Silvestre Pires de Freitas", "", "Recreio São Jorge"),
    )

    @Test fun bairroPeloNumero() {
        assertEquals(listOf("Jardim Tranqüilidade"), CepBairro.bairros(Query("Avenida Emilio Ribas", 2051, "Guarulhos"), emilioRibas))
        assertEquals(listOf("Jardim Tijuco"), CepBairro.bairros(Query("Avenida Emilio Ribas", 300, null), emilioRibas))
        // sem número: todos os bairros da avenida
        assertEquals(5 - 1, CepBairro.bairros(Query("Avenida Emilio Ribas", null, null), emilioRibas).size)
        // sem faixa na base: os dois trechos
        assertEquals(listOf("Jardim Paraíso", "Recreio São Jorge"),
            CepBairro.bairros(Query("Avenida Silvestre Pires de Freitas", 957, null), silvestre))
        // outra rua que só contém as palavras não conta
        assertEquals(emptyList<String>(), CepBairro.bairros(Query("Rua Emilio", 10, null), emilioRibas))
    }

    @Test fun avisoQuandoAPlataformaMostraOutroBairro() {
        assertTrue(CepBairro.shownByPlatform("Av. Emilio Ribas, 2.051, Jd Tranquilidade, Guarulhos", "Jardim Tranqüilidade"))
        assertFalse(CepBairro.shownByPlatform("Avenida Silvestre Pires de Freitas, Taboão, Guarulhos", "Jardim Paraíso"))
        assertEquals("📮 Emb. Jardim Paraíso ou Recreio São Jorge ⚠  •  Dest. Bananal",
            CepBairro.label("Avenida Silvestre Pires de Freitas, Taboão, Guarulhos",
                CepBairro.Found(listOf("Jardim Paraíso", "Recreio São Jorge"), "Guarulhos"),
                "Rua Marli, 316, Bananal, Guarulhos", CepBairro.Found(listOf("Bananal"), "Guarulhos")))
        assertEquals("📮 Dest. Parada Inglesa – Zona Norte, SP ⚠",
            CepBairro.label("x", null, "Estação Tucuruvi, Avenida Dr. Antônio Maria Laet",
                CepBairro.Found(listOf("Parada Inglesa"), "São Paulo", listOf("02242-000"))))
        // sem CEP que diga a zona
        assertEquals("📮 Dest. Parada Inglesa (SP) ⚠",
            CepBairro.label("x", null, "Avenida Dr. Antônio Maria Laet", CepBairro.Found(listOf("Parada Inglesa"), "São Paulo")))
        // rua de nome comum sem número: muitos bairros → não mostra
        assertNull(CepBairro.label("R. Tres, Vila Augusta", CepBairro.Found(listOf("A", "B", "C"), "Guarulhos"), "y", null))
        assertNull(CepBairro.label("x", CepBairro.Found(emptyList(), ""), "y", null))
    }

    @Test fun ruaNaoEAvenida() {
        val av = listOf(Entry("07023-000", "Avenida Guarulhos", "até 1085/1086", "Vila Vicentina"))
        assertEquals(emptyList<String>(), CepBairro.bairros(Query("Rua Guarulhos", 537, null), av))
        assertEquals(listOf("Vila Vicentina"), CepBairro.bairros(Query("Avenida Guarulhos", 845, null), av))
    }

    @Test fun cepNoEndereco() {
        assertEquals(Query("Rua Manaus", 21, "Guarulhos", "07191110"), CepBairro.parse("Rua Manaus, 21, Guarulhos - SP, 07191-110"))
        assertEquals(Query("", null, null, "07144000"), CepBairro.parse("Guarulhos - SP, 07144-000"))
    }

    @Test fun cidadeErradaNaPlataforma() {
        // Uber: "Av. Cabuçu, 232, Vila Galvão, São Paulo" — Vila Galvão é Guarulhos
        val sp = listOf(Entry("02000-000", "Avenida Cabuçu", "", "Jardim São Luís (Zona Norte)"))
        val gru = listOf(Entry("07000-000", "Avenida Cabuçu", "", "Vila Galvão"), Entry("07000-001", "Avenida Cabuçu", "", "Jardim X"))
        val addr = "Av. Cabuçu, 232, Vila Galvão, São Paulo"
        val q = CepBairro.parse(addr)!!
        assertEquals(listOf("Vila Galvão"), CepBairro.resolve(q, addr) { c -> if (c == "São Paulo") sp else gru }?.bairros)
        // sem o bairro da plataforma na outra cidade, fica a resposta da cidade dita
        assertEquals("São Paulo", CepBairro.resolve(q, addr) { c -> if (c == "São Paulo") sp else emptyList() }?.city)
    }

    @Test fun gravaNoCard() {
        val silv = "Avenida Silvestre Pires de Freitas, Taboão, Guarulhos"
        val f = CepBairro.Found(listOf("Jardim Paraíso"), "Guarulhos")
        assertEquals("Jardim Paraíso", CepBairro.text(silv, f))
        assertTrue(CepBairro.differs(silv, f))
        assertFalse(CepBairro.differs("Rua Marli, 316, Bananal, Guarulhos", CepBairro.Found(listOf("Bananal"), "Guarulhos")))
        assertNull(CepBairro.text(silv, CepBairro.Found(listOf("A", "B", "C"), "Guarulhos")))
        val o = org.json.JSONObject().put("time", 1L)
        assertTrue(Store.putCorreiosBairros(o, "Jardim Paraíso", true, "Bananal", false))
        assertEquals("Jardim Paraíso", o.getString("pickupBairroCorreios"))
        assertTrue(o.getBoolean("pickupBairroDiffers"))
        assertEquals("Bananal", o.getString("dropoffBairroCorreios"))
        assertFalse(o.getBoolean("dropoffBairroDiffers"))
        // mesma resposta de novo: nada muda (não regrava nem sincroniza à toa)
        assertFalse(Store.putCorreiosBairros(o, "Jardim Paraíso", true, "Bananal", false))
        // destino sem resposta útil não apaga o que já está
        assertFalse(Store.putCorreiosBairros(o, null, false, null, false))
        assertEquals("Bananal", o.getString("dropoffBairroCorreios"))
    }

    @Test fun zonaDeSaoPaulo() {
        assertEquals("Centro", CepBairro.spZone("01310-100"))
        assertEquals("Zona Norte", CepBairro.spZone("02242-000"))
        assertEquals("Zona Leste", CepBairro.spZone("03307-000"))
        assertEquals("Zona Leste", CepBairro.spZone("08220-000")) // Itaquera
        assertEquals("Zona Sul", CepBairro.spZone("04538-132"))
        assertEquals("Zona Sul", CepBairro.spZone("05868-000")) // Capão Redondo
        assertEquals("Zona Oeste", CepBairro.spZone("05424-000")) // Pinheiros
        assertNull(CepBairro.spZone("07144-000")) // Guarulhos
        // bairro que já traz "(Zona Norte)" não repete
        assertEquals("Jardim São Luís – Zona Norte, SP",
            CepBairro.text("Av. Cabuçu, 232", CepBairro.Found(listOf("Jardim São Luís (Zona Norte)"), "São Paulo", listOf("02364-000"))))
        // Guarulhos: sem zona nem cidade
        assertEquals("Jardim Paraíso", CepBairro.text("x", CepBairro.Found(listOf("Jardim Paraíso"), "Guarulhos", listOf("07144-000"))))
        // CEPs de zonas diferentes: só "(SP)"
        assertEquals("A ou B (SP)", CepBairro.text("x", CepBairro.Found(listOf("A", "B"), "São Paulo", listOf("02000-000", "03000-000"))))
    }

    @Test fun numeroComN() {
        assertEquals(Query("Rua Itaverava", 48, null), CepBairro.parse("Rua Itaverava, n 48"))
    }

    @Test fun saoPauloSoComNomeCompleto() {
        assertEquals(listOf("Guarulhos"), CepBairro.citiesFor(Query("Rua Benedito", null, null)))
        assertEquals(listOf("Guarulhos", "São Paulo"), CepBairro.citiesFor(Query("Avenida Doutor Antônio Maria Laet", null, null)))
        assertEquals(listOf("São Paulo"), CepBairro.citiesFor(Query("Rua Conde de Alvor", 58, "São Paulo")))
        // sem resposta de uma cidade (sem internet) → null (tenta de novo pela rede)
        assertNull(CepBairro.resolve(Query("Rua Ibitiba", 355, "Guarulhos")) { null })
        assertEquals(listOf("Jardim Paraíso", "Recreio São Jorge"),
            CepBairro.resolve(Query("Avenida Silvestre Pires de Freitas", 957, null)) { c -> if (c == "Guarulhos") silvestre else null }?.bairros)
    }
}
