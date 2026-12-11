import 'dart:async';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import '../widgets/ui_states.dart';
import 'ajustes_screen.dart';
import 'indrive_wallet_sheet.dart' show walletBrl;

/// "7" / "7,5".
String pctText(double v) =>
    v % 1 == 0 ? v.toInt().toString() : v.toString().replaceAll('.', ',');

double? _num(String raw) =>
    double.tryParse(raw.trim().replaceAll('%', '').replaceAll('R\$', '').replaceAll(',', '.'));

/// Abre a página da campanha (do Início ou de Ajustes).
Future<void> openCampaign99Page(BuildContext context, {String back = 'Voltar'}) =>
    Navigator.of(context).push(MaterialPageRoute<void>(
      builder: (_) => AmbientBackground(
        child: AjustesSubpage(
            group: 'Corridas', title: 'Campanha da 99', backLabel: back, child: const Campaign99Page()),
      ),
    ));

class _PhaseCtl {
  _PhaseCtl(int rides, double pct)
      : rides = TextEditingController(text: '$rides'),
        pct = TextEditingController(text: pctText(pct));
  final TextEditingController rides;
  final TextEditingController pct;
}

/// Campanha da 99 por fases (Multiplica 99): liga só no dia, fases (corridas e %), teto, taxa de finalização mínima
/// e o andamento de hoje. Grava sozinha a cada mudança.
class Campaign99Page extends StatefulWidget {
  const Campaign99Page({super.key});

  @override
  State<Campaign99Page> createState() => _Campaign99PageState();
}

