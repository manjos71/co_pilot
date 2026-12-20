package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Correção autorizada pelo motorista em 14/12 ([Store.applyFix1412]), com os quatro cards reais da 99 lidos do
 * celular às 11:16: aceite falso da R$ 14,20, embarque da Elaine, fim da R$ 21,36 e cancelamento da Deise.
 */
class HistoryFix1412Test {

    private val real = """[
{"time":1797253561067,"source":"99","price":14.2,"pickupKm":1.9,"pickupMin":7,"tripKm":3.2,"tripMin":8,"totalKm":5.1,"totalMin":15,"rating":null,"dyn":1.9,"passengerTrips":null,"passengerTripsPlus":false,"perKm":2.784313725490196,"perHour":56.8,"score":75,"verdict":"ACCEPT","overallStatus":"GOOD","kmStatus":"GOOD","hourStatus":"GOOD","ratingStatus":"REGULAR","badReason":null,"matchedBlacklist":null,"pickupAddress":"Lopes Supermercados, Avenida, Brigadeiro Faria Lima, 2901 - Ja.","dropoffAddress":"Avenida Tiradentes, 2500, Jardim Santa Edwirges","stopAddresses":null,"stopCount":0,"entryType":"offer","costPerKm":0.707568,"operatingCost":3.6085967999999995,"manual":false,"note":"Corrida encadeada: valor do card tocado às 14/12/26 10:06:05 (marcador 1º)","accepted":true,"reservation":false,"acceptedAt":1797253565651,"acceptedAtText":"14/12/26 10:06:05","acceptedVia":"toque no card (marcador 1º)","arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":null,"tripStartedAtText":null,"tripStartedVia":null,"tripEndedAt":null,"tripEndedAtText":null,"actualDurationMin":null,"durationDiffMin":null,"durationArrow":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","pickupBairroCorreios":"Cocaia","pickupBairroDiffers":true,"dropoffBairroCorreios":"Macedo","dropoffBairroDiffers":true,"updatedAt":1797254583641},
{"time":1797251231026,"source":"99","price":21.36,"pickupKm":0.21,"pickupMin":3,"tripKm":6.9,"tripMin":19,"totalKm":7.11,"totalMin":22,"rating":null,"dyn":1,"passengerTrips":null,"passengerTripsPlus":false,"perKm":3.0042194092827,"perHour":58.25454545454546,"score":80,"verdict":"REJECT","overallStatus":"PURPLE","kmStatus":"GOOD","hourStatus":"GOOD","ratingStatus":"REGULAR","badReason":"Área de Risco (Rua José Santino da Silva & Guarulhos)","matchedBlacklist":"Rua José Santino da Silva & Guarulhos","pickupAddress":"AmorSaúde Guarulhos Centro, Avenida Dr. Timóteo Penteado, ...","dropoffAddress":"Rua Conceição dos Ouros, 150, Vila","stopAddresses":null,"stopCount":0,"entryType":"offer","costPerKm":0.707568,"operatingCost":5.03080848,"manual":false,"note":null,"accepted":true,"reservation":false,"acceptedAt":1797251244864,"acceptedAtText":"14/12/26 09:27:24","acceptedVia":"marcador 1º","arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":1797251547547,"tripStartedAtText":"14/12/26 09:32:27","tripStartedVia":"marcador 1º","tripEndedAt":1797253145793,"tripEndedAtText":"14/12/26 09:59:05","actualDurationMin":31,"durationDiffMin":null,"durationArrow":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","dropoffBairroCorreios":"Jardim Adriana","dropoffBairroDiffers":false,"dropoffAddressConfirmed":"navegação","tripEndedVia":"inferido: início da corrida seguinte","updatedAt":1797253149026},
{"time":1797244990230,"source":"99","price":15.7,"pickupKm":2.4,"pickupMin":8,"tripKm":2.7,"tripMin":9,"totalKm":5.1,"totalMin":17,"rating":4.88,"dyn":1,"passengerTrips":214,"passengerTripsPlus":false,"perKm":3.0784313725490198,"perHour":55.411764705882355,"score":79,"verdict":"ACCEPT","overallStatus":"GOOD","kmStatus":"GOOD","hourStatus":"GOOD","ratingStatus":"REGULAR","badReason":"R${'$'}/Hora","matchedBlacklist":null,"pickupAddress":"Rua Angola, 283, Jardim Almeida","dropoffAddress":"Rua Angola, 283, Jardim Almeida","stopAddresses":null,"stopCount":0,"entryType":"offer","costPerKm":0.707568,"operatingCost":3.6085967999999995,"manual":false,"note":null,"accepted":true,"reservation":false,"acceptedAt":1797245000794,"acceptedAtText":"14/12/26 07:43:20","acceptedVia":"marcador 1º","arrivedAt":null,"arrivedAtText":null,"arrivedVia":null,"tripStartedAt":1797245310618,"tripStartedAtText":"14/12/26 07:48:30","tripStartedVia":"marcador 1º","tripEndedAt":1797245645108,"tripEndedAtText":"14/12/26 07:54:05","actualDurationMin":5,"durationDiffMin":-12,"durationArrow":"UP","origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","dropoffBairroCorreios":"Macedo","dropoffBairroDiffers":false,"pickupAddressConfirmed":"navegação","dropoffAddressConfirmed":"navegação","edited":true,"updatedAt":1797245914653},
{"time":1797244556166,"source":"99","price":23,"pickupKm":1.6,"pickupMin":7,"tripKm":5,"tripMin":15,"totalKm":6.6,"totalMin":22,"rating":4.98,"dyn":2.2,"passengerTrips":48,"passengerTripsPlus":false,"perKm":3.484848484848485,"perHour":62.727272727272734,"score":87,"verdict":"REJECT","overallStatus":"PURPLE","kmStatus":"GOOD","hourStatus":"GOOD","ratingStatus":"GOOD","badReason":"Área de Risco (Rua Boa Vista & Guarulhos)","matchedBlacklist":"Rua Boa Vista & Guarulhos","pickupAddress":"O Rua Boa Vista, 1, Vila Sitio dos Morros","dropoffAddress":"Rua Joaquina de Jesus, 1199, Taboão","stopAddresses":null,"stopCount":0,"entryType":"offer","costPerKm":0.707568,"operatingCost":4.669948799999999,"manual":false,"note":null,"accepted":true,"reservation":false,"acceptedAt":1797244565539,"acceptedAtText":"14/12/26 07:36:05","acceptedVia":"marcador 1º","arrivedAt":1797244809622,"arrivedAtText":"14/12/26 07:40:09","arrivedVia":"tela","tripStartedAt":null,"tripStartedAtText":null,"tripStartedVia":null,"tripEndedAt":null,"tripEndedAtText":null,"actualDurationMin":null,"durationDiffMin":null,"durationArrow":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","dropoffBairroCorreios":"Parque Santo Agostinho","dropoffBairroDiffers":true,"pickupAddressConfirmed":"navegação","updatedAt":1797244809637}
]"""

