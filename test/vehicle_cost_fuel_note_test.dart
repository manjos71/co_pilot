import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/vehicle_cost_card.dart';
import 'package:gcodeflow/theme.dart';

/// Custos do veículo (19/12): preço e rendimento seguem os abastecimentos; a página diz de onde vêm.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  Map<String, Object?>? fuelLog;

  setUp(() {
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'fuelLog') return fuelLog;
      return null;
    });
  });

  const cost = '{"fuelInUse":"etanol","fuelPrice":3.59,"kmPerLiter":6.38,"powertrain":"flex",'
      '"fuelPrices":{"gasolina":0,"etanol":3.59},"fuelEfficiency":{"gasolina":0,"etanol":6.38}}';

  Future<void> pump(WidgetTester tester, ThemeData theme) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0; // 320 dp
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(MaterialApp(
      theme: theme,
      home: Scaffold(body: ListView(children: [VehicleCostCard(json: cost, onChanged: (_) {})])),
    ));
    await tester.pumpAndSettle();
  }

  for (final t in [AppTheme.escuro, AppTheme.claro]) {
    testWidgets('com abastecimentos: média e preço do último, no tema ${t.name}', (tester) async {
      Neon.apply(t);
      addTearDown(() => Neon.apply(AppTheme.escuro));
      final last = DateTime(2026, 12, 18, 9, 39).millisecondsSinceEpoch;
      fuelLog = {
        'entries': [
          for (final (id, price) in [(last - 86400000 * 6, 3.64), (last, 3.59)])
            {'id': id, 'fuel': 'etanol', 'km': 200.0, 'amount': 110.0, 'price': price, 'liters': 30.0, 'kmPerLiter': 6.6, 'average': 6.38},
        ],
        'byFuel': {
          'etanol': {'average': 6.38, 'totalKm': 729.3, 'totalLiters': 114.3, 'count': 2},
        },
      };
      await pump(tester, buildTheme());
      final note = find.text('Pelos abastecimentos: média de 2 (6,38 km/l) e preço do último (18/12). '
          'O preço digitado aqui já vem no próximo abastecimento.');
      await tester.scrollUntilVisible(note, 200, scrollable: find.byType(Scrollable).first);
      expect(note, findsOneWidget);
      expect(tester.takeException(), isNull);
    });
  }

  testWidgets('sem abastecimento: sem a linha', (tester) async {
    fuelLog = {'entries': <Object>[], 'byFuel': <String, Object>{}};
    await pump(tester, buildTheme());
    expect(find.textContaining('Pelos abastecimentos'), findsNothing);
    expect(tester.takeException(), isNull);
  });
}
