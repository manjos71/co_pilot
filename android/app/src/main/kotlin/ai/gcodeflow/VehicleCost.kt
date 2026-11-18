package ai.gcodeflow

import org.json.JSONObject

/**
 * Custo operacional por km do veículo (Settings → Custos do Veículo; mesma conta do Flutter, vehicle_cost.dart).
 * JSON em Settings.costConfigJson. Manutenção é mensal (R$/mês), convertida pelos km/mês (km/ano ÷ 12).
 */
object VehicleCost {
    fun perKm(json: String?): Double? {
        if (json.isNullOrBlank()) return null
        return try {
            val o = JSONObject(json)
            fun d(k: String) = o.optDouble(k, 0.0).takeIf { !it.isNaN() && it > 0 } ?: 0.0
            val annualKm = d("annualKm")
            val maintMonthly = if (o.has("maintenanceMonthly")) d("maintenanceMonthly") else d("maintenancePerKm") * annualKm / 12
            val total =
                (if (d("kmPerLiter") > 0) d("fuelPrice") / d("kmPerLiter") else 0.0) +
                    (if (d("tireLifeKm") > 0) d("tireSetPrice") / d("tireLifeKm") else 0.0) +
                    (if (d("oilIntervalKm") > 0) d("oilChangePrice") / d("oilIntervalKm") else 0.0) +
                    (if (annualKm > 0) d("annualDocs") / annualKm else 0.0) +
                    (if (annualKm > 0) maintMonthly / (annualKm / 12) else 0.0) +
                    d("vehicleValue") * d("depreciationPct10k") / 100.0 / 10_000.0
            total.takeIf { it > 0.0 }
        } catch (_: Exception) { null }
    }

    fun showOnOverlay(json: String?): Boolean = try {
        json != null && JSONObject(json).optBoolean("showOnOverlay", true)
    } catch (_: Exception) { false }
}
