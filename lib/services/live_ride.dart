import 'dart:math' as math;

import '../bridge.dart';
import 'travel_time.dart';

/// Fase da corrida em andamento: a caminho do embarque ou com o passageiro a bordo.
enum LivePhase { toPickup, onTrip }

/// Ritmo em relação ao previsto na oferta.
enum LivePace { ahead, onTime, late, unknown }

/// Corrida em andamento no Início (pedido de 18/12): cobre o card "Hoje" do aceite ao fim, com o R\$/h ao vivo.
///
/// A conta é a do "R\$/h real" do histórico ([OfferRecord.realPerHour]): R\$/h previsto × tempo previsto ÷ tempo
/// projetado. Tempo projetado = o real desde o início do deslocamento + o que falta. O que falta vem da hora de
/// chegada do Waze ([NavEtaInfo]) quando ela é plausível; sem ela, da previsão da oferta (atrasou → cresce minuto a
/// minuto). No tempo previsto, o R\$/h é o previsto; atrasado, cai; adiantado, sobe.
class LiveRide {
  const LiveRide({
    required this.ride,
    required this.phase,
    required this.travelStart,
    required this.now,
    required this.predictedMin,
    required this.elapsedMin,
    required this.remainingMin,
    required this.endAt,
    this.predictedPerHour,
    this.livePerHour,
    this.nav,
    this.chained = 0,
  });

  final OfferRecord ride;
  final LivePhase phase;

  /// Início do deslocamento ao embarque (o aceite; na encadeada, o fim da anterior).
  final DateTime travelStart;
  final DateTime now;

  /// Embarque + viagem previstos na oferta (min); 0 = sem previsão (card recuperado, oferta não lida).
  final int predictedMin;

  /// Do início do deslocamento até agora (min).
  final double elapsedMin;

  /// O que falta até o fim (min), pelo Waze ou pela previsão.
  final double remainingMin;

  /// Fim projetado da corrida.
  final DateTime endAt;
  final double? predictedPerHour;
  final double? livePerHour;

  /// Hora de chegada do Waze usada no "falta" (null = previsão da oferta).
  final NavEtaInfo? nav;

  /// Outras corridas aceitas e abertas (encadeadas).
  final int chained;

  double get projectedMin => elapsedMin + remainingMin;
  bool get hasPrediction => predictedMin > 0;

  /// Minutos à frente (+) ou atrás (−) do previsto.
  double get aheadMin => hasPrediction ? predictedMin - projectedMin : 0;

  LivePace get pace {
    if (!hasPrediction) return LivePace.unknown;
    if (aheadMin >= 1) return LivePace.ahead;
    if (aheadMin <= -1) return LivePace.late;
    return LivePace.onTime;
  }

  /// Minutos da fase atual (embarque: desde o deslocamento; viagem: desde o início).
  double get phaseElapsedMin => phase == LivePhase.toPickup
      ? elapsedMin
      : math.max(0.0, now.difference(DateTime.fromMillisecondsSinceEpoch(ride.tripStartedAt!)).inSeconds / 60.0);

  /// Minutos previstos da fase atual (0 = sem previsão).
  int get phasePredictedMin => phase == LivePhase.toPickup ? ride.pickupMin : ride.tripMin;

  /// Quanto da corrida já passou (0–1), para a barra.
  double get progress => projectedMin <= 0 ? 0 : (elapsedMin / projectedMin).clamp(0.0, 1.0).toDouble();

  static const _minute = 60000;

  /// Aceita e aberta: sem fim, sem cancelamento, não é lance do inDrive que o passageiro não pegou nem reserva para
  /// depois.
  static bool isOpen(OfferRecord o) =>
      !o.isBonus &&
      o.accepted &&
      o.tripEndedAt == null &&
      !o.isCanceled &&
      o.bidNotTakenAt == null &&
      !(o.reservation && o.tripStartedAt == null);

  /// Ainda é corrida em andamento, e não um fim que a leitura perdeu: viagem até o dobro do previsto + 30 min (90 no
  /// mínimo); a caminho até o triplo do embarque + 20 min (60 no mínimo).
  static bool isFresh(OfferRecord o, int nowMs) {
    final start = o.tripStartedAt;
    if (start != null) return nowMs - start <= math.max(90, o.tripMin * 2 + 30) * _minute;
    final from = o.travelStartAt ?? o.acceptedAt ?? o.time;
    return nowMs - from <= math.max(60, o.pickupMin * 3 + 20) * _minute;
  }

