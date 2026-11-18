package ai.gcodeflow

import org.json.JSONObject

/**
 * Custo por km do veículo (Settings → Custos do Veículo). Guardado como JSON em Settings.costConfigJson:
 * {"fuelPrice":6.19,"kmPerLiter":11,"tireSetPrice":1600,"tireLifeKm":40000,"annualDocs":3000,"annualKm":60000,
 *  "maintenancePerKm":0.10,"vehicleValue":60000,"depreciationPct10k":2,"showOnOverlay":true}
 */
object VehicleCost {
    data class Breakdown(
        val fuel: Double, val tires: Double, val docs: Double, val maintenance: Double, val depreciation: Double,
    ) {
        val total get() = fuel + tires + docs + maintenance + depreciation
    }

    fun breakdown(json: String?): Breakdown? {
        if (json.isNullOrBlank()) return null
        return try {
            val o = JSONObject(json)
            fun d(k: String) = o.optDouble(k, 0.0).takeIf { !it.isNaN() && it > 0 } ?: 0.0
            val b = Breakdown(
                fuel = if (d("kmPerLiter") > 0) d("fuelPrice") / d("kmPerLiter") else 0.0,
                tires = if (d("tireLifeKm") > 0) d("tireSetPrice") / d("tireLifeKm") else 0.0,
                docs = if (d("annualKm") > 0) d("annualDocs") / d("annualKm") else 0.0,
                maintenance = d("maintenancePerKm"),
                depreciation = d("vehicleValue") * d("depreciationPct10k") / 100.0 / 10_000.0,
            )
            b.takeIf { it.total > 0.0 }
        } catch (_: Exception) { null }
    }

    /** R$/km, ou null se não configurado. */
    fun perKm(json: String?): Double? = breakdown(json)?.total

    fun showOnOverlay(json: String?): Boolean = try {
        json != null && JSONObject(json).optBoolean("showOnOverlay", true)
    } catch (_: Exception) { false }
}
