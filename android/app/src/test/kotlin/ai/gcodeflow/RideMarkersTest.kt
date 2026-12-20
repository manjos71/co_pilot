package ai.gcodeflow

import ai.gcodeflow.RideMarkers.Kind
import ai.gcodeflow.RideMarkers.Line
import ai.gcodeflow.RideMarkers.Stage
import ai.gcodeflow.RideMarkers.Test as Marker
import ai.gcodeflow.RideMarkers.Zone
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Marcadores de aceite/início/fim configurados no Semáforo, com textos reais lidos em 07/12 e 09/12. */
class RideMarkersTest {
    private val d = RideMarkers.DEFAULTS
    private fun test(p: String, s: Stage, i: Int) = d.tests(p, s)[i]
    private fun lines(vararg t: String, y: Float = Float.NaN) = t.map { Line(it, y) }

    @Test fun expressaoComOuEMais() {
        val alts = RideMarkers.parseExpr("Cancelar viagem + Estou aqui ou Aceitar")
        assertEquals(2, alts.size)
        assertEquals(listOf(listOf("cancelar", "viagem"), listOf("estou", "aqui")), alts[0].map { it.words })
        assertEquals(listOf(listOf("aceitar")), alts[1].map { it.words })
        assertTrue(RideMarkers.parseExpr("   ").isEmpty())
        assertTrue(Marker("").isEmpty)
    }

    /** 99: aceite pelo aviso "Corrida aceita" (OCR com lixo em volta), em qualquer lugar; ele não marca o início. */
    @Test fun corridaAceitaMarcaSoOAceite() {
        for (t in listOf("Corrida aceita", "TRAN O Corrida aceita", "PO Corrida aceita-2 OX", "CORRIDA ACEITA")) {
            assertNotNull(t, RideMarkers.match(test("99", Stage.ACEITE, 0), listOf(Line(t, 0.5f)), fuzzy = true))
            assertNull(t, RideMarkers.match(test("99", Stage.INICIO, 0), listOf(Line(t, 0.9f)), fuzzy = true))
        }
        assertNotNull(RideMarkers.match(test("99", Stage.ACEITE, 0), lines("Chegue antes de 13:37"), fuzzy = true))
        assertNull(RideMarkers.match(test("99", Stage.ACEITE, 0), lines("Corrida cancelada", "Aceita pagamento em dinheiro")))
    }

    /**
     * 99 11/12: o início é o botão da espera no embarque SUMINDO ("Iniciar corrida"; com PIN, "Iniciar com PIN" e depois
     * "Digite o PIN"); "Cheguei no embarque" é da chegada e não vale.
     */
    @Test fun inicioDa99PeloBotaoQueSome() {
        val t = test("99", Stage.INICIO, 0)
        assertEquals(Kind.SOME, t.kind)
        assertNotNull(RideMarkers.match(t, listOf(Line("Iniciar corrida", 0.9f)), fuzzy = true))
        assertNotNull(RideMarkers.match(t, listOf(Line("Iniciar com PIN", 0.9f)), fuzzy = true))
        assertNotNull(RideMarkers.match(t, listOf(Line("Digite o PIN de Grasiela", 0.8f)), fuzzy = true))
        assertNull(RideMarkers.match(t, listOf(Line("Cheguei no embarque", 0.9f)), fuzzy = true))
        // "Aguarde ele entrar no carro para iniciar a corrida" (aviso do passageiro, 12:21) não é o botão
        assertNull(RideMarkers.match(t, listOf(Line("entrar no carro para iniciar a corrida.", 0.9f)), fuzzy = true))
        assertNull(RideMarkers.match(t, listOf(Line("Iniciar corrida", 0.2f)), fuzzy = true)) // só na parte de baixo
    }

    /** 99: o 2º teste do início é a tela do PIN, em qualquer lugar; "Se precisar, contate o passageiro" é da espera. */
    @Test fun pinDa99NoSegundoTeste() {
        val t = test("99", Stage.INICIO, 1)
        assertEquals(Kind.TELA, t.kind)
        assertNotNull(RideMarkers.match(t, listOf(Line("Digite o PIN de Grasiela", 0.3f)), fuzzy = true))
        assertNull(RideMarkers.match(t, listOf(Line("Iniciar com PIN", 0.9f)), fuzzy = true)) // chegada, não início
        assertNull(RideMarkers.match(t, listOf(Line("Se precisar, contate o passageiro", 0.8f), Line("4,94* 239 corridas", 0.85f)), fuzzy = true))
    }

