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

/// Meia-noite do dia de [t].
DateTime dayStart(DateTime t) => DateTime(t.year, t.month, t.day);

/// Filtro de data das Corridas: um dia, ou os 7 dias que terminam em [day]. Sem filtro = todas as datas.
class HistoryDateFilter {
  const HistoryDateFilter.day(this.day) : week = false;
  const HistoryDateFilter.week(this.day) : week = true;

  /// Meia-noite do dia (o último, nos 7 dias).
  final DateTime day;
  final bool week;

  DateTime get start => week ? DateTime(day.year, day.month, day.day - 6) : day;
  DateTime get end => DateTime(day.year, day.month, day.day + 1);

  bool contains(int ms) {
    final t = DateTime.fromMillisecondsSinceEpoch(ms);
    return !t.isBefore(start) && t.isBefore(end);
  }

  /// "Hoje", "Ontem", "7 dias" ou "12/12".
  String label(DateTime today) {
    if (week) return '7 dias';
    if (day == today) return 'Hoje';
    if (day == DateTime(today.year, today.month, today.day - 1)) return 'Ontem';
    return '${day.day.toString().padLeft(2, '0')}/${day.month.toString().padLeft(2, '0')}';
  }

  @override
  bool operator ==(Object other) => other is HistoryDateFilter && other.day == day && other.week == week;

  @override
  int get hashCode => Object.hash(day, week);
}

/// Bloco "Data" do topo dos filtros: atalhos (Todas, Hoje, Ontem, 7 dias, Outro dia), setas para andar de um dia
/// ao outro e calendário na própria gaveta (sem abrir outro pop-up).
class DateFilterBlock extends StatefulWidget {
  const DateFilterBlock({super.key, required this.value, required this.onChanged, this.today, this.firstDate});

  final HistoryDateFilter? value;
  final ValueChanged<HistoryDateFilter?> onChanged;

  /// Para teste; padrão = hoje.
  final DateTime? today;
  final DateTime? firstDate;

  @override
  State<DateFilterBlock> createState() => _DateFilterBlockState();
}

class _DateFilterBlockState extends State<DateFilterBlock> {
  bool _calendar = false;

  static const _weekdays = ['seg.', 'ter.', 'qua.', 'qui.', 'sex.', 'sáb.', 'dom.'];

  DateTime get _today => dayStart(widget.today ?? DateTime.now());

  void _set(HistoryDateFilter? v, {bool calendar = false}) {
    setState(() => _calendar = calendar);
    widget.onChanged(v);
  }

  @override
  Widget build(BuildContext context) {
    final v = widget.value;
    final today = _today;
    final yesterday = DateTime(today.year, today.month, today.day - 1);
    final isDay = v != null && !v.week;
    final other = isDay && v.day != today && v.day != yesterday;
    Widget chip(String label, bool selected, VoidCallback onTap) => ChoiceChip(
          label: Text(label),
          selected: selected,
          onSelected: (_) => onTap(),
        );
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(4, 10, 4, 8),
          child: Text('Data', style: AppText.caption.copyWith(color: Neon.textDim, fontWeight: FontWeight.w700)),
        ),
        Wrap(spacing: 8, runSpacing: 8, children: [
          chip('Todas', v == null, () => _set(null)),
          chip('Hoje', isDay && v.day == today, () => _set(HistoryDateFilter.day(today))),
          chip('Ontem', isDay && v.day == yesterday, () => _set(HistoryDateFilter.day(yesterday))),
          chip('7 dias', v != null && v.week, () => _set(HistoryDateFilter.week(today))),
          chip(other ? v.label(today) : 'Outro dia', other || _calendar,
              () => _set(HistoryDateFilter.day(isDay ? v.day : yesterday), calendar: true)),
        ]),
        if (isDay) ...[
          const SizedBox(height: 8),
          Row(children: [
            IconButton(
              tooltip: 'Dia anterior',
              icon: const Icon(Icons.chevron_left_rounded),
              onPressed: () => _set(HistoryDateFilter.day(DateTime(v.day.year, v.day.month, v.day.day - 1)),
                  calendar: _calendar),
            ),
            const SizedBox(width: 8),
            Expanded(
              child: Pressable(
                onTap: () => setState(() => _calendar = !_calendar),
                child: Container(
                  height: 44,
                  alignment: Alignment.center,
                  decoration: Glass.card(radius: Radii.sm),
                  child: Text(
                    '${_weekdays[v.day.weekday - 1]} ${v.label(today) == 'Hoje' || v.label(today) == 'Ontem' ? '${v.label(today).toLowerCase()}, ' : ''}'
                    '${v.day.day.toString().padLeft(2, '0')}/${v.day.month.toString().padLeft(2, '0')}/${v.day.year}',
                    style: AppText.body.copyWith(fontWeight: FontWeight.w600),
                  ),
                ),
              ),
            ),
            const SizedBox(width: 8),
            IconButton(
              tooltip: 'Dia seguinte',
              icon: const Icon(Icons.chevron_right_rounded),
              onPressed: v.day.isBefore(today)
                  ? () => _set(HistoryDateFilter.day(DateTime(v.day.year, v.day.month, v.day.day + 1)), calendar: _calendar)
                  : null,
            ),
          ]),
          AnimatedSize(
            duration: Motion.medium,
            curve: Motion.ease,
            child: _calendar
                ? CalendarDatePicker(
                    initialDate: v.day.isAfter(today) ? today : v.day,
                    firstDate: widget.firstDate ?? DateTime(today.year - 2),
                    lastDate: today,
                    onDateChanged: (d) => _set(HistoryDateFilter.day(dayStart(d))),
                  )
                : const SizedBox(width: double.infinity),
          ),
        ],
      ],
    );
  }
}
