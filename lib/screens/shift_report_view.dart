import 'dart:ui' as ui;

import 'package:flutter/foundation.dart' show Uint8List;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';

import '../bridge.dart';
import '../services/day_report.dart';
import '../services/earnings_goal.dart';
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

enum ReportMode { day, shift, goal }

class _ShiftReportViewState extends State<ShiftReportView> {
  late DateTime _now = widget.now ?? DateTime.now();
  late DateTime _day = DateTime(_now.year, _now.month, _now.day);
  ReportMode _mode = ReportMode.day;
  int? _shiftIdx; // null = o turno mais recente
  AppSettings? _settings; // para a meta

  @override
  void initState() {
    super.initState();
    _loadSettings();
  }

  Future<void> _loadSettings() async {
    try {
      final s = await Native.getSettings();
      if (mounted) setState(() => _settings = s);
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
  Future<void> _editOdometer(DayReport r, DateTime stamp) async {
    final ctl = TextEditingController(
        text: r.odoLast == null ? '' : r.odoLast!.km.toStringAsFixed(1).replaceAll('.', ',').replaceAll(',0', ''));
    final last = r.odoLast;
    final saving = ValueNotifier(false);
    Future<void> act(BuildContext ctx, {bool delete = false}) async {
      final km = double.tryParse(ctl.text.trim().replaceAll(',', '.'));
      if (!delete && (km == null || km <= 0)) return;
      saving.value = true;
      try {
        if (last != null) DayReport.odometer = await Native.deleteOdometer(last.id);
        if (!delete) DayReport.odometer = await Native.addOdometer(km!, at: stamp);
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
      title: 'Odômetro do turno',
      subtitle: 'Km rodados neste período (parcial zerado no início)',
      icon: Icons.route_rounded,
      iconColor: Neon.purple,
      builder: (ctx) => Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
        TextField(
          controller: ctl,
          autofocus: true,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: const InputDecoration(labelText: 'Km rodados', suffixText: 'km'),
        ),
        const SizedBox(height: 8),
        Text(
          'Fica gravado no fim do período (${DayReport.hhmm(stamp)}), mesmo informado depois: entra no km sem '
          'passageiro, no custo e no lucro deste relatório.',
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
    }
  }

  /// Cabeçalho que só entra na imagem (a tela já mostra o recorte nos controles do topo).
  Widget _exportHeader(({DateTime from, DateTime to})? range) {
    final name = switch (_mode) { ReportMode.day => 'Dia', ReportMode.shift => 'Turno', ReportMode.goal => 'Meta' };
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
    final noun = switch (_mode) { ReportMode.day => 'dia', ReportMode.shift => 'turno', ReportMode.goal => 'período' };
    const brl = DayReport.brl;
    final empty = r.records.isEmpty && r.bonuses.isEmpty;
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
            onTap: () => _editOdometer(r, odoStamp),
          ),
        ] else if (_mode != ReportMode.day && !_capturing) ...[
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
    ];
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
      children: [
        SegmentedButton<ReportMode>(
          segments: [
            const ButtonSegment(value: ReportMode.day, label: Text('Dia')),
            const ButtonSegment(value: ReportMode.shift, label: Text('Turno')),
            if (_hasGoal) const ButtonSegment(value: ReportMode.goal, label: Text('Meta')),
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