  /// Falta pela hora de chegada do Waze: lida há até 3 min e não vencida há mais de 2 min. Null sem navegação.
  static double? navRemaining(NavEtaInfo? nav, int nowMs) {
    if (nav == null || nowMs - nav.at > 3 * _minute) return null;
    final rem = (nav.etaAt - nowMs) / _minute;
    if (rem < -2) return null;
    return math.max(0.0, rem);
  }

  /// A corrida em andamento do [history] (a iniciada mais recente; sem ela, a próxima a buscar), ou null.
  static LiveRide? from(List<OfferRecord> history, {required DateTime now, NavEtaInfo? nav}) {
    final n = now.millisecondsSinceEpoch;
    int acc(OfferRecord o) => o.acceptedAt ?? o.time;
    final recent = [for (final o in history) if (!o.isBonus && o.accepted && n - acc(o) <= 8 * 60 * _minute) o];
    if (!recent.any(isOpen)) return null;
    final open = [
      for (final o in withTravelStarts(recent))
        if (isOpen(o) && acc(o) <= n + _minute && isFresh(o, n)) o
    ];
    if (open.isEmpty) return null;
    final started = [for (final o in open) if (o.tripStartedAt != null) o]
      ..sort((a, b) => b.tripStartedAt!.compareTo(a.tripStartedAt!));
    final waiting = [for (final o in open) if (o.tripStartedAt == null) o]..sort((a, b) => acc(a).compareTo(acc(b)));
    final r = started.isNotEmpty ? started.first : waiting.first;

    final ts = math.min(r.travelStartAt ?? acc(r), n);
    final elapsed = (n - ts) / _minute;
    final predicted = r.totalMin > 0 ? r.totalMin : r.pickupMin + r.tripMin;
    final navRem = navRemaining(nav, n);
    NavEtaInfo? used;
    double remaining;
    if (r.tripStartedAt == null) {
      // A caminho: o Waze navega até o embarque
      final p = r.pickupMin;
      final ok = navRem != null && (p <= 0 ? elapsed + navRem <= 120 : elapsed + navRem <= p * 3 + 20);
      if (ok) {
        remaining = navRem + r.tripMin;
        used = nav;
      } else {
        remaining = math.max(0.0, p - elapsed) + r.tripMin;
      }
    } else {
      // Em viagem: só vale a navegação até o destino (ex.: logo depois do início o Waze ainda mostra "chegou" ao
      // embarque — tempo de viagem curto demais para a previsão)
      final e = (n - r.tripStartedAt!) / _minute;
      final t = r.tripMin;
      final total = navRem == null ? null : e + navRem;
      final ok = total != null && (t <= 0 ? total <= 240 : total >= t * 0.3 && total <= t * 3 + 20);
      if (ok) {
        remaining = navRem!;
        used = nav;
      } else {
        remaining = math.max(0.0, t - e);
      }
    }
    final projected = elapsed + remaining;
    final value = r.netPrice;
    final predictedPh = r.perHour > 0
        ? r.perHour
        : (predicted > 0 && value > 0 ? value / (predicted / 60) : null);
    double? livePh;
    if (predictedPh != null && predicted > 0 && projected > 0) {
      livePh = predictedPh * predicted / projected;
    } else if (predicted <= 0 && value > 0 && projected >= 1) {
      livePh = value / (projected / 60); // sem previsão: pelo tempo real (e o que o Waze diz que falta)
    }
    return LiveRide(
      ride: r,
      phase: r.tripStartedAt == null ? LivePhase.toPickup : LivePhase.onTrip,
      travelStart: DateTime.fromMillisecondsSinceEpoch(ts),
      now: now,
      predictedMin: predicted,
      elapsedMin: elapsed,
      remainingMin: remaining,
      endAt: now.add(Duration(seconds: (remaining * 60).round())),
      predictedPerHour: predictedPh,
      livePerHour: livePh,
      nav: used,
      chained: open.length - 1,
    );
  }
}
