import 'dart:async';

import 'package:flutter/material.dart';

import '../theme.dart';

/// Estados padrão de tela/lista (regra do CLAUDE.md): toda área que carrega dados mostra
/// [LoadingState] enquanto carrega, [EmptyState] quando não há nada e [ErrorState] quando falha.
/// [StateView] escolhe entre eles com transição suave.

/// Carregando: o indicador só aparece depois de [delay] (300 ms) para não piscar em carga rápida.
class LoadingState extends StatefulWidget {
  const LoadingState({super.key, this.message, this.delay = const Duration(milliseconds: 300)});
  final String? message;
  final Duration delay;

  @override
  State<LoadingState> createState() => _LoadingStateState();
}

class _LoadingStateState extends State<LoadingState> {
  Timer? _t;
  bool _visible = false;

  @override
  void initState() {
    super.initState();
    if (widget.delay == Duration.zero) {
      _visible = true;
    } else {
      _t = Timer(widget.delay, () {
        if (mounted) setState(() => _visible = true);
      });
    }
  }

  @override
  void dispose() {
    _t?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: widget.message ?? 'Carregando',
      liveRegion: true,
      child: AnimatedOpacity(
        opacity: _visible ? 1 : 0,
        duration: Motion.fast,
        curve: Motion.ease,
        child: Center(
          child: Padding(
            padding: const EdgeInsets.all(24),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                SizedBox(
                  width: 28,
                  height: 28,
                  child: CircularProgressIndicator(strokeWidth: 2.5, color: Neon.cyan),
                ),
                if (widget.message != null) ...[
                  const SizedBox(height: 14),
                  Text(widget.message!, textAlign: TextAlign.center, style: AppText.caption),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Bloco comum a vazio/erro: ícone num squircle, título, frase e até uma ação.
class _StateMessage extends StatelessWidget {
  const _StateMessage({
    required this.icon,
    required this.color,
    required this.title,
    this.message,
    this.actionLabel,
    this.actionIcon,
    this.onAction,
    this.compact = false,
    this.footer,
  });

  final IconData icon;
  final Color color;
  final String title;
  final String? message;
  final String? actionLabel;
  final IconData? actionIcon;
  final VoidCallback? onAction;
  final bool compact;
  final Widget? footer;

  @override
  Widget build(BuildContext context) {
    final iconBox = compact ? 44.0 : 60.0;
    final content = Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: iconBox,
          height: iconBox,
          decoration: ShapeDecoration(
            color: color.withValues(alpha: 0.14),
            shape: Radii.shape(compact ? Radii.sm : Radii.md),
          ),
          child: Icon(icon, color: color, size: compact ? 22 : 28),
        ),
        SizedBox(height: compact ? 10 : 14),
        Text(title, textAlign: TextAlign.center, style: AppText.headline),
        if (message != null) ...[
          const SizedBox(height: 6),
          ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 360),
            child: Text(message!, textAlign: TextAlign.center, style: AppText.caption),
          ),
        ],
        if (actionLabel != null && onAction != null) ...[
          SizedBox(height: compact ? 12 : 18),
          FilledButton.tonalIcon(
            onPressed: onAction,
            icon: Icon(actionIcon ?? Icons.arrow_forward_rounded, size: 18),
            label: Text(actionLabel!),
          ),
        ],
        if (footer != null) ...[const SizedBox(height: 8), footer!],
      ],
    );
    return Center(
      child: SingleChildScrollView(
        padding: EdgeInsets.all(compact ? 16 : 28),
        child: content,
      ),
    );
  }
}

/// Vazio: ícone, frase curta e, se houver, a ação que resolve (ex.: "Limpar filtros").
class EmptyState extends StatelessWidget {
  const EmptyState({
    super.key,
    required this.title,
    this.message,
    this.icon = Icons.inbox_rounded,
    this.actionLabel,
    this.actionIcon,
    this.onAction,
    this.compact = false,
  });

  final String title;
  final String? message;
  final IconData icon;
  final String? actionLabel;
  final IconData? actionIcon;
  final VoidCallback? onAction;

  /// Versão menor, para dentro de cartões e gavetas.
  final bool compact;

  @override
  Widget build(BuildContext context) => _StateMessage(
        icon: icon,
        color: Neon.textDim,
        title: title,
        message: message,
        actionLabel: actionLabel,
        actionIcon: actionIcon,
        onAction: onAction,
        compact: compact,
      );
}

/// Erro: mensagem humana, "Tentar de novo" e o detalhe técnico recolhido.
class ErrorState extends StatelessWidget {
  const ErrorState({
    super.key,
    this.title = 'Não foi possível carregar',
    this.message,
    this.details,
    this.onRetry,
    this.compact = false,
  });

  final String title;
  final String? message;
  final String? details;
  final VoidCallback? onRetry;
  final bool compact;

  @override
  Widget build(BuildContext context) => _StateMessage(
        icon: Icons.error_outline_rounded,
        color: Neon.red,
        title: title,
        message: message,
        actionLabel: onRetry == null ? null : 'Tentar de novo',
        actionIcon: Icons.refresh_rounded,
        onAction: onRetry,
        compact: compact,
        footer: details == null || details!.isEmpty ? null : _Details(details!),
      );
}

class _Details extends StatefulWidget {
  const _Details(this.text);
  final String text;

  @override
  State<_Details> createState() => _DetailsState();
}

class _DetailsState extends State<_Details> {
  bool _open = false;

  @override
  Widget build(BuildContext context) {
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        TextButton(
          onPressed: () => setState(() => _open = !_open),
          child: Text(_open ? 'Ocultar detalhes' : 'Ver detalhes'),
        ),
        AnimatedSize(
          duration: Motion.medium,
          curve: Motion.ease,
          child: _open
              ? ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 360),
                  child: SelectableText(widget.text, textAlign: TextAlign.center, style: AppText.caption),
                )
              : const SizedBox(width: double.infinity),
        ),
      ],
    );
  }
}

/// Escolhe o estado: erro > carregando > vazio > conteúdo. Troca com fade.
class StateView extends StatelessWidget {
  const StateView({
    super.key,
    required this.loading,
    required this.isEmpty,
    required this.empty,
    required this.child,
    this.error,
    this.onRetry,
    this.loadingMessage,
  });

  final bool loading;
  final bool isEmpty;
  final Object? error;
  final VoidCallback? onRetry;
  final String? loadingMessage;
  final Widget empty;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final Widget current;
    if (error != null) {
      current = ErrorState(key: const ValueKey('error'), details: error.toString(), onRetry: onRetry);
    } else if (loading) {
      current = LoadingState(key: const ValueKey('loading'), message: loadingMessage);
    } else if (isEmpty) {
      current = KeyedSubtree(key: const ValueKey('empty'), child: empty);
    } else {
      current = KeyedSubtree(key: const ValueKey('content'), child: child);
    }
    return AnimatedSwitcher(
        duration: Motion.fast, switchInCurve: Motion.ease, switchOutCurve: Motion.ease, child: current);
  }
}