    private val now = 1797257000000L // depois da última gravação desses cards (10:23:03)

    private val r1420 = 1797253561067L
    private val elaine = 1797244990230L
    private val r2136 = 1797251231026L
    private val deise = 1797244556166L

    private fun byTime(arr: JSONArray, t: Long): JSONObject =
        (0 until arr.length()).map { arr.getJSONObject(it) }.first { it.optLong("time") == t }

    private fun assertFixed(arr: JSONArray) {
        // R$ 14,20 das 10:06: sem o aceite falso das 10:23 (tela do Amigão lida como a 99), decisão protegida na sincronização
        byTime(arr, r1420).let { o ->
            assertFalse(o.optBoolean("accepted"))
            assertFalse(Store.liveAccepted(o))
            assertEquals(now, o.optLong("acceptEditedAt"))
            assertTrue(o.isNull("acceptedAt"))
            assertTrue(o.isNull("acceptedVia"))
            assertTrue(o.optString("note").startsWith("Aceite falso desfeito"))
        }
        // Elaine: embarque na Rua dos Corretores de Imóveis; o destino e o valor editado pelo motorista ficam
        byTime(arr, elaine).let { o ->
            assertEquals("Rua dos Corretores de Imóveis, 105, Jardim Santa Emilia", o.optString("pickupAddress"))
            assertEquals("Rua Angola, 283, Jardim Almeida", o.optString("dropoffAddress"))
            assertEquals(15.7, o.optDouble("price"), 0.001)
            assertEquals(1797245645108L, o.optLong("tripEndedAt"))
        }
        // R$ 21,36: fim às 09:52:23 (cobrança em dinheiro), 19 min de viagem e o destino da oferta de volta
        byTime(arr, r2136).let { o ->
            assertEquals(1797252743039L, o.optLong("tripEndedAt"))
            assertEquals(Store.formatDateTime(1797252743039L), o.optString("tripEndedAtText"))
            assertEquals("editado", o.optString("tripEndedVia"))
            assertEquals(19, o.optInt("actualDurationMin"))
            assertEquals(-3, o.optInt("durationDiffMin"))
            assertEquals("UP", o.optString("durationArrow"))
            assertEquals("Rua José Santino da Silva, 119, Jardim Adriana", o.optString("dropoffAddress"))
            assertFalse(o.has("dropoffAddressConfirmed"))
            assertEquals(1797251547547L, o.optLong("tripStartedAt"))
            assertEquals("PURPLE", o.optString("overallStatus")) // a área de risco continua marcada
        }
        // Deise: cancelada pela passageira às 07:43:03 (a 99 voltou a "Buscando"); a chegada das 07:40 fica
        byTime(arr, deise).let { o ->
            assertEquals(1797244983406L, o.optLong("canceledAt"))
            assertEquals(Store.formatDateTime(1797244983406L), o.optString("canceledAtText"))
            assertEquals("passageiro", o.optString("canceledBy"))
            assertTrue(o.optBoolean("accepted"))
            assertEquals(1797244809622L, o.optLong("arrivedAt"))
            assertTrue(o.isNull("tripStartedAt"))
        }
    }

