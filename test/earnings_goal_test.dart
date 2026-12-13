import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/services/earnings_goal.dart';

DateTime d(int h, [int m = 0, int day = 12]) => DateTime(2026, 12, day, h, m);
int at(int h, [int m = 0, int day = 12]) => d(h, m, day).millisecondsSinceEpoch;

OfferRecord ride(double price, int start, int end) => OfferRecord.fromMap({
      'time': start - 60000, 'source': 'Uber', 'price': price, 'perKm': 2.0, 'perHour': 40.0, 'totalKm': 8.0,
      'totalMin': 25, 'pickupKm': 1.0, 'pickupMin': 5, 'tripKm': 7.0, 'tripMin': 20,
      'accepted': true, 'acceptedAt': start - 60000, 'tripStartedAt': start, 'tripEndedAt': end,
    });

AppSettings goal(double v, DateTime from, DateTime to) =>
    const AppSettings().copyWith(goalAmount: v, goalStart: from.millisecondsSinceEpoch, goalEnd: to.millisecondsSinceEpoch);

void main() {
  // Rodando 18:00 → 20:00 sem pausa: 4 corridas de R$ 25 = R$ 100 em ~2 h (R$ 50/h)
  final h = [
    for (var i = 0; i < 4; i++) ride(25, at(18, i * 30 + 1), at(18, i * 30 + 29)),
  ];
  final hist = [...h, ride(30, at(2), at(2, 30))]; // 02:00, antes do início da meta: não conta

  test('no ritmo atual chega antes do prazo: mostra a hora', () {
    final g = goalStatus(hist, goal(200, d(18), d(23)), now: d(20, 30))!;
    expect(g.earned, closeTo(100, 0.01));
    expect(g.rate, closeTo(50, 1.5));
    expect(g.onTrack, isTrue);
    expect(g.eta!.isBefore(d(23)), isTrue);
    expect(g.progress, closeTo(0.5, 0.001));
    expect(g.mood, GoalMood.happy);
  });

  test('não chega no ritmo atual: mostra quanto por hora precisa até o prazo', () {
    final g = goalStatus(hist, goal(400, d(18), d(22)), now: d(20, 30))!;
    expect(g.onTrack, isFalse);
    expect(g.neededRate, closeTo(300 / 1.5, 0.01)); // faltam R$ 300 em 1h30, a ~R$ 50/h
    expect(g.mood, GoalMood.sad);
    // Faltando pouco acima do ritmo: preocupado
    expect(goalStatus(hist, goal(180, d(18), d(22)), now: d(20, 30))!.mood, GoalMood.worried); // ~R$ 53/h
  });

  test('prazo amanhã (turno que vira a noite) e meta batida', () {
    final g = goalStatus(hist, goal(100, d(18), d(2, 0, 13)), now: d(23))!;
    expect(g.reached, isTrue);
    expect(g.onTrack, isTrue);
    expect(g.remaining, 0);
  });

  test('sem meta, antes do início ou depois do prazo: nada aparece', () {
    expect(goalStatus(hist, const AppSettings(), now: d(20)), isNull);
    expect(goalStatus(hist, goal(200, d(21), d(23)), now: d(20)), isNull);
    expect(goalStatus(hist, goal(200, d(18), d(20)), now: d(20, 1)), isNull);
  });

  test('sem corrida ainda: sem ritmo, mas diz quanto por hora precisa', () {
    final g = goalStatus(const [], goal(300, d(18), d(23)), now: d(18))!;
    expect(g.rate, isNull);
    expect(g.eta, isNull);
    expect(g.onTrack, isFalse);
    expect(g.neededRate, closeTo(60, 0.01));
    expect(g.mood, GoalMood.worried);
  });
}
