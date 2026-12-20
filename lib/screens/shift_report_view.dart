import 'dart:ui' as ui;

import 'package:flutter/foundation.dart' show Uint8List;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';

import '../bridge.dart';
import '../services/day_report.dart';
import '../services/earnings_goal.dart';
import '../services/month_earnings.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';
import '../widgets/bento.dart';
import '../widgets/chart_view.dart';
import '../widgets/ui_states.dart';

/// Segmento "Relatório" do Assistente: o resumo direto do histórico, sem IA. Três recortes: o **dia** do calendário,
/// o **turno** (corridas seguidas até 4 h sem corrida, mesmo virando a meia-noite) e o período da **meta**. Setas
/// trocam o dia ou o turno; o botão no fim leva a pergunta do dia ao Chat (a IA detalha).
class ShiftReportView extends StatefulWidget {
  const ShiftReportView({super.key, required this.history, required this.loaded, this.onAsk, this.now});

  final List<OfferRecord> history;
  final bool loaded;

  /// Abre o Chat com esta pergunta.
  final ValueChanged<String>? onAsk;

  /// Relógio (testes).
  final DateTime? now;

  @override
  State<ShiftReportView> createState() => _ShiftReportViewState();
}

/// "Hoje", "Ontem" ou "qua, 03/12".
String reportDayLabel(DateTime day, DateTime now) {
  final today = DateTime(now.year, now.month, now.day);
  final d = DateTime(day.year, day.month, day.day);
  final diff = today.difference(d).inDays;
  String two(int v) => v.toString().padLeft(2, '0');
  final date = '${two(d.day)}/${two(d.month)}';
  if (diff == 0) return 'Hoje, $date';
  if (diff == 1) return 'Ontem, $date';
  const week = ['seg', 'ter', 'qua', 'qui', 'sex', 'sáb', 'dom'];
  return '${week[d.weekday - 1]}, $date';
}

/// "5h20" / "45 min".
String hoursLabel(double h) {
  final total = (h * 60).round();
  if (total < 60) return '$total min';
  return '${total ~/ 60}h${(total % 60).toString().padLeft(2, '0')}';
}

/// "sáb 12/12 20:05 → dom 13/12 02:10" (o dia some quando é o mesmo: "hoje 10:00 → 16:00").
String reportRangeLabel(DateTime from, DateTime to, DateTime now) {
  String two(int v) => v.toString().padLeft(2, '0');
  const week = ['seg', 'ter', 'qua', 'qui', 'sex', 'sáb', 'dom'];
  final today = DateTime(now.year, now.month, now.day);
  String day(DateTime t) {
    final d = DateTime(t.year, t.month, t.day);
    final diff = today.difference(d).inDays;
    if (diff == 0) return 'hoje';
    if (diff == 1) return 'ontem';
    return '${week[t.weekday - 1]} ${two(t.day)}/${two(t.month)}';
  }

  String hm(DateTime t) => '${two(t.hour)}:${two(t.minute)}';
  final same = from.year == to.year && from.month == to.month && from.day == to.day;
  return same ? '${day(from)} ${hm(from)} → ${hm(to)}' : '${day(from)} ${hm(from)} → ${day(to)} ${hm(to)}';
}

enum ReportMode { day, shift, goal, month }

const _monthNames = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro',
  'outubro', 'novembro', 'dezembro'];

/// "dezembro de 2026".
String reportMonthLabel(DateTime m) => '${_monthNames[m.month - 1]} de ${m.year}';

class _ShiftReportViewState extends State<ShiftReportView> {
  late DateTime _now = widget.now ?? DateTime.now();
  late DateTime _day = DateTime(_now.year, _now.month, _now.day);
  ReportMode _mode = ReportMode.day;
  int? _shiftIdx; // null = o turno mais recente
  AppSettings? _settings; // para a meta
  late DateTime _month = DateTime(_now.year, _now.month);

  /// Ganhos guardados no "Limpar histórico": o mês soma o histórico e eles.
  List<OfferRecord> _archive = const [];

  @override
  void initState() {
    super.initState();
    _loadSettings();
  }

  /// A tela fica aberta o dia todo: a cada histórico novo o "agora" anda junto (18/12: o 145 informado às 16:57
  /// foi gravado às 08:46, hora em que o relatório abriu, e caiu na sessão 2). Quem olhava "hoje" segue no novo hoje.
  @override
  void didUpdateWidget(covariant ShiftReportView old) {
    super.didUpdateWidget(old);
    _refreshNow();
  }

  void _refreshNow() {
    if (widget.now != null) return;
    final wasToday = _isToday;
    _now = DateTime.now();
    if (wasToday) _day = DateTime(_now.year, _now.month, _now.day);
  }

