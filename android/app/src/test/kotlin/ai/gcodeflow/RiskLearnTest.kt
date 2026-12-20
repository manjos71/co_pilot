package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Áreas de risco que aprendem: ruas de 15/12 que ficaram sem tarja roxa (bairros do mapa Zona Norte). */
class RiskLearnTest {
    private fun rule(street: String, city: String, op: String? = null, n: Int? = null) = JSONObject()
        .put("street", street).put("city", city).put("operator", op ?: JSONObject.NULL).put("number", n ?: JSONObject.NULL)
        .put("matchType", "contains")

    private fun zonaNorte(enabled: Boolean = true) = JSONObject().put("id", "map_zn").put("name", "Zona Norte").put("enabled", enabled)
        .put("rules", JSONArray().put(rule("Avenida Campos de Guaíra", "São Paulo")).put(rule("Rua Hum", "São Paulo", ">", 500)))
        .put("addresses", JSONArray().put("Avenida Campos de Guaíra & São Paulo"))
        .put("neighborhoods", JSONArray(listOf("Conjunto Habitacional Jova Rural", "Parque Casa de Pedra", "Vila Nilo",
            "Vila Nova Galvão", "Jardim Felicidade(Zona Norte)", "Guarulhos")))
        .put("updatedAt", 1000L)

    private fun morros() = JSONObject().put("id", "map_mo").put("name", "Morros").put("enabled", true)
        .put("rules", JSONArray().put(rule("Rua Cachoeira", "Guarulhos")))
        .put("neighborhoods", JSONArray(listOf("Morros", "Guarulhos")))

    private val maps get() = JSONArray().put(zonaNorte()).put(morros()).toString()

    private fun found(city: String, vararg bairros: String) = CepBairro.Found(bairros.toList(), city, listOf("02000000"))

    @Test
    fun ruaForaDoMapaEmBairroDoMapaEntra() {
        // 15/12 10:47: embarque "Rua Flor de Ouro, 384, Vila Nova…" — Correios: Vila Nova Galvão, São Paulo
        val p = RiskLearn.plan(maps, "Rua Flor de Ouro, 384, Vila Nova, Galvão", found("São Paulo", "Vila Nova Galvão"))!!
        assertEquals("Zona Norte", p.mapName)
        assertEquals("Rua Flor de Ouro", p.rule.getString("street"))
        assertEquals("São Paulo", p.rule.getString("city"))
        assertEquals("Vila Nova Galvão", p.rule.getString("neighborhood"))
        assertEquals("Rua Flor de Ouro & São Paulo", p.description)
        assertTrue(p.rule.isNull("operator") && p.rule.isNull("number"))
        assertEquals("contains", p.rule.getString("matchType"))
    }

    @Test
    fun asOutrasRuasDeHojeTambem() {
        val casos = listOf(
            Triple("Rua Doutor João de Aquino, 127, A, Tremembé", "Parque Casa de Pedra", "Rua Doutor João de Aquino"),
            Triple("Rua Antônio Vieira de Carvalho, 88", "Vila Nilo", "Rua Antônio Vieira de Carvalho"),
            Triple("Rua Wilson Silva, 24, Conjunto Hab. Jova Rural", "Conjunto Habitacional Jova Rural", "Rua Wilson Silva"),
            Triple("Rua São Joaquim, 410, Vila Galvão", "Vila Nova Galvão", "Rua São Joaquim"),
        )
        for ((end, bairro, rua) in casos) {
            assertEquals(rua, RiskLearn.plan(maps, end, found("São Paulo", bairro))!!.rule.getString("street"))
        }
    }

