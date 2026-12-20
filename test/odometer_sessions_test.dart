import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/services/day_report.dart';
import 'package:flutter_test/flutter_test.dart';

DateTime t(int h, [int m = 0]) => DateTime(2026, 12, 17, h, m);
OdometerReading end(DateTime at, double km) => OdometerReading(at.millisecondsSinceEpoch, km);
OdometerReading start(DateTime at, double km) => OdometerReading(at.millisecondsSinceEpoch, km, isStart: true);

void main() {
  final sessions = [DaySession(t(6), t(9), const []), DaySession(t(10), t(13), const [])];
  double total(List<SessionOdo> ss) => ss.where((s) => s.groupEnd).fold<double>(0.0, (a, s) => a + s.km!);

  test('só o fim da sessão 2: os km valem para as duas juntas', () {
    final ss = DayReport.sessionOdometer(sessions, [end(t(13), 120)]);
    expect(ss[0].km, 120);
    expect(ss[1].km, 120);
    expect(ss[1].shared, isTrue);
    expect(total(ss), 120);
  });

  test('sessão 1 com fim e sessão 2 com início e fim próprios', () {
    final ss = DayReport.sessionOdometer(sessions, [end(t(9), 40), start(t(10), 1200), end(t(13), 1250)]);
    expect(ss[0].km, 40);
    expect(ss[1].km, 50);
    expect(total(ss), 90);
  });

  test('sem início, a sessão 2 continua do fim da 1', () {
    expect(total(DayReport.sessionOdometer(sessions, [end(t(9), 50), end(t(13), 80)])), 80);
  });

  test('odômetro zerado entre as sessões: fim menor que o anterior conta inteiro', () {
    expect(total(DayReport.sessionOdometer(sessions, [end(t(9), 50), end(t(13), 30)])), 80);
  });

  test('só o início informado: sem km', () {
    final ss = DayReport.sessionOdometer(sessions, [start(t(6), 0)]);
    expect(ss.every((s) => s.km == null), isTrue);
  });

  test('início diferente de zero na sessão 1', () {
    final ss = DayReport.sessionOdometer(sessions, [start(t(6), 300), end(t(9), 345)]);
    expect(ss[0].km, 45);
    expect(ss[1].km, isNull);
  });
}
