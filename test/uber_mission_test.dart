import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';

void main() {
  // Print do usuário: sáb 12/12 04:00 → dom 13/12 04:00, 32 viagens R$ 61, depois +4 viagens +R$ 11
  final m = UberMission(
    id: 1,
    start: DateTime(2026, 12, 12, 4),
    end: DateTime(2026, 12, 13, 4),
    phases: const [UberMissionPhase(32, 61), UberMissionPhase(4, 11)],
  );

  test('progresso por fase', () {
    expect(m.progress(1), (done: 1, phase: 0, inPhase: 1, target: 32, earned: 0.0, complete: false));
    expect(m.progress(32), (done: 32, phase: 1, inPhase: 0, target: 4, earned: 61.0, complete: false));
    expect(m.progress(35).inPhase, 3);
    expect(m.progress(36), (done: 36, phase: 1, inPhase: 4, target: 4, earned: 72.0, complete: true));
    expect(m.activeAt(DateTime(2026, 12, 13, 3, 59)), isTrue);
    expect(m.activeAt(DateTime(2026, 12, 13, 4)), isFalse);
  });

  test('status lido do Kotlin e etiqueta no histórico', () {
    final times = [for (var i = 1; i <= 37; i++) i * 1000];
    final s = UberMissionsStatus.fromMap({
      'currentId': 1,
      'missions': [
        {'config': jsonEncode(m.toJson()), 'rideTimes': times},
        {'config': '{"start":0}', 'rideTimes': []}, // inválida: ignorada
      ],
    });
    expect(s.missions, hasLength(1));
    expect(s.current?.done, 37);
    expect(s.tagFor(5000), 'Missão Uber: viagem 5/32 para R\$ 61');
    expect(s.tagFor(32000), 'Missão Uber: viagem 32/32 para R\$ 61');
    expect(s.tagFor(33000), 'Missão Uber (fase 2): viagem 1/4 para +R\$ 11');
    expect(s.tagFor(36000), 'Missão Uber (fase 2): viagem 4/4 para +R\$ 11');
    expect(s.tagFor(37000), isNull); // além da missão
    expect(s.tagFor(999), isNull);
  });

  test('viagens que o Amigão não viu somam à contagem e às etiquetas', () {
    final s = UberMissionsStatus.fromMap({
      'currentId': 1,
      'missions': [
        {'config': jsonEncode(m.copyWith(adjust: 2).toJson()), 'rideTimes': [1000, 2000]},
      ],
    });
    expect(s.current?.done, 4);
    expect(s.current?.mission.adjust, 2);
    expect(s.tagFor(1000), 'Missão Uber: viagem 3/32 para R\$ 61');
    final neg = UberMissionsStatus.fromMap({
      'currentId': 1,
      'missions': [
        {'config': jsonEncode(m.copyWith(adjust: -5).toJson()), 'rideTimes': [1000]},
      ],
    });
    expect(neg.current?.done, 0);
    expect(neg.tagFor(1000), isNull);
  });

  test('ida e volta do JSON', () {
    final back = UberMission.fromJsonString(jsonEncode(m.toJson()))!;
    expect(back.start, m.start);
    expect(back.end, m.end);
    expect(back.phases.map((p) => '${p.rides}:${p.bonus}'), ['32:61.0', '4:11.0']);
  });
}
