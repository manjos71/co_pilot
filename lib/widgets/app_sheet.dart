import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../theme.dart';

/// Gaveta inferior padrão do app (regra do CLAUDE.md): filtros, formulários curtos, menus de ação
/// e confirmações sobem da base, fecham deslizando para baixo e ficam na zona do polegar.
///
/// - Cabeçalho fixo: título, subtítulo opcional e botão fechar (alvo de 44 px).
/// - Corpo rolável que acompanha o teclado.
/// - Rodapé opcional fixo ([footer]) para a ação principal ("Aplicar", "Salvar").
/// - Nunca abre uma gaveta de dentro de outra: no máximo 3 níveis de profundidade.
Future<T?> showAppSheet<T>(
  BuildContext context, {
  required String title,
  String? subtitle,
  IconData? icon,
  Color? iconColor,
  required WidgetBuilder builder,
  WidgetBuilder? footer,
  double maxHeightFactor = 0.92,
  bool scrollable = true,
  EdgeInsetsGeometry padding = const EdgeInsets.fromLTRB(20, 0, 20, 16),
}) {
  assert(AppSheet._open == 0, 'Gaveta dentro de gaveta: feche a atual antes (regra dos 3 níveis).');
  AppSheet._open++;
  HapticFeedback.selectionClick();
  return showModalBottomSheet<T>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    showDragHandle: true,
    builder: (ctx) => AppSheet(
      title: title,
      subtitle: subtitle,
      icon: icon,
      iconColor: iconColor,
      maxHeightFactor: maxHeightFactor,
      scrollable: scrollable,
      padding: padding,
      footer: footer == null ? null : Builder(builder: footer),
      child: Builder(builder: builder),
    ),
  ).whenComplete(() => AppSheet._open--);
}

/// Item de um menu de ações em gaveta ([showActionSheet]).
class SheetAction<T> {
  const SheetAction(
      {required this.value,
      required this.label,
      required this.icon,
      this.subtitle,
      this.color,
      this.destructive = false});
  final T value;
  final String label;
  final String? subtitle;
  final IconData icon;
  final Color? color;
  final bool destructive;
}

/// Menu de ações contextuais (ex.: toque longo num card). Devolve o valor escolhido ou null.
Future<T?> showActionSheet<T>(
  BuildContext context, {
  required String title,
  String? subtitle,
  required List<SheetAction<T>> actions,
}) {
  return showAppSheet<T>(
    context,
    title: title,
    subtitle: subtitle,
    padding: const EdgeInsets.fromLTRB(12, 0, 12, 12),
    builder: (ctx) => Column(
      mainAxisSize: MainAxisSize.min,
      children: [for (final a in actions) SheetActionTile(action: a, onTap: () => Navigator.pop(ctx, a.value))],
    ),
  );
}

class SheetActionTile extends StatelessWidget {
  const SheetActionTile({super.key, required this.action, required this.onTap});
  final SheetAction action;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final color = action.destructive ? Neon.red : (action.color ?? Neon.cyan);
    return Pressable(
      onTap: onTap,
      child: ConstrainedBox(
        constraints: const BoxConstraints(minHeight: 52),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
          child: Row(
            children: [
              Container(
                width: 36,
                height: 36,
                decoration: ShapeDecoration(color: color.withValues(alpha: 0.14), shape: Radii.shape(Radii.sm)),
                child: Icon(action.icon, color: color, size: 20),
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(action.label,
                        style: AppText.body
                            .copyWith(fontWeight: FontWeight.w600, color: action.destructive ? Neon.red : null)),
                    if (action.subtitle != null) Text(action.subtitle!, style: AppText.caption),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class AppSheet extends StatelessWidget {
  const AppSheet({
    super.key,
    required this.title,
    required this.child,
    this.subtitle,
    this.icon,
    this.iconColor,
    this.footer,
    this.maxHeightFactor = 0.92,
    this.scrollable = true,
    this.padding = const EdgeInsets.fromLTRB(20, 0, 20, 16),
  });

  /// Gavetas abertas por [showAppSheet] (para impedir gaveta dentro de gaveta).
  static int _open = 0;

  final String title;
  final String? subtitle;
  final IconData? icon;
  final Color? iconColor;
  final Widget child;
  final Widget? footer;
  final double maxHeightFactor;
  final bool scrollable;
  final EdgeInsetsGeometry padding;

  @override
  Widget build(BuildContext context) {
    final mq = MediaQuery.of(context);
    final keyboard = mq.viewInsets.bottom;
    final body = Padding(padding: padding, child: child);
    return Padding(
      padding: EdgeInsets.only(bottom: keyboard),
      child: ConstrainedBox(
        constraints: BoxConstraints(maxHeight: (mq.size.height - keyboard) * maxHeightFactor),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 0, 8, 12),
              child: Row(
                children: [
                  if (icon != null) ...[
                    Container(
                      width: 34,
                      height: 34,
                      decoration: ShapeDecoration(
                        color: (iconColor ?? Neon.cyan).withValues(alpha: 0.14),
                        shape: Radii.shape(Radii.sm),
                      ),
                      child: Icon(icon, color: iconColor ?? Neon.cyan, size: 19),
                    ),
                    const SizedBox(width: 12),
                  ],
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(title, style: AppText.title),
                        if (subtitle != null) ...[
                          const SizedBox(height: 2),
                          Text(subtitle!, style: AppText.caption),
                        ],
                      ],
                    ),
                  ),
                  IconButton(
                    tooltip: 'Fechar',
                    constraints: const BoxConstraints(minWidth: 44, minHeight: 44),
                    icon: Icon(Icons.close_rounded, color: Neon.textDim),
                    onPressed: () => Navigator.maybePop(context),
                  ),
                ],
              ),
            ),
            Flexible(child: scrollable ? SingleChildScrollView(child: body) : body),
            if (footer != null)
              Container(
                padding: EdgeInsets.fromLTRB(20, 10, 20, 12 + mq.padding.bottom),
                decoration: BoxDecoration(border: Border(top: BorderSide(color: Glass.hairline))),
                child: footer,
              ),
          ],
        ),
      ),
    );
  }
}
