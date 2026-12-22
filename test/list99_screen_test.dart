import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/list99_screen.dart';
import 'package:gcodeflow/services/list99.dart';
import 'package:gcodeflow/theme.dart';

/// Conferência em lote dos cards da 99 pelos prints da lista "Histórico de corridas" (pedido de 21/12).
int at(int h, int m, [int s = 0]) => DateTime(2026, 12, 21, h, m, s).millisecondsSinceEpoch;

Map<String, Object?> card(int time, double price,
        {String? pickup, String? dropoff, bool pickupOk = true, bool dropoffOk = true, double tripKm = 5, int pickupMin = 5, int tripMin = 15, Map<String, Object?>? more}) =>
    {
      'time': time, 'acceptedAt': time, 'endedAt': time + 1200000, 'price': price, 'listedPrice': 0.0, 'tip': 0.0, 'edited': false,
      'pickup': pickup, 'dropoff': dropoff, 'pickupOk': pickupOk && pickup != null, 'dropoffOk': dropoffOk && dropoff != null,
      'pickupKm': 1.0, 'tripKm': tripKm, 'pickupMin': pickupMin, 'tripMin': tripMin, ...?more,
    };

Map<String, Object?> change(String key, String label, String? before, String after, Object? value, {bool sure = true, String why = 'Motivo.'}) =>
    {'key': key, 'label': label, 'before': before, 'after': after, 'why': why, 'sure': sure, 'value': value};

Map<String, Object?> item(int time, double? price, String? pickup, String? dropoff,
        {Map<String, Object?>? of, String state = 'card', bool sure = true, String? note, bool canceled = false, List changes = const [], List asks = const []}) =>
    {
      'at': time, 'price': price, 'pickup': pickup, 'dropoff': dropoff, 'status': canceled ? 'Cancelada' : 'Pago', 'cash': false, 'canceled': canceled,
      'state': state, 'sure': sure, 'note': note, 'card': of, 'changes': changes, 'asks': asks,
    };

const ask = {
  'key': 'dropoffAddress', 'seen': 'Avenida Aricanduva, Aricanduva, São Paulo - SP', 'street': 'Avenida Aricanduva',
  'rest': 'Aricanduva, São Paulo - SP', 'current': null,
};

