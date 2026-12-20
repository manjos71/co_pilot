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

/** Falhas de leitura da 99 de 15/12 (aprovadas para correção) com os textos reais do diagnóstico. */
class Reading99Fix1512Test {
    private fun at(h: Int, m: Int, s: Int, ms: Int = 0): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 15, h, m, s); set(Calendar.MILLISECOND, ms)
    }.timeInMillis

    // ---------------------------------------------------------------- 10:30 "Chegue antes de 10:34" da corrida em andamento

    @Test
    fun horarioDoAvisoChegueAntesDe() {
        assertEquals("10:34", Store.arriveBy("Chegue antes de 10:34"))
        assertEquals("06:32", Store.arriveBy("Cheque antes de 06:32")) // o OCR troca g por q
        assertEquals("06:32", Store.arriveBy("6 min1,3 km, Chegue antes de 6:32"))
        assertNull(Store.arriveBy("Corrida aceita"))
    }

    @Test
    fun avisoJaVistoAntesDaOfertaEhDaCorridaEmAndamento() {
        // 1ª vez às 10:26:49 (corrida de R$ 10,90); oferta de R$ 14,80 lida às 10:29:58; aviso de novo às 10:30:05
        val seen = "10:34" to at(10, 26, 49)
        assertTrue(Store.staleArriveBanner(seen, "10:34", at(10, 29, 58), at(10, 30, 5)))
        // Aceite real da oferta nova: a 99 mostra outro horário
        assertFalse(Store.staleArriveBanner(seen, "10:38", at(10, 29, 58), at(10, 30, 5)))
        // Aviso visto pela 1ª vez depois da oferta: é dela
        assertFalse(Store.staleArriveBanner("10:34" to at(10, 30, 1), "10:34", at(10, 29, 58), at(10, 30, 5)))
        // Sem oferta lida, ou visto há mais de 30 min: a regra não se aplica
        assertFalse(Store.staleArriveBanner(seen, "10:34", 0L, at(10, 30, 5)))
        assertFalse(Store.staleArriveBanner(seen, "10:34", at(10, 29, 58), at(10, 57, 0)))
        assertFalse(Store.staleArriveBanner(null, "10:34", at(10, 29, 58), at(10, 30, 5)))
    }

    // ---------------------------------------------------------------- 06:22 oferta dispensada ("Buscando") e aceite de outra

    @Test
    fun ofertaDispensadaQuandoA99VoltaABuscando() {
        // 06:21:13 R$ 20,70 lida; 06:21:54 "Buscando"; 06:22:31 "Corrida aceita" (a aceita, de R$ 9,00, não foi lida)
        assertTrue(Store.offerDismissed99(at(6, 21, 13), at(6, 21, 54), at(6, 22, 31)))
        // Aceites certos de 15/12: o "Buscando" aparece no máximo 1 s antes do aceite (transição da 99)
        assertFalse(Store.offerDismissed99(at(6, 9, 5), at(6, 9, 11), at(6, 9, 11, 900)))
        assertFalse(Store.offerDismissed99(at(8, 54, 40), at(8, 54, 53), at(8, 54, 54)))
        assertFalse(Store.offerDismissed99(at(9, 16, 48), at(9, 16, 52), at(9, 16, 53)))
        assertFalse(Store.offerDismissed99(at(9, 36, 25), at(9, 36, 31), at(9, 36, 32)))
        // "Buscando" antes da oferta (ou na hora dela) não a dispensa
        assertFalse(Store.offerDismissed99(at(6, 21, 13), at(6, 21, 8), at(6, 22, 31)))
        assertFalse(Store.offerDismissed99(0L, at(6, 21, 54), at(6, 22, 31)))
    }

    // ---------------------------------------------------------------- 10:54 apps recentes com a página da campanha

    private val recents1054 = listOf("4(", "77", "= 430 m", "ER. Lop", "4", "- PRÓXIMAS C", "1", "10:54 99", "7", "or o", "10",
        "Boa amigão", "HD", "Danilo Rang...", "08:03", "RS 81,53", "Mensagem", "Finalização: sem corrida aceita ainda",
        "(minimo 80%)", "O Fase 1:6 corridas", "+18%", "0:15", "O Fase 2: 4 corridas", "+42%", "O Fase 3: 4 corridas", "+73%",
        "Comeca", "06:00", "2 Fases", "Corridas Semifore", "Fechar tudo", "Termina", "Ligação de voz", "Não atendida", "JW",
        "10:00", "LIBRARY", "R$ 0,00", "RS 0.00", "Gravar mensagem de voz", "R$ 0,00", "0557", "08:07 !")

    private val offer0621 = listOf("06:21 Independêr", "< Solicitações", "Escolha uma", "Pop Nova", "R$25,50 RS1,97/km",
        "Km até o embarque", "e4,95 •321 corridas Perfil Premium", "(6 min 1,3 km) Rua Nhambu, 14,", "Jardim Santa Ines",
        "(37 min 11,7 km) Rua Cap.", "Nascimento, 195, Vila Nelson", "Pop Nova", "O 5e,l (87", "Escolher")

    @Test
    fun telaDeAppsRecentesEPaginaDaCampanhaNaoSaoDa99() {
        assertTrue(OfferParser.isRecentsScreen(recents1054))
        assertTrue(OfferParser.isAmigaoScreen(recents1054)) // a página da campanha, mesmo fora dos recentes
        assertTrue(OfferParser.isRecentsScreen(listOf("10:09 99 nU", "4 aplicativos ativos", "R. Gopouva", "Fechar tudo")))
        assertNull(OfferParser.parse(recents1054, "99"))
        // A oferta da lista continua valendo
        assertFalse(OfferParser.isRecentsScreen(offer0621))
        assertFalse(OfferParser.isAmigaoScreen(offer0621))
    }

    // ---------------------------------------------------------------- 06:21 lista "Escolha uma" com card cancelado

    private fun w(t: String, top: Int, left: Int = 40, h: Int = 40) = OfferParser.OcrWord(t, left, top, left + 560, top + h)

    /** Frame das 06:21:13.921: sem "Escolher" à vista; o 2º card (R$ 20,70) "Cancelada pelo passageiro". */
    private val list0621 = listOf(
        w("< Solicitações", 100, 0), w("Escolha uma", 160, 0),
        w("Pop Nova", 240, 0), w("R$25,50 RS1,97/km", 300, 0), w("Km até o embarque", 350, 0),
        w("4,95 • 321 corridas Perfil Premium", 400, 0), w("(6 min 1,3 km) Rua Nhambu, 14,", 460), w("Jardim Santa Ines", 505),
        w("(37 min 11,7 km) Rua Cap.", 560), w("Nascimento, 195, Vila Nelson", 605),
        w("Pop Nova", 720, 0), w("Cancelada pelo passageiro", 720, 400), w("R$20,70 RS1,79/km", 780, 0),
        w("5,00 • 134 corridas • Perfil Premium", 830, 0), w("(6 min 1,5 km) Rua Airton Sena, 60,", 890), w("Taboão", 935),
        w("(24 min 10 km) Terminal2 -", 990), w("Aeroporto Internacional de São", 1035), w("Paulo(GRU)", 1080),
    )

    @Test
    fun listaSemEscolherFicaComOCardNaoCancelado() {
        val card = OfferParser.crop99RequestList(list0621)!!
        val texts = card.map { it.text }
        assertEquals("R$25,50 RS1,97/km", texts.first())
        assertTrue(texts.none { it.contains("20,70") || it.contains("Airton") || it.contains("Cancelada") })
        val offer = OfferParser.parse(texts, "99")!!
        assertEquals(25.5, offer.price, 0.0)
        assertEquals(1.3, offer.pickupKm, 1e-9)
        assertEquals(11.7, offer.tripKm, 1e-9)
    }

    @Test
    fun listaSoComCardCanceladoNaoViraOferta() {
        val onlyCanceled = list0621.filter { it.top < 240 || it.top >= 720 }
        assertEquals(emptyList<OfferParser.OcrWord>(), OfferParser.crop99RequestList(onlyCanceled))
    }

    @Test
    fun listaSemValorReconhecidoFicaComoAntes() {
        // "R$" lido como "RS" ainda é valor; sem nenhum valor reconhecido, a tela inteira segue para a leitura (null)
        val rs = list0621.map { if (it.text.startsWith("R$25")) it.copy(text = "RS25,50 RS1,97/km") else it }
        assertEquals("RS25,50 RS1,97/km", OfferParser.crop99RequestList(rs)!!.first().text)
        val none = list0621.filter { !it.text.contains("/km") }
        assertNull(OfferParser.crop99RequestList(none))
    }

    @Test
    fun cardCanceladoSemBotaoAcimaNaoEntraNoCardDoEscolher() {
        // Cancelado (sem "Escolher") em cima, card normal embaixo: antes o recorte ia do 1º valor ao botão (os dois juntos)
        val lines = listOf(
            w("Escolha uma", 160, 0),
            w("Pop Nova", 240, 0), w("Cancelada pelo passageiro", 240, 400), w("R$20,70 RS1,79/km", 300, 0),
            w("(6 min 1,5 km) Rua Airton Sena, 60,", 360), w("(24 min 10 km) Terminal2 -", 420),
            w("Pop", 540, 0), w("R$12,00 R$2,00/km", 600, 0), w("(5 min 1,0 km) Rua Doutor Silva, 10,", 660),
            w("(20 min 6 km) Rua Barão de Mauá, 20,", 720), w("Escolher", 800, 400),
        )
        val texts = OfferParser.crop99RequestList(lines)!!.map { it.text }
        assertEquals("R$12,00 R$2,00/km", texts.first())
        assertTrue(texts.none { it.contains("20,70") || it.contains("Airton") })
    }

    @Test
    fun listaComEscolherDoPrimeiroCardContinuaIgual() {
        // Frame das 06:21:13.011 (com o "Escolher" do 1º card): o 1º card inteiro, como antes
        val lines = list0621.filter { it.top < 720 } + w("Escolher", 660, 400)
        val texts = OfferParser.crop99RequestList(lines)!!.map { it.text }
        assertEquals("R$25,50 RS1,97/km", texts.first())
        assertEquals(2, texts.count { Regex("""\d+\s*min\b""").containsMatchIn(it) })
    }

    // ---------------------------------------------------------------- 12:07 fim visto antes do fim gravado (duplicado)

    private fun ended(start: Long, end: Long, price: Double) = JSONObject().put("time", start - 60_000L).put("source", "99")
        .put("price", price).put("accepted", true).put("acceptedAt", start - 60_000L)
        .put("tripStartedAt", start).put("tripEndedAt", end)

    @Test
    fun fimVistoAntesDoFimGravadoEhAMesmaCorrida() {
        // Corrida das 11:48 (R$ 10,60) encerrada às 12:06:47 pela avaliação; "Finalizar corrida" visto até 12:05:26
        val arr = JSONArray().put(ended(at(11, 50, 0), at(12, 6, 47), 10.6))
        assertEquals(10.6, Store.recentlyEnded99(arr, at(12, 5, 26))!!.getDouble("price"), 0.0)
        // Antes do início da corrida, ou mais de 10 min antes do fim, não é ela
        assertNull(Store.recentlyEnded99(arr, at(11, 49, 0)))
        val long = JSONArray().put(ended(at(11, 30, 0), at(12, 6, 47), 10.6))
        assertNull(Store.recentlyEnded99(long, at(11, 55, 0)))
        // A regra de antes continua: até 5 min depois do fim
        assertNotNull(Store.recentlyEnded99(arr, at(12, 10, 0)))
        assertNull(Store.recentlyEnded99(arr, at(12, 12, 0)))
    }

    // ---------------------------------------------------------------- correção autorizada: aceite da oferta de R$ 14,80

    private fun card1480(accepted: Boolean = true) = JSONObject().put("time", 1797341398757L).put("source", "99").put("price", 14.8)
        .put("accepted", accepted).put("acceptedAt", 1797341405890L).put("acceptedAtText", "15/12/26 10:30:05")
        .put("acceptedVia", "marcador 1º: \"Chegue antes de 10:34\"").put("tripStartedAt", JSONObject.NULL)
        .put("tripEndedAt", JSONObject.NULL)

    @Test
    fun aceiteDaOfertaDe1480Sai() {
        val o = card1480()
        val other = JSONObject().put("time", 1797341427457L).put("source", "99").put("price", 14.8).put("accepted", false)
        val arr = JSONArray().put(other).put(o)
        val now = at(16, 0, 0)
        assertEquals(o, Store.applyFix1512b(arr, now))
        assertFalse(o.getBoolean("accepted"))
        assertTrue(o.isNull("acceptedAt"))
        assertTrue(o.isNull("acceptedVia"))
        assertEquals(now, o.getLong("acceptEditedAt"))
        assertFalse(other.getBoolean("accepted"))
        // 2ª vez, card que já começou ou aceite já editado pelo motorista: nada muda
        assertNull(Store.applyFix1512b(arr, now))
        assertNull(Store.applyFix1512b(JSONArray().put(card1480().put("tripStartedAt", at(10, 40, 0))), now))
        assertNull(Store.applyFix1512b(JSONArray().put(card1480().put("acceptEditedAt", at(11, 0, 0))), now))
    }
}
