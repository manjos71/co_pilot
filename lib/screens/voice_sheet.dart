import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';

/// Gaveta "Avisos por voz": liga/desliga os avisos falados (oferta com parada, no início da corrida o lembrete de
/// perguntar o endereço da parada, e a corrida em andamento em área de risco) e toca um exemplo.
Future<void> showVoiceSheet(BuildContext context) async {
  AppSettings s;
  try {
    s = await Native.getSettings();
  } catch (_) {
    if (context.mounted) {
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('Não foi possível ler os ajustes. Tente de novo.')));
    }
    return;
  }
  if (!context.mounted) return;
  final on = ValueNotifier<bool>(s.voiceAlerts);

  Future<void> toggle(BuildContext ctx, bool v) async {
    on.value = v;
    try {
      final cur = await Native.getSettings();
      await Native.saveSettings(cur.copyWith(voiceAlerts: v));
    } catch (_) {
      on.value = !v;
      if (ctx.mounted) {
        ScaffoldMessenger.of(ctx)
            .showSnackBar(const SnackBar(content: Text('Não foi possível salvar. Tente de novo.')));
      }
    }
  }

  await showAppSheet<void>(
    context,
    title: 'Avisos por voz',
    subtitle: 'Parada e área de risco',
    icon: Icons.record_voice_over_rounded,
    iconColor: Neon.cyan,
    builder: (ctx) => ValueListenableBuilder<bool>(
      valueListenable: on,
      builder: (ctx, v, _) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          Container(
            decoration: Glass.card(radius: Radii.md),
            child: SwitchListTile(
              shape: Radii.shape(Radii.md),
              value: v,
              onChanged: (x) => toggle(ctx, x),
              title: Text('Falar os avisos', style: AppText.headline),
              subtitle: Text(v ? 'Ligado' : 'Desligado', style: AppText.caption.copyWith(color: Neon.textDim)),
            ),
          ),
          const SizedBox(height: 14),
          Text('Na oferta com parada:', style: AppText.caption.copyWith(color: Neon.textDim)),
          Text('"Atenção: corrida com 1 parada"', style: AppText.body),
          const SizedBox(height: 10),
          Text('No início da corrida aceita com parada:', style: AppText.caption.copyWith(color: Neon.textDim)),
          Text('"Lembrete: esta corrida tem parada. Pergunte ao passageiro o endereço da parada."', style: AppText.body),
          const SizedBox(height: 10),
          Text('Corrida aceita com embarque, parada ou destino em área de risco (conferida de novo quando o endereço '
              'chega ou é corrigido depois da tarja):', style: AppText.caption.copyWith(color: Neon.textDim)),
          Text('"Atenção: a corrida atual tem destino em área de risco: Rua Quarenta e Três."', style: AppText.body),
          const SizedBox(height: 10),
          Text(
            'Fala o aparelho que leu a oferta, pelo som de navegação: abaixa a música e sai no som do carro pelo '
            'Bluetooth ou Android Auto. Cada aviso é falado uma vez só.',
            style: AppText.caption.copyWith(color: Neon.textDim),
          ),
          const SizedBox(height: 14),
          SizedBox(
            width: double.infinity,
            child: FilledButton.tonalIcon(
              onPressed: Native.speakTest,
              icon: const Icon(Icons.volume_up_rounded),
              label: const Text('Ouvir exemplo'),
            ),
          ),
        ],
      ),
    ),
  );
}
