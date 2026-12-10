import 'package:flutter/material.dart';

import '../theme.dart';

/// Um filtro de situação das Corridas.
class HistoryFilter {
  const HistoryFilter(this.id, this.label, this.icon, this.color,
      {this.optional = false});
  final String id;
  final String label;
  final IconData icon;
  final Color color;

  /// Só aparece quando há card que combina (ou quando já está ligado).
  final bool optional;
}

/// Grupo de filtros com título ("Semáforo", "Corrida", "Duração").
class HistoryFilterGroup {
  const HistoryFilterGroup(this.title, this.filters);
  final String title;
  final List<HistoryFilter> filters;
}

/// Filtros das Corridas, agrupados. Cores e ícones diferentes dentro de cada grupo.
List<HistoryFilterGroup> historyFilterGroups() => [
      HistoryFilterGroup('Semáforo', [
        HistoryFilter('good', 'Boas', Icons.thumb_up_alt_rounded, Neon.okGreen),
        HistoryFilter(
            'regular', 'Atenção', Icons.warning_amber_rounded, Neon.amber),
        HistoryFilter('bad', 'Ruins', Icons.thumb_down_alt_rounded, Neon.red),
        HistoryFilter(
            'unwanted', 'Áreas de risco', Icons.gpp_maybe_rounded, Neon.purple),
        HistoryFilter('long_pickup', 'Embarque longo',
            Icons.social_distance_rounded, Neon.magenta,
            optional: true),
      ]),
      HistoryFilterGroup('Corrida', [
        HistoryFilter('accepted', 'Aceitas', Icons.task_alt_rounded, Neon.lime),
        HistoryFilter(
            'completed', 'Concluídas', Icons.sports_score_rounded, Neon.cyan),
        HistoryFilter(
            'canceled', 'Canceladas', Icons.event_busy_rounded, Neon.red,
            optional: true),
        HistoryFilter('bonus', 'Bônus', Icons.redeem_rounded, Neon.amber,
            optional: true),
        HistoryFilter(
            'manual', 'Manuais', Icons.edit_note_rounded, Neon.magenta,
            optional: true),
      ]),
      HistoryFilterGroup('Duração', [
        HistoryFilter(
            'faster', 'Mais rápidas', Icons.bolt_rounded, Neon.okGreen),
        HistoryFilter(
            'slower', 'Mais lentas', Icons.hourglass_bottom_rounded, Neon.red),
      ]),
    ];

/// Botão "Filtros" do cabeçalho: pílula de vidro com seta de menu. Com 1 filtro ligado mostra o nome dele
/// na cor dele; com mais, o número. [compact]: só o ícone (telas estreitas).
class FiltersButton extends StatelessWidget {
  const FiltersButton({
    super.key,
    required this.active,
    required this.onTap,
    this.compact = false,
    this.open = false,
  });

  final List<HistoryFilter> active;
  final VoidCallback onTap;
  final bool compact;
  final bool open;

