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

/** Conferência dos cards da 99 pela lista "Histórico de corridas" (21/12): os quatro prints mandados pelo motorista. */
class RideList99Test {
    private fun ms(day: Int, h: Int, m: Int, s: Int = 0): Long = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, h, m, s) }.timeInMillis

    /** Linha com o centro em [y] e a altura do texto do endereço nesses prints. */
    private fun ln(text: String, x: Int, y: Int, h: Int = 24) = Line(text, x, y - h / 2, x + text.length * 12, y + h / 2)

    private fun shuffled(lines: List<Line>, seed: Long = 7) = lines.shuffled(Random(seed))

    // As linhas e a altura delas vêm das imagens; o desenho do endereço o OCR lê como "O", e nem sempre
    private val print1 = listOf(
        ln("12:37", 24, 24), ln("91", 492, 24, 18), ln("< Histórico de corridas", 38, 90, 28), ln("Corridas", 28, 185, 32), ln("Entregas", 202, 185, 32),
        ln("A15/12-21/12 v", 34, 264), ln("Taxas v", 255, 264), ln("Pagamento v", 380, 264),
        ln("21/12/2026 11:35", 52, 352), ln("s Ganhos pagos no app", 60, 393), ln("A Pop", 58, 441, 30), ln("SN91", 100, 412, 9), ln("R$13,90 >", 339, 441, 30),
        ln("O Rua Granito, Vila União,", 57, 500), ln("Guarulhos - SP", 88, 531), ln("O Avenida Silvestre Pires de Freitas", 57, 576), ln("- Jardim Paraiso, Guarulhos - SP", 88, 607),
        ln("O Pago", 54, 686), ln("21/12/2026 10:25", 52, 781), ln("Ganhos pagos no app", 96, 822), ln("A Pop", 58, 870, 30), ln("R$70,80 >", 334, 870, 30),
        ln("O Rua Mar de Rosas, Conjunto", 57, 929), ln("Promorar Sapopemba, São Paul...", 88, 960), ln("O Estrada das Furnas, Jardim", 57, 1005), ln("Bananal, Guarulhos - SP", 88, 1036),
    )
    private val print2 = listOf(
        ln("Pago", 77, 37), ln("21/12/2026 10:14", 48, 125), ln("Ganhos pagos no app", 90, 163), ln("Pop", 90, 208, 28), ln("R$10,20 >", 315, 208, 28),
        ln("Rua Jonas Ranter, Conjunto Hab.", 82, 263), ln("Barreira Grande, São Paulo - SP", 82, 292), ln("Rua Rochedo de Minas, Jardim", 82, 334), ln("Sao Gabriel, São Paulo - SP", 82, 363),
        ln("Pago", 77, 435), ln("21/12/2026 09:48", 48, 523), ln("Ganhos pagos no app", 90, 562), ln("Pop", 90, 606, 28), ln("R$12,00 >", 315, 606, 28),
        ln("O 823 , Vila Antonieta, São Paulo -", 52, 661), ln("SP", 82, 690), ln("O 823 , Vila Antonieta, São Paulo -", 52, 731), ln("SP", 82, 760),
        ln("Pago", 77, 833), ln("21/12/2026 09:11", 48, 921), ln("Ganhos pagos no app", 90, 960), ln("Pop", 90, 1004, 28), ln("R$20,90 >", 308, 1004, 28),
    )
    private val print3 = listOf(
        ln("O Rua Alto Jardim, Fazenda da", 54, 27), ln("Juta, São Paulo - SP", 84, 56), ln("O Av. Aricanduva, Aricanduva, São", 54, 97), ln("Paulo - SP", 84, 126), ln("Pago", 79, 198),
        ln("21/12/2026 09:03", 50, 285), ln("Ganhos pagos no app", 91, 323), ln("Pop", 91, 368, 28), ln("R$8,80 >", 324, 368, 28),
        ln("Rua São José do Divino, Jardim", 84, 422), ln("Tiete, São Paulo - SP", 84, 450), ln("448 , Cidade São Mateus, São", 84, 492), ln("Paulo - SP", 84, 520), ln("Pago", 79, 593),
        ln("21/12/2026 08:31", 50, 680), ln("Ganhos pagos no app", 91, 718), ln("Pop", 91, 762, 28), ln("R$16,50 >", 313, 762, 28),
        ln("Rua Augusto de Mendonça, Vila", 84, 816), ln("Dalila, São Paulo - SP", 84, 844), ln("Rua José Maria Ferreira Santos,", 84, 886), ln("Jardim Nove de Julho, São Paul...", 84, 914), ln("Pago", 79, 987),
    )
    private val print4 = listOf(
        ln("21/12/2026 07:45", 39, 32, 20), ln("Ganhos pagos no app", 72, 63, 20), ln("Pop", 72, 99, 24), ln("R$74,90 >", 253, 99, 24),
        ln("O Avenida Benjamin Harris", 42, 143, 20), ln("Hunicutt, Jardim Adriana, Guaru...", 66, 167, 20), ln("O Rua Pais de Linhares, Jardim", 42, 201, 20), ln("Maringa, São Paulo - SP", 66, 225, 20), ln("Pago", 62, 285, 20),
        ln("21/12/2026 07:34", 39, 357, 20), ln("Ganhos pagos no app", 72, 388, 20), ln("Pop", 72, 425, 24), ln("R$9,50 >", 264, 425, 24),
        ln("Rua Teresa Caseiro, Jardim Ema,", 66, 469, 20), ln("Guarulhos - SP", 66, 492, 20), ln("Hunnicutt, Vila Rio de Janeiro,", 66, 527, 20), ln("Guarulhos - SP,", 66, 550, 20), ln("Pago", 62, 610, 20),
    )

    private fun pages(vararg prints: Pair<List<Line>, Int>) = prints.map { (l, h) -> RideList99.parse(shuffled(l), h) }

    private val expected = listOf(
        listOf(ms(21, 11, 35), 13.9, "Rua Granito, Vila União, Guarulhos - SP", "Avenida Silvestre Pires de Freitas - Jardim Paraiso, Guarulhos - SP"),
        listOf(ms(21, 10, 25), 70.8, "Rua Mar de Rosas, Conjunto Promorar Sapopemba, São Paulo - SP", "Estrada das Furnas, Jardim Bananal, Guarulhos - SP"),
        listOf(ms(21, 10, 14), 10.2, "Rua Jonas Ranter, Conjunto Hab. Barreira Grande, São Paulo - SP", "Rua Rochedo de Minas, Jardim Sao Gabriel, São Paulo - SP"),
        listOf(ms(21, 9, 48), 12.0, "823, Vila Antonieta, São Paulo - SP", "823, Vila Antonieta, São Paulo - SP"),
        listOf(ms(21, 9, 11), 20.9, "Rua Alto Jardim, Fazenda da Juta, São Paulo - SP", "Av. Aricanduva, Aricanduva, São Paulo - SP"),
        listOf(ms(21, 9, 3), 8.8, "Rua São José do Divino, Jardim Tiete, São Paulo - SP", "448, Cidade São Mateus, São Paulo - SP"),
        listOf(ms(21, 8, 31), 16.5, "Rua Augusto de Mendonça, Vila Dalila, São Paulo - SP", "Rua José Maria Ferreira Santos, Jardim Nove de Julho, São Paulo - SP"),
        listOf(ms(21, 7, 45), 74.9, "Avenida Benjamin Harris Hunicutt, Jardim Adriana, Guarulhos - SP", "Rua Pais de Linhares, Jardim Maringa, São Paulo - SP"),
        listOf(ms(21, 7, 34), 9.5, "Rua Teresa Caseiro, Jardim Ema, Guarulhos - SP", "Hunnicutt, Vila Rio de Janeiro, Guarulhos - SP"),
    )

    private fun rows(j: RideList99.Joined) = j.rides.map { listOf(it.at, it.price, it.pickup, it.dropoff) }

    @Test fun osQuatroPrintsDao9Corridas_inclusiveAPartidaEntreDuasImagens() {
        val j = RideList99.join(pages(print1 to 1076, print2 to 1037, print3 to 1037, print4 to 652))
        assertEquals(expected, rows(j))
        assertEquals(0, j.lost)
        assertTrue(j.rides.all { it.status == "Pago" && it.cash == false })
        assertEquals(237.5, j.rides.sumOf { it.price!! }, 0.001)
    }

    @Test fun aOrdemEmQueOSistemaEntregaOsPrintsNaoImporta() {
        val a = RideList99.join(pages(print4 to 652, print2 to 1037, print1 to 1076, print3 to 1037))
        assertEquals(expected, rows(a))
        // Pela ida e volta à tela do app também não muda nada
        val b = RideList99.join(pages(print3 to 1037, print1 to 1076, print4 to 652, print2 to 1037).map { RideList99.fromJson(RideList99.toJson(it)) })
        assertEquals(expected, rows(b))
    }

    @Test fun printRepetidoOuComSobraDeRolagemNaoDuplicaCorrida() {
        val j = RideList99.join(pages(print1 to 1076, print2 to 1037, print2 to 1037, print3 to 1037, print4 to 652, print1 to 1076))
        assertEquals(expected, rows(j))
        // Rolagem com sobra: o segundo print começa nos endereços que o primeiro já mostrava
        val over = listOf(ln("O Rua Mar de Rosas, Conjunto", 57, 27), ln("Promorar Sapopemba, São Paul...", 88, 58), ln("O Estrada das Furnas, Jardim", 57, 103), ln("Bananal, Guarulhos - SP", 88, 134), ln("Pago", 84, 214)) +
            print2.drop(1).map { it.copy(top = it.top + 180, bottom = it.bottom + 180) }
        val k = RideList99.join(pages(print1 to 1076, over to 1217, print3 to 1037, print4 to 652))
        assertEquals(expected, rows(k))
    }

    @Test fun printDoMeioFaltando_aCorridaSemDataFicaDeFora_eEAvisada() {
        val j = RideList99.join(pages(print1 to 1076, print3 to 1037))
        // O topo do 3º print é a corrida das 09:11, cuja data ficou no print que falta: não pode virar endereço da das 10:25
        assertEquals(1, j.lost)
        assertEquals(listOf(expected[0], expected[1], expected[5], expected[6]), rows(j))
    }

    /** Print real das 14:09 de 21/12 (590 × 1280), com a barra da tela, o topo fixo e a data cortada no fim. */
    private val print1409 = listOf(
        ln("14:09 O", 28, 30, 18), ln("Histórico de corridas", 105, 102, 24), ln("Corridas Entregas", 28, 207, 30), ln("A15/12-21/12", 38, 294, 22), ln("Taxas v", 278, 294, 22), ln("Pagamento v", 415, 294, 22),
        ln("OPago", 58, 384, 22), ln("21/12/2026 07:34", 56, 489, 22), ln("Ganhos pagos no app", 105, 534, 22), ln("A Pop", 62, 587, 28), ln("R${'$'}9.50 >", 382, 587, 28),
        ln("O Rua Teresa Caseiro, Jardim Ema,,", 62, 652, 24), ln("Guarulhos - SP", 96, 685, 24), ln("O Hunnicutt, Vila Rio de Janeiro,,", 62, 735, 24), ln("Guarulhos - SP,,", 96, 769, 24), ln("O Pago", 58, 855, 22),
        ln("21/12/2026 06:56", 56, 960, 22), ln("${'$'} Ganhos pagOs no app", 62, 1005, 22), ln("Recompensa", 105, 1058, 28), ln("R${'$'}51,42 >", 372, 1058, 28), ln("OPago", 58, 1148, 22),
        ln("20/12/2026 14:33", 56, 1246, 14),
    )

    @Test fun recompensaNaListaNaoViraCorrida() {
        val j = RideList99.join(pages(print1409 to 1280))
        assertEquals(listOf(ms(21, 7, 34), ms(21, 6, 56)), j.rides.map { it.at })
        val (ride, reward) = j.rides
        assertEquals(listOf(9.5, "Rua Teresa Caseiro, Jardim Ema, Guarulhos - SP", "Hunnicutt, Vila Rio de Janeiro, Guarulhos - SP", null), listOf(ride.price, ride.pickup, ride.dropoff, ride.extra))
        assertEquals(listOf(51.42, null, null, "Recompensa", "Pago"), listOf(reward.price, reward.pickup, reward.dropoff, reward.extra, reward.status))
        // Pela ida e volta à tela, e cortada entre dois prints
        val back = pages(print1409 to 1280).map { RideList99.fromJson(RideList99.toJson(it)) }
        assertEquals(j.rides, RideList99.join(back).rides)
        val cut = pages(print1409.filter { it.top < 1000 } to 1010, listOf(ln("Recompensa", 105, 40, 28), ln("R${'$'}51,42 >", 372, 40, 28), ln("Pago", 90, 130, 22), ln("20/12/2026 14:33", 56, 240, 22)) to 260)
        assertEquals("Recompensa", RideList99.join(cut).rides.single { it.at == ms(21, 6, 56) }.extra)
    }

    @Test fun recompensaContaNoDiaEmQueFoiConquistada() {
        val j = RideList99.join(pages(print1409 to 1280))
        val completa = Store.bonusCardJson(ms(20, 14, 47), "99", 51.22, "Campanha 99 · Completa: 9 corridas, garantido R${'$'} 161,00, ganho R${'$'} 109,78 (estimado; confira o valor na 99)")
            .put("campaign99Completa", 1).put("campaign99Auto", 51.22)
        fun item(vararg bonus: JSONObject) = review(cards + bonus, j).items.single { it.state == "extra" }
        // Estimado: a lista mostra quanto a 99 pagou, e o valor vai para o card de 20/12
        val i = item(completa)
        val c = i.changes.single()
        assertEquals(listOf("paid", "Bônus de 20/12", "R${'$'} 51,22", "R${'$'} 51,42", true), listOf(c.key, c.label, c.before, c.after, c.sure))
        val o = JSONObject(completa.toString())
        assertTrue(RideList99.applyTo(o, mapOf("at" to ms(21, 6, 56), "paid" to 51.42), ms(21, 18, 0)))
        assertEquals(51.42, o.getDouble("price"), 0.001)
        assertTrue(o.getString("note").endsWith("(pago pela 99 em 21/12)"))
        // Já acertado, ou lançado à mão com o mesmo valor: só informa
        assertTrue(item(o).changes.isEmpty())
        assertTrue(item(o).note!!, item(o).note!!.contains("bônus de 20/12"))
        assertTrue(item(Store.bonusCardJson(ms(20, 15, 0), "99", 51.42, "Completa")).note!!.contains("bônus de 20/12"))
        assertTrue(item(Store.bonusCardJson(ms(21, 12, 0), "99", 51.42, "Recompensas do dia")).note!!.contains("bônus deste dia"))
        // Nada parecido no Amigão: nunca vira corrida nem é criado sozinho
        val none = item()
        assertTrue(none.changes.isEmpty() && none.card == null && !none.sure)
        assertTrue(none.note!!.startsWith("Não é corrida"))
    }

    @Test fun printQueNaoEALista_naoViraCorrida() {
        val home = listOf(ln("12:40", 24, 24), ln("Você está online", 60, 90), ln("Buscando corridas", 60, 130), ln("Rua das Flores, 12", 60, 300))
        assertEquals(RideList99.Page(null, emptyList()), RideList99.parse(home, 1076))
        assertEquals(RideList99.Page(null, emptyList()), RideList99.parse(emptyList(), 1076))
    }

    // Leitura real do print da 99 no emulador (21/12): o OCR repetiu o "ã" nos dois endereços da corrida das 09:03
    @Test fun letraAcentuadaRepetidaPeloOcr_saiUmaVezSo() {
        val p = listOf(
            ln("21/12/2026 09:03", 50, 285), ln("Ganhos pagos no app", 91, 323), ln("Pop", 91, 368, 28), ln("R$8,80 >", 324, 368, 28),
            ln("Rua São José do Divino, Jardim", 84, 422), ln("Tiete, Sãão Paulo - SP", 84, 450), ln("448 , Cidade Sa\u0303a\u0303o Mateus, Sãão", 84, 492),
            ln("Paulo - SP", 84, 520), ln("Pago", 79, 593),
        )
        val r = RideList99.join(listOf(RideList99.parse(shuffled(p, 5), 700))).rides.single()
        assertEquals("Rua São José do Divino, Jardim Tiete, São Paulo - SP", r.pickup)
        assertEquals("448, Cidade São Mateus, São Paulo - SP", r.dropoff)
        assertEquals("Rua São José do Divino, 69, Jardim Tiete, São Paulo - SP", CardAddress.tidy("Rua São José do Divino, 69, Jardim Tiete, Sãão Paulo - SP"))
        assertEquals("Avenida Paulista, 1000, Bela Vista, São Paulo - SP", CardAddress.undouble("Avenida Paulista, 1000, Bela Vista, São Paulo - SP"))
    }

    @Test fun dinheiroCanceladaEAcentosTrocadosPeloOcr() {
        val p = listOf(
            ln("20/12/2026 14:33", 52, 40), ln("s Ganhos pagos em dinheiro", 60, 81), ln("A Pop", 58, 129, 30), ln("R$12,60 >", 339, 129, 30),
            ln("O Rua Dourado, Vila operária,, Guarulhos - SP", 57, 188), ln("O Rua Falcão Dourado, Parque", 57, 233), ln("Continental IV, Guarulhos - SP", 88, 264), ln("OPedido finalizado", 54, 344),
            ln("2O/12/2026 14:1O", 52, 440), ln("Ganhos pagos no app", 96, 481), ln("Pop", 96, 529, 30), ln("RS5,OO >", 339, 529, 30),
            ln("O Rua Michele, Vila Bremen, Guarulhos - SP", 57, 588), ln("O Rua Dr. José Waldir Carrara,", 57, 633), ln("Jardim Palmira, Guarulhos - SP", 88, 664), ln("Cancelada pelo passageiro", 84, 744),
        )
        val r = RideList99.join(listOf(RideList99.parse(shuffled(p, 3), 800))).rides
        assertEquals(true, r[0].cash)
        assertEquals("Pedido finalizado", r[0].status)
        assertEquals("Rua Dourado, Vila operária, Guarulhos - SP", r[0].pickup)
        assertEquals("Rua Falcão Dourado, Parque Continental IV, Guarulhos - SP", r[0].dropoff)
        assertEquals(12.6, r[0].price!!, 0.001)
        // Endereço de uma linha só, sem vão para comparar: o desenho e o "- SP" separam
        assertEquals(ms(20, 14, 10), r[1].at)
        assertEquals("Rua Michele, Vila Bremen, Guarulhos - SP", r[1].pickup)
        assertEquals("Rua Dr. José Waldir Carrara, Jardim Palmira, Guarulhos - SP", r[1].dropoff)
        assertTrue(r[1].canceled)
        assertFalse(r[0].canceled)
    }

    @Test fun printComprido_lidoEmPedacos_ficaIgualAoInteiro() {
        val whole = print2
        val tile = 600; val step = 480
        val tiles = listOf(0, step).map { y ->
            y to whole.filter { it.bottom > y && it.top < y + tile }.map { l ->
                // A linha encostada no corte sai mutilada no pedaço
                val cut = l.top < y || l.bottom > y + tile
                l.copy(text = if (cut) l.text.take(4) + "~" else l.text, top = maxOf(l.top, y) - y, bottom = minOf(l.bottom, y + tile) - y)
            }
        }
        val joined = RideList99.joinTiles(tiles, tile, 1037, margin = 8)
        assertEquals(whole.map { it.text }.sorted(), joined.map { it.text }.sorted())
        assertEquals(RideList99.parse(whole, 1037), RideList99.parse(joined, 1037))
    }

    // ------------------------------------------------------------------ casamento com os cards

    private fun card(at: Long, price: Double, pickup: String?, drop: String?, block: JSONObject.() -> Unit = {}): JSONObject = JSONObject()
        .put("time", at).put("source", "99").put("entryType", "offer").put("accepted", true).put("acceptedAt", at).put("price", price)
        .put("tripStartedAt", at + 5 * 60_000L).put("tripEndedAt", at + 20 * 60_000L).put("pickupMin", 5).put("tripMin", 15).put("pickupKm", 1.0).put("tripKm", 5.0)
        .put("pickupAddress", pickup ?: JSONObject.NULL).put("dropoffAddress", drop ?: JSONObject.NULL).apply(block)

    /** Os cards de 21/12 como ficam depois da correção do histórico. */
    private val cards = listOf(
        card(ms(21, 11, 35, 27), 13.9, "Rua Granito, 337, Vila União", "UPA Paraiso Guarulhos, Avenida Silvestre Pires de Freitas"),
        card(ms(21, 10, 27, 44), 70.8, "Rua Mar de Rosas, 76, Conjunto Promorar Sapopemba", "Estrada das Furnas, 350, Jardim Bananal, Guarulhos - SP"),
        card(ms(21, 10, 17, 6), 10.2, "Rua Jonas Ranter, 129", "Rua Rochedo de Minas, 343, Jardim"),
        card(ms(21, 9, 59, 6), 9.6, "Rua Júlio Parigot, 823, Vila Antonieta", "Rua Júlio Parigot, 823, Vila Antonieta"),
        card(ms(21, 9, 15, 37), 20.9, "Rua Alto Jardim, 901, Fazenda da Juta", null) { put("dropoffAddressRaw", "AV. Aricandtva 9") },
        card(ms(21, 9, 4, 17), 8.8, "Rua São José do Divino, 69, Jardim Tiete", "Avenida Cláudio Augusto Fernandes, 448, Cidade São Mateus"),
        card(ms(21, 8, 31, 15), 16.5, "Rua Augusto de Mendonça, 242, Vila", "Rua José Maria Ferreira Santos, 88"),
        card(ms(21, 7, 46, 26), 74.9, "Avenida Benjamin Harris Hunnicutt, 1750, Jardim Adriana", "Rua Pais de Linhares, 135, Jardim Maringa"),
        card(ms(21, 7, 35, 40), 9.5, "Rua Teresa Caseiro, 126, Jardim Ema", "Avenida Benjamin Harris Hunnicutt, 1111, Vila Rio de Janeiro"),
        // Ofertas lidas e não aceitas no mesmo horário, uma delas com o mesmo valor
        card(ms(21, 10, 16, 0), 10.2, "Rua das Acácias, 10, Vila Ema", "Rua do Lago, 5, Ipiranga") { put("accepted", false); put("acceptedAt", JSONObject.NULL) },
        card(ms(21, 8, 40, 0), 16.5, "Avenida Sapopemba, 900", "Rua Ibitirama, 12") { put("accepted", false); put("acceptedAt", JSONObject.NULL) },
    )

    private val joined by lazy { RideList99.join(pages(print1 to 1076, print2 to 1037, print3 to 1037, print4 to 652)) }

    private fun review(arr: List<JSONObject>, j: RideList99.Joined = joined, archive: JSONArray = JSONArray(), deleted: Set<Long> = emptySet()) =
        RideList99.review(JSONArray(arr.sortedByDescending { it.optLong("time") }), j, archive, deleted) { Store.minutesFromStamps(it) }

    @Test fun as9CorridasAchamOCardCerto_mesmoAPedida11MinAntes() {
        val v = review(cards)
        assertEquals(cards.take(9).map { it.getLong("time") }, v.items.map { it.card!!.getLong("time") })
        assertTrue(v.items.all { it.sure })
        assertTrue(v.missing.isEmpty())
    }

    @Test fun valorMaiorNaLista_segueARegraDoTachado() {
        val i = review(cards).items[3]
        val c = i.changes.single { it.key == "price" }
        assertEquals("R$ 9,60", c.before)
        assertEquals("R$ 12,00", c.after)
        assertTrue(c.sure)
        assertTrue(c.why.contains("compensação"))
        // Aplicado: o inicial riscado e o ajustado valendo
        val o = JSONObject(cards[3].toString())
        Store.setAdjustedPrice(o, null, c.value as Double)
        assertEquals(12.0, o.getDouble("price"), 0.001)
        assertEquals(9.6, o.getDouble("listedPrice"), 0.001)
        // O exemplo do motorista: R$ 10,40 que virou R$ 11,00 ou R$ 11,20
        for (v in listOf(11.0, 11.2)) assertTrue(RideList99.priceChange(card(1, 10.4, null, null), v)!!.sure)
        // De novo na conferência seguinte: nada a propor
        assertNull(RideList99.priceChange(o, 12.0))
        // Ajustado outra vez depois: o inicial continua sendo o da oferta
        assertEquals("R$ 9,60", RideList99.priceChange(o, 12.4)!!.before)
    }

    @Test fun valorComGorjetaOuBemDiferente() {
        // A gorjeta que a plataforma não mostra não é diferença
        assertNull(RideList99.priceChange(card(1, 14.6, null, null) { put("tip", 4.8) }, 19.4))
        assertNull(RideList99.priceChange(card(1, 14.6, null, null) { put("tip", 4.8) }, 14.6))
        val big = RideList99.priceChange(card(1, 14.6, null, null), 41.0)!!
        assertFalse(big.sure)
        val none = RideList99.priceChange(card(1, 0.0, null, null), 9.5)!!
        assertNull(none.before)
        assertTrue(none.sure)
        assertTrue(RideList99.priceChange(card(1, 20.0, null, null), 18.0)!!.sure)
        assertFalse(RideList99.priceChange(card(1, 20.0, null, null) { put("edited", true) }, 18.0)!!.sure)
    }

    @Test fun endereco_soCompletaComRuaENumero_oNumeroVemDoCard() {
        val v = review(cards)
        fun after(i: Int, k: String) = v.items[i].changes.firstOrNull { it.key == k }?.after
        assertEquals("Rua Granito, 337, Vila União, Guarulhos - SP", after(0, "pickupAddress"))
        assertEquals("Rua Mar de Rosas, 76, Conjunto Promorar Sapopemba, São Paulo - SP", after(1, "pickupAddress"))
        assertNull(after(1, "dropoffAddress")) // já está completo
        // Bairro que faltava ou estava cortado entra junto
        assertEquals("Rua Jonas Ranter, 129, Conjunto Hab. Barreira Grande, São Paulo - SP", after(2, "pickupAddress"))
        assertEquals("Rua Rochedo de Minas, 343, Jardim Sao Gabriel, São Paulo - SP", after(2, "dropoffAddress"))
        assertEquals("Rua Augusto de Mendonça, 242, Vila Dalila, São Paulo - SP", after(6, "pickupAddress"))
        // O nome da rua é o do card, mesmo que a lista escreva com uma letra diferente
        assertEquals("Avenida Benjamin Harris Hunnicutt, 1750, Jardim Adriana, Guarulhos - SP", after(7, "pickupAddress"))
        // "823, Vila Antonieta" e "Hunnicutt, Vila Rio…" não começam com o tipo de logradouro: não mexem no card
        assertTrue(v.items[3].changes.none { it.key != "price" })
        assertTrue(v.items[3].asks.isEmpty())
        assertNull(after(8, "dropoffAddress"))
        // Tudo o que é proposto passa na regra: tipo, nome e número (ou o nome do lugar)
        for (c in v.items.flatMap { it.changes }.filter { it.key.endsWith("Address") }) {
            assertTrue(c.after, CardAddress.classify("99", c.after) in listOf(CardAddress.Kind.NUMBERED, CardAddress.Kind.PLACE))
        }
    }

    @Test fun semNumeroNemNoCard_naoPreenche_pergunta() {
        val i = review(cards).items[4]
        assertTrue(i.changes.none { it.key == "dropoffAddress" })
        val a = i.asks.single()
        assertEquals("dropoffAddress", a.key)
        assertEquals("Avenida Aricanduva", a.street)
        assertEquals("Aricanduva, São Paulo - SP", a.rest)
        assertNull(a.current)
        // Card com outra rua: a lista não troca sem número, mas mostra a diferença
        val (c, ask) = RideList99.addressChange(card(1, 10.0, "Rua Errada, 9, Centro", null), "pickupAddress", "Rua Granito, Vila União, Guarulhos - SP")
        assertNull(c)
        assertEquals("Rua Errada, 9, Centro", ask!!.current)
    }

    @Test fun enderecoDoGpsEOEscritoPeloMotorista_ficamForaDaLista() {
        for (via in listOf(CardAddress.VIA_GPS, CardAddress.VIA_MANUAL)) {
            val o = card(1, 10.0, "Rua Granito, 337, Vila União", null) { put("pickupAddressVia", via) }
            assertEquals(null to null, RideList99.addressChange(o, "pickupAddress", "Rua Granito, Vila União, Guarulhos - SP"))
        }
    }

    @Test fun listaComNumeroOuNomeDeLugar_vale() {
        val empty = card(1, 10.0, null, null)
        val full = "Rua Granito, 337, Vila União, Guarulhos - SP"
        assertEquals(full, RideList99.addressChange(empty, "pickupAddress", full).first!!.after)
        assertEquals(full, RideList99.addressChange(card(1, 10.0, "Rua Errada, 9, Centro", null), "pickupAddress", full).first!!.after)
        assertNull(RideList99.addressChange(card(1, 10.0, full, null), "pickupAddress", full).first)
        assertEquals("Shopping Aricanduva, São Paulo - SP", RideList99.addressChange(empty, "dropoffAddress", "Shopping Aricanduva, São Paulo - SP").first!!.after)
        // O lugar que o card já tem não é trocado por uma rua sem número
        assertEquals(null to null, RideList99.addressChange(card(1, 10.0, null, "Shopping Aricanduva"), "dropoffAddress", "Av. Aricanduva, Aricanduva, São Paulo - SP"))
    }

    // Emulador, 21/12: o card das 11:35 tem o lugar e a rua (sem número); a lista, a mesma rua com " - " antes do bairro
    @Test fun lugarDoCardNaMesmaRua_naoPergunta() {
        val upa = "UPA Paraiso Guarulhos, Avenida Silvestre Pires de Freitas, Jardim Paraiso, Guarulhos - SP"
        val list = "Avenida Silvestre Pires de Freitas - Jardim Paraiso, Guarulhos - SP"
        assertEquals(null to null, RideList99.addressChange(card(1, 13.9, null, upa), "dropoffAddress", list))
        // Lugar em outra rua: a lista não troca, mas mostra que a rua é outra
        val other = RideList99.addressChange(card(1, 13.9, null, upa), "dropoffAddress", "Rua Granito, Vila União, Guarulhos - SP").second!!
        assertFalse(other.same)
        assertEquals(upa, other.current)
    }

    // Emulador, 21/12, histórico sem a correção: o card das 10:25 tinha o bairro mal lido da oferta, e a proposta o mantinha
    @Test fun bairroMalLidoNoCard_daLugarAoDaLista_eOMesmoBairroFica() {
        val list = "Rua Mar de Rosas, Conjunto Promorar Sapopemba, São Paulo - SP"
        val garbled = RideList99.addressChange(card(1, 70.8, "Rua Mar de Rosas, 76, Conjuntotrela", null), "pickupAddress", list).first!!
        assertEquals("Rua Mar de Rosas, 76, Conjunto Promorar Sapopemba, São Paulo - SP", garbled.after)
        assertEquals("Bairro e cidade pela lista da 99; rua e número do card.", garbled.why)
        // Bairro cortado pela tela ("Jardim Nove de") também
        assertEquals("Rua José Maria Ferreira Santos, 88, Jardim Nove de Julho, São Paulo - SP",
            RideList99.complete("Rua José Maria Ferreira Santos, 88, Jardim Nove de", "Rua José Maria Ferreira Santos, Jardim Nove de Julho, São Paulo - SP").first)
        // O mesmo bairro (acento à parte) fica como está no card; só a cidade vem da lista
        val same = RideList99.addressChange(card(1, 8.8, "Rua São José do Divino, 69, Jardim Tietê", null), "pickupAddress",
            "Rua São José do Divino, Jardim Tiete, São Paulo - SP").first!!
        assertEquals("Rua São José do Divino, 69, Jardim Tietê, São Paulo - SP", same.after)
        assertEquals("Cidade pela lista da 99; rua, número e bairro do card.", same.why)
        // Sem bairro no card, e a lista só com a cidade
        val city = RideList99.addressChange(card(1, 8.8, "Rua Granito, 337", null), "pickupAddress", "Rua Granito, Guarulhos - SP").first!!
        assertEquals("Rua Granito, 337, Guarulhos - SP", city.after)
        assertEquals("Cidade pela lista da 99; rua e número do card.", city.why)
        // Card que já tem a cidade não muda
        assertEquals(null to null, RideList99.addressChange(card(1, 8.8, "Rua Granito, 337, Vila União, Guarulhos - SP", null), "pickupAddress",
            "Rua Granito, Vila União, Guarulhos - SP"))
    }

    // A lista sem a rua ("448 , Cidade São Mateus") ou só com o fim do nome ("Hunnicutt, …"): pergunta, sem dizer que a rua é outra
    @Test fun listaSemARuaInteira_perguntaSemRua() {
        for (list in listOf("448 , Cidade São Mateus, São Paulo - SP", "Hunnicutt, Vila Rio de Janeiro, Guarulhos - SP")) {
            val (c, ask) = RideList99.addressChange(card(1, 8.8, null, "R. São Manoel 3."), "dropoffAddress", list)
            assertNull(c)
            assertNull(ask!!.street)
            assertEquals("R. São Manoel 3.", ask.current)
            assertFalse(ask.same)
        }
    }

    @Test fun mesmaRuaSemNumeroNosDois_perguntaComoMesmaRua() {
        val ask = RideList99.addressChange(card(1, 10.0, "Rua Granito, Vila União", null), "pickupAddress", "Rua Granito, Vila União, Guarulhos - SP").second!!
        assertTrue(ask.same)
        assertEquals("Rua Granito", ask.street)
        assertEquals(true, ask.toMap()["same"])
        val diff = RideList99.addressChange(card(1, 10.0, "Rua Errada, 9, Centro", null), "pickupAddress", "Rua Granito, Vila União, Guarulhos - SP").second!!
        assertFalse(diff.same)
    }

    @Test fun corridaSemCard_propoeCriar_eDiaLimpoNaoContaEmDobro() {
        val without = cards.filter { it.getLong("time") != ms(21, 8, 31, 15) }
        val i = review(without).items[6]
        assertEquals("new", i.state)
        assertEquals("R$ 16,50 às 08:31", i.changes.single().after)
        assertTrue(i.changes.single().sure)
        assertEquals(2, i.asks.size)
        // Os ganhos dela já foram guardados quando o histórico foi limpo
        val kept = JSONArray().put(JSONObject().put("time", ms(21, 8, 31, 15)).put("acceptedAt", ms(21, 8, 31, 15)).put("source", "99").put("entryType", "offer").put("price", 16.5))
        val a = review(without, archive = kept).items[6]
        assertEquals("archived", a.state)
        assertTrue(a.changes.isEmpty())
        // Outra corrida guardada no mesmo dia: o dia foi limpo, e criar o card fica para o motorista decidir
        val other = JSONArray().put(JSONObject().put("time", ms(21, 6, 0)).put("source", "99").put("entryType", "offer").put("price", 7.0))
        assertFalse(review(without, archive = other).items[6].changes.single().sure)
        assertFalse(review(without, deleted = setOf(ms(21, 8, 31, 15))).items[6].changes.single().sure)
        // Card igual com a hora errada: não cria sem conferir
        val late = without + card(ms(21, 9, 30), 16.5, null, null)
        assertFalse(review(late).items[6].changes.single().sure)
    }

    @Test fun ofertaLidaSemAceite_viraCorridaFeita() {
        val only = cards.map { JSONObject(it.toString()) }
        only[2].put("accepted", false).put("acceptedAt", JSONObject.NULL).put("tripStartedAt", JSONObject.NULL).put("tripEndedAt", JSONObject.NULL)
        val i = review(only).items[2]
        val c = i.changes.single { it.key == "done" }
        assertEquals("aceite 10:17 · fim 10:37", c.after)
        assertTrue(i.sure && c.sure)
    }

    @Test fun canceladaNoAmigao_eCorridaQueSoOAmigaoTem() {
        val some = cards.map { JSONObject(it.toString()) }
        some[5].put("canceledAt", ms(21, 9, 5))
        val dup = card(ms(21, 9, 6), 8.8, "Rua Qualquer, 1", "Rua Outra, 2")
        val v = review(some + dup)
        // A lista prova que ela foi feita: o card repetido (com o mesmo valor) fica com ela, e o cancelado aparece no aviso
        assertNotNull(v.items[5].card)
        val twoSame = review(cards + dup)
        assertEquals(cards[5].getLong("time"), twoSame.items[5].card!!.getLong("time"))
        assertEquals(listOf(dup.getLong("time")), twoSame.missing.map { it.getLong("time") })
    }

    @Test fun tempoQueFalta_vemDosHorariosDoCard() {
        val some = cards.map { JSONObject(it.toString()) }
        some[2].put("pickupMin", 0).put("tripMin", 0)
        val c = review(some).items[2].changes.single { it.key == "minutes" }
        assertEquals(listOf(5, 15), c.value)
        assertEquals("5 min até o embarque + 15 min de viagem", c.after)
    }
}
