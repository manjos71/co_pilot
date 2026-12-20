import 'dart:math' as math;

import '../bridge.dart';
import '../widgets/chart_view.dart';
import 'day_report.dart';

/// Ganho de um dia do mês: bruto (corridas + recompensas + taxas de deslocamento, como o "Ganho do dia" do Relatório) e
/// líquido (bruto − custo do veículo lançado nos cards − pedágios).
class MonthDay {
  const MonthDay(this.day, this.gross, this.net, this.rides, {this.hours = 0, this.revenue = 0});
  final int day;
  final double gross;
  final double net;
  final int rides;

  /// Horas trabalhadas no dia (sem pausas), como o Relatório do dia.
  final double hours;

  /// Ganho só das corridas (sem recompensas), base do R$/h do Relatório do dia.
  final double revenue;
  bool get worked => gross > 0.005;
}

/// Ganhos do mês dia a dia, acumulado e projeção pelo ritmo: média por dia trabalhado × dias do mês
/// (ex.: R$ 200/dia em 3 dias, mês de 30 dias → R$ 6.000). Soma o histórico e os ganhos guardados no
/// "Limpar histórico" ([merge]), então limpar o histórico não muda o mês.
class MonthEarnings {
  MonthEarnings._(this.month, this.days, this.daysInMonth, this.isCurrent, this.hasCost);

  /// Primeiro dia do mês.
  final DateTime month;

  /// Do dia 1 até hoje (mês atual) ou até o último dia (mês passado).
  final List<MonthDay> days;
  final int daysInMonth;
  final bool isCurrent;

  /// Algum card do mês tem custo do veículo ou pedágio (senão o líquido é igual ao bruto).
  final bool hasCost;

  /// Histórico + ganhos guardados, sem repetir o mesmo card (vale o do histórico).
  static List<OfferRecord> merge(List<OfferRecord> history, List<OfferRecord> archive) {
    if (archive.isEmpty) return history;
    final times = {for (final o in history) o.time};
    return [...history, for (final o in archive) if (!times.contains(o.time)) o];
  }

  static MonthEarnings build(List<OfferRecord> all, DateTime month, {DateTime? now}) {
    final n = now ?? DateTime.now();
    final first = DateTime(month.year, month.month);
    final next = DateTime(month.year, month.month + 1);
    final daysInMonth = DateTime(month.year, month.month + 1, 0).day;
    final isCurrent = n.year == first.year && n.month == first.month;
    final lastDay = isCurrent ? n.day : (n.isBefore(first) ? 0 : daysInMonth);
    final inMonth = all
        .where((o) => o.time >= first.millisecondsSinceEpoch && o.time < next.millisecondsSinceEpoch)
        .toList();
    final days = <MonthDay>[];
    var hasCost = false;
    for (var d = 1; d <= lastDay; d++) {
      final r = DayReport.build(inMonth, day: DateTime(month.year, month.month, d), now: n);
      final cost = r.operatingCost + r.tolls;
      if (cost > 0.005) hasCost = true;
      days.add(MonthDay(d, r.totalEarnings, r.totalEarnings - cost, r.completed.length,
          hours: r.workHours, revenue: r.revenue));
    }
    return MonthEarnings._(first, days, daysInMonth, isCurrent, hasCost);
  }

  double get gross => days.fold(0.0, (a, d) => a + d.gross);
  double get net => days.fold(0.0, (a, d) => a + d.net);
  int get rides => days.fold(0, (a, d) => a + d.rides);
  int get workedDays => days.where((d) => d.worked).length;
  bool get isEmpty => workedDays == 0;

  /// Horas trabalhadas no mês e a média por dia trabalhado.
  double get hours => days.fold(0.0, (a, d) => a + d.hours);
  double get avgHours => workedDays == 0 ? 0 : hours / workedDays;

  /// R$/h do mês: ganho das corridas ÷ horas trabalhadas (todas as horas do mês juntas, como o "Por hora trabalhada"
  /// do Relatório do dia; não é a média das médias de cada dia). Null sem horas.
  double? get perHour {
    if (hours < 0.05) return null;
    return days.fold(0.0, (a, d) => a + d.revenue) / hours;
  }

  /// Média por dia trabalhado (dia com ganho).
  double get avgGross => workedDays == 0 ? 0 : gross / workedDays;
  double get avgNet => workedDays == 0 ? 0 : net / workedDays;

  /// Projeção do mês no ritmo atual: média por dia trabalhado × dias do mês. Mês passado: o que de fato fez.
  double get projectedGross => isCurrent ? avgGross * daysInMonth : gross;
  double get projectedNet => isCurrent ? avgNet * daysInMonth : net;

  static double _step(double maxV) {
    for (final s in [10.0, 25.0, 50.0, 100.0, 250.0, 500.0, 1000.0, 2500.0]) {
      if (maxV / s <= 10) return s;
    }
    return 5000.0;
  }

  static double _r(double v) => (v * 100).round() / 100;

  /// Linha do ganho acumulado dia a dia (bruto e líquido), com a projeção tracejada até o fim do mês.
  ChartSpec accumulatedChart() {
    var accG = 0.0, accN = 0.0;
    final g = <ChartPoint>[], l = <ChartPoint>[];
    for (final d in days) {
      accG += d.gross;
      accN += d.net;
      g.add(ChartPoint(d.day.toDouble(), _r(accG)));
      l.add(ChartPoint(d.day.toDouble(), _r(accN)));
    }
    final last = days.isEmpty ? 1.0 : days.last.day.toDouble();
    final showProj = isCurrent && workedDays > 0 && days.length < daysInMonth;
    final top = [accG, if (showProj) projectedGross].reduce(math.max);
    return ChartSpec(
      title: 'Ganho acumulado no mês',
      kind: ChartKind.line,
      xLabel: 'Dia do mês',
      yLabel: 'R\$',
      xStartMin: 1,
      xEndMin: daysInMonth.toDouble(),
      xStepMin: 1,
      yStep: _step(top),
      yMin: 0,
      xTickLabels: [for (var d = 1; d <= daysInMonth; d++) '$d'],
      series: [
        ChartSeries('Bruto', g),
        if (hasCost) ChartSeries('Líquido', l, labelLastOnly: true),
        if (showProj)
          ChartSeries('Projeção (ritmo)', [ChartPoint(last, _r(accG)), ChartPoint(daysInMonth.toDouble(), _r(projectedGross))],
              dashed: true, colorIndex: 2, labelLastOnly: true),
      ],
    );
  }

  /// Barras do ganho bruto de cada dia.
  ChartSpec dailyChart() {
    final cats = [for (final d in days) '${d.day}'];
    final pts = [for (var i = 0; i < days.length; i++) ChartPoint(i.toDouble(), days[i].gross.roundToDouble(), label: cats[i])];
    final maxV = pts.isEmpty ? 10.0 : pts.map((p) => p.y).reduce(math.max);
    return ChartSpec(
      title: 'Ganho bruto por dia',
      kind: ChartKind.bar,
      xLabel: 'Dia do mês',
      yLabel: 'R\$',
      yStep: _step(maxV),
      yMin: 0,
      categories: cats,
      series: [ChartSeries('', pts)],
    );
  }
}
