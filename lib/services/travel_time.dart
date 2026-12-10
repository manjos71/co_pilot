import '../bridge.dart';

/// Início do DESLOCAMENTO ao embarque de cada corrida aceita, de qualquer plataforma:
/// - sem corrida em andamento, é o aceite;
/// - aceita durante outra corrida (ou com outra a caminho), é o fim/cancelamento da anterior: só aí o motorista vai
///   ao embarque desta.
/// Com ele, a duração real (deslocamento → fim) e a seta ▲/▼ ficam comparáveis com o previsto da oferta
/// (embarque + viagem), e as horas em corrida não contam duas vezes o mesmo tempo. Nada é gravado.
List<OfferRecord> withTravelStarts(List<OfferRecord> records) {
  int acceptOf(OfferRecord o) => o.acceptedAt ?? o.time;
  int? closeOf(OfferRecord o) => o.tripEndedAt ?? o.canceledAt;
  bool live(OfferRecord o) => o.accepted && !o.isBonus && o.bidNotTakenAt == null;

  // Aceitas em ordem de aceite, para olhar só as vizinhas
  final accepted = records.where(live).toList()..sort((a, b) => acceptOf(a).compareTo(acceptOf(b)));
  final starts = <int, int>{};
  const window = 6 * 3600 * 1000; // uma corrida não dura mais que isso
  for (var i = 0; i < accepted.length; i++) {
    final o = accepted[i];
    final acc = acceptOf(o);
    // Reserva aceita com antecedência: o deslocamento conta a partir do embarque registrado
    if (o.reservation && o.tripStartedAt != null) {
      starts[o.time] = o.tripStartedAt!;
      continue;
    }
    var start = acc;
    final end = closeOf(o);
    for (var j = i - 1; j >= 0; j--) {
      final p = accepted[j];
      if (acc - acceptOf(p) > window) break;
      final pEnd = closeOf(p);
      if (pEnd == null || pEnd <= start) continue;
      // A anterior terminou depois deste aceite (e antes do fim desta): o deslocamento começa no fim dela
      if (end == null || pEnd <= end) start = pEnd;
    }
    starts[o.time] = start;
  }

  return [
    for (final o in records)
      if (!starts.containsKey(o.time))
        o
      else
        _withDuration(o, starts[o.time]!),
  ];
}

OfferRecord _withDuration(OfferRecord o, int start) {
  final end = o.tripEndedAt;
  if (end == null || end <= start) return o.copyWith(travelStartAt: start);
  final real = ((end - start) ~/ 60000).clamp(1, 24 * 60);
  final diff = real - o.totalMin;
  return o.copyWith(
    travelStartAt: start,
    actualDurationMin: real,
    durationDiffMin: diff,
    durationArrow: real < o.totalMin ? 'UP' : (real > o.totalMin ? 'DOWN' : 'EQUAL'),
  );
}