class _Campaign99PageState extends State<Campaign99Page> {
  Campaign99Status? _status;
  Object? _error;
  bool _loading = true;
  bool _on = false;
  final _phases = <_PhaseCtl>[];
  final _cap = TextEditingController();
  final _tf = TextEditingController();
  int _adjust = 0;
  String _start = '00:00';
  String _end = '23:59';
  Timer? _debounce;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _debounce?.cancel();
    if (_on) _save(); // mudança digitada e ainda não gravada
    super.dispose();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    final s = await Native.campaign99();
    if (!mounted) return;
    if (s == null) {
      setState(() {
        _loading = false;
        _error = 'sem resposta do serviço';
      });
      return;
    }
    final c = s.config;
    _phases
      ..clear()
      ..addAll([
        for (final p in (c?.phases.isNotEmpty == true ? c!.phases : Campaign99Config.template))
          _PhaseCtl(p.rides, p.pct)
      ]);
    _cap.text = pctText(c?.cap ?? 300);
    _tf.text = pctText(c?.tfMin ?? 80);
    setState(() {
      _status = s;
      _on = s.active;
      _adjust = s.active ? (c?.adjust ?? 0) : 0;
      _start = c?.start ?? '00:00';
      _end = c?.end ?? '23:59';
      _loading = false;
    });
  }

  Campaign99Config _config() => Campaign99Config(
        day: _status?.today ?? '',
        phases: [
          for (final p in _phases)
            if ((int.tryParse(p.rides.text.trim()) ?? 0) > 0 && (_num(p.pct.text) ?? 0) > 0)
              Campaign99Phase(int.parse(p.rides.text.trim()), _num(p.pct.text)!),
        ],
        cap: _num(_cap.text) ?? 0,
        tfMin: _num(_tf.text) ?? 0,
        adjust: _adjust,
        start: _start,
        end: _end,
      );

  Future<void> _save() async {
    try {
      final s = await Native.setCampaign99(_on ? _config() : null);
      if (mounted && s != null) setState(() => _status = s);
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(content: Text('Não foi possível salvar a campanha. Tente de novo.')));
      }
    }
  }

  void _changed() {
    _debounce?.cancel();
    _debounce = Timer(const Duration(milliseconds: 600), _save);
  }

  void _setNow(VoidCallback f) {
    setState(f);
    _debounce?.cancel();
    _save();
  }

  @override
  Widget build(BuildContext context) {
    if (_error != null) {
      return ErrorState(
          message: 'Não deu para ler a campanha.', details: '$_error', onRetry: _load, compact: true);
    }
    if (_loading) return const SizedBox(height: 160, child: LoadingState());
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _switchCard(),
        if (_on) ...[
          if (_status?.active == true) ...[
            const SizedBox(height: 12),
            _progressCard(_status!),
          ],
          const SizedBox(height: 16),
          _timeRow(),
          const SizedBox(height: 20),
          SectionTitle(icon: Icons.stairs_rounded, color: Neon.amber, title: 'Fases'),
          const SizedBox(height: 8),
          for (var i = 0; i < _phases.length; i++) _phaseRow(i),
          Wrap(spacing: 8, runSpacing: 8, children: [
            TextButton.icon(
              onPressed: () => _setNow(() => _phases.add(_PhaseCtl(2, 10))),
              icon: const Icon(Icons.add_rounded),
              label: const Text('Adicionar fase'),
            ),
            TextButton.icon(
              onPressed: () => _setNow(() {
                _phases
                  ..clear()
                  ..addAll([for (final p in Campaign99Config.template) _PhaseCtl(p.rides, p.pct)]);
                _cap.text = '300';
                _tf.text = '80';
              }),
              icon: const Icon(Icons.auto_awesome_rounded),
              label: const Text('Modelo Multiplica 99'),
            ),
          ]),
          const SizedBox(height: 20),
          SectionTitle(icon: Icons.verified_rounded, color: Neon.cyan, title: 'Regras'),
          const SizedBox(height: 8),
          Row(children: [
            Expanded(child: _field(_cap, 'Teto por fase', prefix: 'R\$ ')),
            const SizedBox(width: 12),
            Expanded(child: _field(_tf, 'Finalização mínima', suffix: '%')),
          ]),
          const SizedBox(height: 16),
          _adjustRow(),
        ],
      ],
    );
  }

  Widget _switchCard() => Container(
        decoration: Glass.card(radius: Radii.md),
        child: SwitchListTile(
          shape: Radii.shape(Radii.md),
          value: _on,
          onChanged: (v) => _setNow(() {
            _on = v;
            if (!v) _adjust = 0;
          }),
          title: Text('Campanha hoje', style: AppText.headline),
          subtitle: Text(
            _on
                ? 'Vale só hoje. Amanhã tudo some sozinho, como se não existisse.'
                : 'Ligue só no dia da campanha da 99. Fora dele nada aparece na tarja nem no Início.',
            style: AppText.caption.copyWith(color: Neon.textDim),
          ),
        ),
      );

  Future<void> _pickTime(bool start) async {
    final cur = start ? _start : _end;
    final p = cur.split(':');
    final t = await showTimePicker(
      context: context,
      initialTime: TimeOfDay(hour: int.tryParse(p[0]) ?? 0, minute: int.tryParse(p[1]) ?? 0),
      helpText: start ? 'Início da campanha' : 'Fim da campanha',
    );
    if (t == null || !mounted) return;
    final v = '${t.hour.toString().padLeft(2, '0')}:${t.minute.toString().padLeft(2, '0')}';
    if (start ? v.compareTo(_end) >= 0 : v.compareTo(_start) <= 0) {
      ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('O fim precisa ser depois do início, no mesmo dia.')));
      return;
    }
    _setNow(() => start ? _start = v : _end = v);
  }

  /// Horário da campanha hoje: início e fim (padrão o dia todo).
  Widget _timeRow() {
    Widget btn(String label, String v, bool start) => Expanded(
          child: Pressable(
            onTap: () => _pickTime(start),
            child: Container(
              constraints: const BoxConstraints(minHeight: 56),
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
              decoration: Glass.card(radius: Radii.md),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                Text(label, style: AppText.caption.copyWith(color: Neon.textDim)),
                Text(v, style: AppText.headline.copyWith(fontFeatures: const [FontFeature.tabularFigures()])),
              ]),
            ),
          ),
        );
    return Row(children: [
      Icon(Icons.schedule_rounded, color: Neon.cyan),
      const SizedBox(width: 10),
      btn('Começa', _start, true),
      const SizedBox(width: 10),
      btn('Termina', _end, false),
    ]);
  }

  Widget _progressCard(Campaign99Status s) {
    final c = s.config!;
    final dim = AppText.caption.copyWith(color: Neon.textDim);
    final tfColor = s.eligible ? Neon.okGreen : Neon.red;
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(14),
      decoration: Glass.card(radius: Radii.md),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(children: [
            Expanded(
              child: Text(
                s.finished ? 'Todas as fases cumpridas' : 'Fase ${s.phaseIdx + 1} de ${c.phases.length}',
                style: AppText.headline,
              ),
            ),
            Text('+${walletBrl(s.bonus)}',
                style: AppText.headline.copyWith(
                    color: Neon.amber, fontFeatures: const [FontFeature.tabularFigures()])),
          ]),
          const SizedBox(height: 2),
          Text('${s.done} de ${c.totalRides} corridas concluídas'
              '${s.open > 0 ? ' · ${s.open} em andamento' : ''}'
              '${c.allDay ? '' : ' · das ${c.start} às ${c.end}'}', style: dim),
          if (s.windowNote != null)
            Text('Campanha ${s.windowNote}', style: dim.copyWith(color: Neon.amber)),
          const SizedBox(height: 10),
          Campaign99Bar(status: s),
          const SizedBox(height: 12),
          Row(children: [
            Icon(s.eligible ? Icons.check_circle_rounded : Icons.error_rounded, size: 18, color: tfColor),
            const SizedBox(width: 6),
            Expanded(
              child: Text(
                s.tf == null
                    ? 'Finalização: sem corrida aceita ainda (mínimo ${pctText(c.tfMin)}%)'
                    : 'Finalização ${s.tf!.round()}% (mínimo ${pctText(c.tfMin)}%)',
                style: AppText.body.copyWith(color: tfColor),
              ),
            ),
          ]),
          if (s.cancelsLeft != null && s.tf != null)
            Padding(
              padding: const EdgeInsets.only(top: 2, left: 24),
              child: Text(
                  s.eligible
                      ? (s.cancelsLeft == 0
                          ? 'Nenhum cancelamento cabe agora sem perder a campanha'
                          : 'Ainda cabem ${s.cancelsLeft} cancelamento(s)')
                      : 'Abaixo da mínima: conclua mais corridas para voltar',
                  style: dim),
            ),
          const SizedBox(height: 10),
          for (var i = 0; i < c.phases.length; i++)
            Padding(
              padding: const EdgeInsets.only(top: 4),
              child: Row(children: [
                Icon(
                  i < s.phaseIdx
                      ? Icons.check_circle_rounded
                      : i == s.phaseIdx
                          ? Icons.radio_button_checked_rounded
                          : Icons.radio_button_unchecked_rounded,
                  size: 16,
                  color: i <= s.phaseIdx ? Neon.amber : Neon.textDim,
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: Text('Fase ${i + 1}: ${c.phases[i].rides} corridas, +${pctText(c.phases[i].pct)}%',
                      style: AppText.body),
                ),
                Text(walletBrl(i < s.phaseBonus.length ? s.phaseBonus[i] : 0),
                    style: dim.copyWith(fontFeatures: const [FontFeature.tabularFigures()])),
              ]),
            ),
        ],
      ),
    );
  }

  Widget _phaseRow(int i) {
    final p = _phases[i];
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Row(children: [
        SizedBox(width: 56, child: Text('Fase ${i + 1}', style: AppText.body)),
        Expanded(child: _field(p.rides, 'Corridas', integer: true)),
        const SizedBox(width: 10),
        Expanded(child: _field(p.pct, 'Bônus', suffix: '%')),
        IconButton(
          tooltip: 'Remover fase',
          constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
          onPressed: _phases.length <= 1 ? null : () => _setNow(() => _phases.removeAt(i)),
          icon: const Icon(Icons.remove_circle_outline_rounded),
        ),
      ]),
    );
  }

  Widget _field(TextEditingController c, String label,
          {String? prefix, String? suffix, bool integer = false}) =>
      TextField(
        controller: c,
        keyboardType: TextInputType.numberWithOptions(decimal: !integer),
        onChanged: (_) => _changed(),
        decoration: InputDecoration(labelText: label, prefixText: prefix, suffixText: suffix, isDense: true),
      );

  Widget _adjustRow() => Container(
        padding: const EdgeInsets.fromLTRB(14, 6, 6, 6),
        decoration: Glass.card(radius: Radii.md),
        child: Row(children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('Corridas que o Amigão não viu', style: AppText.body),
              Text('Some à contagem se a 99 mostra mais concluídas', style: AppText.caption.copyWith(color: Neon.textDim)),
            ]),
          ),
          IconButton(
            tooltip: 'Menos uma',
            constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
            onPressed: _adjust <= -20 ? null : () => _setNow(() => _adjust--),
            icon: const Icon(Icons.remove_rounded),
          ),
          SizedBox(
              width: 28,
              child: Text('$_adjust', textAlign: TextAlign.center, style: AppText.headline)),
          IconButton(
            tooltip: 'Mais uma',
            constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
            onPressed: () => _setNow(() => _adjust++),
            icon: const Icon(Icons.add_rounded),
          ),
        ]),
      );
}

/// Barra fina do andamento: um trecho por fase, cheio na proporção das corridas feitas.
class Campaign99Bar extends StatelessWidget {
  const Campaign99Bar({super.key, required this.status});
  final Campaign99Status status;

  @override
  Widget build(BuildContext context) {
    final c = status.config!;
    var left = status.done;
    return Row(children: [
      for (var i = 0; i < c.phases.length; i++) ...[
        if (i > 0) const SizedBox(width: 3),
        Expanded(
          flex: c.phases[i].rides,
          child: Builder(builder: (_) {
            final r = c.phases[i].rides;
            final f = (left.clamp(0, r)) / r;
            left -= r;
            return ClipRRect(
              borderRadius: BorderRadius.circular(Radii.xs),
              child: LinearProgressIndicator(
                value: f.toDouble(),
                minHeight: 5,
                backgroundColor: Neon.textDim.withValues(alpha: 0.18),
                color: Neon.amber,
              ),
            );
          }),
        ),
      ],
    ]);
  }
}
