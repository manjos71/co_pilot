package ai.gcodeflow

import org.json.JSONObject

/**
 * Custo operacional por km do veículo (Settings → Custos do Veículo; mesma conta do Flutter, vehicle_cost.dart).
 * Situação do carro ("ownership"):
 *  - quitado: combustível + pneus + óleo + documentação + manutenção (R$/mês ÷ km/mês) + depreciação;
 *  - financiado: tudo do quitado + parcela (R$/mês ÷ km/mês);
 *  - elétrico: sem troca de óleo; "fuelPrice"/"kmPerLiter" já vêm da energia em uso (R$/kWh e km/kWh, R$/m³ e km/m³…);
 *  - alugado: combustível + aluguel (R$/semana ÷ km/semana) + km excedente sobre a franquia semanal.
 */
object VehicleCost {
    fun perKm(json: String?): Double? {
        if (json.isNullOrBlank()) return null
        return try {
            val o = JSONObject(json)
            fun d(k: String) = o.optDouble(k, 0.0).takeIf { !it.isNaN() && it > 0 } ?: 0.0
            val ownership = o.optString("ownership", "quitado")
            val fuel = if (d("kmPerLiter") > 0) d("fuelPrice") / d("kmPerLiter") else 0.0
            val total = if (ownership == "alugado") {
                val wk = d("weeklyKm")
                val rent = if (wk > 0) d("rentWeekly") / wk else 0.0
                val allowance = d("rentKmAllowanceWeekly")
                val excess = if (wk > 0 && allowance > 0 && wk > allowance) (wk - allowance) * d("rentExcessPerKm") / wk else 0.0
                fuel + rent + excess
            } else {
                val annualKm = d("annualKm")
                val monthlyKm = annualKm / 12
                val maintMonthly = if (o.has("maintenanceMonthly")) d("maintenanceMonthly") else d("maintenancePerKm") * monthlyKm
                fuel +
                    (if (d("tireLifeKm") > 0) d("tireSetPrice") / d("tireLifeKm") else 0.0) +
                    // Elétrico não troca óleo
                    (if (o.optString("powertrain") != "eletrico" && d("oilIntervalKm") > 0) d("oilChangePrice") / d("oilIntervalKm") else 0.0) +
                    (if (annualKm > 0) d("annualDocs") / annualKm else 0.0) +
                    (if (monthlyKm > 0) maintMonthly / monthlyKm else 0.0) +
                    d("vehicleValue") * d("depreciationPct10k") / 100.0 / 10_000.0 +
                    (if (ownership == "financiado" && monthlyKm > 0) d("financingMonthly") / monthlyKm else 0.0)
            }
            total.takeIf { it > 0.0 }
        } catch (_: Exception) { null }
    }

    fun showOnOverlay(json: String?): Boolean = try {
        json != null && JSONObject(json).optBoolean("showOnOverlay", true)
    } catch (_: Exception) { false }
}
