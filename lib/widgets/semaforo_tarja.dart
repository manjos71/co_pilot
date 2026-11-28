import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';

/// Widget visual que reproduz a Tarja flutuante do Semáforo (conforme imagem 3).
/// Usado como preview interativo nas configurações e no histórico.
class SemaforoTarjaWidget extends StatelessWidget {
  const SemaforoTarjaWidget({
    super.key,
    required this.source,
    required this.totalKm,
    required this.totalMin,
    required this.price,
    this.rating,
    required this.config,
    this.onTap,
    this.isBlacklisted = false,
    this.matchedBlacklist,
    this.feePct = 0,
  });

  final String source;
  final double totalKm;
  final int totalMin;
  final double price;
  final double? rating;
  final SemaforoConfig config;
  final VoidCallback? onTap;
  final bool isBlacklisted;
  final String? matchedBlacklist;

  /// Taxa de serviço do inDrive (%): R\$/km e R\$/h avaliam o que fica com o motorista, como a tarja flutuante
  /// (DecisionEngine.evaluate). Uber e 99: 0.
  final double feePct;

  double get _keep => 1 - feePct.clamp(0, 50) / 100;
  double get perKm => price * _keep / (totalKm <= 0 ? 0.1 : totalKm);
  double get perHour => price * _keep / ((totalMin <= 0 ? 1 : totalMin) / 60.0);

  /// Contraproposta já com a taxa: ofertando este valor, sobra ao motorista o R\$/h mínimo/ideal.
  double get minOfferPrice {
    final totalHours = (totalMin <= 0 ? 1 : totalMin) / 60.0;
    return config.horaRuim * totalHours / _keep;
  }

  double get idealOfferPrice {
    final totalHours = (totalMin <= 0 ? 1 : totalMin) / 60.0;
    return config.horaBom * totalHours / _keep;
  }

  String get formattedDuration {
    if (totalMin >= 60) {
      final h = totalMin ~/ 60;
      final m = totalMin % 60;
      return '${h}h${m.toString().padLeft(2, '0')}m';
    }
    return '${totalMin}min';
  }

  String get kmStatus {
    if (perKm < config.kmRuim) return 'BAD';
    if (perKm >= config.kmBom) return 'GOOD';
    return 'REGULAR';
  }

  String get hourStatus {
    if (perHour < config.horaRuim) return 'BAD';
    if (perHour >= config.horaBom) return 'GOOD';
    return 'REGULAR';
  }

  String get ratingStatus {
    if (rating == null) return 'REGULAR';
    if (rating! < config.notaRuim) return 'BAD';
    if (rating! >= config.notaBom) return 'GOOD';
    return 'REGULAR';
  }

  /// Regra do Semáforo:
  /// - Se for endereço indesejado -> PURPLE (Roxo)
  /// - Se $/Km OU $/Hora estiverem abaixo do mínimo -> BAD (Vermelho)
  /// - Se ambos forem Bom -> GOOD (Verde)
  /// - Caso contrário -> REGULAR (Amarelo)
  String get overallStatus {
    if (isBlacklisted) return 'PURPLE';
    if (kmStatus == 'BAD' || hourStatus == 'BAD') return 'BAD';
    if (kmStatus == 'GOOD' && hourStatus == 'GOOD') return 'GOOD';
    return 'REGULAR';
  }

  String? get badReason {
    if (isBlacklisted) {
      return matchedBlacklist != null
          ? 'Local Indesejado ($matchedBlacklist)'
          : 'Local Indesejado';
    }
    final kmBad = kmStatus == 'BAD';
    final hourBad = hourStatus == 'BAD';
    if (kmBad && hourBad) return 'R\$/Hora e R\$/Km';
    if (hourBad) return 'R\$/Hora';
    if (kmBad) return 'R\$/Km';
    return null;
  }

  @override
  Widget build(BuildContext context) {
    final bgColor = Neon.tarjaBg(overallStatus);
    final isYellow = overallStatus == 'REGULAR';
    final fgColor = isYellow ? const Color(0xFF111827) : Colors.white;

    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(14),
      child: Container(
        width: double.infinity,
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        decoration: BoxDecoration(
          color: bgColor,
          borderRadius: BorderRadius.circular(14),
          border: Border.all(
            color: isYellow ? Colors.black.withValues(alpha: 0.25) : Colors.white.withValues(alpha: 0.25),
            width: 1,
          ),
          boxShadow: [
            BoxShadow(
              color: Colors.black.withValues(alpha: 0.5),
              blurRadius: 10,
              offset: const Offset(0, 4),
            ),
          ],
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // --- Linha Superior (Header) ---
            Row(
              children: [
                _buildAppBadge(source),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    '${totalKm.toStringAsFixed(1)}km - $formattedDuration',
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      color: fgColor,
                      fontSize: 16,
                      fontWeight: FontWeight.w800,
                      letterSpacing: 0.2,
                    ),
                  ),
                ),
                if (overallStatus == 'PURPLE') ...[
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                    margin: const EdgeInsets.only(right: 6),
                    decoration: BoxDecoration(
                      color: const Color(0xFF4C1D95),
                      borderRadius: BorderRadius.circular(8),
                      border: Border.all(color: Colors.white.withValues(alpha: 0.5)),
                    ),
                    child: Text(
                      matchedBlacklist != null ? '🚫 ${matchedBlacklist!.toUpperCase()}' : '🚫 INDESEJADO',
                      style: const TextStyle(
                        color: Colors.white,
                        fontSize: 11,
                        fontWeight: FontWeight.w900,
                      ),
                    ),
                  ),
                ],
                if (rating != null) ...[
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                    decoration: BoxDecoration(
                      color: isYellow ? const Color(0xFF111827) : _ratingBg(ratingStatus),
                      borderRadius: BorderRadius.circular(8),
                      border: Border.all(
                        color: isYellow ? const Color(0xFFFFCC00) : Colors.white.withValues(alpha: 0.35),
                      ),
                    ),
                    child: Text(
                      '★ ${rating!.toStringAsFixed(1)}',
                      style: TextStyle(
                        color: isYellow ? const Color(0xFFFFCC00) : Colors.white,
                        fontSize: 13,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ),
                ],
              ],
            ),
            const SizedBox(height: 8),

