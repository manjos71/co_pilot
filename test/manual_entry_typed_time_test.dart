import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/manual_entry_screen.dart';
import 'package:gcodeflow/widgets/typed_date_time_field.dart';

/// Editar card do histórico com data e hora digitadas (09/12), num celular estreito (320 dp).
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  Map<dynamic, dynamic>? saved;

  setUp(() {
    saved = null;
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) async {
      if (call.method == 'updateHistoryItem') {
        saved = call.arguments as Map;
        return true;
      }
      return null;
    });
  });

  testWidgets('preencher o fim digitando hora e minuto e salvar', (tester) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0; // 320 dp
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });

    final accepted = DateTime(2026, 12, 9, 6, 49);
    final card = OfferRecord.fromMap({
      'time': accepted.millisecondsSinceEpoch,
      'acceptedAt': accepted.millisecondsSinceEpoch,
      'accepted': true,
      'source': 'Uber',
      'price': 7.32,
      'pickupKm': 0.4,
      'pickupMin': 1,
      'tripKm': 1.7,
      'tripMin': 4,
    });
    await tester.pumpWidget(MaterialApp(
      home: Builder(
        builder: (context) => Scaffold(
          body: Center(
            child: TextButton(
              onPressed: () => Navigator.push(context,
                  MaterialPageRoute(builder: (_) => ManualEntryScreen(type: ManualEntryType.ride, editing: card))),
              child: const Text('abrir'),
            ),
          ),
        ),
      ),
    ));
    await tester.tap(find.text('abrir'));
    await tester.pumpAndSettle();
    expect(find.text('06'), findsOneWidget); // aceite já vem com a hora do card
    expect(find.text('49'), findsOneWidget);

    // Etapa "Fim": o toque abre com o dia do card e a hora de agora; ajusta digitando
    await tester.scrollUntilVisible(find.text('Fim'), 200, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    final fim = find.descendant(
      of: find.ancestor(of: find.text('Fim'), matching: find.byType(TypedDateTimeField)),
      matching: find.byType(TextField),
    );
    expect(tester.widget<TextField>(fim.at(0)).controller!.text, isEmpty);
    await tester.tap(fim.at(0));
    await tester.pumpAndSettle();
    expect(tester.widget<TextField>(fim.at(0)).controller!.text, '09/12/2026');
    await tester.enterText(fim.at(1), '07');
    await tester.enterText(fim.at(2), '01');
    await tester.pumpAndSettle();

    await tester.ensureVisible(find.text('Salvar alterações'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Salvar alterações'));
    await tester.pumpAndSettle();

    expect(saved, isNotNull);
    final data = saved!['data'] as Map;
    expect(data['tripEndedAt'], DateTime(2026, 12, 9, 7, 1).millisecondsSinceEpoch);
    expect(data['acceptedAt'], accepted.millisecondsSinceEpoch);
    expect(data['tripStartedAt'], 0); // embarque continua vazio
    expect(tester.takeException(), isNull);
  });

  testWidgets('card manual: distância e tempo TOTAIS; a viagem é o total menos o embarque', (tester) async {
    final accepted = DateTime(2026, 12, 9, 6, 49);
    final card = OfferRecord.fromMap({
      'time': accepted.millisecondsSinceEpoch,
      'acceptedAt': accepted.millisecondsSinceEpoch,
      'accepted': true,
      'source': 'Uber',
      'price': 7.32,
      'pickupKm': 0.4,
      'pickupMin': 1,
      'tripKm': 1.7,
      'tripMin': 4,
    });
    await tester.pumpWidget(MaterialApp(home: ManualEntryScreen(type: ManualEntryType.ride, editing: card)));
    await tester.pumpAndSettle();
    TextField byLabel(String l) => tester.widget<TextField>(find.ancestor(of: find.text(l), matching: find.byType(TextField)));
    // Abre com os totais do card (0,4 + 1,7 km; 1 + 4 min)
    expect(byLabel('Distância percorrida *').controller!.text, '2,1');
    expect(byLabel('Tempo total *').controller!.text, '5');

    await tester.enterText(find.ancestor(of: find.text('Distância percorrida *'), matching: find.byType(TextField)), '10');
    await tester.enterText(find.ancestor(of: find.text('Tempo total *'), matching: find.byType(TextField)), '30');
    await tester.scrollUntilVisible(find.text('Salvar alterações'), 200, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    await tester.tap(find.text('Salvar alterações'));
    await tester.pumpAndSettle();

    final data = saved!['data'] as Map;
    expect(data['pickupKm'], 0.4);
    expect(data['tripKm'], 9.6);
    expect(data['pickupMin'], 1);
    expect(data['tripMin'], 29);
  });
}
