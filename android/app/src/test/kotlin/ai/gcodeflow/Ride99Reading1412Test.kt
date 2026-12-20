package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Leituras da 99 no celular em 14/12 (telas reais do diagnóstico): fim, embarque, tela do Amigão e cancelamentos. */
class Ride99Reading1412Test {

    // ---------- Fim: "Cobrar pagamento" lido uma vez, depois a cobrança em dinheiro (09:52) ----------

    private val cobrarPagamento = listOf("09:52 O The Zephyr", "Rua José Santino da Silva", "119", "Jardim", "Adriana", "km/h",
        "Compar", "tilhe c..", "A Ir", "Compartilhar", "1 min 8 m", "5.1l \$90", "1\$1 Corrida em dinheiro", "Cobrar pagamento", "A")
    private val navegacaoSemBotao = listOf("09:52 ( The Zephyr", "8m", "Rua José Santino da Silva", "119", "Jardim", "Adriana",
        "km/h", "Compar", "tilhe c...", "A Ir", "Compartilhar", "95.l 90", "1 min 8 m", "1\$ Corrida em dinheiro", "A")
    private val cobrancaEmDinheiro = listOf("09:52 ( The Zephyr", "1\$1 Cobrar do passageiro", "Seus ganhos", "R\$ 35,60,",
        "Detalhes da tarifa", "• S1 90", "Ajuda", "R\$21,36", "O passageiro pagou", "Receba em dinheiro ou Pix", "Problema ao receber")

    @Test fun fimComOBotaoVistoUmaVezEACobrancaEmDinheiro() {
        val g = RideMarkers.GoneTracker()
        val t0 = 1_000_000L
        assertNull(g.observe(true, t0)) // 09:52:23.039, o único quadro com o botão
        assertNull(g.observe(false, t0 + 400, known = false)) // navegação: o botão pode só estar coberto
        assertNull(g.observe(false, t0 + 1_100, known = false))
        assertNull(g.observe(false, t0 + 2_100, known = false))
        // 09:52:26.490 "Cobrar do passageiro": só existe depois do fim — o fim é o último quadro com o botão
        assertTrue(RideMarkers.after99End(cobrancaEmDinheiro))
        assertEquals(t0, g.observe(false, t0 + 3_450, known = true, strong = RideMarkers.after99End(cobrancaEmDinheiro)))
    }

    @Test fun quadroSoltoComTelaQueNaoProvaOFimContinuaIgnorado() {
        // 11/12 08:44: um quadro com o botão e, em seguida, a ida para a próxima corrida ("Chegue antes de")
        val g = RideMarkers.GoneTracker()
        g.observe(true, 0L)
        val ida = listOf("Rua Antonio Avelino Neves", "81", "km/h", "A Ir", "7 min 2 km", "Chegue antes de 10:17")
        assertFalse(RideMarkers.after99End(ida))
        assertNull(g.observe(false, 1_000L, known = true, strong = RideMarkers.after99End(ida)))
    }

    @Test fun telasQueSoExistemDepoisDoFim() {
        // Avaliação (07:54:38) e a cobrança de 11/12 08:45:08
        assertTrue(RideMarkers.after99End(listOf("07:54 99 MO", "1\$1 Cobrar do passageiro", "\"Otima corrida!\"",
            "As Solicitações seguidas estão ativadas", "Deixe ūrielogio", "Simpático", "Avaliar como anônimo")))
        assertTrue(RideMarkers.after99End(listOf("08:45 Is It True", "Seus ganhos", "Detalhes da tarifa", "R\$11,90 V",
            "Receba em dinheiro ou Pix", "O passageiro pagou", "As Solicitações seguidas estão ativadas")))
        assertTrue(RideMarkers.after99End(listOf("13:01", "Como foi sua corrida com Isac?", "Avaliar como anônimo", "Pular")))
        // "Seus ganhos" sozinho: detalhes de corrida antiga e regras de campanha
        assertFalse(RideMarkers.after99End(listOf("16:27 99", "< Detalhes da corrida", "Tipo de corrida", "Duração", "10m13s",
            "Seus ganhos", "Método de pagamento", "Valor da corrida", "R\$9,10", "Você ganhou", "Pago pelo passageiro")))
        assertFalse(RideMarkers.after99End(listOf("21:49", "< Detalhes da recompensa", "corridas e multiplique seus ganhos em",
            "seus ganhos do Multiplica serão calculados")))
        assertFalse(RideMarkers.after99End(navegacaoSemBotao))
        assertFalse(RideMarkers.after99End(cobrarPagamento))
    }

