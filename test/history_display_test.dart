import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/history_screen.dart';

/// Corridas → Exibição (v1.5.126): endereços e marcadores do card, ao lado de "Filtros".
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  final now = DateTime.now().millisecondsSinceEpoch;
  final flags = <String, bool>{};

  setUp(() {
    flags.clear();
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,
        (MethodCall call) async {
      switch (call.method) {
        case 'getHistory':
          return [
            {
              'time': now - 600000,
              'source': '99',
              'price': 15.9,
              'overallStatus': 'GOOD',
              'accepted': true,
              'acceptedAt': now - 590000,
              'acceptedVia': 'marcador 1º: "Corrida aceita"',
              'tripStartedAt': now - 400000,
              'tripStartedVia': 'marcador 1º: "Iniciar corrida"',
              'tripEndedAt': now - 60000,
              'tripEndedVia': 'marcador 1º: "Cobrar pagamento"',
              'pickupAddress': 'Rua dos Corretores de Imóveis, 105, Jardim Santa Emilia',
              'dropoffAddress': 'Rua Angola, 283, Jardim Almeida',
            },
          ];
        case 'uiFlag':
          return flags[(call.arguments as Map)['name']] ?? false;
        case 'setUiFlag':
          final a = call.arguments as Map;
          flags[a['name'] as String] = a['value'] as bool;
          return true;
        case 'getAppVersion':
          return {'versionDisplay': 'v1.5.126 (253)'};
      }
      return null;
    });
  });

  Future<void> pumpScreen(WidgetTester tester, Size size) async {
    tester.view.physicalSize = size * 2;
    tester.view.devicePixelRatio = 2.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: HistoryScreen(active: true))));
    await tester.pumpAndSettle();
  }

  final endereco = find.textContaining('Rua Angola, 283');
  final mapa = find.text('Embarque');
  final marcador = find.textContaining('Cobrar pagamento');

  testWidgets('celular (360 dp): Exibição ao lado de Filtros, na mesma fileira, e o card mostra tudo', (tester) async {
    await pumpScreen(tester, const Size(360, 740));
    expect(endereco, findsOneWidget);
    expect(mapa, findsOneWidget);
    expect(marcador, findsOneWidget);
    final filtros = find.byTooltip('Filtros');
    final exibicao = find.byTooltip('Exibição');
    final uber = find.byTooltip('Uber');
    expect(exibicao, findsOneWidget);
    expect(tester.getCenter(exibicao).dy, moreOrLessEquals(tester.getCenter(filtros).dy, epsilon: 1));
    expect(tester.getCenter(exibicao).dy, moreOrLessEquals(tester.getCenter(uber).dy, epsilon: 1));
    expect(tester.getCenter(exibicao).dx, greaterThan(tester.getCenter(filtros).dx));
    expect(tester.getCenter(exibicao).dx, lessThan(tester.getCenter(uber).dx));
    // alvos de toque de 44 px, com 8 px entre os botões
    expect(tester.getSize(exibicao).height, greaterThanOrEqualTo(44));
    expect(tester.getSize(exibicao).width, greaterThanOrEqualTo(44));
    expect(tester.getRect(exibicao).left - tester.getRect(filtros).right, greaterThanOrEqualTo(8));
    expect(tester.takeException(), isNull);
  });

  testWidgets('ocultar endereços e marcadores: o card some com eles, o botão conta e a escolha fica guardada',
      (tester) async {
    await pumpScreen(tester, const Size(360, 740));
    await tester.tap(find.byTooltip('Exibição'));
    await tester.pumpAndSettle();
    expect(find.text('O que aparece no card'), findsOneWidget);
    expect(find.text('Endereços'), findsOneWidget);
    expect(find.text('Marcadores'), findsOneWidget);
    expect(find.text('Detalhes'), findsOneWidget);

    await tester.tap(find.text('Endereços'));
    await tester.pumpAndSettle();
    expect(endereco, findsNothing);
    expect(mapa, findsOneWidget); // os botões de mapa ficam sempre
    expect(marcador, findsOneWidget); // só os endereços saíram
    expect(flags['corridas_card_oculta_enderecos'], isTrue);
    expect(flags['corridas_card_oculta_marcadores'], isFalse);

    await tester.tap(find.text('Marcadores'));
    await tester.pumpAndSettle();
    expect(marcador, findsNothing);
    expect(find.textContaining('(1º marcador'), findsNothing);
    // a hora de cada etapa continua; só a origem saiu
    expect(find.textContaining('Fim:'), findsOneWidget);
    expect(flags['corridas_card_oculta_marcadores'], isTrue);

    // fecha a gaveta: o botão mostra 2 itens ocultos
    await tester.tapAt(const Offset(180, 40));
    await tester.pumpAndSettle();
    expect(find.text('O que aparece no card'), findsNothing);
    expect(find.byIcon(Icons.visibility_off_rounded), findsOneWidget);

    // religa os endereços
    await tester.tap(find.byTooltip('Exibição'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Endereços'));
    await tester.pumpAndSettle();
    expect(endereco, findsOneWidget);
    expect(mapa, findsOneWidget);
    // fecha a gaveta, para o contador de gavetas abertas não vazar para o teste seguinte
    await tester.tapAt(const Offset(180, 40));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
  });

  testWidgets('Detalhes: oculta km · min e custo/líquido; o resto do card fica', (tester) async {
    flags['corridas_card_oculta_detalhes'] = true;
    await pumpScreen(tester, const Size(360, 740));
    expect(find.textContaining(' km · '), findsNothing);
    expect(find.textContaining('Líquido'), findsNothing);
    expect(endereco, findsOneWidget);
    expect(mapa, findsOneWidget);
    expect(find.byIcon(Icons.visibility_off_rounded), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('a escolha guardada vale ao abrir a tela', (tester) async {
    flags['corridas_card_oculta_enderecos'] = true;
    flags['corridas_card_oculta_marcadores'] = true;
    await pumpScreen(tester, const Size(360, 740));
    expect(endereco, findsNothing);
    expect(mapa, findsOneWidget);
    expect(marcador, findsNothing);
    expect(find.byIcon(Icons.visibility_off_rounded), findsOneWidget);
  });

  testWidgets('celular estreito (320 dp): sem overflow, abas na fileira de Filtros, Exibição em "Mais opções"',
      (tester) async {
    await pumpScreen(tester, const Size(320, 640));
    expect(tester.takeException(), isNull);
    expect(find.byTooltip('Exibição'), findsNothing); // não cabe na fileira
    expect(tester.getCenter(find.byTooltip('Filtros')).dy,
        moreOrLessEquals(tester.getCenter(find.byTooltip('Uber')).dy, epsilon: 1));

    if (find.text('Entendi').evaluate().isNotEmpty) {
      await tester.tap(find.text('Entendi'));
      await tester.pumpAndSettle();
    }
    await tester.tap(find.byTooltip('Mais opções'));
    await tester.pumpAndSettle();
    expect(find.text('Exibição', skipOffstage: false), findsOneWidget);
    await tester.ensureVisible(find.text('Exibição'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Exibição'));
    await tester.pumpAndSettle();
    expect(find.text('O que aparece no card'), findsOneWidget);
    await tester.tap(find.text('Endereços'));
    await tester.pumpAndSettle();
    expect(endereco, findsNothing);
    expect(tester.takeException(), isNull);
  });

  testWidgets('tela larga (900 dp): painel suspenso com os interruptores', (tester) async {
    await pumpScreen(tester, const Size(900, 700));
    expect(tester.takeException(), isNull);
    await tester.tap(find.byTooltip('Exibição'));
    await tester.pumpAndSettle();
    expect(find.text('O que aparece no card'), findsOneWidget);
    await tester.tap(find.text('Marcadores'));
    await tester.pumpAndSettle();
    expect(marcador, findsNothing);
    expect(endereco, findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
