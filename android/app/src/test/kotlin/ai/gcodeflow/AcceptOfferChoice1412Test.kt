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
 * 14/12 14:24: a 99 mostrava "Solicitações (2)"; o motorista viu 7,60 → 20,10 → 10,80, voltou e aceitou a de 7,60, e o
 * aceite caiu na de 10,80 (a última lida). Cards reais lidos do celular às 15:0x; telas reais do diag.log.
 */
class AcceptOfferChoice1412Test {

    /** Estado atual (o card das 14:24:37 já editado pelo motorista para R$ 7,60), do mais novo para o mais antigo. */
    private val real = """[
{"time":1797269077782,"source":"99","price":7.6,"pickupKm":1.4,"pickupMin":2,"tripKm":1.6,"tripMin":3,"totalKm":3,"totalMin":5,"rating":null,"dyn":1,"passengerTrips":null,"passengerTripsPlus":false,"perKm":2.533333333333333,"perHour":91.2,"score":88,"verdict":"ACCEPT","overallStatus":"GOOD","kmStatus":"GOOD","hourStatus":"GOOD","ratingStatus":"REGULAR","badReason":"R${'$'}/Hora e R${'$'}/Km","matchedBlacklist":null,"pickupAddress":"Rua Dois, 61, Vila Rio de Janeiro","dropoffAddress":"Avenida Salgado Filho, 3137 - sala 54","stopAddresses":null,"stopCount":0,"entryType":"offer","costPerKm":0.707568,"operatingCost":2.1227039999999997,"manual":false,"note":"essa corrida entrou como aceita no lugar de outro editei o valor aqui para contabilizar para não criar um nova corrida","accepted":true,"reservation":false,"acceptedAt":1797269093031,"acceptedAtText":"14/12/26 14:24:53","acceptedVia":"marcador 1º: \"Corrida aceita\"","arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":1797269498499,"tripStartedAtText":"14/12/26 14:31:38","tripStartedVia":"marcador 1º: \"Iniciar corrida\"","tripEndedAt":1797269753425,"tripEndedAtText":"14/12/26 14:35:53","actualDurationMin":4,"durationDiffMin":-1,"durationArrow":"UP","origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","dropoffBairroCorreios":"Vila Flórida","dropoffBairroDiffers":true,"pickupAddressConfirmed":"navegação","dropoffAddressConfirmed":"navegação","tripEndedVia":"marcador 1º: \"Cobrar pagamento\"","finalValue":8.5,"edited":true,"updatedAt":1797270603299},
{"time":1797269062713,"source":"99","price":20.1,"pickupKm":1.1,"pickupMin":6,"tripKm":7.9,"tripMin":23,"totalKm":9,"totalMin":29,"rating":null,"dyn":1.2,"passengerTrips":null,"passengerTripsPlus":false,"perKm":2.2333333333333334,"perHour":41.58620689655173,"score":58,"verdict":"REJECT","overallStatus":"BAD","kmStatus":"GOOD","hourStatus":"BAD","ratingStatus":"REGULAR","badReason":"R${'$'}/Hora","matchedBlacklist":null,"pickupAddress":"Rua Romênia, 60, Jardim Santa, Cecilia, O 1 parada(s)","dropoffAddress":"Rua Romênia, 60, Jardim Santa, Cecilia","stopAddresses":null,"stopCount":1,"entryType":"offer","costPerKm":0.707568,"operatingCost":6.368112,"manual":false,"note":null,"accepted":false,"reservation":false,"acceptedAt":null,"acceptedAtText":null,"acceptedVia":null,"arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":null,"tripStartedAtText":null,"tripStartedVia":null,"tripEndedAt":null,"tripEndedAtText":null,"actualDurationMin":null,"durationDiffMin":null,"durationArrow":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","pickupBairroCorreios":"Jardim Santa Cecília","pickupBairroDiffers":false,"dropoffBairroCorreios":"Jardim Santa Cecília","dropoffBairroDiffers":false,"updatedAt":1797269062946},
{"time":1797269046891,"source":"99","price":7.6,"pickupKm":1.6,"pickupMin":7,"tripKm":1.5,"tripMin":4,"totalKm":3.1,"totalMin":11,"rating":4.84,"dyn":1.1,"passengerTrips":264,"passengerTripsPlus":false,"perKm":2.451612903225806,"perHour":41.45454545454545,"score":61,"verdict":"REJECT","overallStatus":"BAD","kmStatus":"GOOD","hourStatus":"BAD","ratingStatus":"REGULAR","badReason":"R${'$'}/Hora","matchedBlacklist":null,"pickupAddress":"Rua Dois, 61, Vila Rio de Janeiro","dropoffAddress":"Avenida Salgado Filho, 3137 -, sala 545 andar","stopAddresses":null,"stopCount":0,"entryType":"offer","costPerKm":0.707568,"operatingCost":2.1934608,"manual":false,"note":null,"accepted":false,"reservation":false,"acceptedAt":null,"acceptedAtText":null,"acceptedVia":null,"arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":null,"tripStartedAtText":null,"tripStartedVia":null,"tripEndedAt":null,"tripEndedAtText":null,"actualDurationMin":null,"durationDiffMin":null,"durationArrow":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","dropoffBairroCorreios":"Centro","dropoffBairroDiffers":true,"updatedAt":1797269048137},
{"time":1797269027975,"source":"99","price":10.8,"pickupKm":4.8,"pickupMin":14,"tripKm":1.3,"tripMin":6,"totalKm":6.1,"totalMin":20,"rating":null,"dyn":1,"passengerTrips":null,"passengerTripsPlus":false,"perKm":1.7704918032786887,"perHour":32.400000000000006,"score":45,"verdict":"REJECT","overallStatus":"BAD","kmStatus":"BAD","hourStatus":"BAD","ratingStatus":"REGULAR","badReason":"R${'$'}/Hora e R${'$'}/Km","matchedBlacklist":null,"pickupAddress":"Velório do Vila Rio, Av. Benjamin, Harris Hunicutt, 1167 - Portal do..","dropoffAddress":"Casa & Vida, Avenida Otávio, Braga de Mesquita, 2061 - Vila ...","stopAddresses":null,"stopCount":0,"entryType":"offer","costPerKm":0.707568,"operatingCost":4.316164799999999,"manual":false,"note":null,"accepted":false,"reservation":false,"acceptedAt":null,"acceptedAtText":null,"acceptedVia":null,"arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":null,"tripStartedAtText":null,"tripStartedVia":null,"tripEndedAt":null,"tripEndedAtText":null,"actualDurationMin":null,"durationDiffMin":null,"durationArrow":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","dropoffBairroCorreios":"Vila Flórida","dropoffBairroDiffers":true,"updatedAt":1797269028074},
{"time":1797269002810,"source":"99","price":34,"pickupKm":1.4,"pickupMin":6,"tripKm":16.5,"tripMin":37,"totalKm":17.9,"totalMin":43,"rating":5,"dyn":1.1,"passengerTrips":35,"passengerTripsPlus":false,"perKm":1.8994413407821231,"perHour":47.44186046511628,"score":56,"verdict":"MAYBE","overallStatus":"REGULAR","kmStatus":"REGULAR","hourStatus":"REGULAR","ratingStatus":"GOOD","badReason":null,"matchedBlacklist":null,"pickupAddress":"Velório do Vila Rio, Av. Benjamin, Harris Hunicutt, 1130 - Portal do.., O 1 parada(s)","dropoffAddress":"Rua Flor Amor Perfeito, 68, Jardim Okuyama","stopAddresses":null,"stopCount":1,"entryType":"offer","costPerKm":0.707568,"operatingCost":12.665467199999998,"manual":false,"note":null,"accepted":false,"reservation":false,"acceptedAt":null,"acceptedAtText":null,"acceptedVia":null,"arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":null,"tripStartedAtText":null,"tripStartedVia":null,"tripEndedAt":null,"tripEndedAtText":null,"actualDurationMin":null,"durationDiffMin":null,"durationArrow":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","dropoffBairroCorreios":"Jardim Okuyama","dropoffBairroDiffers":false,"updatedAt":1797269002869},
{"time":1797268983215,"source":"99","price":10.8,"pickupKm":1.4,"pickupMin":6,"tripKm":4.8,"tripMin":14,"totalKm":6.199999999999999,"totalMin":20,"rating":null,"dyn":1.2,"passengerTrips":null,"passengerTripsPlus":false,"perKm":1.741935483870968,"perHour":32.400000000000006,"score":45,"verdict":"REJECT","overallStatus":"BAD","kmStatus":"BAD","hourStatus":"BAD","ratingStatus":"REGULAR","badReason":"R${'$'}/Hora e R${'$'}/Km","matchedBlacklist":null,"pickupAddress":"Velório do Vila Rio, Av. Benjamin, Harris Hunicutt, 1167 - Portal do..","dropoffAddress":"Casa & Vida, Avenida Otávio, Braga de Mesquita, 2061 - Vila .","stopAddresses":null,"stopCount":0,"entryType":"offer","costPerKm":0.707568,"operatingCost":4.386921599999999,"manual":false,"note":null,"accepted":false,"reservation":false,"acceptedAt":null,"acceptedAtText":null,"acceptedVia":null,"arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":null,"tripStartedAtText":null,"tripStartedVia":null,"tripEndedAt":null,"tripEndedAtText":null,"actualDurationMin":null,"durationDiffMin":null,"durationArrow":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","dropoffBairroCorreios":"Vila Flórida","dropoffBairroDiffers":true,"updatedAt":1797268983285},
{"time":1797268916634,"source":"99","price":34,"pickupKm":1.4,"pickupMin":6,"tripKm":16.5,"tripMin":37,"totalKm":17.9,"totalMin":43,"rating":5,"dyn":1.1,"passengerTrips":35,"passengerTripsPlus":false,"perKm":1.8994413407821231,"perHour":47.44186046511628,"score":56,"verdict":"MAYBE","overallStatus":"REGULAR","kmStatus":"REGULAR","hourStatus":"REGULAR","ratingStatus":"GOOD","badReason":null,"matchedBlacklist":null,"pickupAddress":"Velório do Vila Rio, Av. Benjamin, Harris Hunicutt, 1130 - Portal do..., O 1 parada(s)","dropoffAddress":"Rua Flor Amor Perfeito, 68, Jardim Okuyama","stopAddresses":null,"stopCount":1,"entryType":"offer","costPerKm":0.707568,"operatingCost":12.665467199999998,"manual":false,"note":null,"accepted":false,"reservation":false,"acceptedAt":null,"acceptedAtText":null,"acceptedVia":null,"arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":null,"tripStartedAtText":null,"tripStartedVia":null,"tripEndedAt":null,"tripEndedAtText":null,"actualDurationMin":null,"durationDiffMin":null,"durationArrow":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","dropoffBairroCorreios":"Jardim Okuyama","dropoffBairroDiffers":false,"updatedAt":1797268917357}

]"""