    // ---------- Embarque: o topo da navegação na viagem começada é o destino (07:48:33) ----------

    private val destinoNoInicio = listOf("07:48 99 M", "Rua Angola", "283", "Jardim Almeida", "Prado", "artins", "km/h",
        "R. Aquiles ( GUimaraeg", "A Ir", "Açaí e Caldos", "da Mary", "O passageiro pode", "gravar por segurança",
        "5 min 1,4 km", "ni", "5G", "1\$ Corrida em dinheiro", "!968", "A")

    @Test fun soATelaDeAntesDoInicioCorrigeOEmbarque() {
        assertFalse(RideMarkers.before99Start(destinoNoInicio))
        // A ida ("Cheque antes de" do OCR), o botão de início e a espera: o topo é o embarque
        assertTrue(RideMarkers.before99Start(listOf("07:48 99 M", "km/h", "Rua dos Corretores de", "Chegou em Imóveis. 105",
            "1 min 10 m", "Cheque antes de 07:53")))
        assertTrue(RideMarkers.before99Start(listOf("07:48 99 M @", "km/h", "Elaine>", "5,00 * 77 corridas",
            "Rua dos Corretores de Imóveis", "105,", "Jardim Santa Emilia", "Iniciar corrida")))
        assertTrue(RideMarkers.before99Start(listOf("Rua dos Corretores de Imóveis", "105,", "km/h", "1:59",
            "Passaremos a cobrar uma taxa de", "Por favor", "aguarde", "passageiro")))
        assertTrue(RideMarkers.before99Start(listOf("Rua Antonio Avelino Neves", "km/h", "Cheguei no embarque")))
    }

    private val base = 1_797_240_000_000L
    private fun card(pickup: String, dropoff: String?, started: Boolean = false) = JSONObject()
        .put("time", base).put("source", "99").put("accepted", true).put("acceptedAt", base + 1_000L)
        .put("pickupAddress", pickup).put("dropoffAddress", dropoff ?: JSONObject.NULL)
        .put("tripStartedAt", if (started) base + 600_000L else JSONObject.NULL)
        .put("tripEndedAt", JSONObject.NULL).put("canceledAt", JSONObject.NULL)

    @Test fun destinoNaoTrocaOEmbarqueDaCorridaSemInicio() {
        val angola = "Rua Angola, 283, Jardim Almeida"
        val at = base + 700_000L
        // 14/12 07:48:33: card aceito (início ainda não gravado) e o topo já é o destino
        val accepted = JSONArray().put(card("Rua Araçoiaba da Serra, 120", "Avenida Tiradentes, 2529"))
        assertNull(Store.navAddressTarget(accepted, "99", angola, at, pickupOk = false))
        // Na espera do embarque (07:48:26, "Iniciar corrida" na tela) o embarque ainda é corrigido
        val (o, k) = Store.navAddressTarget(accepted, "99", "Rua dos Corretores de Imóveis, 105", at, pickupOk = true)!!
        assertEquals("pickupAddress", k)
        assertEquals(base, o.getLong("time"))
        // O destino do próprio card nunca vira embarque
        val withDrop = JSONArray().put(card("Rua dos Corretores de Imóveis, 105", angola))
        assertNull(Store.navAddressTarget(withDrop, "99", angola, at, pickupOk = true))
        // Depois do início gravado, o mesmo topo corrige o destino
        val started = JSONArray().put(card("Rua dos Corretores de Imóveis, 105", "Avenida Tiradentes, 2529", started = true))
        assertEquals("dropoffAddress", Store.navAddressTarget(started, "99", angola, at, pickupOk = false)!!.second)
    }

    // ---------- Tela do próprio Amigão lida como 99 (14/12 10:23 e 11/12 08:57: aceites falsos) ----------