    /**
     * 99: a viagem começou (o botão sumiu de verdade)? Quadros lidos em 11/12: espera no embarque, chat, ligação e o
     * "Carregando…" do chat não; "Carregando…" com a navegação (mesmo com o aviso da espera) e a navegação sozinha, sim.
     */
    @Test fun viagemDa99Comecou() {
        val espera = listOf("11:31 ( Song for Yo", "km/h", "1:31", "Por favor, aguarde", "Mayara>", "4,43* 8 corridas",
            "Se precisar, contate o", "passageiro", "!100")
        val atraso = listOf("11:34 99 O", "km/h", "Se precisar, contate o", "Você receberá a taxa de espera", "total depois que finalizar esta")
        val chat = listOf("11:31", "<", "Song for Yo", "Mayara", "nsira sua mensagem", "() Criar nova frase rápida")
        val chatCarregando = listOf("12:22", "Mais", "Sign", "Carregando...", "SJ:! 100", "O")
        val ligacao = listOf("12:24", "Cons", "99", "99 Passageiro", "SJ!! 100", "Aguardando passageiro atender", "Desligar")
        val ida = listOf("11:30 Song for Yo", "Google", "km/h", "1 min 10 m", "Chegue antes de 11:33", "Cheguei no embarque")
        val tela = listOf("Corrida cancelada pelo passageiro", "km/h")
        for (q in listOf(espera, atraso, chat, chatCarregando, ligacao, ida, tela)) assertFalse(q.toString(), RideMarkers.after99Start(q))
        val carregando = listOf("11:34 99 O", "km/h", "Papelaria", "Carregando..", "A Ir", "Você receberá a taxa de espera")
        val carregandoComAviso = listOf("08:37", "Passaremos a cobrar uma taxa de", "Carregando..", "A Ir", "km/h")
        val navegando = listOf("11:34 99 O", "Rua Manoel de Abreu, 218", "km/h", "A Ir", "15 min 4,7 km")
        for (q in listOf(carregando, carregandoComAviso, navegando)) assertTrue(q.toString(), RideMarkers.after99Start(q))
    }

    @Test fun ocrToleraUmaLetraTrocada() {
        val t = test("99", Stage.ACEITE, 0)
        assertNotNull(RideMarkers.match(t, lines("Cheque antes de 04:25"), fuzzy = true))
        assertNull(RideMarkers.match(t, lines("Cheque antes de 04:25"), fuzzy = false))
        // Palavra curta não tolera ("de" ≠ "da")
        assertNull(RideMarkers.match(t, lines("Chegue antes da 04:25"), fuzzy = true))
    }

    /**
     * 99: fim quando "Finalizar corrida"/"Cobrar pagamento" SOME (deslizado); o 2º teste é a tela de avaliação, que a
     * leitura por imagem vê (o toque nunca chegava: 11/12 12:04, fim perdido).
     */
    @Test fun fimDa99PorSumicoEAvaliacao() {
        val some = test("99", Stage.FIM, 0)
        assertEquals(Kind.SOME, some.kind)
        assertNotNull(RideMarkers.match(some, listOf(Line("Finalizar corrida", 0.9f)), fuzzy = true))
        assertNotNull(RideMarkers.match(some, listOf(Line("Cobrar pagamento", 0.9f)), fuzzy = true))
        val tela = test("99", Stage.FIM, 1)
        assertEquals(Kind.TELA, tela.kind)
        assertNotNull(RideMarkers.match(tela, listOf(Line("Avaliar como anônimo", 0.9f)), fuzzy = true))
        assertNotNull(RideMarkers.match(tela, listOf(Line("Como foi sua corrida com Isac?", 0.4f)), fuzzy = true))
    }

    /** 99: categorias conhecidas (Plus, Black, Electric…) no início e no fim; "Finalize 7 solicitações" não é fim. */
    @Test fun categoriasDa99() {
        val ini = test("99", Stage.INICIO, 0)
        for (b in listOf("Iniciar Plus", "Iniciar Black", "Iniciar Electric", "Iniciar Comfort", "Iniciar Pop")) {
            assertNotNull(b, RideMarkers.match(ini, listOf(Line(b, 0.9f)), fuzzy = true))
        }
        val fim = test("99", Stage.FIM, 0)
        for (b in listOf("Finalizar Plus", "Finalizar Black", "Finalizar Elétrico", "Finalizar corrida")) {
            assertNotNull(b, RideMarkers.match(fim, listOf(Line(b, 0.9f)), fuzzy = true))
        }
        assertNull(RideMarkers.match(fim, listOf(Line("Finalize 7 solicitações", 0.9f)), fuzzy = true))
    }

