import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';
import '../widgets/ui_states.dart';
import 'ajustes_screen.dart';
import 'indrive_wallet_sheet.dart' show parseBrlAmount;

const _weekdays = ['seg', 'ter', 'qua', 'qui', 'sex', 'sáb', 'dom'];
String _two(int v) => v.toString().padLeft(2, '0');

/// "R\u00a0\$\u00a061" (sem centavos quando redondo, com espaço que não quebra): cabe em telas estreitas.
String missionBrl(double v, {bool plus = false}) =>
    '${plus ? '+' : ''}R\$\u00a0${v % 1 == 0 ? v.toInt() : v.toStringAsFixed(2).replaceAll('.', ',')}';

/// "sáb 12/12".
String missionDay(DateTime d) => '${_weekdays[d.weekday - 1]} ${_two(d.day)}/${_two(d.month)}';

/// "sáb 12/12 04:00 → dom 13/12 04:00".
String missionPeriod(UberMission m) =>
    '${missionDay(m.start)} ${_two(m.start.hour)}:${_two(m.start.minute)} → '
    '${missionDay(m.end)} ${_two(m.end.hour)}:${_two(m.end.minute)}';

/// "32 viagens R$ 61 · +4 viagens +R$ 11".
String missionPhasesText(UberMission m) => [
      for (var i = 0; i < m.phases.length; i++)
        '${i == 0 ? '' : '+'}${m.phases[i].rides}\u00a0viagens ${missionBrl(m.phases[i].bonus, plus: i > 0)}',
    ].join(' · ');

Future<void> openUberMissionPage(BuildContext context, {String back = 'Voltar'}) =>
    Navigator.of(context).push(MaterialPageRoute<void>(
      builder: (_) => AmbientBackground(
        child: AjustesSubpage(group: 'Corridas', title: 'Missão da Uber', backLabel: back, child: const UberMissionPage()),
      ),
    ));

/// Missões da Uber: a em andamento e as próximas já escolhidas. Cada uma vale só no seu período (data e hora) e paga
/// o bônus de cada fase assim que ela é batida.
class UberMissionPage extends StatefulWidget {
  const UberMissionPage({super.key});

  @override
  State<UberMissionPage> createState() => _UberMissionPageState();
}

class _UberMissionPageState extends State<UberMissionPage> {
  UberMissionsStatus? _status;
  Object? _error;
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    final s = await Native.uberMissions();
    if (!mounted) return;
    setState(() {
      _status = s;
      _error = s == null ? 'sem resposta do serviço' : null;
      _loading = false;
    });
  }

  Future<void> _edit([UberMission? m]) async {
    final s = _status;
    if (s == null) return;
    final r = await showUberMissionSheet(context, all: [for (final e in s.missions) e.mission], editing: m);
    if (r != null && mounted) setState(() => _status = r);
  }

  /// Grava na hora o ajuste de viagens que o Amigão não viu (como na campanha da 99).
  Future<void> _setAdjust(UberMission m, int v) async {
    final s = _status;
    if (s == null) return;
    try {
      final r = await Native.setUberMissions(
          [for (final e in s.missions) e.mission.id == m.id ? m.copyWith(adjust: v) : e.mission]);
      if (r != null && mounted) setState(() => _status = r);
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(const SnackBar(content: Text('Não foi possível salvar. Tente de novo.')));
      }
    }
  }

  Widget _adjustRow(UberMission m) => Container(
        padding: const EdgeInsets.fromLTRB(14, 6, 6, 6),
        decoration: Glass.card(radius: Radii.md),
        child: Row(children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('Viagens que o Amigão não viu', style: AppText.body),
              Text('Some à contagem se a Uber mostra mais concluídas',
                  style: AppText.caption.copyWith(color: Neon.textDim)),
            ]),
          ),
          IconButton(
            tooltip: 'Menos uma',
            constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
            onPressed: m.adjust <= -20 ? null : () => _setAdjust(m, m.adjust - 1),
            icon: const Icon(Icons.remove_rounded),
          ),
          SizedBox(width: 28, child: Text('${m.adjust}', textAlign: TextAlign.center, style: AppText.headline)),
          IconButton(
            tooltip: 'Mais uma',
            constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
            onPressed: () => _setAdjust(m, m.adjust + 1),
            icon: const Icon(Icons.add_rounded),
          ),
        ]),
      );

  @override
  Widget build(BuildContext context) {
    if (_error != null) {
      return ErrorState(message: 'Não deu para ler as missões.', details: '$_error', onRetry: _load, compact: true);
    }
    if (_loading) return const SizedBox(height: 160, child: LoadingState());
    final s = _status!;
    final dim = AppText.caption.copyWith(color: Neon.textDim);
    if (s.missions.isEmpty) {
      return Padding(
        padding: const EdgeInsets.only(top: 24),
        child: EmptyState(
          icon: Icons.flag_rounded,
          title: 'Nenhuma missão',
          message: 'Quando a Uber oferecer bônus por número de viagens, cadastre aqui para acompanhar o progresso '
              '(ex.: 8/10) no Início.',
          actionLabel: 'Adicionar missão',
          actionIcon: Icons.add_rounded,
          onAction: _edit,
        ),
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        for (final e in s.missions) ...[
          _MissionCard(entry: e, current: e.mission.id == s.currentId, onTap: () => _edit(e.mission)),
          const SizedBox(height: 8),
          if (e.mission.id == s.currentId) ...[
            _adjustRow(e.mission),
            const SizedBox(height: 8),
          ],
          const SizedBox(height: 4),
        ],
        Text(
          'Contam as viagens da Uber concluídas que começaram no período. O bônus de cada fase vale assim que ela é '
          'batida. Toque numa missão para corrigir ou excluir.',
          style: dim,
        ),
        const SizedBox(height: 16),
        SizedBox(
          width: double.infinity,
          child: FilledButton.tonalIcon(
            onPressed: _edit,
            icon: const Icon(Icons.add_rounded),
            label: const Text('Adicionar missão'),
          ),
        ),
      ],
    );
  }
}

