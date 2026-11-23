import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/services/day_report.dart';
import 'package:gcodeflow/widgets/chart_view.dart';

int at(int h, int m) => DateTime(2026, 11, 17, h, m).millisecondsSinceEpoch;

OfferRecord ride(String src, double price, int t, {int? acc, int? start, int? end, int? canc}) => OfferRecord.fromMap({
      'time': t, 'source': src, 'price': price, 'perKm': 2.0, 'perHour': 40.0, 'totalKm': 8.0, 'totalMin': 25,
      'pickupKm': 1.0, 'pickupMin': 5, 'tripKm': 7.0, 'tripMin': 20,
      'accepted': acc != null, 'acceptedAt': acc, 'tripStartedAt': start, 'tripEndedAt': end, 'canceledAt': canc,
    });

void main() {
  test('relatório do dia: só realizadas são ganho; série R\$/h ao longo da jornada', () {
    final h = [
      ride('99', 17.6, at(5, 55), acc: at(5, 55), start: at(6, 2), end: at(6, 15)),
      ride('Uber', 59.71, at(5, 55), acc: at(5, 55)), // aceita sem início: não é ganho
      ride('99', 30, at(7, 9), acc: at(7, 9), start: at(7, 18), end: at(7, 57)),
      ride('inDrive', 48, at(11, 35), acc: at(11, 35), start: at(11, 45), canc: at(12, 40)), // cancelada
      ride('Uber', 12, at(5, 30)), // só lida — início da jornada
    ];
    final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    expect(r.completed.length, 2);
    expect(r.revenue, closeTo(47.6, 0.001));
    expect(DayReport.hhmm(r.journeyStart!), '05:30');
    final s = r.perHourSeries;
    expect(s.length, 2);
    expect(s.first.value, closeTo(17.6 / (45 / 60), 0.01)); // 05:30 → 06:15
    final c = r.perHourChart(stepMin: 30, stepY: 5);
    expect(c.xStartMin, 5 * 60 + 30);
    expect(c.xStepMin, 30);
    expect(c.yStep, 5);
    expect(r.toAiContext(), contains('ACEITA SEM INÍCIO'));
  });

  test('recompensas entram no ganho total do dia (22/11: 99 R\$ 184,67 + R\$ 44,07 = R\$ 228,74)', () {
    final h = [
      ride('99', 184.67, at(11, 25), acc: at(11, 25), start: at(11, 30), end: at(17, 47)),
      OfferRecord.fromMap({'time': at(20, 41), 'source': '99', 'price': 44.07, 'entryType': 'bonus', 'perKm': 0.0, 'perHour': 0.0,
        'totalKm': 0.0, 'totalMin': 0, 'pickupKm': 0.0, 'pickupMin': 0, 'tripKm': 0.0, 'tripMin': 0, 'accepted': false}),
    ];
    final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 23));
    expect(r.revenue, closeTo(184.67, 0.001));
    expect(r.bonusTotal, closeTo(44.07, 0.001));
    expect(r.totalEarnings, closeTo(228.74, 0.001));
    expect(r.toAiContext(), contains('R\$ 228,74'));
    expect(r.toPlainText(), contains('Ganho total: R\$ 228,74'));
  });

  test('data pedida na pergunta', () {
    final now = DateTime(2026, 11, 23, 10); // segunda-feira
    DateTime? f(String q) => DayReport.dateFromQuestion(q, now);
    expect(f('relatório de hoje'), isNull);
    expect(f('quanto ganhei ontem?'), DateTime(2026, 11, 22));
    expect(f('e anteontem'), DateTime(2026, 11, 21));
    expect(f('relatório do dia 22/11'), DateTime(2026, 11, 22));
    expect(f('ganhos em 15/10/2026'), DateTime(2026, 10, 15));
    expect(f('resumo do dia 20'), DateTime(2026, 11, 20));
    expect(f('resumo do dia 30'), DateTime(2026, 10, 30)); // ainda não chegou neste mês
    expect(f('corridas de 22 de novembro'), DateTime(2026, 11, 22));
    expect(f('como foi domingo?'), DateTime(2026, 11, 22));
    expect(f('e a sexta'), DateTime(2026, 11, 20));
  });

  test('gráfico descrito pela IA em JSON', () {
    final spec = ChartSpec.fromJson(
        '{"titulo":"R\$/h","tipo":"linha","x":{"rotulo":"Horário","inicio":"05:40","fim":"15:10","passoMin":30},'
        '"y":{"rotulo":"R\$/h","passo":5},"series":[{"nome":"R\$/h","pontos":[["06:15",23.5],["07:57",19.8]]}]}');
    expect(spec, isNotNull);
    expect(spec!.xStartMin, 5 * 60 + 30); // arredonda para a escala de 30 min
    expect(spec.xEndMin, 15 * 60 + 30);
    expect(spec.series.first.points.length, 2);
    final bars = ChartSpec.fromJson('{"tipo":"barras","series":[{"nome":"Faturamento","pontos":[["Uber",84],["99",75.5]]}]}');
    expect(bars!.kind, ChartKind.bar);
    expect(bars.categories, ['Uber', '99']);
  });

  test('gráfico real da IA (18/11 09:17) é reconhecido', () {
    const reply = 'Aqui está o gráfico:\n\n```grafico\n{\n  "titulo": "R\$/h na jornada - 18/11/2026",\n  "tipo": "linha",\n'
        '  "x": {"rotulo": "Horário", "inicio": "06:20", "fim": "09:14", "passoMin": 30},\n'
        '  "y": {"rotulo": "R\$/h", "passo": 5, "min": 0},\n'
        '  "series": [{"nome": "R\$/h", "pontos": [["06:44", 54.05], ["07:29", 50.37], ["09:14", 37.79]]}]\n}\n```\n\nBora!';
    final fence = RegExp(r'```[ \t]*([\wçãáéíóú-]*)[ \t]*\n?([\s\S]*?)```', caseSensitive: false);
    final m = fence.firstMatch(reply)!;
    expect(m.group(1), 'grafico');
    final spec = ChartSpec.fromJson(m.group(2)!.trim());
    expect(spec, isNotNull);
    expect(spec!.series.first.points.length, 3);
    expect(spec.xStartMin, 6 * 60);
  });
}
