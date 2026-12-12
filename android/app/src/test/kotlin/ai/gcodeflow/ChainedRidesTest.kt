package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Corridas encadeadas (22/11): a próxima é aceita durante a atual. */
class ChainedRidesTest {
    private val base = 1_795_350_000_000L
    private fun min(m: Int) = base + m * 60_000L
    private fun ride(time: Long, price: Double, source: String = "99", accepted: Long? = time, arrived: Long? = null,
                     started: Long? = null, ended: Long? = null, canceled: Long? = null, passenger: String? = null) =
        JSONObject().put("time", time).put("source", source).put("price", price)
            .put("accepted", accepted != null).put("acceptedAt", accepted ?: JSONObject.NULL)
            .put("arrivedAt", arrived ?: JSONObject.NULL)
            .put("tripStartedAt", started ?: JSONObject.NULL).put("tripEndedAt", ended ?: JSONObject.NULL)
            .put("canceledAt", canceled ?: JSONObject.NULL).apply { if (passenger != null) put("passengerName", passenger) }

    @Test
    fun telaDeCorridaEmAndamentoNaoIniciaAEncadeada() {
        // 99 16:15 PIN de Kel (R$ 8,4); 16:16 aceita R$ 13,8; 16:18 tela de corrida em andamento = a do Kel
        val arr = JSONArray()
            .put(ride(min(17), 13.8))
            .put(ride(min(9), 8.4, started = min(15), passenger = "Kel"))
        val (target, open) = Store.pickTripToStart(arr, "99", min(18), strong = false, passenger = null)
        assertNull(target); assertNull(open)
        // O fim (avaliação 16:18:47) cai na corrida do Kel, a iniciada
        assertEquals(8.4, Store.pickTripToEnd(arr, "99", min(19))!!.getDouble("price"), 0.0)
    }

    @Test
    fun pinDeOutroPassageiroIniciaAEncadeadaEFechaAAnterior() {
        // Fim do Kel não visto: 16:25 PIN de Rogério → começa a R$ 13,8 e a do Kel terminou
        val arr = JSONArray()
            .put(ride(min(17), 13.8))
            .put(ride(min(9), 8.4, started = min(15), passenger = "Kel"))
        val (target, open) = Store.pickTripToStart(arr, "99", min(25), strong = true, passenger = "Rogério")
        assertEquals(13.8, target!!.getDouble("price"), 0.0)
        assertEquals(8.4, open!!.getDouble("price"), 0.0)
    }

    @Test
    fun pinRepetidoDoMesmoPassageiroNaoFazNada() {
        val arr = JSONArray().put(ride(min(0), 11.94, started = min(3), passenger = "Dougl"))
        val (target, open) = Store.pickTripToStart(arr, "99", min(10), strong = true, passenger = "Douglas")
        assertNull(target); assertNull(open)
    }

    @Test
    fun pinSemCorridaAceitaNaoTemAlvo() {
        // "Solicitações seguidas" da 99: Danie 15:47 sem oferta lida → sem alvo (o Store cria o card)
        val arr = JSONArray().put(ride(min(0), 18.2, started = min(2), ended = min(19), passenger = "Branca"))
        val (target, open) = Store.pickTripToStart(arr, "99", min(26), strong = true, passenger = "Danie")
        assertNull(target); assertNull(open)
    }

    @Test
    fun toqueEmIniciarLogoAposOInicioEhAMesmaCorrida() {
        val arr = JSONArray().put(ride(min(0), 20.0, source = "Uber", started = min(5)))
        val (target, open) = Store.pickTripToStart(arr, "Uber", min(6), strong = true, passenger = null)
        assertNull(target); assertNull(open)
    }

    @Test
    fun toqueSemCorridaSeguinteNaoFechaAAberta() {
        // 10/12 inDrive R$ 23: início falso 13:37 (toque em Navegar); "Estou aqui" 13:48 sem outra aceita → nada a fechar
        val arr = JSONArray().put(ride(min(0), 23.0, source = "inDrive", started = min(1)))
        val (target, open) = Store.pickTripToStart(arr, "inDrive", min(11), strong = true, passenger = null)
        assertNull(target); assertNull(open)
    }

    @Test
    fun toqueComCorridaSeguinteAceitaFechaAAberta() {
        // Uber: iniciada min 1, outra aceita min 8; toque em "Iniciar" min 15 → começa a seguinte e fecha a anterior
        val arr = JSONArray()
            .put(ride(min(8), 12.0, source = "Uber"))
            .put(ride(min(0), 20.0, source = "Uber", started = min(1)))
        val (target, open) = Store.pickTripToStart(arr, "Uber", min(15), strong = true, passenger = null)
        assertEquals(12.0, target!!.getDouble("price"), 0.0)
        assertEquals(20.0, open!!.getDouble("price"), 0.0)
    }

