package ai.gcodeflow

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Abastecimentos: litros = valor ÷ preço; km/l = km ÷ litros; média = soma dos km ÷ soma dos litros. */
class FuelLogTest {
    @Test
    fun litrosEKmPorLitroDoAbastecimento() {
        // R$ 200 a R$ 6,25 = 32 litros; 400 km no parcial = 12,5 km/l
        val log = FuelLog.withEntry(JSONArray(), 1L, 400.0, 200.0, 6.25)
        val e = FuelLog.entries(log).single()
        assertEquals(32.0, FuelLog.liters(e), 0.001)
        assertEquals(12.5, FuelLog.kmPerLiter(e), 0.001)
        assertEquals(12.5, FuelLog.average(log)!!, 0.001)
    }

    @Test
    fun mediaPesaPeloQueRodou() {
        var log = FuelLog.withEntry(JSONArray(), 1L, 400.0, 200.0, 6.25) // 32 l, 12,5 km/l
        log = FuelLog.withEntry(log, 2L, 100.0, 62.5, 6.25) // 10 l, 10 km/l
        // (400 + 100) / (32 + 10) = 11,90 — não a média simples 11,25
        assertEquals(11.9, FuelLog.average(log)!!, 0.001)
        @Suppress("UNCHECKED_CAST")
        val entries = FuelLog.status(log)["entries"] as List<Map<String, Any?>>
        assertEquals(12.5, entries[0]["average"] as Double, 0.001)
        assertEquals(11.9, entries[1]["average"] as Double, 0.001)
    }

    @Test
    fun apagarEDesfazer() {
        var log = FuelLog.withEntry(JSONArray(), 1L, 400.0, 200.0, 6.25)
        log = FuelLog.withDeleted(log, 1L, at = 10L)
        assertNull(FuelLog.average(log))
        log = FuelLog.withDeleted(log, 1L, deleted = false, at = 20L)
        assertEquals(12.5, FuelLog.average(log)!!, 0.001)
    }

    @Test
    fun corrigirAbastecimentoLancadoErrado() {
        var log = FuelLog.withEntry(JSONArray(), 1L, 4000.0, 200.0, 6.25) // digitou 4000 em vez de 400
        log = FuelLog.withEdited(log, 1L, 400.0, 200.0, 6.25, "gasolina", 50L)
        assertEquals(12.5, FuelLog.average(log)!!, 0.001)
        assertEquals(1, FuelLog.entries(log).size)
    }

    @Test
    fun mediaSeparadaPorEnergia() {
        var log = FuelLog.withEntry(JSONArray(), 1L, 400.0, 200.0, 6.25, "gasolina") // 12,5 km/l
        log = FuelLog.withEntry(log, 2L, 300.0, 100.0, 5.0, "gnv") // 20 m³ → 15 km/m³
        log = FuelLog.withEntry(log, 3L, 200.0, 50.0, 1.0, "eletrico") // 50 kWh → 4 km/kWh
        assertEquals(12.5, FuelLog.average(log, "gasolina")!!, 0.001)
        assertEquals(15.0, FuelLog.average(log, "gnv")!!, 0.001)
        assertEquals(4.0, FuelLog.average(log, "eletrico")!!, 0.001)
        assertNull(FuelLog.average(log, "etanol"))
        // Abastecimento antigo, sem o campo: é gasolina
        val old = JSONArray().put(org.json.JSONObject().put("id", 1L).put("km", 400.0).put("amount", 200.0).put("price", 6.25))
        assertEquals(12.5, FuelLog.average(old, "gasolina")!!, 0.001)
    }

    @Test
    fun juncaoEntreAparelhos_alteracaoMaisRecenteVence() {
        val a = FuelLog.withEntry(JSONArray(), 1L, 400.0, 200.0, 6.25)
        val b = FuelLog.withDeleted(FuelLog.withEntry(a, 2L, 100.0, 62.5, 6.25), 1L, at = 10L)
        val ab = FuelLog.merge(a, b)
        assertEquals(1, FuelLog.entries(ab).size)
        assertEquals(2L, FuelLog.entries(ab).single().optLong("id"))
        // Repetir a junção não duplica
        assertEquals(ab.toString(), FuelLog.merge(ab, b).toString())
        // Desfazer a exclusão depois, no outro aparelho: volta nos dois
        val undone = FuelLog.withDeleted(ab, 1L, deleted = false, at = 20L)
        assertEquals(2, FuelLog.entries(FuelLog.merge(b, undone)).size)
        // Edição mais recente chega; a mais antiga não sobrescreve
        val edited = FuelLog.withEdited(undone, 2L, 120.0, 62.5, 6.25, "gasolina", 30L)
        val merged = FuelLog.merge(undone, edited)
        assertEquals(120.0, FuelLog.entries(merged).first { it.optLong("id") == 2L }.optDouble("km"), 0.0)
        assertEquals(120.0, FuelLog.entries(FuelLog.merge(merged, undone)).first { it.optLong("id") == 2L }.optDouble("km"), 0.0)
    }
}