    @Test fun telaDoAmigaoComBarraDeAbas() {
        val historico = listOf("10:23", "Corridas", "v1.5.118 (245)", "O Rua Ari de Carvalho", "107", "Vila", "D Correios: Gopoúva",
            "O Embarque", "SN Alameda Tutóia", "183", "Go..", "Correios: Gopoúva", "Todos", "A Fim: 14/12/26 09:01:11",
            "Aceita: 14/12/26 08:50:08 (1° marcador)", "A Motivo: R\$/Hora", "Uber", "Corrida aceita", "R\$ 11,10 (99)",
            "\$/Km R\$ 111.00", "0.1 km 8 min", "Início", "O Destino", "\$/Hora R\$ 83/h → R\$ 74/h real", "99", "07:54",
            "Corridas Semáforo Assistente Ajustes")
        assertTrue(OfferParser.isAmigaoScreen(historico))
        assertTrue(OfferParser.isAmigaoScreen(listOf("tI", "08:57 Who Were", "PRÓXIMAS", "Corridas", "V1.5.96 (223)", "Q",
            "O Corrida aceita", "R\$ 0,00 (99)")))
        assertTrue(OfferParser.isAmigaoScreen(listOf("08:03", "Embarque", "Correios: Gopoúva")))
        assertTrue(OfferParser.isAmigaoScreen(listOf("14:29", "Corridas", "Semáforo", "Assistente", "Ajustes")))
        // Telas da 99: menu (com "Corridas"), oferta, navegação e cobrança
        assertFalse(OfferParser.isAmigaoScreen(listOf("10:22", "<", "Corridas", "Marcos", "30%", "4,94", "Taxa de Aceitação",
            "Entregas", "Carro Fase 3", ") Ganhos", "Recompensas", "Sacar com Conta99", "Meus seguros", "Taxa de Finalizaçāo", "84%")))
        assertFalse(OfferParser.isAmigaoScreen(listOf("10:05 O Valerie 990", "CABUÇU DE × Não afeta a TA", "Dinheiro",
            "R\$18,50 1,9x", "R\$2,42/km", "t 4,94 311 corridas", "Perfil Essencial", "8 min (2,1 km)", "15 min (5,5 km)",
            "Rua Antonio Avelino Neves", "81,", "Jardim Valeria", "Estação Aeroporto - Entrada")))
        assertFalse(OfferParser.isAmigaoScreen(destinoNoInicio))
        assertFalse(OfferParser.isAmigaoScreen(cobrancaEmDinheiro))
        assertFalse(OfferParser.isAmigaoScreen(listOf("Agência dos Correios", "Correios - Vila Galvão", "km/h", "A Ir")))
    }

    // ---------- Cancelamentos ----------

    @Test fun resumoDoCancelamentoNaoEhCorridaEmAndamento() {
        // 14/12 10:05:49: religava a corrida cancelada ("local de embarque") e o toque seguinte ficou guardado
        assertTrue(OfferParser.isCancelSummary(listOf("10:05 Midnight Ci", "Passageiro cancelou. TF não", "afetada",
            "S Não há Taxa de Deslocamento para", "esta corrida", "A distância percorrida até o local de",
            "embarque sem passageiro não se qual", "Política de cancelamento", "Passageiro cancelou a corrida.", "Confirm")))
        // 09/12 10:36: o "OK, corrida cancelada" de oferta fica na tela com a corrida andando — ela segue em andamento
        assertFalse(OfferParser.isCancelSummary(listOf("10:36 ( Praying for", "km/h", "Rua Hélio Manzoni", "338,..", "A Ir",
            "OK", "corrida cancelada", "1 min123 m", "Finalizar corrida")))
        assertFalse(OfferParser.isCancelSummary(listOf("Cancelar corrida", "Central de Ajuda", "Recusar novas Corridas")))
    }

    @Test fun autorDoCancelamentoSoPelaFraseDoAviso() {
        assertTrue(OfferParser.passengerCanceled("10:05 midnight ci | a ir | passageiro cancelou a corrida. | mais >"))
        assertTrue(OfferParser.passengerCanceled("passageiro cancelou. tf não | afetada"))
        assertTrue(OfferParser.passengerCanceled("viagem cancelada pelo passageiro"))
        // "corrida cancelada" de oferta com "passageiro" em outro lugar da tela: sem autor
        assertFalse(OfferParser.passengerCanceled("rua dos corretores de imóveis | por favor | aguarde | passageiro | ok | corrida cancelada"))
        assertFalse(OfferParser.passengerCanceled("1\$1 cobrar do passageiro | ok, corrida cancelada"))
        assertFalse(OfferParser.passengerCanceled("o passageiro pode | gravar por segurança | ok, corrida cancelada"))
    }

    // ---------- Padrão dos marcadores (regra de 14/12) e 2º fim da 99 pela cobrança em dinheiro ----------

    private fun fim2() = RideMarkers.DEFAULTS.tests("99", RideMarkers.Stage.FIM)[1]
    private fun frame(vararg t: String) = t.map { RideMarkers.Line(it, 0.5f) }

