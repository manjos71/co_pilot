import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/services/travel_time.dart';

const _min = 60000;
const _t0 = 1796742000000;

OfferRecord _ride(int at, {int? accepted, int? ended, int? canceled, String source = '99', int totalMin = 20, int? bidNotTaken}) =>
    OfferRecord.fromMap({
      'time': at,
      'source': source,
      'price': 20.0,
      'pickupKm': 1.0,
      'pickupMin': 5,
      'tripKm': 5.0,
      'tripMin': totalMin - 5,
      'perKm': 3.0,
      'perHour': 60.0,
      'totalKm': 6.0,
      'totalMin': totalMin,
      'accepted': accepted != null,
      'acceptedAt': accepted,
      'tripStartedAt': ended == null ? null : (accepted ?? at) + 5 * _min,
      'tripEndedAt': ended,
      'canceledAt': canceled,
      'bidNotTakenAt': bidNotTaken,
    });

void main() {
  test('sem corrida em andamento, o deslocamento começa no aceite', () {
    final r = withTravelStarts([_ride(_t0, accepted: _t0, ended: _t0 + 25 * _min)]).single;
    expect(r.travelStartAt, _t0);
    expect(r.actualDurationMin, 25);
    expect(r.durationArrow, 'DOWN'); // previsto 20
  });

  test('aceita durante outra corrida (outra plataforma): começa no fim da anterior', () {
    final prev = _ride(_t0, accepted: _t0, ended: _t0 + 30 * _min, source: '99');
    final next = _ride(_t0 + 20 * _min, accepted: _t0 + 20 * _min, ended: _t0 + 48 * _min, source: 'Uber');
    final out = withTravelStarts([next, prev]);
    final n = out.firstWhere((o) => o.source == 'Uber');
    expect(n.travelStartAt, _t0 + 30 * _min);
    expect(n.actualDurationMin, 18);
    expect(n.durationArrow, 'UP');
    expect(out.firstWhere((o) => o.source == '99').travelStartAt, _t0);
  });

  test('anterior cancelada depois do aceite: começa no cancelamento', () {
    final prev = _ride(_t0, accepted: _t0, canceled: _t0 + 10 * _min);
    final next = _ride(_t0 + 5 * _min, accepted: _t0 + 5 * _min, ended: _t0 + 35 * _min);
    final n = withTravelStarts([next, prev]).firstWhere((o) => o.time == _t0 + 5 * _min);
    expect(n.travelStartAt, _t0 + 10 * _min);
    expect(n.actualDurationMin, 25);
  });

  test('contraproposta que não veio e oferta não aceita não contam', () {
    final bid = _ride(_t0, accepted: _t0, ended: _t0 + 40 * _min, bidNotTaken: _t0 + 1 * _min);
    final offer = _ride(_t0 + 1 * _min);
    final next = _ride(_t0 + 2 * _min, accepted: _t0 + 2 * _min, ended: _t0 + 30 * _min);
    final out = withTravelStarts([next, offer, bid]);
    expect(out.firstWhere((o) => o.time == _t0 + 2 * _min).travelStartAt, _t0 + 2 * _min);
    expect(out.firstWhere((o) => o.time == _t0 + 1 * _min).travelStartAt, isNull);
  });
}
