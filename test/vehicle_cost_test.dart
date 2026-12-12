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

  group('motor e energia em uso', () {
    test('configuração antiga (um preço e um consumo) vira a da gasolina, carro flex', () {
      final c = VehicleCostConfig.fromJson('{"fuelPrice": 6.19, "kmPerLiter": 11}');
      expect(c.powertrain, 'flex');
      expect(c.fuelInUse.id, 'gasolina');
      expect(c.fuelPrice, 6.19);
      expect(c.kmPerLiter, 11);
      expect([for (final f in c.availableFuels) f.id], ['gasolina', 'etanol']);
    });

    test('flex com kit GNV: troca a energia em uso e o custo acompanha', () {
      final c = VehicleCostConfig(powertrain: 'flex', hasGnv: true, fuelPrices: {
        'gasolina': 6.0, 'etanol': 4.0, 'gnv': 5.0,
      }, fuelEfficiency: {'gasolina': 12, 'etanol': 8, 'gnv': 14});
      expect([for (final f in c.availableFuels) f.id], ['gasolina', 'etanol', 'gnv']);
      expect(c.fuel, closeTo(0.5, 1e-9));
      c.fuelInUse = FuelKind.gnv;
      expect(c.fuel, closeTo(5 / 14, 1e-9));
      final back = VehicleCostConfig.fromJson(c.toJson());
      expect(back.fuelInUse.id, 'gnv');
      expect(back.hasGnv, isTrue);
      expect(back.fuelPrice, 5.0); // fuelPrice/kmPerLiter gravados = os da energia em uso (o nativo usa)
    });

    test('tirou o kit GNV: volta para uma energia que o carro tem', () {
      final c = VehicleCostConfig(powertrain: 'gasolina', hasGnv: true, fuelInUse: 'gnv');
      expect(c.fuelInUse.id, 'gnv');
      c.hasGnv = false;
      expect(c.fuelInUse.id, 'gasolina');
    });

    test('elétrico: só kWh, sem GNV e sem troca de óleo', () {
      final c = VehicleCostConfig(
        powertrain: 'eletrico', hasGnv: true,
        fuelPrices: {'eletrico': 0.9}, fuelEfficiency: {'eletrico': 6},
        oilChangePrice: 250, oilIntervalKm: 10000,
      );
      expect([for (final f in c.availableFuels) f.id], ['eletrico']);
      expect(c.fuelInUse.perUnit, 'km/kWh');
      expect(c.fuel, closeTo(0.15, 1e-9));
      expect(c.oil, 0);
    });
  });
}
