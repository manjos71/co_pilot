import 'package:flutter/material.dart';

import '../bridge.dart';
import '../services/earnings_goal.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';
import 'indrive_wallet_sheet.dart' show parseBrlAmount;

String _two(int v) => v.toString().padLeft(2, '0');

/// "R$ 52" (sem centavos), com espaço que não quebra.
String goalBrl(double v) => 'R\$ ${v.round()}';

/// "21:40" (ou "23h" na hora cheia, se [short]), com "amanhã" se não for hoje.
String goalTime(DateTime t, DateTime now, {bool short = false}) {
  final hm = short && t.minute == 0 ? '${t.hour}h' : '${_two(t.hour)}:${_two(t.minute)}';
  final d = DateTime(t.year, t.month, t.day).difference(DateTime(now.year, now.month, now.day)).inDays;
  return d == 0 ? hm : (d == 1 ? 'amanhã $hm' : '${_two(t.day)}/${_two(t.month)} $hm');
}

class _GoalForm {
  _GoalForm(AppSettings s, DateTime now) {
    final active = s.goalAmount > 0 && s.goalEnd > now.millisecondsSinceEpoch;
    final today = DateTime(now.year, now.month, now.day);
    if (active) {
      final st = DateTime.fromMillisecondsSinceEpoch(s.goalStart);
      final en = DateTime.fromMillisecondsSinceEpoch(s.goalEnd);
      startYesterday.value = DateTime(st.year, st.month, st.day).isBefore(today);
      startHour.value = st.hour;
      endTomorrow.value = DateTime(en.year, en.month, en.day).isAfter(today);
      endHour.value = en.hour;
      amount.text = s.goalAmount.round().toString();
    } else {
      // Nova: conta desde a hora cheia atual e vai até as 23:00 (ou 4 horas depois, se já for tarde)
      startHour.value = now.hour;
      final end = now.hour >= 21 ? now.add(const Duration(hours: 4)) : DateTime(now.year, now.month, now.day, 23);
      endTomorrow.value = end.day != now.day;
      endHour.value = end.hour;
    }
  }

  final amount = TextEditingController();
  final startYesterday = ValueNotifier(false);
  final startHour = ValueNotifier(0);
  final endTomorrow = ValueNotifier(false);
  final endHour = ValueNotifier(23);
  final saving = ValueNotifier(false);

  DateTime start(DateTime now) =>
      DateTime(now.year, now.month, now.day - (startYesterday.value ? 1 : 0), startHour.value);
  DateTime end(DateTime now) => DateTime(now.year, now.month, now.day + (endTomorrow.value ? 1 : 0), endHour.value);
  double? get value => parseBrlAmount(amount.text);
  bool valid(DateTime now) => (value ?? 0) > 0 && end(now).isAfter(start(now)) && end(now).isAfter(now);

  Listenable get all => Listenable.merge([amount, startYesterday, startHour, endTomorrow, endHour, saving]);
}

