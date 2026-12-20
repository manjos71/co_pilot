import 'package:flutter/material.dart';

import '../theme.dart';

/// O que o card de Corridas mostra. Guardado só neste aparelho (cada tela tem o seu gosto).
class CardDisplay {
  const CardDisplay({this.addresses = true, this.markers = true, this.details = true});

  /// Embarque, destino e bairro dos Correios. Os botões de mapa ficam sempre visíveis.
  final bool addresses;

  /// Como cada etapa foi vista: "1º marcador", o texto lido, "editado", "deduzido".
  final bool markers;

  /// Campo "Detalhes": deslocamento e tempo (km · min), custo operacional e líquido.
  final bool details;

  /// Quantos itens estão ocultos.
  int get hidden => (addresses ? 0 : 1) + (markers ? 0 : 1) + (details ? 0 : 1);

  CardDisplay copyWith({bool? addresses, bool? markers, bool? details}) => CardDisplay(
      addresses: addresses ?? this.addresses, markers: markers ?? this.markers, details: details ?? this.details);

  // Marcas da interface (uma por item, "ligada" = oculto): o padrão, sem marca, mostra tudo.
  static const addressesHiddenFlag = 'corridas_card_oculta_enderecos';
  static const markersHiddenFlag = 'corridas_card_oculta_marcadores';
  static const detailsHiddenFlag = 'corridas_card_oculta_detalhes';

  /// Largura que os dois botões do cabeçalho (Filtros e Exibição) ocupam só com o ícone, com o espaço entre eles.
  static const double iconPairWidth = 58 + 8 + 44;
}

/// Botão "Exibição" do cabeçalho, ao lado de "Filtros": mesma pílula de vidro. Com algo oculto fica colorido e
/// mostra quantos itens estão ocultos. [compact]: só o ícone (telas estreitas).
class DisplayButton extends StatelessWidget {
  const DisplayButton({
    super.key,
    required this.display,
    required this.onTap,
    this.compact = false,
    this.open = false,
  });

  final CardDisplay display;
  final VoidCallback onTap;
  final bool compact;
  final bool open;

  @override
  Widget build(BuildContext context) {
    final on = display.hidden > 0;
    final c = Neon.cyan;
    return Semantics(
      button: true,
      label: on ? 'Exibição, ${display.hidden} oculto${display.hidden > 1 ? 's' : ''}' : 'Exibição',
      excludeSemantics: true,
      child: Tooltip(
        message: 'Exibição',
        child: Pressable(
          onTap: onTap,
          child: AnimatedContainer(
            duration: Motion.medium,
            curve: Motion.ease,
            height: 44,
            constraints: const BoxConstraints(minWidth: 44),
            padding: EdgeInsets.symmetric(horizontal: compact ? 10 : 14),
            decoration: ShapeDecoration(
              color: on || open ? c.withValues(alpha: Neon.isLight ? 0.12 : 0.20) : Glass.fill(0.7),
              shape: StadiumBorder(
                side: BorderSide(
                    color: on || open ? c.withValues(alpha: 0.5) : Glass.hairline, width: on || open ? 1.2 : 1),
              ),
              shadows: on || open ? null : Glass.shadow(0.3),
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                Icon(on ? Icons.visibility_off_rounded : Icons.visibility_rounded,
                    size: 18, color: on ? c : Neon.text),
                if (!compact) ...[
                  const SizedBox(width: 7),
                  Flexible(
                    child: Text(
                      'Exibição',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppText.body.copyWith(fontSize: 14, fontWeight: FontWeight.w600, color: Neon.text),
                    ),
                  ),
                ],
                if (on && !compact) ...[
                  const SizedBox(width: 6),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1.5),
                    decoration: ShapeDecoration(color: c, shape: const StadiumBorder()),
                    child: Text(
                      '${display.hidden}',
                      style: AppText.caption.copyWith(
                        color: Neon.onAccent,
                        fontWeight: FontWeight.w800,
                        fontFeatures: const [FontFeature.tabularFigures()],
                      ),
                    ),
                  ),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Os interruptores do que o card mostra (muda na hora, sem botão de salvar). Serve à gaveta e ao painel suspenso.
class DisplayPanel extends StatelessWidget {
  const DisplayPanel({super.key, required this.display, required this.onChanged});

  final CardDisplay display;
  final ValueChanged<CardDisplay> onChanged;

  Widget _row({
    required String title,
    required String subtitle,
    required bool value,
    required ValueChanged<bool> onChanged,
  }) =>
      Container(
        decoration: Glass.card(radius: Radii.md),
        child: SwitchListTile(
          shape: Radii.shape(Radii.md),
          value: value,
          onChanged: onChanged,
          title: Text(title, style: AppText.headline),
          subtitle: Text(subtitle, style: AppText.caption.copyWith(color: Neon.textDim)),
        ),
      );

  @override
  Widget build(BuildContext context) {
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _row(
          title: 'Endereços',
          subtitle: 'Embarque, destino e bairro dos Correios (os botões de mapa ficam sempre)',
          value: display.addresses,
          onChanged: (v) => onChanged(display.copyWith(addresses: v)),
        ),
        const SizedBox(height: 8),
        _row(
          title: 'Marcadores',
          subtitle: 'Como cada etapa foi vista, como "1º marcador" ou "editado"',
          value: display.markers,
          onChanged: (v) => onChanged(display.copyWith(markers: v)),
        ),
        const SizedBox(height: 8),
        _row(
          title: 'Detalhes',
          subtitle: 'Deslocamento e tempo, custo operacional e líquido',
          value: display.details,
          onChanged: (v) => onChanged(display.copyWith(details: v)),
        ),
      ],
    );
  }
}