  Future<void> _loadSettings() async {
    try {
      final s = await Native.getSettings();
      if (mounted) setState(() => _settings = s);
    } catch (_) {}
    try {
      final a = await Native.earningsArchive();
      if (mounted) setState(() => _archive = a);
    } catch (_) {}
  }

  /// Meta configurada (em andamento ou a última que passou).
  bool get _hasGoal {
    final s = _settings;
    return s != null && s.goalAmount > 0 && s.goalEnd > s.goalStart;
  }

  /// Período do relatório: o turno escolhido, o da meta (até agora, se ainda corre) ou null para o dia.
  ({DateTime from, DateTime to})? _range(List<({DateTime from, DateTime to})> shifts) {
    switch (_mode) {
      case ReportMode.day:
      case ReportMode.month:
        return null;
      case ReportMode.shift:
        if (shifts.isEmpty) return null;
        final i = (_shiftIdx ?? shifts.length - 1).clamp(0, shifts.length - 1);
        return shifts[i];
      case ReportMode.goal:
        final s = _settings!;
        final from = DateTime.fromMillisecondsSinceEpoch(s.goalStart);
        final end = DateTime.fromMillisecondsSinceEpoch(s.goalEnd);
        return (from: from, to: end.isAfter(_now) ? _now : end);
    }
  }

  /// Km do odômetro do turno para o período mostrado: gravados no fim dele (ou agora, se ainda corre).
  Future<void> _editOdometer(DayReport r, DateTime stamp) => _editOdo(current: r.odoLast, stamp: stamp);