            // --- Linha Inferior: Caixas $/Km e $/Hora (ou InDrive: $/Km, Oferta Mínima e Valor Ideal) ---
            if (source.toLowerCase().trim() == 'indrive') ...[
              Row(
                children: [
                  Expanded(
                    flex: 10,
                    child: _buildMetricBox(
                      label: '\$/Km',
                      value: perKm.toStringAsFixed(2),
                      statusColor: Neon.forSemaforo(kmStatus),
                      isYellow: isYellow,
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    flex: 11,
                    child: _buildMetricBox(
                      label: 'Oferta Mín.',
                      value: 'R\$ ${minOfferPrice.ceil()}',
                      statusColor: isYellow ? const Color(0xFF111827) : const Color(0xFFF59E0B),
                      isYellow: isYellow,
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    flex: 11,
                    child: _buildMetricBox(
                      label: 'Valor Ideal',
                      value: 'R\$ ${idealOfferPrice.ceil()}',
                      statusColor: isYellow ? const Color(0xFF111827) : const Color(0xFF22C55E),
                      isYellow: isYellow,
                    ),
                  ),
                ],
              ),
            ] else ...[
              Row(
                children: [
                  Expanded(
                    child: _buildMetricBox(
                      label: '\$/Km',
                      value: perKm.toStringAsFixed(2),
                      statusColor: Neon.forSemaforo(kmStatus),
                      isYellow: isYellow,
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: _buildMetricBox(
                      label: '\$/Hora',
                      value: perHour.toStringAsFixed(2),
                      statusColor: Neon.forSemaforo(hourStatus),
                      isYellow: isYellow,
                    ),
                  ),
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }

  Widget _buildAppBadge(String src) {
    switch (src.toLowerCase().trim()) {
      case 'indrive':
        return Container(
          width: 26,
          height: 26,
          decoration: BoxDecoration(
            color: const Color(0xFF76BC21),
            borderRadius: BorderRadius.circular(6),
          ),
          alignment: Alignment.center,
          child: const Text(
            'D',
            style: TextStyle(
              color: Color(0xFF2E6800),
              fontWeight: FontWeight.w900,
              fontSize: 16,
            ),
          ),
        );
      case '99':
        return Container(
          width: 26,
          height: 26,
          decoration: BoxDecoration(
            color: const Color(0xFFFFC800),
            borderRadius: BorderRadius.circular(6),
          ),
          alignment: Alignment.center,
          child: const Text(
            '99',
            style: TextStyle(
              color: Color(0xFF801500),
              fontWeight: FontWeight.w900,
              fontSize: 12,
            ),
          ),
        );
      case 'uber':
        return Container(
          width: 26,
          height: 26,
          decoration: BoxDecoration(
            color: Colors.black,
            borderRadius: BorderRadius.circular(6),
            border: Border.all(color: Colors.white, width: 1),
          ),
          alignment: Alignment.center,
          child: const Text(
            'U',
            style: TextStyle(
              color: Colors.white,
              fontWeight: FontWeight.w900,
              fontSize: 13,
            ),
          ),
        );
      default:
        return Container(
          width: 26,
          height: 26,
          decoration: BoxDecoration(
            color: const Color(0xFF333333),
            borderRadius: BorderRadius.circular(6),
          ),
          alignment: Alignment.center,
          child: Text(
            src.isEmpty ? '?' : src[0].toUpperCase(),
            style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w900, fontSize: 13),
          ),
        );
    }
  }

  Widget _buildMetricBox({
    required String label,
    required String value,
    required Color statusColor,
    required bool isYellow,
  }) {
    final fgColor = isYellow ? const Color(0xFF111827) : Colors.white;
    final strokeColor = isYellow ? const Color(0xFF111827) : Colors.white;
    final boxBg = isYellow ? Colors.black.withValues(alpha: 0.08) : Colors.white.withValues(alpha: 0.12);

    return Column(
      children: [
        Text(
          label,
          style: TextStyle(
            color: fgColor,
            fontSize: 13,
            fontWeight: FontWeight.bold,
          ),
        ),
        const SizedBox(height: 3),
        Container(
          width: double.infinity,
          padding: const EdgeInsets.symmetric(vertical: 6, horizontal: 8),
          decoration: BoxDecoration(
            color: boxBg,
            borderRadius: BorderRadius.circular(8),
            border: Border.all(color: strokeColor, width: 1.8),
          ),
          alignment: Alignment.center,
          child: Text(
            value,
            style: TextStyle(
              color: fgColor,
              fontSize: 22,
              fontWeight: FontWeight.w900,
              letterSpacing: 0.5,
            ),
          ),
        ),
      ],
    );
  }

  Color _ratingBg(String status) {
    switch (status) {
      case 'GOOD':
        return const Color(0xFF14532D);
      case 'REGULAR':
        return const Color(0xFF78350F);
      case 'BAD':
      default:
        return const Color(0xFF7F1D1D);
    }
  }
}