    /** Palavras inteiras: "Destino de Jeferson" casa "Destino de"; "Destino definido" não. */
    @Test fun destinoDeComPalavraInteira() {
        val t = Marker("Destino de")
        assertNotNull(RideMarkers.match(t, lines("Destino de Jeferson")))
        assertNull(RideMarkers.match(t, lines("Destino definido")))
        assertNull(RideMarkers.match(t, lines("Modo destino desligado")))
    }

    @Test fun uberAceiteNoBotaoDeBaixo() {
        val t = test("Uber", Stage.ACEITE, 0)
        assertEquals(Kind.TOQUE, t.kind)
        assertNotNull(RideMarkers.match(t, listOf(Line("Aceitar", 0.92f))))
        assertNotNull(RideMarkers.match(t, listOf(Line("Tenho interesse", 0.8f))))
        assertNull(RideMarkers.match(t, listOf(Line("Aceitar", 0.2f))))
        // Toque sem os limites do botão: vale em qualquer lugar
        assertNotNull(RideMarkers.match(t, lines("Aceitar"), unknownAnywhere = true))
        assertNull(RideMarkers.match(t, lines("Aceitar")))
        val tela = test("Uber", Stage.ACEITE, 1)
        assertNotNull(RideMarkers.match(tela, lines("Encontro com Matheus")))
        assertNotNull(RideMarkers.match(tela, lines("Viagem encontrada", "R$ 14,22")))
    }

    /** Uber: UberX, Priority e Comfort (fotos de 09/12: "Encerrar Comfort", "Coletar pagamento" em dinheiro). */
    @Test fun uberInicioEFimDasCategorias() {
        val ini = test("Uber", Stage.INICIO, 0)
        for (b in listOf("Iniciar UberX", "Iniciar viagem", "Iniciar Priority", "Iniciar Comfort")) {
            assertNotNull(b, RideMarkers.match(ini, listOf(Line(b, 0.9f))))
        }
        for (b in listOf("Iniciar Black", "Iniciar Uber Black", "Iniciar Flash", "Iniciar Moto", "Iniciar Electric", "Iniciar Elétrico")) {
            assertNotNull(b, RideMarkers.match(ini, listOf(Line(b, 0.9f))))
        }
        assertNull(RideMarkers.match(ini, listOf(Line("Iniciar navegação", 0.9f))))
        val fim = test("Uber", Stage.FIM, 0)
        for (b in listOf("Encerrar UberX", "Encerrar Priority", "Encerrar Comfort", "Encerrar Black", "Encerrar Uber Black",
                "Coletar pagamento", "Finalizar viagem")) {
            assertNotNull(b, RideMarkers.match(fim, listOf(Line(b, 0.9f))))
        }
        assertNotNull(RideMarkers.match(test("Uber", Stage.FIM, 1), listOf(Line("Como foi a viagem?", 0.8f))))
    }

    /** inDrive: aceite pela tela da corrida ("Cancelar viagem" no topo); início pelo toque em "A viagem começou". */
    @Test fun inDriveAceiteInicioEFim() {
        val aceita = listOf("Barra de legendas do app inDrive.", "Cancelar viagem", "Mapa do Google", "3:47", "Navegar", "Karen")
        assertNotNull(RideMarkers.match(test("inDrive", Stage.ACEITE, 1), aceita.map { Line(it, 0.1f) }))
        assertNotNull(RideMarkers.match(test("inDrive", Stage.ACEITE, 0), listOf(Line("Oferecendo sua tarifa", 0.5f))))
        assertNotNull(RideMarkers.match(test("inDrive", Stage.INICIO, 0), listOf(Line("A viagem começou", 0.95f))))
        // "Estou aqui" é a chegada ao embarque: não marca o início
        assertNull(RideMarkers.match(test("inDrive", Stage.INICIO, 0), listOf(Line("Estou aqui", 0.95f))))
        assertNotNull(RideMarkers.match(test("inDrive", Stage.INICIO, 1), lines("Aperte o cinto e vamos partir")))
        assertNotNull(RideMarkers.match(test("inDrive", Stage.FIM, 0), listOf(Line("Avalie seu passageiro", 0.9f))))
        // "Viagem concluída" por toque chegava como o botão seguinte e encerrava no embarque (10/12 13:21)
        assertNull(RideMarkers.match(test("inDrive", Stage.FIM, 0), listOf(Line("Viagem concluída", 0.95f))))
        // 12:56: avaliação sem o título — "Excelente / Comentários / Enviar"
        val fim2 = test("inDrive", Stage.FIM, 1)
        assertNotNull(RideMarkers.match(fim2, listOf("Excelente", "Comentários", "Enviar", "X").map { Line(it, 0.9f) }))
        assertNull(RideMarkers.match(fim2, lines("Enviar")))
    }