    @Test
    fun aplicaNoMapaEMarcaAEdicao() {
        val p = RiskLearn.plan(maps, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão"))!!
        val out = JSONArray(RiskLearn.apply(maps, p, 5000L))
        val zn = out.getJSONObject(0)
        assertEquals(5000L, zn.getLong("updatedAt"))
        assertEquals(3, zn.getJSONArray("rules").length())
        val r = zn.getJSONArray("rules").getJSONObject(2)
        assertEquals("Rua Flor de Ouro", r.getString("street"))
        assertTrue(r.getBoolean("auto"))
        assertEquals(5000L, r.getLong("autoAt"))
        assertEquals("Rua Flor de Ouro & São Paulo", zn.getJSONArray("addresses").getString(1))
        // O outro mapa não muda
        assertEquals(1, out.getJSONObject(1).getJSONArray("rules").length())
    }

    @Test
    fun ruaQueJaConstaNaoEntraDeNovo() {
        assertNull(RiskLearn.plan(maps, "Avenida Campos de Guaíra, 10", found("São Paulo", "Vila Nilo")))
        // Rua com número delimitado no mapa ("nº > 500") consta: o motorista escolheu o trecho
        assertNull(RiskLearn.plan(maps, "Rua Hum, 100", found("São Paulo", "Vila Nilo")))
        // Depois de aprendida, a segunda leitura não duplica
        val p = RiskLearn.plan(maps, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão"))!!
        assertNull(RiskLearn.plan(RiskLearn.apply(maps, p, 1L), "Rua Flor de Ouro, 400", found("São Paulo", "Vila Nova Galvão")))
        // Rua e Avenida de mesmo nome são logradouros diferentes
        val outra = RiskLearn.plan(maps, "Avenida Flor de Ouro, 1", found("São Paulo", "Vila Nova Galvão"))
        assertNotNull(outra)
    }

    @Test
    fun bairroForaDoMapaNaoEntra() {
        // Jardim Julieta (Av. do Poeta, 10:30) não está na lista de bairros do mapa
        assertNull(RiskLearn.plan(maps, "Avenida do Poeta, 745, Jardim, Julieta", found("São Paulo", "Jardim Julieta")))
        // Nome de cidade na lista ("Guarulhos") nunca vale como bairro
        assertNull(RiskLearn.plan(maps, "Rua Qualquer, 5", found("Guarulhos", "Guarulhos")))
    }

    @Test
    fun municipioPrecisaConferir() {
        // Vila Nilo existe no mapa de São Paulo; a mesma rua em Guarulhos não é dele
        assertNull(RiskLearn.plan(maps, "Rua Flor de Ouro, 384", found("Guarulhos", "Vila Nilo")))
        assertNull(RiskLearn.plan(maps, "Rua Flor de Ouro, 384", found("", "Vila Nilo")))
    }

    @Test
    fun ruaEmDoisBairrosSoEntraSeOsDoisSaoDoMapa() {
        assertNotNull(RiskLearn.plan(maps, "Rua Flor de Ouro", found("São Paulo", "Vila Nilo", "Vila Nova Galvão")))
        assertNull(RiskLearn.plan(maps, "Rua Flor de Ouro", found("São Paulo", "Vila Nilo", "Jardim Julieta")))
    }

    @Test
    fun mapaDesligadoOuSemRegrasNaoAprende() {
        val off = JSONArray().put(zonaNorte(enabled = false)).toString()
        assertNull(RiskLearn.plan(off, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão")))
        val empty = JSONArray().put(zonaNorte().put("rules", JSONArray())).toString()
        assertNull(RiskLearn.plan(empty, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão")))
        assertNull(RiskLearn.plan(null, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão")))
        assertNull(RiskLearn.plan("não é json", "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão")))
    }

    @Test
    fun bairroComZonaNoNomeConfere() {
        // Correios: "Jardim Felicidade (Zona Norte)"; a lista do mapa: "Jardim Felicidade(Zona Norte)"
        assertNotNull(RiskLearn.plan(maps, "Rua Das Palmas, 10", found("São Paulo", "Jardim Felicidade (Zona Norte)")))
    }

    @Test
    fun semNomeDeRuaOuSemAchadoDosCorreiosNaoAprende() {
        assertNull(RiskLearn.plan(maps, "Americanas Express", found("São Paulo", "Vila Nilo")))
        assertNull(RiskLearn.plan(maps, "Rua Flor de Ouro, 384", CepBairro.Found(emptyList(), "")))
        assertNull(RiskLearn.plan(maps, null, found("São Paulo", "Vila Nilo")))
        assertNull(RiskLearn.plan(maps, "Rua Flor de Ouro, 384", null))
    }

    @Test
    fun embarqueEDestinoSugeremRuasSemRepetir() {
        val plans = RiskLearn.learn(maps, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão"),
            "Rua Flor de Ouro, 400", found("São Paulo", "Vila Nova Galvão"))
        assertEquals(1, plans.size) // a mesma rua nos dois lados é uma pendência só
        assertEquals("rua flor de ouro|sao paulo", plans.first().id)
        val duas = RiskLearn.learn(maps, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão"),
            "Rua Wilson Silva, 24", found("São Paulo", "Conjunto Habitacional Jova Rural"))
        assertEquals(listOf("Rua Flor de Ouro", "Rua Wilson Silva"), duas.map { it.rule.getString("street") })
        assertTrue(RiskLearn.learn(maps, "Avenida Campos de Guaíra, 1", found("São Paulo", "Vila Nilo"), null, null).isEmpty())
    }

    @Test
    fun aSugestaoNaoMexeNoMapaAteAAprovacao() {
        val p = RiskLearn.plan(maps, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão"))!!
        assertEquals("map_zn", p.mapId)
        assertEquals("Rua Flor de Ouro, 384", p.example)
        // Sugerir não altera o JSON; só o apply (na aprovação) altera
        assertEquals(2, JSONArray(maps).getJSONObject(0).getJSONArray("rules").length())
        assertFalse(RiskLearn.inMap(maps, "map_zn", "Zona Norte", "Rua Flor de Ouro"))
        val approved = RiskLearn.apply(maps, p, 3L)
        assertTrue(RiskLearn.inMap(approved, "map_zn", "Zona Norte", "Rua Flor de Ouro"))
        assertEquals(1, RiskLearn.indexOf(approved, "map_mo", "Morros"))
        assertEquals(-1, RiskLearn.indexOf(approved, "map_x", "Outro"))
    }

    @Test
    fun textoDoCardVoltaAosBairrosEAoMunicipio() {
        // Textos que o app guarda no card (CepBairro.text): zona de SP, dois bairros, outra cidade, Guarulhos
        assertEquals(CepBairro.Found(listOf("Vila Nova Galvão"), "São Paulo"), RiskLearn.foundFromText("Vila Nova Galvão – Zona Norte, SP"))
        assertEquals(CepBairro.Found(listOf("Jardim Paraíso", "Bananal"), "Guarulhos"), RiskLearn.foundFromText("Jardim Paraíso ou Bananal"))
        assertEquals(CepBairro.Found(listOf("Centro"), "Arujá"), RiskLearn.foundFromText("Centro (Arujá)"))
        assertEquals(CepBairro.Found(listOf("Mooca"), "São Paulo"), RiskLearn.foundFromText("Mooca (SP)"))
        assertEquals(CepBairro.Found(listOf("Jardim São Domingos"), "Guarulhos"), RiskLearn.foundFromText("Jardim São Domingos"))
        assertNull(RiskLearn.foundFromText(null))
        assertNull(RiskLearn.foundFromText("  "))
    }

    @Test
    fun asRuasDeHojeEmGeralFicamPendentes() {
        // Cards de 15/12 (texto dos Correios guardado): só o que cumpre a regra vira pendência
        val cards = listOf(
            Triple("Rua Wilson Silva, 24, Conjunto, Hab. Jova Rural", "Conjunto Habitacional Jova Rural – Zona Norte, SP", true),
            Triple("Rua Doutor João de Aquino, 127, A, Tremembé", "Parque Casa de Pedra – Zona Norte, SP", true),
            Triple("Rua Flor de Ouro, 384, Vila Nova, Galvão", "Vila Nova Galvão – Zona Norte, SP", true),
            Triple("Rua Antônio Vieira de Carvalho, 88", "Vila Nilo – Zona Norte, SP", true),
            Triple("Rua São Joaquim, 410, Vila Galvão", "Vila Nova Galvão – Zona Norte, SP", true),
            Triple("Avenida do Poeta, 745, Jardim, Julieta", "Jardim Julieta – Zona Norte, SP", false), // bairro fora do mapa
            Triple("Rua Acre, 55, Vila Rosalia", "Vila Rosália", false), // Guarulhos, nenhum mapa com esse bairro
            Triple("Avenida Campos de Guaíra, 10", "Vila Nilo – Zona Norte, SP", false), // já consta
        )
        for ((addr, text, expected) in cards) {
            val plan = RiskLearn.plan(maps, addr, RiskLearn.foundFromText(text))
            assertEquals(addr, expected, plan != null)
        }
    }

    // ---------------------------------------------------------------- a tarja

    private val settings get() = Settings(unwantedLocationEffect = "purple_bg", zoneMapsJson = maps)

    private fun offer(vararg texts: String) = Offer(source = "99", price = 8.1, pickupKm = 1.0, pickupMin = 5, tripKm = 3.0, tripMin = 10,
        rating = null, rawTexts = texts.toList())

    @Test
    fun ofertaDaRuaForaDoMapaSoFicaRoxaComARegraAprendida() {
        val o = offer("R$ 8,10", "Rua Flor de Ouro, 384, Vila Nova, Galvão")
        assertNull(DecisionEngine.evaluate(o, settings).matchedBlacklist) // como em 15/12 10:47: sem roxo
        val p = RiskLearn.plan(maps, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão"))!!
        val learned = Settings(unwantedLocationEffect = "purple_bg", zoneMapsJson = RiskLearn.apply(maps, p, 9L))
        // Com a regra gravada no mapa, a avaliação comum já pega (e a oferta de amanhã também)
        assertEquals(SemaforoStatus.PURPLE, DecisionEngine.evaluate(o, learned).overallStatus)
        assertEquals(SemaforoStatus.PURPLE, DecisionEngine.evaluate(offer("R$ 9,00", "Rua Flor de Ouro, 12, Vila Nova Galvão"), learned).overallStatus)
    }

    @Test
    fun decisaoFeitaAgoraValeMesmoComOutroNomeDeBairroNaOferta() {
        // A plataforma cita um bairro que não é o do Correios: a regra comum barraria ("coincidência de nome"), mas a oferta
        // que ensinou a rua fica roxa na hora ([forceRisk]); status base preservado para o contorno
        val o = offer("R$ 8,10", "Rua Flor de Ouro, 384, Bairro Inventado")
        val e = DecisionEngine.evaluate(o, settings, forceRisk = "Rua Flor de Ouro & São Paulo")
        assertEquals(SemaforoStatus.PURPLE, e.overallStatus)
        assertEquals("Rua Flor de Ouro & São Paulo", e.matchedBlacklist)
        assertTrue(e.hasUnwantedLocation)
    }

    @Test
    fun regraExistenteTemPrioridadeSobreAForcada() {
        val o = offer("R$ 8,10", "Avenida Campos de Guaíra, 10")
        val e = DecisionEngine.evaluate(o, settings, forceRisk = "Rua Flor de Ouro & São Paulo")
        assertTrue(e.matchedBlacklist!!.startsWith("Avenida Campos de Guaíra"))
        assertFalse(DecisionEngine.evaluate(offer("R$ 8,10", "Rua Livre, 1"), settings).hasUnwantedLocation)
    }

    @Test
    fun ruaIgnoradaFicaNoMapaSemRoxoENaoVoltaComoSugestao() {
        val p = RiskLearn.plan(maps, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão"))!!
        val ignored = RiskLearn.apply(maps, p.copy(rule = JSONObject(p.rule.toString()).put("ignored", true)), 9L)
        val s = Settings(unwantedLocationEffect = "purple_bg", zoneMapsJson = ignored)
        val o = offer("R$ 9,00", "Rua Flor de Ouro, 12, Vila Nova Galvão")
        assertNull(DecisionEngine.evaluate(o, s).matchedBlacklist) // ignorada: sem roxo
        assertTrue(RiskLearn.inMap(ignored, "map_zn", "Zona Norte", "Rua Flor de Ouro")) // mas continua na lista
        assertNull(RiskLearn.plan(ignored, "Rua Flor de Ouro, 384", found("São Paulo", "Vila Nova Galvão"))) // e não volta
        // As outras ruas do mapa seguem roxas
        assertEquals(SemaforoStatus.PURPLE, DecisionEngine.evaluate(offer("R$ 8,10", "Avenida Campos de Guaíra, 10"), s).overallStatus)
    }
}
