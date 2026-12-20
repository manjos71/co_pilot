import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/shift_report_view.dart';
import 'package:gcodeflow/services/day_report.dart';
import 'package:gcodeflow/theme.dart';

/// Relatório → odômetro por sessão (v1.5.135), em 320 px: só o fim da sessão 2 informado vale para as duas.
void main() {
  final now = DateTime(2026, 12, 3, 18);
  int at(int h, [int m = 0]) => DateTime(2026, 12, 3, h, m).millisecondsSinceEpoch;
  Map<String, Object?> ride(double p, int t) => {
        'time': t, 'source': '99', 'price': p, 'totalKm': 8.0, 'totalMin': 25, 'accepted': true,
        'acceptedAt': t, 'tripStartedAt': t + 300000, 'tripEndedAt': t + 1500000,
      };

  setUp(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(const MethodChannel('ai.gcodeflow/native'), (c) async => null);
  });
  tearDown(() => DayReport.odometer = const []);

  testWidgets('duas sessões, fim só na segunda', (t) async {
    t.view.physicalSize = const Size(640, 1280);
    t.view.devicePixelRatio = 2.0;
    addTearDown(t.view.reset);
    final history = [OfferRecord.fromMap(ride(20, at(8))), OfferRecord.fromMap(ride(30, at(12)))];
    final r = DayReport.build(history, day: DateTime(2026, 12, 3), now: now);
    expect(r.sessions.length, 2);
    DayReport.odometer = [OdometerReading(r.sessions[1].end.millisecondsSinceEpoch, 60)];
    await t.pumpWidget(MaterialApp(
        theme: buildTheme(), home: Scaffold(body: ShiftReportView(history: history, loaded: true, now: now))));
    await t.pumpAndSettle();
    await t.scrollUntilVisible(find.text('Odômetro por sessão'), 300, scrollable: find.byType(Scrollable).first);
    expect(find.text('Odômetro por sessão'), findsOneWidget);
    expect(find.text('Início: 0 km'), findsOneWidget);
    expect(find.text('Fim: 60 km'), findsOneWidget);
    expect(find.text('60 km nas sessões 1 e 2 juntas'), findsNWidgets(2));
    expect(t.takeException(), isNull);
  });
}
