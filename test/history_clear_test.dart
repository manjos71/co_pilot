import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/history_screen.dart';

/// "Limpar histórico" (14/12): apaga neste aparelho e no outro, oferecendo o backup antes.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  final now = DateTime.now().millisecondsSinceEpoch;
  var cleared = false;
  String? email;
  var backupOk = true;
  final calls = <String>[];

  setUp(() {
    cleared = false;
    email = 'motorista@exemplo.com';
    backupOk = true;
    calls.clear();
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,
        (MethodCall call) async {
      calls.add(call.method);
      switch (call.method) {
        case 'getHistory':
          if (cleared) return <Map<String, dynamic>>[];
          return [
            {'time': now - 1000, 'source': 'Uber', 'price': 12.0, 'accepted': true},
            {'time': now - 2000, 'source': '99', 'price': 9.0},
          ];
        case 'clearHistory':
          cleared = true;
          return 2;
        case 'googleStatus':
          return email == null ? <String, dynamic>{} : {'email': email};
        case 'driveBackup':
        case 'exportBackup':
          return {'success': backupOk, if (!backupOk) 'message': 'Sem internet'};
        case 'getAppVersion':
          return {'versionDisplay': 'v1.5.119 (246)'};
      }
      return null;
    });
  });

  Future<void> openClear(WidgetTester tester) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0; // 320 dp de largura
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: HistoryScreen(active: true))));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Mais opções'));
    await tester.pumpAndSettle();
    expect(find.text('Apaga todos os cards, neste aparelho e no outro'), findsOneWidget);
    await tester.tap(find.text('Limpar histórico'));
    await tester.pumpAndSettle();
    expect(find.text('Apagar todo o histórico?'), findsOneWidget);
    expect(find.text('Apaga as 2 corridas neste aparelho e no outro. Não pode ser desfeito.'), findsOneWidget);
  }

  Future<void> finish(WidgetTester tester) async {
    expect(tester.takeException(), isNull);
    await tester.pump(const Duration(seconds: 6)); // some a mensagem
    await tester.pumpWidget(const SizedBox()); // encerra o timer de atualização
  }

  testWidgets('apagar sem backup: apaga e avisa que o outro aparelho apaga também', (tester) async {
    await openClear(tester);
    await tester.tap(find.text('Apagar sem backup'));
    await tester.pumpAndSettle();
    expect(cleared, isTrue);
    expect(calls, isNot(contains('driveBackup')));
    expect(find.textContaining('O outro aparelho apaga as mesmas'), findsOneWidget);
    await finish(tester);
  });

  testWidgets('backup no Google Drive e depois apaga', (tester) async {
    await openClear(tester);
    await tester.tap(find.text('Fazer backup e apagar'));
    await tester.pumpAndSettle();
    expect(calls.indexOf('driveBackup'), lessThan(calls.indexOf('clearHistory')));
    expect(cleared, isTrue);
    await finish(tester);
  });

  testWidgets('backup falhou: nada é apagado', (tester) async {
    backupOk = false;
    await openClear(tester);
    await tester.tap(find.text('Fazer backup e apagar'));
    await tester.pumpAndSettle();
    expect(cleared, isFalse);
    expect(find.text('Sem internet. Nada foi apagado.'), findsOneWidget);
    await finish(tester);
  });

  testWidgets('sem conta Google: depois do menu de compartilhar, confirma antes de apagar', (tester) async {
    email = null;
    await openClear(tester);
    await tester.tap(find.text('Fazer backup e apagar'));
    await tester.pumpAndSettle();
    expect(calls, contains('exportBackup'));
    expect(find.text('Apagar agora?'), findsOneWidget);
    expect(cleared, isFalse);
    await tester.tap(find.text('Apagar tudo'));
    await tester.pumpAndSettle();
    expect(cleared, isTrue);
    await finish(tester);
  });
}
