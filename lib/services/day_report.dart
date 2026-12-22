import '../bridge.dart';
import '../widgets/chart_view.dart';

/// Retrato do dia de trabalho a partir do histórico: corridas concluídas (início + fim, sem cancelamento), aceitas
/// que não começaram, canceladas, ofertas só lidas, jornada (início e fim) e a série de R$/h ao longo dela.
/// É a base do contexto da IA, do resumo salvo em texto e do gráfico R$/h.
class DayReport {
  DayReport._(this.day, this.records, this.now, [this.bonuses = const [], this.from, this.to]);

  /// Dia do relatório; num período ("de ontem às 18h até agora"), o dia em que ele começa.
  final DateTime day;

  /// Período pedido (início e fim); null = o dia inteiro.
  final DateTime? from;
  final DateTime? to;
  bool get isRange => from != null;
  final List<OfferRecord> records; // do dia, sem bônus
  /// Recompensas/bônus da plataforma no dia (cards de bônus). Antes ficavam de fora e o assistente dava a 99 abaixo
  /// do que ela pagou (22/11: R\$ 44,07 de recompensas).
  final List<OfferRecord> bonuses;
  final DateTime now;

  static const platforms = ['Uber', '99', 'inDrive'];

  /// Odômetro parcial DO TURNO (zerado no começo do turno) dito no Chat: "odômetro 100", "odômetro parcial 200 km",
  /// "odômetro do turno 85,5". O número já são os km rodados no turno. O parcial do abastecimento não passa por aqui
  /// (fica só na gaveta de abastecimento) e o odômetro total do carro não é usado.
  static final odoShiftRe = RegExp(
      r'od[ôo]metro(?:\s+(?:parcial|do turno|de hoje|atual|agora))*\s*(?:é|e|:|=|em|marca|marcando|est[aá])?\s*'
      r'(\d{1,4}(?:[.,]\d{1,2})?)\s*(?:km)?\b',
      caseSensitive: false);

  static double? odometerShiftFrom(String q) {
    final m = odoShiftRe.firstMatch(q);
    return m == null ? null : double.tryParse(m.group(1)!.replaceAll(',', '.'));
  }

  /// Leituras do odômetro do turno (Assistente) e custo/km das Configurações: carregadas pelo app ao abrir o Assistente.
  static List<OdometerReading> odometer = const [];
  static double perKmSetting = 0;

  static DayReport build(List<OfferRecord> history, {DateTime? day, DateTime? now}) {
    final n = now ?? DateTime.now();
    final d = day ?? DateTime(n.year, n.month, n.day);
    final start = DateTime(d.year, d.month, d.day).millisecondsSinceEpoch;
    final end = start + 24 * 3600 * 1000;
    final recs = history.where((o) => o.time >= start && o.time < end && !o.isBonus).toList()
      ..sort((a, b) => a.time.compareTo(b.time));
    final bonus = history.where((o) => o.time >= start && o.time < end && o.isBonus).toList();
    return DayReport._(DateTime(d.year, d.month, d.day), recs, n, bonus)
      .._odoCarry = _lastEnd(history.where((o) => o.time < start && !o.isBonus))
      .._previousDay = () => build(history, day: DateTime(d.year, d.month, d.day - 1), now: n);
  }

  /// Fim (ms) da última corrida executada em [records]; 0 sem nenhuma.
  static int _lastEnd(Iterable<OfferRecord> records) {
    var last = 0;
    for (final o in records) {
      if (o.tripStartedAt == null && o.tripEndedAt == null) continue;
      final e = o.tripEndedAt ?? o.canceledAt ?? 0;
      if (e > last) last = e;
    }
    return last;
  }

  /// Até quando foi o trabalho do dia anterior (ms), se passou da meia-noite: as leituras do odômetro até ali são dele.
  int _odoCarry = 0;

  DayReport Function()? _previousDay;

  /// De onde a 1ª sessão do dia continua o odômetro: o fim da última sessão do dia anterior, quando o trabalho dele
  /// passou da meia-noite (o odômetro não foi zerado). Null = a 1ª começa em 0.
  double? get odoInitial {
    if (from != null || _odoCarry <= day.millisecondsSinceEpoch || _previousDay == null) return null;
    final ss = _previousDay!().odoSessions;
    return ss.isEmpty ? null : ss.last.end?.km;
  }

  /// Relatório de um período qualquer (ex.: turno que vira a noite: de ontem às 18h até agora).
  static DayReport buildRange(List<OfferRecord> history, DateTime from, DateTime to, {DateTime? now}) {
    final n = now ?? DateTime.now();
    final start = from.millisecondsSinceEpoch, end = to.millisecondsSinceEpoch;
    final recs = history.where((o) => o.time >= start && o.time < end && !o.isBonus).toList()
      ..sort((a, b) => a.time.compareTo(b.time));
    final bonus = history.where((o) => o.time >= start && o.time < end && o.isBonus).toList();
    return DayReport._(DateTime(from.year, from.month, from.day), recs, n, bonus, from, to);
  }

  /// Turnos: corridas executadas em sequência, separados por [gapHours] ou mais sem corrida, sem ligar para a
  /// meia-noite (ex.: sáb 20:05 → dom 02:10). Do mais antigo ao mais recente; o em andamento termina agora.
  static List<({DateTime from, DateTime to})> shifts(List<OfferRecord> history, {double gapHours = 4, DateTime? now}) {
    final n = (now ?? DateTime.now()).millisecondsSinceEpoch;
    final spans = <(int, int)>[];
    for (final o in history) {
      if (o.isBonus || (o.tripStartedAt == null && o.tripEndedAt == null)) continue;
      final st = o.travelStartAt ?? o.acceptedAt ?? o.tripStartedAt ?? o.time;
      final en = o.tripEndedAt ?? o.canceledAt ?? (o.isInProgress ? n : (o.tripStartedAt ?? st));
      spans.add((st, en < st ? st : en));
    }
    spans.sort((a, b) => a.$1.compareTo(b.$1));
    final gap = (gapHours * 3600000).round();
    final out = <({DateTime from, DateTime to})>[];
    int? from, to;
    for (final (st, en) in spans) {
      if (from != null && st - to! >= gap) {
        out.add((from: DateTime.fromMillisecondsSinceEpoch(from), to: DateTime.fromMillisecondsSinceEpoch(to)));
        from = null;
      }
      if (from == null) {
        from = st;
        to = en;
      } else if (en > to!) {
        to = en;
      }
    }
    if (from != null) out.add((from: DateTime.fromMillisecondsSinceEpoch(from), to: DateTime.fromMillisecondsSinceEpoch(to!)));
    return out;
  }

