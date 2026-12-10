import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/assistant_screen.dart';

/// Assistente (v1.5.83): segmentos Chat | Relatório no topo.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUp(() {
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) async {
      if (call.method == 'getHistory') return <Map<String, dynamic>>[];
      return null;
    });
  });

  testWidgets('troca entre Chat e Relatório sem estourar a tela (320 dp)', (tester) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: AssistantScreen(active: true))));
    await tester.pump(const Duration(milliseconds: 500));

    expect(find.text('Chat'), findsOneWidget);
    expect(find.text('Relatório'), findsOneWidget);
    expect(find.byTooltip('Dia anterior'), findsNothing);

    await tester.tap(find.text('Relatório'));
    await tester.pump(const Duration(milliseconds: 500));
    expect(find.byTooltip('Dia anterior'), findsOneWidget);
    expect(find.text('Nenhuma corrida neste dia'), findsOneWidget);

    await tester.tap(find.text('Chat'));
    await tester.pump(const Duration(milliseconds: 500));
    expect(find.byTooltip('Dia anterior'), findsNothing);
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox());
  });
}
