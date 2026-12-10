import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/settings_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUp(() {
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) async {
      if (call.method == 'getSettings') {
        return <String, dynamic>{};
      }
      return null;
    });
  });

  testWidgets('SettingsScreen renders without overflow on narrow device (360x800)',
      (WidgetTester tester) async {
    // Define tamanho da tela simulando aparelho estreito (360 dp de largura)
    tester.view.physicalSize = const Size(1080, 2340);
    tester.view.devicePixelRatio = 3.0; // 360 logical width

    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    await tester.pumpWidget(
      const MaterialApp(
        home: Scaffold(
          body: SettingsScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Semáforo'), findsOneWidget);
    // A legenda das cores fica atrás do ícone de informação (gaveta)
    expect(find.text('Ruim (Recusar)'), findsNothing);
    await tester.tap(find.byTooltip('Como ler as cores'));
    await tester.pumpAndSettle();
    expect(find.text('Ruim (Recusar)'), findsOneWidget);
    expect(find.text('Atenção (Avaliar)'), findsOneWidget);
    expect(find.text('Bom (Aceitar)'), findsOneWidget);
    await tester.tap(find.byTooltip('Fechar'));
    await tester.pumpAndSettle();

    // Não deve haver nenhuma exceção de overflow
    expect(tester.takeException(), isNull);
  });

  testWidgets('SettingsScreen renders without overflow on extra narrow device (320x640)',
      (WidgetTester tester) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0; // 320 logical width

    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    await tester.pumpWidget(
      const MaterialApp(
        home: Scaffold(
          body: SettingsScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Semáforo'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('Semáforo: segmentos por app, ajustes da tarja em gavetas, inDrive só no segmento inDrive',
      (WidgetTester tester) async {
    tester.view.physicalSize = const Size(1080, 2340);
    tester.view.devicePixelRatio = 3.0;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: SettingsScreen())));
    await tester.pumpAndSettle();

    // Segmentos com alvo de 44 px
    expect(find.byType(SegmentedButton<String>), findsOneWidget);
    expect(tester.getSize(find.byType(SegmentedButton<String>)).height, greaterThanOrEqualTo(44));
    // Sem botões de salvar: tudo grava na hora
    expect(find.textContaining('SALVAR'), findsNothing);
    // Geral: os cartões do inDrive não aparecem; cores da tarja ficam numa linha que abre gaveta
    expect(find.text('Taxa de Serviço do inDrive', skipOffstage: false), findsNothing);
    await tester.scrollUntilVisible(find.text('Cores da tarja'), 200, scrollable: find.byType(Scrollable).first);
    await tester.tap(find.text('Cores da tarja'));
    await tester.pumpAndSettle();
    expect(find.text('Preferências de Cores da Tarja'), findsOneWidget);
    await tester.tap(find.byTooltip('Fechar'));
    await tester.pumpAndSettle();

    // inDrive: os cartões próprios aparecem uma vez só
    await tester.scrollUntilVisible(find.text('inDrive'), -200, scrollable: find.byType(Scrollable).first);
    await tester.tap(find.text('inDrive'));
    await tester.pumpAndSettle();
    expect(find.text('Ler ofertas da inDrive'), findsOneWidget);
    expect(find.text('Taxa de Serviço do inDrive', skipOffstage: false), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
