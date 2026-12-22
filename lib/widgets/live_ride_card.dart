import 'package:flutter/material.dart';

import '../services/day_report.dart';
import '../services/live_ride.dart';
import '../theme.dart';

/// Corrida em andamento no lugar do card "Hoje" (Início), do aceite ao fim: R\$/h ao vivo contra o previsto, a fase,
/// os minutos e a hora prevista do fim (pelo Waze, quando ele está navegando). Toque longo volta ao "Hoje".
class LiveRideCard extends StatelessWidget {
  const LiveRideCard({
    super.key,
    required this.live,
    this.onTap,
    this.onLongPress,
    this.showHint = false,
    this.navAccess = true,
    this.onEnableNav,
  });

  final LiveRide live;
  final VoidCallback? onTap;
  final VoidCallback? onLongPress;

  /// Mostra "Toque longo: card Hoje" (só até o primeiro uso).
  final bool showHint;

  /// "Acesso a notificações" liberado: sem ele, o card oferece liberar (a única ação do card).
  final bool navAccess;
  final VoidCallback? onEnableNav;

  static const _logos = {
    'Uber': 'assets/images/logo_uber.png',
    '99': 'assets/images/logo_99.png',
    'inDrive': 'assets/images/logo_indrive.png',
  };

  static String _min(double m) => '${m.round()}';

  @override
  Widget build(BuildContext context) {
    final r = live.ride;
    final color = switch (live.pace) {
      LivePace.ahead => Neon.okGreen,
      LivePace.late => Neon.red,
      _ => Neon.cyan,
    };
    final ahead = live.aheadMin.abs().round();
    final paceText = switch (live.pace) {
      LivePace.ahead => '▲ $ahead min adiantado',
      LivePace.late => '▼ $ahead min atrasado',
      LivePace.onTime => 'no tempo previsto',
      LivePace.unknown => 'sem previsão da oferta',
    };
    final onTrip = live.phase == LivePhase.onTrip;
    final ph = live.livePerHour;
    // Valor da corrida em destaque (o que fica para o motorista), seguido do R$/h ao vivo
    final price = r.netPrice > 0 ? DayReport.brl(r.netPrice) : null;
    final perHour = ph != null ? '${DayReport.brl(ph)}/h' : null;
    final facts = [
      if (price == null) 'valor ainda não lido',
      if (live.predictedPerHour != null && live.hasPrediction) 'previsto ${DayReport.brl(live.predictedPerHour!)}/h',
      if (live.pace == LivePace.unknown && ph != null) 'até agora',
      if (r.passengerName != null) r.passengerName!,
    ];
    final phasePred = live.phasePredictedMin;
    final phaseLine = '${onTrip ? 'Viagem' : 'Embarque'} ${_min(live.phaseElapsedMin)}'
        '${phasePred > 0 ? ' de $phasePred' : ''} min';
    final source = live.nav != null ? live.nav!.app : (live.hasPrediction ? 'previsão' : null);
    final endLine = source == null ? null : 'fim ~${DayReport.hhmm(live.endAt)} · $source';
    final place = r.addressLabel(pickup: !onTrip);
    final logo = _logos[r.source];

    return Pressable(
      onTap: onTap,
      onLongPress: onLongPress,
      child: Container(
        constraints: const BoxConstraints(minHeight: 112),
        padding: const EdgeInsets.all(14),
        decoration: Glass.card(radius: Radii.lg, tint: color),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [
            Row(children: [
              if (logo != null)
                ClipRSuperellipse(
                  borderRadius: BorderRadius.circular(Radii.xs),
                  child: Image.asset(logo, width: 32, height: 32),
                )
              else
                Container(
                  width: 32,
                  height: 32,
                  decoration: ShapeDecoration(color: color.withValues(alpha: 0.15), shape: Radii.shape(Radii.sm)),
                  child: Icon(Icons.local_taxi_rounded, color: color, size: 18),
                ),
              const SizedBox(width: 10),
              Expanded(
                child: Text('Corrida em andamento',
                    maxLines: 1, overflow: TextOverflow.ellipsis, style: AppText.headline),
              ),
              const SizedBox(width: 8),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                decoration: ShapeDecoration(color: color.withValues(alpha: 0.15), shape: Radii.shape(Radii.xs)),
                child: Text(onTrip ? 'Em viagem' : 'A caminho',
                    style: AppText.caption.copyWith(color: color, fontWeight: FontWeight.w700)),
              ),
            ]),
            const SizedBox(height: 10),
            Wrap(
              crossAxisAlignment: WrapCrossAlignment.end,
              spacing: 8,
              runSpacing: 2,
              children: [
                if (price != null)
                  Text(price, style: AppText.title.copyWith(fontFeatures: const [FontFeature.tabularFigures()])),
                if (perHour != null || price == null)
                  Text(perHour ?? 'Em andamento',
                      style: AppText.title.copyWith(color: color, fontFeatures: const [FontFeature.tabularFigures()])),
                Padding(
                  padding: const EdgeInsets.only(bottom: 3),
                  child: Text(paceText, style: AppText.caption.copyWith(color: color, fontWeight: FontWeight.w600)),
                ),
              ],
            ),
            if (facts.isNotEmpty) ...[
              const SizedBox(height: 2),
              Text(facts.join('  •  '),
                  maxLines: 2, overflow: TextOverflow.ellipsis, style: AppText.caption.copyWith(color: Neon.textDim)),
            ],
            const SizedBox(height: 10),
            ClipRRect(
              borderRadius: BorderRadius.circular(Radii.xs),
              child: LinearProgressIndicator(
                value: live.progress,
                minHeight: 5,
                backgroundColor: Neon.textDim.withValues(alpha: 0.18),
                color: color,
              ),
            ),
            const SizedBox(height: 6),
            // Na mesma linha quando cabe; em tela estreita o fim desce
            SizedBox(
              width: double.infinity,
              child: Wrap(
                alignment: WrapAlignment.spaceBetween,
                spacing: 8,
                runSpacing: 2,
                children: [
                  Text(phaseLine, style: AppText.caption.copyWith(color: Neon.textDim)),
                  if (endLine != null) Text(endLine, style: AppText.caption.copyWith(color: Neon.textDim)),
                ],
              ),
            ),
            if (place != null) ...[
              const SizedBox(height: 4),
              Text('${onTrip ? 'Destino' : 'Embarque'}: $place',
                  maxLines: 1, overflow: TextOverflow.ellipsis, style: AppText.caption.copyWith(color: Neon.textDim)),
            ],
            if (live.chained > 0) ...[
              const SizedBox(height: 4),
              Text('+${live.chained} ${live.chained == 1 ? 'corrida encadeada' : 'corridas encadeadas'}',
                  style: AppText.caption.copyWith(color: Neon.amber, fontWeight: FontWeight.w600)),
            ],
            if (!navAccess && onEnableNav != null) ...[
              const SizedBox(height: 4),
              TextButton.icon(
                onPressed: onEnableNav,
                style: TextButton.styleFrom(minimumSize: const Size(44, 48), padding: EdgeInsets.zero),
                icon: const Icon(Icons.navigation_rounded, size: 18),
                label: const Text('Ler a hora de chegada do Waze'),
              ),
            ],
            if (showHint) ...[
              const SizedBox(height: 4),
              Text('Toque longo: card Hoje', style: AppText.caption.copyWith(color: Neon.textDim)),
            ],
          ],
        ),
      ),
    );
  }
}
