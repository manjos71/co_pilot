package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Releitura da área de risco da corrida aceita (20/12): o endereço que chega depois da tarja (corrida aceita sem oferta
 * lida, topo da navegação, edição) confere o mapa de novo; achou → card roxo e aviso falado, uma vez por trecho.
 */
class RiskRecheckTest {
    private val now = 1_800_000_000_000L
    private val me = "tablet"

    private val maps = JSONArray().put(
        JSONObject().put("id", "map_cabucu").put("name", "Cabuçu").put("enabled", true)
            .put("rules", JSONArray()
                .put(JSONObject().put("street", "Rua Quarenta e Três").put("city", "Guarulhos").put("matchType", "contains"))
                .put(JSONObject().put("street", "Rua das Oliveiras").put("city", "Guarulhos").put("matchType", "contains")))
            .put("neighborhoods", JSONArray(listOf("Cabuçu", "Vila Rio de Janeiro"))),
    ).toString()
    private val settings = Settings(unwantedLocationEffect = "purple_bg", zoneMapsJson = maps)
    private val match: (String) -> Pair<String, String>? = { a -> DecisionEngine.riskRule(a, settings)?.let { it.displayDescription() to it.street } }

    private fun card(
        pickup: String? = null, dropoff: String? = null, acceptedAgoMin: Long = 10, status: String = "GOOD",
        origin: String = me, ended: Boolean = false, canceled: Boolean = false,
    ) = JSONObject().put("time", now - acceptedAgoMin * 60_000L - 5_000L).put("source", "99").put("price", 16.10)
        .put("accepted", true).put("acceptedAt", now - acceptedAgoMin * 60_000L)
        .put("tripEndedAt", if (ended) now - 60_000L else JSONObject.NULL)
        .put("canceledAt", if (canceled) now - 60_000L else JSONObject.NULL)
        .put("pickupAddress", pickup ?: JSONObject.NULL).put("dropoffAddress", dropoff ?: JSONObject.NULL)
        .put("overallStatus", status).put("matchedBlacklist", JSONObject.NULL).put("origin", origin)

    private fun arr(vararg c: JSONObject) = JSONArray().apply { c.forEach { put(it) } }

    @Test
    fun enderecoSozinhoAcionaARegra() {
        assertNotNull(DecisionEngine.riskRule("Rua Quarenta e Três, 120, Cabuçu, Guarulhos - SP", settings))
        assertNull(DecisionEngine.riskRule("Rua Odorico José de Sena, 40, Morros, Guarulhos - SP", settings))
        // Mesma rua em outro bairro (fora do mapa) não é a da área
        assertNull(DecisionEngine.riskRule("Rua das Oliveiras, 50, Jardim Adriana, Guarulhos - SP", settings))
        assertNull(DecisionEngine.riskRule(null, settings))
    }

    @Test
    fun aceitaSemOfertaLidaFicaRoxaQuandoODestinoChega() {
        // Aceita antes da tarja: o card nasce sem endereço
        val c = card()
        val a = arr(c)
        assertTrue(RiskRecheck.apply(a, now, me, match).isEmpty())
        assertFalse(RiskRecheck.isPurple(c))
        // O topo da navegação traz o destino: está no mapa
        c.put("dropoffAddress", "Rua Quarenta e Três, 120, Cabuçu")
        val hits = RiskRecheck.apply(a, now, me, match)
        assertEquals(1, hits.size)
        assertTrue(hits[0].newlyPurple)
        assertEquals(listOf("destino"), hits[0].legs.map { it.leg })
        assertEquals("PURPLE", c.getString("overallStatus"))
        assertEquals("Rua Quarenta e Três & Guarulhos", c.getString("matchedBlacklist"))
        assertEquals("GOOD", c.getString("riskBaseStatus"))
        assertEquals("Atenção: a corrida atual tem destino em área de risco: Rua Quarenta e Três.", RiskRecheck.spokenText(hits[0].legs))
        // Mesma leitura de novo: nada a avisar
        assertTrue(RiskRecheck.apply(a, now, me, match).isEmpty())
    }

