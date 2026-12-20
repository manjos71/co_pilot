package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Custos do veículo seguindo os abastecimentos (19/12): rendimento = média do Início; preço = o do abastecimento mais
 * novo (e o preço digitado nas configurações vale até o próximo abastecimento).
 */
class FuelCostSyncTest {
    // Configuração do motorista em 19/12: etanol a R$ 3,59, rendimento 6,2 km/l
    private val cost = JSONObject()
        .put("fuelInUse", "etanol").put("fuelPrice", 3.59).put("kmPerLiter", 6.2).put("powertrain", "flex")
        .put("fuelPrices", JSONObject().put("gasolina", 0.0).put("etanol", 3.59))
        .put("fuelEfficiency", JSONObject().put("gasolina", 0.0).put("etanol", 6.2))
        .put("tireSetPrice", 1600.0).put("tireLifeKm", 40000.0)
        .toString()

    // Os 4 abastecimentos de etanol registrados de 12/12 a 18/12 (média 6,38 km/l)
    private fun log(): JSONArray {
        var l = JSONArray()
        l = FuelLog.withEntry(l, 1797083160000L, 103.0, 72.13, 3.64, "etanol")
        l = FuelLog.withEntry(l, 1797195540000L, 219.4, 110.95, 3.64, "etanol")
        l = FuelLog.withEntry(l, 1797365520000L, 177.6, 110.64, 3.66, "etanol")
        l = FuelLog.withEntry(l, 1797597540000L, 229.3, 121.16, 3.59, "etanol")
        return l
    }

    private fun obj(json: String?) = JSONObject(json!!)

    @Test
    fun ajusteUnicoSoAlinhaORendimento() {
        val l = log()
        val out = obj(FuelLog.costWithFuel(cost, l, l))
        assertEquals(6.38, out.getJSONObject("fuelEfficiency").getDouble("etanol"), 0.001)
        assertEquals(6.38, out.getDouble("kmPerLiter"), 0.001) // energia em uso: o custo por km do nativo
        assertEquals(3.59, out.getDouble("fuelPrice"), 0.001) // preço não muda sem abastecimento novo
        assertEquals(1600.0, out.getDouble("tireSetPrice"), 0.001) // o resto fica como estava
        // Já alinhado: nada a fazer
        assertNull(FuelLog.costWithFuel(out.toString(), l, l))
    }

    @Test
    fun abastecimentoNovoLevaPrecoEMedia() {
        val before = log()
        val after = FuelLog.withEntry(before, 1797700000000L, 210.0, 120.0, 3.79, "etanol")
        val out = obj(FuelLog.costWithFuel(cost, before, after))
        assertEquals(3.79, out.getJSONObject("fuelPrices").getDouble("etanol"), 0.001)
        assertEquals(3.79, out.getDouble("fuelPrice"), 0.001)
        assertEquals(FuelLog.average(after, "etanol")!!, out.getDouble("kmPerLiter"), 0.001)
        // A gasolina, sem abastecimento, fica como estava
        assertEquals(0.0, out.getJSONObject("fuelPrices").getDouble("gasolina"), 0.001)
    }

    @Test
    fun precoDigitadoNasConfiguracoesValeAteOProximoAbastecimento() {
        val l = log()
        // Motorista digitou R$ 3,49 nas configurações depois do último abastecimento
        val typed = JSONObject(cost).put("fuelPrice", 3.49)
            .put("fuelPrices", JSONObject().put("gasolina", 0.0).put("etanol", 3.49)).toString()
        // Apagar um abastecimento antigo muda a média, mas não o preço digitado
        val first = FuelLog.entries(l).first().getLong("id")
        val out = obj(FuelLog.costWithFuel(typed, l, FuelLog.withDeleted(l, first, true, 1797700000000L)))
        assertEquals(3.49, out.getDouble("fuelPrice"), 0.001)
        // Apagar o mais novo também não volta o preço para o do anterior
        val last = FuelLog.entries(l).last().getLong("id")
        val out2 = FuelLog.costWithFuel(typed, l, FuelLog.withDeleted(l, last, true, 1797700000000L))
        assertEquals(3.49, obj(out2).getDouble("fuelPrice"), 0.001)
    }

    @Test
    fun corrigirOUltimoAbastecimentoCorrigeOPreco() {
        val before = log()
        val last = FuelLog.entries(before).last()
        val after = FuelLog.withEdited(before, last.getLong("id"), 229.3, 121.16, 3.69, "etanol", 1797700000000L)
        assertEquals(3.69, obj(FuelLog.costWithFuel(cost, before, after)).getDouble("fuelPrice"), 0.001)
        // Corrigir um antigo muda a média, não o preço
        val first = FuelLog.entries(before).first()
        val after2 = FuelLog.withEdited(before, first.getLong("id"), 103.0, 72.13, 3.99, "etanol", 1797700000000L)
        assertEquals(3.59, obj(FuelLog.costWithFuel(cost, before, after2)).getDouble("fuelPrice"), 0.001)
    }

    @Test
    fun outraEnergiaSoMudaOsValoresDela() {
        val before = log()
        val after = FuelLog.withEntry(before, 1797700000000L, 300.0, 149.75, 5.99, "gasolina")
        val out = obj(FuelLog.costWithFuel(cost, before, after))
        assertEquals(5.99, out.getJSONObject("fuelPrices").getDouble("gasolina"), 0.001)
        assertEquals(12.0, out.getJSONObject("fuelEfficiency").getDouble("gasolina"), 0.001)
        // Em uso continua o etanol
        assertEquals(3.59, out.getDouble("fuelPrice"), 0.001)
    }

    @Test
    fun semCustosConfiguradosNadaECriado() {
        val l = log()
        assertNull(FuelLog.costWithFuel(null, JSONArray(), l))
        assertNull(FuelLog.costWithFuel("", JSONArray(), l))
        // Versão antiga (um preço e um rendimento só): vira por energia
        val old = JSONObject().put("fuelInUse", "etanol").put("fuelPrice", 3.59).put("kmPerLiter", 6.2).toString()
        val out = FuelLog.costWithFuel(old, l, l)
        assertNotNull(out)
        assertEquals(6.38, obj(out).getJSONObject("fuelEfficiency").getDouble("etanol"), 0.001)
        assertEquals(3.59, obj(out).getJSONObject("fuelPrices").getDouble("etanol"), 0.001)
    }
}
