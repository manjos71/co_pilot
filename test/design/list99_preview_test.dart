// Prévia da conferência com a lista da 99 e dos avisos de endereço (não é teste de regressão): PNGs em test/design/out/.
// Rodar: flutter test --run-skipped -t preview --update-goldens test/design/list99_preview_test.dart
@Tags(['preview'])
library;

import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/home_screen.dart' show OfferTile;
import 'package:gcodeflow/screens/list99_screen.dart';
import 'package:gcodeflow/screens/manual_entry_screen.dart';
import 'package:gcodeflow/theme.dart';

import '../list99_screen_test.dart' as data;

Future<void> _loadFonts() async {
  final inter = FontLoader('Inter');
  for (final w in ['Regular', 'Medium', 'SemiBold', 'Bold', 'ExtraBold']) {
    inter.addFont(Future.value(ByteData.sublistView(File('assets/fonts/Inter-$w.ttf').readAsBytesSync())));
  }
  await inter.load();
  final flutterRoot = Platform.environment['FLUTTER_ROOT'] ?? '/home/marcos/Dev/Bin/flutter';
  final icons = File('$flutterRoot/bin/cache/artifacts/material_fonts/MaterialIcons-Regular.otf');
  if (icons.existsSync()) {
    await (FontLoader('MaterialIcons')..addFont(Future.value(ByteData.sublistView(icons.readAsBytesSync())))).load();
  }
}

void main() {
  setUpAll(() async {
    await _loadFonts();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(const MethodChannel('ai.gcodeflow/native'), (call) async {
      return switch (call.method) {
        'readListPrint' => {'ok': true, 'page': 'p'},
        'reviewList99' => data.review(lost: 1, missing: [data.card(data.at(9, 6), 8.8, pickup: 'Rua das Acácias, 10, Vila Ema')]),
        'routeDistance' => {'ok': true, 'km': 1.6, 'min': 6, 'from': 'A', 'to': 'B'},
        _ => null,
      };
    });
  });

  Future<void> shot(WidgetTester tester, String name, AppTheme theme, Widget home, {Size size = const Size(400, 860), Future<void> Function()? before}) async {
    Neon.apply(theme);
    tester.view.physicalSize = size * 2.0;
    tester.view.devicePixelRatio = 2.0;
    await tester.pumpWidget(MaterialApp(debugShowCheckedModeBanner: false, theme: buildTheme(), home: home));
    for (var i = 0; i < 8; i++) {
      await tester.pump(const Duration(milliseconds: 200));
    }
    if (before != null) {
      await before();
      for (var i = 0; i < 5; i++) {
        await tester.pump(const Duration(milliseconds: 200));
      }
    }
    await expectLater(find.byType(MaterialApp), matchesGoldenFile('out/$name.png'));
  }

  for (final t in [AppTheme.escuro, AppTheme.claro]) {
    testWidgets('prévia ${t.name} lista 99', (tester) async {
      await shot(tester, '${t.name}_lista99', t, const List99Screen(uris: ['a', 'b']));
    });
    testWidgets('prévia ${t.name} lista 99 meio', (tester) async {
      await shot(tester, '${t.name}_lista99_meio', t, const List99Screen(uris: ['a', 'b']), before: () async {
        await tester.drag(find.byType(Scrollable).first, const Offset(0, -620));
      });
    });
    testWidgets('prévia ${t.name} lista 99 estreita', (tester) async {
      await shot(tester, '${t.name}_lista99_320', t, const List99Screen(uris: ['a', 'b']), size: const Size(320, 640));
    });
    testWidgets('prévia ${t.name} informar endereço', (tester) async {
      await shot(tester, '${t.name}_lista99_informar', t, const List99Screen(uris: ['a', 'b']), before: () async {
        await tester.scrollUntilVisible(find.text('Informar o destino'), 200, scrollable: find.byType(Scrollable).first);
        await tester.pump(const Duration(milliseconds: 400));
        await tester.tap(find.text('Informar o destino'));
      });
      await tester.tap(find.byTooltip('Fechar'));
      for (var i = 0; i < 5; i++) {
        await tester.pump(const Duration(milliseconds: 200));
      }
    });
    testWidgets('prévia ${t.name} avisos de endereço', (tester) async {
      OfferRecord o(Map<String, Object?> m) => OfferRecord.fromMap({
            'time': data.at(9, 15), 'acceptedAt': data.at(9, 15), 'accepted': true, 'source': '99', 'price': 20.9, 'pickupKm': 1.0, 'pickupMin': 5, 'tripKm': 9.0,
            'tripMin': 20, 'totalKm': 10.0, 'totalMin': 25, 'perKm': 2.09, 'perHour': 50.2, 'tripStartedAt': data.at(9, 21), 'tripEndedAt': data.at(9, 48), ...m,
          });
      final editing = o({'pickupAddress': 'Rua Alto Jardim, 901, Fazenda da Juta', 'dropoffAddressRaw': 'AV. Aricandtva 9'});
      await shot(
          tester,
          '${t.name}_enderecos',
          t,
          Scaffold(
            backgroundColor: Neon.bg,
            body: ListView(padding: const EdgeInsets.all(12), children: [
              const SizedBox(height: 24),
              OfferTile(offer: editing),
              OfferTile(offer: o({'pickupAddress': 'Avenida Silvestre Pires de Freitas, Jardim Paraíso, Guarulhos', 'pickupNoNumber': true, 'dropoffAddress': 'Avenida Paulista, 1578, Bela Vista', 'dropoffAddressVia': 'gps', 'listedPrice': 18.4})),
            ]),
          ));
      await shot(tester, '${t.name}_editar_endereco', t, ManualEntryScreen(type: ManualEntryType.ride, editing: editing), before: () async {
        await tester.scrollUntilVisible(find.textContaining('A leitura foi'), 200, scrollable: find.byType(Scrollable).first);
      });
    });
  }
}
