import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/manual_entry_screen.dart';
import 'package:gcodeflow/theme.dart';

/// Card sem campos obrigatórios (17/12): salva em branco e só avisa o que deixa de aparecer.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  Map<dynamic, dynamic>? added;

  setUp(() {
    added = null;
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'addManualHistoryEntry') {
        added = call.arguments as Map;
        return 1;
      }
      return null;
    });
  });

  Future<void> open(WidgetTester t, ManualEntryType type) async {
    t.view.physicalSize = const Size(640, 1280);
    t.view.devicePixelRatio = 2.0; // 320 dp
    addTearDown(t.view.reset);
    await t.pumpWidget(MaterialApp(
      theme: buildTheme(),
      home: Builder(
        builder: (context) => Scaffold(
          body: Center(
            child: TextButton(
              onPressed: () => Navigator.push(context, MaterialPageRoute(builder: (_) => ManualEntryScreen(type: type))),
              child: const Text('abrir'),
            ),
          ),
        ),
      ),
    ));
    await t.tap(find.text('abrir'));
    await t.pumpAndSettle();
  }

  Future<void> toEnd(WidgetTester t) async {
    await t.drag(find.byType(ListView), const Offset(0, -3000));
    await t.pumpAndSettle();
  }

  Future<void> save(WidgetTester t, String label) async {
    await toEnd(t);
    final b = find.widgetWithText(FilledButton, label);
    await t.tap(b);
    await t.pumpAndSettle();
  }

  testWidgets('corrida só com o valor: avisa o que fica de fora e salva', (t) async {
    await open(t, ManualEntryType.ride);
    expect(find.textContaining('obrigatório *'), findsNothing);
    await t.enterText(find.widgetWithText(TextFormField, 'Valor da corrida (R\$)'), '25');
    await t.pumpAndSettle();
    await toEnd(t);
    expect(find.textContaining('Sem a distância percorrida: o card não mostra o R\$/km'), findsOneWidget);
    expect(find.textContaining('Sem o tempo total: o card não mostra o R\$/h'), findsOneWidget);
    expect(find.textContaining('Sem o valor da corrida'), findsNothing);
    expect(find.text('Obrigatório'), findsNothing);

    // Preencher a distância tira o aviso dela
    final km = find.widgetWithText(TextFormField, 'Distância percorrida');
    await t.scrollUntilVisible(km, -200, scrollable: find.byType(Scrollable).first);
    await t.pumpAndSettle();
    await t.enterText(km, '8,5');
    await t.pumpAndSettle();
    await toEnd(t);
    expect(find.textContaining('Sem a distância percorrida'), findsNothing);

    await save(t, 'Salvar corrida');
    expect(added, isNotNull);
    expect(added!['price'], 25.0);
    expect(added!['tripKm'], 8.5);
    expect(added!['tripMin'], 0);
    expect(t.takeException(), isNull);
  });

  testWidgets('bônus sem descrição também salva', (t) async {
    await open(t, ManualEntryType.bonus);
    await t.enterText(find.widgetWithText(TextFormField, 'Valor do bônus (R\$)'), '30');
    await t.pumpAndSettle();
    await toEnd(t);
    expect(find.textContaining('Sem a descrição'), findsOneWidget);
    await save(t, 'Salvar bônus');
    expect(added!['type'], 'bonus');
    expect(added!['price'], 30.0);
  });
}
