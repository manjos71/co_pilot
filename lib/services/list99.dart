import 'package:flutter/foundation.dart';

import '../bridge.dart';

/// Conferência dos cards com os prints da lista de corridas da 99 (pedido de 21/12), da Uber e do inDrive (v1.5.146): o que cada
/// corrida propõe e o que o motorista aceita. Nada é gravado antes de "Salvar".

/// "a Uber", "o inDrive", "a 99".
String theApp(String app) => app == 'inDrive' ? 'o inDrive' : 'a $app';

/// "da Uber", "do inDrive", "da 99".
String ofApp(String app) => app == 'inDrive' ? 'do inDrive' : 'da $app';

/// Uma mudança proposta para o card. [on] = marcada para salvar.
class List99Change {
  List99Change({
    required this.key,
    required this.label,
    this.before,
    required this.after,
    required this.why,
    required this.on,
    this.value,
    this.typed = false,
    this.ask,
  });

  factory List99Change.fromMap(Map m) => List99Change(
        key: m['key'] as String,
        label: (m['label'] as String?) ?? '',
        before: m['before'] as String?,
        after: (m['after'] as String?) ?? '',
        why: (m['why'] as String?) ?? '',
        on: m['sure'] == true,
        value: m['value'],
      );

  /// 'price', 'pickupAddress', 'dropoffAddress', 'minutes', 'done', 'create', 'paid' (bônus), 'listTrip' (km e tempo da lista da
  /// Uber) ou, da rota, 'tripKm' e 'tripMin'.
  final String key;
  final String label;
  final String? before;
  final String after;
  final String why;
  final Object? value;

  /// Endereço em que o motorista informou o número: é dele, e nenhuma leitura o troca.
  final bool typed;

  /// A pergunta que este endereço respondeu: volta se ele for desmarcado.
  final List99Ask? ask;
  bool on;

  bool get isAddress => key == 'pickupAddress' || key == 'dropoffAddress';
  bool get isRoute => key == 'tripKm' || key == 'tripMin';
}

/// Endereço que a lista mostra sem o número: só entra se o motorista informar.
class List99Ask {
  const List99Ask(
      {required this.key, required this.seen, this.street, this.rest, this.current, this.same = false, this.optional = false, this.app = '99'});
  factory List99Ask.fromMap(Map m) => List99Ask(
        key: m['key'] as String,
        seen: (m['seen'] as String?) ?? '',
        street: m['street'] as String?,
        rest: m['rest'] as String?,
        current: m['current'] as String?,
        same: m['same'] == true,
        optional: m['optional'] == true,
        app: (m['app'] as String?) ?? '99',
      );
  final String key;
  final String seen;
  final String? street;
  final String? rest;
  final String? current;

  /// O card já tem a mesma rua, também sem o número.
  final bool same;

  /// A rua da lista já entrou no card (que estava sem endereço); o número é opcional, se o motorista souber.
  final bool optional;

  /// Plataforma da lista: '99', 'Uber' ou 'inDrive'.
  final String app;

  bool get pickup => key == 'pickupAddress';
  String get label => pickup ? 'Embarque' : 'Destino';
}

/// O card do Amigão, como está hoje.
class List99Card {
  List99Card.fromMap(Map m)
      : time = (m['time'] as num).toInt(),
        acceptedAt = (m['acceptedAt'] as num?)?.toInt() ?? (m['time'] as num).toInt(),
        price = (m['price'] as num?)?.toDouble() ?? 0,
        pickup = m['pickup'] as String?,
        dropoff = m['dropoff'] as String?,
        pickupOk = m['pickupOk'] == true,
        dropoffOk = m['dropoffOk'] == true,
        pickupAt = GeoPoint.of(m['pickupLat'], m['pickupLng']),
        dropoffAt = GeoPoint.of(m['dropoffLat'], m['dropoffLng']),
        tripKm = (m['tripKm'] as num?)?.toDouble() ?? 0,
        minutes = ((m['pickupMin'] as num?)?.toInt() ?? 0) + ((m['tripMin'] as num?)?.toInt() ?? 0);

  final int time;
  final int acceptedAt;
  final double price;
  final String? pickup;
  final String? dropoff;
  final bool pickupOk;
  final bool dropoffOk;
  final GeoPoint? pickupAt;
  final GeoPoint? dropoffAt;
  final double tripKm;
  final int minutes;
}

