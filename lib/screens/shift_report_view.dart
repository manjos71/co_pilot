import 'package:flutter/material.dart';

import '../bridge.dart';
import '../services/day_report.dart';
import '../theme.dart';
import '../widgets/bento.dart';
import '../widgets/chart_view.dart';
import '../widgets/ui_states.dart';

/// Segmento "Relatório" do Assistente: o resumo do dia direto do histórico, sem IA. Setas trocam o dia; o botão no
/// fim leva a pergunta ao Chat (a IA detalha).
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

class _ShiftReportViewState extends State<ShiftReportView> {
  late DateTime _now = widget.now ?? DateTime.now();
  late DateTime _day = DateTime(_now.year, _now.month, _now.day);

  bool get _isToday => _day == DateTime(_now.year, _now.month, _now.day);

  void _shift(int days) => setState(() {
        _now = widget.now ?? DateTime.now();
        _day = DateTime(_day.year, _day.month, _day.day + days);
      });

  @override
  Widget build(BuildContext context) {
    if (!widget.loaded) return const LoadingState(message: 'Lendo o histórico');
    final r = DayReport.build(widget.history, day: _day, now: _now);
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

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
      children: [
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
        if (empty)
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
            title: 'Ganho do dia',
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
          if (r.hasCost) ...[
            const SizedBox(height: 12),
            BentoTile(
              icon: Icons.local_gas_station_rounded,
              color: Neon.amber,
              title: 'Custos e lucro',
              value: 'Lucro ${brl(r.revenue - r.operatingCost - r.tolls)}',
              subtitle: [
                if (r.operatingCost > 0) 'custo do veículo ${brl(r.operatingCost)}',
                if (r.tolls > 0) 'pedágios ${brl(r.tolls)}',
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
          if (widget.onAsk != null) ...[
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
