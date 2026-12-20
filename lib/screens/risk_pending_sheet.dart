import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';
import '../widgets/ui_states.dart';

/// Gaveta "Ruas para aprovar": ruas que o Amigão sugere para o mapa de risco (a rua não constava, mas o bairro corrigido
/// pelos Correios é um bairro do mapa e o município confere). Aprovada entra no mapa como roxo; ignorada entra no mapa
/// marcada "ignorada" (sem roxo, reativável). As duas vão aos dois aparelhos e não voltam a ser sugeridas. Enquanto pendente, a tarja da oferta já fica roxa. Retorna quantas ainda esperam.
Future<int> showRiskPendingSheet(BuildContext context) async {
  final ctl = _RiskPendingController()..load();
  await showAppSheet<void>(
    context,
    title: 'Ruas para aprovar',
    subtitle: 'Sugeridas pelo bairro dos Correios. Pendentes já deixam a tarja roxa. Ignorada fica no mapa sem roxo.',
    icon: Icons.shield_rounded,
    iconColor: Neon.purple,
    builder: (_) => _RiskPendingBody(ctl: ctl),
    footer: (_) => ListenableBuilder(
      listenable: ctl,
      builder: (_, __) {
        if (ctl.items.length < 2) return const SizedBox.shrink();
        return SizedBox(
          width: double.infinity,
          height: 48,
          child: FilledButton.icon(
            onPressed: ctl.busy ? null : ctl.approveAll,
            icon: ctl.busy
                ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : const Icon(Icons.done_all_rounded),
            label: Text('Aprovar as ${ctl.items.length} ruas'),
          ),
        );
      },
    ),
  );
  final left = ctl.items.length;
  ctl.dispose();
  return left;
}

class _RiskPendingController extends ChangeNotifier {
  List<RiskPending> items = const [];
  bool loading = true;
  Object? error;
  bool busy = false;
  String? busyId;

  Future<void> load() async {
    loading = items.isEmpty;
    error = null;
    notifyListeners();
    try {
      items = await Native.riskPending();
    } catch (e) {
      // Atualização que falha depois da primeira carga mantém a lista na tela
      if (items.isEmpty) error = e;
    }
    loading = false;
    notifyListeners();
  }

  Future<void> decide(RiskPending r, {required bool approve}) async {
    if (busy) return;
    busy = true;
    busyId = r.id;
    notifyListeners();
    try {
      await Native.riskDecide(r.id, approve: approve);
      items = [for (final i in items) if (i.id != r.id) i];
    } catch (_) {
      lastFailed = true;
    }
    busy = false;
    busyId = null;
    notifyListeners();
  }

  bool lastFailed = false;

  Future<void> approveAll() async {
    if (busy) return;
    busy = true;
    notifyListeners();
    for (final r in List.of(items)) {
      try {
        await Native.riskDecide(r.id, approve: true);
        items = [for (final i in items) if (i.id != r.id) i];
      } catch (_) {
        lastFailed = true;
      }
    }
    busy = false;
    notifyListeners();
  }
}

class _RiskPendingBody extends StatelessWidget {
  const _RiskPendingBody({required this.ctl});
  final _RiskPendingController ctl;

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: ctl,
      builder: (context, _) {
        if (ctl.lastFailed) {
          ctl.lastFailed = false;
          WidgetsBinding.instance.addPostFrameCallback((_) {
            if (context.mounted) {
              ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Não foi possível salvar a decisão. Tente de novo.')));
            }
          });
        }
        return StateView(
          loading: ctl.loading,
          error: ctl.error,
          onRetry: ctl.load,
          isEmpty: ctl.items.isEmpty,
          empty: const EmptyState(
            compact: true,
            icon: Icons.verified_rounded,
            title: 'Nenhuma rua para aprovar',
            message: 'Quando uma oferta passar por rua fora do mapa, num bairro do mapa, ela aparece aqui.',
          ),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [for (final r in ctl.items) _RiskRow(r: r, ctl: ctl)],
          ),
        );
      },
    );
  }
}

class _RiskRow extends StatelessWidget {
  const _RiskRow({required this.r, required this.ctl});
  final RiskPending r;
  final _RiskPendingController ctl;

  @override
  Widget build(BuildContext context) {
    final dim = AppText.caption.copyWith(color: Neon.textDim);
    final working = ctl.busy && ctl.busyId == r.id;
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Container(
        width: double.infinity,
        padding: const EdgeInsets.all(12),
        decoration: Glass.card(radius: Radii.md),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(r.street, style: AppText.headline),
            const SizedBox(height: 2),
            Text('${r.bairro} · ${r.city} · mapa ${r.mapName}', style: dim),
            if (r.example.isNotEmpty) Text('Oferta: ${r.example}', style: dim, maxLines: 2, overflow: TextOverflow.ellipsis),
            Text(r.seen == 1 ? 'Vista em 1 oferta' : 'Vista em ${r.seen} ofertas', style: dim),
            const SizedBox(height: 10),
            Row(
              children: [
                Expanded(
                  child: SizedBox(
                    height: 48,
                    child: OutlinedButton(
                      onPressed: ctl.busy ? null : () => ctl.decide(r, approve: false),
                      child: const Text('Ignorar'),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: SizedBox(
                    height: 48,
                    child: FilledButton(
                      onPressed: ctl.busy ? null : () => ctl.decide(r, approve: true),
                      child: working
                          ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                          : const Text('Aprovar'),
                    ),
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