  @override
  Widget build(BuildContext context) {
    final single = active.length == 1 ? active.first : null;
    final on = active.isNotEmpty;
    final c = single?.color ?? Neon.cyan;
    final label = single?.label ?? 'Filtros';
    return Semantics(
      button: true,
      label: on ? 'Filtros, ${active.length} ligados' : 'Filtros',
      excludeSemantics: true,
      child: Tooltip(
        message: 'Filtros',
        child: Pressable(
          onTap: onTap,
          child: AnimatedContainer(
            duration: Motion.medium,
            curve: Motion.ease,
            height: 44,
            constraints: const BoxConstraints(minWidth: 44),
            padding: EdgeInsets.symmetric(horizontal: compact ? 10 : 14),
            decoration: ShapeDecoration(
              color: on
                  ? c.withValues(alpha: Neon.isLight ? 0.12 : 0.20)
                  : Glass.fill(0.7),
              shape: StadiumBorder(
                side: BorderSide(
                    color: on ? c.withValues(alpha: 0.5) : Glass.hairline,
                    width: on ? 1.2 : 1),
              ),
              shadows: on ? null : Glass.shadow(0.3),
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Icon(single?.icon ?? Icons.tune_rounded,
                    size: 18, color: on ? c : Neon.text),
                if (!compact) ...[
                  const SizedBox(width: 7),
                  Flexible(
                    child: Text(
                      label,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppText.body.copyWith(
                        fontSize: 14,
                        fontWeight: FontWeight.w600,
                        color: on ? Neon.text : Neon.text,
                      ),
                    ),
                  ),
                ],
                if (active.length > 1) ...[
                  const SizedBox(width: 6),
                  Container(
                    padding: const EdgeInsets.symmetric(
                        horizontal: 6, vertical: 1.5),
                    decoration:
                        ShapeDecoration(color: c, shape: const StadiumBorder()),
                    child: Text(
                      '${active.length}',
                      style: AppText.caption.copyWith(
                        color: Neon.onAccent,
                        fontWeight: FontWeight.w800,
                        fontFeatures: const [FontFeature.tabularFigures()],
                      ),
                    ),
                  ),
                ],
                const SizedBox(width: 2),
                AnimatedRotation(
                  duration: Motion.medium,
                  curve: Motion.curve,
                  turns: open ? 0.5 : 0,
                  child: Icon(Icons.keyboard_arrow_down_rounded,
                      size: 18, color: Neon.textDim),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Grade Bento dos filtros: cada categoria num bloco com ícone, nome e contador. 2 colunas no celular,
/// 3 quando há espaço.
class FilterGrid extends StatelessWidget {
  const FilterGrid({
    super.key,
    required this.groups,
    required this.count,
    required this.isOn,
    required this.onToggle,
    this.width,
  });

  /// Largura fixa (ex.: no painel do tablet, onde não há LayoutBuilder); null = mede o espaço.
  final double? width;
  final List<HistoryFilterGroup> groups;
  final int Function(String id) count;
  final bool Function(String id) isOn;
  final ValueChanged<String> onToggle;

  @override
  Widget build(BuildContext context) {
    if (width != null) return _grid(width!);
    return LayoutBuilder(builder: (context, box) => _grid(box.maxWidth));
  }

  Widget _grid(double maxWidth) {
    final cols = maxWidth >= 520 ? 3 : 2;
    const gap = 8.0;
    final w = (maxWidth - gap * (cols - 1)) / cols;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        for (final g in groups) ...[
          Padding(
            padding: const EdgeInsets.fromLTRB(4, 10, 4, 8),
            child: Text(g.title,
                style: AppText.caption.copyWith(
                    color: Neon.textDim, fontWeight: FontWeight.w700)),
          ),
          Wrap(
            spacing: gap,
            runSpacing: gap,
            children: [
              for (final f in g.filters)
                if (!f.optional || count(f.id) > 0 || isOn(f.id))
                  SizedBox(
                    width: w,
                    child: FilterTile(
                      filter: f,
                      count: count(f.id),
                      selected: isOn(f.id),
                      onTap: () => onToggle(f.id),
                    ),
                  ),
            ],
          ),
        ],
      ],
    );
  }
}

/// Bloco de um filtro: ícone em squircle colorido, nome e contador. Ligado: fundo e borda no tom da cor.
class FilterTile extends StatelessWidget {
  const FilterTile({
    super.key,
    required this.filter,
    required this.count,
    required this.selected,
    required this.onTap,
  });

  final HistoryFilter filter;
  final int count;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final c = filter.color;
    const r = Radii.md;
    const pad = 10.0;
    return Semantics(
      button: true,
      selected: selected,
      label: '${filter.label}, $count cards',
      excludeSemantics: true,
      child: Pressable(
        onTap: onTap,
        child: AnimatedContainer(
          duration: Motion.medium,
          curve: Motion.ease,
          constraints: const BoxConstraints(minHeight: 60),
          padding: const EdgeInsets.all(pad),
          decoration: ShapeDecoration(
            color: selected
                ? c.withValues(alpha: Neon.isLight ? 0.12 : 0.18)
                : Glass.fill(0.55),
            shape: Radii.shape(r,
                side: BorderSide(
                    color:
                        selected ? c.withValues(alpha: 0.55) : Glass.hairline,
                    width: selected ? 1.4 : 1)),
          ),
          child: Opacity(
            opacity: count == 0 && !selected ? 0.5 : 1,
            child: Row(
              children: [
                AnimatedContainer(
                  duration: Motion.medium,
                  curve: Motion.ease,
                  width: 38,
                  height: 38,
                  decoration: ShapeDecoration(
                    color: selected
                        ? c
                        : c.withValues(alpha: Neon.isLight ? 0.12 : 0.16),
                    shape: Radii.shape(Radii.inner(r, pad)),
                  ),
                  child: Icon(
                    selected ? Icons.check_rounded : filter.icon,
                    size: 20,
                    color: selected
                        ? (c.computeLuminance() > 0.45
                            ? Colors.black
                            : Colors.white)
                        : c,
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    filter.label,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: AppText.body.copyWith(
                      fontSize: 13.5,
                      height: 1.15,
                      fontWeight: selected ? FontWeight.w700 : FontWeight.w600,
                      color: Neon.text,
                    ),
                  ),
                ),
                const SizedBox(width: 6),
                Text(
                  '$count',
                  style: AppText.headline.copyWith(
                    color: selected ? c : Neon.textDim,
                    fontWeight: FontWeight.w800,
                    fontFeatures: const [FontFeature.tabularFigures()],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
