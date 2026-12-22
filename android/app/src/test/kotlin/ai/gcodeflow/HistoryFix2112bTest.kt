package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Correção autorizada na noite de 21/12 (Uber 15:27/15:30/16:04 e taxa de 1% do inDrive): os cards como estavam nos aparelhos. */
class HistoryFix2112bTest {
    private fun uber1527() = JSONObject().put("time", HistoryFix2112b.UBER_1527).put("source", "Uber").put("price", 6.06)
        .put("pickupAddress", "R. Anhumas, Vila São João Batista, Guarulhos")
        .put("dropoffAddress", "Condomínio Ilhas Gregas, R. Anhumas, 489 - Vila São João Batista, Guarulhos - SP, 07134-060")
        .put("tripStartedAt", 1797877689497L).put("tripEndedAt", 1797877698242L).put("tripKm", 1.9).put("tripMin", 6)
    private fun uber1530() = JSONObject().put("time", HistoryFix2112b.UBER_1530).put("source", "Uber").put("price", 0)
        .put("dropoffAddress", "Rua Pedro Fernandes Biscaino, 235 - Morros, Guarulhos - SP, 07135-030")
        .put("tripStartedAt", 1797877836880L).put("tripEndedAt", 1797878166263L).put("tripMin", 5)
    private fun uber1604() = JSONObject().put("time", HistoryFix2112b.UBER_1604).put("source", "Uber").put("price", 17.05)
    private fun inDrive0710() = JSONObject().put("time", HistoryFix2112b.INDRIVE_0710).put("source", "inDrive").put("price", 24)
        .put("pickupAddress", "Rua Samuel Libório de Ávila, 419 (Jardim Adriana, Guarulhos - SP)").put("dropoffAddress", "Rua Paua")
    private fun inDrive1617() = JSONObject().put("time", HistoryFix2112b.INDRIVE_1617).put("source", "inDrive").put("price", 16)
    private fun other() = JSONObject().put("time", 1797870000000L).put("source", "99").put("price", 12.0)

    private fun all() = JSONArray(listOf(inDrive1617(), uber1604(), uber1530(), uber1527(), other(), inDrive0710()))

    @Test fun osDoisCardsDas15_26ViramUm_e16_04Sai() {
        val arr = all()
        val r = HistoryFix2112b.apply(arr)
        assertEquals(listOf(HistoryFix2112b.UBER_1530, HistoryFix2112b.UBER_1604), r.deleted)
        val o = r.changed.single { it.getLong("time") == HistoryFix2112b.UBER_1527 }
        assertEquals("Condomínio Ilhas Gregas, R. Anhumas, 489, Vila São João Batista, Guarulhos - SP", o.getString("pickupAddress"))
        assertEquals("Rua Pedro Fernandes Biscaino, 235, Morros, Guarulhos - SP", o.getString("dropoffAddress"))
        assertEquals(1797877836880L, o.getLong("tripStartedAt"))
        assertEquals(1797878166263L, o.getLong("tripEndedAt"))
        assertEquals(1.78, o.getDouble("tripKm"), 0.001)
        assertEquals(5, o.getInt("tripMin"))
        // O de antes fica guardado, para desfazer
        assertEquals(6.06, r.before.getJSONObject(r.changed.indexOf(o)).getDouble("price"), 0.001)
        assertEquals(1.9, (0 until r.before.length()).map { r.before.getJSONObject(it) }.single { it.getLong("time") == HistoryFix2112b.UBER_1527 }.getDouble("tripKm"), 0.001)
    }

    @Test fun inDrive_taxaDe1PorCento_eODestinoCortado() {
        val r = HistoryFix2112b.apply(all())
        val a = r.changed.single { it.getLong("time") == HistoryFix2112b.INDRIVE_0710 }
        val b = r.changed.single { it.getLong("time") == HistoryFix2112b.INDRIVE_1617 }
        assertEquals(1.0, a.getDouble("feePct"), 0.001)
        assertEquals(1.0, b.getDouble("feePct"), 0.001)
        assertEquals("Rua Pauapixuna (Picanço, Guarulhos - SP)", a.getString("dropoffAddress"))
        // Valor oferecido não muda
        assertEquals(24.0, a.getDouble("price"), 0.001)
        // Só os três cards: o da 99 fica como está
        assertEquals(listOf(HistoryFix2112b.UBER_1527, HistoryFix2112b.INDRIVE_1617, HistoryFix2112b.INDRIVE_0710).sorted(), r.changed.map { it.getLong("time") }.sorted())
    }

    @Test fun segundaVez_ouCardJaEditado_naoMexeEmNada() {
        val arr = all()
        val r = HistoryFix2112b.apply(arr)
        val kept = JSONArray((0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.getLong("time") !in r.deleted })
        assertTrue(HistoryFix2112b.apply(kept).isEmpty)
        // Taxa já posta pelo motorista, destino já corrigido, outro valor no 16:04: fica como está
        val edited = JSONArray(listOf(
            inDrive0710().put("feePct", 12.81).put("dropoffAddress", "Rua Pauapixuna, 50"),
            uber1604().put("price", 17.5),
            uber1527().put("tripKm", 2.4).put("pickupAddress", "Rua X, 1"),
        ))
        val e = HistoryFix2112b.apply(edited)
        assertTrue(e.deleted.isEmpty())
        val o = e.changed.single()
        assertEquals(HistoryFix2112b.UBER_1527, o.getLong("time"))
        assertEquals("Rua X, 1", o.getString("pickupAddress"))
        assertEquals(2.4, o.getDouble("tripKm"), 0.001)
        assertFalse(e.log.any { it.contains("inDrive") })
    }
}