  /// Lê o odômetro de início ou de fim de uma sessão (ou do período): grava em [stamp]; [current] é a leitura que
  /// a nova substitui.
  Future<void> _editOdo({OdometerReading? current, required DateTime stamp, bool start = false, String? sessionLabel}) async {
    String fmt(double v) => v.toStringAsFixed(1).replaceAll('.', ',').replaceAll(',0', '');
    final ctl = TextEditingController(text: current == null ? '' : fmt(current.km));
    final last = current;
    final saving = ValueNotifier(false);
    Future<void> act(BuildContext ctx, {bool delete = false}) async {
      final km = double.tryParse(ctl.text.trim().replaceAll(',', '.'));
      if (!delete && (km == null || km < 0 || (!start && km <= 0))) return;
      saving.value = true;
      try {
        if (last != null) {
          // Toques repetidos no mesmo campo gravam cópias com 1 ms de diferença: saem todas, senão a anterior volta
          final same = [
            for (final o in DayReport.odometer)
              if (o.isStart == last.isStart && (o.id - last.id).abs() < 1000) o.id
          ];
          for (final id in {last.id, ...same}) {
            DayReport.odometer = await Native.deleteOdometer(id);
          }
        }
        if (!delete) DayReport.odometer = await Native.addOdometer(km!, at: stamp, start: start);
        if (ctx.mounted) Navigator.pop(ctx, true);
      } catch (_) {
        saving.value = false;
        if (ctx.mounted) {
          ScaffoldMessenger.of(ctx)
              .showSnackBar(const SnackBar(content: Text('Não foi possível salvar o odômetro. Tente de novo.')));
        }
      }
    }

    final changed = await showAppSheet<bool>(
      context,
      title: sessionLabel == null ? 'Odômetro do turno' : '${start ? 'Início' : 'Fim'} da $sessionLabel',
      subtitle: start
          ? 'Odômetro parcial quando a sessão começou'
          : 'Odômetro parcial quando a sessão terminou',
      icon: Icons.route_rounded,
      iconColor: Neon.purple,
      builder: (ctx) => Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
        TextField(
          controller: ctl,
          autofocus: true,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: InputDecoration(labelText: start ? 'Odômetro no início' : 'Odômetro no fim', suffixText: 'km'),
        ),
        const SizedBox(height: 8),
        Text(
          start
              ? 'Sem início, a sessão continua de onde o odômetro parou (a primeira começa em 0, ou de onde parou o dia anterior se o trabalho virou a meia-noite). Informe se zerou '
                  'ou se o odômetro já estava com outro valor: os km da sessão serão fim − início.'
              : 'Fica gravado em ${DayReport.hhmm(stamp)}. Se as sessões anteriores ficaram sem fim, estes km valem '
                  'para elas juntas. Entra no km sem passageiro, no custo e no lucro deste relatório.',
          style: AppText.caption.copyWith(color: Neon.textDim),
        ),
      ]),
      footer: (ctx) => ValueListenableBuilder<bool>(
        valueListenable: saving,
        builder: (ctx, busy, _) => Row(children: [
          if (last != null) ...[
            TextButton(
              onPressed: busy ? null : () => act(ctx, delete: true),
              style: TextButton.styleFrom(foregroundColor: Neon.red, minimumSize: const Size(44, 48)),
              child: const Text('Apagar'),
            ),
            const SizedBox(width: 8),
          ],
          Expanded(
            child: FilledButton(
              onPressed: busy ? null : () => act(ctx),
              child: busy
                  ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                  : const Text('Salvar km'),
            ),
          ),
        ]),
      ),
    );
    if (changed == true && mounted) setState(() {});
  }

  final _shotKey = GlobalKey();
  bool _capturing = false; // mostra o cabeçalho (só na imagem) enquanto a tela é fotografada
  bool _busy = false;

  /// Rótulo do recorte mostrado: "Hoje, 13/12", "ontem 20:05 → hoje 02:10", "hoje 10:00 → 16:00".
  String _periodLabel(({DateTime from, DateTime to})? range) {
    switch (_mode) {
      case ReportMode.day:
        return reportDayLabel(_day, _now);
      case ReportMode.shift:
        return range == null ? '' : reportRangeLabel(range.from, range.to, _now);
      case ReportMode.goal:
        final s = _settings!;
        return reportRangeLabel(
            DateTime.fromMillisecondsSinceEpoch(s.goalStart), DateTime.fromMillisecondsSinceEpoch(s.goalEnd), _now);
      case ReportMode.month:
        return reportMonthLabel(_month);
    }
  }

  /// Cabeçalho que só entra na imagem (a tela já mostra o recorte nos controles do topo).
  Widget _exportHeader(({DateTime from, DateTime to})? range) {
    final name = switch (_mode) {
      ReportMode.day => 'Dia',
      ReportMode.shift => 'Turno',
      ReportMode.goal => 'Meta',
      ReportMode.month => 'do mês',
    };
    return Padding(
      padding: const EdgeInsets.fromLTRB(4, 4, 4, 12),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Text('Amigão · Relatório ${name.toLowerCase()}', style: AppText.headline),
        Text(_periodLabel(range), style: AppText.caption.copyWith(color: Neon.textDim)),
      ]),
    );
  }

  /// Nome do arquivo da imagem: relatorio-dia-2026-12-13, relatorio-turno-2026-12-12-2005, relatorio-meta-….
  String _fileName(({DateTime from, DateTime to})? range) {
    String two(int v) => v.toString().padLeft(2, '0');
    String stamp(DateTime t) => '${t.year}-${two(t.month)}-${two(t.day)}';
    switch (_mode) {
      case ReportMode.day:
        return 'relatorio-dia-${stamp(_day)}.png';
      case ReportMode.shift:
        final f = range?.from ?? _now;
        return 'relatorio-turno-${stamp(f)}-${two(f.hour)}${two(f.minute)}.png';
      case ReportMode.goal:
        final f = DateTime.fromMillisecondsSinceEpoch(_settings!.goalStart);
        return 'relatorio-meta-${stamp(f)}-${two(f.hour)}${two(f.minute)}.png';
      case ReportMode.month:
        return 'relatorio-mes-${_month.year}-${two(_month.month)}.png';
    }
  }

  /// Fotografa o relatório inteiro (cartões e gráficos, mesmo o que está abaixo da dobra) como PNG.
  Future<Uint8List?> _capture() async {
    final ratio = MediaQuery.devicePixelRatioOf(context).clamp(2.0, 3.0);
    setState(() => _capturing = true);
    try {
      await WidgetsBinding.instance.endOfFrame;
      final boundary = _shotKey.currentContext?.findRenderObject() as RenderRepaintBoundary?;
      if (boundary == null) return null;
      final shot = await boundary.toImage(pixelRatio: ratio);
      // Margem em volta (mesma cor do fundo): a largura dos cartões fica igual à da tela
      final m = 16 * ratio;
      final rec = ui.PictureRecorder();
      final canvas = Canvas(rec);
      final w = shot.width + 2 * m, h = shot.height + 2 * m;
      canvas.drawRect(Rect.fromLTWH(0, 0, w, h), Paint()..color = Neon.bg);
      canvas.drawImage(shot, Offset(m, m), Paint());
      final framed = await rec.endRecording().toImage(w.round(), h.round());
      final data = await framed.toByteData(format: ui.ImageByteFormat.png);
      return data?.buffer.asUint8List();
    } catch (_) {
      return null;
    } finally {
      if (mounted) setState(() => _capturing = false);
    }
  }

  void _toast(String msg) {
    if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg)));
  }

  Future<void> _share() async {
    final range = _range(_mode == ReportMode.shift ? DayReport.shifts(widget.history, now: _now) : const []);
    setState(() => _busy = true);
    try {
      final png = await _capture();
      if (png == null) return _toast('Não foi possível gerar a imagem do relatório. Tente de novo.');
      final ok = await Native.shareImage(png, _fileName(range), 'Relatório ${_periodLabel(range)} — Amigão');
      if (!ok) _toast('Não foi possível abrir o compartilhamento. Tente de novo.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _save() async {
    final range = _range(_mode == ReportMode.shift ? DayReport.shifts(widget.history, now: _now) : const []);
    setState(() => _busy = true);
    try {
      final png = await _capture();
      if (png == null) return _toast('Não foi possível gerar a imagem do relatório. Tente de novo.');
      final path = await Native.saveImage(png, _fileName(range));
      _toast(path != null ? 'Imagem salva em $path' : 'Não foi possível salvar a imagem. Tente de novo.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// Cartão da meta: quanto entrou no período, o que falta e o dia inteiro (o que veio antes da meta soma por fora).
  Widget _goalTile(DayReport r) {
    const brl = DayReport.brl;
    final s = _settings!;
    final from = DateTime.fromMillisecondsSinceEpoch(s.goalStart);
    final end = DateTime.fromMillisecondsSinceEpoch(s.goalEnd);
    final g = goalStatus(widget.history, s, now: _now);
    final earned = r.totalEarnings;
    final hit = earned >= s.goalAmount;
    final dayStart = DateTime(from.year, from.month, from.day);
    final before = from.isAfter(dayStart)
        ? DayReport.buildRange(widget.history, dayStart, from, now: _now).totalEarnings
        : 0.0;
    final running = _now.isBefore(end) && !_now.isBefore(from);
    return BentoTile(
      icon: Icons.flag_circle_rounded,
      color: hit ? Neon.okGreen : Neon.amber,
      title: 'Meta ${brl(s.goalAmount)}',
      value: '${g?.mood.emoji ?? (hit ? '😄' : '😢')} ${brl(earned)}',
      subtitle: [
        if (hit)
          'meta batida'
        else if (running && g != null) ...[
          if (g.neededRate != null) 'precisa ${brl(g.neededRate!)}/h até ${DayReport.hhmm(end)}',
          if (g.eta != null) 'no ritmo, chega ${DayReport.hhmm(g.eta!)}',
        ] else
          'faltaram ${brl(s.goalAmount - earned)}',
      ].join(' • '),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        LinearProgressIndicator(
          value: (earned / s.goalAmount).clamp(0, 1).toDouble(),
          minHeight: 8,
          color: hit ? Neon.okGreen : Neon.amber,
          backgroundColor: Neon.textDim.withValues(alpha: 0.25),
          borderRadius: BorderRadius.circular(Radii.xs),
        ),
        // A meta conta só o período: o que veio antes no dia soma por fora
        if (before > 0.005) ...[
          const SizedBox(height: 8),
          Text('No dia: ${brl(before + earned)} (${brl(before)} antes das ${DayReport.hhmm(from)})',
              style: AppText.caption.copyWith(color: Neon.textDim)),
        ],
      ]),
    );
  }

  bool get _isToday => _day == DateTime(_now.year, _now.month, _now.day);

  /// Odômetro por sessão: início (0 se não informado na 1ª; senão continua) e fim de cada uma, e os km de cada grupo.
  Widget _odoSessions(DayReport r) {
    final ss = r.odoSessions;
    String fmt(double v) => '${v.toStringAsFixed(1).replaceAll('.', ',').replaceAll(',0', '')} km';
    final rows = <Widget>[];
    for (final o in ss) {
      final label = 'sessão ${o.index + 1}';
      final s = o.session;
      final startText = o.start != null
          ? fmt(o.start!.km)
          : (o.index == 0 ? fmt(r.odoInitial ?? 0) : (ss[o.index - 1].end != null ? fmt(ss[o.index - 1].end!.km) : 'continua'));
      final String result;
      if (o.km == null) {
        result = 'sem fim: informe o odômetro no fim desta sessão ou de uma seguinte';
      } else if (o.shared) {
        final n = [for (final i in o.group) '${i + 1}'];
        final names = n.length < 2 ? n.join() : '${n.sublist(0, n.length - 1).join(', ')} e ${n.last}';
        result = '${fmt(o.km!)} nas sessões $names juntas';
      } else {
        result = '${fmt(o.km!)} rodados';
      }
      rows.add(Padding(
        padding: EdgeInsets.only(top: o.index == 0 ? 0 : 12),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Sessão ${o.index + 1} · ${DayReport.hhmm(s.start)} – ${DayReport.hhmm(s.end)}', style: AppText.headline),
          const SizedBox(height: 6),
          Row(children: [
            Expanded(
              child: OutlinedButton(
                style: OutlinedButton.styleFrom(minimumSize: const Size(44, 48)),
                onPressed: _capturing
                    ? null
                    : () => _editOdo(current: o.start, stamp: s.start, start: true, sessionLabel: label),
                child: Text('Início: $startText', maxLines: 1, overflow: TextOverflow.ellipsis),
              ),
            ),
            const SizedBox(width: 8),
            Expanded(
              child: OutlinedButton(
                style: OutlinedButton.styleFrom(minimumSize: const Size(44, 48)),
                onPressed: _capturing
                    ? null
                    : () {
                        // Última sessão de hoje: grava agora (o relógio do toque, não o da abertura da tela) — nunca
                        // antes do fim dela; as outras, no fim de cada uma.
                        final now = widget.now ?? DateTime.now();
                        final live = o.index == ss.length - 1 && _isToday && _mode == ReportMode.day && now.isAfter(s.end);
                        _editOdo(current: o.end, stamp: live ? now : s.end, sessionLabel: label);
                      },
                child: Text('Fim: ${o.end == null ? '—' : fmt(o.end!.km)}', maxLines: 1, overflow: TextOverflow.ellipsis),
              ),
            ),
          ]),
          const SizedBox(height: 4),
          Text(result,
              style: AppText.caption.copyWith(color: o.km == null ? Neon.textDim : Neon.purple, fontWeight: FontWeight.w600)),
        ]),
      ));
    }
    return Container(
      padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
      decoration: Glass.card(radius: Radii.md, tint: Neon.purple),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          Icon(Icons.route_rounded, size: 18, color: Neon.purple),
          const SizedBox(width: 8),
          Expanded(child: Text('Odômetro por sessão', style: AppText.headline)),
          if (r.odoKm != null) Text('${r.odoKm!.toStringAsFixed(1).replaceAll('.', ',')} km', style: AppText.headline),
        ]),
        const SizedBox(height: 10),
        ...rows,
      ]),
    );
  }

  bool get _isThisMonth => _month.year == _now.year && _month.month == _now.month;

  void _shiftMonth(int by) => setState(() {
        _now = widget.now ?? DateTime.now();
        _month = DateTime(_month.year, _month.month + by);
      });

  /// Mês: bruto e líquido acumulados, projeção pelo ritmo (média por dia trabalhado × dias do mês) e os gráficos.
  List<Widget> _monthShot(MonthEarnings m) {
    const brl = DayReport.brl;
    if (m.isEmpty) {
      return [
        EmptyState(
          compact: true,
          icon: Icons.calendar_month_rounded,
          title: 'Nenhum ganho neste mês',
          message: _isThisMonth
              ? 'As corridas concluídas do mês somam aqui dia a dia, mesmo se você limpar o histórico.'
              : 'Use as setas para outro mês.',
          actionLabel: _isThisMonth ? null : 'Voltar para este mês',
          actionIcon: Icons.today_rounded,
          onAction: _isThisMonth
              ? null
              : () => setState(() {
                    _now = widget.now ?? DateTime.now();
                    _month = DateTime(_now.year, _now.month);
                  }),
        ),
      ];
    }
    final days = m.workedDays;
    return [
      BentoTile(
        icon: Icons.payments_rounded,
        color: Neon.lime,
        title: 'Bruto no mês',
        value: brl(m.gross),
        subtitle: [
          '$days ${days == 1 ? 'dia trabalhado' : 'dias trabalhados'}',
          '${m.rides} ${m.rides == 1 ? 'corrida' : 'corridas'}',
          'média ${brl(m.avgGross)}/dia',
        ].join('  •  '),
      ),
      const SizedBox(height: 12),
      BentoTile(
        icon: Icons.account_balance_wallet_rounded,
        color: Neon.okGreen,
        title: 'Líquido no mês',
        value: brl(m.net),
        subtitle: m.hasCost
            ? 'Bruto − custo do veículo e pedágios lançados nos cards • média ${brl(m.avgNet)}/dia'
            : 'Igual ao bruto: os cards não têm custo do veículo. Configure em Ajustes → Custos do veículo.',
      ),
      const SizedBox(height: 12),
      BentoRow(children: [
        BentoTile(
          icon: Icons.schedule_rounded,
          color: Neon.cyan,
          title: 'Horas por dia',
          value: m.hours < 0.05 ? '—' : hoursLabel(m.avgHours),
          subtitle: m.hours < 0.05
              ? 'Sem horas registradas no mês'
              : 'média por dia trabalhado • ${hoursLabel(m.hours)} no mês',
        ),
        BentoTile(
          icon: Icons.speed_rounded,
          color: Neon.cyan,
          title: 'Valor por hora',
          value: m.perHour == null ? '—' : '${brl(m.perHour!)}/h',
          subtitle: 'média do mês, sem as pausas',
        ),
      ]),
      if (m.isCurrent) ...[
        const SizedBox(height: 12),
        BentoTile(
          icon: Icons.trending_up_rounded,
          color: Neon.amber,
          title: 'Projeção do mês no ritmo atual',
          value: brl(m.projectedGross),
          subtitle: [
            'média ${brl(m.avgGross)} por dia trabalhado × ${m.daysInMonth} dias',
            if (m.hasCost) 'líquido ${brl(m.projectedNet)}',
          ].join('  •  '),
        ),
      ],
      for (final c in [m.accumulatedChart(), m.dailyChart()]) ...[
        const SizedBox(height: 12),
        Container(
          padding: const EdgeInsets.fromLTRB(12, 14, 12, 10),
          decoration: Glass.card(),
          child: ChartView(spec: c),
        ),
      ],
    ];
  }

  void _shift(int days) => setState(() {
        _now = widget.now ?? DateTime.now();
        _day = DateTime(_day.year, _day.month, _day.day + days);
      });

  @override
  Widget build(BuildContext context) {
    if (!widget.loaded) return const LoadingState(message: 'Lendo o histórico');
    if (_mode == ReportMode.goal && !_hasGoal) _mode = ReportMode.day;
    final shifts = _mode == ReportMode.shift ? DayReport.shifts(widget.history, now: _now) : const <({DateTime from, DateTime to})>[];
    final range = _range(shifts);
    final shiftIdx = shifts.isEmpty ? 0 : (_shiftIdx ?? shifts.length - 1).clamp(0, shifts.length - 1);
    // Fim do período + 1 min: a leitura do odômetro gravada no fim entra nele
    final r = range == null
        ? DayReport.build(widget.history, day: _day, now: _now)
        : DayReport.buildRange(widget.history, range.from, range.to.add(const Duration(minutes: 1)), now: _now);
    // Onde gravar os km informados aqui: fim do turno/meta, ou agora (hoje) / fim do dia (dia passado)
    final odoStamp = range != null
        ? range.to
        : (_isToday ? _now : DateTime(_day.year, _day.month, _day.day, 23, 59));
    final noun = switch (_mode) { ReportMode.day => 'dia', ReportMode.shift => 'turno', ReportMode.goal => 'período', ReportMode.month => 'mês' };
    const brl = DayReport.brl;
    final month = _mode == ReportMode.month
        ? MonthEarnings.build(MonthEarnings.merge(widget.history, _archive), _month, now: _now)
        : null;
    final empty = month != null ? month.isEmpty : r.records.isEmpty && r.bonuses.isEmpty;
    final perHour = r.workHours > 0.05 ? '${brl(r.revenue / r.workHours)}/h' : '—';
    final charts = [
      if (r.completed.isNotEmpty || r.extrasTotal > 0) r.platformChart(),
      if (r.perHourSeries.isNotEmpty) r.perHourChart(),
    ];
    String two(int v) => v.toString().padLeft(2, '0');
    final question = _isToday
        ? 'Quanto fiz hoje? Relatório por plataforma'
        : 'Quanto fiz em ${two(_day.day)}/${two(_day.month)}? Relatório por plataforma';

    final shot = <Widget>[
      if (_capturing) _exportHeader(range),
      if (month != null)
        ..._monthShot(month)
      else ...[
      if (_mode == ReportMode.goal) ...[
        _goalTile(r),
        const SizedBox(height: 12),
      ],
      if (empty && _mode != ReportMode.day)
        EmptyState(
          compact: true,
          icon: Icons.event_busy_rounded,
          title: _mode == ReportMode.shift ? 'Nenhum turno ainda' : 'Nenhuma corrida no período da meta',
          message: _mode == ReportMode.shift
              ? 'Um turno junta as corridas seguidas até 4 h sem corrida, mesmo virando a meia-noite.'
              : 'As corridas concluídas a partir do início da meta aparecem aqui.',
        )
      else if (empty)
        EmptyState(
          compact: true,
          icon: Icons.event_busy_rounded,
          title: 'Nenhuma corrida neste dia',
          message: _isToday ? 'As corridas de hoje aparecem aqui assim que forem lidas.' : 'Use as setas para outro dia.',
          actionLabel: _isToday ? null : 'Voltar para hoje',
          actionIcon: Icons.today_rounded,
          onAction: _isToday
              ? null
              : () => setState(() {
                    _now = widget.now ?? DateTime.now();
                    _day = DateTime(_now.year, _now.month, _now.day);
                  }),
        )
      else ...[
        BentoTile(
          icon: Icons.payments_rounded,
          color: Neon.lime,
          title: 'Ganho do $noun',
          value: brl(r.totalEarnings),
          subtitle: [
            'Corridas ${brl(r.revenue)}',
            if (r.platformFees > 0.005) 'taxa inDrive ${brl(r.platformFees)}',
            if (r.extrasTotal > 0) 'extras ${brl(r.extrasTotal)}',
          ].join('  •  '),
        ),
        const SizedBox(height: 12),
        BentoRow(children: [
          BentoTile(
            icon: Icons.speed_rounded,
            color: Neon.cyan,
            title: 'Por hora trabalhada',
            value: perHour,
            subtitle: [
              '${hoursLabel(r.workHours)} trabalhadas',
              if (r.pauseHours > 0.02) '${hoursLabel(r.pauseHours)} de pausa',
            ].join(' • '),
          ),
          BentoTile(
            icon: Icons.flag_rounded,
            color: Neon.okGreen,
            title: 'Corridas',
            value: '${r.completed.length} ${r.completed.length == 1 ? 'concluída' : 'concluídas'}',
            subtitle: '${r.canceled.length} cancelada(s) • ${r.readOnly.length} só lida(s)',
          ),
        ]),
        if (r.rideShare != null) ...[
          const SizedBox(height: 12),
          BentoTile(
            icon: Icons.donut_large_rounded,
            color: Neon.cyan,
            title: 'Aproveitamento (sem pausas)',
            value: '${(r.rideShare! * 100).round()}% em corrida',
            subtitle: '${hoursLabel(r.busyHours)} em corrida • ${hoursLabel(r.idleHours)} ocioso '
                '(${100 - (r.rideShare! * 100).round()}%)',
            child: _ShareBar(share: r.rideShare!),
          ),
        ],
        if (r.odoKm != null) ...[
          const SizedBox(height: 12),
          BentoTile(
            icon: Icons.route_rounded,
            color: Neon.purple,
            title: 'Odômetro do turno',
            value: '${r.odoKm!.toStringAsFixed(1).replaceAll('.', ',')} km rodados',
            subtitle: '${r.completedKm.toStringAsFixed(1).replaceAll('.', ',')} km em corridas • '
                '${r.emptyKm!.toStringAsFixed(1).replaceAll('.', ',')} km sem passageiro '
                '(${(r.emptyKm! / r.odoKm! * 100).round()}%)',
            onTap: r.odoSessions.isEmpty ? () => _editOdometer(r, odoStamp) : null,
          ),
        ] else if (r.odoSessions.isEmpty && _mode != ReportMode.day && !_capturing) ...[
          const SizedBox(height: 12),
          BentoTile(
            icon: Icons.route_rounded,
            color: Neon.purple,
            title: 'Odômetro do turno',
            value: 'Informar km',
            subtitle: 'Toque e digite os km do odômetro parcial para ver km sem passageiro, custo e lucro',
            onTap: () => _editOdometer(r, odoStamp),
          ),
        ],
        if (r.odoSessions.isNotEmpty && !_capturing) ...[
          const SizedBox(height: 12),
          _odoSessions(r),
        ],
        if (r.odoReminder != null) ...[
          const SizedBox(height: 8),
          Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Icon(Icons.info_outline_rounded, size: 18, color: Neon.amber),
            const SizedBox(width: 8),
            Expanded(child: Text(r.odoReminder!, style: AppText.caption.copyWith(color: Neon.textDim))),
          ]),
        ],
        if (r.odoCost != null) ...[
          const SizedBox(height: 12),
          BentoTile(
            icon: Icons.local_gas_station_rounded,
            color: Neon.amber,
            title: 'Custos e lucro (pelo odômetro)',
            value: 'Lucro ${brl(r.totalEarnings - r.odoCost! - r.tolls)}',
            subtitle: [
              'custo do veículo ${brl(r.odoCost!)} (${r.odoKm!.toStringAsFixed(0)} km)',
              if (r.tolls > 0) 'pedágios ${brl(r.tolls)}',
            ].join(' • '),
          ),
        ] else if (r.hasCost) ...[
          const SizedBox(height: 12),
          BentoTile(
            icon: Icons.local_gas_station_rounded,
            color: Neon.amber,
            title: 'Custos e lucro',
            value: 'Lucro ${brl(r.revenue - r.operatingCost - r.tolls)}',
            subtitle: [
              if (r.operatingCost > 0) 'custo do veículo ${brl(r.operatingCost)}',
              if (r.tolls > 0) 'pedágios ${brl(r.tolls)}',
              if (_isToday) 'mande "odômetro 120" (parcial do turno) no Chat para contar os km sem passageiro',
            ].join(' • '),
          ),
        ],
        for (final c in charts) ...[
          const SizedBox(height: 12),
          Container(
            padding: const EdgeInsets.fromLTRB(12, 14, 12, 10),
            decoration: Glass.card(),
            child: ChartView(spec: c),
          ),
        ],
        ],
      ],
    ];
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
      children: [
        SegmentedButton<ReportMode>(
          segments: [
            const ButtonSegment(value: ReportMode.day, label: Text('Dia')),
            const ButtonSegment(value: ReportMode.shift, label: Text('Turno')),
            if (_hasGoal) const ButtonSegment(value: ReportMode.goal, label: Text('Meta')),
            const ButtonSegment(value: ReportMode.month, label: Text('Mês')),
          ],
          selected: {_mode},
          showSelectedIcon: false,
          onSelectionChanged: (v) => setState(() {
            _now = widget.now ?? DateTime.now();
            _mode = v.first;
            _shiftIdx = null;
          }),
        ),
        const SizedBox(height: 8),
        if (_mode == ReportMode.shift)
          Row(children: [
            IconButton(
              tooltip: 'Turno anterior',
              constraints: const BoxConstraints(minWidth: 44, minHeight: 44),
              icon: const Icon(Icons.chevron_left_rounded),
              onPressed: shiftIdx > 0 ? () => setState(() => _shiftIdx = shiftIdx - 1) : null,
            ),
            Expanded(
              child: Text(range == null ? 'Nenhum turno' : reportRangeLabel(range.from, range.to, _now),
                  textAlign: TextAlign.center, style: AppText.headline),
            ),
            IconButton(
              tooltip: 'Próximo turno',
              constraints: const BoxConstraints(minWidth: 44, minHeight: 44),
              icon: const Icon(Icons.chevron_right_rounded),
              onPressed: shiftIdx < shifts.length - 1 ? () => setState(() => _shiftIdx = shiftIdx + 1) : null,
            ),
          ])
        else if (_mode == ReportMode.month)
          Row(children: [
            IconButton(
              tooltip: 'Mês anterior',
              constraints: const BoxConstraints(minWidth: 44, minHeight: 44),
              icon: const Icon(Icons.chevron_left_rounded),
              onPressed: () => _shiftMonth(-1),
            ),
            Expanded(
              child: Text(reportMonthLabel(_month), textAlign: TextAlign.center, style: AppText.headline),
            ),
            IconButton(
              tooltip: 'Próximo mês',
              constraints: const BoxConstraints(minWidth: 44, minHeight: 44),
              icon: const Icon(Icons.chevron_right_rounded),
              onPressed: _isThisMonth ? null : () => _shiftMonth(1),
            ),
          ])
        else if (_mode == ReportMode.goal)
          SizedBox(
            height: 44,
            child: Center(
              child: Text(
                  reportRangeLabel(DateTime.fromMillisecondsSinceEpoch(_settings!.goalStart),
                      DateTime.fromMillisecondsSinceEpoch(_settings!.goalEnd), _now),
                  style: AppText.headline),
            ),
          )
        else
        // Dia do relatório
        Row(
          children: [
            IconButton(
              tooltip: 'Dia anterior',
              constraints: const BoxConstraints(minWidth: 44, minHeight: 44),
              icon: const Icon(Icons.chevron_left_rounded),
              onPressed: () => _shift(-1),
            ),
            Expanded(
              child: Text(reportDayLabel(_day, _now), textAlign: TextAlign.center, style: AppText.headline),
            ),
            IconButton(
              tooltip: 'Próximo dia',
              constraints: const BoxConstraints(minWidth: 44, minHeight: 44),
              icon: const Icon(Icons.chevron_right_rounded),
              onPressed: _isToday ? null : () => _shift(1),
            ),
          ],
        ),
        const SizedBox(height: 10),
        RepaintBoundary(
          key: _shotKey,
          child: Container(
            color: Neon.bg,
            padding: const EdgeInsets.symmetric(vertical: 6),
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: shot),
          ),
        ),
        if (!empty) ...[
          const SizedBox(height: 16),
          Row(children: [
            Expanded(
              flex: 3,
              child: OutlinedButton.icon(
                onPressed: _busy ? null : _share,
                style: OutlinedButton.styleFrom(minimumSize: const Size(44, 48)),
                icon: const Icon(Icons.ios_share_rounded, size: 18),
                label: const Text('Compartilhar'),
              ),
            ),
            const SizedBox(width: 8),
            Expanded(
              flex: 2,
              child: OutlinedButton.icon(
                onPressed: _busy ? null : _save,
                style: OutlinedButton.styleFrom(minimumSize: const Size(44, 48)),
                icon: const Icon(Icons.download_rounded, size: 18),
                label: const Text('Salvar'),
              ),
            ),
          ]),
          if (widget.onAsk != null && _mode == ReportMode.day) ...[
            const SizedBox(height: 16),
            FilledButton.tonalIcon(
              onPressed: () => widget.onAsk!(question),
              icon: const Icon(Icons.auto_awesome_rounded, size: 18),
              label: const Text('Perguntar ao Assistente sobre este dia'),
            ),
          ],
        ],
      ],
    );
  }
}

/// Barra do aproveitamento: parte em corrida (ciano) e ociosa (cinza).
class _ShareBar extends StatelessWidget {
  const _ShareBar({required this.share});
  final double share;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: '${(share * 100).round()}% em corrida',
      child: LinearProgressIndicator(
        value: share,
        minHeight: 8,
        color: Neon.cyan,
        backgroundColor: Neon.textDim.withValues(alpha: 0.25),
        borderRadius: BorderRadius.circular(Radii.xs),
      ),
    );
  }
}
