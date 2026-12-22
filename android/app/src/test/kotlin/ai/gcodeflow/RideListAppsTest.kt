package ai.gcodeflow

import ai.gcodeflow.TripDetailsParser.Line
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Random

/** Listas da Uber e do inDrive na conferência em lote (21/12): os prints mandados pelo motorista, linhas na posição das imagens. */
class RideListAppsTest {
    private fun ms(day: Int, h: Int, m: Int, s: Int = 0): Long = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, h, m, s) }.timeInMillis
    private val now = ms(21, 22, 30)

    private fun ln(text: String, x: Int, y: Int, h: Int = 24) = Line(text, x, y - h / 2, x + text.length * 12, y + h / 2)
    private fun shuffled(lines: List<Line>, seed: Long = 11) = lines.shuffled(Random(seed))

    // Linhas e posições como o OCR (ML Kit) leu os prints no emulador, com os erros dele ("°R. llha", "178 km", "l63 km")
    // Uber, imagem 1: o dia, a corrida das 15:45 inteira e a das 15:26 cortada no mapa
    private val uber1 = listOf(
        Line("SJOl26)", 381, 15, 451, 35),
        Line("22:03", 21, 18, 71, 33),
        Line("A 21/2–26/1", 401, 73, 511, 100),
        Line("Recurso", 183, 79, 253, 97),
        Line("Tipo", 34, 80, 74, 101),
        Line("seg., 21 de dez.", 47, 159, 207, 186),
        Line("R\$ 13,04", 105, 248, 185, 274),
        Line("15:45", 474, 287, 524, 304),
        Line("0", 40, 290, 50, 305),
        Line("Prioridade·13 min 10", 106, 289, 306, 307),
        Line("segundos 4.31 km", 105, 322, 265, 347),
        Line("9 R\$ 2,0O Preço dinâmico", 22, 368, 262, 390),
        Line("99", 449, 384, 469, 427),
        Line("A", 421, 424, 431, 439),
        Line("Guar R", 214, 479, 274, 504),
        Line("330", 52, 499, 82, 511),
        Line("taquaquecetuba", 326, 499, 466, 527),
        Line("Ferraz de", 360, 538, 450, 559),
        Line("°R. llha Comprida, DistritO-sede de Guarulhos -", 23, 579, 493, 600),
        Line("Guarulhos - SP, 07131-170, Brasil", 54, 609, 384, 630),
        Line("• Av. Salgado Filho, Centro - Guarulhos - SP,", 38, 642, 488, 666),
        Line("07115-000, Brasil", 54, 677, 224, 696),
        Line("R\$ 6,06", 106, 752, 176, 778),
        Line("15:26", 474, 791, 524, 808),
        Line("Uber X- 5 min 29 segundos", 113, 791, 363, 816),
        Line("178 km", 104, 828, 164, 847),
        Line("Aeroport", 449, 954, 529, 976),
        Line("Internaciona", 414, 981, 534, 996),
        Line("Praça Juscelino São Paulo (G", 251, 993, 531, 1021),
    )

    // Uber, imagem 2: sem o dia; no alto, os endereços da corrida das 15:26
    private val uber2 = listOf(
        Line("R. Anhumas, Vila São João Batista - Guarulhos", 48, 8, 498, 29),
        Line("SP 07134-060, Brasil", 47, 40, 247, 61),
        Line("• Rua Pedro Fernandes Biscaino, Morros -", 16, 77, 416, 98),
        Line("Guarulhos - SP, 07135-030, Brasil", 47, 109, 377, 130),
        Line("R\$ 14,45 ↑ Aumentou", 101, 187, 291, 214),
        Line("o", 34, 230, 44, 236),
        Line("15:12", 484, 227, 534, 245),
        Line("Uber X- 6 min 14 segundos", 100, 224, 350, 253),
        Line("l63 km", 99, 265, 159, 285),
        Line("9 R\$ 8,50 Preço dinâmico", 14, 310, 254, 335),
        Line("036/", 494, 374, 534, 392),
        Line("RDIM-", 19, 396, 69, 418),
        Line("Aeroporto", 358, 443, 448, 461),
        Line("Internacional de", 330, 464, 490, 488),
        Line("São Paulo (GRU)", 328, 490, 478, 508),
        Line("Estrada dos Moraes, Morros - Guarulhos - SP", 48, 528, 478, 549),
        Line("07134-290, Brasil", 47, 560, 217, 581),
        Line("• Rua Anhumas, Morros - Guarulhos - SP,", 16, 597, 406, 618),
        Line("07134-060, Brasil", 47, 629, 217, 649),
        Line("Fim das atividades durante 21- 26 de dez.", 22, 716, 432, 737),
        Line("de 2026", 227, 754, 297, 775),
        Line("9 Editar período", 199, 824, 359, 855),
        Line("63", 399, 933, 419, 946),
        Line("GE", 23, 937, 43, 988),
        Line("G", 240, 975, 250, 988),
        Line("Entrada", 350, 975, 420, 990),
        Line("Menu", 472, 975, 512, 990),
        Line("Página ini.. Descuba", 5, 975, 205, 994),
    )

    // inDrive, imagem 3: hora do fim e valor sem a taxa de 1%; o "99" flutuante cobre o valor das 02:01
    private val inDrive = listOf(
        Line("22:06 O DO", 53, 13, 153, 31),
        Line("Histórico de pedidos", 66, 136, 266, 166),
        Line("o", 456, 204, 466, 221),
        Line("Corridas urbanas", 210, 219, 370, 235),
        Line("Todos", 109, 220, 159, 235),
        Line("21 Dec", 52, 301, 112, 319),
        Line("Armarinhos Fernando", 148, 364, 338, 377),
        Line("Rua Doutor Artur Bernardes, 3...", 149, 392, 469, 412),
        Line("R\$ 15,82", 406, 427, 486, 451),
        Line("16:33", 148, 432, 198, 448),
        Line("Rua Samuel Libório de Ávila, 419", 149, 508, 469, 525),
        Line("Rua Pauapixuna", 149, 539, 289, 559),
        Line("07:31", 149, 578, 199, 595),
        Line("R\$ 23,73", 402, 577, 482, 598),
        Line("20 Dec", 52, 652, 112, 671),
        Line("Rua Açucena 951", 149, 716, 299, 732),
        Line("Rua Friedrich Von Voith, 1972", 149, 744, 439, 764),
        Line("02:01", 149, 783, 199, 800),
        Line("R", 406, 780, 416, 805),
        Line("99", 427, 781, 447, 819),
        Line("Rua Gilberto Sabino 214", 149, 862, 379, 874),
        Line("Praça Duque de Caxias", 149, 890, 359, 911),
        Line("01:14", 148, 929, 198, 946),
        Line("R\$ 43,00", 397, 928, 477, 949),
        Line("Casa Fluida", 147, 1007, 257, 1022),
    )
    private fun rows(j: RideList99.Joined) = j.rides.map { listOf(it.at, it.price, it.pickup, it.dropoff) }

    private val uberJoined by lazy {
        RideListApps.join(listOf(RideListApps.parseUber(shuffled(uber1), 1023, now), RideListApps.parseUber(shuffled(uber2), 1023, now)))
    }
    private val inDriveJoined by lazy { RideListApps.join(listOf(RideListApps.parseInDrive(shuffled(inDrive), 1023, now))) }

    @Test fun reconheceCadaLista_eDeixaADa99ComOLeitorDela() {
        assertEquals(RideListApps.UBER, RideListApps.detect(uber1))
        assertEquals(RideListApps.UBER, RideListApps.detect(uber2))
        assertEquals(RideListApps.INDRIVE, RideListApps.detect(inDrive))
        val list99 = listOf(ln("< Histórico de corridas", 38, 90), ln("21/12/2026 11:35", 52, 352), ln("Ganhos pagos no app", 60, 393), ln("R$13,90 >", 339, 441))
        assertNull(RideListApps.detect(list99))
        assertNull(RideListApps.detect(listOf(ln("Configurações", 20, 20), ln("Conta", 20, 60))))
    }

    @Test fun uber_doisPrints_aCorridaCortadaJuntaOsEnderecos_eODiaPassaParaOPrintDeBaixo() {
        assertEquals(listOf(
            listOf(ms(21, 15, 45), 13.04, "R. Ilha Comprida, Distrito-sede de Guarulhos, Guarulhos - SP", "Av. Salgado Filho, Centro, Guarulhos - SP"),
            // O mapa ("Praça Juscelino") não vira endereço: o do print de baixo entra no lugar
            listOf(ms(21, 15, 26), 6.06, "R. Anhumas, Vila São João Batista, Guarulhos - SP", "Rua Pedro Fernandes Biscaino, Morros, Guarulhos - SP"),
            listOf(ms(21, 15, 12), 14.45, "Estrada dos Moraes, Morros, Guarulhos - SP", "Rua Anhumas, Morros, Guarulhos - SP"),
        ), rows(uberJoined))
        assertEquals(0, uberJoined.lost)
        // Distância e duração da viagem, arredondada ("13 min 10 segundos" com a hora no meio da quebra)
        assertEquals(listOf(4.31, 1.78, 1.63), uberJoined.rides.map { it.tripKm })
        assertEquals(listOf(13, 5, 6), uberJoined.rides.map { it.tripMin })
        assertEquals(listOf(false, false, true), uberJoined.rides.map { it.raised })
        assertTrue(uberJoined.rides.all { it.app == RideListApps.UBER })
    }

    @Test fun uber_aOrdemDosPrintsNaoMuda_eOMesmoPrintDuasVezesNaoDuplica() {
        val p1 = RideListApps.parseUber(uber1, 1023, now)
        val p2 = RideListApps.parseUber(uber2, 1023, now)
        assertEquals(rows(uberJoined), rows(RideListApps.join(listOf(p2, p1))))
        assertEquals(rows(uberJoined), rows(RideListApps.join(listOf(p1, p2, p1))))
        // Ida e volta pela tela
        assertEquals(rows(uberJoined), rows(RideListApps.join(listOf(p1, p2).map { RideListApps.fromJson(RideListApps.toJson(it)) }.also { l ->
            assertTrue(l.all { RideListApps.isAppPage(RideListApps.toJson(it)) })
        })))
        assertFalse(RideListApps.isAppPage(RideList99.toJson(RideList99.Page(null, emptyList()))))
    }

    @Test fun uber_soOPrintDeBaixo_semDia_ficaDeFora() {
        val j = RideListApps.join(listOf(RideListApps.parseUber(uber2, 1023, now)))
        assertTrue(j.rides.isEmpty())
        // A corrida das 15:12, sem dia, e os endereços do alto, sem dono
        assertEquals(2, j.lost)
    }

    @Test fun inDrive_horaDoFim_valorSemATaxa_eOValorCobertoPeloBotaoDa99() {
        assertEquals(listOf(
            listOf(ms(21, 16, 33), 15.82, "Armarinhos Fernando", "Rua Doutor Artur Bernardes"),
            listOf(ms(21, 7, 31), 23.73, "Rua Samuel Libório de Ávila, 419", "Rua Pauapixuna"),
            listOf(ms(20, 2, 1), null, "Rua Açucena 951", "Rua Friedrich Von Voith, 1972"),
            listOf(ms(20, 1, 14), 43.0, "Rua Gilberto Sabino 214", "Praça Duque de Caxias"),
        ), rows(inDriveJoined))
        assertTrue(inDriveJoined.rides.all { it.app == RideListApps.INDRIVE && it.tripKm == null })
    }

    @Test fun uber_distanciaSemOPontoDoOcr() {
        assertEquals(1.78, RideListApps.uberKm("178")!!, 0.001)
        assertEquals(1.63, RideListApps.uberKm("l63")!!, 0.001)
        assertEquals(4.31, RideListApps.uberKm("4.31")!!, 0.001)
        assertEquals(12.4, RideListApps.uberKm("12,4")!!, 0.001)
        assertEquals(12.0, RideListApps.uberKm("12")!!, 0.001)
        // Letras trocadas pelo OCR no endereço
        assertEquals("R. Ilha Comprida, Distrito-sede de Guarulhos, Guarulhos - SP",
            RideListApps.address(listOf("R. llha Comprida, DistritO-sede de Guarulhos -", "Guarulhos - SP, 07131-170, Brasil")))
    }

    @Test fun inDrive_numeroCortadoPelaTelaSai_aRuaFica() {
        assertEquals("Rua Doutor Artur Bernardes", RideListApps.uncut("Rua Doutor Artur Bernardes, 3..."))
        assertEquals("Rua Doutor Artur Bernardes", RideListApps.uncut("Rua Doutor Artur Bernardes, 34…"))
        assertEquals("Rua Pauapixuna", RideListApps.uncut("Rua Pauapixuna"))
    }

    @Test fun diaSemAno_nuncaNoFuturo() {
        assertEquals(ms(21, 0, 0), RideListApps.dayStart(21, 12, now))
        // Em janeiro, "28 Dec" é do ano anterior
        val jan = Calendar.getInstance().apply { clear(); set(2027, Calendar.JANUARY, 2, 10, 0) }.timeInMillis
        assertEquals(ms(28, 0, 0), RideListApps.dayStart(28, 12, jan))
        assertNull(RideListApps.dayStart(31, 11, now))
    }

    // ------------------------------------------------------------------ valor bruto do inDrive

    @Test fun inDrive_valorDaListaVoltaAoOferecido() {
        assertEquals(24.0, RideList99.grossInDrive(23.73), 0.001)
        assertEquals(16.0, RideList99.grossInDrive(15.82), 0.001)
        // Taxa normal: a lista mostra o valor inteiro
        assertEquals(43.0, RideList99.grossInDrive(43.0), 0.001)
        assertEquals(43.0, RideList99.grossInDrive(43.00), 0.001)
    }

    // ------------------------------------------------------------------ conferência com os cards

    private fun card(src: String, at: Long, price: Double, pickup: String?, drop: String?, block: JSONObject.() -> Unit = {}): JSONObject = JSONObject()
        .put("time", at).put("source", src).put("entryType", "offer").put("accepted", true).put("acceptedAt", at).put("price", price)
        .put("tripStartedAt", at + 4 * 60_000L).put("tripEndedAt", at + 18 * 60_000L).put("pickupMin", 4).put("tripMin", 14).put("pickupKm", 1.0).put("tripKm", 4.3)
        .put("pickupAddress", pickup ?: JSONObject.NULL).put("dropoffAddress", drop ?: JSONObject.NULL).apply(block)

    private fun review(arr: List<JSONObject>, j: RideList99.Joined) =
        RideList99.review(JSONArray(arr.sortedByDescending { it.optLong("time") }), j, JSONArray(), emptySet()) { Store.minutesFromStamps(it) }

    /** Os cards do inDrive de 21/12 (já com a taxa de 1% da correção). */
    private val inDriveCards = listOf(
        card("inDrive", ms(21, 16, 17, 26), 16.0, "Armarinhos Fernando (Praça Tereza Cristina - Centro, Guarulhos - SP)",
            "Rua Doutor Artur Bernardes, 348 (Jardim Santa Francisca, Guarulhos - SP)") {
            put("tripStartedAt", ms(21, 16, 30, 34)); put("tripEndedAt", ms(21, 16, 33, 46)); put("feePct", 1.0); put("tripKm", 0); put("tripMin", 0)
        },
        card("inDrive", ms(21, 7, 10, 1), 24.0, "Rua Samuel Libório de Ávila, 419 (Jardim Adriana, Guarulhos - SP)", "Rua Pauapixuna (Picanço, Guarulhos - SP)") {
            put("tripStartedAt", ms(21, 7, 21, 16)); put("tripEndedAt", ms(21, 7, 31, 46)); put("feePct", 1.0); put("tripKm", 0); put("tripMin", 0)
        },
    )

    @Test fun inDrive_acharOCardPelaHoraDoFim_eOValorSemATaxaConfere() {
        val v = review(inDriveCards, inDriveJoined)
        val mine = v.items.filter { it.ride.at >= ms(21, 0, 0) }
        assertEquals(inDriveCards.map { it.getLong("time") }, mine.map { it.card!!.getLong("time") })
        // R$ 23,73 na lista = R$ 24 oferecido menos a taxa: nada a mudar no valor
        assertTrue(mine.all { i -> i.changes.none { it.key == "price" } })
        // Endereço com número (ou o nome do lugar) no card não é trocado pela rua sem número da lista
        assertTrue(mine.all { i -> i.changes.none { it.key == "pickupAddress" || it.key == "dropoffAddress" } })
        // As de 20/12 não têm card: aparecem para criar, com o valor oferecido e a hora do fim
        val new = v.items.filter { it.state == "new" }
        assertEquals(listOf(ms(20, 2, 1), ms(20, 1, 14)), new.map { it.ride.at })
        val create = new.last().changes.single { it.key == "create" }
        assertTrue(create.after.contains("R$ 43,00"))
        @Suppress("UNCHECKED_CAST") val ready = create.value as Map<String, Any?>
        assertEquals(RideListApps.INDRIVE, ready["source"])
        assertEquals(true, ready["ended"])
    }

    @Test fun inDrive_valorDoCardBemDiferente_viraPropostaParaConferir() {
        val other = listOf(JSONObject(inDriveCards[1].toString()).put("price", 30.0))
        val c = review(other, inDriveJoined).items.first { it.card != null }.changes.single { it.key == "price" }
        assertEquals("R$ 24,00", c.after)
        assertFalse(c.sure)
    }

    /** Os cards da Uber de 21/12 como estavam antes da correção. */
    private val uberCards = listOf(
        card("Uber", ms(21, 15, 47, 2), 13.04, "R. Ilha Comprida, 120, Distrito-sede de Guarulhos, Guarulhos - SP", "Av. Salgado Filho, 1000, Centro, Guarulhos - SP") {
            put("tripKm", 4.3); put("tripMin", 13)
        },
        card("Uber", ms(21, 15, 27, 33), 6.06, "Condomínio Ilhas Gregas, R. Anhumas, 489, Vila São João Batista, Guarulhos - SP",
            "Rua Pedro Fernandes Biscaino, 235, Morros, Guarulhos - SP") { put("tripKm", 1.9); put("tripMin", 6) },
        // Sem endereço lido
        card("Uber", ms(21, 15, 13, 40), 14.45, null, null) { put("tripKm", 1.63); put("tripMin", 6) },
    )

    @Test fun uber_kmETempoDaLista_eONumeroDoCardFica() {
        val v = review(uberCards, uberJoined)
        assertEquals(uberCards.map { it.getLong("time") }, v.items.map { it.card!!.getLong("time") })
        assertTrue(v.items.all { i -> i.changes.none { it.key == "price" } })
        // 15:26: "5 min 29 segundos · 1.78 km"
        val trip = v.items[1].changes.single { it.key == "listTrip" }
        assertEquals("1,9 km · 6 min", trip.before)
        assertEquals("1,78 km · 5 min", trip.after)
        assertEquals(listOf(1.78, 5), trip.value)
        assertTrue(trip.sure)
        // Card que já confere: nada a propor
        assertTrue(v.items[2].changes.none { it.key == "listTrip" })
        // A lista sem número só completa: o número do card continua
        for (i in v.items.take(2)) for (c in i.changes.filter { it.key.endsWith("Address") }) assertTrue(c.after, Regex("""\d""").containsMatchIn(c.after))
    }

    @Test fun uber_cardSemEndereco_ficaComARuaDaLista_eONumeroEOpcional() {
        val i = review(uberCards, uberJoined).items[2]
        val pick = i.changes.single { it.key == "pickupAddress" }
        assertNull(pick.before)
        assertEquals("Estrada dos Moraes, Morros, Guarulhos - SP", pick.after)
        assertTrue(pick.sure)
        val ask = i.asks.single { it.key == "pickupAddress" }
        assertTrue(ask.optional)
        assertEquals(RideListApps.UBER, ask.app)
        assertNotNull(ask.street)
        assertTrue(i.asks.single { it.key == "dropoffAddress" }.optional)
    }

    @Test fun uber_aplicar_kmETempoDaListaMarcados() {
        val o = JSONObject(uberCards[1].toString())
        assertTrue(RideList99.applyTo(o, mapOf("listTrip" to listOf(1.78, 5)), 1L))
        assertEquals(1.78, o.getDouble("tripKm"), 0.001)
        assertEquals(5, o.getInt("tripMin"))
        assertEquals("lista", o.getString("kmVia"))
        assertEquals("lista", o.getString("minutesVia"))
    }

    // ------------------------------------------------------------------ taxa do inDrive

    @Test fun taxaDaOferta_leituraAcimaDaNormalEO1PorCentoMalLido() {
        assertEquals(1.0, Store.offerFeePct("inDrive", listOf("Pagamento do serviço 19%"))!!, 0.001)
        assertEquals(1.0, Store.offerFeePct("inDrive", listOf("Pagamento do serviço 1%"))!!, 0.001)
        assertNull(Store.offerFeePct("Uber", listOf("Pagamento do serviço 1%")))
        assertNull(Store.offerFeePct("inDrive", listOf("R$ 24")))
    }
}
