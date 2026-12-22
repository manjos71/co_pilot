package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Coordenada que o app da corrida manda ao GPS → trecho do card → endereço (21/12). Coordenadas neutras (Avenida Paulista). */
class NavPointsTest {
    private val t0 = 1_797_850_000_000L
    private val min = 60_000L
    private val a = -23.5614 to -46.6559
    private val b = -23.5505 to -46.6333
    private val c = -23.5874 to -46.6576

    private fun ride(time: Long, start: Long? = null, end: Long? = null, canceled: Long? = null, source: String = "99", stops: Int = 0,
                     pick: String? = null, drop: String? = null) = JSONObject()
        .put("time", time).put("source", source).put("accepted", true).put("entryType", "offer").put("acceptedAt", time)
        .put("tripStartedAt", start ?: JSONObject.NULL).put("tripEndedAt", end ?: JSONObject.NULL).put("canceledAt", canceled ?: JSONObject.NULL)
        .put("stopCount", stops).put("pickupAddress", pick ?: JSONObject.NULL).put("dropoffAddress", drop ?: JSONObject.NULL)

    private fun p(at: Long, pos: Pair<Double, Double>, source: String = "99") = NavPoints.Point(source, pos.first, pos.second, at)
    private fun at(o: JSONObject, leg: String, pos: Pair<Double, Double>) =
        o.has(leg + "Lat") && NavPoints.meters(o.getDouble(leg + "Lat"), o.getDouble(leg + "Lng"), pos.first, pos.second) < 1.0

    @Test fun antesDoInicioEEmbarqueDepoisEDestino() {
        val o = ride(t0, t0 + 6 * min, t0 + 20 * min)
        val arr = JSONArray().put(o)
        val changed = NavPoints.assign(arr, listOf(p(t0 + 10_000, a), p(t0 + 7 * min, b)))
        assertEquals(1, changed.size)
        assertTrue(at(o, "pickup", a)); assertTrue(at(o, "dropoff", b))
        // De novo não muda nada
        assertTrue(NavPoints.assign(arr, listOf(p(t0 + 10_000, a), p(t0 + 7 * min, b))).isEmpty())
    }

    @Test fun aceiteVistoComAtraso() {
        // O GPS foi aberto 40 s antes de o aceite ser lido: ainda é o embarque dela
        val o = ride(t0 + 40_000)
        NavPoints.assign(JSONArray().put(o), listOf(p(t0, a)))
        assertTrue(at(o, "pickup", a))
    }

    @Test fun inicioLidoComAtrasoNaoTrocaEmbarquePorDestino() {
        // Destino aberto 30 s antes de o início ser lido
        val o = ride(t0, t0 + 8 * min, t0 + 20 * min)
        NavPoints.assign(JSONArray().put(o), listOf(p(t0 + 10_000, a), p(t0 + 8 * min - 30_000, b)))
        assertTrue(at(o, "pickup", a)); assertTrue(at(o, "dropoff", b))
    }

    @Test fun inicioLidoDepoisRefazOTrecho() {
        val o = ride(t0, pick = "R. Lud9 9".let { null })
        val pts = listOf(p(t0 + 10_000, a), p(t0 + 8 * min, b))
        val arr = JSONArray().put(o)
        NavPoints.assign(arr, pts)
        assertTrue("sem início lido, o último lugar aberto parece o embarque", at(o, "pickup", b))
        o.put("pickupAddress", "Rua B, 1").put("pickupAddressVia", "gps")
        o.put("tripStartedAt", t0 + 8 * min + 5_000)
        NavPoints.assign(arr, pts)
        assertTrue(at(o, "pickup", a)); assertTrue(at(o, "dropoff", b))
        assertEquals("gps-antigo", o.getString("pickupAddressVia"))
        assertTrue(NavPoints.wants(o, "pickup"))
    }

