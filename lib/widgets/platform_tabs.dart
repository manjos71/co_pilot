import 'package:flutter/material.dart';

import '../theme.dart';

/// Um aplicativo nas abas deslizantes ([PlatformTabs]).
class PlatformTab {
  const PlatformTab(this.id, this.label, {this.logo});

  /// null = "Todos".
  final String? id;
  final String label;

  /// Asset do logo; sem logo, mostra [label] escrito.
  final String? logo;
}

/// Abas deslizantes de aplicativo (Todos · Uber · 99 · inDrive): pílula de vidro com um "polegar" que desliza
/// até a aba escolhida. Seleção única; [selected] null = todos.
class PlatformTabs extends StatelessWidget {
  const PlatformTabs({
    super.key,
    required this.selected,
    required this.onChanged,
    this.tabs = defaultTabs,
    this.counts = const {},
  });

  final String? selected;
  final ValueChanged<String?> onChanged;
  final List<PlatformTab> tabs;

  /// Cards por aba (chave = id; null = todos), só para leitura de tela e dica do toque longo.
  final Map<String?, int> counts;

  static const defaultTabs = [
    PlatformTab(null, 'Todos'),
    PlatformTab('Uber', 'Uber', logo: 'assets/images/logo_uber.png'),
    PlatformTab('99', '99', logo: 'assets/images/logo_99.png'),
    PlatformTab('inDrive', 'inDrive', logo: 'assets/images/logo_indrive.png'),
  ];

  static const double height = 44;
  static const double _pad = 3;
  static const double _textW = 62;
  static const double _logoW = 46;

  static double widthOf(List<PlatformTab> tabs) =>
      tabs.fold<double>(0, (a, t) => a + (t.logo == null ? _textW : _logoW)) +
      _pad * 2 +
      2; // borda de 1 px de cada lado

  double _w(PlatformTab t) => t.logo == null ? _textW : _logoW;

  bool _isSel(PlatformTab t) => t.id == null
      ? selected == null
      : t.id!.toLowerCase() == selected?.toLowerCase();

  @override
  Widget build(BuildContext context) {
    var index = tabs.indexWhere(_isSel);
    if (index < 0) index = 0;
    var left = _pad;
    for (var i = 0; i < index; i++) {
      left += _w(tabs[i]);
    }
    const r = height / 2;
    return Container(
      width: widthOf(tabs),
      height: height + 2, // borda de 1 px em cima e embaixo: os segmentos ficam com 44 px
      decoration: ShapeDecoration(
        color: Glass.fill(0.7),
        shape: StadiumBorder(side: BorderSide(color: Glass.hairline)),
      ),
      child: Stack(
        clipBehavior: Clip.hardEdge,
        children: [
          // Polegar: desliza com mola (só posição e largura; a decoração não anima)
          AnimatedPositioned(
            duration: Motion.medium,
            curve: Motion.curve,
            left: left,
            top: _pad,
            bottom: _pad,
            width: _w(tabs[index]),
            child: DecoratedBox(
              decoration: ShapeDecoration(
                gradient:
                    Glass.sheen(Neon.isLight ? Colors.white : Neon.surfaceHi),
                shape: StadiumBorder(side: BorderSide(color: Glass.edge)),
                shadows: Glass.shadow(0.35),
              ),
            ),
          ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: _pad),
            child: Row(
              children: [
                for (final t in tabs)
                  _Segment(
                    tab: t,
                    width: _w(t),
                    radius: r,
                    selected: _isSel(t),
                    count: counts[t.id],
                    onTap: () => onChanged(t.id),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _Segment extends StatelessWidget {
  const _Segment({
    required this.tab,
    required this.width,
    required this.radius,
    required this.selected,
    required this.onTap,
    this.count,
  });

  final PlatformTab tab;
  final double width;
  final double radius;
  final bool selected;
  final int? count;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final name = tab.id == null ? 'Todos os aplicativos' : tab.label;
    final content = tab.logo == null
        ? AnimatedDefaultTextStyle(
            duration: Motion.fast,
            curve: Motion.ease,
            style: AppText.body.copyWith(
              fontSize: 13.5,
              fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
              color: selected ? Neon.cyan : Neon.textDim,
            ),
            child: Text(tab.label),
          )
        : AnimatedScale(
            duration: Motion.medium,
            curve: Motion.curve,
            scale: selected ? 1 : 0.86,
            child: AnimatedOpacity(
              duration: Motion.fast,
              curve: Motion.ease,
              opacity: selected ? 1 : 0.55,
              child: ClipRSuperellipse(
                borderRadius: BorderRadius.circular(8),
                child: Image.asset(tab.logo!,
                    width: 28, height: 28, filterQuality: FilterQuality.medium),
              ),
            ),
          );
    return Semantics(
      button: true,
      selected: selected,
      label: count == null ? name : '$name, $count cards',
      excludeSemantics: true,
      child: Tooltip(
        message: tab.id == null ? 'Todos' : tab.label,
        child: Pressable(
          onTap: onTap,
          child: SizedBox(
            width: width,
            height: PlatformTabs.height, // alvo de toque de 44 px
            child: Center(child: content),
          ),
        ),
      ),
    );
  }
}