/// Gaveta "Meta do turno": valor, desde quando conta e o prazo (hoje ou amanhã). Com meta ativa, mostra o ritmo e
/// permite tirá-la. Devolve true se mudou algo.
Future<bool> showGoalSheet(BuildContext context) async {
  AppSettings s;
  List<OfferRecord> history;
  try {
    s = await Native.getSettings();
    history = await Native.getHistory();
  } catch (_) {
    if (context.mounted) {
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('Não foi possível ler os ajustes. Tente de novo.')));
    }
    return false;
  }
  if (!context.mounted) return false;
  final now = DateTime.now();
  final form = _GoalForm(s, now);
  final status = goalStatus(history, s, now: now);
  final active = s.goalAmount > 0 && s.goalEnd > now.millisecondsSinceEpoch;

  Future<void> save(BuildContext ctx, {bool clear = false}) async {
    form.saving.value = true;
    try {
      final cur = await Native.getSettings();
      await Native.saveSettings(clear
          ? cur.copyWith(goalAmount: 0, goalStart: 0, goalEnd: 0)
          : cur.copyWith(
              goalAmount: form.value,
              goalStart: form.start(now).millisecondsSinceEpoch,
              goalEnd: form.end(now).millisecondsSinceEpoch));
      if (ctx.mounted) Navigator.pop(ctx, true);
    } catch (_) {
      form.saving.value = false;
      if (ctx.mounted) {
        ScaffoldMessenger.of(ctx)
            .showSnackBar(const SnackBar(content: Text('Não foi possível salvar a meta. Tente de novo.')));
      }
    }
  }

  final r = await showAppSheet<bool>(
    context,
    title: 'Meta do turno',
    subtitle: 'Quanto quer ganhar e até quando',
    icon: Icons.flag_circle_rounded,
    iconColor: Neon.cyan,
    builder: (ctx) => AnimatedBuilder(
      animation: form.all,
      builder: (ctx, _) {
        final dim = AppText.caption.copyWith(color: Neon.textDim);
        Widget stepper(ValueNotifier<int> h, String what) => Row(mainAxisSize: MainAxisSize.min, children: [
              IconButton(
                tooltip: '$what uma hora antes',
                onPressed: () => h.value = (h.value + 23) % 24,
                icon: const Icon(Icons.remove_rounded),
              ),
              SizedBox(width: 56, child: Text('${_two(h.value)}:00', textAlign: TextAlign.center, style: AppText.headline)),
              IconButton(
                tooltip: '$what uma hora depois',
                onPressed: () => h.value = (h.value + 1) % 24,
                icon: const Icon(Icons.add_rounded),
              ),
            ]);
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [
            if (status != null) ...[
              Text(
                [
                  '${goalBrl(status.earned)} de ${goalBrl(status.amount)}',
                  if (status.rate != null) 'ritmo ${goalBrl(status.rate!)}/h',
                  if (status.reached)
                    'meta batida'
                  else if (status.onTrack)
                    'chega às ${goalTime(status.eta!, now)}'
                  else ...[
                    if (status.neededRate != null)
                      'precisa ${goalBrl(status.neededRate!)}/h até ${goalTime(status.end, now)}',
                    if (status.eta != null) 'no ritmo, chega ${goalTime(status.eta!, now)}',
                  ],
                ].join(' · '),
                style: AppText.body.copyWith(color: status.onTrack ? Neon.okGreen : Neon.amber),
              ),
              const SizedBox(height: 16),
            ],
            TextField(
              controller: form.amount,
              autofocus: !active,
              keyboardType: const TextInputType.numberWithOptions(decimal: true),
              decoration: const InputDecoration(labelText: 'Meta', prefixText: 'R\$ '),
            ),
            const SizedBox(height: 16),
            Text('Conta desde', style: dim),
            const SizedBox(height: 6),
            Wrap(spacing: 8, runSpacing: 4, crossAxisAlignment: WrapCrossAlignment.center, children: [
              ChoiceChip(label: const Text('ontem'), selected: form.startYesterday.value,
                  onSelected: (_) => form.startYesterday.value = true),
              ChoiceChip(label: const Text('hoje'), selected: !form.startYesterday.value,
                  onSelected: (_) => form.startYesterday.value = false),
              stepper(form.startHour, 'Começa'),
            ]),
            const SizedBox(height: 12),
            Text('Prazo', style: dim),
            const SizedBox(height: 6),
            Wrap(spacing: 8, runSpacing: 4, crossAxisAlignment: WrapCrossAlignment.center, children: [
              ChoiceChip(label: const Text('hoje'), selected: !form.endTomorrow.value,
                  onSelected: (_) => form.endTomorrow.value = false),
              ChoiceChip(label: const Text('amanhã'), selected: form.endTomorrow.value,
                  onSelected: (_) => form.endTomorrow.value = true),
              stepper(form.endHour, 'Prazo'),
            ]),
            const SizedBox(height: 8),
            Text(
              form.valid(now) || (form.value ?? 0) <= 0
                  ? 'Contam as corridas concluídas e os bônus do período. O ritmo é o R\$/h sem pausas, como no '
                      'cartão Hoje.'
                  : 'O prazo precisa ser depois do início e de agora.',
              style: dim.copyWith(color: form.valid(now) || (form.value ?? 0) <= 0 ? Neon.textDim : Neon.amber),
            ),
          ],
        );
      },
    ),
    footer: (ctx) => AnimatedBuilder(
      animation: form.all,
      builder: (ctx, _) => Row(children: [
        if (active) ...[
          TextButton(
            onPressed: form.saving.value ? null : () => save(ctx, clear: true),
            style: TextButton.styleFrom(foregroundColor: Neon.red, minimumSize: const Size(44, 48)),
            child: const Text('Tirar meta'),
          ),
          const SizedBox(width: 8),
        ],
        Expanded(
          child: FilledButton(
            onPressed: form.valid(now) && !form.saving.value ? () => save(ctx) : null,
            child: form.saving.value
                ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : const Text('Salvar meta'),
          ),
        ),
      ]),
    ),
  );
  return r == true;
}