    @Test
    fun inicioNormalSemCorridaAbertaContinuaIgual() {
        val arr = JSONArray().put(ride(min(0), 13.01, source = "Uber")).put(ride(min(-1), 34.09, source = "Uber"))
        val (target, open) = Store.pickTripToStart(arr, "Uber", min(6), strong = true, passenger = null)
        assertEquals(13.01, target!!.getDouble("price"), 0.0); assertNull(open)
    }

    @Test
    fun fimSemInicioPrefereACorridaQueChegouAoEmbarque() {
        // Uber 14:16: R$ 66,31 chegou 13:20 (início não visto); R$ 8,07 aceita 14:08 → a avaliação é da R$ 66,31
        val arr = JSONArray()
            .put(ride(min(68), 8.07, source = "Uber"))
            .put(ride(min(9), 66.31, source = "Uber", arrived = min(20)))
            .put(ride(min(0), 13.01, source = "Uber", started = min(6), ended = min(12)))
        assertEquals(66.31, Store.pickTripToEnd(arr, "Uber", min(76))!!.getDouble("price"), 0.0)
    }

    @Test
    fun fimSemInicioNemChegadaContinuaNaMaisRecente() {
        val arr = JSONArray().put(ride(min(10), 9.0)).put(ride(min(0), 7.0))
        assertEquals(9.0, Store.pickTripToEnd(arr, "99", min(30))!!.getDouble("price"), 0.0)
    }

    @Test
    fun ganhosDoDiaConfirmamACorridaPeloValor() {
        val arr = JSONArray()
            .put(ride(min(68), 8.07, source = "Uber"))
            .put(ride(min(9), 66.31, source = "Uber", arrived = min(20)))
        assertEquals(8.07, Store.pickByEarningsDelta(arr, "Uber", 8.07, min(81))!!.getDouble("price"), 0.0)
        assertNull(Store.pickByEarningsDelta(arr, "Uber", 4.0, min(81)))
    }

    @Test
    fun segundoPinComNomeLogoAposOInicioEhAMesmaCorrida() {
        // 30/11 05:09:17 PIN sem nome (R$ 17,60); 05:10:32 PIN de Nyckolbe criava um card duplicado de R$ 17,60
        val arr = JSONArray().put(ride(min(0), 17.6, started = min(2)))
        val (target, open) = Store.pickTripToStart(arr, "99", min(3), strong = true, passenger = "Nyckolbe")
        assertNull(target); assertNull(open)
        assertEquals(17.6, Store.recentOpenStart(arr, "99", min(3))!!.getDouble("price"), 0.0)
        // Passados 2 min, um PIN de outro nome é a encadeada (regra mantida)
        assertNull(Store.recentOpenStart(arr, "99", min(5)))
    }

    @Test
    fun finalizarRepetidoEhAMesmaCorrida() {
        // 30/11 07:29 R$ 21,90: fim falso 08:00:50, fim real 08:02:35 → é a mesma (não cria card)
        val arr = JSONArray()
            .put(ride(min(36), 17.7, accepted = null))
            .put(ride(min(0), 21.9, started = min(6), ended = min(31)))
        assertEquals(21.9, Store.recentlyEnded99(arr, min(33))!!.getDouble("price"), 0.0)
        // Muito depois do fim, ou corrida cancelada: não é repetição
        assertNull(Store.recentlyEnded99(arr, min(37)))
        assertNull(Store.recentlyEnded99(JSONArray().put(ride(min(0), 9.0, started = min(2), ended = min(10), canceled = min(10))), min(11)))
    }

    @Test
    fun leituras() {
        assertEquals("Kel", OfferParser.pinPassengerName("Digite o PIN de Kel"))
        assertEquals("Áurea", OfferParser.pinPassengerName("Digite o PIN de Áurea"))
        assertNull(OfferParser.pinPassengerName("Peça o PIN do passageiro"))
        assertEquals(87.39, OfferParser.uberDayEarnings(listOf("Página inicial", "R$ 87,39", "HOJE"))!!, 0.001)
        assertEquals(1234.5, OfferParser.uberDayEarnings(listOf("Página inicial", "R$ 1.234,50"))!!, 0.001)
        assertNull(OfferParser.uberDayEarnings(listOf("UberX", "R$ 13,01")))
        assertTrue(OfferParser.sameAddress("Parque do lbirapuera (Vila Mariana)", "Parque do Ibirapuera (Vila Mariana)"))
        assertFalse(OfferParser.sameAddress("Rua Eva, 103", "Rua Itapura, 1458"))
        assertTrue(Store.samePassenger("Dougl", "Douglas"))
        assertFalse(Store.samePassenger("Kel", "Rogério"))
    }
}

