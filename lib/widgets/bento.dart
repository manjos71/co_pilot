import 'package:flutter/material.dart';

import '../theme.dart';

/// Cartão da grade do Início (Bento): mostra só o resumo (um número ou estado) e leva ao fluxo completo.
class BentoTile extends StatelessWidget {
  const BentoTile({
    super.key,
    required this.icon,
    required this.color,
    required this.title,
    this.value,
    this.subtitle,
    this.trailing,
    this.onTap,
    this.onLongPress,
    this.child,
    this.minHeight = 112,
    this.tint = false,
  });

  final IconData icon;
  final Color color;
  final String title;

  /// Número ou estado em destaque ("R$ 245", "Ligada").
  final String? value;
  final String? subtitle;

  /// Controle ao lado do valor (ex.: interruptor).
  final Widget? trailing;
  final VoidCallback? onTap;

  /// Atalho no toque longo (ex.: "Hoje" → meta do turno).
  final VoidCallback? onLongPress;

  /// Conteúdo extra embaixo (ex.: mini-estatísticas).
  final Widget? child;
  final double minHeight;

  /// Fundo levemente colorido (estado que pede atenção).
  final bool tint;

  @override
  Widget build(BuildContext context) {
    final body = ConstrainedBox(
      constraints: BoxConstraints(minHeight: minHeight),
      child: Container(
        padding: const EdgeInsets.all(14),
        decoration: Glass.card(radius: Radii.lg, tint: tint ? color : null),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [
            Row(
              children: [
                Container(
                  width: 32,
                  height: 32,
                  decoration: ShapeDecoration(color: color.withValues(alpha: 0.15), shape: Radii.shape(Radii.sm)),
                  child: Icon(icon, color: color, size: 18),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(title,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppText.caption.copyWith(fontWeight: FontWeight.w600)),
                ),
                if (onTap != null) Icon(Icons.chevron_right_rounded, color: Neon.textDim, size: 20),
              ],
            ),
            if (value != null || trailing != null) ...[
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(
                    child: value == null
                        ? const SizedBox.shrink()
                        : FittedBox(
                            fit: BoxFit.scaleDown,
                            alignment: Alignment.centerLeft,
                            child: Text(value!, maxLines: 1, style: AppText.title.copyWith(fontSize: 22, color: color)),
                          ),
                  ),
                  if (trailing != null) trailing!,
                ],
              ),
            ],
            if (subtitle != null) ...[
              const SizedBox(height: 2),
              Text(subtitle!, maxLines: 2, overflow: TextOverflow.ellipsis, style: AppText.caption),
            ],
            if (child != null) ...[const SizedBox(height: 12), child!],
          ],
        ),
      ),
    );
    if (onTap == null && onLongPress == null) return body;
    return Semantics(
        button: true, label: title, child: Pressable(onTap: onTap, onLongPress: onLongPress, child: body));
  }
}

/// Linha da grade: cartões lado a lado com a mesma altura.
class BentoRow extends StatelessWidget {
  const BentoRow({super.key, required this.children, this.gap = 12});
  final List<Widget> children;
  final double gap;

  @override
  Widget build(BuildContext context) {
    return IntrinsicHeight(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          for (var i = 0; i < children.length; i++) ...[
            if (i > 0) SizedBox(width: gap),
            Expanded(child: children[i]),
          ],
        ],
      ),
    );
  }
}

/// Mini-estatística dentro de um cartão (número + rótulo).
class BentoStat extends StatelessWidget {
  const BentoStat({super.key, required this.value, required this.label, required this.color});
  final String value;
  final String label;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(value, style: AppText.headline.copyWith(color: color, fontFeatures: const [FontFeature.tabularFigures()])),
        Text(label, style: AppText.caption),
      ],
    );
  }
}
