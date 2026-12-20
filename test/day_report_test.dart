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
  test('relatório do dia: só concluídas são ganho; série R\$/h ao longo da jornada', () {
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
    // 05:30 é só oferta lida: não é trabalho. A jornada começa na primeira corrida executada (05:55)
    expect(DayReport.hhmm(r.journeyStart!), '05:55');
    final s = r.perHourSeries;
    expect(s.length, 2);
    // 05:30 → 06:15 são 45 min, mas 05:30 → 05:55 ficou 25 min sem oferta nem corrida (pausa de 20+ min):
    // sobram 20 min trabalhados
    expect(s.first.value, closeTo(17.6 / (20 / 60), 0.01));
    final c = r.perHourChart(stepMin: 30, stepY: 5);
    expect(c.xStartMin, 5 * 60 + 30);
    expect(c.xStepMin, 30);
    expect(c.yStep, 5);
    expect(r.toAiContext(), contains('ACEITA SEM INÍCIO'));
  });

  test('pausas: 20+ min sem oferta nem corrida viram pausa; R\$/h conta só o tempo trabalhado', () {
    final h = [
      ride('Uber', 10, at(6, 0)), // início da jornada
      ride('Uber', 30, at(6, 5), acc: at(6, 5), start: at(6, 10), end: at(7, 0)),
      ride('99', 8, at(7, 20)), // só lida: ainda trabalhando (20 min depois não é pausa)
      // parou das 07:20 às 10:00
      ride('Uber', 30, at(10, 0), acc: at(10, 0), start: at(10, 5), end: at(11, 0)),
    ];
    final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    // Oferta só lida às 07:20 não é trabalho: a pausa vai do fim da corrida das 07:00 até a das 10:05
    expect(r.pauses.length, 1);
    expect(DayReport.hhmm(r.pauses.first.start), '07:00');
    expect(DayReport.hhmm(r.pauses.first.end), '10:00');
    expect(r.pauses.first.label, '3h00');
    // Jornada executada: 06:05 → 11:00 (4h55) − 3 h de pausa = 1h55 trabalhadas
    expect(r.workHours, closeTo(4 + 55 / 60 - 3, 0.01));
    final s = r.perHourSeries;
    expect(s.first.value, closeTo(30 / (55 / 60), 0.01)); // 06:05 → 07:00
    // 11:00: 60 R\$ em 5h de jornada, das quais 2h40 parado → 2h20 trabalhadas (antes dava 12/h, "despencando")
    expect(s.last.value, closeTo(60 / (4 + 55 / 60 - 3), 0.01));
    final c = r.perHourChart();
    expect(c.bands.length, 1);
    expect(c.bands.first.startMin, 7 * 60);
    expect(c.bands.first.endMin, 10 * 60);
    expect(r.toAiContext(), contains('07:00–10:00'));
  });

  test('sessões: pausa de 20+ min separa; duas jornadas iguais têm o mesmo R\$/h e o dobro do faturamento', () {
    final h = [
      ride('Uber', 30, at(6, 0), acc: at(6, 0), start: at(6, 5), end: at(7, 0)),
      ride('Uber', 30, at(6, 30), acc: at(6, 30), start: at(6, 35), end: at(7, 0)),
      // parou 20 min (07:00 → 07:20)
      ride('Uber', 30, at(7, 20), acc: at(7, 20), start: at(7, 25), end: at(8, 20)),
      ride('Uber', 30, at(7, 50), acc: at(7, 50), start: at(7, 55), end: at(8, 20)),
    ];
    final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    expect(r.pauses.length, 1);
    expect(r.sessions.length, 2);
    final a = r.sessions[0], b = r.sessions[1];
    expect(a.rides.length, 2);
    expect(b.rides.length, 2);
    expect(a.revenue, closeTo(60, 0.01));
    expect(b.revenue, closeTo(60, 0.01));
    expect(a.perHour, closeTo(b.perHour!, 0.01)); // mesmo ritmo nas duas sessões
    expect(r.revenue, closeTo(a.revenue + b.revenue, 0.01)); // dobro do faturamento no dia
    expect(a.hours + b.hours, closeTo(r.workHours, 0.01)); // sessões somam as horas trabalhadas
  });

  test('oferta vista e aceita sem executar não conta: só a corrida executada zera o relógio da pausa', () {
    // Corrida das 07:00 termina; depois só ofertas vistas e uma aceita que não foi executada, por 25 min
    final base = [
      ride('Uber', 30, at(6, 0), acc: at(6, 0), start: at(6, 5), end: at(7, 0)),
    ];
    final dentro = DayReport.build([
      ...base,
      ride('Uber', 12, at(7, 10)), // vista
      ride('99', 9, at(7, 15), acc: at(7, 15)), // aceita, não executada
      ride('Uber', 30, at(7, 15), acc: at(7, 15), start: at(7, 20), end: at(7, 50)), // executa dentro de 20 min
    ], day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    expect(dentro.pauses, isEmpty); // 07:00 → 07:20: intervalo de 20 min seria pausa; aqui a próxima é 20 min depois, então é pausa

    final fora = DayReport.build([
      ...base,
      ride('Uber', 12, at(7, 10)), // vista
      ride('99', 9, at(7, 15), acc: at(7, 15)), // aceita, não executada
      ride('Uber', 30, at(7, 40), acc: at(7, 40), start: at(7, 45), end: at(8, 20)),
    ], day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    expect(fora.pauses.length, 1);
    expect(DayReport.hhmm(fora.pauses.first.start), '07:00'); // a vista e a aceita não executada não contam
    expect(DayReport.hhmm(fora.pauses.first.end), '07:40');
  });

  test('duas corridas executadas de manhã com intervalo curto formam uma sessão só', () {
    final h = [
      ride('Uber', 30, at(7, 0), acc: at(7, 0), start: at(7, 5), end: at(7, 40)),
      ride('99', 25, at(7, 50), acc: at(7, 50), start: at(7, 55), end: at(8, 30)), // 10 min depois
    ];
    final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    expect(r.pauses, isEmpty);
    expect(r.sessions.length, 1);
    expect(r.sessions.first.rides.length, 2);
    expect(r.sessions.first.revenue, closeTo(55, 0.01));
  });

  test('gráfico da IA com pausas', () {
    final c = ChartSpec.fromJson('{"titulo":"R\$/h","tipo":"linha","x":{"inicio":"06:00","fim":"12:00","passoMin":30},'
        '"series":[{"nome":"R\$/h","pontos":[["07:00",30],["11:00",25]]}],"pausas":[["07:20","10:00"]]}')!;
    expect(c.bands.single.startMin, 440);
    expect(c.bands.single.endMin, 600);
  });

  test('card "PIN sem oferta" sem km/min não quebra a leitura (24/11: Histórico vazio)', () {
    final r = OfferRecord.fromMap({
      'time': at(8, 33), 'source': '99', 'price': 0, 'type': 'ride', 'auto': true, 'entryType': 'offer',
      'accepted': true, 'acceptedAt': at(8, 33), 'tripStartedAt': at(8, 33), 'acceptedVia': 'PIN sem oferta',
    });
    expect(r.totalKm, 0);
    expect(r.perKm, 0);
    expect(r.accepted, isTrue);
  });

  test('inDrive: ganho = valor pago ao motorista (24/11: R\$ 69 de tarifas − R\$ 8,84 de taxa = R\$ 60,16)', () {
    OfferRecord indrive(double price, int h, double fee) => OfferRecord.fromMap({
          'time': at(h, 0), 'source': 'inDrive', 'price': price, 'perKm': 2.0, 'perHour': 40.0, 'totalKm': 8.0, 'totalMin': 25,
          'pickupKm': 1.0, 'pickupMin': 5, 'tripKm': 7.0, 'tripMin': 20, 'accepted': true, 'acceptedAt': at(h, 0),
          'tripStartedAt': at(h, 5), 'tripEndedAt': at(h, 20), 'feePct': fee, 'netPrice': price * (1 - fee / 100),
        });
    final h = [indrive(43, 6, 12.81), indrive(26, 7, 12.81), ride('Uber', 20, at(8, 0), acc: at(8, 0), start: at(8, 5), end: at(8, 30))];
    final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    expect(r.revenue, closeTo(60.16 + 20, 0.02));
    expect(r.grossRevenue, closeTo(89, 0.001));
    expect(r.platformFees, closeTo(8.84, 0.02));
    expect(r.toAiContext(), contains('PAGO AO MOTORISTA'));
    expect(r.toPlainText(), contains('inDrive: 2 corrida(s) — R\$ 60,1'));
    final desconto = indrive(10, 9, 1);
    expect(desconto.netPrice, closeTo(9.90, 0.001));
  });

  test('"quanto fiz hoje": resultado por plataforma e gráfico de barras', () {
    expect(DayReport.isEarningsQuestion('quanto fiz hoje'), isTrue);
    expect(DayReport.isEarningsQuestion('Quanto ganhei ontem?'), isTrue);
    expect(DayReport.isEarningsQuestion('detalhamento por plataforma'), isTrue);
    expect(DayReport.isEarningsQuestion('qual o melhor horário para rodar'), isFalse);
    final h = [
      ride('Uber', 30, at(6, 0), acc: at(6, 0), start: at(6, 5), end: at(6, 35)),
      ride('99', 20, at(7, 0), acc: at(7, 0), start: at(7, 5), end: at(7, 25)),
      OfferRecord.fromMap({
        'time': at(8, 0), 'source': 'inDrive', 'price': 43, 'perKm': 2.0, 'perHour': 40.0, 'totalKm': 8.0, 'totalMin': 25,
        'pickupKm': 1.0, 'pickupMin': 5, 'tripKm': 7.0, 'tripMin': 20, 'accepted': true, 'acceptedAt': at(8, 0),
        'tripStartedAt': at(8, 5), 'tripEndedAt': at(8, 35), 'feePct': 12.81, 'netPrice': 43 * (1 - 0.1281),
      }),
    ];
    final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    final t = r.platformSummary();
    expect(t, contains('**Uber** — 1 corrida(s): **R\$ 30,00**'));
    expect(t, contains('**99** — 1 corrida(s): **R\$ 20,00**'));
    expect(t, contains('tarifas R\$ 43,00 − taxa R\$ 5,51 = R\$ 37,49'));
    expect(t, contains('Total do dia: R\$ 87,49'));
    final c = r.platformChart();
    expect(c.kind, ChartKind.bar);
    expect(c.categories, ['Uber', '99', 'inDrive']);
    expect(c.series.single.points.map((p) => p.y).toList(), [30.0, 20.0, 37.49]);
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

  test('taxa de deslocamento da 99 cancelada entra no ganho total, mesmo sem nenhum card de bônus (26/11)', () {
    final canceled = OfferRecord.fromMap({
      'time': at(9, 37), 'source': '99', 'price': 0.0, 'perKm': 0.0, 'perHour': 0.0, 'totalKm': 0.0, 'totalMin': 0,
      'pickupKm': 0.0, 'pickupMin': 0, 'tripKm': 0.0, 'tripMin': 0, 'accepted': true, 'acceptedAt': at(9, 37),
      'canceledAt': at(9, 37), 'cancelFee': 5.0,
    });
    final h = [ride('99', 30, at(10, 11), acc: at(10, 11), start: at(10, 15), end: at(10, 49)), canceled];
    final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    expect(r.revenue, closeTo(30, 0.001));
    expect(r.cancelFeeTotal, closeTo(5, 0.001));
    expect(r.totalEarnings, closeTo(35, 0.001));
    expect(r.toAiContext(), contains('GANHO TOTAL do dia'));
    expect(r.toAiContext(), contains('R\$ 35,00'));
    expect(r.platformSummary(), contains('taxa de deslocamento'));
    expect(r.toPlainText(), contains('Ganho total: R\$ 35,00'));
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

  test('período pedido na pergunta: de ontem a uma hora até agora', () {
    final now = DateTime(2026, 11, 18, 2, 15);
    ({DateTime from, DateTime to})? f(String q) => DayReport.rangeFromQuestion(q, now);
    expect(f('Quanto fiz bruto de ontem às 18 até agora? Relatório por plataforma')?.from, DateTime(2026, 11, 17, 18));
    expect(f('desde ontem 18:30')?.from, DateTime(2026, 11, 17, 18, 30));
    expect(f('de ontem a partir das 19h para hoje até o momento')?.from, DateTime(2026, 11, 17, 19));
    expect(f('de ontem às 18 até agora')?.to, now);
    expect(f('quanto ganhei ontem?'), isNull); // dia inteiro, não período
    expect(f('relatório de ontem 22/11 até hoje'), isNull); // data, não hora
    expect(f('de hoje às 6 até agora'), isNull); // 06:00 de hoje ainda não chegou (agora 02:15)
  });

  test('relatório do turno que vira a noite: corridas de ontem à noite e desta madrugada', () {
    int t(int d, int h, int m) => DateTime(2026, 11, d, h, m).millisecondsSinceEpoch;
    final h = [
      ride('Uber', 99, t(17, 10, 0), acc: t(17, 10, 0), start: t(17, 10, 5), end: t(17, 10, 30)), // antes do turno
      ride('Uber', 20, t(17, 18, 10), acc: t(17, 18, 10), start: t(17, 18, 15), end: t(17, 18, 40)),
      ride('99', 30, t(17, 23, 30), acc: t(17, 23, 30), start: t(17, 23, 40), end: t(18, 0, 20)),
      ride('inDrive', 15, t(18, 1, 10), acc: t(18, 1, 10), start: t(18, 1, 15), end: t(18, 1, 50)),
    ];
    final now = DateTime(2026, 11, 18, 2, 15);
    final r = DayReport.forQuestion(h, 'Quanto fiz bruto de ontem às 18 até agora?', now: now);
    expect(r.isRange, isTrue);
    expect(r.completed.length, 3);
    expect(r.revenue, closeTo(65, 0.001));
    expect(r.platformSummary(), contains('Total bruto do período: R\$ 65,00'));
    expect(r.periodLabel, '17/11 18:00 até 18/11 02:15');
    final c = r.perHourChart();
    expect(c.xStartMin, 18 * 60);
    expect(c.series.first.points.last.x, 24 * 60 + 110); // 01:50 da madrugada continua depois das 24h
    expect(r.toAiContext(), contains('DADOS DO PERÍODO'));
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

  test('pedágio do inDrive sai do líquido; o bruto não muda', () {
    final withToll = OfferRecord.fromMap({
      'time': at(8, 0), 'source': 'inDrive', 'price': 50.0, 'netPrice': 45.0, 'toll': 7.5, 'totalKm': 20.0, 'totalMin': 40,
      'pickupKm': 2.0, 'pickupMin': 5, 'tripKm': 18.0, 'tripMin': 35,
      'accepted': true, 'acceptedAt': at(8, 0), 'tripStartedAt': at(8, 5), 'tripEndedAt': at(8, 40),
    });
    final r = DayReport.build([withToll], day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
    expect(r.revenue, closeTo(45.0, 0.001)); // bruto (pago ao motorista) igual
    expect(r.tolls, closeTo(7.5, 0.001));
    expect(r.toAiContext(), contains('Lucro líquido: R\$ 37,50'));
    expect(r.toAiContext(), contains('pedágios R\$ 7,50'));
  });

  group('aproveitamento e odômetro', () {
    tearDown(() {
      DayReport.odometer = const [];
      DayReport.perKmSetting = 0;
    });

    test('aproveitamento: tempo em corrida ÷ tempo trabalhado, sem as pausas', () {
      final h = [
        ride('99', 20, at(6, 0), acc: at(6, 0), start: at(6, 5), end: at(6, 30)), // 30 min
        ride('Uber', 20, at(6, 40), acc: at(6, 40), start: at(6, 45), end: at(7, 10)), // 30 min (10 min ocioso antes)
        // pausa 07:10 → 09:00
        ride('99', 20, at(9, 0), acc: at(9, 0), start: at(9, 5), end: at(9, 40)), // 40 min
      ];
      final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
      // trabalhado: 06:00–07:10 (70) + 09:00–09:40 (40) = 110 min; em corrida 100 min
      expect(r.workHours * 60, closeTo(110, 0.1));
      expect(r.busyHours * 60, closeTo(100, 0.1));
      expect(r.rideShareText, '91% em corrida · 9% ocioso');
    });

    test('corridas encadeadas não contam o mesmo tempo duas vezes', () {
      final h = [
        ride('99', 20, at(6, 0), acc: at(6, 0), start: at(6, 5), end: at(6, 40)),
        ride('Uber', 20, at(6, 30), acc: at(6, 30), start: at(6, 42), end: at(7, 0)), // aceita durante a anterior
      ];
      final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
      expect(r.busyHours * 60, closeTo(60, 0.1));
      expect(r.rideShare, closeTo(1.0, 0.001));
    });

    test('odômetro do turno: a leitura já são os km rodados; km sem passageiro e lucro pelo custo/km', () {
      final h = [
        ride('99', 30, at(6, 0), acc: at(6, 0), start: at(6, 5), end: at(6, 30)), // 8 km
        ride('Uber', 30, at(7, 0), acc: at(7, 0), start: at(7, 5), end: at(7, 30)), // 8 km
      ];
      DayReport.odometer = [
        OdometerReading(DateTime(2026, 11, 16, 22).millisecondsSinceEpoch, 180), // turno de ontem: não conta hoje
        OdometerReading(DateTime(2026, 11, 17, 12).millisecondsSinceEpoch, 100), // meio-dia
        OdometerReading(DateTime(2026, 11, 17, 18).millisecondsSinceEpoch, 200), // fim do turno
      ];
      DayReport.perKmSetting = 0.5;
      final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 19));
      expect(r.odoKm, 200);
      expect(r.emptyKm, closeTo(184, 0.001)); // 200 − 16 km das corridas
      expect(r.odoCost, closeTo(100, 0.001));
      expect(r.platformSummary(), contains('lucro R\$ -40,00'));
    });

    test('sessão que vira a meia-noite: o fim dela é do dia em que começou, não do seguinte', () {
      final h = [
        ride('99', 30, at(23, 30), acc: at(23, 30), start: at(23, 35), end: at(24, 6)), // acaba 00:06 do dia 18
        ride('99', 30, at(24, 40), acc: at(24, 40), start: at(24, 45), end: at(25, 0)), // dia 18
      ];
      DayReport.odometer = [OdometerReading(at(24, 6), 75.5)];
      final ontem = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 18, 6));
      expect(ontem.odoSessions.last.end?.km, 75.5);
      expect(ontem.odoKm, 75.5);
      final hoje = DayReport.build(h, day: DateTime(2026, 11, 18), now: DateTime(2026, 11, 18, 6));
      expect(hoje.odoSessions.single.end, isNull);
      // A 1ª sessão do dia seguinte continua de onde o odômetro parou
      expect(hoje.odoInitial, 75.5);
      DayReport.odometer = [...DayReport.odometer, OdometerReading(at(25, 0), 90)];
      expect(DayReport.build(h, day: DateTime(2026, 11, 18), now: DateTime(2026, 11, 18, 6)).odoKm, closeTo(14.5, 0.001));
    });

    test('zerou de novo no mesmo dia (segundo turno): soma os dois turnos', () {
      DayReport.odometer = [
        OdometerReading(DateTime(2026, 11, 17, 11).millisecondsSinceEpoch, 120), // fim do 1º turno
        OdometerReading(DateTime(2026, 11, 17, 20).millisecondsSinceEpoch, 60), // 2º turno, zerado
      ];
      final r = DayReport.build(const [], day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 21));
      expect(r.odoKm, 180);
    });

    test('sem leitura no dia: nada de km do odômetro', () {
      final r = DayReport.build([ride('99', 30, at(6, 0), acc: at(6, 0), start: at(6, 5), end: at(6, 30))],
          day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
      expect(r.odoKm, isNull);
      expect(r.odometerText, 'sem leitura do odômetro do turno');
  });
  });

  test('mensagem com o odômetro do turno', () {
    expect(DayReport.odometerShiftFrom('odômetro 100'), 100);
    expect(DayReport.odometerShiftFrom('Odometro parcial 200 km'), 200);
    expect(DayReport.odometerShiftFrom('odômetro do turno: 85,5'), 85.5);
    expect(DayReport.odometerShiftFrom('quanto fiz hoje, odômetro parcial 412 km'), 412);
    expect(DayReport.odometerShiftFrom('quanto fiz hoje?'), isNull);
  });

  group('pausa configurável e lembrete do odômetro', () {
    tearDown(() {
      DayReport.pauseMinutes = 20;
      DayReport.odometer = const [];
    });

    final h = [
      ride('99', 20, at(6, 0), acc: at(6, 0), start: at(6, 5), end: at(6, 30)),
      ride('Uber', 20, at(6, 55), acc: at(6, 55), start: at(7, 0), end: at(7, 30)), // 25 min parado antes
      ride('99', 20, at(8, 0), acc: at(8, 0), start: at(8, 5), end: at(8, 40)), // 30 min parado antes
    ];

    test('padrão 20 min: 25 e 30 min viram pausa', () {
      final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
      expect(r.pauses.length, 2);
    });

    test('30 min: só igual ou maior que 30 é pausa', () {
      DayReport.pauseMinutes = 30;
      final r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
      expect(r.pauses.length, 1);
      expect(DayReport.hhmm(r.pauses.single.start), '07:30');
    });

    test('lembrete: corrida depois da última leitura; some com a leitura nova', () {
      DayReport.odometer = [OdometerReading(at(7, 40), 60)];
      var r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
      expect(r.ridesAfterOdo.length, 1);
      expect(r.odoReminder, contains('1 corrida terminou depois da última leitura do odômetro (07:40)'));
      DayReport.odometer = [OdometerReading(at(7, 40), 60), OdometerReading(at(9, 0), 95)];
      r = DayReport.build(h, day: DateTime(2026, 11, 17), now: DateTime(2026, 11, 17, 18));
      expect(r.odoReminder, isNull);
    });
  });

  test('turnos: corridas seguidas viram um turno mesmo passando da meia-noite; 4 h sem corrida separa', () {
    int t(int d, int h, int m) => DateTime(2026, 12, d, h, m).millisecondsSinceEpoch;
    final h = [
      ride('Uber', 20, t(12, 9, 0), acc: t(12, 9, 0), start: t(12, 9, 10), end: t(12, 9, 40)), // manhã de sábado
      ride('99', 30, t(12, 20, 5), acc: t(12, 20, 5), start: t(12, 20, 15), end: t(12, 20, 50)),
      ride('Uber', 25, t(12, 23, 30), acc: t(12, 23, 30), start: t(12, 23, 40), end: t(13, 0, 25)),
      ride('Uber', 40, t(13, 1, 20), acc: t(13, 1, 20), start: t(13, 1, 30), end: t(13, 2, 10)),
      ride('Uber', 15, t(13, 10, 0)), // só lida: não abre turno
      ride('99', 18, t(13, 10, 0), acc: t(13, 10, 0), start: t(13, 10, 5), end: t(13, 10, 30)),
    ];
    final s = DayReport.shifts(h, now: DateTime(2026, 12, 13, 12));
    expect(s, hasLength(3));
    expect(DayReport.hhmm(s[1].from), '20:05');
    expect(s[1].to, DateTime(2026, 12, 13, 2, 10));
    final r = DayReport.buildRange(h, s[1].from, s[1].to.add(const Duration(minutes: 1)), now: DateTime(2026, 12, 13, 12));
    expect(r.completed.length, 3);
    expect(r.revenue, closeTo(95, 0.001));
    // Odômetro informado depois, gravado no fim do turno: entra no turno
    DayReport.odometer = [OdometerReading(s[1].to.millisecondsSinceEpoch, 131.6)];
    final r2 = DayReport.buildRange(h, s[1].from, s[1].to.add(const Duration(minutes: 1)), now: DateTime(2026, 12, 13, 12));
    expect(r2.odoKm, closeTo(131.6, 0.001));
    DayReport.odometer = const [];
  });
}