    /** Ajuste de 09/12 nos marcadores salvos: só os itens combinados mudam; o resto fica como o motorista deixou. */
    @Test fun ajusteDosMarcadoresSalvos() {
        fun t(expr: String, zone: String, kind: String) = JSONObject().put("expr", expr).put("zone", zone).put("kind", kind)
        fun arr(vararg o: JSONObject) = org.json.JSONArray().apply { o.forEach { put(it) } }
        val salvo = JSONObject()
            .put("99", JSONObject()
                .put("inicio", arr(t("Iniciar com PIN ou Digite o PIN ou Cheguei no embarque", "inferior", "tela"),
                    t("Se precisar, contate o passageiro + nota do passageiro", "inferior", "tela")))
                .put("fim", arr(t("Finalizar corrida ou Cobrar pagamento", "inferior", "tela"), t("Avaliar como anônimo", "inferior", "toque"))))
            .put("Uber", JSONObject()
                .put("inicio", arr(t("Iniciar UberX ou Iniciar viagem ou Iniciar priority", "inferior", "toque"), t("", "inferior", "toque")))
                .put("fim", arr(t("Encerrar ou Finalizar viagem ou Encerrar priority ou Coletar pagamento", "inferior", "toque"),
                    t("Avaliação do passageiro ou Avaliar passageiro", "inferior", "tela"))))
            .put("inDrive", JSONObject()
                .put("fim", arr(t("Viagem concluída", "inferior", "toque"), t("Avalie seu passageiro", "qualquer", "tela"))))
        val novo = RideMarkers.migrate1570(salvo.toString())!!
        val c = RideMarkers.parse(novo)
        assertTrue(c.tests("99", Stage.INICIO)[0].expr.startsWith("Iniciar com PIN ou Digite o PIN ou Iniciar Pop"))
        assertFalse(c.tests("99", Stage.INICIO)[0].expr.contains("Cheguei"))
        assertEquals(Kind.SOME, c.tests("99", Stage.FIM)[0].kind)
        assertEquals(Zone.INFERIOR, c.tests("99", Stage.FIM)[0].zone)
        assertEquals("Avaliar como anônimo", c.tests("99", Stage.FIM)[1].expr)
        assertTrue(c.tests("Uber", Stage.INICIO)[0].expr.startsWith("Iniciar UberX ou Iniciar viagem ou Iniciar priority ou Iniciar Comfort"))
        assertEquals("Encerrar ou Finalizar viagem ou Encerrar priority ou Coletar pagamento ou Encerrar Comfort",
            c.tests("Uber", Stage.FIM)[0].expr)
        assertEquals("Avalie seu passageiro ou Comentários + Enviar", c.tests("inDrive", Stage.FIM)[1].expr)
        // Os marcadores de 09/12 com os ajustes de 11/12 e 14/12 ficam iguais ao padrão (menos o inDrive, que o padrão
        // passou a ter como o motorista usa e este exemplo ainda tem como era)
        // Os ajustes seguintes (11/12, 14/12 e 17/12) levam ao padrão de hoje
        val c2 = RideMarkers.parse(RideMarkers.migrate1712(RideMarkers.migrate1412(RideMarkers.migrate1112(novo)!!)!!)!!)
        for (p in RideMarkers.PLATFORMS.filter { it != "inDrive" }) for (st in Stage.values()) assertEquals("$p $st", d.tests(p, st), c2.tests(p, st))
        // Aplicar de novo não muda nada; sem marcadores salvos, nada a fazer
        assertNull(RideMarkers.migrate1570(novo))
        assertNull(RideMarkers.migrate1570(null))
        assertNull(RideMarkers.migrate1570(RideMarkers.DEFAULT_JSON))
    }