class CancelFee99Test {
    @Test
    fun detalhesDaCorridaCancelada() {
        val r = OfferParser.cancelFee99("< detalhes | pop | taxa de | desloc. | r\$ | 5,00 | 26/11/2026 09:37 | rua luiz porrio, 415")!!
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = r.first }
        assertEquals(26, cal.get(java.util.Calendar.DAY_OF_MONTH)); assertEquals(9, cal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(37, cal.get(java.util.Calendar.MINUTE)); assertEquals(5.0, r.second, 0.001)
        // Ordem real do OCR no tablet (26/11 17:06): valor depois da data
        val real = OfferParser.cancelFee99("< detalhes | dod | taxa de | desloc. | gps/ | 26/11/2026 09:37 | rs5,00 | uber | rua luiz porrio, 415")!!
        assertEquals(5.0, real.second, 0.001); assertEquals(r.first, real.first)
        assertNull(OfferParser.cancelFee99("você cancelou a corrida | taxa de deslocamento | corrida na boa"))
        // Tela logo após o cancelamento (26/11 09:18)
        val driver = OfferParser.cancelScreenFee99("você cancelou a corrida | 9 taxa de deslocamento | + corrida na boa | política de cancelamento | ajuda | confirm | +r\$5,00")!!
        assertEquals(5.0, driver.first, 0.001); assertEquals("motorista", driver.second)
        assertNull(OfferParser.cancelScreenFee99("você cancelou a corrida | política de cancelamento | ajuda"))
        // Passageira cancelou (11/12 12:24:55, celular): a taxa se perdia por não haver "cancelou a corrida"
        val passenger = OfferParser.cancelScreenFee99("12:24 | afetada | cons | passageiro cancelou. tf não | taxa de deslocamento | " +
            "+ corrida na boa | política de cancelamento | ajuda | sjo! 100 | confirm | +r\$5,00 | erro de rede. tente mais tarde | assaoetocancetouacomda.")!!
        assertEquals(5.0, passenger.first, 0.001); assertEquals("passageiro", passenger.second)
        assertNull(OfferParser.cancelScreenFee99("passageiro cancelou. tf não afetada | política de cancelamento | ajuda"))
    }
}

class DayRewards99Test {
    @Test
    fun centralDeGanhosLidaPeloOcr() {
        // 30/11 12:42 (celular)
        val ocr = "12:42 | central de ganhos | ganhos do dia (30 de nov) | r\$302,09 | inclui r\$52,54 em recompensas | corridas | r\$302,09 > | entregas"
        val e = OfferParser.dayEarnings99(ocr)!!
        assertEquals(30, e.day); assertEquals(11, e.month)
        assertEquals(302.09, e.total, 0.001); assertEquals(52.54, e.rewards, 0.001)
        assertNull(OfferParser.dayEarnings99("central de ganhos | corridas | r\$302,09"))
    }

    @Test
    fun recompensasSoOQueFalta() {
        assertEquals(52.54, Store.missingRewards(302.09, 52.54, 248.99), 0.001) // extra fora dos cards: entra inteiro
        assertEquals(17.80, Store.missingRewards(302.09, 52.54, 284.29), 0.001) // parte já nos cards: só o que falta
        assertEquals(0.0, Store.missingRewards(302.09, 52.54, 310.0), 0.001)
    }

    @Test
    fun somaDoDiaComoORelatorio() {
        fun card(t: Long, p: Double) = JSONObject().put("time", t).put("source", "99").put("price", p).put("accepted", true)
        val arr = JSONArray()
            .put(card(10, 20.0).put("tripStartedAt", 11).put("tripEndedAt", 12))
            .put(card(20, 15.0).put("tripEndedAt", 22)) // sem início: não concluída
            .put(card(30, 8.5).put("canceledAt", 31).put("cancelFee", 5.0))
            .put(card(40, 30.0).put("entryType", "bonus"))
            .put(card(50, 9.0)) // aceita e não feita
            .put(card(10_000, 40.0).put("tripStartedAt", 1).put("tripEndedAt", 2)) // outro dia
        assertEquals(25.0, Store.dayRides99(arr, 0, 1000), 0.001)
    }
}

