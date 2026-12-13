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

  group('compartilhar e salvar o print', () {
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
          if (c.method == 'shareImage') return true;
          if (c.method == 'saveImage') return 'Imagens/Amigão/${(c.arguments as Map)['name']}';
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

    /// Toca no botão e devolve a chamada nativa; a captura (toImage) precisa do relógio real.
    Future<Map> press(WidgetTester tester, String botao, String metodo) async {
      await tester.scrollUntilVisible(find.text(botao), 300, scrollable: find.byType(Scrollable).first);
      await tester.ensureVisible(find.text(botao));
      await tester.pumpAndSettle();
      await tester.tap(find.text(botao));
      for (var i = 0; i < 40 && !calls.any((c) => c.method == metodo); i++) {
        await tester.runAsync(() => Future<void>.delayed(const Duration(milliseconds: 50)));
        await tester.pump();
      }
      return calls.firstWhere((c) => c.method == metodo).arguments as Map;
    }

    bool isPng(Uint8List b) => b.length > 100 && b[0] == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47;

    testWidgets('dia: compartilha e salva uma imagem PNG com nome do dia', (tester) async {
      await pick(tester, 'Dia');
      final share = await press(tester, 'Compartilhar', 'shareImage');
      expect(isPng(share['bytes'] as Uint8List), isTrue);
      expect(share['name'], 'relatorio-dia-2026-12-10.png');
      expect(share['subject'], 'Relatório Hoje, 10/12 — Amigão');
      await tester.pumpAndSettle();
      final save = await press(tester, 'Salvar', 'saveImage');
      expect(isPng(save['bytes'] as Uint8List), isTrue);
      expect(save['name'], 'relatorio-dia-2026-12-10.png');
      await tester.pumpAndSettle();
      expect(find.textContaining('Imagem salva em Imagens/Amigão/relatorio-dia-2026-12-10.png'), findsOneWidget);
      expect(find.text('Amigão · Relatório dia'), findsNothing); // o cabeçalho só existe durante a captura
    });

    testWidgets('turno: o nome leva o início do turno', (tester) async {
      await pick(tester, 'Turno');
      final share = await press(tester, 'Compartilhar', 'shareImage');
      expect(isPng(share['bytes'] as Uint8List), isTrue);
      expect(share['name'], 'relatorio-turno-2026-12-10-1100.png');
      expect(share['subject'], 'Relatório hoje 11:00 → 11:40 — Amigão');
    });

    testWidgets('meta: o nome leva o início da meta', (tester) async {
      await pick(tester, 'Meta');
      final save = await press(tester, 'Salvar', 'saveImage');
      expect(isPng(save['bytes'] as Uint8List), isTrue);
      expect(save['name'], 'relatorio-meta-2026-12-10-1000.png');
    });
  });
}