    @Test fun cobrancaEmDinheiroMarcaOFimPeloSegundoTeste() {
        // 09:52:26 e 09:52:28: a avaliação não veio (a corrida seguinte já estava aceita)
        val q1 = frame("09:52 ( The Zephyr", "1\$1 Cobrar do passageiro", "Seus ganhos", "R\$ 35,60,", "Detalhes da tarifa", "• S1 90",
            "Ajuda", "R\$21,36", "O passageiro pagou", "Receba em dinheiro ou Pix", "Problema ao receber")
        val q2 = frame("09:52 ( The Zephyr", "151 Cobrar do passageiro", "Seus ganhos", "O passageiro pagou")
        assertTrue(RideMarkers.match(fim2(), q1) != null)
        assertTrue(RideMarkers.match(fim2(), q2) != null)
        // a avaliação de antes continua marcando (08:03)
        assertTrue(RideMarkers.match(fim2(), frame("Ótima corrida!", "Avaliar como anônimo")) != null)
        // a tela de navegação com o botão (09:52:23) não é o fim
        assertNull(RideMarkers.match(fim2(), frame("09:52 O The Zephyr", "Rua José Santino da Silva", "1\$1 Corrida em dinheiro", "Cobrar pagamento", "A Ir")))
    }

    @Test fun migracaoSoAcrescentaENuncaTiraNada() {
        val saved = "{\"99\":{\"fim\":[{\"expr\":\"Finalizar corrida\",\"zone\":\"inferior\",\"kind\":\"some\"}," +
            "{\"expr\":\"Avaliar como anônimo ou Como foi sua corrida\",\"zone\":\"qualquer\",\"kind\":\"tela\"}]}}"
        val next = RideMarkers.migrate1412(saved)!!
        val t = JSONObject(next).getJSONObject("99").getJSONArray("fim")
        assertEquals("Finalizar corrida", t.getJSONObject(0).getString("expr"))
        assertEquals("Avaliar como anônimo ou Como foi sua corrida ou Cobrar do passageiro ou O passageiro pagou", t.getJSONObject(1).getString("expr"))
        assertEquals("tela", t.getJSONObject(1).getString("kind"))
        assertNull(RideMarkers.migrate1412(next)) // segunda vez: nada
        assertNull(RideMarkers.migrate1412(null)) // sem marcadores salvos: vale o padrão
        // teste que o motorista mudou (sem a avaliação): não mexe
        assertNull(RideMarkers.migrate1412("{\"99\":{\"fim\":[{\"expr\":\"x\"},{\"expr\":\"Outra coisa\"}]}}"))
    }

    @Test fun padraoTemTudoOQueOMotoristaUsaEFunciona() {
        val d = RideMarkers.DEFAULTS
        fun e(p: String, s: RideMarkers.Stage, i: Int) = d.tests(p, s)[i].let { Triple(it.expr, it.zone, it.kind) }
        // inDrive como o motorista usa (celular e tablet, 14/12)
        assertEquals(Triple("A viagem começou", RideMarkers.Zone.INFERIOR, RideMarkers.Kind.TOQUE), e("inDrive", RideMarkers.Stage.INICIO, 0))
        assertEquals(Triple("Avalie seu passageiro", RideMarkers.Zone.INFERIOR, RideMarkers.Kind.TELA), e("inDrive", RideMarkers.Stage.FIM, 0))
        assertEquals(Triple("Comentários", RideMarkers.Zone.INFERIOR, RideMarkers.Kind.TELA), e("inDrive", RideMarkers.Stage.FIM, 1))
        // 99 e Uber: tudo o que estava em uso continua (inclusive o que ainda não foi lido)
        val fim1 = d.tests("99", RideMarkers.Stage.FIM)[0].expr
        for (a in listOf("Finalizar corrida", "Cobrar pagamento", "Finalizar Pop", "Finalizar Moto", "Finalizar Entrega")) assertTrue(a, fim1.contains(a))
        val uberIni = d.tests("Uber", RideMarkers.Stage.INICIO)[0].expr
        for (a in listOf("Iniciar UberX", "Iniciar viagem", "Iniciar Comfort", "Iniciar Moto")) assertTrue(a, uberIni.contains(a))
        assertTrue(d.tests("Uber", RideMarkers.Stage.FIM)[0].expr.contains("Coletar pagamento"))
    }
}