    @Test fun encadeadaCadaUmaComODela() {
        // A seguinte foi aceita com o passageiro da primeira a bordo
        val first = ride(t0, t0 + 5 * min, t0 + 20 * min)
        val next = ride(t0 + 15 * min, t0 + 27 * min, t0 + 40 * min)
        val arr = JSONArray().put(next).put(first)
        NavPoints.assign(arr, listOf(p(t0 + 10_000, a), p(t0 + 6 * min, b), p(t0 + 20 * min + 20_000, c), p(t0 + 28 * min, a)))
        assertTrue(at(first, "pickup", a)); assertTrue(at(first, "dropoff", b))
        assertTrue(at(next, "pickup", c)); assertTrue(at(next, "dropoff", a))
    }

    @Test fun encadeadaComOFimDaPrimeiraLidoDepois() {
        // O embarque da seguinte foi aberto 40 s antes de o fim da primeira ser lido
        val first = ride(t0, t0 + 5 * min, t0 + 20 * min)
        val next = ride(t0 + 15 * min)
        NavPoints.assign(JSONArray().put(next).put(first), listOf(p(t0 + 6 * min, b), p(t0 + 20 * min - 40_000, c)))
        assertTrue(at(first, "dropoff", b)); assertTrue(at(next, "pickup", c))
    }

    @Test fun cadaPlataformaComASua() {
        val o = ride(t0, t0 + 6 * min, source = "Uber")
        assertTrue(NavPoints.assign(JSONArray().put(o), listOf(p(t0 + 10_000, a, "99"))).isEmpty())
        assertFalse(o.has("pickupLat"))
    }

    @Test fun comParadaSoOUltimoLugarEODestino() {
        val o = ride(t0, t0 + 5 * min, t0 + 30 * min, stops = 1)
        val arr = JSONArray().put(o)
        NavPoints.assign(arr, listOf(p(t0 + 6 * min, b)))
        assertFalse("só a parada foi aberta", o.has("dropoffLat"))
        NavPoints.assign(arr, listOf(p(t0 + 6 * min, b), p(t0 + 15 * min, c)))
        assertTrue(at(o, "dropoff", c))
    }

    @Test fun canceladaNaoRecebeOLugarDaProxima() {
        val gone = ride(t0, canceled = t0 + 3 * min)
        val next = ride(t0 + 5 * min)
        NavPoints.assign(JSONArray().put(next).put(gone), listOf(p(t0 + 5 * min + 10_000, b)))
        assertFalse(gone.has("pickupLat")); assertTrue(at(next, "pickup", b))
    }

