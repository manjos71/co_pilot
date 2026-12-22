import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/history_screen.dart';

/// "+" → "Conferir com a lista" no Histórico (21/12): grava em lote, com "Desfazer"; nos cards da 99 sai o "Completar pelo print".
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('ai.gcodeflow/native');
  final messenger = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  final now = DateTime.now().millisecondsSinceEpoch;
  final calls = <String>[];
  var picked = <String>[];
  Object? undo;

  setUp(() {
    calls.clear();
    picked = ['content://print/1'];
    undo = {'undone': 1, 'kept': 0};
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call.method);
      switch (call.method) {
        case 'getHistory':
          return [
            {'time': now - 60000, 'source': '99', 'price': 9.6, 'accepted': true, 'acceptedAt': now - 60000, 'pickupAddress': 'Rua Um, 10', 'dropoffAddress': 'Rua Dois, 20'},
            {'time': now - 120000, 'source': 'Uber', 'price': 21.0, 'accepted': true, 'acceptedAt': now - 120000, 'pickupAddress': 'Rua Três, 30', 'dropoffAddress': 'Rua Quatro, 40'},
          ];
        case 'pickListPrints':
          return picked;
        case 'readListPrint':
          return {'ok': true, 'page': 'p'};
        case 'reviewList99':
          return {
            'items': [
              {
                'at': now - 180000, 'price': 12.0, 'pickup': 'Rua Um, Centro', 'dropoff': 'Rua Dois, Centro', 'canceled': false, 'state': 'card', 'sure': true,
                'card': {'time': now - 60000, 'acceptedAt': now - 60000, 'price': 9.6, 'tripKm': 3.0, 'tripMin': 9, 'pickupMin': 2},
                'changes': [
                  {'key': 'price', 'label': 'Valor', 'before': 'R\$ 9,60', 'after': 'R\$ 12,00', 'why': 'Ajustado pela 99.', 'sure': true, 'value': 12.0}
                ],
                'asks': <Object?>[],
              },
            ],
            'missing': <Object?>[],
            'lost': 0,
          };
        case 'applyList99':
          return {'changed': 1, 'created': 0};
        case 'undoList99':
          return undo;
        case 'getAppVersion':
          return {'versionDisplay': 'v1.5.145 (272)'};
      }
      return null;
    });
  });
  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  Future<void> open(WidgetTester tester) async {
    tester.view.physicalSize = const Size(640, 1280); // 320 dp
    tester.view.devicePixelRatio = 2.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: HistoryScreen(active: true))));
    await tester.pumpAndSettle();
  }

  Future<void> close(WidgetTester tester) async {
    expect(tester.takeException(), isNull);
    await tester.pump(const Duration(seconds: 15));
    await tester.pumpWidget(const SizedBox()); // encerra o timer de atualização
  }

  Future<void> check(WidgetTester tester) async {
    await tester.tap(find.byTooltip('Adicionar ou conferir cards'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Conferir com a lista'));
    await tester.pumpAndSettle();
  }

  testWidgets('do "+" à conferência em 2 toques, salva e desfaz', (tester) async {
    await open(tester);
    await check(tester);
    expect(find.text('1 corrida na lista'), findsOneWidget);
    await tester.tap(find.text('Salvar 1 ajuste'));
    await tester.pumpAndSettle();
    expect(find.text('1 corrida atualizada pela lista.'), findsOneWidget);
    await tester.tap(find.text('Desfazer'));
    await tester.pumpAndSettle();
    expect(calls, contains('undoList99'));
    expect(find.text('Desfeito: os cards voltaram ao que eram.'), findsOneWidget);
    await close(tester);
  });

  testWidgets('desfazer avisa quando algum card já tinha mudado, ou quando não deu', (tester) async {
    await open(tester);
    await check(tester);
    await tester.tap(find.text('Salvar 1 ajuste'));
    await tester.pumpAndSettle();
    undo = {'undone': 0, 'kept': 1};
    await tester.tap(find.text('Desfazer'));
    await tester.pumpAndSettle();
    expect(find.text('Nada foi desfeito: 1 card mudou depois da conferência e ficou como está.'), findsOneWidget);
    await close(tester);
  });

  testWidgets('desistiu de escolher os prints: nada abre e nada muda', (tester) async {
    picked = [];
    await open(tester);
    await check(tester);
    expect(find.text('Conferir com a lista'), findsNothing);
    expect(calls, isNot(contains('applyList99')));
    await close(tester);
  });

  testWidgets('"Completar pelo print" fica na Uber e na inDrive, e sai da 99', (tester) async {
    await open(tester);
    Future<void> menu(String price) async {
      await tester.longPress(find.textContaining(price).first);
      await tester.pumpAndSettle();
    }

    await menu('9,60');
    expect(find.text('Editar corrida'), findsOneWidget);
    expect(find.text('Completar pelo print'), findsNothing);
    await tester.tap(find.byTooltip('Fechar'));
    await tester.pumpAndSettle();
    await menu('21,00');
    expect(find.text('Completar pelo print'), findsOneWidget);
    await tester.tap(find.byTooltip('Fechar'));
    await tester.pumpAndSettle();
    await close(tester);
  });
}
