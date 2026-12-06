package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Test

/** Mesma conta do Flutter (test/vehicle_cost_test.dart): a tarja e o histórico batem com a tela de Settings. */
class VehicleCostTest {
    private fun json(own: String) = """{"ownership":"$own","fuelPrice":6.0,"kmPerLiter":12,"tireSetPrice":1600,
        "tireLifeKm":40000,"annualDocs":3000,"annualKm":60000,"maintenanceMonthly":500,"vehicleValue":60000,
        "depreciationPct10k":2,"financingMonthly":1500,"rentWeekly":900,"weeklyKm":1500,
        "rentKmAllowanceWeekly":1250,"rentExcessPerKm":0.6}"""

    @Test
    fun quitadoFinanciadoAlugado() {
        assertEquals(0.81, VehicleCost.perKm(json("quitado"))!!, 1e-9)
        assertEquals(1.11, VehicleCost.perKm(json("financiado"))!!, 1e-9)
        assertEquals(1.20, VehicleCost.perKm(json("alugado"))!!, 1e-9)
    }
}
