import 'package:flutter/material.dart';

import '../bridge.dart';
import '../services/day_report.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';

/// Gaveta "Pausa no relatório": a partir de quantos minutos sem corrida (igual ou mais) o tempo vira pausa e sai das
/// horas trabalhadas, do R$/h e do aproveitamento. Padrão 20 min.
Future<void> showPauseSheet(BuildContext context) async {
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
  final minutes = ValueNotifier<int>(s.pauseMinutes);
  final saving = ValueNotifier<bool>(false);
  final saved = await showAppSheet<int>(
    context,
    title: 'Pausa no relatório',
    subtitle: 'Tempo sem corrida que conta como pausa',
    icon: Icons.coffee_rounded,
    iconColor: Neon.amber,
    builder: (ctx) => ValueListenableBuilder<int>(
      valueListenable: minutes,
      builder: (_, m, __) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          Text('$m min ou mais', style: AppText.largeTitle),
          const SizedBox(height: 4),
          Text(
            'Ficar $m minutos ou mais sem corrida conta como pausa: esse tempo sai das horas trabalhadas, do R\$/h '
            'e do aproveitamento. Menos que isso é tempo ocioso esperando oferta.',
            style: AppText.body.copyWith(color: Neon.textDim),
          ),
          const SizedBox(height: 8),
          Slider(
            value: m.toDouble(),
            min: 5,
            max: 120,
            divisions: 23,
            label: '$m min',
            activeColor: Neon.amber,
            onChanged: (v) => minutes.value = v.round(),
          ),
          Row(children: [
            Text('5 min', style: AppText.caption.copyWith(color: Neon.textDim)),
            const Spacer(),
            Text('Padrão: 20 min', style: AppText.caption.copyWith(color: Neon.textDim)),
            const Spacer(),
            Text('120 min', style: AppText.caption.copyWith(color: Neon.textDim)),
          ]),
        ],
      ),
    ),
    footer: (ctx) => AnimatedBuilder(
      animation: Listenable.merge([minutes, saving]),
      builder: (ctx, _) => Row(children: [
        Expanded(
          child: OutlinedButton(
            onPressed: minutes.value == 20 || saving.value ? null : () => minutes.value = 20,
            child: const Text('Usar 20 min'),
          ),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: FilledButton(
            onPressed: minutes.value == s.pauseMinutes || saving.value
                ? null
                : () async {
                    saving.value = true;
                    try {
                      // Relê os ajustes para não sobrescrever o que mudou em outra tela
                      final cur = await Native.getSettings();
                      await Native.saveSettings(cur.copyWith(pauseMinutes: minutes.value));
                      DayReport.pauseMinutes = minutes.value;
                      if (ctx.mounted) Navigator.pop(ctx, minutes.value);
                    } catch (_) {
                      saving.value = false;
                      if (ctx.mounted) {
                        ScaffoldMessenger.of(ctx).showSnackBar(
                            const SnackBar(content: Text('Não foi possível salvar. Tente de novo.')));
                      }
                    }
                  },
            child: saving.value
                ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : const Text('Salvar'),
          ),
        ),
      ]),
    ),
  );
  if (saved != null && context.mounted) {
    ScaffoldMessenger.of(context)
        .showSnackBar(SnackBar(content: Text('Pausa no relatório: $saved min ou mais sem corrida')));
  }
}