    @Test
    fun cadaTrechoAvisaUmaVez() {
        val c = card(dropoff = "Rua Quarenta e Três, 120, Cabuçu")
        val a = arr(c)
        assertEquals(listOf("destino"), RiskRecheck.apply(a, now, me, match).single().legs.map { it.leg })
        // O embarque corrigido também está na área: só o embarque é avisado agora
        c.put("pickupAddress", "Rua das Oliveiras, 50, Vila Rio de Janeiro")
        val hit = RiskRecheck.apply(a, now, me, match).single()
        assertEquals(listOf("embarque"), hit.legs.map { it.leg })
        assertFalse(hit.newlyPurple)
        assertEquals("destino,embarque", c.getString("riskSaid"))
    }

    @Test
    fun enderecoCorrigidoParaForaDaAreaTiraORoxoDaReleitura() {
        val c = card(dropoff = "Rua Quarenta e Três, 120, Cabuçu", status = "REGULAR")
        val a = arr(c)
        RiskRecheck.apply(a, now, me, match)
        assertTrue(RiskRecheck.isPurple(c))
        c.put("dropoffAddress", "Rua Cardeal, 300, Jardim Valéria")
        assertTrue(RiskRecheck.apply(a, now, me, match).isEmpty())
        assertFalse(RiskRecheck.isPurple(c))
        assertEquals("REGULAR", c.getString("overallStatus"))
    }

    @Test
    fun roxoDaOfertaSemTrechoPeloEnderecoAvisaUmaVez() {
        // A tarja deu roxo pelos textos da oferta, mas o endereço gravado não aciona nenhuma regra
        val c = card(dropoff = "Rua Cardeal, 300, Jardim Valéria", status = "PURPLE").put("matchedBlacklist", "Rua X & Guarulhos")
        val a = arr(c)
        val hit = RiskRecheck.apply(a, now, me, match).single()
        assertEquals("geral", hit.legs.single().leg)
        assertEquals("Atenção: a corrida atual está em área de risco: Rua X.", RiskRecheck.spokenText(hit.legs))
        // Não sai: o roxo veio da oferta, não de um endereço
        c.put("dropoffAddress", "Rua Cardeal, 310, Jardim Valéria")
        assertTrue(RiskRecheck.apply(a, now, me, match).isEmpty())
        assertTrue(RiskRecheck.isPurple(c))
    }

    @Test
    fun soACorridaEmAndamentoDesteAparelho() {
        val risky = "Rua Quarenta e Três, 120, Cabuçu"
        for (c in listOf(
            card(dropoff = risky, ended = true),
            card(dropoff = risky, canceled = true),
            card(dropoff = risky, acceptedAgoMin = 200),
            card(dropoff = risky, origin = "celular"),
            card(dropoff = risky).put("entryType", "bonus"),
            card(dropoff = risky).put("accepted", false),
        )) {
            assertTrue(c.toString(), RiskRecheck.apply(arr(c), now, me, match).isEmpty())
            assertFalse(RiskRecheck.isPurple(c))
        }
        // Card novo, ainda sem origem (gravado agora): conta
        val fresh = card(dropoff = risky).put("origin", "")
        assertEquals(1, RiskRecheck.apply(arr(fresh), now, me, match).size)
    }

    @Test
    fun textoFalado() {
        fun leg(l: String, street: String, desc: String = "") = RiskRecheck.Leg(l, desc, street)
        assertEquals("Atenção: a corrida atual tem embarque e destino em área de risco: Rua A e Rua B.",
            RiskRecheck.spokenText(listOf(leg("embarque", "Rua A"), leg("destino", "Rua B"))))
        assertEquals("Atenção: a corrida atual tem embarque, parada e destino em área de risco: Rua A.",
            RiskRecheck.spokenText(listOf(leg("embarque", "Rua A"), leg("parada", "Rua A"), leg("destino", "Rua A"))))
        // Rua pendente de aprovação (Correios): sem município nem "aguardando aprovação" na fala
        assertEquals("Rua Flor de Ouro",
            RiskRecheck.spokenStreet(leg("destino", "", "Rua Flor de Ouro & São Paulo · aguardando aprovação")))
    }
}
