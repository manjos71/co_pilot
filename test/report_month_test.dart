import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/shift_report_view.dart';
import 'package:gcodeflow/theme.dart';

/// Relatório → Mês (v1.5.133): acumulado, projeção e ganhos guardados no "Limpar histórico", em 320 px.
void main() {
  final now = DateTime(2026, 12, 3, 18);
  int at(int d, int h) => DateTime(2026, 12, d, h).millisecondsSinceEpoch;
  Map<String, Object?> ride(double p, int t) => {
        'time': t, 'source': '99', 'price': p, 'totalKm': 8.0, 'totalMin': 25, 'accepted': true,
        'acceptedAt': t, 'tripStartedAt': t + 300000, 'tripEndedAt': t + 1500000,
      };

  setUp(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(const MethodChannel('ai.gcodeflow/native'), (c) async {
      // Dia 1 só existe na cópia guardada (histórico limpo)
      if (c.method == 'earningsArchive') return [ride(200, at(1, 9))];
      return null;
    });
  });

  testWidgets('mês: bruto acumulado com o que foi guardado, projeção e setas', (t) async {
    t.view.physicalSize = const Size(640, 1280);
    t.view.devicePixelRatio = 2.0; // 320 dp
    addTearDown(t.view.reset);
    final history = [OfferRecord.fromMap(ride(150, at(2, 9))), OfferRecord.fromMap(ride(250, at(3, 9)))];
    await t.pumpWidget(MaterialApp(
        theme: buildTheme(), home: Scaffold(body: ShiftReportView(history: history, loaded: true, now: now))));
    await t.pumpAndSettle();
    await t.tap(find.text('Mês'));
    await t.pumpAndSettle();
    expect(find.text('dezembro de 2026'), findsOneWidget);
    expect(find.text('R\$ 600,00'), findsNWidgets(2)); // bruto e líquido (sem custo): 200 (guardado) + 150 + 250
    expect(find.text('R\$ 6200,00'), findsOneWidget); // média 200 × 31
    expect(find.textContaining('× 31 dias'), findsOneWidget);
    expect(find.text('Horas por dia'), findsOneWidget);
    expect(find.text('Valor por hora'), findsOneWidget);
    expect(t.takeException(), isNull);

    await t.tap(find.byTooltip('Mês anterior'));
    await t.pumpAndSettle();
    expect(find.text('novembro de 2026'), findsOneWidget);
    expect(find.text('Nenhum ganho neste mês'), findsOneWidget);
    expect(t.takeException(), isNull);
  });
}
