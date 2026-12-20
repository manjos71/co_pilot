import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';

/// Valor digitado: "20", "7,81", "1.250,00", "-3,50" (este só com [allowNegative]). Inválido = null; zero também,
/// a não ser com [allowZero] (correção do saldo ou do bônus: zero é um valor de verdade).
double? parseBrlAmount(String raw, {bool allowNegative = false, bool allowZero = false}) {
  var t =
      raw.trim().replaceAll('R\$', '').replaceAll(' ', '').replaceAll('−', '-');
  if (t.contains(',')) t = t.replaceAll('.', '').replaceAll(',', '.');
  final v = double.tryParse(t);
  if (v == null || v.isNaN || v.isInfinite) return null;
  if (v == 0) return allowZero ? 0 : null;
  if (v < 0 && !allowNegative) return null;
  return v;
}

/// "R$ 5,00" / "−R$ 7,81".
String walletBrl(double v) =>
    '${v < 0 ? '−' : ''}R\$ ${v.abs().toStringAsFixed(2).replaceAll('.', ',')}';

enum _WalletMode { recharge, bonus, balance }

/// Estado compartilhado entre o corpo e o rodapé da gaveta.
class _WalletForm {
  _WalletForm(this.status)
      : mode = ValueNotifier(
            status.configured ? _WalletMode.recharge : _WalletMode.balance);
  final InDriveWalletStatus status;
  final ValueNotifier<_WalletMode> mode;

  /// Correção do saldo: sinal escolhido nos segmentos (o teclado numérico de alguns aparelhos não tem o "−").
  final negative = ValueNotifier<bool>(false);
  final amount = TextEditingController();
  final saving = ValueNotifier<bool>(false);

  Listenable get changes => Listenable.merge([mode, amount, saving, negative]);

  double? get value {
    final t = amount.text;
    switch (mode.value) {
      case _WalletMode.recharge:
        return parseBrlAmount(t);
      case _WalletMode.bonus:
        return parseBrlAmount(t, allowZero: true);
      case _WalletMode.balance:
        final v = parseBrlAmount(t, allowNegative: true, allowZero: true);
        if (v == null || v == 0) return v;
        // "−" digitado ou "Negativo" escolhido: negativo
        return negative.value || v < 0 ? -v.abs() : v;
    }
  }

  /// Por que o valor digitado não pode ser salvo (aviso embaixo do campo); null se está bom ou vazio.
  String? get problem {
    final t = amount.text.trim();
    if (t.isEmpty || value != null) return null;
    if (parseBrlAmount(t, allowNegative: true, allowZero: true) == null) {
      return 'Valor não reconhecido. Ex.: 7,63';
    }
    return mode.value == _WalletMode.recharge
        ? 'A recarga precisa ser maior que zero'
        : 'O bônus não fica negativo';
  }

  String get saveLabel {
    final v = value;
    final what = switch (mode.value) {
      _WalletMode.recharge => 'Salvar recarga',
      _WalletMode.bonus => 'Salvar bônus',
      _WalletMode.balance => 'Salvar saldo',
    };
    return v == null ? what : '$what ${walletBrl(v)}';
  }

  Future<void> save(BuildContext context) async {
    final v = value;
    if (v == null || saving.value) return;
    saving.value = true;
    try {
      final r = switch (mode.value) {
        _WalletMode.recharge => await Native.addInDriveRecharge(v),
        _WalletMode.bonus => await Native.setInDriveBonus(v),
        _WalletMode.balance => await Native.setInDriveBalance(v),
      };
      if (context.mounted) Navigator.pop(context, r);
    } catch (_) {
      saving.value = false;
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
            content: Text('Não foi possível salvar. Tente de novo.')));
      }
    }
  }
}

