import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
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

  group('compartilhar e salvar', () {
    final calls = <MethodCall>[];
    setUp(() {
      calls.clear();
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(
        const MethodChannel('ai.gcodeflow/native'),
        (c) async {
          calls.add(c);
          if (c.method == 'getSettings') {
            return <String, dynamic>{
              'goalAmount': 400.0,
              'goalStart': DateTime(2026, 12, 10, 10).millisecondsSinceEpoch,
              'goalEnd': DateTime(2026, 12, 10, 20).millisecondsSinceEpoch,
            };
          }
          if (c.method == 'shareText') return true;
          if (c.method == 'saveTextFile') return '/Download/Amigão/${(c.arguments as Map)['name']}';
          return null;
        },
      );
    });
    tearDown(() => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(const MethodChannel('ai.gcodeflow/native'), null));

    int t(int h, int m) => DateTime(2026, 12, 10, h, m).millisecondsSinceEpoch;
    final hist = [
      OfferRecord.fromMap({
        'time': t(11, 0), 'source': 'Uber', 'price': 30.0, 'perKm': 2.0, 'perHour': 40.0, 'totalKm': 8.0,
        'totalMin': 25, 'accepted': true, 'acceptedAt': t(11, 0), 'tripStartedAt': t(11, 10), 'tripEndedAt': t(11, 40),
      }),
    ];

    Future<void> pick(WidgetTester tester, String seg) async {
      await tester.pumpWidget(MaterialApp(
          home: Scaffold(body: ShiftReportView(history: hist, loaded: true, now: now))));
      await tester.pumpAndSettle();
      await tester.tap(find.text(seg));
      await tester.pumpAndSettle();
    }

    testWidgets('dia: compartilha o resumo e salva com nome do dia', (tester) async {
      await pick(tester, 'Dia');
      await tester.scrollUntilVisible(find.text('Compartilhar'), 300, scrollable: find.byType(Scrollable).first);
      await tester.ensureVisible(find.text('Compartilhar'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Compartilhar'));
      await tester.pumpAndSettle();
      final share = calls.firstWhere((c) => c.method == 'shareText').arguments as Map;
      expect(share['subject'], 'Relatório do dia 10/12/2026 — Amigão');
      expect(share['text'], contains('RESUMO DO DIA 10/12/2026'));
      await tester.ensureVisible(find.text('Salvar'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Salvar'));
      await tester.pumpAndSettle();
      expect((calls.firstWhere((c) => c.method == 'saveTextFile').arguments as Map)['name'], 'relatorio-dia-2026-12-10.txt');
      expect(find.textContaining('Relatório salvo em'), findsOneWidget);
    });

    testWidgets('turno: o texto leva o período do turno', (tester) async {
      await pick(tester, 'Turno');
      await tester.scrollUntilVisible(find.text('Compartilhar'), 300, scrollable: find.byType(Scrollable).first);
      await tester.ensureVisible(find.text('Compartilhar'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Compartilhar'));
      await tester.pumpAndSettle();
      final share = calls.firstWhere((c) => c.method == 'shareText').arguments as Map;
      expect(share['text'], contains('RESUMO DO TURNO hoje 11:00 → 11:40'));
      await tester.ensureVisible(find.text('Salvar'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Salvar'));
      await tester.pumpAndSettle();
      expect((calls.firstWhere((c) => c.method == 'saveTextFile').arguments as Map)['name'], 'relatorio-turno-2026-12-10-1100.txt');
    });

    testWidgets('meta: o texto leva a meta, o feito e quanto falta', (tester) async {
      await pick(tester, 'Meta');
      await tester.scrollUntilVisible(find.text('Compartilhar'), 300, scrollable: find.byType(Scrollable).first);
      await tester.ensureVisible(find.text('Compartilhar'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Compartilhar'));
      await tester.pumpAndSettle();
      final text = (calls.firstWhere((c) => c.method == 'shareText').arguments as Map)['text'] as String;
      expect(text, contains('RESUMO DA META hoje 10:00 → 20:00'));
      expect(text, contains('Meta: R\$ 400,00 | Feito: R\$ 30,00 | faltam R\$ 370,00'));
      await tester.ensureVisible(find.text('Salvar'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Salvar'));
      await tester.pumpAndSettle();
      expect((calls.firstWhere((c) => c.method == 'saveTextFile').arguments as Map)['name'], 'relatorio-meta-2026-12-10-1000.txt');
    });
  });
}
