package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Falhas de leitura de 17/12 (P1–P6) e a rua do Jardim Adriana sugerida de novo em outro mapa. */
class Leituras1712Test {
    private fun at(h: Int, m: Int, s: Int = 0): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 17, h, m, s); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun card(source: String, time: Long, price: Double = 10.0) = JSONObject().put("source", source).put("time", time)
        .put("price", price).put("accepted", true).put("acceptedAt", time).put("entryType", "offer")

    /** Histórico do mais novo ao mais antigo, como o app guarda. */
    private fun hist(vararg c: JSONObject) = JSONArray().apply { c.sortedByDescending { it.optLong("time") }.forEach { put(it) } }

    // ───────── P1: Uber "Destino de <nome>" inicia a corrida aceita sem início ─────────

    @Test
    fun uberDestinoDeIniciaAAceitaSemInicio() {
        // 15:30:42 Milene (R$ 7,12, dinheiro): aceite 15:30:45, "Iniciar UberX" não lido; "Destino de Milene" às 15:35:57
        val jen = card("Uber", at(14, 4, 18), 7.12).put("passengerName", "Jeniffer")
            .put("tripStartedAt", at(14, 5, 51)).put("canceledAt", at(14, 7, 5))
        val mil = card("Uber", at(15, 30, 42), 7.12).put("acceptedAt", at(15, 30, 45)).put("passengerName", "Milene")
        val (t, closed) = Store.uberDestStart(hist(jen, mil), "Milene", at(15, 35, 57))!!
        assertEquals(at(15, 30, 42), t.optLong("time"))
        assertNull(closed)
    }

    @Test
    fun uberDestinoDeSemNomeNoCardTambemVale() {
        val c = card("Uber", at(15, 30, 42))
        assertNotNull(Store.uberDestStart(hist(c), "Milene", at(15, 35, 57)))
    }

    @Test
    fun uberDestinoDeDeOutroPassageiroNaoIniciaNada() {
        val c = card("Uber", at(15, 30, 42)).put("passengerName", "Milene")
        assertNull(Store.uberDestStart(hist(c), "Leonardo", at(15, 35, 57)))
    }

    @Test
    fun uberDestinoDeComCorridaJaIniciadaNaoMudaNada() {
        val c = card("Uber", at(8, 36, 4)).put("passengerName", "Leonardo").put("tripStartedAt", at(8, 40, 44))
        assertNull(Store.uberDestStart(hist(c), "Leonardo", at(8, 40, 58)))
    }

    @Test
    fun uberDestinoDaCorridaAbertaNaoIniciaAEncadeada() {
        // A iniciada e aberta; B aceita depois, ainda sem nome: "Destino de A" é da corrida A
        val a = card("Uber", at(9, 0)).put("passengerName", "Amanda").put("tripStartedAt", at(9, 6))
        val b = card("Uber", at(9, 10))
        assertNull(Store.uberDestStart(hist(a, b), "Amanda", at(9, 11)))
    }

    @Test
    fun uberDestinoDaEncadeadaComNomesFechaAAnterior() {
        // A aberta (fim perdido) e B aceita com o nome da tela: A acabou, B começou
        val a = card("Uber", at(9, 0)).put("passengerName", "Amanda").put("tripStartedAt", at(9, 6))
        val b = card("Uber", at(9, 10)).put("passengerName", "Leonardo")
        val (t, closed) = Store.uberDestStart(hist(a, b), "Leonardo", at(9, 20))!!
        assertEquals(at(9, 10), t.optLong("time"))
        assertEquals(at(9, 0), closed!!.optLong("time"))
    }

    @Test
    fun uberDestinoDeAceiteAntigoNaoVale() {
        val c = card("Uber", at(10, 0)).put("passengerName", "Milene")
        assertNull(Store.uberDestStart(hist(c), "Milene", at(12, 30)))
    }

    // ───────── P3: contraproposta do inDrive que não veio ─────────

    private fun bid(time: Long) = card("inDrive", time, 48.0).put("bidAt", time + 18_000L)
        .put("pickupAddress", "Rua Projetada 206 (Morros)")

    @Test
    fun lanceSemTelaDaCorridaComOfertaNovaLidaNaoVeio() {
        // 10:20:18 "Oferecendo sua tarifa" (R$ 48, Gabriela); 10:23:33 oferta nova (Rua Elvira, 391) lida
        val arr = hist(bid(at(10, 20)))
        val out = Store.expireBidsIn(arr, at(10, 23, 33), at(10, 23, 33), "Rua Elvira, 391 (Jardim Diogo, Guarulhos - SP)")
        assertEquals(listOf(at(10, 20)), out)
        assertEquals(at(10, 23, 33), arr.getJSONObject(0).optLong("bidNotTakenAt"))
        assertFalse(Store.liveAccepted(arr.getJSONObject(0)))
        assertFalse(Store.hasPendingBidIn(arr, at(10, 24)))
    }

    @Test
    fun lanceConfirmadoPelaTelaDaCorridaFica() {
        val arr = hist(bid(at(8, 15)).put("rideScreenAt", at(8, 15, 38)))
        assertTrue(Store.expireBidsIn(arr, at(8, 20), at(8, 20), "Rua Elvira, 391").isEmpty())
        assertTrue(Store.liveAccepted(arr.getJSONObject(0)))
    }

    @Test
    fun ofertaLidaLogoDepoisDoLanceOuDoMesmoEmbarqueNaoConta() {
        val arr = hist(bid(at(10, 20)))
        // 30 s depois do lance: ainda a transição
        assertTrue(Store.expireBidsIn(arr, at(10, 20, 48), at(10, 20, 48), "Rua Elvira, 391").isEmpty())
        // A mesma solicitação relida na lista
        assertTrue(Store.expireBidsIn(arr, at(10, 23), at(10, 23), "Rua Projetada 206 (Morros)").isEmpty())
        assertTrue(Store.hasPendingBidIn(arr, at(10, 23)))
    }

    @Test
    fun lanceSemNadaEm30MinNaoVeio() {
        val arr = hist(bid(at(10, 20)))
        assertTrue(Store.expireBidsIn(arr, at(10, 45)).isEmpty())
        assertEquals(listOf(at(10, 20)), Store.expireBidsIn(arr, at(10, 51)))
        assertEquals(at(10, 20, 18) + Store.BID_TIMEOUT_MS, arr.getJSONObject(0).optLong("bidNotTakenAt"))
    }

    @Test
    fun lanceQueChegouAoEmbarqueNaoEMarcado() {
        val arr = hist(bid(at(10, 20)).put("arrivedAt", at(10, 32)))
        assertTrue(Store.expireBidsIn(arr, at(11, 0), at(11, 0), "Rua Elvira, 391").isEmpty())
    }

    // ───────── P4: 99, corrida seguinte e telas pós-fim encerram a iniciada aberta ─────────

    @Test
    fun chegueAntesDaSeguinteEncerraAAnterior() {
        // 06:12:56 R$ 21,36 iniciada 06:22:31, sem fim; 06:45:31 encadeada aceita; 06:50:49 "Chegue antes de 07:00"
        val a = card("99", at(6, 12, 56), 21.36).put("tripStartedAt", at(6, 22, 31))
        val b = card("99", at(6, 45, 27), 17.4).put("acceptedAt", at(6, 45, 31))
        val arrive = Store.arriveByMs("07:00", at(6, 50, 49))
        assertEquals(at(7, 0), arrive)
        assertEquals(at(6, 12, 56), Store.endedByNextRide99(hist(a, b), at(6, 50, 49), arrive, at(6, 50, 49))!!.optLong("time"))
    }

    @Test
    fun avisoDaPropriaCorridaNaoEncerra() {
        // Início marcado cedo: o "Chegue antes de" dela já estava na tela antes do início
        val a = card("99", at(14, 5)).put("tripStartedAt", at(14, 6))
        assertNull(Store.endedByNextRide99(hist(a), at(14, 10), Store.arriveByMs("14:14", at(14, 10)), at(14, 5, 30)))
        // Horário do aviso perto do início: também é dela
        assertNull(Store.endedByNextRide99(hist(a), at(14, 10), Store.arriveByMs("14:08", at(14, 10)), at(14, 10)))
        // Início há menos de 3 min
        val b = card("99", at(14, 5)).put("tripStartedAt", at(14, 9))
        assertNull(Store.endedByNextRide99(hist(b), at(14, 10), Store.arriveByMs("14:30", at(14, 10)), at(14, 10)))
    }

    @Test
    fun horarioDoAvisoPassaDaMeiaNoite() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 17, 23, 55, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        assertEquals(now + 10 * 60_000L, Store.arriveByMs("00:05", now))
    }

    @Test
    fun telasPosFimDa99() {
        // 17/12 06:50:43 e 16/12 15:25:00
        assertNotNull(RideMarkers.endScreen99(listOf("06:50 Breathe (2", "R. Armando Endres", "1 min- 10 m",
            "Gostou das informações no mapa", "desta corrida?", "ty")))
        // 08:02:05: valor final com "+"
        assertNotNull(RideMarkers.endScreen99(listOf("08:02 You Are", "Valor da corrida", "+R$12,53", "LauUrat", "Buscando")))
        // Valor sem o "+" (detalhes de corrida antiga) não encerra
        assertNull(RideMarkers.endScreen99(listOf("Detalhes", "Valor da corrida", "R$ 12,53", "Pop")))
        assertNull(RideMarkers.endScreen99(listOf("km/h", "A Ir", "Rua Pérola, 248, Parque Maraba", "4 min 1,3 km")))
    }

    @Test
    fun destinoNaoViraOEmbarqueDaSeguinteNemOProprio() {
        val a = card("99", at(6, 12, 56), 21.36).put("tripStartedAt", at(6, 22, 31))
            .put("pickupAddress", "Rua Serra Negra, 205, Jardim Maria").put("dropoffAddress", "Rua Ernestina Vieira, 10")
        val b = card("99", at(6, 45, 27), 17.4).put("pickupAddress", "Rua Pérola, 248, Parque Maraba, O 1 parada(s)")
        val arr = hist(a, b)
        // 06:50:47: o topo da navegação já é a ida ao embarque da seguinte
        assertNull(Store.navAddressTarget(arr, "99", "Rua Pérola, 248, Parque Maraba", at(6, 50, 47), pickupOk = false))
        // 06:48:02: o próprio embarque não vira destino
        assertNull(Store.navAddressTarget(arr, "99", "Rua Serra Negra, 205, Jardim Mar", at(6, 48, 2), pickupOk = false))
        // Outro endereço continua corrigindo o destino
        val (o, k) = Store.navAddressTarget(arr, "99", "Rua Alukits, 300, Vila Renata", at(6, 49), pickupOk = false)!!
        assertEquals(at(6, 12, 56), o.optLong("time"))
        assertEquals("dropoffAddress", k)
    }

    // ───────── P5: 2º fim da 99 com "Ótima corrida" e "Deixe um elogio" ─────────

    @Test
    fun migracao1712SoAcrescenta() {
        val saved = RideMarkers.Config(mapOf("99" to mapOf(
            RideMarkers.Stage.FIM to listOf(
                RideMarkers.Test("Finalizar corrida ou Cobrar pagamento", RideMarkers.Zone.INFERIOR, RideMarkers.Kind.SOME),
                RideMarkers.Test("Avaliar como anônimo ou Como foi sua corrida ou Cobrar do passageiro ou O passageiro pagou"),
            )))).toJson()
        val next = JSONObject(RideMarkers.migrate1712(saved)!!)
        val fim = next.getJSONObject("99").getJSONArray("fim")
        assertEquals("Avaliar como anônimo ou Como foi sua corrida ou Cobrar do passageiro ou O passageiro pagou ou " +
            "Ótima corrida ou Deixe um elogio", fim.getJSONObject(1).getString("expr"))
        assertEquals("Finalizar corrida ou Cobrar pagamento", fim.getJSONObject(0).getString("expr"))
        assertNull(RideMarkers.migrate1712(next.toString())) // uma vez só
        assertNull(RideMarkers.migrate1712(null))
    }

    @Test
    fun padraoReconheceAsTelasDeAvaliacao() {
        val t = RideMarkers.DEFAULTS.tests("99", RideMarkers.Stage.FIM)[1]
        val lines = listOf("08:02 You Are", "s Santos Neto", "\"Ótima corrida!\"", "Pavilhão", "Deixe um elogio", "Simpático")
            .map { RideMarkers.Line(it) }
        assertNotNull(RideMarkers.match(t, lines, fuzzy = true))
    }

    // ───────── P6: "Buscando" com a oferta ainda no quadro não é volta à busca ─────────

    @Test
    fun buscandoComAOfertaNoQuadroEATransicaoDoAceite() {
        // 14:05:18
        assertTrue(RideMarkers.offerStillOnScreen99(listOf("14:05 OA99", "dis", "Dinheiro", "R$7.50", "a RS326/k Carregando..",
            "X Não afeta a TA", "6 RST,10 Tarifa base dinannica in..", "4,85 21 Buscando", "4 Perfil Essencial")))
        // Volta à busca de verdade: só o mapa
        assertFalse(RideMarkers.offerStillOnScreen99(listOf("14:04 A99", "los", "LA RIO", "CABUÇU DE CIMA", "MORROS", "Buscando", "TABOÃO")))
        // Tela final com o valor da corrida e "Buscando": volta à busca
        assertFalse(RideMarkers.offerStillOnScreen99(listOf("08:02 You Are", "Valor da corrida", "+R$12,53", "Faltam 676 para", "Buscando")))
    }

    // ───────── Jardim Adriana: rua já decidida num mapa não é sugerida para outro ─────────

    @Test
    fun ruaIgnoradaNumMapaNaoVoltaEmOutro() {
        fun rule(street: String, extra: (JSONObject) -> Unit = {}) = JSONObject().put("street", street).put("city", "Guarulhos")
            .put("matchType", "contains").also(extra)
        val morros = JSONObject().put("id", "m1").put("name", "Morros").put("enabled", true)
            .put("rules", JSONArray().put(rule("Rua Cachoeira")).put(rule("Rua João Gomes") { it.put("ignored", true).put("neighborhood", "Jardim Adriana") }))
            .put("neighborhoods", JSONArray(listOf("Guarulhos", "Morros", "Vila Sitio dos Morros")))
        val cabucu = JSONObject().put("id", "m2").put("name", "Cabuçu").put("enabled", true)
            .put("rules", JSONArray().put(rule("Rua Nove") { it.put("neighborhood", "Jardim Adriana") }))
            .put("neighborhoods", JSONArray(listOf("Cabuçu", "Jardim Adriana", "Recreio São Jorge")))
        val maps = JSONArray().put(morros).put(cabucu).toString()
        val f = CepBairro.Found(listOf("Jardim Adriana"), "Guarulhos", listOf("07135000"))
        // 17/12 14:04 (tablet): "R. Joao Gomes, Morros" — ignorada no Morros em 16/12, não volta pelo Cabuçu
        assertNull(RiskLearn.plan(maps, "R. Joao Gomes, Morros, Guarulhos", f))
        assertTrue(RiskLearn.inAnyMap(maps, "Rua Joao Gomes", "Guarulhos"))
        assertFalse(RiskLearn.inAnyMap(maps, "Rua Joao Gomes", "São Paulo"))
        // Rua nova do Jardim Adriana ainda é sugerida ao Cabuçu (o bairro está na lista dele)
        assertEquals("Cabuçu", RiskLearn.plan(maps, "Rua Vicente Troise, 193", f)!!.mapName)
    }
}