class RetainHistoryTest {
    @Test
    fun corridasAceitasFicamOfertasLidasSaoCortadas() {
        val items = (0 until 1000).map { i ->
            JSONObject().put("time", 2_000_000L - i).put("accepted", i % 10 == 0).put("entryType", if (i == 999) "bonus" else "offer")
        }
        val out = Store.retainHistory(items)
        var accepted = 0; var readOnly = 0; var bonus = 0
        for (i in 0 until out.length()) {
            val o = out.getJSONObject(i)
            when {
                o.optString("entryType") == "bonus" -> bonus++
                o.optBoolean("accepted") -> accepted++
                else -> readOnly++
            }
        }
        assertEquals(100, accepted); assertEquals(1, bonus); assertEquals(300, readOnly)
        assertEquals(2_000_000L, out.getJSONObject(0).getLong("time")) // ordem mantida
    }
}

class GoldenRuleTest {
    @Test
    fun manobraNaoTemNumeroDestinoTem() {
        for (bad in listOf("R. Rio do Camp0", "AV. Sta, Bácbaria", "Praça Mauricio", "R. lIha Comp", "2 R. Albina Artoni Testai", "AV. Júlio , Prestes"))
            assertFalse(bad, OfferParser.hasBuildingNumber(bad))
        for (ok in listOf("Rua Francisco Bayardo, 260, Perdizes", "Teatro Sérgio Cardoso, Rua Rui Barbosa, 153 - Bela Vista",
                "Av. Pedro de Souza Lopes, 7903 - Jardim São Luís, Guarulhos - SP, 07075-170", "Praça Alberto Lion, 304, Mooca"))
            assertTrue(ok, OfferParser.hasBuildingNumber(ok))
    }
}

class FloatingButtonDestinationTest {
    @Test
    fun uberLinhaAbaixoDaRota() {
        // Topo da navegação da Uber: manobra (sem número) e, abaixo, o destino fixo com número
        assertEquals("Rua Manoel Herculino Cunha, 210, Guarulhos - SP, 07131-270",
            OfferParser.destinationLine("Uber", listOf("70 m", "Avenida Antônio Carlos", "Rua Manoel Herculino Cunha, 210", "Guarulhos - SP, 07131-270", "Navegar")))
    }

    @Test
    fun noventaENoveOcrComMarcadorLidoComoO() {
        // OCR da 99 (22/11): manobra "R. Rui Barbosa" e o destino com o marcador lido como "O"/"•"
        assertEquals("Teatro Sérgio Cardoso, Rua Rui Barbosa, 153 - Bela Vista",
            OfferParser.destinationLine("99", listOf("103 m", "R. Rui Barbosa", "• Teatro Sérgio Cardoso, Rua Rui Barbosa, 153 - Bela Vista", "Top Pizza Bela", "km/h")))
        assertEquals("Praça Alberto Lion, 304, Mooca, São Paulo - SP, 03108-015",
            OfferParser.destinationLine("99", listOf("O Praça Alberto Lion, 304, Mooca, São Paulo - SP, 03108-015")))
    }

    @Test
    fun manobraSozinhaNaoEhDestino() {
        assertNull(OfferParser.destinationLine("99", listOf("200 m", "AV. Sta, Bárbara", "km/h", "Finalizar corrida")))
    }

    @Test
    fun inDrivePontoB() {
        assertEquals("Rua Eva, 103 (Vila Medeiros, São Paulo - Estado de São Paulo)",
            OfferParser.destinationLine("inDrive", listOf("Cancelar viagem", "Avenida Morvan Dias de Figueiredo 10211 (Vila Guilherme)", "Rua Eva, 103 (Vila Medeiros, São Paulo - Estado de São Paulo)", "Navegar")))
    }
}

/** Print do motorista (27/10): a linha que o botão deve pegar em cada plataforma. */
class FloatingButtonScreenshotTest {
    private val dest99 = "Comercial Esperança, Avenida Brigadeiro Faria Lima, 3250 - Jardim Adriana"

    @Test
    fun noventaENove() {
        for (marker in listOf("• ", ". ", "e ", "o ", "O ", "")) {
            val lines = listOf("46 m", "R. Imbituba", "$marker$dest99", "Ir", "1 min mais lento", "317 m mais longo",
                "R. Caiva", "R. Capela do Alto", "1 min mais lento", "416 m mais longo", "R. Águas de Lindóia", "0", "km/h",
                "3 min • 1 km", "Chegue antes de 19:26")
            assertEquals("marcador '$marker'", dest99, OfferParser.destinationLine("99", lines))
        }
    }