class _MissionCard extends StatelessWidget {
  const _MissionCard({required this.entry, required this.current, required this.onTap});
  final UberMissionEntry entry;
  final bool current;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final m = entry.mission;
    final p = entry.progress;
    final dim = AppText.caption.copyWith(color: Neon.textDim);
    return Pressable(
      onTap: onTap,
      child: Container(
        width: double.infinity,
        padding: const EdgeInsets.all(14),
        decoration: Glass.card(radius: Radii.md),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(children: [
              Expanded(
                child: Text(current ? 'Em andamento' : 'Próxima',
                    style: AppText.caption.copyWith(color: current ? Neon.okGreen : Neon.cyan)),
              ),
              Icon(Icons.edit_rounded, size: 18, color: Neon.textDim),
            ]),
            const SizedBox(height: 4),
            Text(missionPeriod(m), style: AppText.headline),
            const SizedBox(height: 2),
            Text(missionPhasesText(m), style: dim),
            if (current) ...[
              const SizedBox(height: 10),
              UberMissionProgressView(entry: entry),
            ] else if (p.done > 0) ...[
              const SizedBox(height: 4),
              Text('${p.done} viagens já contam', style: dim),
            ],
          ],
        ),
      ),
    );
  }
}

/// "1/32 viagens · R$ 61" + barra da fase atual; batida a fase, mostra a próxima e o que já foi ganho.
class UberMissionProgressView extends StatelessWidget {
  const UberMissionProgressView({super.key, required this.entry});
  final UberMissionEntry entry;

  @override
  Widget build(BuildContext context) {
    final m = entry.mission;
    final p = entry.progress;
    final phase = m.phases[p.phase];
    final color = p.complete ? Neon.okGreen : Neon.amber;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(children: [
          Expanded(
            child: Text(
              p.complete
                  ? 'Missão cumprida · ${m.totalRides} viagens'
                  : '${p.phase > 0 ? 'Fase ${p.phase + 1} · ' : ''}${p.inPhase}/${p.target} viagens',
              style: AppText.body,
            ),
          ),
          Text(p.complete ? missionBrl(p.earned) : missionBrl(phase.bonus, plus: p.phase > 0),
              style: AppText.headline.copyWith(color: color, fontFeatures: const [FontFeature.tabularFigures()])),
        ]),
        const SizedBox(height: 8),
        ClipRRect(
          borderRadius: BorderRadius.circular(Radii.xs),
          child: LinearProgressIndicator(
            value: (p.inPhase / p.target).clamp(0, 1).toDouble(),
            minHeight: 5,
            backgroundColor: Neon.textDim.withValues(alpha: 0.18),
            color: color,
          ),
        ),
        if (!p.complete && (p.earned > 0 || p.phase + 1 < m.phases.length)) ...[
          const SizedBox(height: 6),
          Text(
            [
              if (p.earned > 0) '${missionBrl(p.earned)} garantidos',
              if (p.phase + 1 < m.phases.length)
                'depois +${m.phases[p.phase + 1].rides} viagens: ${missionBrl(m.phases[p.phase + 1].bonus, plus: true)}',
            ].join(' · '),
            style: AppText.caption.copyWith(color: p.earned > 0 ? Neon.okGreen : Neon.textDim),
          ),
        ],
      ],
    );
  }
}