/// Corrida da lista, o card dela e o que muda.
class List99Item {
  List99Item.fromMap(Map m)
      : at = (m['at'] as num).toInt(),
        price = (m['price'] as num?)?.toDouble(),
        pickup = m['pickup'] as String?,
        dropoff = m['dropoff'] as String?,
        cash = m['cash'] as bool?,
        canceled = m['canceled'] == true,
        extra = m['extra'] as String?,
        state = (m['state'] as String?) ?? 'card',
        sure = m['sure'] == true,
        note = m['note'] as String?,
        app = (m['app'] as String?) ?? '99',
        listKm = (m['listKm'] as num?)?.toDouble(),
        card = m['card'] is Map ? List99Card.fromMap(m['card'] as Map) : null,
        changes = [for (final c in (m['changes'] as List?) ?? const []) List99Change.fromMap(c as Map)],
        asks = [for (final a in (m['asks'] as List?) ?? const []) List99Ask.fromMap(a as Map)];

  final int at;
  final double? price;
  final String? pickup;
  final String? dropoff;
  final bool? cash;
  final bool canceled;

  /// Linha que não é corrida ("Recompensa"): fora das somas, porque o bônus conta no dia em que foi conquistado.
  final String? extra;
  bool get inTotals => !canceled && extra == null;

  /// 'card', 'new' (sem card), 'archived' (já nos ganhos do mês), 'running' ou 'extra'.
  final String state;
  final bool sure;
  final String? note;

  /// Plataforma da lista: '99', 'Uber' ou 'inDrive'.
  final String app;

  /// Distância da viagem que a própria lista mostra (Uber): dispensa o cálculo pela rota.
  final double? listKm;
  final List99Card? card;
  final List<List99Change> changes;
  final List<List99Ask> asks;

  /// Falha do cálculo da rota, em palavras; null = nada a dizer.
  String? routeError;

  List99Change? change(String key) {
    for (final c in changes) {
      if (c.key == key) return c;
    }
    return null;
  }

  bool get creates => change('create')?.on ?? false;

  /// A corrida sem card só leva endereço e distância se o motorista quiser criar o card.
  bool get usable => card != null || creates;

  /// Mudanças que vão ser gravadas.
  List<List99Change> get accepted => usable ? changes.where((c) => c.on).toList() : const [];

  bool get matches => changes.isEmpty && asks.isEmpty && card != null && note == null;

  /// Valor do card com o que está marcado; null = não entra na soma.
  double? get cardValueAfter {
    final p = change('price');
    if (card != null) return p != null && p.on ? (p.value as num).toDouble() : card!.price;
    return creates ? price : null;
  }

  /// Endereço que o card vai ter com o que está marcado, se servir para calcular a rota.
  String? finalAddress(String key) {
    final c = change(key);
    if (c != null && c.on) return c.after;
    if (card == null) return (change('create')?.value as Map?)?[key] as String?;
    final pickup = key == 'pickupAddress';
    return (pickup ? card!.pickupOk : card!.dropoffOk) ? (pickup ? card!.pickup : card!.dropoff) : null;
  }

  /// Coordenada exata do trecho; não serve se o motorista está pondo outro endereço.
  GeoPoint? finalPoint(String key) =>
      card == null || (change(key)?.typed ?? false) ? null : (key == 'pickupAddress' ? card!.pickupAt : card!.dropoffAt);

  /// A distância precisa da rota? Card sem km, corrida nova, ou endereço que entrou no lugar de um vazio ou errado.
  bool get needsRoute {
    if (!usable || !inTotals || (listKm ?? 0) > 0) return false;
    if (card == null || card!.tripKm <= 0) return true;
    return changes.any((c) => c.isAddress && c.on && (c.before == null || c.typed));
  }

  /// O que vai para o card; null = nada marcado.
  Map<String, dynamic>? payload() {
    final on = accepted;
    if (on.isEmpty) return null;
    final m = <String, dynamic>{'at': at, if (card != null) 'time': card!.time};
    for (final c in on) {
      if (c.key == 'create') {
        m['create'] = true;
        m['price'] = price;
        (c.value as Map?)?.forEach((k, v) => m.putIfAbsent(k.toString(), () => v));
        continue;
      }
      m[c.key] = c.value;
      if (c.typed) m['${c.key}Typed'] = true;
    }
    return m;
  }
}

/// Corrida concluída no Amigão que não apareceu nos prints.
typedef List99Missing = ({int at, double price, String? pickup, String? dropoff});

typedef RouteCalc = Future<RouteInfo> Function(String from, String to, {GeoPoint? fromAt, GeoPoint? toAt});

