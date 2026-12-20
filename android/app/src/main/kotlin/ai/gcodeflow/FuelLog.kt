package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.round

/**
 * Registro de abastecimentos: a cada abastecimento o motorista anota o odômetro parcial (zerado no abastecimento
 * anterior) e o valor pago. Litros = valor ÷ preço do litro; km/l do abastecimento = km ÷ litros.
 * Média geral = soma dos km ÷ soma dos litros (cada abastecimento pesa pelo que rodou).
 *
 * Cada abastecimento é de uma energia ("fuel": gasolina, etanol, diesel, gnv, eletrico; sem o campo = gasolina) e a
 * média é por energia: km/l, km/m³ (GNV) ou km/kWh (elétrico) não se misturam.
 *
 * Guardado como JSON `[{"id": ms, "km": 412.0, "amount": 200.0, "price": 6.19, "fuel": "gasolina", "updatedAt": ms}]`.
 * Apagar deixa `"deleted": true` (assim a exclusão também chega ao outro aparelho). Junção por id: vale a alteração
 * mais recente (updatedAt) — edição, exclusão ou desfazer; no empate, a exclusão.
 */
object FuelLog {
    fun parse(raw: String?): JSONArray = try {
        if (raw.isNullOrBlank()) JSONArray() else JSONArray(raw)
    } catch (_: Exception) { JSONArray() }

    fun withEntry(log: JSONArray, id: Long, km: Double, amount: Double, price: Double, fuel: String = "gasolina"): JSONArray {
        val out = JSONArray(log.toString())
        out.put(JSONObject().put("id", id).put("km", km).put("amount", amount).put("price", price).put("fuel", fuel).put("updatedAt", id))
        return out
    }

    /** Corrige um abastecimento lançado errado (mantém o id e a data). */
    fun withEdited(log: JSONArray, id: Long, km: Double, amount: Double, price: Double, fuel: String, at: Long): JSONArray {
        val out = JSONArray(log.toString())
        for (i in 0 until out.length()) {
            val o = out.optJSONObject(i) ?: continue
            if (o.optLong("id") == id) o.put("km", km).put("amount", amount).put("price", price).put("fuel", fuel).put("updatedAt", at)
        }
        return out
    }

    fun fuelOf(o: JSONObject): String = o.optString("fuel", "").ifBlank { "gasolina" }

    fun withDeleted(log: JSONArray, id: Long, deleted: Boolean = true, at: Long = System.currentTimeMillis()): JSONArray {
        val out = JSONArray(log.toString())
        for (i in 0 until out.length()) {
            val o = out.optJSONObject(i) ?: continue
            if (o.optLong("id") == id) { if (deleted) o.put("deleted", true) else o.remove("deleted"); o.put("updatedAt", at) }
        }
        return out
    }

    fun merge(local: JSONArray, incoming: JSONArray): JSONArray {
        val out = JSONArray(local.toString())
        val byId = HashMap<Long, JSONObject>()
        for (i in 0 until out.length()) out.optJSONObject(i)?.let { byId[it.optLong("id")] = it }
        for (i in 0 until incoming.length()) {
            val r = incoming.optJSONObject(i) ?: continue
            val mine = byId[r.optLong("id")]
            if (mine == null) { out.put(JSONObject(r.toString())); byId[r.optLong("id")] = r; continue }
            val newer = r.optLong("updatedAt", 0L) > mine.optLong("updatedAt", 0L)
            val tieDeleted = r.optLong("updatedAt", 0L) == mine.optLong("updatedAt", 0L) && r.optBoolean("deleted", false)
            if (newer || tieDeleted) {
                for (k in listOf("km", "amount", "price", "fuel", "kind", "updatedAt")) if (r.has(k)) mine.put(k, r.get(k))
                if (r.optBoolean("deleted", false)) mine.put("deleted", true) else mine.remove("deleted")
            }
        }
        return out
    }

    /** Abastecimentos válidos (não apagados, com km, valor e preço), do mais antigo ao mais novo. */
    fun entries(log: JSONArray): List<JSONObject> =
        (0 until log.length()).mapNotNull { log.optJSONObject(it) }
            .filter { !it.optBoolean("deleted", false) && it.optDouble("km", 0.0) > 0 && it.optDouble("amount", 0.0) > 0 && it.optDouble("price", 0.0) > 0 }
            .sortedBy { it.optLong("id") }

    fun liters(o: JSONObject): Double = o.optDouble("amount", 0.0) / o.optDouble("price", 1.0)

