import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/campaign99_page.dart';
import 'package:gcodeflow/theme.dart';

/// Campanha da 99 (20/12): formatos Multiplica e Completa (valor garantido por faixa).
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  String today = '2026-12-20';
  Map<String, dynamic>? status;
  String? saved;

  Map<String, dynamic> completaStatus() => {
        'config': jsonEncode({
          'day': today,
          'kind': 'completa',
          'start': '11:00',
          'end': '13:59',
          'phases': [
            {'rides': 6, 'pct': 0, 'guarantee': 101},
            {'rides': 3, 'pct': 0, 'guarantee': 161},
            {'rides': 2, 'pct': 0, 'guarantee': 216},
          ],
          'cap': 0,
          'tfMin': 80,
          'adjust': 0,
        }),
        'active': true,
        'running': true,
        'today': today,
        'done': 7,
        'phaseIdx': 1,
        'bonus': 17.0,
        'phaseBonus': [17.0, 77.0, 132.0],
        'pendingBonus': 77.0,
        'earned': 84.0,
        'guarantee': 101.0,
        'nextGuarantee': 161.0,
        'tf': 100.0,
        'eligible': true,
        'cancelsLeft': 1,
      };

  setUp(() {
    saved = null;
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async {
      switch (call.method) {
        case 'campaign99':
          return status;
        case 'setCampaign99':
          saved = (call.arguments as Map)['config'] as String?;
          return status;
        default:
          return null;
      }
    });
  });

  Future<void> pump(WidgetTester tester) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0; // 320 dp
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(MaterialApp(
      theme: buildTheme(),
      home: const Scaffold(body: SingleChildScrollView(child: Campaign99Page())),
    ));
    await tester.pumpAndSettle();
  }

  test('config da Completa vai e volta; sem "kind" é a Multiplica', () {
    final c = Campaign99Config.fromJsonString(completaStatus()['config'] as String)!;
    expect(c.completa, isTrue);
    expect([for (var i = 0; i < 3; i++) c.cumRides(i)], [6, 9, 11]);
    expect(c.phases.map((p) => p.guarantee), [101, 161, 216]);
    final back = Campaign99Config.fromJsonString(jsonEncode(c.toJson()))!;
    expect(back.completa, isTrue);
    final old = Map<String, dynamic>.from(c.toJson())..remove('kind');
    expect(Campaign99Config.fromJsonString(jsonEncode(old))!.completa, isFalse);
  });

  for (final theme in [AppTheme.escuro, AppTheme.claro]) {
    testWidgets('Completa: andamento e faixas a 320 px (${theme.name})', (tester) async {
      Neon.apply(theme);
      addTearDown(() => Neon.apply(AppTheme.escuro));
      status = completaStatus();
      await pump(tester);
      expect(find.text('Completa'), findsOneWidget);
      expect(find.textContaining('Faixa de 6 corridas'), findsOneWidget);
      expect(find.textContaining('ganho R\$'), findsOneWidget);
      expect(find.text('faltam 2'), findsOneWidget);
      expect(find.text('Faixas de valor garantido'), findsOneWidget);
      // As faixas aparecem como a 99 mostra: total acumulado
      expect(find.widgetWithText(TextField, '9'), findsOneWidget);
      expect(find.widgetWithText(TextField, '11'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });
  }

  testWidgets('trocar para a Completa grava o modelo de 20/12 em corridas a mais por faixa', (tester) async {
    status = {'config': null, 'active': false, 'today': today};
    await pump(tester);
    await tester.tap(find.text('Campanha hoje'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Completa'));
    await tester.pumpAndSettle();
    final m = jsonDecode(saved!) as Map<String, dynamic>;
    expect(m['kind'], 'completa');
    expect([for (final p in m['phases'] as List) p['rides']], [6, 3, 2]);
    expect([for (final p in m['phases'] as List) p['guarantee']], [101, 161, 216]);
    expect(tester.takeException(), isNull);
  });
}