/// Estado da tela: lê os prints um a um, compara com o histórico, propõe a distância pela rota e monta o que salvar.
class List99Controller extends ChangeNotifier {
  List99Controller({this.route = Native.routeDistance});
  final RouteCalc route;

  final List<List99Item> items = [];
  final List<List99Missing> missing = [];

  /// Corridas cuja data não apareceu em nenhum print.
  int lost = 0;

  /// Plataformas das listas lidas ('99', 'Uber', 'inDrive').
  final List<String> apps = [];

  /// Prints lidos e escolhidos; [failed] = os que não deram para ler, com o motivo do último.
  int read = 0, total = 0, failed = 0;
  String? failure;
  bool loading = false;
  bool routing = false;
  Object? error;
  bool _dead = false;
  int _run = 0;
  final _routes = <String, RouteInfo?>{};
  final _routeErrors = <String, String>{};

  @override
  void dispose() {
    _dead = true;
    super.dispose();
  }

  void _notify() {
    if (!_dead) notifyListeners();
  }

  /// Lê os [uris] e monta as propostas. Uma leitura nova descarta a anterior.
  Future<void> load(List<String> uris) async {
    final run = ++_run;
    items.clear();
    missing.clear();
    apps.clear();
    lost = 0;
    read = 0;
    failed = 0;
    failure = null;
    error = null;
    total = uris.length;
    loading = true;
    _notify();
    try {
      final pages = <String>[];
      for (final u in uris) {
        final r = await Native.readListPrint(u);
        if (_dead || run != _run) return;
        if (r['ok'] == true) {
          pages.add(r['page'] as String);
        } else {
          failed++;
          failure = r['message'] as String?;
        }
        read++;
        _notify();
      }
      if (pages.isNotEmpty) {
        final m = await Native.reviewList99(pages);
        if (_dead || run != _run) return;
        setReview(m);
      }
      loading = false;
      _notify();
      await updateRoutes();
    } catch (e) {
      if (run != _run) return;
      error = e;
      loading = false;
      _notify();
    }
  }

  /// Resultado da comparação nativa.
  void setReview(Map m) {
    items
      ..clear()
      ..addAll([for (final i in (m['items'] as List?) ?? const []) List99Item.fromMap(i as Map)]);
    missing
      ..clear()
      ..addAll([
        for (final c in (m['missing'] as List?) ?? const [])
          (
            at: ((c as Map)['acceptedAt'] as num).toInt(),
            price: (c['price'] as num?)?.toDouble() ?? 0,
            pickup: c['pickup'] as String?,
            dropoff: c['dropoff'] as String?,
          )
      ]);
    lost = (m['lost'] as num?)?.toInt() ?? 0;
    apps
      ..clear()
      ..addAll([for (final a in (m['apps'] as List?) ?? const []) a as String]);
  }

  // ------------------------------------------------------------------ marcar e desmarcar

  Iterable<List99Change> get _all => items.expand((i) => i.changes);
  int get proposals => _all.length;

  /// Mudanças que vão ser gravadas, e em quantas corridas.
  int get selected => items.fold(0, (n, i) => n + i.accepted.length);
  int get selectedRides => items.where((i) => i.accepted.isNotEmpty).length;
  bool get allOn => proposals > 0 && _all.every((c) => c.on);

  /// Todas marcadas são só as que o motorista digitou: não há o que desmarcar.
  bool get onlyTyped => _all.every((c) => c.typed);

  void toggle(List99Item i, List99Change c) {
    c.on = !c.on;
    if (c.ask != null && !c.on) {
      i.changes.remove(c);
      i.asks.add(c.ask!);
    }
    _notify();
    if (c.isAddress || c.key == 'create') updateRoutes();
  }

  /// "Aceitar todos" (e desmarcar todos), inclusive as duvidosas.
  void setAll(bool on) {
    for (final i in items) {
      // Endereço que o motorista digitou não se perde no "Desmarcar todos"
      for (final c in i.changes) {
        c.on = on || c.typed;
      }
    }
    _notify();
    updateRoutes();
  }

  /// Endereço informado pelo motorista (o número que a lista não mostra, ou o nome do lugar): já vem marcado.
  void inform(List99Item i, List99Ask a, String address) {
    i.changes.removeWhere((c) => c.key == a.key);
    i.changes.add(List99Change(
      key: a.key,
      label: a.label,
      before: a.current,
      after: address,
      why: 'Informado por você: nenhuma leitura troca este endereço.',
      on: true,
      value: address,
      typed: true,
      ask: a,
    ));
    i.asks.remove(a);
    _notify();
    updateRoutes();
  }

