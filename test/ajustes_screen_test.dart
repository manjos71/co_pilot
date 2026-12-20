import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/ajustes_screen.dart';
import 'package:gcodeflow/screens/semaforo_hub.dart';
import 'package:gcodeflow/theme.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUp(() {
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async {
      switch (call.method) {
        case 'getSettings':
          return <String, dynamic>{'workMode': 'tablet_to_phone'};
        case 'getAppVersion':
          return <String, dynamic>{'versionDisplay': 'v1.5.79'};
        case 'getHistory':
          return <dynamic>[];
        case 'isAccessibilityEnabled':
          return true;
        case 'securityCameraStatus':
          return <String, dynamic>{};
        default:
          return null;
      }
    });
  });

  group('Busca de Ajustes', () {
    final all = ajustesEntries(const AppSettings(), tablet: true);
    List<String> find(String q) => [for (final e in all) if (e.matches(q)) e.title];

    test('ignora acento e maiúscula', () {
      expect(find('notificacao'), contains('Notificações com mapa'));
      expect(find('TEMA'), contains('Tema'));
    });

    test('acha pelo que tem dentro da subpágina', () {
      expect(find('waze'), ['Modo de trabalho e GPS', 'Hora de chegada do Waze']);
      expect(find('camera'), ['Prints e vídeo do interior']);
      expect(find('drive'), ['Backup e restauração']);
    });

    test('atalhos levam a outras abas (Semáforo e segmento Áreas de risco)', () {
      final risco = all.firstWhere((e) => e.title == 'Áreas de risco e mapas');
      expect(risco.tab, 2);
      expect(risco.segment, 1);
      expect(find('contorno'), contains('Áreas de risco e mapas'));
    });

    test('todas as palavras precisam bater', () {
      expect(find('tema waze'), isEmpty);
    });
  });

  testWidgets('lista agrupada, busca e subpágina com voltar (alvos >= 44 px)', (t) async {
    t.view.physicalSize = const Size(1080, 2340);
    t.view.devicePixelRatio = 3.0;
    addTearDown(t.view.reset);
    int? tab;
    await t.pumpWidget(MaterialApp(
      theme: buildTheme(),
      home: Scaffold(body: AjustesScreen(active: true, onNavigate: (i) => tab = i)),
    ));
    await t.pumpAndSettle();

    expect(find.text('Ajustes'), findsWidgets);
    expect(find.text('Modo de trabalho e GPS'), findsOneWidget);
    expect(find.text('Tablet → Celular'), findsOneWidget); // valor atual no subtítulo
    // Atalhos de outras abas só aparecem na busca
    expect(find.text('Áreas de risco e mapas'), findsNothing);
    expect(t.getSize(find.byType(AjustesRow).first).height, greaterThanOrEqualTo(44));

    await t.enterText(find.byType(TextField), 'contorno');
    await t.pumpAndSettle();
    expect(find.text('Áreas de risco e mapas'), findsOneWidget);
    expect(find.text('Modo de trabalho e GPS'), findsNothing);
    await t.tap(find.text('Áreas de risco e mapas'));
    await t.pumpAndSettle();
    expect(tab, 2);
    expect(semaforoSegment.value, 1);

    await t.enterText(find.byType(TextField), 'xyzzy');
    await t.pumpAndSettle();
    expect(find.text('Nada encontrado'), findsOneWidget);

    await t.enterText(find.byType(TextField), 'escuro');
    await t.pumpAndSettle();
    await t.tap(find.text('Tema'));
    await t.pumpAndSettle();
    expect(find.text('Aparência'), findsWidgets); // subpágina aberta
    final back = find.widgetWithText(TextButton, 'Ajustes');
    expect(t.getSize(back).height, greaterThanOrEqualTo(44));
    await t.tap(back);
    await t.pumpAndSettle();
    expect(find.text('Tema'), findsOneWidget); // de volta à lista, com a busca preservada
  });
}
