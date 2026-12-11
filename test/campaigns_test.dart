import 'package:gcodeflow/bridge.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('campanha do inDrive: etiqueta só nas corridas que contam', () {
    final s = InDriveCampaignStatus.fromMap({
      'config': '{"start":"2026-12-10","end":"2026-12-11","rides":9,"bonus":36.0}',
      'active': true,
      'today': '2026-12-11',
      'done': 2,
      'rideTimes': [100, 200],
    });
    expect(s.tagFor(200), 'Campanha inDrive: corrida 2/9 para bônus R\$ 36');
    expect(s.tagFor(300), isNull);
  });

  test('campanha da 99: desligada (data vazia) vira nula', () {
    expect(Campaign99Config.fromJsonString('{"day":"","phases":[]}'), isNull);
    final c = Campaign99Config.fromJsonString(
        '{"day":"2026-12-11","phases":[{"rides":8,"pct":7},{"rides":3,"pct":20}],"cap":300,"tfMin":80,"adjust":1}')!;
    expect(c.totalRides, 11);
    expect(c.adjust, 1);
  });
}