  List<Map<String, dynamic>> payload() => [for (final i in items) if (i.payload() case final m?) m];

  // ------------------------------------------------------------------ somas

  /// Total da lista (sem as canceladas e as recompensas) e do Amigão para as mesmas corridas: hoje e com o que está marcado. A
  /// corrida sem valor no print (coberto pelo botão da 99) fica fora das duas somas.
  Iterable<List99Item> get _summed => items.where((i) => i.inTotals && i.price != null);
  double get listTotal => _summed.fold(0, (s, i) => s + (i.price ?? 0));
  double get cardTotal => _summed.fold(0, (s, i) => s + (i.card?.price ?? 0));
  double get cardTotalAfter => _summed.fold(0, (s, i) => s + (i.cardValueAfter ?? 0));
  double get extrasTotal => items.where((i) => i.extra != null).fold(0, (s, i) => s + (i.price ?? 0));
  int get rides => items.where((i) => i.extra == null).length;

  // ------------------------------------------------------------------ distância pela rota

  static String kmText(double v) => v.toStringAsFixed(1).replaceAll('.', ',').replaceAll(RegExp(r',0$'), '');

  String? _routeKey(List99Item i) {
    if (!i.needsRoute) return null;
    final from = i.finalAddress('pickupAddress'), to = i.finalAddress('dropoffAddress');
    final a = i.finalPoint('pickupAddress'), b = i.finalPoint('dropoffAddress');
    if ((from == null && a == null) || (to == null && b == null)) return null;
    return '${a?.lat},${a?.lng}|$from>${b?.lat},${b?.lng}|$to';
  }

  /// Propõe a distância (e o tempo, se o card não tem) pela rota entre os dois endereços que o card vai ter. Refeita quando o
  /// motorista marca, desmarca ou informa um endereço. Uma consulta de cada vez.
  Future<void> updateRoutes() async {
    for (final i in items) {
      _applyRoute(i);
    }
    _notify();
    if (routing) return;
    routing = true;
    _notify();
    try {
      while (!_dead) {
        List99Item? next;
        String? key;
        for (final i in items) {
          final k = _routeKey(i);
          if (k != null && !_routes.containsKey(k)) {
            next = i;
            key = k;
            break;
          }
        }
        if (next == null || key == null) break;
        try {
          _routes[key] = await route(next.finalAddress('pickupAddress') ?? '', next.finalAddress('dropoffAddress') ?? '',
              fromAt: next.finalPoint('pickupAddress'), toAt: next.finalPoint('dropoffAddress'));
        } catch (e) {
          _routes[key] = null;
          _routeErrors[key] = e is RouteError ? e.message : 'Não foi possível calcular a rota agora.';
        }
        for (final i in items) {
          _applyRoute(i);
        }
        _notify();
      }
    } finally {
      routing = false;
      _notify();
    }
  }

  /// Troca as propostas de distância e tempo de [i] pelas da rota atual; a escolha do motorista (marcada ou não) fica.
  void _applyRoute(List99Item i) {
    final key = _routeKey(i);
    final r = key == null ? null : _routes[key];
    i.routeError = key == null ? null : _routeErrors[key];
    final old = {for (final c in i.changes.where((c) => c.isRoute)) c.key: c};
    i.changes.removeWhere((c) => c.isRoute);
    if (r == null) return;
    void put(String k, String label, String? before, String after, String why, Object value, bool sure) => i.changes.add(List99Change(
          key: k,
          label: label,
          before: before,
          after: after,
          why: why,
          value: value,
          on: old[k]?.after == after ? old[k]!.on : sure,
        ));
    final km = i.card?.tripKm ?? 0;
    if (km <= 0) {
      put('tripKm', 'Distância', null, '${kmText(r.km)} km de viagem', 'Rota de carro do embarque ao destino.', r.km, true);
    } else if ((r.km - km).abs() > (km * 0.4 > 2 ? km * 0.4 : 2)) {
      put('tripKm', 'Distância', '${kmText(km)} km de viagem', '${kmText(r.km)} km de viagem', 'A rota entre os endereços dá outra distância: confira.',
          r.km, false);
    }
    if ((i.card?.minutes ?? 0) <= 0 && i.change('minutes') == null && r.min > 0) {
      put('tripMin', 'Tempo', null, '${r.min} min de viagem', 'Tempo da rota, sem trânsito e sem o deslocamento até o embarque.', r.min, i.card == null);
    }
  }
}