    private val wrongT = 1797269077782L // 14:24:37, oferta de R$ 10,80
    private val rightT = 1797269046891L // 14:24:06, oferta de R$ 7,60
    private val src1080 = 1797268983215L // 14:23:03, a mesma oferta de R$ 10,80
    private val acceptAt = 1797269093031L // 14:24:53

    private fun byTime(arr: JSONArray, t: Long): JSONObject =
        (0 until arr.length()).map { arr.getJSONObject(it) }.first { it.optLong("time") == t }

    /** Como estava logo antes do aceite: o card das 14:24:37 era a oferta de R$ 10,80, não aceita. */
    private fun beforeAccept(): JSONArray {
        val arr = JSONArray(real)
        val copy = JSONObject(byTime(arr, src1080).toString()).put("time", wrongT)
        for (i in 0 until arr.length()) if (arr.getJSONObject(i).optLong("time") == wrongT) arr.put(i, copy)
        return arr
    }

    // Tela "Corrida aceita" lida às 14:24:53.030 (o valor saiu ilegível: "R52541")
    private val acceptFrame = listOf("14:24 OA IO", "-Vale dos", "lachados", "DinhelO", "RS", "R52541", "Corrida aceita",
        "Carregando..", "4841 26 Buscando", "9RSTO2 Tania base dinanmca ini", "WPerfil Essencial", "7min (15 km)", "1ORROS",
        "SG43)", "94min (05 km)", "X", "Rua Dos6Vla Rio de Warero", "Avenida Saloado Flho B13H", "sala b45andar", "ic")

