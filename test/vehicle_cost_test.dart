import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/vehicle_cost_card.dart';
import 'package:gcodeflow/services/vehicle_cost.dart';

void main() {
  test('custo operacional por km', () {
    final c = VehicleCostConfig(
      fuelPrice: 6.0, kmPerLiter: 12, // 0,50
      tireSetPrice: 1600, tireLifeKm: 40000, // 0,04
      oilChangePrice: 250, oilIntervalKm: 10000, // 0,025
      annualDocs: 3000, annualKm: 60000, // 0,05
      maintenanceMonthly: 500, // 500 / 5000 km/mês = 0,10
      vehicleValue: 60000, depreciationPct10k: 2, // 0,12
    );
    expect(c.perKm, closeTo(0.835, 0.0001));
    // Corrida de 10,4 km → custo R$ 8,68
    expect(10.4 * c.perKm, closeTo(8.684, 0.001));
    final back = VehicleCostConfig.fromJson(c.toJson());
    expect(back.perKm, closeTo(c.perKm, 1e-9));
  });

  test('números digitados no formato brasileiro', () {
    expect(parseBrNumber('6,19'), 6.19);
    expect(parseBrNumber('60.000'), 60000);
    expect(parseBrNumber('0.10'), 0.10);
    expect(parseBrNumber('1.234,5'), 1234.5);
    expect(parseBrNumber('R\$ 500'), 500);
  });

  test('quitado x financiado x alugado', () {
    VehicleCostConfig base(String own) => VehicleCostConfig(
          ownership: own,
          fuelPrice: 6.0, kmPerLiter: 12, // 0,50
          tireSetPrice: 1600, tireLifeKm: 40000, // 0,04
          annualDocs: 3000, annualKm: 60000, // 0,05
          maintenanceMonthly: 500, // 0,10
          vehicleValue: 60000, depreciationPct10k: 2, // 0,12
          financingMonthly: 1500, // 1500 / 5000 km/mês = 0,30
          rentWeekly: 900, weeklyKm: 1500, // 0,60
          rentKmAllowanceWeekly: 1250, rentExcessPerKm: 0.6, // (250 × 0,60) / 1500 = 0,10
        );
    expect(base('quitado').perKm, closeTo(0.81, 1e-9));
    expect(base('financiado').perKm, closeTo(1.11, 1e-9));
    expect(base('alugado').perKm, closeTo(1.20, 1e-9)); // combustível 0,50 + aluguel 0,60 + excedente 0,10
    expect(VehicleCostConfig.fromJson(base('alugado').toJson()).perKm, closeTo(1.20, 1e-9));
  });
}
