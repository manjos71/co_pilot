import '../bridge.dart';
import 'day_report.dart';

/// Andamento da meta de ganho do turno: quanto já entrou no período, o ritmo atual (R$/h sem pausas, o mesmo do
/// cartão "Hoje") e, por ele, quando a meta chega, ou quanto por hora falta fazer até o prazo.
class GoalStatus {
  const GoalStatus({
    required this.amount,
    required this.earned,
    required this.start,
    required this.end,
    required this.now,
    this.rate,
  });

  final double amount;
  final double earned;
  final DateTime start;
  final DateTime end;
  final DateTime now;

  /// R$/h atual (null sem tempo trabalhado ainda).
  final double? rate;

  bool get reached => earned >= amount;
  double get remaining => (amount - earned).clamp(0, double.infinity).toDouble();
  double get progress => amount <= 0 ? 0 : (earned / amount).clamp(0, 1).toDouble();
  double get hoursLeft => end.difference(now).inSeconds / 3600.0;

  /// Quando a meta chega mantendo o ritmo atual (null sem ritmo).
  DateTime? get eta {
    final r = rate;
    if (reached) return now;
    if (r == null || r <= 0) return null;
    return now.add(Duration(seconds: (remaining / r * 3600).round()));
  }

  /// No ritmo atual chega antes do prazo.
  bool get onTrack => reached || (eta != null && !eta!.isAfter(end));

  /// R$/h que precisa fazer daqui ao prazo.
  double? get neededRate => hoursLeft > 0.01 ? remaining / hoursLeft : null;

  /// Como está indo: feliz (chega no prazo), preocupado (falta acelerar até 25%, ou ainda sem ritmo) ou triste.
  GoalMood get mood {
    if (onTrack) return GoalMood.happy;
    final r = rate, need = neededRate;
    if (r == null || r <= 0) return GoalMood.worried;
    if (need == null) return GoalMood.sad;
    return need <= r * 1.25 ? GoalMood.worried : GoalMood.sad;
  }
}

enum GoalMood {
  happy('😄'),
  worried('😟'),
  sad('😢');

  const GoalMood(this.emoji);
  final String emoji;
}

/// Meta em andamento agora (null sem meta, antes do início ou depois do prazo).
GoalStatus? goalStatus(List<OfferRecord> history, AppSettings s, {DateTime? now}) {
  if (s.goalAmount <= 0 || s.goalEnd <= s.goalStart) return null;
  final n = now ?? DateTime.now();
  final start = DateTime.fromMillisecondsSinceEpoch(s.goalStart);
  final end = DateTime.fromMillisecondsSinceEpoch(s.goalEnd);
  if (n.isBefore(start) || !n.isBefore(end)) return null;
  final r = DayReport.buildRange(history, start, n, now: n);
  final earned = r.totalEarnings;
  final h = r.workHours;
  return GoalStatus(
    amount: s.goalAmount,
    earned: earned,
    start: start,
    end: end,
    now: n,
    rate: h > 0.05 && earned > 0 ? earned / h : null,
  );
}
