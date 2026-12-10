import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/ride_markers_card.dart';

/// Padrão "do Kotlin" para o teste: só o aceite de cada plataforma.
const _defaults = '{'
    '"99":{"aceite":[{"expr":"Corrida aceita","zone":"qualquer","kind":"tela"},'
    '{"expr":"Chegue antes de","zone":"qualquer","kind":"tela"}]},'
    '"Uber":{"aceite":[{"expr":"Tenho interesse ou Aceitar","zone":"inferior","kind":"toque"},'
    '{"expr":"Encontro com ou Viagem encontrada","zone":"qualquer","kind":"tela"}]},'
    '"inDrive":{"aceite":[{"expr":"Cancelar viagem + Estou aqui","zone":"qualquer","kind":"tela"},'
    '{"expr":"Cancelar viagem + Estou a caminho","zone":"qualquer","kind":"tela"}]}'
    '}';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  /// O que está salvo "agora" no aparelho (pode ter chegado do outro aparelho depois de abrir a tela).
  String? freshJson;

  setUp(() {
    freshJson = null;
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall call) async {
      switch (call.method) {
        case 'rideMarkerDefaults':
          return _defaults;
        case 'getSettings':
          return <String, dynamic>{if (freshJson != null) 'rideMarkersJson': freshJson};
      }
      return null;
    });
  });

  Widget host(ValueNotifier<String> platform, String? json, List<String> saved) => MaterialApp(
        home: Scaffold(
          body: SingleChildScrollView(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: ValueListenableBuilder<String>(
              valueListenable: platform,
              builder: (_, p, __) => RideMarkersCard(
                platform: p,
                json: json,
                onSave: (j) async => saved.add(j),
              ),
            ),
          ),
        ),
      );

  testWidgets('aba Geral não mostra marcadores', (tester) async {
    await tester.pumpWidget(host(ValueNotifier('Geral'), null, []));
    await tester.pumpAndSettle();
    expect(find.textContaining('Marcadores de Corrida'), findsNothing);
  });

  testWidgets('aba da Uber mostra só a Uber, sem escolher plataforma', (tester) async {
    await tester.pumpWidget(host(ValueNotifier('Uber'), null, []));
    await tester.pumpAndSettle();
    expect(find.text('Marcadores de Corrida: Uber'), findsOneWidget);
    expect(find.byType(ChoiceChip), findsNothing);
    expect(find.text('Tenho interesse ou Aceitar'), findsOneWidget);
    expect(find.text('Corrida aceita'), findsNothing);
    expect(find.text('Voltar ao padrão da Uber'), findsOneWidget);
  });

  testWidgets('salvar na Uber troca só a Uber e mantém a 99 salva', (tester) async {
    final saved = <String>[];
    // Na tela: 99 antiga. Salvo agora no aparelho: 99 nova (veio do outro aparelho).
    const onScreen = '{"99":{"aceite":[{"expr":"Antiga","zone":"qualquer","kind":"tela"}]}}';
    freshJson = '{"99":{"aceite":[{"expr":"Nova do outro aparelho","zone":"centro","kind":"tela"}]}}';
    await tester.pumpWidget(host(ValueNotifier('Uber'), onScreen, saved));
    await tester.pumpAndSettle();

    await tester.enterText(find.byKey(const ValueKey('eUberaceite0')), 'Aceitar');
    await tester.pump();
    expect(find.text('SALVAR MARCADORES'), findsOneWidget);
    await tester.ensureVisible(find.text('SALVAR MARCADORES'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('SALVAR MARCADORES'));
    await tester.pumpAndSettle();

    expect(saved, hasLength(1));
    final out = jsonDecode(saved.single) as Map<String, dynamic>;
    expect(out['Uber']['aceite'][0]['expr'], 'Aceitar');
    expect(out['Uber']['aceite'][0]['zone'], 'inferior');
    expect(out['99']['aceite'][0]['expr'], 'Nova do outro aparelho');
    expect(out.containsKey('inDrive'), isFalse, reason: 'plataforma não mexida segue o padrão');
    expect(find.text('MARCADORES SALVOS'), findsOneWidget);
  });

  testWidgets('trocar de aba não perde a edição não salva', (tester) async {
    final platform = ValueNotifier('Uber');
    await tester.pumpWidget(host(platform, null, []));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const ValueKey('eUberaceite0')), 'Aceitar');
    await tester.pump();

    platform.value = '99';
    await tester.pumpAndSettle();
    expect(find.text('Marcadores de Corrida: 99'), findsOneWidget);
    expect(find.text('Corrida aceita'), findsOneWidget);
    // A 99 não foi editada, mas a edição da Uber continua pendente e aparece no botão
    expect(find.text('SALVAR MARCADORES (Uber)'), findsOneWidget);

    platform.value = 'Uber';
    await tester.pumpAndSettle();
    expect(find.text('Aceitar'), findsOneWidget);
    expect(find.text('SALVAR MARCADORES'), findsOneWidget);
  });

  testWidgets('editar a inDrive, trocar para a 99 e salvar ali grava as duas', (tester) async {
    final platform = ValueNotifier('inDrive');
    final saved = <String>[];
    await tester.pumpWidget(host(platform, null, saved));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const ValueKey('einDriveinicio0')), 'Aperte o cinto');
    await tester.pump();

    platform.value = '99';
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const ValueKey('e99inicio0')), 'Digite o PIN');
    await tester.pump();
    expect(find.text('SALVAR MARCADORES (inDrive e 99)'), findsOneWidget);
    await tester.ensureVisible(find.text('SALVAR MARCADORES (inDrive e 99)'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('SALVAR MARCADORES (inDrive e 99)'));
    await tester.pumpAndSettle();

    final out = jsonDecode(saved.single) as Map<String, dynamic>;
    expect(out['inDrive']['inicio'][0]['expr'], 'Aperte o cinto');
    expect(out['99']['inicio'][0]['expr'], 'Digite o PIN');
    expect(find.text('MARCADORES SALVOS'), findsOneWidget);
  });

  testWidgets('cabe em aparelho estreito (320 dp) com o botão de salvar aceso', (tester) async {
    tester.view.physicalSize = const Size(640, 1600);
    tester.view.devicePixelRatio = 2.0;
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(host(ValueNotifier('inDrive'), null, []));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const ValueKey('einDriveaceite0')), 'Estou aqui');
    await tester.pump();
    expect(find.text('Voltar ao padrão da inDrive'), findsOneWidget);
    expect(find.text('SALVAR MARCADORES'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
