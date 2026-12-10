import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/theme.dart';
import 'package:gcodeflow/widgets/app_sheet.dart';
import 'package:gcodeflow/widgets/ui_states.dart';

Widget _app(Widget child) => MaterialApp(theme: buildTheme(), home: Scaffold(body: child));

void main() {
  group('Estados padrão', () {
    testWidgets('carregando só aparece depois de 300 ms', (t) async {
      await t.pumpWidget(_app(const LoadingState(message: 'Lendo histórico')));
      final opacity = t.widget<AnimatedOpacity>(find.byType(AnimatedOpacity));
      expect(opacity.opacity, 0);
      await t.pump(const Duration(milliseconds: 350));
      expect(t.widget<AnimatedOpacity>(find.byType(AnimatedOpacity)).opacity, 1);
      expect(find.text('Lendo histórico'), findsOneWidget);
    });

    testWidgets('vazio mostra título, frase e a ação que resolve', (t) async {
      var tapped = false;
      await t.pumpWidget(_app(EmptyState(
        title: 'Nada com esses filtros',
        message: 'Nenhuma corrida combina.',
        actionLabel: 'Limpar filtros',
        onAction: () => tapped = true,
      )));
      expect(find.text('Nada com esses filtros'), findsOneWidget);
      await t.tap(find.text('Limpar filtros'));
      expect(tapped, isTrue);
      // Alvo de toque >= 44 px
      final size = t.getSize(find.byType(FilledButton));
      expect(size.height, greaterThanOrEqualTo(44));
    });

    testWidgets('erro tem "Tentar de novo" e detalhe recolhido', (t) async {
      var retried = 0;
      await t.pumpWidget(_app(ErrorState(details: 'PlatformException(x)', onRetry: () => retried++)));
      expect(find.text('Não foi possível carregar'), findsOneWidget);
      expect(find.text('PlatformException(x)'), findsNothing);
      await t.tap(find.text('Ver detalhes'));
      await t.pumpAndSettle();
      expect(find.text('PlatformException(x)'), findsOneWidget);
      await t.tap(find.text('Tentar de novo'));
      expect(retried, 1);
    });

    testWidgets('StateView: erro > carregando > vazio > conteúdo', (t) async {
      Future<void> show({bool loading = false, bool isEmpty = false, Object? error}) async {
        await t.pumpWidget(_app(StateView(
          loading: loading,
          isEmpty: isEmpty,
          error: error,
          empty: const Text('vazio'),
          child: const Text('conteudo'),
        )));
        // O indicador de carregando gira sem parar: avança o tempo em vez de esperar assentar
        await t.pump(const Duration(milliseconds: 400));
      }

      await show(loading: true, isEmpty: true, error: 'falhou');
      expect(find.byType(ErrorState), findsOneWidget);
      await show(loading: true, isEmpty: true);
      expect(find.byType(LoadingState), findsOneWidget);
      await show(isEmpty: true);
      expect(find.text('vazio'), findsOneWidget);
      await show();
      expect(find.text('conteudo'), findsOneWidget);
    });
  });

  group('Gaveta padrão', () {
    testWidgets('menu de ações devolve o valor escolhido e fecha', (t) async {
      String? picked;
      await t.pumpWidget(_app(Builder(
        builder: (ctx) => TextButton(
          onPressed: () async {
            picked = await showActionSheet<String>(ctx, title: 'Corrida', actions: const [
              SheetAction(value: 'edit', label: 'Editar', icon: Icons.edit_rounded),
              SheetAction(value: 'del', label: 'Excluir', icon: Icons.delete_rounded, destructive: true),
            ]);
          },
          child: const Text('abrir'),
        ),
      )));
      await t.tap(find.text('abrir'));
      await t.pumpAndSettle();
      expect(find.text('Corrida'), findsOneWidget);
      // Cada linha de ação tem no mínimo 44 px de altura
      expect(t.getSize(find.byType(SheetActionTile).first).height, greaterThanOrEqualTo(44));
      await t.tap(find.text('Excluir'));
      await t.pumpAndSettle();
      expect(picked, 'del');
      expect(find.text('Corrida'), findsNothing);
    });

    testWidgets('botão fechar tem 44 px e fecha a gaveta; dá para abrir de novo', (t) async {
      await t.pumpWidget(_app(Builder(
        builder: (ctx) => TextButton(
          onPressed: () => showAppSheet<void>(ctx, title: 'Filtros', builder: (_) => const Text('corpo')),
          child: const Text('abrir'),
        ),
      )));
      for (var i = 0; i < 2; i++) {
        await t.tap(find.text('abrir'));
        await t.pumpAndSettle();
        expect(find.text('corpo'), findsOneWidget);
        final close = find.byTooltip('Fechar');
        expect(t.getSize(close).height, greaterThanOrEqualTo(44));
        await t.tap(close);
        await t.pumpAndSettle();
        expect(find.text('corpo'), findsNothing);
      }
    });
  });
}
