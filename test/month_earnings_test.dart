import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/services/month_earnings.dart';

int at(int d, int h, [int m = 0]) => DateTime(2026, 12, d, h, m).millisecondsSinceEpoch;

OfferRecord done(double price, int t, {double? cost, double? netPrice}) => OfferRecord.fromMap({
      'time': t, 'source': '99', 'price': price, 'netPrice': netPrice, 'totalKm': 8.0, 'totalMin': 25,
      'accepted': true, 'acceptedAt': t, 'tripStartedAt': t + 300000, 'tripEndedAt': t + 1500000,
      'operatingCost': cost,
    });

OfferRecord bonus(double v, int t) =>
    OfferRecord.fromMap({'time': t, 'source': '99', 'price': v, 'entryType': 'bonus', 'accepted': false});

void main() {
  final now = DateTime(2026, 12, 3, 20);

  test('projeção: média por dia trabalhado × dias do mês (R\$ 200/dia em 3 dias → R\$ 6.200 em dezembro)', () {
    final h = [
      done(150, at(1, 8)), bonus(50, at(1, 18)),
      done(120, at(2, 9)), done(80, at(2, 14)),
      done(200, at(3, 10)),
    ];
    final m = MonthEarnings.build(h, DateTime(2026, 12), now: now);
    expect(m.days.length, 3);
    expect(m.workedDays, 3);
    expect(m.gross, closeTo(600, 0.001));
    expect(m.avgGross, closeTo(200, 0.001));
    expect(m.daysInMonth, 31);
    expect(m.projectedGross, closeTo(6200, 0.001));
    expect(m.rides, 4);
    // Sem custo nos cards: líquido = bruto
    expect(m.hasCost, isFalse);
    expect(m.net, closeTo(600, 0.001));
  });

  test('dia de folga não baixa a média; líquido desconta o custo do veículo dos cards', () {
    final h = [done(200, at(1, 8), cost: 40), done(100, at(3, 8), cost: 20)];
    final m = MonthEarnings.build(h, DateTime(2026, 12), now: now);
    expect(m.workedDays, 2);
    expect(m.avgGross, closeTo(150, 0.001));
    expect(m.projectedGross, closeTo(150 * 31, 0.001));
    expect(m.hasCost, isTrue);
    expect(m.net, closeTo(240, 0.001));
    expect(m.projectedNet, closeTo(120 * 31, 0.001));
  });

  test('histórico limpo: os ganhos guardados contam, sem repetir o card que ainda está no histórico', () {
    final archive = [done(150, at(1, 8)), done(120, at(2, 9))];
    final history = [done(120, at(2, 9)), done(200, at(3, 10))];
    final m = MonthEarnings.build(MonthEarnings.merge(history, archive), DateTime(2026, 12), now: now);
    expect(m.gross, closeTo(470, 0.001));
    // Só o histórico (sem a cópia) perderia o dia 1
    expect(MonthEarnings.build(history, DateTime(2026, 12), now: now).gross, closeTo(320, 0.001));
  });

  test('outros meses ficam de fora; mês passado: projeção = o que fez', () {
    final h = [done(100, DateTime(2026, 11, 30, 10).millisecondsSinceEpoch), done(200, at(1, 8))];
    final nov = MonthEarnings.build(h, DateTime(2026, 11), now: now);
    expect(nov.days.length, 30);
    expect(nov.gross, closeTo(100, 0.001));
    expect(nov.isCurrent, isFalse);
    expect(nov.projectedGross, closeTo(100, 0.001));
    expect(MonthEarnings.build(h, DateTime(2026, 12), now: now).gross, closeTo(200, 0.001));
  });

  test('gráficos: acumulado por dia com a projeção tracejada até o dia 31; barras de cada dia', () {
    final h = [done(100, at(1, 8)), done(300, at(3, 8))];
    final m = MonthEarnings.build(h, DateTime(2026, 12), now: now);
    final c = m.accumulatedChart();
    final gross = c.series.first;
    expect(gross.points.map((p) => p.y).toList(), [100, 100, 400]);
    final proj = c.series.last;
    expect(proj.dashed, isTrue);
    expect(proj.points.last.x, 31);
    expect(proj.points.last.y, closeTo(200 * 31, 0.01));
    expect(c.xTickLabels.length, 31);
    final b = m.dailyChart();
    expect(b.categories, ['1', '2', '3']);
    expect(b.series.first.points.map((p) => p.y).toList(), [100, 0, 300]);
  });

  test('mês sem ganho fica vazio', () {
    final m = MonthEarnings.build(const [], DateTime(2026, 12), now: now);
    expect(m.isEmpty, isTrue);
    expect(m.projectedGross, 0);
  });

  test('horas por dia e R\$/h do mês: tudo junto, não a média das médias', () {
    // dia 1: 1 corrida de R$ 100 (25 min); dia 3: 1 de R$ 100 (25 min) → 50 min no total
    final h = [done(100, at(1, 8)), done(100, at(3, 8))];
    final m = MonthEarnings.build(h, DateTime(2026, 12), now: now);
    expect(m.hours, greaterThan(0.5));
    expect(m.avgHours, closeTo(m.hours / 2, 0.0001));
    expect(m.perHour, closeTo(200 / m.hours, 0.001));
  });

  test('sem corridas não há R\$/h', () {
    expect(MonthEarnings.build(const [], DateTime(2026, 12), now: now).perHour, isNull);
  });
}
