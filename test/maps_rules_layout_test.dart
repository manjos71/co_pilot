import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/maps_screen.dart';
import 'package:gcodeflow/theme.dart';

/// Áreas de risco (20/12): o botão de excluir rua não pode sair da tela do celular, e o mapa novo nasce em branco.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  Map<String, dynamic>? saved;

  final maps = [
    {
      'id': 'map_cabucu',
      'name': 'Cabuçu',
      'enabled': true,
      'updatedAt': 1,
      'neighborhoods': ['Cabuçu'],
      'polygonPoints': [
        {'lat': -23.40, 'lng': -46.50},
        {'lat': -23.41, 'lng': -46.49},
        {'lat': -23.42, 'lng': -46.51},
      ],
      'rules': [
        {
          'street': 'Rua Professora Maria de Lourdes Conceição Bittencourt',
          'city': 'Guarulhos',
          'neighborhood': 'Cabuçu de Cima',
          'matchType': 'exact',
          'operator': '<',
          'number': 500,
        },
        {'street': 'Rua Quarenta e Três', 'city': 'Guarulhos', 'matchType': 'contains'},
      ],
    },
  ];

  setUp(() {
    saved = null;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(const MethodChannel('ai.gcodeflow/native'), (call) async {
      switch (call.method) {
        case 'getSettings':
          // A tela relê os ajustes de tempos em tempos: devolve o que ela gravou
          return <String, dynamic>{'zoneMapsJson': saved?['zoneMapsJson'] ?? jsonEncode(maps)};
        case 'saveSettings':
          saved = Map<String, dynamic>.from(call.arguments as Map);
          return true;
        case 'riskPending':
          return <dynamic>[];
        default:
          return null;
      }
    });
  });

  Future<void> pump(WidgetTester t) async {
    t.view.physicalSize = const Size(640, 1280);
    t.view.devicePixelRatio = 2.0; // 320 dp
    addTearDown(t.view.reset);
    await t.pumpWidget(MaterialApp(theme: buildTheme(), home: const Scaffold(body: MapsScreen(active: true))));
    await t.pumpAndSettle();
  }

  for (final theme in [AppTheme.escuro, AppTheme.claro]) {
    testWidgets('320 px (${theme.name}): excluir cabe na tela, com 48 px, e desfaz', (t) async {
      Neon.apply(theme);
      addTearDown(() => Neon.apply(AppTheme.escuro));
      await pump(t);
      const street = 'Rua Quarenta e Três';
      final del = find.byTooltip('Excluir $street');
      await t.scrollUntilVisible(del, 300, scrollable: find.byType(Scrollable).first);
      await t.pumpAndSettle();
      final r = t.getRect(del);
      expect(r.right, lessThanOrEqualTo(320));
      expect(r.width, greaterThanOrEqualTo(48));
      expect(r.height, greaterThanOrEqualTo(48));
      // A rua de nome longo, com bairro, município e "Exato", também deixa o botão inteiro na tela
      final longDel = find.byTooltip('Excluir Rua Professora Maria de Lourdes Conceição Bittencourt');
      expect(t.getRect(longDel).right, lessThanOrEqualTo(320));
      expect(t.takeException(), isNull);

      await t.tap(del);
      await t.pumpAndSettle();
      expect(find.text(street), findsNothing);
      final rules = (jsonDecode(saved!['zoneMapsJson'] as String) as List).first['rules'] as List;
      expect(rules.map((r) => r['street']), isNot(contains(street)));

      await t.tap(find.text('Desfazer'));
      await t.pumpAndSettle();
      expect(find.text(street), findsOneWidget);
      expect(t.takeException(), isNull);
    });
  }

  testWidgets('toque longo na rua: configurar, ignorar e excluir na gaveta', (t) async {
    await pump(t);
    const street = 'Rua Quarenta e Três';
    await t.scrollUntilVisible(find.text(street), 300, scrollable: find.byType(Scrollable).first);
    await t.pumpAndSettle();
    await t.longPress(find.text(street));
    await t.pumpAndSettle();
    expect(find.text('Configurar números e bairro'), findsOneWidget);
    expect(find.text('Ignorar (fica na lista, sem roxo)'), findsOneWidget);
    expect(find.text('Excluir do mapa'), findsOneWidget);
    await t.tap(find.text('Ignorar (fica na lista, sem roxo)'));
    await t.pumpAndSettle();
    expect(find.text('Ignorada: fica na lista, mas não deixa a tarja roxa'), findsOneWidget);
    expect(t.takeException(), isNull);
  });

  testWidgets('mapa novo nasce em branco: sem contorno e sem ruas', (t) async {
    await pump(t);
    await t.tap(find.text('Novo Mapa'));
    await t.pumpAndSettle();
    final list = jsonDecode(saved!['zoneMapsJson'] as String) as List;
    expect(list, hasLength(2));
    final novo = list.last as Map;
    expect(novo['name'], 'Mapa 2');
    expect(novo['polygonPoints'], isEmpty);
    expect(novo['rules'], isEmpty);
    expect(novo.containsKey('neighborhoods'), isFalse);
    // Mesmo depois de a leitura das ruas em segundo plano ter tempo de responder
    await t.pump(const Duration(seconds: 6));
    final again = jsonDecode(saved!['zoneMapsJson'] as String) as List;
    expect((again.last as Map)['rules'], isEmpty);
    // A IA sem contorno pede para marcar primeiro, sem criar contorno sozinha
    await t.ensureVisible(find.textContaining('IA: LER RUAS'));
    await t.pumpAndSettle();
    await t.tap(find.textContaining('IA: LER RUAS'));
    await t.pumpAndSettle(); // o aviso de "criado em branco" sai antes
    expect(find.textContaining('Marque o contorno primeiro'), findsOneWidget);
    final after = jsonDecode(saved!['zoneMapsJson'] as String) as List;
    expect((after.last as Map)['polygonPoints'], isEmpty);
    expect((after.last as Map).containsKey('contourAt'), isFalse); // mapa em branco: contorno ainda sem data
    await t.pumpAndSettle();
  });

  // 20/12: o contorno tem data própria, que vale na junção dos mapas (arquivo compartilhado e sincronização)
  testWidgets('mexer só nas ruas não data o contorno; mudar o contorno data', (t) async {
    await pump(t);
    Map<dynamic, dynamic> mapa() => (jsonDecode(saved!['zoneMapsJson'] as String) as List).first as Map;

    final del = find.byTooltip('Excluir Rua Quarenta e Três');
    await t.scrollUntilVisible(del, 300, scrollable: find.byType(Scrollable).first);
    await t.pumpAndSettle();
    await t.tap(del);
    await t.pumpAndSettle();
    expect(mapa()['updatedAt'], greaterThan(1));
    expect(mapa().containsKey('contourAt'), isFalse);

    final undo = find.byTooltip('Desfazer último ponto');
    await t.ensureVisible(undo);
    await t.pumpAndSettle();
    await t.tap(undo);
    await t.pumpAndSettle();
    expect(mapa()['polygonPoints'], hasLength(2));
    expect(mapa()['contourAt'], greaterThan(0));
    expect(t.takeException(), isNull);
  });

  for (final theme in [AppTheme.escuro, AppTheme.claro]) {
    testWidgets('barra do mapa em 320 px (${theme.name}): 44 px, 8 px entre botões, limpar contorno desfaz', (t) async {
      Neon.apply(theme);
      addTearDown(() => Neon.apply(AppTheme.escuro));
      await pump(t);
      final tips = ['Desfazer último ponto', 'Limpar contorno', 'Centralizar contorno', 'Tela cheia'];
      final rects = [for (final n in tips) t.getRect(find.byTooltip(n))];
      for (final r in rects) {
        expect(r.width, greaterThanOrEqualTo(44));
        expect(r.height, greaterThanOrEqualTo(44));
        expect(r.left, greaterThanOrEqualTo(0));
        expect(r.right, lessThanOrEqualTo(320));
      }
      for (var i = 1; i < rects.length; i++) {
        expect(rects[i].left - rects[i - 1].right, greaterThanOrEqualTo(8));
      }
      expect(t.takeException(), isNull);

      await t.tap(find.byTooltip('Limpar contorno'));
      await t.pumpAndSettle();
      Map<dynamic, dynamic> mapa() => (jsonDecode(saved!['zoneMapsJson'] as String) as List).first as Map;
      expect(mapa()['polygonPoints'], isEmpty);
      await t.tap(find.text('Desfazer'));
      await t.pumpAndSettle();
      expect(mapa()['polygonPoints'], hasLength(3));
    });
  }
}
