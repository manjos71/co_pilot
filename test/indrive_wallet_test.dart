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
    test('zero vale na correção do saldo ou do bônus', () {
      expect(parseBrlAmount('0', allowZero: true), 0);
      expect(parseBrlAmount('0,00', allowZero: true), 0);
      expect(parseBrlAmount('-0', allowNegative: true, allowZero: true), 0);
      expect(parseBrlAmount('abc', allowZero: true), isNull);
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
            return wallet = {...wallet, 'configured': true, 'balance': v, 'projected': v};
          case 'setInDriveBonus':
            final v = (call.arguments as Map)['amount'] as double;
            return wallet = {...wallet, 'bonus': v};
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
    await tester.tap(find.text('Salvar saldo R\$ 5,00'));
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
    await tester.tap(find.text('Salvar recarga R\$ 20,00'));
    await tester.pumpAndSettle();
    expect(calls.last.method, 'addInDriveRecharge');
    expect((calls.last.arguments as Map)['amount'], 20.0);
    expect(find.text('Saldo do inDrive: R\$ 12,19'), findsOneWidget);
  });

  testWidgets('bônus: informa o bônus que o inDrive mostra (separado da carteira)', (tester) async {
    wallet = {'configured': true, 'balance': 7.63, 'projected': 7.63, 'bonus': 41.0};
    await openSheet(tester);
    expect(find.text('R\$ 7,63'), findsOneWidget);
    expect(find.text('Bônus R\$ 41,00 · paga as próximas taxas'), findsOneWidget);
    await tester.tap(find.text('Bônus'));
    await tester.pumpAndSettle();
    expect(find.text('Bônus que o inDrive mostra agora'), findsOneWidget);
    await tester.enterText(find.byType(TextField), '34,72');
    await tester.pump();
    await tester.tap(find.text('Salvar bônus R\$ 34,72'));
    await tester.pumpAndSettle();
    expect(calls.last.method, 'setInDriveBonus');
    expect((calls.last.arguments as Map)['amount'], 34.72);
    expect(find.text('Saldo do inDrive: R\$ 7,63 · bônus R\$ 34,72'), findsOneWidget);
  });

  testWidgets('saldo: negativo pelo segmento (teclado sem "−") e zero também salvam', (tester) async {
    wallet = {'configured': true, 'balance': 42.35, 'projected': 42.35};
    await openSheet(tester);
    await tester.tap(find.text('Saldo'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Negativo'));
    await tester.pump();
    await tester.enterText(find.byType(TextField), '3,50');
    await tester.pump();
    await tester.tap(find.text('Salvar saldo −R\$ 3,50'));
    await tester.pumpAndSettle();
    expect(calls.last.method, 'setInDriveBalance');
    expect((calls.last.arguments as Map)['amount'], -3.5);

    await openSheet(tester);
    await tester.tap(find.text('Saldo'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), '0');
    await tester.pump();
    await tester.tap(find.text('Salvar saldo R\$ 0,00'));
    await tester.pumpAndSettle();
    expect(calls.last.method, 'setInDriveBalance');
    expect((calls.last.arguments as Map)['amount'], 0.0);
  });

  testWidgets('valor que não dá para salvar explica o porquê', (tester) async {
    wallet = {'configured': true, 'balance': 5.0, 'projected': 5.0};
    await openSheet(tester);
    await tester.enterText(find.byType(TextField), 'abc');
    await tester.pump();
    expect(find.text('Valor não reconhecido. Ex.: 7,63'), findsOneWidget);
    expect(tester.widget<FilledButton>(find.byType(FilledButton)).onPressed, isNull);
    await tester.enterText(find.byType(TextField), '0');
    await tester.pump();
    expect(find.text('A recarga precisa ser maior que zero'), findsOneWidget);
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

  testWidgets('Início: bônus aparece embaixo, separado do saldo', (tester) async {
    wallet = {'configured': true, 'balance': 7.63, 'projected': 7.63, 'bonus': 34.72};
    await pumpHome(tester);
    expect(find.text('R\$ 7,63'), findsOneWidget);
    expect(find.text('Bônus R\$ 34,72'), findsOneWidget);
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