  /// Relatório que a pergunta pede: o período ("de ontem às 18h até agora") ou o dia citado (sem data, hoje).
  static DayReport forQuestion(List<OfferRecord> history, String q, {DateTime? now}) {
    final n = now ?? DateTime.now();
    final r = rangeFromQuestion(q, n);
    if (r != null) return buildRange(history, r.from, r.to, now: n);
    return build(history, day: dateFromQuestion(q, n), now: n);
  }

  /// Período pedido na pergunta: "ontem às 18h até agora", "desde ontem 18:30", "de hoje a partir das 6 até o momento".
  /// O início é ontem/hoje na hora citada; o fim é agora. Null = a pergunta não pede um período.
  static ({DateTime from, DateTime to})? rangeFromQuestion(String q, DateTime now) {
    final l = q.toLowerCase();
    final m = RegExp(r'\b(anteontem|ontem|hoje)\b\D{0,25}?\b(\d{1,2})(?:\s*(?::|h)\s*(\d{2}))?(?!\s*[/\d])').firstMatch(l);
    if (m == null) return null;
    if (!RegExp(r'at[ée]|agora|momento|desde|a partir').hasMatch(l)) return null;
    final h = int.parse(m.group(2)!), min = int.tryParse(m.group(3) ?? '') ?? 0;
    if (h > 23 || min > 59) return null;
    final back = switch (m.group(1)) { 'anteontem' => 2, 'ontem' => 1, _ => 0 };
    final d = DateTime(now.year, now.month, now.day - back, h, min);
    if (!d.isBefore(now)) return null;
    return (from: d, to: now);
  }

  /// "22/11" ou, num período, "22/11 18:00 até 23/11 02:15".
  String get periodLabel {
    String dm(DateTime t) => '${t.day.toString().padLeft(2, '0')}/${t.month.toString().padLeft(2, '0')}';
    if (!isRange) return dm(day);
    return '${dm(from!)} ${hhmm(from!)} até ${dm(to!)} ${hhmm(to!)}';
  }

  /// Minutos desde a meia-noite do [day] (num período que passa da meia-noite, depois das 24h continua contando).
  double _min(DateTime t) => t.difference(day).inMinutes.toDouble();

