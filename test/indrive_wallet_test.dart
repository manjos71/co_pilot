import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/home_screen.dart';
import 'package:gcodeflow/screens/indrive_wallet_sheet.dart';

/// Carteira do inDrive: valor digitado, gaveta (primeira vez e recarga) e linha discreta no Início.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  group('valor digitado', () {
    test('aceita vírgula, milhar e R\$', () {
      expect(parseBrlAmount('20'), 20);
      expect(parseBrlAmount('7,81'), 7.81);
      expect(parseBrlAmount('1.250,00'), 1250);
      expect(parseBrlAmount('R\$ 7,81'), 7.81);
    });
    test('negativo só quando permitido (correção de saldo)', () {
      expect(parseBrlAmount('-3,50'), isNull);
      expect(parseBrlAmount('-3,50', allowNegative: true), -3.5);
      expect(parseBrlAmount('−3,50', allowNegative: true), -3.5);
    });
    test('zero ou inválido não vale', () {
      expect(parseBrlAmount('0'), isNull);
      expect(parseBrlAmount(''), isNull);
      expect(parseBrlAmount('abc'), isNull);
    });
    test('formato do saldo', () {
      expect(walletBrl(5), 'R\$ 5,00');
      expect(walletBrl(-7.81), '−R\$ 7,81');
    });
  });

  // Canal nativo falso: guarda o que a tela mandou salvar
  Map<String, dynamic> wallet = {};
  var showWallet = true;
  final calls = <MethodCall>[];
  List<Map<String, dynamic>> history = [];

  setUp(() {
    showWallet = true;
    calls.clear();
    history = [];
    wallet = {'configured': false, 'balance': 0.0, 'projected': 0.0};
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(
      const MethodChannel('ai.gcodeflow/native'),
      (call) async {
        calls.add(call);
        switch (call.method) {
          case 'inDriveWallet':
            return wallet;
          case 'setInDriveBalance':
            final v = (call.arguments as Map)['amount'] as double;
            return wallet = {'configured': true, 'balance': v, 'projected': v};
          case 'addInDriveRecharge':
            final v = (call.arguments as Map)['amount'] as double;
            final b = (wallet['balance'] as double) + v;
            return wallet = {'configured': true, 'balance': b, 'projected': b};
          case 'isAccessibilityEnabled':
            return true;
          case 'getSettings':
            return <String, dynamic>{'showInDriveWallet': showWallet};
          case 'getHistory':
            return history;
          default:
            return null;
        }
      },
    );
  });

  Future<void> openSheet(WidgetTester tester) async {
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: Builder(
          builder: (ctx) => Center(
            child: TextButton(onPressed: () => showInDriveWalletSheet(ctx), child: const Text('abrir')),
          ),
        ),
      ),
    ));
    await tester.tap(find.text('abrir'));
    await tester.pumpAndSettle();
  }

  testWidgets('primeira vez: informa o saldo da carteira', (tester) async {
    await openSheet(tester);
    expect(find.text('Carteira do inDrive'), findsOneWidget);
    expect(find.textContaining('Informe o saldo'), findsOneWidget);
    expect(find.text('Recarga'), findsNothing); // sem segmentos antes de configurar

    await tester.enterText(find.byType(TextField), '5');
    await tester.pump();
    await tester.tap(find.text('Salvar saldo'));
    await tester.pumpAndSettle();
    expect(calls.last.method, 'setInDriveBalance');
    expect((calls.last.arguments as Map)['amount'], 5.0);
    expect(find.text('Saldo do inDrive: R\$ 5,00'), findsOneWidget);
  });

  testWidgets('configurada: recarga soma ao saldo', (tester) async {
    wallet = {'configured': true, 'balance': -7.81, 'projected': -7.81};
    await openSheet(tester);
    expect(find.text('−R\$ 7,81'), findsOneWidget);
    expect(find.text('Recarga'), findsOneWidget);
    // Botão só liga com valor válido
    expect(tester.widget<FilledButton>(find.byType(FilledButton)).onPressed, isNull);
    await tester.enterText(find.byType(TextField), '20');
    await tester.pump();
    await tester.tap(find.text('Salvar recarga'));
    await tester.pumpAndSettle();
    expect(calls.last.method, 'addInDriveRecharge');
    expect((calls.last.arguments as Map)['amount'], 20.0);
    expect(find.text('Saldo do inDrive: R\$ 12,19'), findsOneWidget);
  });

  Future<void> pumpHome(WidgetTester tester) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: HomeScreen(active: false))));
    await tester.pump(const Duration(milliseconds: 500));
  }

  testWidgets('Início: com "Exibir carteira inDrive" ligado, a linha aparece mesmo sem corrida do inDrive hoje',
      (tester) async {
    wallet = {'configured': true, 'balance': 5.0, 'projected': 5.0};
    await pumpHome(tester);
    expect(find.text('Carteira inDrive'), findsOneWidget);
    expect(find.text('R\$ 5,00'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('Início: saldo negativo aparece em vermelho', (tester) async {
    wallet = {'configured': true, 'balance': -7.81, 'projected': -7.81};
    await pumpHome(tester);
    expect(find.text('Carteira inDrive'), findsOneWidget);
    expect(find.text('−R\$ 7,81'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('Início: sem saldo informado, a linha convida a informar', (tester) async {
    await pumpHome(tester);
    expect(find.text('Carteira inDrive · informar saldo'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('Início: com a opção desligada em Ajustes, a linha some', (tester) async {
    showWallet = false;
    wallet = {'configured': true, 'balance': 5.0, 'projected': 5.0};
    await pumpHome(tester);
    expect(find.textContaining('Carteira inDrive'), findsNothing);
    await tester.pumpWidget(const SizedBox());
  });
}