// ------------------------------------------------------------------------------------------------ gaveta de edição

class _Form extends ChangeNotifier {
  _Form(this.all, this.editing) {
    final now = DateTime.now();
    final m = editing;
    if (m != null) {
      day = DateTime(m.start.year, m.start.month, m.start.day);
      hour = m.start.hour;
      hours = m.end.difference(m.start).inHours.clamp(1, 24 * 7);
      for (final p in m.phases) {
        _addPhase(p.rides, p.bonus);
      }
    } else {
      // Nova: logo depois da última já cadastrada (a "próxima missão"), senão a de hoje a partir das 04:00
      final last = all.isEmpty ? null : all.reduce((a, b) => a.end.isAfter(b.end) ? a : b);
      final base = last?.end ?? (now.hour < 4 ? now.subtract(const Duration(days: 1)) : now);
      day = DateTime(base.year, base.month, base.day);
      hour = last?.end.hour ?? 4;
      hours = 24;
      _addPhase(null, null);
      _addPhase(null, null);
    }
  }

  final List<UberMission> all;
  final UberMission? editing;
  late DateTime day;
  late int hour;
  late int hours;
  final rides = <TextEditingController>[];
  final bonus = <TextEditingController>[];
  bool saving = false;

  void _addPhase(int? r, double? b) {
    final rc = TextEditingController(text: r?.toString() ?? '');
    final bc = TextEditingController(text: b == null ? '' : b.toStringAsFixed(2).replaceAll('.', ',').replaceAll(',00', ''));
    rc.addListener(notifyListeners);
    bc.addListener(notifyListeners);
    rides.add(rc);
    bonus.add(bc);
  }

  void addPhase() {
    _addPhase(null, null);
    notifyListeners();
  }

  void removePhase(int i) {
    rides.removeAt(i).dispose();
    bonus.removeAt(i).dispose();
    notifyListeners();
  }

  void set(VoidCallback f) {
    f();
    notifyListeners();
  }

  DateTime get start => DateTime(day.year, day.month, day.day, hour);
  DateTime get end => start.add(Duration(hours: hours));

  /// Fases preenchidas (viagens > 0); a 1ª é obrigatória, as outras vazias são ignoradas.
  List<UberMissionPhase>? get phases {
    final out = <UberMissionPhase>[];
    for (var i = 0; i < rides.length; i++) {
      final r = int.tryParse(rides[i].text.trim()) ?? 0;
      if (r <= 0) {
        if (i == 0) return null;
        continue;
      }
      out.add(UberMissionPhase(r, parseBrlAmount(bonus[i].text) ?? 0));
    }
    return out;
  }

  UberMission? get mission {
    final ps = phases;
    if (ps == null) return null;
    return UberMission(
        id: editing?.id ?? DateTime.now().millisecondsSinceEpoch,
        start: start,
        end: end,
        phases: ps,
        adjust: editing?.adjust ?? 0);
  }

  List<UberMission> listWith(UberMission? m) =>
      [for (final x in all) if (x.id != editing?.id) x, if (m != null) m]..sort((a, b) => a.start.compareTo(b.start));
}

/// Gaveta para criar ou corrigir uma missão (dia, hora de início, duração e fases). Devolve o status novo.
Future<UberMissionsStatus?> showUberMissionSheet(BuildContext context,
    {required List<UberMission> all, UberMission? editing}) async {
  final form = _Form(all, editing);
  final r = await showAppSheet<UberMissionsStatus>(
    context,
    title: editing == null ? 'Nova missão' : 'Corrigir missão',
    subtitle: 'Copie da tela "Progresso na missão" da Uber',
    icon: Icons.flag_rounded,
    iconColor: Neon.amber,
    builder: (ctx) => _Body(form: form),
    footer: (ctx) => _Footer(form: form),
  );
  return r;
}

class _Body extends StatelessWidget {
  const _Body({required this.form});
  final _Form form;

