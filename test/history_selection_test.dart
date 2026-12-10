import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/history_screen.dart';

/// Tela do Histórico no modo seleção (09/12): atalho "Ofertas antes de hoje", confirmação e exclusão em lote.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  final now = DateTime.now();
  final today = DateTime(now.year, now.month, now.day).millisecondsSinceEpoch;
  final yesterday = today - 5 * 3600 * 1000;
  List<int>? deleted;

  setUp(() {
    deleted = null;
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) async {
      switch (call.method) {
        case 'getHistory':
          if (deleted != null) return <Map<String, dynamic>>[];
          return [
            {'time': today + 1000, 'source': 'Uber', 'price': 12.0}, // oferta de hoje: fica
            {'time': yesterday, 'source': '99', 'price': 9.0}, // oferta de ontem: sai
            {'time': yesterday - 1000, 'source': 'inDrive', 'price': 2.0}, // ruído escondido (< R$ 4): sai
            {'time': yesterday - 2000, 'source': 'Uber', 'price': 15.0, 'accepted': true}, // aceita: fica
          ];
        case 'deleteHistoryItems':
          deleted = ((call.arguments as Map)['times'] as List).cast<int>();
          return deleted!.length;
        case 'getAppVersion':
          return {'versionDisplay': 'v1.5.65 (192)'};
      }
      return null;
    });
  });

  // A seleção fica no ⋯ do cabeçalho (v1.5.83)
  Future<void> openSelection(WidgetTester tester) async {
    await tester.tap(find.byTooltip('Mais opções'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Selecionar cards para excluir'));
    await tester.pumpAndSettle();
  }

  testWidgets('seleciona as ofertas de antes de hoje e exclui de uma vez (320 dp)', (tester) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0; // 320 dp de largura
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: HistoryScreen(active: true))));
    await tester.pumpAndSettle();

    await openSelection(tester);
    expect(find.text('Toque nos cards para marcar'), findsOneWidget);

    await tester.tap(find.text('Ofertas antes de hoje (2)'));
    await tester.pumpAndSettle();
    expect(find.text('2 selecionados'), findsOneWidget);

    await tester.tap(find.text('EXCLUIR'));
    await tester.pumpAndSettle();
    expect(find.text('Excluir 2 cards?'), findsOneWidget);
    expect(find.textContaining('1 abaixo de R\$ 4'), findsOneWidget);

    await tester.tap(find.text('EXCLUIR').last); // botão do diálogo
    await tester.pumpAndSettle();
    expect(deleted, unorderedEquals([yesterday, yesterday - 1000]));
    expect(find.text('Toque nos cards para marcar'), findsNothing); // saiu da seleção

    expect(tester.takeException(), isNull);
    await tester.pump(const Duration(seconds: 5)); // some a mensagem
    await tester.pumpWidget(const SizedBox()); // encerra o timer de atualização
  });

  testWidgets('"Tudo antes de hoje" marca também a corrida aceita e avisa no diálogo', (tester) async {
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: HistoryScreen(active: true))));
    await tester.pumpAndSettle();
    await openSelection(tester);

    await tester.tap(find.text('Tudo antes de hoje (3)'));
    await tester.pumpAndSettle();
    expect(find.text('3 selecionados'), findsOneWidget);

    await tester.tap(find.text('EXCLUIR'));
    await tester.pumpAndSettle();
    expect(find.text('Excluir 3 cards?'), findsOneWidget);
    expect(find.textContaining('1 corrida aceita'), findsOneWidget);

    await tester.tap(find.text('EXCLUIR').last);
    await tester.pumpAndSettle();
    expect(deleted, unorderedEquals([yesterday, yesterday - 1000, yesterday - 2000]));

    expect(tester.takeException(), isNull);
    await tester.pump(const Duration(seconds: 5));
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('tocar no card marca e desmarca', (tester) async {
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: HistoryScreen(active: true))));
    await tester.pumpAndSettle();
    await openSelection(tester);

    // No modo seleção o card fica sob IgnorePointer: o toque cai na camada de fora, que marca/desmarca
    await tester.tap(find.textContaining('R\$ 9,00'), warnIfMissed: false);
    await tester.pumpAndSettle();
    expect(find.text('1 selecionado'), findsOneWidget);
    await tester.tap(find.textContaining('R\$ 9,00'), warnIfMissed: false);
    await tester.pumpAndSettle();
    expect(find.text('Toque nos cards para marcar'), findsOneWidget);

    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox());
  });
}
