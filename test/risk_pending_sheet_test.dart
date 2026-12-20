import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/risk_pending_sheet.dart';
import 'package:gcodeflow/theme.dart';

void main() {
  const channel = MethodChannel('ai.gcodeflow/native');
  late List<Map<String, Object>> pending;
  late List<Map<dynamic, dynamic>> decisions;

  setUp(() {
    pending = [
      {'id': 'a', 'street': 'Rua Antônio Vieira de Carvalho', 'city': 'São Paulo', 'bairro': 'Vila Nilo', 'mapName': 'Zona Norte',
        'example': 'Rua Antônio Vieira de Carvalho, 120 - Vila Nilo, São Paulo', 'seen': 3, 'lastAt': 2},
      {'id': 'b', 'street': 'Rua Bastos', 'city': 'Guarulhos', 'bairro': 'Jardim São Domingos', 'mapName': 'Taboão',
        'example': '', 'seen': 1, 'lastAt': 1},
    ];
    decisions = [];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'riskPending') return pending;
      if (call.method == 'riskDecide') {
        final args = call.arguments as Map<dynamic, dynamic>;
        decisions.add(args);
        pending.removeWhere((e) => e['id'] == args['id']);
        return pending.length;
      }
      return null;
    });
  });

  Future<int?> open(WidgetTester t) async {
    t.view.physicalSize = const Size(320, 640);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    int? left;
    await t.pumpWidget(MaterialApp(
      theme: buildTheme(),
      home: Scaffold(
        body: Builder(
          builder: (c) => Center(
            child: TextButton(onPressed: () async => left = await showRiskPendingSheet(c), child: const Text('abrir')),
          ),
        ),
      ),
    ));
    await t.tap(find.text('abrir'));
    await t.pumpAndSettle();
    return left;
  }

  testWidgets('lista as ruas, aprova e ignora, sem estourar em 320 px', (t) async {
    await open(t);
    expect(find.text('Rua Antônio Vieira de Carvalho'), findsOneWidget);
    expect(find.text('Vista em 3 ofertas'), findsOneWidget);
    expect(find.text('Aprovar as 2 ruas'), findsOneWidget);
    expect(t.getSize(find.widgetWithText(FilledButton, 'Aprovar').first).height, greaterThanOrEqualTo(44));

    await t.ensureVisible(find.widgetWithText(OutlinedButton, 'Ignorar').last);
    await t.pumpAndSettle();
    await t.tap(find.widgetWithText(OutlinedButton, 'Ignorar').last);
    await t.pumpAndSettle();
    expect(decisions.single, {'id': 'b', 'approve': false});
    expect(find.text('Rua Bastos'), findsNothing);
    expect(find.text('Aprovar as 2 ruas'), findsNothing); // uma só: sem botão "todas"

    await t.tap(find.widgetWithText(FilledButton, 'Aprovar'));
    await t.pumpAndSettle();
    expect(decisions.last, {'id': 'a', 'approve': true});
    expect(find.text('Nenhuma rua para aprovar'), findsOneWidget);
    expect(t.takeException(), isNull);
  });
}