    /**
     * Ajuste de 11/12 nos marcadores da 99 como estavam nos dois aparelhos: início 1º pelo botão que some, 2º pela tela
     * do PIN, fim 2º pela tela de avaliação; o resto (e as outras plataformas) fica igual.
     */
    @Test fun ajusteDa99De1112() {
        fun t(expr: String, zone: String, kind: String) = JSONObject().put("expr", expr).put("zone", zone).put("kind", kind)
        fun arr(vararg o: JSONObject) = org.json.JSONArray().apply { o.forEach { put(it) } }
        val uber = JSONObject().put("aceite", arr(t("Tenho interesse ou Aceitar", "inferior", "toque"), t("Encontro com", "qualquer", "tela")))
        val salvo = JSONObject()
            .put("99", JSONObject()
                .put("aceite", arr(t("Corrida aceita ou Chegue antes de", "qualquer", "tela"), t("Escolher", "qualquer", "toque")))
                .put("inicio", arr(t("Cheguei no embarque ou Iniciar com PIN ou Digite o PIN ou Iniciar Pop ou Iniciar Plus ou " +
                        "Iniciar Comfort ou Iniciar Black ou Iniciar Top ou Iniciar Electric ou Iniciar Elétrico ou Iniciar Moto ou " +
                        "Iniciar Entrega", "inferior", "tela"),
                    t("Se precisar, contate o passageiro + nota do passageiro", "inferior", "tela")))
                .put("fim", arr(t("Finalizar corrida ou Cobrar pagamento ou Finalizar Pop ou Finalizar Plus ou Finalizar Comfort ou " +
                        "Finalizar Black ou Finalizar Top ou Finalizar Electric ou Finalizar Elétrico ou Finalizar Moto ou " +
                        "Finalizar Entrega", "inferior", "some"),
                    t("Avaliar como anônimo", "inferior", "toque"))))
            .put("Uber", uber)
        val novo = RideMarkers.migrate1112(salvo.toString())!!
        val c = RideMarkers.parse(RideMarkers.migrate1712(RideMarkers.migrate1412(novo)!!)!!)
        for (st in Stage.values()) assertEquals("99 $st", d.tests("99", st), c.tests("99", st))
        assertTrue(c.tests("99", Stage.INICIO)[0].expr.startsWith("Iniciar corrida ou Iniciar com PIN ou Digite o PIN ou Iniciar Pop"))
        assertEquals(uber.toString(), JSONObject(novo).getJSONObject("Uber").toString())
        // De novo não muda nada; sem marcadores salvos (padrão já novo), nada a fazer
        assertNull(RideMarkers.migrate1112(novo))
        assertNull(RideMarkers.migrate1112(null))
        assertNull(RideMarkers.migrate1112(RideMarkers.DEFAULT_JSON))
        // Início que o motorista trocou por outro texto fica como está
        val outro = JSONObject().put("99", JSONObject().put("inicio", arr(t("PIN do passageiro", "qualquer", "tela"),
            t("Aperte o cinto", "qualquer", "tela")))).toString()
        assertNull(RideMarkers.migrate1112(outro))
    }

    @Test fun tercosDaTela() {
        assertTrue(RideMarkers.inZone(0.1f, Zone.SUPERIOR))
        assertFalse(RideMarkers.inZone(0.4f, Zone.SUPERIOR))
        assertTrue(RideMarkers.inZone(0.5f, Zone.CENTRO))
        assertFalse(RideMarkers.inZone(0.7f, Zone.CENTRO))
        assertTrue(RideMarkers.inZone(0.7f, Zone.INFERIOR))
        assertTrue(RideMarkers.inZone(1.3f, Zone.INFERIOR)) // botão do card que passa da janela
        assertTrue(RideMarkers.inZone(Float.NaN, Zone.QUALQUER))
        assertFalse(RideMarkers.inZone(Float.NaN, Zone.CENTRO))
        assertTrue(RideMarkers.inZone(Float.NaN, Zone.CENTRO, unknownAnywhere = true))
    }

