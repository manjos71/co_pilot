import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/fuel_log_sheet.dart';

FuelEntry e(int id, double price, double average) => FuelEntry(
    id: id, fuel: 'gasolina', km: 400, amount: 200, price: price, liters: 32, kmPerLiter: average, average: average);

void main() {
  test('custo por km = preço do último abastecimento ÷ média', () {
    final r = fuelCostTrend([e(1, 6.19, 11.9)])!;
    expect(r.perKm, closeTo(0.52, 0.001));
    expect(r.trend, 0); // sem abastecimento anterior: sem seta
  });

  test('subiu: seta vermelha (1); caiu: seta verde (-1)', () {
    expect(fuelCostTrend([e(1, 6.0, 12.0), e(2, 6.3, 12.0)])!.trend, 1); // preço subiu
    expect(fuelCostTrend([e(1, 6.0, 12.0), e(2, 6.0, 11.0)])!.trend, 1); // média piorou
    expect(fuelCostTrend([e(1, 6.0, 11.0), e(2, 6.0, 12.0)])!.trend, -1); // média melhorou
    expect(fuelCostTrend([e(1, 6.0, 12.0), e(2, 6.0, 12.0)])!.trend, 0); // igual
  });

  test('sem abastecimento: nada', () => expect(fuelCostTrend(const []), isNull));
}
