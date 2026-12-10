import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';

/// Valor digitado: "20", "7,81", "1.250,00", "-3,50" (este só com [allowNegative]). Inválido ou zero = null.
double? parseBrlAmount(String raw, {bool allowNegative = false}) {
  var t =
      raw.trim().replaceAll('R\$', '').replaceAll(' ', '').replaceAll('−', '-');
  if (t.contains(',')) t = t.replaceAll('.', '').replaceAll(',', '.');
  final v = double.tryParse(t);
  if (v == null || v == 0) return null;
  if (v < 0 && !allowNegative) return null;
  return v;
}

/// "R$ 5,00" / "−R$ 7,81".
String walletBrl(double v) =>
    '${v < 0 ? '−' : ''}R\$ ${v.abs().toStringAsFixed(2).replaceAll('.', ',')}';

enum _WalletMode { recharge, balance }

/// Estado compartilhado entre o corpo e o rodapé da gaveta.
class _WalletForm {
  _WalletForm(this.status)
      : mode = ValueNotifier(
            status.configured ? _WalletMode.recharge : _WalletMode.balance);
  final InDriveWalletStatus status;
  final ValueNotifier<_WalletMode> mode;
  final amount = TextEditingController();
  final saving = ValueNotifier<bool>(false);

  double? get value => parseBrlAmount(amount.text,
      allowNegative: mode.value == _WalletMode.balance);
}

/// Gaveta "Carteira do inDrive": saldo estimado, recarga e correção do saldo. Devolve o status salvo (ou null).
Future<InDriveWalletStatus?> showInDriveWalletSheet(
    BuildContext context) async {
  final status = await Native.inDriveWallet();
  if (!context.mounted) return null;
  if (status == null) {
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
        content: Text('Não foi possível ler a carteira do inDrive.')));
    return null;
  }
  // Os controladores não são descartados aqui: a gaveta ainda os usa na animação de saída (o coletor os libera)
  final form = _WalletForm(status);
  final saved = await showAppSheet<InDriveWalletStatus>(
    context,
    title: 'Carteira do inDrive',
    subtitle: 'Saldo estimado pelas taxas das corridas',
    icon: Icons.account_balance_wallet_rounded,
    iconColor: Neon.lime,
    builder: (ctx) => _WalletBody(form: form),
    footer: (ctx) => _WalletFooter(form: form),
  );
  if (saved != null && context.mounted) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
        content: Text('Saldo do inDrive: ${walletBrl(saved.balance)}')));
  }
  return saved;
}

class _WalletBody extends StatelessWidget {
  const _WalletBody({required this.form});
  final _WalletForm form;

  String _when(DateTime d) {
    String two(int v) => v.toString().padLeft(2, '0');
    return '${two(d.day)}/${two(d.month)} às ${two(d.hour)}:${two(d.minute)}';
  }

  @override
  Widget build(BuildContext context) {
    final s = form.status;
    final dim = AppText.caption.copyWith(color: Neon.textDim);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        if (s.configured) ...[
          Text('Saldo agora', style: dim),
          const SizedBox(height: 2),
          Text(
            walletBrl(s.balance),
            style: AppText.largeTitle.copyWith(
              color: s.balance < 0 ? Neon.red : Neon.text,
              fontFeatures: const [FontFeature.tabularFigures()],
            ),
          ),
          if (s.projected != s.balance)
            Text(
              'Depois da corrida em andamento: ${walletBrl(s.projected)}',
              style: dim.copyWith(
                  color: s.projected < 0 ? Neon.red : Neon.textDim),
            ),
          if (s.lastRechargeAmount != null && s.lastRechargeAt != null)
            Padding(
              padding: const EdgeInsets.only(top: 2),
              child: Text(
                'Última recarga: ${walletBrl(s.lastRechargeAmount!)} em ${_when(s.lastRechargeAt!)}',
                style: dim,
              ),
            ),
          const SizedBox(height: 16),
          ValueListenableBuilder<_WalletMode>(
            valueListenable: form.mode,
            builder: (_, mode, __) => SizedBox(
              width: double.infinity,
              child: SegmentedButton<_WalletMode>(
                segments: const [
                  ButtonSegment(
                      value: _WalletMode.recharge,
                      icon: Icon(Icons.add_card_rounded, size: 18),
                      label: Text('Recarga')),
                  ButtonSegment(
                      value: _WalletMode.balance,
                      icon: Icon(Icons.edit_rounded, size: 18),
                      label: Text('Corrigir saldo')),
                ],
                selected: {mode},
                showSelectedIcon: false,
                onSelectionChanged: (v) {
                  form.mode.value = v.first;
                  form.amount.clear();
                },
              ),
            ),
          ),
        ] else
          Text(
            'Informe o saldo que a carteira do inDrive mostra agora. A partir daí o Amigão desconta a taxa de '
            'cada corrida e avisa na tarja quando uma oferta deixaria o saldo negativo.',
            style: AppText.body.copyWith(color: Neon.textDim),
          ),
        const SizedBox(height: 14),
        ValueListenableBuilder<_WalletMode>(
          valueListenable: form.mode,
          builder: (_, mode, __) => TextField(
            controller: form.amount,
            autofocus: true,
            keyboardType: TextInputType.numberWithOptions(
                decimal: true, signed: mode == _WalletMode.balance),
            decoration: InputDecoration(
              labelText: mode == _WalletMode.recharge
                  ? 'Valor da recarga'
                  : 'Saldo que a carteira mostra agora',
              prefixText: 'R\$ ',
              helperText: mode == _WalletMode.balance
                  ? 'Se estiver negativo, use o sinal de menos.'
                  : null,
            ),
          ),
        ),
      ],
    );
  }
}

class _WalletFooter extends StatelessWidget {
  const _WalletFooter({required this.form});
  final _WalletForm form;

  Future<void> _save(BuildContext context) async {
    final v = form.value;
    if (v == null) return;
    form.saving.value = true;
    try {
      final r = form.mode.value == _WalletMode.recharge
          ? await Native.addInDriveRecharge(v)
          : await Native.setInDriveBalance(v);
      if (context.mounted) Navigator.pop(context, r);
    } catch (_) {
      form.saving.value = false;
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
            content: Text('Não foi possível salvar. Tente de novo.')));
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: Listenable.merge([form.mode, form.amount, form.saving]),
      builder: (context, _) {
        final saving = form.saving.value;
        final label = form.mode.value == _WalletMode.recharge
            ? 'Salvar recarga'
            : 'Salvar saldo';
        return SizedBox(
          width: double.infinity,
          child: FilledButton(
            onPressed:
                form.value == null || saving ? null : () => _save(context),
            child: saving
                ? const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(strokeWidth: 2))
                : Text(label),
          ),
        );
      },
    );
  }
}