    fun kmPerLiter(o: JSONObject): Double = liters(o).let { if (it > 0) o.optDouble("km", 0.0) / it else 0.0 }

    /** Média de uma energia (soma dos km ÷ soma das unidades); null sem abastecimento dela. */
    fun average(log: JSONArray, fuel: String = "gasolina"): Double? {
        val es = entries(log).filter { fuelOf(it) == fuel }
        val l = es.sumOf { liters(it) }
        return if (es.isEmpty() || l <= 0) null else round2(es.sumOf { it.optDouble("km", 0.0) } / l)
    }

    /** Abastecimento válido mais novo de [fuel] (pela data), ou null. */
    fun latest(log: JSONArray, fuel: String): JSONObject? = entries(log).lastOrNull { fuelOf(it) == fuel }

    /**
     * Custos do veículo seguindo os abastecimentos (pedido de 19/12), de [before] para [after]:
     *  - rendimento de cada energia = a média dela no registro (a do Início);
     *  - preço por unidade = o do abastecimento mais novo, só quando chega um mais novo ou ele é corrigido. Apagar
     *    não mexe no preço, e o preço digitado nas configurações depois do último abastecimento vale até o próximo
     *    (é ele que a gaveta de abastecimento já traz preenchido).
     * A energia em uso também vai para "fuelPrice"/"kmPerLiter" (o custo por km do nativo, [VehicleCost]). Retorna o
     * JSON novo; null sem mudança ou sem custos configurados (nada é criado do zero).
     */
    fun costWithFuel(costJson: String?, before: JSONArray, after: JSONArray): String? {
        if (costJson.isNullOrBlank()) return null
        val o = try { JSONObject(costJson) } catch (_: Exception) { return null }
        val inUse = o.optString("fuelInUse", "").ifBlank { "gasolina" }
        val prices = o.optJSONObject("fuelPrices") ?: JSONObject().apply {
            // Versão antiga: um preço e um rendimento só, da energia em uso
            o.optDouble("fuelPrice", 0.0).takeIf { it > 0 }?.let { put(inUse, it) }
        }
        val eff = o.optJSONObject("fuelEfficiency") ?: JSONObject().apply {
            o.optDouble("kmPerLiter", 0.0).takeIf { it > 0 }?.let { put(inUse, it) }
        }
        var changed = false
        for (f in entries(after).map { fuelOf(it) }.toSet()) {
            average(after, f)?.let { avg ->
                if (eff.optDouble(f, -1.0) != avg) { eff.put(f, avg); changed = true }
            }
            val newest = latest(after, f) ?: continue
            val old = latest(before, f)
            val price = newest.optDouble("price", 0.0)
            val newer = old == null || newest.optLong("id") > old.optLong("id") ||
                (newest.optLong("id") == old.optLong("id") && price != old.optDouble("price", 0.0))
            if (newer && price > 0 && prices.optDouble(f, -1.0) != price) { prices.put(f, price); changed = true }
        }
        if (!changed) return null
        o.put("fuelPrices", prices).put("fuelEfficiency", eff)
        if (prices.has(inUse)) o.put("fuelPrice", prices.optDouble(inUse))
        if (eff.has(inUse)) o.put("kmPerLiter", eff.optDouble(inUse))
        return o.toString()
    }

    /** Para o app: cada abastecimento com unidades, rendimento e a média acumulada da energia dele até ali. */
    fun status(log: JSONArray): Map<String, Any?> {
        val km = HashMap<String, Double>()
        val lt = HashMap<String, Double>()
        val n = HashMap<String, Int>()
        val list = entries(log).map {
            val f = fuelOf(it)
            val l = liters(it)
            km[f] = (km[f] ?: 0.0) + it.optDouble("km", 0.0)
            lt[f] = (lt[f] ?: 0.0) + l
            n[f] = (n[f] ?: 0) + 1
            mapOf(
                "id" to it.optLong("id"),
                "fuel" to f,
                "km" to it.optDouble("km", 0.0),
                "amount" to it.optDouble("amount", 0.0),
                "price" to it.optDouble("price", 0.0),
                "liters" to round2(l),
                "kmPerLiter" to round2(kmPerLiter(it)),
                "average" to round2(km[f]!! / lt[f]!!),
            )
        }
        val byFuel = km.keys.associateWith { f ->
            mapOf("average" to round2(km[f]!! / lt[f]!!), "totalKm" to round2(km[f]!!), "totalLiters" to round2(lt[f]!!), "count" to n[f])
        }
        return mapOf("entries" to list, "byFuel" to byFuel)
    }

    private fun round2(v: Double) = round(v * 100.0) / 100.0
}
