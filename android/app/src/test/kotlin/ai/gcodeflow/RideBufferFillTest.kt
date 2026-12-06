package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 25/11: cada toque no botão GPS do tablet virava uma corrida de R$ 0,00 na fila do popup do celular. */
class RideBufferFillTest {
    private fun ride(id: Long, src: String, price: Double, vararg a: Pair<String, String>) = JSONObject()
        .put("id", id).put("source", src).put("price", price).put("receivedAt", System.currentTimeMillis())
        .put("addresses", JSONArray().apply { a.forEach { put(JSONObject().put("label", it.first).put("text", it.second)) } })
        .put("sent", JSONArray().apply { a.forEach { _ -> put(true) } })
    private fun button(src: String, text: String) = JSONObject().put("cmd", "ride").put("source", src).put("price", 0.0)
        .put("fill", true).put("addresses", JSONArray().put(JSONObject().put("label", "DESTINO").put("text", text)))

    @Test fun destinoDoBotaoSubstituiODestinoDaCorridaDoPopup() {
        val o = JSONObject().put("current", 0).put("rides", JSONArray().put(
            ride(1, "99", 46.13, "EMBARQUE" to "Rua A, 10", "DESTINO" to "Jardim Cocaia, Guarulhos")))
        assertEquals(true, RideBuffer.fillExisting(o, button("99", "Rua Curuçá, 200, Vila Maria")))
        val r = o.getJSONArray("rides")
        assertEquals(1, r.length()) // nenhuma corrida nova na fila
        val a = r.getJSONObject(0).getJSONArray("addresses")
        assertEquals(2, a.length())
        assertEquals("Rua Curuçá, 200, Vila Maria", a.getJSONObject(1).getString("text"))
        assertFalse(r.getJSONObject(0).getJSONArray("sent").getBoolean(1)) // pronto para mandar ao GPS
        assertEquals(46.13, r.getJSONObject(0).getDouble("price"), 0.0)
    }

    @Test fun corridaSemDestinoGanhaODestino() {
        val o = JSONObject().put("current", 0).put("rides", JSONArray().put(ride(1, "Uber", 23.39, "EMBARQUE" to "Rua Tuiuti")))
        RideBuffer.fillExisting(o, button("Uber", "R. Nossa Sra. Mãe dos Homens"))
        assertEquals(2, o.getJSONArray("rides").getJSONObject(0).getJSONArray("addresses").length())
    }

    @Test fun semCorridaDaPlataformaEntraComoItemNovo() {
        val o = JSONObject().put("current", 0).put("rides", JSONArray().put(ride(1, "Uber", 23.39, "EMBARQUE" to "Rua Tuiuti")))
        assertNull(RideBuffer.fillExisting(o, button("99", "Rua X")))
        assertNull(RideBuffer.fillExisting(JSONObject(), button("99", "Rua X")))
    }

    @Test fun preferaACorridaDoPopupMesmoComOutraDaPlataformaNaFila() {
        val o = JSONObject().put("current", 0).put("rides", JSONArray()
            .put(ride(1, "99", 25.0, "EMBARQUE" to "A", "DESTINO" to "B"))
            .put(ride(2, "99", 7.4, "EMBARQUE" to "C", "DESTINO" to "D")))
        assertTrue(RideBuffer.fillExisting(o, button("99", "Destino certo"))!!)
        assertEquals("Destino certo", o.getJSONArray("rides").getJSONObject(0).getJSONArray("addresses").getJSONObject(1).getString("text"))
        assertEquals("D", o.getJSONArray("rides").getJSONObject(1).getJSONArray("addresses").getJSONObject(1).getString("text"))
    }
}