    // 14:24:54.451: já o mapa, sem o card da oferta
    private val mapFrame = listOf("14:24", "99 GN", "CABUÇU", "4 1,3X-1,5X", "VILA RIO", "99 Abastece", "CABUC DËCIMA",
        "Rodoanel Máio Cova", "Solicitações (2) No", "Corrida aceita", "Auto Posto Avenidas", "R${'$'}3.64 R${'$'}3,89", "J43",
        "Prefeitura", "Municipal Guarulhos", "4 1,4X-", "Buscando", "MORROS", "41", "MUINI", "Mais >", "Mais >")

    @Test
    fun telaDeAceiteEscolheAOfertaPelosEnderecos() {
        val o = Store.screenAcceptCandidate(beforeAccept(), "99", acceptFrame, acceptAt)
        assertNotNull(o)
        assertEquals(rightT, o!!.optLong("time"))
        assertEquals(7.6, o.optDouble("price"), 0.001)
    }

    @Test
    fun telaSemOsEnderecosNaoDecide() {
        assertNull(Store.screenAcceptCandidate(beforeAccept(), "99", mapFrame, acceptAt))
        assertNull(Store.screenAcceptCandidate(beforeAccept(), "99", listOf("Corrida aceita", "Carregando..."), acceptAt))
    }