  /// Data pedida na pergunta ("ontem", "anteontem", "22/11", "22/11/2026", "dia 22", "22 de novembro", "domingo").
  /// Null = nenhuma data (vale hoje). Nunca devolve data futura.
  static DateTime? dateFromQuestion(String q, DateTime now) {
    final l = q.toLowerCase();
    final today = DateTime(now.year, now.month, now.day);
    if (RegExp(r'\banteontem\b').hasMatch(l)) return today.subtract(const Duration(days: 2));
    if (RegExp(r'\bontem\b').hasMatch(l)) return today.subtract(const Duration(days: 1));
    DateTime fit(int d, int m, int? y) {
      var dt = DateTime(y ?? now.year, m, d);
      if (y == null && dt.isAfter(today)) dt = DateTime(now.year - 1, m, d);
      return dt;
    }
    final num = RegExp(r'\b(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?\b').firstMatch(l);
    if (num != null) {
      final d = int.parse(num.group(1)!), m = int.parse(num.group(2)!);
      var y = num.group(3) == null ? null : int.parse(num.group(3)!);
      if (y != null && y < 100) y += 2000;
      if (d >= 1 && d <= 31 && m >= 1 && m <= 12) return fit(d, m, y);
    }
    const months = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];
    final named = RegExp(r'\b(\d{1,2})\s+de\s+(jan|fev|mar|abr|mai|jun|jul|ago|set|out|nov|dez)[a-zç]*').firstMatch(l);
    if (named != null) return fit(int.parse(named.group(1)!), months.indexOf(named.group(2)!) + 1, null);
    final dia = RegExp(r'\bdia\s+(\d{1,2})\b').firstMatch(l);
    if (dia != null) {
      final d = int.parse(dia.group(1)!);
      if (d >= 1 && d <= 31) {
        var dt = DateTime(now.year, now.month, d);
        if (dt.isAfter(today)) dt = DateTime(now.year, now.month - 1, d);
        return dt;
      }
    }
    const week = ['segunda', 'terça', 'quarta', 'quinta', 'sexta', 'sábado', 'domingo'];
    for (var i = 0; i < week.length; i++) {
      final w = week[i];
      final alt = w.replaceAll('ç', 'c').replaceAll('á', 'a');
      if (RegExp('\\b($w|$alt)\\b').hasMatch(l)) {
        var back = (now.weekday - (i + 1)) % 7;
        if (back == 0 && !l.contains('hoje')) back = 7; // "domingo" dito no domingo = o anterior
        return today.subtract(Duration(days: back));
      }
    }
    return null;
  }

  List<OfferRecord> get completed => records.where((o) => o.isCompleted).toList()
    ..sort((a, b) => (a.tripEndedAt ?? a.time).compareTo(b.tripEndedAt ?? b.time));
  List<OfferRecord> get accepted => records.where((o) => o.accepted).toList();
  List<OfferRecord> get canceled => records.where((o) => o.accepted && o.isCanceled).toList();
  List<OfferRecord> get inProgress => records.where((o) => o.isInProgress).toList();
  List<OfferRecord> get acceptedNotStarted =>
      records.where((o) => o.accepted && !o.isCanceled && o.tripStartedAt == null && o.tripEndedAt == null).toList();
  List<OfferRecord> get readOnly => records.where((o) => !o.accepted && !o.manual).toList();

  /// Ganho das corridas = valor PAGO AO MOTORISTA (no inDrive, tarifa − taxa de serviço; Uber/99 já são líquidos).
  double get revenue => completed.fold(0.0, (a, o) => a + o.netPrice);

  /// Tarifas cobradas do passageiro e taxas retidas pela plataforma (hoje só o inDrive mostra a tarifa cheia).
  double get grossRevenue => completed.fold(0.0, (a, o) => a + o.price);
  double get platformFees => grossRevenue - revenue;

  /// Recompensas/bônus do dia (cards de bônus).
  double get bonusTotal => bonuses.fold(0.0, (a, o) => a + o.price);
  double bonusOf(String p) => bonuses.where((o) => o.source.toLowerCase() == p.toLowerCase()).fold(0.0, (a, o) => a + o.price);

  /// Taxas de deslocamento das corridas CANCELADAS que a plataforma pagou (99, cancelamento julgado justo): são ganho.
  double get cancelFeeTotal => canceled.fold(0.0, (a, o) => a + o.cancelFee);
  double cancelFeeOf(String p) => canceled.where((o) => o.source.toLowerCase() == p.toLowerCase()).fold(0.0, (a, o) => a + o.cancelFee);

  /// O que entra além das corridas concluídas (recompensas + taxas de deslocamento).
  double get extrasTotal => bonusTotal + cancelFeeTotal;
  double extrasOf(String p) => bonusOf(p) + cancelFeeOf(p);

  /// Ganho total = corridas concluídas + recompensas + taxas de deslocamento.
  double get totalEarnings => revenue + extrasTotal;

  /// "+ recompensas R$ X + deslocamento R$ Y" (só o que houver).
  String extrasText(String p) => [
        if (bonusOf(p) > 0) 'recompensas ${brl(bonusOf(p))}',
        if (cancelFeeOf(p) > 0) 'taxa de deslocamento de cancelamento ${brl(cancelFeeOf(p))}',
      ].join(' + ');

  /// Custo operacional das corridas concluídas (km da corrida × custo/km das Configurações).
  double get operatingCost => completed.fold(0.0, (a, o) => a + (o.operatingCost ?? 0));

  /// Pedágios pagos pelo motorista (lançados no card): saem do lucro líquido; o bruto não muda.
  double get tolls => completed.fold(0.0, (a, o) => a + o.toll);
  bool get hasCost => tolls > 0 || completed.any((o) => (o.operatingCost ?? 0) > 0);
  String get _costText => [
        if (operatingCost > 0) 'custo operacional ${brl(operatingCost)}',
        if (tolls > 0) 'pedágios ${brl(tolls)}',
      ].join(' + ');

  /// Corrida executada = passou do início (embarque ou deslocamento começou). Oferta só lida e aceite que não
  /// foi executada NÃO são trabalho: não entram no início da jornada nem nas pausas.
  bool _executed(OfferRecord o) => !o.isBonus && (o.tripStartedAt != null || o.tripEndedAt != null);

  /// Quando a execução começou: deslocamento (ou aceite) até o embarque.
  int _execStart(OfferRecord o) => o.travelStartAt ?? o.acceptedAt ?? o.tripStartedAt ?? o.time;

  /// Quando a execução terminou (agora, se ainda está em andamento).
  int _execEnd(OfferRecord o) => o.tripEndedAt ?? o.canceledAt ?? (o.isInProgress ? now.millisecondsSinceEpoch : o.tripStartedAt!);

  List<OfferRecord> get _executedRecords => records.where(_executed).toList();

  /// Início da jornada: início da primeira corrida executada.
  DateTime? get journeyStart {
    final ex = _executedRecords;
    if (ex.isEmpty) return null;
    final first = ex.map(_execStart).reduce((a, b) => a < b ? a : b);
    return DateTime.fromMillisecondsSinceEpoch(first);
  }

  /// Fim da jornada: fim da última corrida executada (agora, se há corrida em andamento).
  DateTime? get journeyEnd {
    final ex = _executedRecords;
    if (ex.isEmpty) return null;
    if (inProgress.isNotEmpty && (isRange ? !to!.isBefore(now.subtract(const Duration(minutes: 1))) : _sameDay(now))) return now;
    final last = ex.map(_execEnd).reduce((a, b) => a > b ? a : b);
    return DateTime.fromMillisecondsSinceEpoch(last);
  }

  bool _sameDay(DateTime t) => t.year == day.year && t.month == day.month && t.day == day.day;

  double get journeyHours {
    final s = journeyStart, e = journeyEnd;
    if (s == null || e == null) return 0;
    return e.difference(s).inSeconds / 3600.0;
  }

  /// Horas efetivamente em corrida (do deslocamento ao embarque até o fim, nas concluídas): na corrida aceita
  /// durante outra, o deslocamento começa no fim da anterior (sem contar duas vezes o mesmo tempo).
  double get rideHours => completed.fold(0.0, (a, o) {
        final from = o.travelStartAt ?? o.acceptedAt ?? o.tripStartedAt ?? o.time;
        return a + ((o.tripEndedAt ?? from) - from) / 3600000.0;
      });

  /// Horas em corrida sem contar duas vezes o tempo de corridas encadeadas (união dos intervalos das concluídas).
  double get busyHours {
    final iv = [
      for (final o in completed)
        if (o.tripEndedAt != null) [_execStart(o), o.tripEndedAt!]
    ]..sort((x, y) => x[0].compareTo(y[0]));
    var total = 0, s = -1, e = -1;
    for (final i in iv) {
      if (i[1] <= i[0]) continue;
      if (s < 0) {
        s = i[0];
        e = i[1];
      } else if (i[0] <= e) {
        if (i[1] > e) e = i[1];
      } else {
        total += e - s;
        s = i[0];
        e = i[1];
      }
    }
    if (s >= 0) total += e - s;
    return total / 3600000.0;
  }

  /// Aproveitamento: parte das horas trabalhadas (sem as pausas) em corrida, de 0 a 1. Null sem jornada.
  double? get rideShare => workHours > 0.05 ? (busyHours / workHours).clamp(0.0, 1.0) : null;

  /// Horas trabalhadas sem corrida (esperando oferta, sem contar as pausas).
  double get idleHours => (workHours - busyHours).clamp(0.0, double.infinity);

  /// "92% em corrida · 8% ocioso".
  String get rideShareText {
    final r = rideShare;
    if (r == null) return '-';
    final p = (r * 100).round();
    return '$p% em corrida · ${100 - p}% ocioso';
  }

  // ----------------------------------------------- odômetro do turno: km rodados de verdade (com os km sem passageiro)

  /// No relatório do dia, a janela do odômetro segue o trabalho, não a meia-noite (20/12: o fim da sessão que
  /// acabou às 00:06 sumia do dia e aparecia no dia seguinte).
  DateTime get _windowStart {
    if (from != null) return from!;
    final carried = DateTime.fromMillisecondsSinceEpoch(_odoCarry).add(const Duration(minutes: 1));
    return carried.isAfter(day) ? carried : day;
  }

  DateTime get _windowEnd {
    if (to != null) return to!;
    final midnight = day.add(const Duration(days: 1));
    final own = DateTime.fromMillisecondsSinceEpoch(_lastEnd(records)).add(const Duration(minutes: 1));
    return own.isAfter(midnight) ? own : midnight;
  }

  /// Leituras do odômetro do turno dentro do período.
  List<OdometerReading> get odoReadings =>
      [for (final r in odometer) if (!r.at.isBefore(_windowStart) && r.at.isBefore(_windowEnd)) r];

  /// Última leitura de FIM do período (a de início não diz quanto já rodou).
  OdometerReading? get odoLast {
    final ends = [for (final r in odoReadings) if (!r.isStart) r];
    return ends.isEmpty ? null : ends.last;
  }

  /// Odômetro de cada sessão (trechos entre pausas), com os km de cada grupo de sessões ([sessionOdometer]).
  List<SessionOdo> get odoSessions => sessionOdometer(sessions, odoReadings, initial: odoInitial);

  /// Km rodados no período pelo odômetro: a soma dos km das sessões. Sem sessões (sem corrida), as leituras de fim
  /// como antes: cada uma é o total desde que foi zerado; leitura menor que a anterior = zerou de novo.
  double? get odoKm {
    final ss = odoSessions;
    if (ss.isNotEmpty) {
      var k = 0.0;
      var any = false;
      for (final s in ss) {
        if (s.km != null && s.groupEnd) {
          k += s.km!;
          any = true;
        }
      }
      return any && k > 0 ? k : null;
    }
    final rs = [for (final r in odoReadings) if (!r.isStart) r];
    if (rs.isEmpty) return null;
    var done = 0.0, cur = 0.0;
    for (final r in rs) {
      if (r.km < cur) done += cur;
      cur = r.km;
    }
    final k = done + cur;
    return k > 0 ? k : null;
  }

  /// Odômetro por sessão. Regras (pedido de 17/12):
  /// - A 1ª sessão começa em 0 (ou em [initial], ver [odoInitial]), a menos que tenha leitura de início.
  /// - Sessão sem início continua de onde o odômetro parou (o último fim informado).
  /// - Um fim fecha todas as sessões abertas desde o último ponto conhecido: os km (fim − ponto) valem para o grupo
  ///   (ex.: 1ª sessão sem fim + fim só na 2ª → os km são das duas juntas).
  /// - Início informado recomeça a conta ali (as sessões abertas antes, sem fim, ficam sem km).
  /// - Fim menor que o ponto de partida = o odômetro foi zerado: os km são o próprio fim.
  /// Leitura de fim vale para a última sessão que começou antes dela; a de início, para a 1ª que termina depois. Pura.
  static List<SessionOdo> sessionOdometer(List<DaySession> sessions, List<OdometerReading> readings, {double? initial}) {
    if (sessions.isEmpty) return const [];
    const tol = Duration(minutes: 1);
    final starts = <int, OdometerReading>{}, ends = <int, OdometerReading>{};
    for (final r in readings) {
      if (r.isStart) {
        var i = sessions.indexWhere((s) => !s.end.add(tol).isBefore(r.at));
        if (i < 0) i = sessions.length - 1;
        starts[i] = r; // a mais recente vale
      } else {
        var i = sessions.lastIndexWhere((s) => !s.start.subtract(tol).isAfter(r.at));
        if (i < 0) i = 0;
        ends[i] = r;
      }
    }
    final out = <SessionOdo>[];
    double? anchor;
    var pending = <int>[];
    final km = <int, double>{};
    final groupOf = <int, List<int>>{};
    for (var i = 0; i < sessions.length; i++) {
      final st = starts[i], en = ends[i];
      if (st != null) {
        anchor = st.km;
        pending = [];
      } else if (i == 0) {
        anchor = initial ?? 0;
      }
      pending.add(i);
      if (en != null && anchor != null) {
        final k = en.km >= anchor ? en.km - anchor : en.km;
        final group = List<int>.of(pending);
        for (final j in group) {
          km[j] = k;
          groupOf[j] = group;
        }
        anchor = en.km;
        pending = [];
      }
    }
    for (var i = 0; i < sessions.length; i++) {
      final g = groupOf[i] ?? const <int>[];
      out.add(SessionOdo(
        index: i,
        session: sessions[i],
        start: starts[i],
        end: ends[i],
        km: km[i],
        group: g,
      ));
    }
    return out;
  }

  double get completedKm => completed.fold(0.0, (a, o) => a + o.totalKm);

  /// Corridas concluídas depois da última leitura do odômetro do turno: o motorista ainda não atualizou a leitura.
  List<OfferRecord> get ridesAfterOdo {
    final last = odoLast;
    if (last == null) return const [];
    return [for (final o in completed) if (o.tripEndedAt != null && o.tripEndedAt! > last.id) o];
  }

  /// Lembrete temporário: some quando chega uma leitura depois da última corrida.
  String? get odoReminder {
    final n = ridesAfterOdo.length;
    if (n == 0) return null;
    return '$n ${n == 1 ? 'corrida terminou' : 'corridas terminaram'} depois da última leitura do odômetro '
        '(${hhmm(odoLast!.at)}). Se quiser, atualize no Chat: "odômetro …".';
  }

  /// Km sem passageiro nem deslocamento de corrida (odômetro − km das corridas concluídas).
  double? get emptyKm => odoKm == null ? null : (odoKm! - completedKm).clamp(0.0, double.infinity);

  /// Custo/km: o das Configurações; sem ele, o que os cards concluídos usaram.
  double get perKmRate =>
      perKmSetting > 0 ? perKmSetting : (completedKm > 0 && operatingCost > 0 ? operatingCost / completedKm : 0);

  /// Custo do veículo pelos km do odômetro (todos os km rodados, não só os das corridas).
  double? get odoCost => odoKm == null || perKmRate <= 0 ? null : odoKm! * perKmRate;

  String get odometerText {
    final k = odoKm, last = odoLast;
    if (k == null || last == null) return 'sem leitura do odômetro do turno';
    return 'odômetro do turno ${k.toStringAsFixed(1)} km rodados (última leitura às ${hhmm(last.at)}); '
        '${completedKm.toStringAsFixed(1)} km nas corridas, ${emptyKm!.toStringAsFixed(1)} km sem passageiro '
        '(${(emptyKm! / k * 100).toStringAsFixed(0)}%)'
        '${odoCost == null ? '' : '; custo do veículo pelos km rodados ${brl(odoCost!)} (${brl(perKmRate)}/km)'}';
  }


  /// Pausa = intervalo de [pauseMinutes] min ou mais sem corrida executada. Vem de Ajustes (padrão 20 min).
  static int pauseMinutes = 20;

  /// Pausas do dia: intervalos de [pauseMinutes]+ min entre o fim de uma corrida executada e o início da próxima.
  /// Ofertas vistas e aceites sem execução não contam como trabalho, então não impedem a pausa.
  List<DayPause> get pauses {
    final busy = [
      for (final o in _executedRecords) [_execStart(o), _execEnd(o)]
    ]..sort((x, y) => x[0].compareTo(y[0]));
    if (busy.isEmpty) return const [];
    final out = <DayPause>[];
    var end = busy.first[1];
    for (final b in busy.skip(1)) {
      if (b[0] - end >= pauseMinutes * 60000) {
        out.add(DayPause(DateTime.fromMillisecondsSinceEpoch(end), DateTime.fromMillisecondsSinceEpoch(b[0])));
      }
      if (b[1] > end) end = b[1];
    }
    return out;
  }

  double get pauseHours => pauses.fold(0.0, (a, p) => a + p.hours);

  /// Sessões do dia: trechos de trabalho separados pelas pausas. Cada sessão tem as próprias horas e o próprio
  /// faturamento, então duas jornadas iguais separadas por uma pausa aparecem como duas sessões de mesmo R\$/h.
  List<DaySession> get sessions {
    final s = journeyStart, e = journeyEnd;
    if (s == null || e == null) return const [];
    final bounds = <DateTime>[s];
    final out = <DaySession>[];
    for (final p in pauses) {
      out.add(DaySession(bounds.last, p.start, const []));
      bounds.add(p.end);
    }
    out.add(DaySession(bounds.last, e, const []));
    // Cada corrida concluída cai na sessão em que terminou
    return [
      for (var i = 0; i < out.length; i++)
        DaySession(
          out[i].start,
          out[i].end,
          completed.where((o) {
            final t = DateTime.fromMillisecondsSinceEpoch(o.tripEndedAt!);
            // Corrida que termina exatamente no início da pausa conta na sessão anterior
            return !t.isBefore(out[i].start) && !t.isAfter(out[i].end);
          }).toList(),
        ),
    ];
  }


  /// Horas trabalhadas: jornada menos as pausas.
  double get workHours => (journeyHours - pauseHours).clamp(0.0, double.infinity);

  /// Horas trabalhadas do início da jornada até [t] (descontando as pausas já terminadas ou em curso).
  double _workedUntil(DateTime t) {
    final s = journeyStart;
    if (s == null) return 0;
    var h = t.difference(s).inSeconds / 3600.0;
    for (final p in pauses) {
      if (!p.start.isBefore(t)) continue;
      final pe = p.end.isBefore(t) ? p.end : t;
      h -= pe.difference(p.start).inSeconds / 3600.0;
    }
    return h;
  }

  /// R$/h TRABALHADO ao fim de cada corrida concluída: faturamento acumulado ÷ horas trabalhadas até ali (as pausas
  /// não entram — antes a linha "despencava" quando o motorista parava).
  List<MapEntry<DateTime, double>> get perHourSeries {
    if (journeyStart == null) return const [];
    var acc = 0.0;
    final out = <MapEntry<DateTime, double>>[];
    for (final o in completed) {
      acc += o.netPrice;
      final t = DateTime.fromMillisecondsSinceEpoch(o.tripEndedAt!);
      final h = _workedUntil(t);
      if (h <= 0) continue;
      out.add(MapEntry(t, acc / h));
    }
    return out;
  }

  static String hhmm(DateTime t) => '${t.hour.toString().padLeft(2, '0')}:${t.minute.toString().padLeft(2, '0')}';
  static String _ms(int? ms) => ms == null ? '-' : hhmm(DateTime.fromMillisecondsSinceEpoch(ms));
  static String brl(double v) => 'R\$ ${v.toStringAsFixed(2).replaceAll('.', ',')}';
  static String _pct(int a, int b) => b == 0 ? '-' : '${(100.0 * a / b).toStringAsFixed(0)}%';

  String _status(OfferRecord o) {
    if (o.isCompleted) return 'CONCLUÍDA';
    if (o.isCanceled) return 'CANCELADA';
    if (o.isInProgress) return 'EM ANDAMENTO';
    if (o.accepted) return 'ACEITA SEM INÍCIO (não é ganho)';
    return 'SÓ LIDA';
  }

  /// Contexto estruturado para a IA: tudo que ela precisa para responder qualquer pergunta sobre o dia.
  String toAiContext({List<OfferRecord>? history}) {
    final b = StringBuffer();
    final d = '${day.day.toString().padLeft(2, '0')}/${day.month.toString().padLeft(2, '0')}/${day.year}';
    b.writeln(isRange
        ? '[DADOS DO PERÍODO $periodLabel — agora ${hhmm(now)}. A pergunta é sobre este período (turno), não sobre um dia '
            'do calendário: "dia" nas linhas abaixo = este período. Faturamento = valor bruto, antes do custo operacional.]'
        : '[DADOS DO DIA $d — agora ${hhmm(now)}]');
    b.writeln('Definição: CONCLUÍDA (= "realizada"/"finalizada") = aceita, com início e fim (encerramento/pedido de avaliação), sem cancelamento. '
        'Corridas: só concluídas são ganhos; exceção: corrida CANCELADA com taxa de deslocamento paga pela plataforma — a '
        'taxa é ganho. Aceita sem início pode ter ido a outro motorista. "Só lida" = oferta vista na tela.');
    b.writeln('Jornada: início ${journeyStart == null ? '-' : hhmm(journeyStart!)}, fim ${journeyEnd == null ? '-' : hhmm(journeyEnd!)} '
        '(${journeyHours.toStringAsFixed(2)} h); horas em corrida ${rideHours.toStringAsFixed(2)} h.');
    b.writeln('Aproveitamento do tempo trabalhado (sem as pausas): $rideShareText — '
        '${busyHours.toStringAsFixed(2)} h em corrida (deslocamento ao embarque + viagem, sem contar duas vezes as '
        'encadeadas) e ${idleHours.toStringAsFixed(2)} h ocioso esperando oferta.');
    b.writeln('Odômetro parcial do turno (zerado no começo do turno; a leitura já são os km rodados): $odometerText. Quando houver km rodados pelo odômetro, '
        'use-os para o custo do veículo e o lucro (incluem os km sem passageiro).'
        '${odoReminder == null ? '' : ' ATENÇÃO: ${ridesAfterOdo.length} corrida(s) concluída(s) depois da última leitura — '
            'os km delas podem não estar no odômetro; lembre o motorista de atualizar.'}');
    b.writeln('Pausas ($pauseMinutes min ou mais sem corrida — o motorista parou; limite definido em Ajustes): '
        '${pauses.isEmpty ? 'nenhuma' : pauses.map((p) => '${hhmm(p.start)}–${hhmm(p.end)} (${p.label})').join(', ')}; '
        'horas trabalhadas (jornada − pausas) ${workHours.toStringAsFixed(2)} h; '
        'R\$/h trabalhado ${workHours > 0 ? brl(revenue / workHours) : '-'}. Em gráficos de R\$/h use as horas trabalhadas '
        'e marque as pausas no campo "pausas" do bloco grafico.');
    if (platformFees > 0.005) {
      b.writeln('Taxa de serviço do inDrive: as tarifas somam ${brl(grossRevenue)}, a plataforma reteve ${brl(platformFees)} '
          '(comissão + impostos) e foi PAGO AO MOTORISTA ${brl(revenue)} — use sempre o valor pago ao motorista como ganho. '
          'Uber e 99 já mostram o valor do motorista.');
    }
    b.writeln('Faturamento (concluídas): ${brl(revenue)} | R\$/h da jornada: '
        '${journeyHours > 0 ? brl(revenue / journeyHours) : '-'} | R\$/h em corrida: ${rideHours > 0 ? brl(revenue / rideHours) : '-'}');
    if (bonusTotal > 0) {
      b.writeln('Recompensas/bônus das plataformas: ${brl(bonusTotal)} '
          '(${platforms.where((p) => bonusOf(p) > 0).map((p) => '$p ${brl(bonusOf(p))}').join(', ')})');
    }
    if (cancelFeeTotal > 0) {
      b.writeln('Taxas de deslocamento de corridas canceladas (pagas pela plataforma, são ganho): ${brl(cancelFeeTotal)} '
          '(${platforms.where((p) => cancelFeeOf(p) > 0).map((p) => '$p ${brl(cancelFeeOf(p))}').join(', ')})');
    }
    if (extrasTotal > 0) {
      b.writeln('GANHO TOTAL do dia (corridas concluídas + recompensas + taxas de deslocamento): ${brl(totalEarnings)} — é o '
          'valor que a plataforma mostra em "Ganhos do dia". Ao falar de ganhos totais, use este valor.');
    }
    if (odoCost != null) {
      b.writeln('LUCRO PELO ODÔMETRO: ganho total ${brl(totalEarnings)} − custo do veículo pelos km rodados ${brl(odoCost!)}'
          '${tolls > 0 ? ' − pedágios ${brl(tolls)}' : ''} = ${brl(totalEarnings - odoCost! - tolls)}. Prefira este ao lucro '
          'pelos km das corridas (que não conta os km sem passageiro).');
    }
    if (hasCost) {
      b.writeln('Custos (concluídas): $_costText | Lucro líquido: ${brl(revenue - operatingCost - tolls)} '
          '(já calculado com o custo/km das Configurações; o motorista não precisa informar combustível)');
    }
    b.writeln('\n[POR PLATAFORMA] plataforma;lidas;aceitas;concluídas;canceladas;aceitas_sem_inicio;faturamento_corridas(pago_ao_motorista);recompensas;taxas_deslocamento_canceladas;ganho_total;km_concluídas;%concluídas_das_aceitas;custo_operacional;tarifas_cobradas;taxa_da_plataforma');
    for (final p in platforms) {
      bool m(OfferRecord o) => o.source.toLowerCase() == p.toLowerCase();
      final r = completed.where(m).toList();
      final acc = accepted.where(m).length;
      b.writeln('$p;${records.where(m).length};$acc;${r.length};${canceled.where(m).length};${acceptedNotStarted.where(m).length};'
          '${r.fold(0.0, (a, o) => a + o.netPrice).toStringAsFixed(2)};${bonusOf(p).toStringAsFixed(2)};${cancelFeeOf(p).toStringAsFixed(2)};'
          '${(r.fold(0.0, (a, o) => a + o.netPrice) + extrasOf(p)).toStringAsFixed(2)};${r.fold(0.0, (a, o) => a + o.totalKm).toStringAsFixed(1)};${_pct(r.length, acc)};'
          '${r.fold(0.0, (a, o) => a + (o.operatingCost ?? 0)).toStringAsFixed(2)};'
          '${r.fold(0.0, (a, o) => a + o.price).toStringAsFixed(2)};${r.fold(0.0, (a, o) => a + o.feeOwn).toStringAsFixed(2)}');
    }
    b.writeln('\n[CORRIDAS ACEITAS] plataforma;valor_pago_ao_motorista;tarifa;taxa_%;aceite;inicio;fim;km;min_previstos;situacao;embarque;destino;custo_operacional;taxa_deslocamento_paga');
    for (final o in accepted) {
      b.writeln('${o.source};${o.netPrice.toStringAsFixed(2)};${o.price.toStringAsFixed(2)};${o.feePct.toStringAsFixed(1)};${_ms(o.acceptedAt)};${_ms(o.tripStartedAt)};${_ms(o.tripEndedAt ?? o.canceledAt)};'
          '${o.totalKm.toStringAsFixed(1)};${o.totalMin};${_status(o)};${o.addressLabel(pickup: true) ?? '-'};${o.addressLabel(pickup: false) ?? '-'};'
          '${(o.operatingCost ?? 0).toStringAsFixed(2)};${o.isCanceled ? o.cancelFee.toStringAsFixed(2) : '0.00'}');
    }
    b.writeln('\n[SERIE_RH — R\$/h trabalhado (sem as pausas) ao fim de cada corrida concluída] horario;R\$/h');
    for (final e in perHourSeries) {
      b.writeln('${hhmm(e.key)};${e.value.toStringAsFixed(2)}');
    }
    b.writeln('\n[OFERTAS SÓ LIDAS] total ${readOnly.length}; por plataforma: '
        '${platforms.map((p) => '$p ${readOnly.where((o) => o.source.toLowerCase() == p.toLowerCase()).length}').join(', ')}; '
        'valor médio ${readOnly.isEmpty ? '-' : brl(readOnly.fold(0.0, (a, o) => a + o.price) / readOnly.length)}');
    if (history != null) {
      b.writeln('\n[ÚLTIMOS 31 DIAS até ${day.day.toString().padLeft(2, '0')}/${day.month.toString().padLeft(2, '0')}] data;concluídas;faturamento_corridas;recompensas_e_taxas_deslocamento;ganho_total;Uber;99;inDrive');
      for (var i = 30; i >= 0; i--) {
        final dd = day.subtract(Duration(days: i));
        final r = DayReport.build(history, day: dd, now: now);
        final c = r.completed;
        String sum(String p) => c.where((o) => o.source.toLowerCase() == p.toLowerCase()).fold(0.0, (a, o) => a + o.netPrice).toStringAsFixed(2);
        b.writeln('${dd.day.toString().padLeft(2, '0')}/${dd.month.toString().padLeft(2, '0')};${c.length};${r.revenue.toStringAsFixed(2)};${r.extrasTotal.toStringAsFixed(2)};${r.totalEarnings.toStringAsFixed(2)};${sum('Uber')};${sum('99')};${sum('inDrive')}');
      }
    }
    return b.toString();
  }

  /// Resumo legível do dia (para salvar em texto).
  String toPlainText() {
    final d = '${day.day.toString().padLeft(2, '0')}/${day.month.toString().padLeft(2, '0')}/${day.year}';
    final b = StringBuffer()
      ..writeln(isRange ? 'RESUMO DO PERÍODO $periodLabel — Amigão' : 'RESUMO DO DIA $d — Amigão')
      ..writeln('=' * 40)

      ..writeln('Jornada: ${journeyStart == null ? '-' : hhmm(journeyStart!)} às ${journeyEnd == null ? '-' : hhmm(journeyEnd!)} '
          '(${journeyHours.toStringAsFixed(1)} h)')
      ..writeln('Corridas concluídas: ${completed.length} de ${accepted.length} aceitas (${_pct(completed.length, accepted.length)})')
      ..writeln('Faturamento: ${brl(revenue)}')
      ..writeln(extrasTotal <= 0 ? '' : '${[
          if (bonusTotal > 0) 'Recompensas: ${brl(bonusTotal)}',
          if (cancelFeeTotal > 0) 'Taxas de deslocamento (canceladas): ${brl(cancelFeeTotal)}',
        ].join('  |  ')}  |  Ganho total: ${brl(totalEarnings)}')
      ..writeln(pauses.isEmpty ? 'Pausas: nenhuma' : 'Pausas: ${pauses.map((p) => '${hhmm(p.start)}–${hhmm(p.end)} (${p.label})').join(', ')}')
      ..writeln('R\$/h trabalhado (sem pausas): ${workHours > 0 ? brl(revenue / workHours) : '-'}  |  R\$/h da jornada: ${journeyHours > 0 ? brl(revenue / journeyHours) : '-'}')
      ..writeln('Aproveitamento (sem pausas): $rideShareText')
      ..writeln(odoKm == null ? '' : 'Odômetro: $odometerText')
      ..writeln(odoCost != null
          ? 'Lucro pelo odômetro: ${brl(totalEarnings - odoCost! - tolls)}'
          : hasCost ? 'Custos: $_costText  |  Lucro líquido: ${brl(revenue - operatingCost - tolls)}' : 'Custo operacional: não configurado')
      ..writeln('Km das corridas: ${completed.fold(0.0, (a, o) => a + o.totalKm).toStringAsFixed(1)} km')
      ..writeln('');
    for (final p in platforms) {
      final r = completed.where((o) => o.source.toLowerCase() == p.toLowerCase()).toList();
      if (r.isEmpty && extrasOf(p) == 0) continue;
      // Taxa que saiu do motorista (a paga pelo bônus do inDrive não conta: ele fica com o valor inteiro)
      final fee = r.fold(0.0, (a, o) => a + o.feeOwn);
      b.writeln('$p: ${r.length} corrida(s) — ${brl(r.fold(0.0, (a, o) => a + o.netPrice))}'
          '${fee > 0.005 ? ' (tarifas ${brl(r.fold(0.0, (a, o) => a + o.price))} − taxa ${brl(fee)})' : ''}'
          '${extrasOf(p) > 0 ? ' + ${extrasText(p)}' : ''}');
    }
    b.writeln('\nCorridas concluídas:');
    for (final o in completed) {
      b.writeln('  ${_ms(o.tripStartedAt)}–${_ms(o.tripEndedAt)}  ${o.source.padRight(7)} ${brl(o.netPrice).padLeft(10)}  '
          '${o.addressLabel(pickup: true) ?? '-'} → ${o.addressLabel(pickup: false) ?? '-'}');
    }
    if (acceptedNotStarted.isNotEmpty || canceled.isNotEmpty) {
      b.writeln('\nNão concluídas: ${acceptedNotStarted.length} aceita(s) sem início, ${canceled.length} cancelada(s).');
    }
    return b.toString();
  }

  /// Pergunta sobre o resultado do dia ("quanto fiz hoje", "quanto ganhei", "desempenho por plataforma"…).
  static bool isEarningsQuestion(String q) => RegExp(
        r'quanto\s+(eu\s+)?(fiz|ganhei|faturei|tirei|rendeu|lucrei)|ganhos?\s+(de\s+|do\s+)?(hoje|dia|ontem)|'
        r'faturamento|desempenho|performance|resultado\s+(de\s+|do\s+)?(hoje|dia)|por\s+plataforma|detalh',
        caseSensitive: false,
      ).hasMatch(q);

  /// Resultado do dia por plataforma (texto do assistente, com ou sem IA).
  String platformSummary() {
    final d = periodLabel;
    if (completed.isEmpty && extrasTotal <= 0) return 'Nenhuma corrida concluída em $d.';
    String km(double v) => v.toStringAsFixed(1).replaceAll('.', ',');
    final b = StringBuffer('**Resultado de $d por plataforma** (valor pago a você)\n');
    for (final p in platforms) {
      bool m(OfferRecord o) => o.source.toLowerCase() == p.toLowerCase();
      final r = completed.where(m).toList();
      final bonus = extrasOf(p);
      if (r.isEmpty && bonus == 0) continue;
      final paid = r.fold(0.0, (a, o) => a + o.netPrice);
      final gross = r.fold(0.0, (a, o) => a + o.price);
      final fee = gross - paid;
      final kms = r.fold(0.0, (a, o) => a + o.totalKm);
      final hours = r.fold(0.0, (a, o) {
        final from = o.travelStartAt ?? o.acceptedAt ?? o.tripStartedAt ?? o.time;
        return a + ((o.tripEndedAt ?? from) - from) / 3600000.0;
      });
      final cost = r.fold(0.0, (a, o) => a + (o.operatingCost ?? 0) + o.toll);
      b.writeln('\n**$p** — ${r.length} corrida(s): **${brl(paid + bonus)}**');
      if (fee > 0.005) b.writeln('  tarifas ${brl(gross)} − taxa ${brl(fee)} = ${brl(paid)}');
      if (bonus > 0) b.writeln('  corridas ${brl(paid)} + ${extrasText(p)}');
      if (r.isNotEmpty) {
        b.writeln('  ${km(kms)} km · ${(hours * 60).round()} min em corrida'
            '${hours > 0 ? ' · ${brl(paid / hours)}/h' : ''}${kms > 0 ? ' · ${brl(paid / kms)}/km' : ''}');
        if (cost > 0) b.writeln('  custo ${brl(cost)} · lucro ${brl(paid - cost)}');
      }
    }
    b.writeln('\n**Total ${isRange ? 'bruto do período' : 'do dia'}: ${brl(totalEarnings)}**'
        '${extrasTotal > 0 ? ' (corridas ${brl(revenue)}${bonusTotal > 0 ? ' + recompensas ${brl(bonusTotal)}' : ''}'
            '${cancelFeeTotal > 0 ? ' + taxas de deslocamento ${brl(cancelFeeTotal)}' : ''})' : ''}');
    if (journeyStart != null && journeyEnd != null) {
      b.writeln('Jornada ${hhmm(journeyStart!)}–${hhmm(journeyEnd!)} (${journeyHours.toStringAsFixed(1).replaceAll('.', ',')} h)'
          '${pauses.isEmpty ? '' : ', pausas ${pauses.map((p) => '${hhmm(p.start)}–${hhmm(p.end)} (${p.label})').join(', ')}'}');
      b.writeln('R\$/h trabalhado: ${workHours > 0 ? brl(revenue / workHours) : '-'}'
          '${rideHours > 0 ? ' · R\$/h em corrida: ${brl(revenue / rideHours)}' : ''}');
    }
    if (rideShare != null) b.writeln('Aproveitamento (sem pausas): $rideShareText');
    if (odoCost != null) {
      b.writeln('Odômetro: ${odoKm!.toStringAsFixed(1)} km rodados (${emptyKm!.toStringAsFixed(1)} sem passageiro) · '
          'custo ${brl(odoCost!)}${tolls > 0 ? ' + pedágios ${brl(tolls)}' : ''} · **lucro ${brl(totalEarnings - odoCost! - tolls)}**');
    } else if (hasCost) {
      b.writeln('${_costText[0].toUpperCase()}${_costText.substring(1)} · **lucro líquido ${brl(totalEarnings - operatingCost - tolls)}**');
    }
    return b.toString().trim();
  }

  /// Barras: valor pago ao motorista por plataforma (com as recompensas).
  ChartSpec platformChart() {
    final cats = <String>[];
    final pts = <ChartPoint>[];
    for (final p in platforms) {
      final v = completed.where((o) => o.source.toLowerCase() == p.toLowerCase()).fold(0.0, (a, o) => a + o.netPrice) + extrasOf(p);
      if (v <= 0) continue;
      cats.add(p);
      pts.add(ChartPoint(cats.length - 1.0, double.parse(v.toStringAsFixed(2)), label: p));
    }
    final maxV = pts.isEmpty ? 10.0 : pts.map((e) => e.y).reduce((a, b) => a > b ? a : b);
    final step = maxV <= 50 ? 10.0 : maxV <= 150 ? 25.0 : maxV <= 400 ? 50.0 : 100.0;
    return ChartSpec(
      title: 'Ganho por plataforma (valor pago a você)',
      kind: ChartKind.bar,
      xLabel: 'Plataforma',
      yLabel: 'R\$',
      yStep: step,
      yMin: 0,
      categories: cats,
      series: [ChartSeries('', pts)],
    );
  }

  /// Gráfico R$/h ao longo da jornada (x: horário, passo [stepMin]; y: R$/h, passo [stepY]).
  ChartSpec perHourChart({int stepMin = 30, double stepY = 5}) {
    final s = journeyStart, e = journeyEnd;
    final pts = perHourSeries.map((p) => ChartPoint(_min(p.key), p.value)).toList();
    return ChartSpec(
      title: pauses.isEmpty ? 'R\$/h ao longo da jornada' : 'R\$/h trabalhado (pausas sombreadas)',
      kind: ChartKind.line,
      xLabel: 'Horário',
      yLabel: 'R\$/h',
      xStartMin: s == null ? 0 : (_min(s) ~/ stepMin) * stepMin.toDouble(),
      xEndMin: e == null ? 60 : ((_min(e) + stepMin - 1) ~/ stepMin) * stepMin.toDouble(),
      xStepMin: stepMin.toDouble(),
      yStep: stepY,
      series: [ChartSeries(pauses.isEmpty ? 'R\$/h acumulado' : 'R\$/h trabalhado (sem as pausas)', pts)],
      bands: [
        for (final p in pauses)
          ChartBand(_min(p.start), _min(p.end), 'pausa'),
      ],
    );
  }
}