    @Test fun preencheSoOQueFalhou() {
        fun o(text: String?, conf: String? = null, via: String? = null, source: String = "99") = JSONObject().put("time", t0).put("source", source)
            .put("dropoffAddress", text ?: JSONObject.NULL).put("dropoffLat", b.first).put("dropoffLng", b.second)
            .apply { conf?.let { put("dropoffAddressConfirmed", it) }; via?.let { put("dropoffAddressVia", it) } }
        val gps = "Rua Boa Vista, 130, Centro, São Paulo - SP"

        val unread = o(null).put("dropoffAddressRaw", "Av. Ma 4")
        assertTrue(NavPoints.wants(unread, "dropoff"))
        assertTrue(NavPoints.apply(unread, "dropoff", gps))
        assertEquals(gps, unread.getString("dropoffAddress")); assertEquals("gps", unread.getString("dropoffAddressVia"))
        assertFalse(unread.has("dropoffAddressRaw")); assertFalse(NavPoints.wants(unread, "dropoff"))
        assertTrue("exato: nenhuma leitura troca", CardAddress.isProtected(unread, "dropoffAddress"))

        // Rua sem número da Uber: ganha o número só se for a mesma rua
        val street = o("R. Boa Vista, Centro", source = "Uber")
        assertTrue(NavPoints.wants(street, "dropoff"))
        NavPoints.apply(street, "dropoff", gps)
        assertEquals("Rua Boa Vista, 130, Centro", street.getString("dropoffAddress"))
        val other = o("Rua XV de Novembro, Centro", source = "Uber")
        NavPoints.apply(other, "dropoff", gps)
        assertEquals("Rua XV de Novembro, Centro", other.getString("dropoffAddress"))
        assertEquals(6, other.getInt("dropoffGpsTries"))

        // Bairro cortado: fica o número da plataforma, com o bairro e a cidade da coordenada
        val cut = o("Rua Boa Vista, 128, Jardim")
        assertTrue(NavPoints.wants(cut, "dropoff"))
        NavPoints.apply(cut, "dropoff", gps)
        assertEquals("Rua Boa Vista, 128, Centro, São Paulo - SP", cut.getString("dropoffAddress"))

        // Trocado pela navegação da tela por outra rua: vale a coordenada
        val swapped = o("Rua Direita, 9, Sé", conf = "navegação")
        NavPoints.apply(swapped, "dropoff", gps)
        assertEquals(gps, swapped.getString("dropoffAddress"))

        // Certo, escrito pelo motorista ou já do GPS: não pergunta
        assertFalse(NavPoints.wants(o("Rua Direita, 9, Sé, São Paulo - SP"), "dropoff"))
        assertFalse(NavPoints.wants(o("Casa da Dona Rita", via = "manual"), "dropoff"))
        assertFalse(NavPoints.wants(o("Rua Boa Vista, 130", via = "gps"), "dropoff"))
    }

    @Test fun desisteDepoisDeSeisTentativas() {
        val o = JSONObject().put("time", t0).put("source", "99").put("pickupAddress", JSONObject.NULL).put("pickupLat", a.first).put("pickupLng", a.second)
        val arr = JSONArray().put(o)
        assertEquals(1, NavPoints.pending(arr, t0 + min).size)
        o.put("pickupGpsTries", 6)
        assertTrue(NavPoints.pending(arr, t0 + min).isEmpty())
        o.remove("pickupGpsTries")
        assertTrue("passados 2 dias não pergunta mais", NavPoints.pending(arr, t0 + 3 * 24 * 60 * min).isEmpty())
    }

    @Test fun donoDaNavegacao() {
        val now = t0
        assertEquals("99", NavRelay.ownerOf("com.app99.driver", null, now))
        // O próprio Waze reabre a tela dele com o destino: é do app de corrida tocado há pouco
        assertEquals("99", NavRelay.ownerOf("com.waze", "99" to now - 3_000, now))
        assertNull(NavRelay.ownerOf("com.waze", "99" to now - 60_000, now))
        assertNull(NavRelay.ownerOf("com.android.chrome", "99" to now - 1_000, now))
        assertNull(NavRelay.ownerOf("com.waze", null, now))
    }

    @Test fun destinoDoWazeDa99() {
        val t = NavRelay.targetOf("waze://?ll=-23.5614,-46.6559&navigate=yes")!!
        assertEquals(-23.5614, t.lat!!, 1e-9); assertNull(t.text)
        val s = NavRelay.targetOf("waze://?q=Avenida%20Paulista%2C%201578&ll=-23.5614,-46.6559&n=T")!!
        assertEquals(-46.6559, s.lng!!, 1e-9); assertEquals("Avenida Paulista, 1578", s.text)
    }

    @Test fun guardaPorDoisDiasSemRepetir() {
        var list = NavPoints.add(emptyList(), p(t0, a))
        list = NavPoints.add(list, p(t0 + 1_000, a))
        assertEquals("a mesma abertura lida duas vezes", 1, NavPoints.add(emptyList(), p(t0, a)).size)
        list = NavPoints.add(list, p(t0 + 49 * 3600_000L, b))
        assertEquals(1, list.size)
        assertEquals(b.first, list[0].lat, 1e-9)
        assertEquals(list[0], NavPoints.fromJson(list[0].toJson()))
    }
}
