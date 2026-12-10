// Prévia visual das telas (não é teste de regressão): gera PNGs em test/design/out/ para conferir o redesenho.
// Rodar: flutter test test/design/screens_preview_test.dart --update-goldens
@Tags(['preview'])
library;

import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/main.dart';
import 'package:gcodeflow/theme.dart';

Future<void> _loadFonts() async {
  final inter = FontLoader('Inter');
  for (final w in ['Regular', 'Medium', 'SemiBold', 'Bold', 'ExtraBold']) {
    inter.addFont(Future.value(ByteData.sublistView(File('assets/fonts/Inter-$w.ttf').readAsBytesSync())));
  }
  await inter.load();
  // Ícones do Material (senão saem como quadrados)
  final flutterRoot = Platform.environment['FLUTTER_ROOT'] ?? '/home/marcos/Dev/Bin/flutter';
  final icons = File('$flutterRoot/bin/cache/artifacts/material_fonts/MaterialIcons-Regular.otf');
  if (icons.existsSync()) {
    final l = FontLoader('MaterialIcons')..addFont(Future.value(ByteData.sublistView(icons.readAsBytesSync())));
    await l.load();
  }
}

final _now = DateTime.now().millisecondsSinceEpoch;
final _history = [
  {
    'time': _now - 60000, 'source': 'Uber', 'price': 30.04, 'pickupKm': 2.3, 'pickupMin': 9, 'tripKm': 6.1, 'tripMin': 23,
    'totalKm': 8.4, 'totalMin': 32, 'rating': 4.89, 'passengerTrips': 40, 'perKm': 3.58, 'perHour': 56.3, 'score': 83,
    'verdict': 'ACCEPT', 'overallStatus': 'GOOD', 'kmStatus': 'GOOD', 'hourStatus': 'GOOD', 'ratingStatus': 'REGULAR',
    'pickupAddress': 'Avenida Silvestre Pires de Freitas, Taboão, Guarulhos', 'dropoffAddress': 'Rua Marli, 316, Bananal, Guarulhos',
    'pickupBairroCorreios': 'Jardim Paraíso', 'pickupBairroDiffers': true, 'dropoffBairroCorreios': 'Bananal',
    'accepted': true, 'acceptedAt': _now - 50000, 'passengerName': 'Mariza', 'entryType': 'offer',
  },
  {
    'time': _now - 600000, 'source': '99', 'price': 10.9, 'pickupKm': 0.8, 'pickupMin': 7, 'tripKm': 3.5, 'tripMin': 14,
    'totalKm': 4.3, 'totalMin': 21, 'rating': 4.92, 'passengerTrips': 98, 'perKm': 2.55, 'perHour': 31.1, 'score': 56,
    'verdict': 'REJECT', 'overallStatus': 'BAD', 'kmStatus': 'GOOD', 'hourStatus': 'BAD', 'ratingStatus': 'GOOD',
    'badReason': 'R\$/Hora', 'pickupAddress': 'Rua Benedito Caetano da Cruz, 25, Jardim Adriana',
    'dropoffAddress': 'UPA Paulista, Rua Teixeira', 'entryType': 'offer',
  },
  {
    'time': _now - 1200000, 'source': 'inDrive', 'price': 22.0, 'pickupKm': 1.5, 'pickupMin': 6, 'tripKm': 7.0, 'tripMin': 18,
    'totalKm': 8.5, 'totalMin': 24, 'rating': 4.7, 'perKm': 2.59, 'perHour': 55, 'score': 70, 'verdict': 'MAYBE',
    'overallStatus': 'REGULAR', 'kmStatus': 'REGULAR', 'hourStatus': 'GOOD', 'ratingStatus': 'REGULAR',
    'pickupAddress': 'Rua Jaboticabeira, 168 (Vila Sirena, Guarulhos- SP)', 'dropoffAddress': 'Avenida Jovita 100', 'entryType': 'offer',
  },
];

Future<void> _shot(WidgetTester tester, String name, Size size, AppTheme theme, int tab,
    {Future<void> Function(WidgetTester)? before}) async {
  Neon.apply(theme);
  tester.view.physicalSize = size * 2.0;
  tester.view.devicePixelRatio = 2.0;
  await tester.pumpWidget(MaterialApp(
    debugShowCheckedModeBanner: false,
    theme: buildTheme(),
    scrollBehavior: const SpringScrollBehavior(),
    home: Shell(initialIndex: tab),
  ));
  for (var i = 0; i < 8; i++) {
    await tester.pump(const Duration(milliseconds: 200));
  }
  if (before != null) {
    await before(tester);
    for (var i = 0; i < 5; i++) {
      await tester.pump(const Duration(milliseconds: 200));
    }
  }
  // Com algo aberto por cima (gaveta, painel), fotografa a janela inteira
  await expectLater(before == null ? find.byType(Shell) : find.byType(MaterialApp), matchesGoldenFile('out/$name.png'));
}

void main() {
  setUpAll(() async {
    await _loadFonts();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(
      const MethodChannel('plugins.flutter.io/path_provider'),
      (call) async => Directory.systemTemp.path,
    );
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(
      const MethodChannel('ai.gcodeflow/native'),
      (call) async {
        switch (call.method) {
          case 'getHistory':
            return _history;
          case 'getSettings':
            return <String, dynamic>{};
          case 'inDriveWallet':
            return <String, dynamic>{'configured': true, 'balance': 5.0, 'projected': 5.0};
          case 'getVersion':
          case 'appVersion':
            return '1.5.78';
          default:
            return null;
        }
      },
    );
  });

  for (final t in [AppTheme.claro, AppTheme.escuro, AppTheme.areiaNobre]) {
    for (final (i, n) in [(0, 'inicio'), (1, 'corridas'), (2, 'semaforo'), (3, 'assistente'), (4, 'ajustes')]) {
      testWidgets('prévia ${t.name} $n', (tester) async {
        await _shot(tester, '${t.name}_$n', const Size(400, 860), t, i);
      });
    }
    // Corridas: filtros abertos no celular (gaveta) e no tablet (painel suspenso)
    Future<void> openFilters(WidgetTester tester) async {
      await tester.tap(find.byTooltip('Filtros'));
    }

    testWidgets('prévia ${t.name} corridas filtros celular', (tester) async {
      await _shot(tester, '${t.name}_corridas_filtros', const Size(400, 860), t, 1, before: openFilters);
      // Fecha a gaveta: o contador de gavetas abertas é global e passaria para a próxima prévia
      await tester.tap(find.byTooltip('Fechar'));
      for (var i = 0; i < 5; i++) {
        await tester.pump(const Duration(milliseconds: 200));
      }
    });
    testWidgets('prévia ${t.name} corridas tablet', (tester) async {
      await _shot(tester, '${t.name}_corridas_tablet', const Size(1280, 800), t, 1);
    });
    testWidgets('prévia ${t.name} corridas filtros tablet', (tester) async {
      await _shot(tester, '${t.name}_corridas_filtros_tablet', const Size(1280, 800), t, 1, before: openFilters);
    });
  }
}