    @Test fun corrigeOsQuatroCards() {
        val arr = JSONArray(real)
        assertEquals(4, Store.applyFix1412(arr, now).size)
        assertFixed(arr)
    }

    @Test fun segundaVezNaoMudaNada() {
        val arr = JSONArray(real)
        Store.applyFix1412(arr, now)
        val once = arr.toString()
        assertTrue(Store.applyFix1412(arr, now + 60_000L).isEmpty())
        assertEquals(once, arr.toString())
    }

    /** O tablet ainda tem os cards antigos: a correção vale nos dois sentidos da sincronização, sem nada voltar. */
    @Test fun sincronizacaoNaoDesfazACorrecao() {
        val fixed = JSONArray(real)
        Store.applyFix1412(fixed, now)
        Store.stampUpdated(JSONArray(real), fixed, now) // o que o saveHistory faz antes do envio
        val old = JSONArray(real)
        val onTablet = JSONArray()
        val onPhone = JSONArray()
        for (t in listOf(r1420, elaine, r2136, deise)) {
            onTablet.put(Store.mergeCard(JSONObject(byTime(old, t).toString()), JSONObject(byTime(fixed, t).toString())))
            onPhone.put(Store.mergeCard(JSONObject(byTime(fixed, t).toString()), JSONObject(byTime(old, t).toString())))
        }
        assertFixed(onTablet)
        assertFixed(onPhone)
    }

    /** 2ª correção: valores finais da lista da 99 (08:59 R$ 9,16 e Elaine R$ 15,90), com o anterior riscado. */
    @Test fun valoresFinaisDaListaDa99() {
        val arr = JSONArray(real)
        arr.put(JSONObject("""{"time":1797249554116,"source":"99","price":8.6,"totalKm":3.241,"totalMin":11,"accepted":true,"tripStartedAt":1797250128394,"tripEndedAt":1797250608233,"overallStatus":"REGULAR"}"""))
        val changed = Store.applyFix1412b(arr)
        assertEquals(2, changed.size)
        byTime(arr, 1797249554116L).let { o ->
            assertEquals(9.16, o.optDouble("price"), 0.001)
            assertEquals(8.6, o.optDouble("listedPrice"), 0.001)
            assertEquals(9.16, o.optDouble("finalValue"), 0.001)
        }
        byTime(arr, elaine).let { o ->
            assertEquals(15.9, o.optDouble("price"), 0.001)
            assertEquals(15.7, o.optDouble("listedPrice"), 0.001)
        }
        assertTrue(Store.applyFix1412b(arr).isEmpty()) // segunda vez: nada
    }

    /** Recompensa lançada à mão (R$ 15,40) + central de ganhos lida depois: o card automático não duplica. */
    @Test fun recompensaManualNaoDuplica() {
        val start = 1797217200000L // 14/12 00:00 (-03)
        val end = start + 24 * 3600_000L
        val arr = JSONArray()
            .put(JSONObject("""{"time":${start + 6 * 3600_000L},"source":"99","price":15.4,"entryType":"bonus","manual":true}"""))
        val manual = Store.manualBonus99(arr, start, end)
        assertEquals(15.4, manual, 0.001)
        assertEquals(0.0, Store.missingRewards(96.72, 15.4 - manual, 81.32 + manual), 0.001)
        // Sem bônus manual, o card automático continua trazendo a recompensa inteira
        assertEquals(15.4, Store.missingRewards(96.72, 15.4, 81.32), 0.001)
        // O card automático não conta como manual
        val auto = JSONArray().put(JSONObject("""{"time":${start + 12 * 3600_000L},"source":"99","price":15.4,"entryType":"bonus","autoRewards":true}"""))
        assertEquals(0.0, Store.manualBonus99(auto, start, end), 0.001)
    }

    /** Card que já não está como foi lido (ex.: corrigido à mão antes da atualização) fica como está. */
    @Test fun cardJaMudadoFicaComoEsta() {
        val arr = JSONArray(real)
        byTime(arr, r1420).put("accepted", false)
        byTime(arr, elaine).put("pickupAddress", "Rua dos Corretores de Imóveis, 105")
        byTime(arr, r2136).put("tripEndedAt", 1797252800000L)
        byTime(arr, deise).put("canceledAt", 1797244990000L).put("canceledBy", "manual")
        val before = arr.toString()
        assertTrue(Store.applyFix1412(arr, now).isEmpty())
        assertEquals(before, arr.toString())
    }
}
