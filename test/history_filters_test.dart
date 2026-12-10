import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/history_screen.dart';

/// Corridas (v1.5.83): filtros em gaveta, filtros ligados como pílulas removíveis e dica que aparece uma vez.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  final now = DateTime.now().millisecondsSinceEpoch;
  final flags = <String, bool>{};

  setUp(() {
    flags.clear();
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) async {
      switch (call.method) {
        case 'getHistory':
          return [
            {'time': now - 1000, 'source': 'Uber', 'price': 12.0, 'overallStatus': 'GOOD'},
            {'time': now - 2000, 'source': '99', 'price': 9.0, 'overallStatus': 'BAD'},
            {'time': now - 3000, 'source': 'Uber', 'price': 20.0, 'overallStatus': 'BAD'},
          ];
        case 'uiFlag':
          return flags[(call.arguments as Map)['name']] ?? false;
        case 'setUiFlag':
          final a = call.arguments as Map;
          flags[a['name'] as String] = a['value'] as bool;
          return true;
        case 'getAppVersion':
          return {'versionDisplay': 'v1.5.83 (210)'};
      }
      return null;
    });
  });

  Future<void> pumpScreen(WidgetTester tester, {Size size = const Size(320, 640)}) async {
    tester.view.physicalSize = size * 2;
    tester.view.devicePixelRatio = 2.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: HistoryScreen(active: true))));
    await tester.pumpAndSettle();
  }

  testWidgets('celular (320 dp): abas de aplicativo e filtros em gaveta na mesma fileira', (tester) async {
    await pumpScreen(tester);
    final filtros = find.byTooltip('Filtros');
    final uber = find.byTooltip('Uber');
    expect(filtros, findsOneWidget);
    expect(uber, findsOneWidget);
    // Mesma fileira: "Filtros" à esquerda, aplicativos à direita
    expect(tester.getCenter(filtros).dy, moreOrLessEquals(tester.getCenter(uber).dy, epsilon: 1));
    expect(tester.getCenter(filtros).dx, lessThan(tester.getCenter(uber).dx));

    await tester.tap(uber);
    await tester.pumpAndSettle();
    expect(find.textContaining('R\$ 9,00'), findsNothing);
    expect(find.textContaining('R\$ 12,00'), findsWidgets);

    await tester.tap(filtros);
    await tester.pumpAndSettle();
    expect(find.text('Semáforo'), findsOneWidget);
    expect(find.text('Contagem no Uber'), findsOneWidget);
    expect(find.text('Ver 2 cards'), findsOneWidget);
    await tester.tap(find.text('Ruins'));
    await tester.pumpAndSettle();
    expect(find.text('Ver 1 card'), findsOneWidget);

    await tester.tap(find.text('Ver 1 card'));
    await tester.pumpAndSettle();
    expect(find.text('Semáforo'), findsNothing); // gaveta fechou
    expect(find.textContaining('R\$ 20,00'), findsWidgets);
    expect(find.textContaining('R\$ 12,00'), findsNothing);

    // "Limpar" desliga a situação; "Todos" volta a mostrar os três aplicativos
    await tester.tap(filtros);
    await tester.pumpAndSettle();
    await tester.tap(find.text('Limpar'));
    await tester.pumpAndSettle();
    expect(find.text('Ver 2 cards'), findsOneWidget);
    await tester.tap(find.text('Ver 2 cards'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Todos'));
    await tester.pumpAndSettle();
    await tester.tap(filtros);
    await tester.pumpAndSettle();
    expect(find.text('Contagem em todos os aplicativos'), findsOneWidget);
    expect(find.text('Ver 3 cards'), findsOneWidget);
    await tester.tap(find.text('Ver 3 cards'));
    await tester.pumpAndSettle();

    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('tablet: cabeçalho numa linha e filtros em painel suspenso', (tester) async {
    await pumpScreen(tester, size: const Size(1280, 800));
    final title = find.text('Corridas');
    expect(tester.getCenter(find.byTooltip('Filtros')).dy, closeTo(tester.getCenter(title).dy, 16));
    expect(find.text('Filtros'), findsOneWidget); // com o nome escrito

    await tester.tap(find.byTooltip('Filtros'));
    await tester.pumpAndSettle();
    expect(find.text('Semáforo'), findsOneWidget);
    expect(find.text('Ver 3 cards'), findsOneWidget);
    await tester.tap(find.text('Boas'));
    await tester.pumpAndSettle();
    expect(find.text('Ver 1 card'), findsOneWidget);
    await tester.tap(find.text('Ver 1 card'));
    await tester.pumpAndSettle();
    expect(find.text('Semáforo'), findsNothing);
    expect(find.textContaining('R\$ 9,00'), findsNothing);
    // Com 1 filtro ligado, o botão mostra o nome dele
    expect(find.descendant(of: find.byTooltip('Filtros'), matching: find.text('Boas')), findsOneWidget);

    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('dica do toque longo aparece uma vez e some com "Entendi"', (tester) async {
    await pumpScreen(tester);
    expect(find.textContaining('Toque longo no card'), findsOneWidget);
    await tester.tap(find.text('Entendi'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Toque longo no card'), findsNothing);
    expect(flags['corridas_dica_toque_longo'], isTrue);
    await tester.pumpWidget(const SizedBox());

    // Já vista: não volta
    await pumpScreen(tester);
    expect(find.textContaining('Toque longo no card'), findsNothing);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('"Filtros" e cada aba de aplicativo têm alvo de 44 px', (tester) async {
    await pumpScreen(tester);
    for (final t in ['Filtros', 'Todos', 'Uber', '99', 'inDrive']) {
      final size = tester.getSize(find.byTooltip(t));
      expect(size.height, greaterThanOrEqualTo(44), reason: t);
      expect(size.width, greaterThanOrEqualTo(44), reason: t);
    }
    await tester.pumpWidget(const SizedBox());
  });
}