/// Cinco corridas como o lado nativo devolve: bairro que faltava, sem km, valor ajustado, destino sem número e sem card.
Map<String, Object?> review({int lost = 0, List missing = const []}) => {
      'items': [
        item(at(11, 35), 13.9, 'Rua Granito, Vila União, Guarulhos - SP', 'Avenida Silvestre Pires de Freitas - Jardim Paraiso, Guarulhos - SP',
            of: card(at(11, 35, 27), 13.9, pickup: 'Rua Granito, 337, Vila União', dropoff: 'UPA Paraiso Guarulhos'),
            changes: [
              change('pickupAddress', 'Embarque', 'Rua Granito, 337, Vila União', 'Rua Granito, 337, Vila União, Guarulhos - SP',
                  'Rua Granito, 337, Vila União, Guarulhos - SP',
                  why: 'Bairro e cidade pela lista da 99; rua e número do card.'),
            ]),
        item(at(10, 14), 10.2, 'Rua Jonas Ranter, Conjunto Hab. Barreira Grande, São Paulo - SP', 'Rua Rochedo de Minas, Jardim Sao Gabriel, São Paulo - SP',
            of: card(at(10, 17, 6), 10.2,
                pickup: 'Rua Jonas Ranter, 129', dropoff: 'Rua Rochedo de Minas, 343', tripKm: 0, more: {'dropoffLat': -23.5613, 'dropoffLng': -46.6565})),
        item(at(9, 48), 12.0, '823, Vila Antonieta, São Paulo - SP', '823, Vila Antonieta, São Paulo - SP',
            of: card(at(9, 59, 6), 9.6, pickup: 'Rua Júlio Parigot, 823', dropoff: 'Rua Júlio Parigot, 823'),
            changes: [
              change('price', 'Valor', 'R\$ 9,60', 'R\$ 12,00', 12.0, why: 'Ajustado pela 99 (compensação pela espera). O inicial fica riscado.'),
            ]),
        item(at(9, 11), 20.9, 'Rua Alto Jardim, Fazenda da Juta, São Paulo - SP', 'Av. Aricanduva, Aricanduva, São Paulo - SP',
            of: card(at(9, 15, 37), 20.9, pickup: 'Rua Alto Jardim, 901'), asks: [ask]),
        item(at(8, 31), 16.5, 'Rua Augusto de Mendonça, Vila Dalila, São Paulo - SP', 'Rua José Maria Ferreira Santos, Jardim Nove de Julho, São Paulo - SP',
            state: 'new', sure: false, changes: [change('create', 'Criar o card', null, 'R\$ 16,50 às 08:31', <String, Object?>{})]),
      ],
      'missing': missing,
      'lost': lost,
    };

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('ai.gcodeflow/native');
  final messenger = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  final calls = <MethodCall>[];
  late Map<String, Object?> answer;
  late Map<String, Object?> Function(String uri) print;
  late Map<String, Object?> checked;
  Object? saveError;

  setUp(() {
    calls.clear();
    answer = review();
    print = (uri) => {'ok': true, 'page': 'página de $uri'};
    checked = {'text': 'Avenida Aricanduva, 5555, Aricanduva, São Paulo - SP', 'ok': true, 'kind': 'NUMBERED'};
    saveError = null;
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      switch (call.method) {
        case 'readListPrint':
          return print((call.arguments as Map)['uri'] as String);
        case 'reviewList99':
          return answer;
        case 'pickListPrints':
          return ['c'];
        case 'checkAddress':
          return checked;
        case 'applyList99':
          if (saveError != null) throw PlatformException(code: 'x');
          return {'changed': 3, 'created': 1};
        case 'routeDistance':
          return {'ok': true, 'km': 1.6, 'min': 6, 'from': 'A', 'to': 'B'};
      }
      return null;
    });
  });
  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  final asked = <(String, String, GeoPoint?, GeoPoint?)>[];
  List99Controller controller({RouteInfo Function(String from, String to)? reply}) {
    asked.clear();
    return List99Controller(route: (from, to, {fromAt, toAt}) async {
      asked.add((from, to, fromAt, toAt));
      return reply == null ? const RouteInfo(km: 1.6, min: 6, from: 'A', to: 'B') : reply(from, to);
    });
  }

  group('o que muda e o que vai ser salvo', () {
    test('lê um print de cada vez, mostra o andamento e compara tudo junto', () async {
      final c = controller();
      final seen = <String>[];
      c.addListener(() => seen.add('${c.read}/${c.total} ${c.loading}'));
      print = (uri) => uri == 'b' ? {'ok': false, 'message': 'Não achei texto neste print.'} : {'ok': true, 'page': 'página de $uri'};
      await c.load(['a', 'b', 'c']);
      expect(seen.take(4), ['0/3 true', '1/3 true', '2/3 true', '3/3 true']);
      expect(calls.where((m) => m.method == 'reviewList99').single.arguments, {
        'pages': ['página de a', 'página de c']
      });
      expect((c.failed, c.failure, c.loading, c.items.length), (1, 'Não achei texto neste print.', false, 5));
    });

    test('o que é certo já vem marcado; a distância sai da rota, com a coordenada exata quando existe', () async {
      final c = controller();
      await c.load(['a']);
      // Só o card sem km pede a rota (a corrida sem card não tem endereço com número)
      expect(asked, [('Rua Jonas Ranter, 129', 'Rua Rochedo de Minas, 343', null, const GeoPoint(-23.5613, -46.6565))]);
      final km = c.items[1].change('tripKm')!;
      expect((km.after, km.on, km.value), ('1,6 km de viagem', true, 1.6));
      expect(c.items[1].change('tripMin'), isNull); // o card já tem o tempo
      expect(c.selected, 4);
      expect(c.payload(), [
        {'at': at(11, 35), 'time': at(11, 35, 27), 'pickupAddress': 'Rua Granito, 337, Vila União, Guarulhos - SP'},
        {'at': at(10, 14), 'time': at(10, 17, 6), 'tripKm': 1.6},
        {'at': at(9, 48), 'time': at(9, 59, 6), 'price': 12.0},
        {'at': at(8, 31), 'create': true, 'price': 16.5},
      ]);
    });

    test('soma da lista e do Amigão: o que falta sai do valor ajustado e da corrida sem card', () async {
      final c = controller();
      await c.load(['a']);
      expect(c.listTotal, closeTo(73.5, 0.001));
      expect(c.cardTotal, closeTo(54.6, 0.001)); // 13,90 + 10,20 + 9,60 + 20,90
      expect(c.cardTotalAfter, closeTo(73.5, 0.001));
      c.toggle(c.items[2], c.items[2].change('price')!); // não aceitou o valor ajustado
      expect(c.cardTotalAfter, closeTo(71.1, 0.001));
    });

    test('aceitar uns e recusar outros; "Aceitar todos" marca também as duvidosas', () async {
      answer = {
        'items': [
          item(at(9, 0), 12.0, 'Rua Um, Centro', 'Rua Dois, Centro',
              of: card(at(9, 1), 30.0, pickup: 'Rua Um, 1', dropoff: 'Rua Dois, 2'),
              sure: false,
              note: 'Confira se é a mesma corrida.',
              changes: [change('price', 'Valor', 'R\$ 30,00', 'R\$ 12,00', 12.0, sure: false)]),
          (review()['items'] as List)[0],
        ],
      };
      final c = controller();
      await c.load(['a']);
      expect((c.proposals, c.selected, c.allOn), (2, 1, false));
      c.setAll(true);
      expect((c.selected, c.allOn), (2, true));
      c.toggle(c.items[1], c.items[1].changes.single);
      expect(c.payload().map((m) => m['at']), [at(9, 0)]);
      c.setAll(false);
      expect(c.payload(), isEmpty);
    });

    test('número informado pelo motorista: marcado como dele, refaz a rota e volta a perguntar se for desmarcado', () async {
      final c = controller();
      await c.load(['a']);
      final i = c.items[3];
      c.inform(i, i.asks.single, 'Avenida Aricanduva, 5555, Aricanduva, São Paulo - SP');
      await Future<void>.delayed(Duration.zero);
      expect(i.asks, isEmpty);
      expect(asked.last.$2, 'Avenida Aricanduva, 5555, Aricanduva, São Paulo - SP');
      expect(i.payload(), {
        'at': at(9, 11),
        'time': at(9, 15, 37),
        'dropoffAddress': 'Avenida Aricanduva, 5555, Aricanduva, São Paulo - SP',
        'dropoffAddressTyped': true,
      });
      // A rota (1,6 km) discorda dos 5 km do card: aparece, mas não vem marcada
      expect((i.change('tripKm')!.before, i.change('tripKm')!.on), ('5 km de viagem', false));
      // "Desmarcar todos" não joga fora o que ele digitou
      c.setAll(false);
      expect(i.change('dropoffAddress')!.on, isTrue);
      c.toggle(i, i.change('dropoffAddress')!);
      expect(i.asks.single.seen, startsWith('Avenida Aricanduva'));
      expect(i.changes, isEmpty);
    });

    test('corrida sem card: endereço e distância só entram se o card for criado', () async {
      answer = {
        'items': [
          item(at(8, 31), 16.5, 'Rua Um, 10, Centro', 'Rua Dois, 20, Centro', state: 'new', sure: false, changes: [
            change('create', 'Criar o card', null, 'R\$ 16,50 às 08:31', {'pickupAddress': 'Rua Um, 10, Centro', 'dropoffAddress': 'Rua Dois, 20, Centro'})
          ]),
        ],
      };
      final c = controller();
      await c.load(['a']);
      expect(c.items.single.payload(), {
        'at': at(8, 31), 'create': true, 'price': 16.5, 'pickupAddress': 'Rua Um, 10, Centro', 'dropoffAddress': 'Rua Dois, 20, Centro',
        'tripKm': 1.6, 'tripMin': 6,
      });
      c.toggle(c.items.single, c.items.single.change('create')!);
      expect(c.items.single.payload(), isNull);
      expect(c.selected, 0);
      expect(c.cardTotalAfter, 0);
    });

    test('recompensa na lista não é corrida: fora das somas e da rota; só acerta o valor do bônus no dia dele', () async {
      final bonus = DateTime(2026, 12, 20, 14, 47).millisecondsSinceEpoch;
      answer = {
        'items': [
          (review()['items'] as List)[0],
          {
            ...item(at(6, 56), 51.42, null, null, state: 'extra', of: {'time': bonus, 'acceptedAt': bonus, 'price': 51.22}, changes: [
              change('paid', 'Bônus de 20/12', 'R\$ 51,22', 'R\$ 51,42', 51.42)
            ]),
            'extra': 'Recompensa',
          },
        ],
      };
      final c = controller();
      await c.load(['a']);
      expect((c.rides, c.listTotal, c.cardTotalAfter, c.extrasTotal), (1, 13.9, 13.9, 51.42));
      expect(asked, isEmpty);
      expect(c.items[1].payload(), {'at': at(6, 56), 'time': bonus, 'paid': 51.42});
    });

    test('rota que falha não trava as outras e diz por quê', () async {
      final c = controller(reply: (from, to) => throw const RouteError('from_not_found', 'Não achei o endereço de embarque.'));
      await c.load(['a']);
      expect(c.routing, isFalse);
      expect(c.items[1].routeError, 'Não achei o endereço de embarque.');
      expect(c.items[1].change('tripKm'), isNull);
    });

    test('a leitura nova descarta a que estava no meio', () async {
      final slow = Completer<Map<String, Object?>>();
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'reviewList99') return {'items': <Object?>[], 'missing': <Object?>[], 'lost': (call.arguments as Map)['pages'].length};
        return (call.arguments as Map)['uri'] == 'lento' ? slow.future : {'ok': true, 'page': 'p'};
      });
      final c = controller();
      final first = c.load(['lento']);
      await c.load(['a', 'b']);
      slow.complete({'ok': true, 'page': 'velha'});
      await first;
      expect((c.lost, c.read, c.loading), (2, 2, false));
    });
  });

  group('tela', () {
    Future<Object?> open(WidgetTester tester, {List<String> uris = const ['a', 'b'], AppTheme theme = AppTheme.escuro, Size size = const Size(320, 640)}) async {
      Neon.apply(theme);
      addTearDown(() => Neon.apply(AppTheme.escuro));
      tester.view.physicalSize = size * 2;
      tester.view.devicePixelRatio = 2.0;
      addTearDown(() {
        tester.view.resetPhysicalSize();
        tester.view.resetDevicePixelRatio();
      });
      Object? result = 'aberta';
      await tester.pumpWidget(MaterialApp(
        theme: buildTheme(),
        home: Scaffold(
          body: Builder(
            builder: (context) => TextButton(
              onPressed: () async =>
                  result = await Navigator.of(context).push<int>(MaterialPageRoute(builder: (_) => List99Screen(uris: uris))),
              child: const Text('abrir'),
            ),
          ),
        ),
      ));
      await tester.tap(find.text('abrir'));
      await tester.pumpAndSettle();
      return () => result;
    }

    Future<void> show(WidgetTester tester, Finder f) async {
      await tester.scrollUntilVisible(f, 160, scrollable: find.byType(Scrollable).first);
      await tester.pumpAndSettle();
    }

    for (final theme in [AppTheme.escuro, AppTheme.claro]) {
      testWidgets('cabe em 320 px do começo ao fim (${theme.name})', (tester) async {
        answer = review(lost: 1, missing: [card(at(9, 6), 8.8, pickup: 'Rua Qualquer com um nome bem comprido, 1234, Jardim das Oliveiras')]);
        await open(tester, theme: theme);
        expect(find.text('5 corridas na lista'), findsOneWidget);
        expect(find.textContaining('Uma corrida ficou de fora'), findsOneWidget);
        await show(tester, find.textContaining('Só no Amigão: 1 corrida'));
        expect(find.textContaining('Rua Qualquer'), findsOneWidget);
        expect(tester.takeException(), isNull);
      });
    }

    testWidgets('valor ajustado: o inicial riscado, seguido do valor da lista', (tester) async {
      await open(tester);
      final row = find.textContaining('R\$ 12,00', findRichText: true);
      await show(tester, find.textContaining('compensação pela espera'));
      final rich = tester.widgetList<RichText>(row).firstWhere((r) => r.text.toPlainText().contains('9,60'));
      expect(rich.text.toPlainText(), 'R\$ 9,60  R\$ 12,00');
      final spans = <(String, TextDecoration?)>[];
      rich.text.visitChildren((s) {
        if (s is TextSpan && (s.text ?? '').trim().isNotEmpty) spans.add((s.text!, s.style?.decoration));
        return true;
      });
      expect(spans, [('R\$ 9,60', TextDecoration.lineThrough), ('R\$ 12,00', null)]);
    });

    testWidgets('a linha inteira marca e desmarca, com alvo de 48 px; o rodapé conta e salva só o aceito', (tester) async {
      final result = await open(tester) as Object? Function();
      expect(find.text('Salvar 4 ajustes'), findsOneWidget);
      final row = find.ancestor(of: find.textContaining('rua e número do card'), matching: find.byType(Pressable));
      await show(tester, row);
      expect(tester.getSize(row).height, greaterThanOrEqualTo(48));
      await tester.tap(row);
      await tester.pumpAndSettle();
      expect(find.text('Salvar 3 ajustes'), findsOneWidget);
      await tester.tap(find.text('Salvar 3 ajustes'));
      await tester.pumpAndSettle();
      final sent = (calls.singleWhere((c) => c.method == 'applyList99').arguments as Map)['items'] as List;
      expect(sent.map((m) => (m as Map)['at']), [at(10, 14), at(9, 48), at(8, 31)]);
      expect(result(), 4); // 3 cards mudados + 1 criado
    });

    testWidgets('recompensa aparece à parte, com o dia em que ela conta', (tester) async {
      answer = {
        'items': [
          (review()['items'] as List)[0],
          {...item(at(6, 56), 51.42, null, null, state: 'extra', note: 'É o bônus de 20/12, que já conta no dia em que você o conquistou.'), 'extra': 'Recompensa'},
        ],
      };
      await open(tester);
      expect(find.text('1 corrida na lista'), findsOneWidget);
      expect(find.text('Fora desta soma: R\$ 51,42 em recompensas.'), findsOneWidget);
      await show(tester, find.textContaining('É o bônus de 20/12'));
      expect(find.text('06:56 · Recompensa'), findsOneWidget);
      expect(find.text('Bônus'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    testWidgets('aceitar todos e desmarcar todos', (tester) async {
      await open(tester);
      expect(find.text('Desmarcar todos'), findsOneWidget);
      await tester.tap(find.text('Desmarcar todos'));
      await tester.pumpAndSettle();
      expect(find.textContaining('Salvar'), findsNothing); // sem nada marcado, não há o que salvar
      await tester.tap(find.text('Aceitar todos'));
      await tester.pumpAndSettle();
      expect(find.text('Salvar 4 ajustes'), findsOneWidget);
    });

    testWidgets('endereço sem número na lista: pergunta, valida e entra como do motorista', (tester) async {
      await open(tester);
      final button = find.text('Informar o destino');
      await show(tester, button);
      expect(find.textContaining('Destino: endereço não lido no card, e a lista não mostra o número.'), findsOneWidget);
      expect(tester.getSize(find.ancestor(of: button, matching: find.byWidgetPredicate((w) => w is TextButton))).height, greaterThanOrEqualTo(48));
      await tester.tap(button);
      await tester.pumpAndSettle();
      expect(find.text('Na lista da 99: Avenida Aricanduva, Aricanduva, São Paulo - SP'), findsOneWidget);

      // Sem o número não passa na regra: a gaveta continua aberta, com a explicação
      checked = {'text': 'x', 'ok': false, 'kind': 'STREET_ONLY'};
      await tester.tap(find.text('Usar este endereço'));
      await tester.pumpAndSettle();
      expect(find.textContaining('Use o tipo da rua, o nome e o número'), findsOneWidget);

      checked = {'text': 'Avenida Aricanduva, 5555, Aricanduva, São Paulo - SP', 'ok': true, 'kind': 'NUMBERED'};
      await tester.enterText(find.widgetWithText(TextField, 'Número'), '5555');
      await tester.pumpAndSettle();
      expect(find.textContaining('Use o tipo da rua'), findsNothing);
      await tester.tap(find.text('Usar este endereço'));
      await tester.pumpAndSettle();
      expect((calls.lastWhere((c) => c.method == 'checkAddress').arguments as Map)['text'], 'Avenida Aricanduva, 5555, Aricanduva, São Paulo - SP');
      expect(find.text('Informar o destino'), findsNothing);
      expect(find.text('Salvar 5 ajustes'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    testWidgets('endereço sem número: diz se a lista mostra a mesma rua do card ou outra', (tester) async {
      Map<String, Object?> one(bool same) => {
            'items': [
              item(at(11, 35), 13.9, 'Rua Granito, Vila União, Guarulhos - SP', null,
                  of: card(at(11, 35, 27), 13.9, pickup: same ? 'Rua Granito, Vila União' : 'Rua Errada, 9, Centro'),
                  asks: [
                    {
                      'key': 'pickupAddress', 'seen': 'Rua Granito, Vila União, Guarulhos - SP', 'street': 'Rua Granito',
                      'rest': 'Vila União, Guarulhos - SP', 'current': same ? 'Rua Granito, Vila União' : 'Rua Errada, 9, Centro', 'same': same,
                    },
                  ]),
            ],
          };
      answer = one(true);
      await open(tester);
      expect(find.text('Embarque: a lista também não mostra o número. No card: Rua Granito, Vila União.'), findsOneWidget);
      expect(find.textContaining('outra rua'), findsNothing);
      await tester.pageBack();
      await tester.pumpAndSettle();
      answer = one(false);
      await tester.tap(find.text('abrir'));
      await tester.pumpAndSettle();
      expect(find.text('Embarque: a lista mostra outra rua, sem o número. No card: Rua Errada, 9, Centro.'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    // OCR real da lista de 21/12: "448 , Cidade São Mateus" (só o número) e "Hunnicutt, Vila Rio de Janeiro" (só o fim do nome)
    testWidgets('lista sem a rua inteira: não diz que a rua é outra', (tester) async {
      Map<String, Object?> one(String seen, String? current) => {
            'items': [
              item(at(9, 3), 8.8, 'Rua São José do Divino, Jardim Tiete, São Paulo - SP', seen,
                  of: card(at(9, 4), 8.8, dropoff: current),
                  asks: [
                    {'key': 'dropoffAddress', 'seen': seen, 'street': null, 'rest': seen.substring(seen.indexOf(',') + 1).trim(), 'current': current},
                  ]),
            ],
          };
      answer = one('448 , Cidade São Mateus, São Paulo - SP', 'R. São Manoel 3.');
      await open(tester);
      expect(find.text('Destino: a lista mostra só o número e o bairro, sem a rua. No card: R. São Manoel 3..'), findsNothing);
      expect(find.text('Destino: a lista mostra só o número e o bairro, sem a rua. No card: R. São Manoel 3.'), findsOneWidget);
      expect(find.textContaining('outra rua'), findsNothing);
      await tester.pageBack();
      await tester.pumpAndSettle();
      answer = one('Hunnicutt, Vila Rio de Janeiro, Guarulhos - SP', null);
      await tester.tap(find.text('abrir'));
      await tester.pumpAndSettle();
      expect(find.text('Destino: a lista mostra só parte do nome da rua, sem o número. No card: endereço não lido.'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    // Lista da Uber (21/12): sem número nos endereços; o card vazio fica com a rua e o número é opcional; km e tempo vêm da lista
    testWidgets('Uber: rua da lista no card vazio, número opcional, km da lista sem calcular rota', (tester) async {
      const seen = 'Estrada dos Moraes, Morros, Guarulhos - SP';
      answer = {
        'items': [
          {
            ...item(at(15, 12), 14.45, seen, 'Rua Anhumas, Morros, Guarulhos - SP',
                of: card(at(15, 13, 40), 14.45, tripKm: 1.63, tripMin: 6),
                changes: [
                  change('pickupAddress', 'Embarque', null, seen, seen, why: 'O card estava sem endereço. A Uber não mostra o número.'),
                  change('listTrip', 'Viagem', '1,9 km · 6 min', '1,63 km · 6 min', [1.63, 6], why: 'Distância e duração da viagem pela lista da Uber.'),
                ],
                asks: [
                  {'key': 'pickupAddress', 'seen': seen, 'street': 'Estrada dos Moraes', 'rest': 'Morros, Guarulhos - SP', 'current': null,
                    'optional': true, 'app': 'Uber'},
                ]),
            'app': 'Uber',
            'listKm': 1.63,
          },
        ],
        'apps': ['Uber'],
      };
      await open(tester);
      expect(find.text('Conferir com a lista'), findsOneWidget);
      expect(find.text('Na Uber'), findsOneWidget);
      expect(find.text('Embarque: a Uber não mostra o número. Se quiser, informe.'), findsOneWidget);
      expect(find.text('Informar o embarque'), findsOneWidget);
      // A distância é a da lista: nenhuma rota calculada
      expect(calls.where((c) => c.method == 'routeDistance'), isEmpty);
      expect(find.text('Salvar 2 ajustes'), findsOneWidget);
      await show(tester, find.text('Informar o embarque'));
      await tester.tap(find.text('Informar o embarque'));
      await tester.pumpAndSettle();
      expect(find.text('Na lista da Uber: $seen'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    testWidgets('inDrive: hora do fim, total da lista sem a taxa e o aviso', (tester) async {
      answer = {
        'items': [
          {...item(at(7, 31), 23.73, 'Rua Samuel Libório de Ávila, 419', 'Rua Pauapixuna', of: card(at(7, 10), 24)), 'app': 'inDrive'},
          {...item(at(16, 4), 9.5, 'Rua A, 1', 'Rua B, 2', of: card(at(16, 4), 9.5)), 'app': '99'},
        ],
        'apps': ['inDrive', '99'],
      };
      await open(tester);
      expect(find.text('Na lista'), findsOneWidget);
      expect(find.textContaining('A lista do inDrive mostra o valor já sem a taxa de 1%'), findsOneWidget);
      expect(find.text('inDrive · fim às 07:31 · aceita às 07:10'), findsOneWidget);
      expect(find.text('99 · 16:04'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    testWidgets('falha ao salvar: avisa, e nada do que foi marcado se perde', (tester) async {
      saveError = true;
      await open(tester);
      await tester.tap(find.text('Salvar 4 ajustes'));
      await tester.pumpAndSettle();
      expect(find.text('Não foi possível salvar. Nada foi alterado.'), findsOneWidget);
      expect(find.text('Salvar 4 ajustes'), findsOneWidget);
    });

    testWidgets('nenhum print lido é erro com o motivo; print sem corrida é vazio com a saída', (tester) async {
      print = (_) => {'ok': false, 'message': 'O leitor de texto ainda está sendo baixado.'};
      await open(tester);
      expect(find.text('Não consegui ler os prints'), findsOneWidget);
      expect(find.text('O leitor de texto ainda está sendo baixado.'), findsOneWidget);
      print = (_) => {'ok': true, 'page': 'p'};
      answer = {'items': <Object?>[], 'missing': <Object?>[], 'lost': 0};
      await tester.tap(find.text('Tentar de novo'));
      await tester.pumpAndSettle();
      expect(find.text('Nenhuma corrida nestes prints'), findsOneWidget);
      answer = review();
      await tester.tap(find.text('Escolher outros prints'));
      await tester.pumpAndSettle();
      expect(find.text('5 corridas na lista'), findsOneWidget);
    });

    testWidgets('falha inesperada na comparação: erro com "Tentar de novo"', (tester) async {
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'reviewList99') throw PlatformException(code: 'list_error', message: 'boom');
        return {'ok': true, 'page': 'p'};
      });
      await open(tester);
      expect(find.text('Não foi possível carregar'), findsOneWidget);
      expect(find.text('Tentar de novo'), findsOneWidget);
    });
  });
}
