import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/home_screen.dart';
import 'package:gcodeflow/screens/manual_entry_screen.dart';

/// Regra do endereço (21/12): tipo de logradouro, nome e número, ou o nome de um lugar. O que não passou aparece como "Endereço não lido".
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('ai.gcodeflow/native');
  final calls = <Map>[];
  final base = DateTime(2026, 12, 21, 9, 15);
  int at(int min) => base.add(Duration(minutes: min)).millisecondsSinceEpoch;

  setUp(() {
    calls.clear();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method != 'routeDistance') return null;
      calls.add(call.arguments as Map);
      return {'ok': true, 'km': 7.4, 'min': 18, 'from': 'A', 'to': 'B'};
    });
  });

  OfferRecord card(Map<String, Object?> more) => OfferRecord.fromMap({
        'time': at(0), 'acceptedAt': at(0), 'accepted': true, 'source': '99', 'price': 20.9, 'pickupKm': 1.0, 'pickupMin': 5, 'tripKm': 9.0, 'tripMin': 20,
        'pickupAddress': 'Rua Alto Jardim, 901, Fazenda da Juta', ...more,
      });

  group('no card do histórico', () {
    Future<void> pump(WidgetTester tester, OfferRecord o) async {
      tester.view.physicalSize = const Size(640, 1280);
      tester.view.devicePixelRatio = 2.0;
      addTearDown(() {
        tester.view.resetPhysicalSize();
        tester.view.resetDevicePixelRatio();
      });
      await tester.pumpWidget(MaterialApp(home: Scaffold(body: SingleChildScrollView(child: OfferTile(offer: o)))));
      expect(tester.takeException(), isNull);
    }

    testWidgets('leitura recusada: "Endereço não lido"', (tester) async {
      await pump(tester, card({'dropoffAddressRaw': 'AV. Aricandtva 9', 'dropoffBairroCorreios': 'Aricanduva'}));
      expect(find.text('○ Rua Alto Jardim, 901, Fazenda da Juta'), findsOneWidget);
      expect(find.text('● Endereço não lido'), findsOneWidget);
      expect(find.textContaining('Correios'), findsNothing); // bairro de um endereço que não vale
    });

    testWidgets('rua sem número e endereço da coordenada dizem de onde vêm', (tester) async {
      await pump(tester, card({
        'pickupAddress': 'Avenida Silvestre Pires de Freitas, Jardim Paraíso, Guarulhos', 'pickupNoNumber': true,
        'dropoffAddress': 'Avenida Paulista, 1578, Bela Vista', 'dropoffAddressVia': 'gps',
      }));
      expect(find.textContaining('sem número'), findsOneWidget);
      expect(find.textContaining('pelo GPS'), findsOneWidget);
      expect(find.textContaining('não lido'), findsNothing);
    });

    testWidgets('bônus e corrida lançada pelo motorista não avisam', (tester) async {
      await pump(tester, card({'pickupAddress': null, 'manual': true, 'entryType': 'ride'}));
      expect(find.textContaining('não lido'), findsNothing);
      await pump(tester, card({'pickupAddress': null, 'manual': true, 'entryType': 'bonus'}));
      expect(find.textContaining('não lido'), findsNothing);
    });
  });

  group('na edição do card', () {
    Future<void> open(WidgetTester tester, OfferRecord c) async {
      tester.view.physicalSize = const Size(640, 1280);
      tester.view.devicePixelRatio = 2.0;
      addTearDown(() {
        tester.view.resetPhysicalSize();
        tester.view.resetDevicePixelRatio();
      });
      await tester.pumpWidget(MaterialApp(home: ManualEntryScreen(type: ManualEntryType.ride, editing: c)));
      await tester.pumpAndSettle();
    }

    Finder field(String label) => find.ancestor(of: find.text(label), matching: find.byType(TextField));
    Future<void> show(WidgetTester tester, Finder f, [double step = 160]) async {
      await tester.scrollUntilVisible(f, step, scrollable: find.byType(Scrollable).first);
      await tester.pumpAndSettle();
    }

    Future<String> text(WidgetTester tester, String label) async {
      await tester.drag(find.byType(Scrollable).first, const Offset(0, 5000)); // do topo
      await tester.pumpAndSettle();
      await show(tester, field(label));
      return tester.widget<TextField>(field(label)).controller!.text;
    }

    testWidgets('mostra o que foi lido, e o aviso some quando o motorista escreve', (tester) async {
      await open(tester, card({'dropoffAddressRaw': 'AV. Aricandtva 9'}));
      await show(tester, field('Destino'));
      expect(find.text('Endereço não lido. A leitura foi: "AV. Aricandtva 9"'), findsOneWidget);
      await tester.enterText(field('Destino'), 'Avenida Aricanduva, 5555');
      await tester.pumpAndSettle();
      expect(find.textContaining('não lido'), findsNothing);
      expect(tester.takeException(), isNull);
    });

    testWidgets('distância e tempo pelos dois endereços: do começo do deslocamento até a entrega', (tester) async {
      await open(
          tester,
          card({
            'pickupKm': 0, 'pickupMin': 0, 'tripKm': 0, 'tripMin': 0, 'dropoffAddress': 'Avenida Aricanduva, 5555, Aricanduva',
            'tripStartedAt': at(6), 'tripEndedAt': at(31),
          }));
      expect(calls, hasLength(1));
      await show(tester, find.textContaining('Tempo: 31 min, do começo do deslocamento (09:15) até a entrega (09:46)'));
      expect(await text(tester, 'Tempo total'), '31');
      expect(await text(tester, 'Distância percorrida'), '7,4');
    });

    testWidgets('sem o fim, o tempo é o da rota, e o texto diz que falta o deslocamento', (tester) async {
      await open(tester, card({'pickupKm': 0, 'pickupMin': 0, 'tripKm': 0, 'tripMin': 0, 'dropoffAddress': 'Avenida Aricanduva, 5555, Aricanduva'}));
      await show(tester, find.textContaining('Tempo: 18 min, só o da rota, sem o deslocamento até o embarque'));
      expect(await text(tester, 'Tempo total'), '18');
    });

    testWidgets('tempo que o card já tem não é trocado', (tester) async {
      await open(tester, card({'tripKm': 0, 'pickupKm': 0, 'dropoffAddress': 'Avenida Aricanduva, 5555, Aricanduva', 'tripEndedAt': at(40)}));
      expect(calls, hasLength(1));
      expect(await text(tester, 'Tempo total'), '25');
    });

    testWidgets('a rota usa a coordenada exata do GPS, até o motorista trocar o endereço', (tester) async {
      await open(
          tester,
          card({
            'pickupKm': 0, 'tripKm': 0, 'pickupAddress': 'Avenida Paulista, 1578, Bela Vista', 'pickupAddressVia': 'gps', 'pickupLat': -23.5613, 'pickupLng': -46.6565,
            'dropoffAddress': 'Avenida Aricanduva, 5555, Aricanduva',
          }));
      expect((calls.single['fromLat'], calls.single['fromLng'], calls.single['toLat']), (-23.5613, -46.6565, null));
      await show(tester, field('Embarque'));
      expect(find.text('Da coordenada exata que o app da corrida mandou ao GPS.'), findsOneWidget);
      await tester.enterText(field('Embarque'), 'Rua Augusta, 500');
      FocusManager.instance.primaryFocus?.unfocus();
      await tester.pumpAndSettle();
      expect(calls, hasLength(2));
      expect((calls.last['from'], calls.last['fromLat']), ('Rua Augusta, 500', null));
      expect(find.textContaining('Da coordenada exata'), findsNothing);
    });
  });
}