/// Odômetro de uma sessão: leituras de início e de fim e os km do grupo em que ela entrou.
class SessionOdo {
  const SessionOdo({required this.index, required this.session, this.start, this.end, this.km, this.group = const []});
  final int index;
  final DaySession session;
  final OdometerReading? start;
  final OdometerReading? end;

  /// Km do grupo de sessões fechado pelo mesmo fim (null = ainda sem fim).
  final double? km;

  /// Sessões que dividem esses km (ex.: [0, 1] quando o fim só foi informado na 2ª). Vazio = sem km.
  final List<int> group;

  /// Esta é a sessão que fecha o grupo (conta os km uma vez só no total).
  bool get groupEnd => group.isNotEmpty && group.last == index;
  bool get shared => group.length > 1;
}

/// Trecho de trabalho entre duas pausas (ou entre o início/fim da jornada e uma pausa).
class DaySession {
  const DaySession(this.start, this.end, this.rides);
  final DateTime start;
  final DateTime end;
  final List<OfferRecord> rides;
  double get hours => end.difference(start).inSeconds / 3600.0;
  double get revenue => rides.fold(0.0, (a, o) => a + o.netPrice);
  double? get perHour => hours > 0.05 ? revenue / hours : null;
}

/// Intervalo em que o motorista parou (sem oferta lida nem corrida).
class DayPause {
  const DayPause(this.start, this.end);
  final DateTime start;
  final DateTime end;
  double get hours => end.difference(start).inSeconds / 3600.0;
  String get label {
    final m = end.difference(start).inMinutes;
    return m >= 60 ? '${m ~/ 60}h${(m % 60).toString().padLeft(2, '0')}' : '$m min';
  }
}
