import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/manual_entry_screen.dart';

/// Card recuperado só com os endereços (18/12): a distância percorrida sai da rota de carro entre eles.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('ai.gcodeflow/native');
  final calls = <Map>[];
  Map<String, Object?> reply = {};

  setUp(() {
    calls.clear();
    reply = {
      'ok': true,
      'km': 19.2,
      'min': 24,
      'from': 'R. Araritaguaba - Guarulhos, SP',
      'to': 'Estr. do Elenco, 801 - Taboão, Guarulhos - SP',
    };
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'routeDistance') {
        calls.add(call.arguments as Map);
        return reply;
      }
      return null;
    });
  });

  OfferRecord card({double tripKm = 0}) {
    final at = DateTime(2026, 12, 18, 15, 18, 2);
    return OfferRecord.fromMap({
      'time': at.millisecondsSinceEpoch,
      'acceptedAt': at.millisecondsSinceEpoch,
      'accepted': true,
      'source': 'Uber',
      'price': 41.55,
      'tripKm': tripKm,
      'tripMin': 38,
      'dropoffAddress': 'Estrada do Elenco, 801 - Taboão, Guarulhos - SP, 07145-020',
      'tripStartedAt': at.millisecondsSinceEpoch,
      'tripEndedAt': DateTime(2026, 12, 18, 15, 56, 5).millisecondsSinceEpoch,
    });
  }

  Future<void> open(WidgetTester tester, OfferRecord c) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0; // 320 dp
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(MaterialApp(home: ManualEntryScreen(type: ManualEntryType.ride, editing: c)));
    await tester.pumpAndSettle();
  }

  Finder field(String label) => find.ancestor(of: find.text(label), matching: find.byType(TextField));
  Future<String> text(WidgetTester tester, String label) async {
    await tester.scrollUntilVisible(field(label), -200, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    return tester.widget<TextField>(field(label)).controller!.text;
  }

  testWidgets('digitou o embarque e saiu do campo: a distância vem da rota', (tester) async {
    await open(tester, card());
    expect(calls, isEmpty); // só o destino: nada a calcular
    await tester.scrollUntilVisible(field('Embarque'), 200, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    await tester.tap(field('Embarque'));
    await tester.enterText(field('Embarque'), 'Rua Araritaguaba');
    await tester.pumpAndSettle();
    expect(calls, isEmpty); // não calcula no meio da digitação
    FocusManager.instance.primaryFocus?.unfocus();
    await tester.pumpAndSettle();

    expect(calls, hasLength(1));
    expect(calls.single['from'], 'Rua Araritaguaba');
    expect(calls.single['to'], startsWith('Estrada do Elenco, 801'));
    expect(find.textContaining('Rota de carro: 19,2 km (~24 min sem trânsito)'), findsOneWidget);
    expect(await text(tester, 'Distância percorrida'), '19,2');
    expect(tester.takeException(), isNull);
  });

  testWidgets('distância digitada pelo motorista: só o botão troca', (tester) async {
    await open(tester, card(tripKm: 19));
    await tester.scrollUntilVisible(field('Embarque'), 200, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    await tester.tap(field('Embarque'));
    await tester.enterText(field('Embarque'), 'Rua Araritaguaba');
    FocusManager.instance.primaryFocus?.unfocus();
    await tester.pumpAndSettle();
    expect(calls, isEmpty);
    expect(await text(tester, 'Distância percorrida'), '19');

    final btn = find.text('Calcular a distância pela rota');
    await tester.scrollUntilVisible(btn, 200, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    expect(tester.getSize(find.ancestor(of: btn, matching: find.byType(OutlinedButton))).height, greaterThanOrEqualTo(48));
    await tester.tap(btn);
    await tester.pumpAndSettle();
    expect(calls, hasLength(1));
    expect(await text(tester, 'Distância percorrida'), '19,2');
  });

  testWidgets('endereço não achado: aviso na tela e a distância fica como estava', (tester) async {
    reply = {'ok': false, 'code': 'from_not_found', 'message': 'Não achei o endereço de embarque. Inclua o número, o bairro ou a cidade.'};
    await open(tester, card(tripKm: 19));
    await tester.scrollUntilVisible(field('Embarque'), 200, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    await tester.enterText(field('Embarque'), 'Rua Inexistente');
    await tester.pumpAndSettle();
    final btn = find.text('Calcular a distância pela rota');
    await tester.scrollUntilVisible(btn, 200, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    await tester.tap(btn);
    await tester.pumpAndSettle();
    expect(find.textContaining('Não achei o endereço de embarque'), findsWidgets); // na linha e no aviso
    expect(await text(tester, 'Distância percorrida'), '19');
    expect(tester.takeException(), isNull);
  });
}
