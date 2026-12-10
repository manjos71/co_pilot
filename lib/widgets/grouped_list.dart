import 'package:flutter/material.dart';

import '../theme.dart';

/// Linha de lista agrupada (estilo Ajustes do iOS): ícone num squircle, título, valor atual e seta.
/// Altura mínima de 56 px (alvo de toque confortável).
class ListRow extends StatelessWidget {
  const ListRow({
    super.key,
    required this.icon,
    required this.color,
    required this.title,
    this.subtitle,
    this.onTap,
    this.trailingIcon = Icons.chevron_right_rounded,
  });

  final IconData icon;
  final Color color;
  final String title;

  /// Valor atual ou resumo do que tem dentro.
  final String? subtitle;
  final VoidCallback? onTap;
  final IconData trailingIcon;

  @override
  Widget build(BuildContext context) {
    final row = ConstrainedBox(
      constraints: const BoxConstraints(minHeight: 56),
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        child: Row(
          children: [
            Container(
              width: 34,
              height: 34,
              decoration: ShapeDecoration(color: color.withValues(alpha: 0.15), shape: Radii.shape(Radii.sm)),
              child: Icon(icon, color: color, size: 19),
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(title, style: AppText.body.copyWith(fontWeight: FontWeight.w600)),
                  if (subtitle != null && subtitle!.isNotEmpty)
                    Text(subtitle!, maxLines: 2, overflow: TextOverflow.ellipsis, style: AppText.caption),
                ],
              ),
            ),
            if (onTap != null) ...[
              const SizedBox(width: 8),
              Icon(trailingIcon, color: Neon.textDim, size: trailingIcon == Icons.chevron_right_rounded ? 22 : 18),
            ],
          ],
        ),
      ),
    );
    if (onTap == null) return row;
    return Semantics(button: true, label: title, child: Pressable(onTap: onTap, scale: 0.985, child: row));
  }
}

/// Cartão de vidro com as linhas separadas por um fio (e o rótulo do grupo em cima, se houver).
class GroupedCard extends StatelessWidget {
  const GroupedCard({super.key, required this.children, this.label});
  final List<Widget> children;
  final String? label;

  @override
  Widget build(BuildContext context) {
    final card = Container(
      decoration: Glass.card(),
      clipBehavior: Clip.antiAlias,
      child: Column(
        children: [
          for (var i = 0; i < children.length; i++) ...[
            if (i > 0) Divider(height: 1, thickness: 1, indent: 62, color: Glass.hairline),
            children[i],
          ],
        ],
      ),
    );
    if (label == null) return card;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.only(left: 6, bottom: 8),
          child: Text(label!, style: AppText.caption.copyWith(fontWeight: FontWeight.w600)),
        ),
        card,
      ],
    );
  }
}