  @override
  Widget build(BuildContext context) {
    final dim = AppText.caption.copyWith(color: Neon.textDim);
    final now = DateTime.now();
    final today = DateTime(now.year, now.month, now.day);
    return AnimatedBuilder(
      animation: form,
      builder: (context, _) {
        final days = [
          if (form.day.isBefore(today.subtract(const Duration(days: 1)))) form.day,
          for (var i = -1; i <= 3; i++) DateTime(today.year, today.month, today.day + i),
        ];
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [
            Text('Começa em', style: dim),
            const SizedBox(height: 6),
            Wrap(spacing: 8, runSpacing: 8, children: [
              for (final d in days)
                ChoiceChip(
                  label: Text(d == today ? 'hoje' : missionDay(d)),
                  selected: d == form.day,
                  onSelected: (_) => form.set(() => form.day = d),
                ),
            ]),
            const SizedBox(height: 12),
            Row(children: [
              Expanded(child: Text('Às ${_two(form.hour)}:00', style: AppText.headline)),
              IconButton(
                tooltip: 'Uma hora antes',
                onPressed: () => form.set(() => form.hour = (form.hour + 23) % 24),
                icon: const Icon(Icons.remove_rounded),
              ),
              const SizedBox(width: 8),
              IconButton(
                tooltip: 'Uma hora depois',
                onPressed: () => form.set(() => form.hour = (form.hour + 1) % 24),
                icon: const Icon(Icons.add_rounded),
              ),
            ]),
            const SizedBox(height: 8),
            Text('Duração', style: dim),
            const SizedBox(height: 6),
            Wrap(spacing: 8, runSpacing: 8, children: [
              for (final (h, l) in const [(24, '24 h'), (72, '3 dias'), (168, '7 dias')])
                ChoiceChip(label: Text(l), selected: form.hours == h, onSelected: (_) => form.set(() => form.hours = h)),
            ]),
            const SizedBox(height: 6),
            Text('Até ${missionDay(form.end)} ${_two(form.end.hour)}:00', style: dim),
            const SizedBox(height: 16),
            for (var i = 0; i < form.rides.length; i++) ...[
              Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Expanded(
                  child: TextField(
                    controller: form.rides[i],
                    keyboardType: TextInputType.number,
                    decoration: InputDecoration(
                      labelText: 'Viagens',
                      prefixText: i == 0 ? null : '+',
                      helperText: i == 0 ? 'Fase 1' : 'Fase ${i + 1} (a mais)',
                    ),
                  ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: TextField(
                    controller: form.bonus[i],
                    keyboardType: const TextInputType.numberWithOptions(decimal: true),
                    decoration: InputDecoration(labelText: 'Bônus', prefixText: i == 0 ? 'R\$ ' : '+R\$ '),
                  ),
                ),
                if (i > 0)
                  IconButton(
                    tooltip: 'Tirar fase ${i + 1}',
                    onPressed: () => form.removePhase(i),
                    icon: Icon(Icons.close_rounded, color: Neon.textDim),
                  ),
              ]),
              const SizedBox(height: 12),
            ],
            if (form.rides.length < 4)
              TextButton.icon(
                onPressed: form.addPhase,
                style: TextButton.styleFrom(minimumSize: const Size(44, 44)),
                icon: const Icon(Icons.add_rounded),
                label: const Text('Adicionar fase'),
              ),
            Text('A fase 2 é o "faça mais X viagens" que a Uber oferece depois da meta. Deixe em branco se não houver.',
                style: dim),
          ],
        );
      },
    );
  }
}

class _Footer extends StatelessWidget {
  const _Footer({required this.form});
  final _Form form;

  Future<void> _save(BuildContext context, {bool delete = false}) async {
    form.set(() => form.saving = true);
    try {
      final r = await Native.setUberMissions(form.listWith(delete ? null : form.mission));
      if (r != null && context.mounted) Navigator.pop(context, r);
    } catch (_) {
      form.set(() => form.saving = false);
      if (context.mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(const SnackBar(content: Text('Não foi possível salvar a missão. Tente de novo.')));
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: form,
      builder: (context, _) {
        final ok = form.mission != null && !form.saving;
        return Row(children: [
          if (form.editing != null) ...[
            TextButton(
              onPressed: form.saving ? null : () => _save(context, delete: true),
              style: TextButton.styleFrom(foregroundColor: Neon.red, minimumSize: const Size(44, 48)),
              child: const Text('Excluir'),
            ),
            const SizedBox(width: 8),
          ],
          Expanded(
            child: FilledButton(
              onPressed: ok ? () => _save(context) : null,
              child: form.saving
                  ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                  : const Text('Salvar missão'),
            ),
          ),
        ]);
      },
    );
  }
}
