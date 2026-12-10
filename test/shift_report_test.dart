import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/shift_report_view.dart';

/// Assistente → Relatório (v1.5.83).
void main() {
  final now = DateTime(2026, 12, 10, 18, 0); // quinta-feira

  group('rótulos', () {
    test('dia: hoje, ontem e dia da semana', () {
      expect(reportDayLabel(DateTime(2026, 12, 10, 3), now), 'Hoje, 10/12');
      expect(reportDayLabel(DateTime(2026, 12, 9, 23), now), 'Ontem, 09/12');
      expect(reportDayLabel(DateTime(2026, 12, 7), now), 'seg, 07/12');
    });

    test('horas: minutos abaixo de 1 h, depois 5h20', () {
      expect(hoursLabel(0.75), '45 min');
      expect(hoursLabel(5 + 20 / 60), '5h20');
      expect(hoursLabel(2), '2h00');
    });
  });

  Widget host(List<OfferRecord> history, {bool loaded = true}) => MaterialApp(
        home: Scaffold(body: ShiftReportView(history: history, loaded: loaded, now: now)),
      );

  testWidgets('dia sem corridas mostra o estado vazio e as setas trocam o dia', (tester) async {
    await tester.pumpWidget(host(const []));
    await tester.pumpAndSettle();
    expect(find.text('Nenhuma corrida neste dia'), findsOneWidget);
    expect(find.text('Hoje, 10/12'), findsOneWidget);

    await tester.tap(find.byTooltip('Dia anterior'));
    await tester.pumpAndSettle();
    expect(find.text('Ontem, 09/12'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('antes de carregar mostra o carregando, não o vazio', (tester) async {
    await tester.pumpWidget(host(const [], loaded: false));
    await tester.pump(const Duration(milliseconds: 400));
    expect(find.text('Nenhuma corrida neste dia'), findsNothing);
    expect(find.text('Lendo o histórico'), findsOneWidget);
  });
}