    @Test
    fun ofertaAntigaOuJaAceitaNaoEntra() {
        // fora da janela de 3 min
        assertNull(Store.screenAcceptCandidate(beforeAccept(), "99", acceptFrame, rightT + 181_000L))
        // já aceita
        val arr = beforeAccept()
        byTime(arr, rightT).put("accepted", true)
        assertNull(Store.screenAcceptCandidate(arr, "99", acceptFrame, acceptAt))
    }

    @Test
    fun palavrasComErroDeLeitura() {
        assertTrue(Store.fuzzyContains("avenidasaioadofihob13h", "saigado"))
        assertTrue(Store.fuzzyContains("avenidasaioadofihob13h", "fiiho"))
        assertFalse(Store.fuzzyContains("avenidasaioadofihob13h", "benjamin"))
        assertFalse(Store.fuzzyContains("ruados6viariodewarero", "3137"))
        assertEquals(setOf("dois", "janeiro"), Store.addressWords("Rua Dois, 61, Vila Rio de Janeiro"))
    }

    @Test
    fun navegacaoPassaOAceiteParaAOfertaDoEmbarque() {
        // Aceite caiu na de 10,80; 2 s depois a navegação mostra o embarque da de 7,60
        val arr = beforeAccept()
        byTime(arr, wrongT).put("accepted", true).put("acceptedAt", acceptAt).put("acceptedAtText", "14/12/26 14:24:53")
            .put("acceptedVia", "marcador 1º: \"Corrida aceita\"")
        val swap = Store.navPickupSwap(arr, "99", "Rua Dois, 61, Vila Rio de Janeiro", acceptAt + 2_000L, pickupOk = true)
        assertNotNull(swap)
        val (wrong, right) = swap!!
        assertEquals(wrongT, wrong.optLong("time"))
        assertEquals(rightT, right.optLong("time"))
        Store.moveAccept(wrong, right, acceptAt + 2_000L)
        assertTrue(right.optBoolean("accepted"))
        assertEquals(acceptAt, right.optLong("acceptedAt"))
        assertEquals("marcador 1º: \"Corrida aceita\"", right.optString("acceptedVia"))
        assertFalse(wrong.optBoolean("accepted"))
        assertTrue(wrong.isNull("acceptedAt"))
        // o embarque do card errado não é trocado
        assertTrue(wrong.optString("pickupAddress").startsWith("Velório"))
    }