    @Test fun configuracaoSalvaEPadrao() {
        val round = RideMarkers.parse(RideMarkers.DEFAULT_JSON)
        for (p in RideMarkers.PLATFORMS) for (s in Stage.values()) {
            assertEquals("$p $s", d.tests(p, s), round.tests(p, s))
            assertEquals(2, round.tests(p, s).size)
        }
        assertEquals(d.tests("99", Stage.FIM), RideMarkers.parse(null).tests("99", Stage.FIM))
        assertEquals(d.tests("Uber", Stage.ACEITE), RideMarkers.parse("{inválido").tests("Uber", Stage.ACEITE))
        // Só o início da 99 editado: o resto fica no padrão; o teste apagado fica desligado
        val json = JSONObject().put("99", JSONObject().put("inicio", org.json.JSONArray()
            .put(JSONObject().put("expr", "PIN do passageiro").put("zone", "qualquer").put("kind", "tela"))
            .put(JSONObject().put("expr", "").put("zone", "centro").put("kind", "tela")))).toString()
        val c = RideMarkers.parse(json)
        assertEquals("PIN do passageiro", c.tests("99", Stage.INICIO)[0].expr)
        assertTrue(c.tests("99", Stage.INICIO)[1].isEmpty)
        assertEquals(d.tests("99", Stage.ACEITE), c.tests("99", Stage.ACEITE))
        assertEquals(d.tests("inDrive", Stage.FIM), c.tests("indrive", Stage.FIM))
        assertNotNull(RideMarkers.match(c.tests("99", Stage.INICIO)[0], lines("Digite o PIN de Grasiela")))
    }

    @Test fun apareceSoQuandoSurge() {
        val e = RideMarkers.Edge(30_000L)
        assertTrue(e.rise("99|aceite|1", 0L))
        assertFalse(e.rise("99|aceite|1", 10_000L)) // mesma tela parada
        assertFalse(e.rise("99|aceite|1", 35_000L)) // ainda vista há 25 s
        assertTrue(e.rise("99|aceite|1", 70_000L)) // sumiu por mais de 30 s e voltou
        assertTrue(e.rise("Uber|aceite|1", 70_000L))
    }

    @Test fun someDaTela() {
        val g = RideMarkers.GoneTracker()
        assertNull(g.observe(false, 0L)) // nunca visto
        assertNull(g.observe(true, 1_000L))
        assertNull(g.observe(true, 2_000L))
        assertNull(g.observe(false, 2_500L)) // 1ª leitura sem o texto
        assertEquals(2_000L, g.observe(false, 3_600L)) // 2ª, 1 s depois: sumiu às 2 s
        assertNull(g.observe(false, 5_000L))
        // Estado conhecido decide (99: tela seguinte ao "Finalizar corrida")
        val k = RideMarkers.GoneTracker()
        k.observe(true, 0L)
        k.observe(true, 500L)
        assertNull(k.observe(false, 1_000L, known = false))
        assertNull(k.observe(false, 9_000L, known = false))
        assertEquals(500L, k.observe(false, 10_000L, known = true))
        // Visto em um quadro só: não era o botão (11/12 08:44, "Cobrar pagamento" do aviso de dinheiro no aceite)
        val flash = RideMarkers.GoneTracker()
        flash.observe(true, 0L)
        assertNull(flash.observe(false, 1_000L, known = true))
        assertNull(flash.observe(false, 5_000L, known = true)) // esquecido: não dispara depois
        flash.observe(true, 6_000L)
        flash.observe(true, 7_000L)
        assertEquals(7_000L, flash.observe(false, 8_000L, known = true))
        // Um quadro só, mas a tela seguinte só existe depois do fim (cobrança, avaliação): vale (14/12 09:52)
        val once = RideMarkers.GoneTracker()
        once.observe(true, 0L)
        assertNull(once.observe(false, 1_000L, known = false, strong = false))
        assertEquals(0L, once.observe(false, 3_000L, known = true, strong = true))
        // strong sem estado conhecido não confirma sozinho
        val noKnown = RideMarkers.GoneTracker()
        noKnown.observe(true, 0L)
        assertNull(noKnown.observe(false, 1_000L, known = false, strong = true))
        // Sumiu há mais de 3 min: não dá para afirmar
        val old = RideMarkers.GoneTracker(3 * 60_000L)
        old.observe(true, 0L)
        assertNull(old.observe(false, 4 * 60_000L, known = true))
    }

    /** O histórico do próprio Amigão lido pelo OCR (07/12 04:19) tinha "CORRIDA ACEITA" nos cards. */
    @Test fun telaDoAmigaoNaoVale() {
        val amigao = listOf("04:19 Carrie", "HISTÓRICO", "V1.5.55 (182)", "Todos Apps 1", "R$ 28,20 (99)", "CORRIDA ACEITA ÁREA DE RISCO",
            "qe longo no card: editar", "$/Hora: R$ 85/h", "9.2 km 20 min (Busca: 2.4km, Viagem: 6.8km)")
        assertTrue(OfferParser.isAmigaoScreen(amigao))
        assertFalse(OfferParser.isAmigaoScreen(listOf("Corrida aceita", "Chegue antes de 04:25", "Amigão")))
    }
}