/// Gaveta "Carteira do inDrive": saldo estimado, bônus, recarga e correções. Devolve o status salvo (ou null).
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
        content: Text('Saldo do inDrive: ${walletBrl(saved.balance)}'
            '${saved.bonus > 0.005 ? ' · bônus ${walletBrl(saved.bonus)}' : ''}')));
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

  /// A taxa da corrida aceita já sai no aceite: da carteira, do bônus ou dos dois.
  String _reservedText(InDriveWalletStatus s) {
    final fromBonus = s.reservedFromBonus;
    final fromWallet = s.reserved - fromBonus;
    if (fromBonus <= 0.005) {
      return 'Já sem a taxa de ${walletBrl(s.reserved)} da corrida aceita (volta se cancelar)';
    }
    if (fromWallet <= 0.005) {
      return 'A taxa de ${walletBrl(s.reserved)} da corrida aceita sai do bônus (volta se cancelar)';
    }
    return 'Já sem ${walletBrl(fromWallet)} da taxa da corrida aceita; ${walletBrl(fromBonus)} sai do bônus '
        '(volta se cancelar)';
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
          if (s.bonus > 0.005)
            Padding(
              padding: const EdgeInsets.only(bottom: 2),
              child: Text(
                'Bônus ${walletBrl(s.bonus)} · paga as próximas taxas',
                style: AppText.caption.copyWith(color: Neon.lime, fontWeight: FontWeight.w600),
              ),
            ),
          if (s.reserved > 0) Text(_reservedText(s), style: dim),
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
                  ButtonSegment(value: _WalletMode.recharge, label: Text('Recarga')),
                  ButtonSegment(value: _WalletMode.bonus, label: Text('Bônus')),
                  ButtonSegment(value: _WalletMode.balance, label: Text('Saldo')),
                ],
                selected: {mode},
                showSelectedIcon: false,
                onSelectionChanged: (v) {
                  form.mode.value = v.first;
                  form.negative.value = false;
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
        AnimatedBuilder(
          animation: Listenable.merge([form.mode, form.negative]),
          builder: (_, __) {
            final mode = form.mode.value;
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              mainAxisSize: MainAxisSize.min,
              children: [
                if (mode == _WalletMode.balance) ...[
                  // Sinal escolhido aqui: nem todo teclado numérico tem o "−"
                  SegmentedButton<bool>(
                    segments: const [
                      ButtonSegment(value: false, label: Text('Positivo')),
                      ButtonSegment(value: true, label: Text('Negativo')),
                    ],
                    selected: {form.negative.value},
                    showSelectedIcon: false,
                    onSelectionChanged: (v) => form.negative.value = v.first,
                  ),
                  const SizedBox(height: 12),
                ],
                ValueListenableBuilder<TextEditingValue>(
                  valueListenable: form.amount,
                  builder: (context, _, __) => TextField(
                    controller: form.amount,
                    autofocus: true,
                    keyboardType: const TextInputType.numberWithOptions(decimal: true),
                    textInputAction: TextInputAction.done,
                    onSubmitted: (_) => form.save(context),
                    decoration: InputDecoration(
                      labelText: switch (mode) {
                        _WalletMode.recharge => 'Valor da recarga',
                        _WalletMode.bonus => 'Bônus que o inDrive mostra agora',
                        _WalletMode.balance => s.configured
                            ? 'Saldo da carteira agora (sem o bônus)'
                            : 'Saldo que a carteira mostra agora',
                      },
                      prefixText: mode == _WalletMode.balance && form.negative.value ? '−R\$ ' : 'R\$ ',
                      errorText: form.problem,
                      helperText: switch (mode) {
                        _WalletMode.recharge => null,
                        _WalletMode.bonus =>
                          'As taxas saem do bônus enquanto houver; a carteira não muda. Zero = acabou.',
                        _WalletMode.balance => 'Saldo negativo? Escolha "Negativo" acima.',
                      },
                      helperMaxLines: 2,
                    ),
                  ),
                ),
              ],
            );
          },
        ),
      ],
    );
  }
}

class _WalletFooter extends StatelessWidget {
  const _WalletFooter({required this.form});
  final _WalletForm form;

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: form.changes,
      builder: (context, _) {
        final saving = form.saving.value;
        return SizedBox(
          width: double.infinity,
          child: FilledButton(
            onPressed: form.value == null || saving ? null : () => form.save(context),
            child: saving
                ? const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(strokeWidth: 2))
                : Text(form.saveLabel),
          ),
        );
      },
    );
  }
}