    @Test
    fun uber() {
        val lines = listOf("70 m", "Avenida Antônio Carlos", "▪", "Rua Manoel Herculino Cunha, 210", "Guarulhos - SP, 07131-270",
            "Rotisseria", "Praça Lígia", "Gran Bom Esfiha Ltda", "Pizzaria Bella Conquista 2", "Navegar", "3 min", "1,2 km", "Encontro com Carlos rafael")
        assertEquals("Rua Manoel Herculino Cunha, 210, Guarulhos - SP, 07131-270", OfferParser.destinationLine("Uber", lines))
        // Sem o quadrado na árvore de acessibilidade: mesma linha
        assertEquals("Rua Manoel Herculino Cunha, 210, Guarulhos - SP, 07131-270",
            OfferParser.destinationLine("Uber", lines.filter { it != "▪" }))
    }
}

/** 25/11: com a corrida da Denise aberta, a tela de "viagem em andamento" iniciava a R$ 18,02 e a da Denise nunca fechava. */
class OpenTripGuardTest {
    private val base = 1_795_350_000_000L
    private fun min(m: Int) = base + m * 60_000L
    private fun ride(time: Long, price: Double, started: Long? = null, ended: Long? = null) =
        JSONObject().put("time", time).put("source", "99").put("price", price).put("accepted", true).put("acceptedAt", time)
            .put("tripStartedAt", started ?: JSONObject.NULL).put("tripEndedAt", ended ?: JSONObject.NULL).put("canceledAt", JSONObject.NULL)

    @Test
    fun corridaAbertaBloqueiaInicioPorSinalFraco() {
        val arr = JSONArray().put(ride(min(28), 18.02)).put(ride(min(0), 28.9, started = min(7)))
        assertTrue(Store.hasOpenStartedTrip(arr, "99", min(29)))
        // sinal fraco não escolhe alvo (e o app não usa mais a regra antiga com corrida aberta)
        val (t, o) = Store.pickTripToStart(arr, "99", min(29), strong = false, passenger = null)
        assertNull(t); assertNull(o)
    }

    @Test
    fun depoisDoFimPeloFinalizarOSinalFracoIniciaANova() {
        // "Finalizar corrida" fechou a da Denise: agora não há corrida aberta e a R$ 18,02 pode começar
        val arr = JSONArray().put(ride(min(28), 18.02)).put(ride(min(0), 28.9, started = min(7), ended = min(25)))
        assertFalse(Store.hasOpenStartedTrip(arr, "99", min(29)))
    }
}

class RideHistory99Test {
    private fun at(h: Int, m: Int) = java.util.Calendar.getInstance().apply { clear(); set(2026, 10, 27, h, m, 0) }.timeInMillis

    @Test
    fun leituraLimpaCasaDataEValorNaOrdem() {
        // 27/11 11:45:09 (celular)
        val texts = listOf("11:45 99 99 •", "Histórico de corridas", "Corridas", "921/11-27/11 v Taxas v", "27/11/2026 06:32",
            "Entregas", "Ganhos pagos no app", "A Pop", "Taxa Fixa de 0%", "O Pago", "27/11/2026 06:16", "O Avenida André Luiz, Picanço,",
            "\$1 Ganhos pagos em dinheiro", "GPS 2/2", "Pagamento v", "R\$14,80 >", "Uber", "R\$21,50 >", "34, Jardim Adriana, Guarulhos -")
        assertEquals(listOf(at(6, 32) to 14.80, at(6, 16) to 21.50), OfferParser.rideHistory99(texts))
    }

    @Test
    fun leituraEmbaralhadaNaoCasa() {
        // 27/11 11:45:06: 1 data reconhecida e 2 valores
        val texts = listOf("< Histórico de corridas", "27/11/2026 06:32", "2311/2026 07:45", "A Pop Expresso RS14,56", "RS34,40 >", "R\$44,00")
        assertTrue(OfferParser.rideHistory99(texts).isEmpty())
        // fora da ordem da lista (mais recente primeiro)
        assertTrue(OfferParser.rideHistory99(listOf("Histórico de corridas", "27/11/2026 05:36", "27/11/2026 05:57", "R\$26,20 >", "R\$11,30 >")).isEmpty())
        assertTrue(OfferParser.rideHistory99(listOf("Corridas", "27/11/2026 06:32", "R\$14,80 >")).isEmpty())
    }
}