    @Test
    fun navegacaoComOEmbarqueDoProprioCardNaoTroca() {
        val arr = beforeAccept()
        byTime(arr, rightT).put("accepted", true).put("acceptedAt", acceptAt)
        assertNull(Store.navPickupSwap(arr, "99", "Rua Dois, 61, Vila Rio de Janeiro", acceptAt + 2_000L, pickupOk = true))
    }

    @Test
    fun corrigeOHistoricoDe1412() {
        val now = 1797272000000L
        val arr = JSONArray(real)
        val done = Store.applyFix1412c(arr, now)
        assertEquals(2, done.size)
        byTime(arr, rightT).let { o ->
            assertTrue(o.optBoolean("accepted"))
            assertEquals(acceptAt, o.optLong("acceptedAt"))
            assertEquals(1797269498499L, o.optLong("tripStartedAt"))
            assertEquals(1797269753425L, o.optLong("tripEndedAt"))
            assertEquals(8.5, o.optDouble("finalValue"), 0.001)
            assertEquals(7.6, o.optDouble("price"), 0.001)
            assertEquals(-7, o.optInt("durationDiffMin")) // 4 min reais × 11 previstos
            assertEquals("UP", o.optString("durationArrow"))
            assertEquals(3.1, o.optDouble("totalKm"), 0.001)
            assertEquals(4.84, o.optDouble("rating"), 0.001)
        }
        byTime(arr, wrongT).let { o ->
            assertFalse(o.optBoolean("accepted"))
            assertEquals(now, o.optLong("acceptEditedAt"))
            assertEquals(10.8, o.optDouble("price"), 0.001)
            assertTrue(o.optString("pickupAddress").startsWith("Velório"))
            assertFalse(o.has("finalValue"))
            assertTrue(o.isNull("tripStartedAt"))
            assertTrue(o.isNull("tripEndedAt"))
        }
        // 2ª vez: nada muda
        assertTrue(Store.applyFix1412c(arr, now + 1).isEmpty())
    }

    @Test
    fun sincronizacaoNaoDevolveOAceite() {
        val now = 1797272000000L
        val stale = JSONArray(real) // o outro aparelho ainda sem a correção
        val arr = JSONArray(real)
        Store.applyFix1412c(arr, now)
        val fixedWrong = byTime(arr, wrongT).put("updatedAt", now)
        val fixedRight = byTime(arr, rightT).put("updatedAt", now)
        for (merged in listOf(Store.mergeCard(JSONObject(fixedWrong.toString()), byTime(stale, wrongT)),
                Store.mergeCard(JSONObject(byTime(stale, wrongT).toString()), JSONObject(fixedWrong.toString())))) {
            assertFalse(merged.optBoolean("accepted"))
            assertEquals(10.8, merged.optDouble("price"), 0.001)
            assertFalse(merged.has("finalValue"))
            assertTrue(merged.isNull("tripEndedAt"))
        }
        val r = Store.mergeCard(JSONObject(byTime(stale, rightT).toString()), JSONObject(fixedRight.toString()))
        assertTrue(r.optBoolean("accepted"))
        assertEquals(8.5, r.optDouble("finalValue"), 0.001)
    }
}
