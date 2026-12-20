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

/// Fase em edição. Na Completa, [rides] é o TOTAL de corridas até a faixa (como a 99 mostra: 6, 9, 11).
class _PhaseCtl {
  _PhaseCtl(int rides, double pct, [double guarantee = 0])
      : rides = TextEditingController(text: '$rides'),
        pct = TextEditingController(text: pctText(pct)),
        guarantee = TextEditingController(text: pctText(guarantee));
  final TextEditingController rides;
  final TextEditingController pct;
  final TextEditingController guarantee;
}

/// Controles das fases do [kind] a partir das fases gravadas (corridas a mais que a anterior).
List<_PhaseCtl> _ctlsOf(Campaign99Kind kind, List<Campaign99Phase> phases) {
  var acc = 0;
  return [
    for (final p in phases)
      if (kind == Campaign99Kind.completa)
        _PhaseCtl(acc += p.rides, 0, p.guarantee)
      else
        _PhaseCtl(p.rides, p.pct)
  ];
}

/// Campanha da 99 por fases, em dois formatos: Multiplica 99 (+% por corrida, com teto) e Completa 99 (valor garantido
/// por faixa de corridas). Liga só no dia, horário, taxa de finalização mínima e o andamento de hoje. Grava sozinha a
/// cada mudança.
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
  Campaign99Kind _kind = Campaign99Kind.multiplica;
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
    _kind = c?.kind ?? Campaign99Kind.multiplica;
    _phases
      ..clear()
      ..addAll(_ctlsOf(_kind, c?.phases.isNotEmpty == true ? c!.phases : _template(_kind)));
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

  static List<Campaign99Phase> _template(Campaign99Kind k) =>
      k == Campaign99Kind.completa ? Campaign99Config.templateCompleta : Campaign99Config.template;

  bool get _completa => _kind == Campaign99Kind.completa;

  /// Fases válidas. Na Completa o total digitado vira "corridas a mais que a faixa anterior"; faixa que não aumenta o
  /// total fica de fora.
  List<Campaign99Phase> _phaseList() {
    if (!_completa) {
      return [
        for (final p in _phases)
          if ((int.tryParse(p.rides.text.trim()) ?? 0) > 0 && (_num(p.pct.text) ?? 0) > 0)
            Campaign99Phase(int.parse(p.rides.text.trim()), _num(p.pct.text)!),
      ];
    }
    final out = <Campaign99Phase>[];
    var prev = 0;
    for (final p in _phases) {
      final total = int.tryParse(p.rides.text.trim()) ?? 0;
      final g = _num(p.guarantee.text) ?? 0;
      if (total <= prev || g <= 0) continue;
      out.add(Campaign99Phase(total - prev, 0, guarantee: g));
      prev = total;
    }
    return out;
  }

  Campaign99Config _config() => Campaign99Config(
        day: _status?.today ?? '',
        kind: _kind,
        phases: _phaseList(),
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
          const SizedBox(height: 12),
          _kindSelector(),
          if (_status?.active == true && _status!.config?.kind == _kind) ...[
            const SizedBox(height: 12),
            _completa ? _completaCard(_status!) : _progressCard(_status!),
          ],
          const SizedBox(height: 16),
          _timeRow(),
          const SizedBox(height: 20),
          SectionTitle(
              icon: Icons.stairs_rounded, color: Neon.amber, title: _completa ? 'Faixas de valor garantido' : 'Fases'),
          const SizedBox(height: 8),
          for (var i = 0; i < _phases.length; i++) _completa ? _tierRow(i) : _phaseRow(i),
          Wrap(spacing: 8, runSpacing: 8, children: [
            TextButton.icon(
              onPressed: () => _setNow(() => _phases.add(_completa ? _nextTier() : _PhaseCtl(2, 10))),
              icon: const Icon(Icons.add_rounded),
              label: Text(_completa ? 'Adicionar faixa' : 'Adicionar fase'),
            ),
            TextButton.icon(
              onPressed: () => _setNow(() {
                _phases
                  ..clear()
                  ..addAll(_ctlsOf(_kind, _template(_kind)));
                if (!_completa) _cap.text = '300';
                _tf.text = '80';
              }),
              icon: const Icon(Icons.auto_awesome_rounded),
              label: Text(_completa ? 'Modelo Completa 99' : 'Modelo Multiplica 99'),
            ),
          ]),
          const SizedBox(height: 20),
          SectionTitle(icon: Icons.verified_rounded, color: Neon.cyan, title: 'Regras'),
          const SizedBox(height: 8),
          if (_completa) ...[
            _field(_tf, 'Finalização mínima', suffix: '%'),
            const SizedBox(height: 6),
            Text('Na Completa a finalização é a do dia inteiro, não só a do horário.',
                style: AppText.caption.copyWith(color: Neon.textDim)),
          ] else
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

  /// Multiplica (+% por corrida) ou Completa (valor garantido). Trocar carrega o modelo do formato escolhido.
  Widget _kindSelector() => SizedBox(
        width: double.infinity,
        child: SegmentedButton<Campaign99Kind>(
          showSelectedIcon: false,
          segments: const [
            ButtonSegment(value: Campaign99Kind.multiplica, label: Text('Multiplica')),
            ButtonSegment(value: Campaign99Kind.completa, label: Text('Completa')),
          ],
          selected: {_kind},
          onSelectionChanged: (v) => _setNow(() {
            _kind = v.first;
            _phases
              ..clear()
              ..addAll(_ctlsOf(_kind, _template(_kind)));
            _adjust = 0;
          }),
        ),
      );

  /// Próxima faixa da Completa: 2 corridas e R\$ 50 a mais que a última.
  _PhaseCtl _nextTier() {
    final last = _phases.isEmpty ? null : _phases.last;
    final total = int.tryParse(last?.rides.text.trim() ?? '') ?? 0;
    final g = _num(last?.guarantee.text ?? '') ?? 0;
    return _PhaseCtl(total + 2, 0, g + 50);
  }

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
                // Só a fase cumprida rende: a atual mostra quanto renderá se for cumprida
                Text(
                    i < s.phaseIdx
                        ? walletBrl(i < s.phaseBonus.length ? s.phaseBonus[i] : 0)
                        : i == s.phaseIdx && s.pendingBonus > 0.005
                            ? '${walletBrl(s.pendingBonus)} se cumprir'
                            : '',
                    style: dim.copyWith(fontFeatures: const [FontFeature.tabularFigures()])),
              ]),
            ),
        ],
      ),
    );
  }

  /// Andamento da Completa: faixa alcançada, ganho no horário e a diferença que a 99 paga.
  Widget _completaCard(Campaign99Status s) {
    final c = s.config!;
    final dim = AppText.caption.copyWith(color: Neon.textDim);
    final tfColor = s.eligible ? Neon.okGreen : Neon.red;
    final next = s.finished ? null : c.cumRides(s.phaseIdx);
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
                s.phaseIdx == 0
                    ? 'Nenhuma faixa ainda'
                    : 'Faixa de ${c.cumRides(s.phaseIdx - 1)} corridas: ${walletBrl(s.guarantee)}',
                style: AppText.headline,
              ),
            ),
            Text('+${walletBrl(s.bonus)}',
                style: AppText.headline.copyWith(
                    color: Neon.amber, fontFeatures: const [FontFeature.tabularFigures()])),
          ]),
          const SizedBox(height: 2),
          Text('${s.done} corridas concluídas · ganho ${walletBrl(s.earned)}'
              '${s.open > 0 ? ' · ${s.open} em andamento' : ''}'
              '${c.allDay ? '' : ' · das ${c.start} às ${c.end}'}', style: dim),
          if (s.windowNote != null)
            Text('Campanha ${s.windowNote}', style: dim.copyWith(color: Neon.amber)),
          const SizedBox(height: 4),
          Text(
            s.phaseIdx == 0
                ? 'A 99 só completa o valor a partir da primeira faixa.'
                : s.bonus > 0.005
                    ? 'A 99 paga a diferença até o garantido (${walletBrl(s.bonus)}), um dia depois.'
                    : 'O ganho já passou do garantido: a 99 não precisa completar nada.',
            style: dim,
          ),
          const SizedBox(height: 10),
          Campaign99Bar(status: s),
          const SizedBox(height: 12),
          Row(children: [
            Icon(s.eligible ? Icons.check_circle_rounded : Icons.error_rounded, size: 18, color: tfColor),
            const SizedBox(width: 6),
            Expanded(
              child: Text(
                s.tf == null
                    ? 'Finalização do dia: sem corrida aceita ainda (mínimo ${pctText(c.tfMin)}%)'
                    : 'Finalização do dia ${s.tf!.round()}% (mínimo ${pctText(c.tfMin)}%)',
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
                  child: Text('${c.cumRides(i)} corridas: ${walletBrl(c.phases[i].guarantee)}', style: AppText.body),
                ),
                Text(
                    i == s.phaseIdx && next != null
                        ? 'faltam ${next - s.done}'
                        : '',
                    style: dim.copyWith(fontFeatures: const [FontFeature.tabularFigures()])),
              ]),
            ),
        ],
      ),
    );
  }

  /// Faixa da Completa: total de corridas (como a 99 mostra) e o valor garantido.
  Widget _tierRow(int i) {
    final p = _phases[i];
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Row(children: [
        SizedBox(width: 56, child: Text('Faixa ${i + 1}', style: AppText.body)),
        Expanded(child: _field(p.rides, 'Corridas', integer: true)),
        const SizedBox(width: 10),
        Expanded(child: _field(p.guarantee, 'Garantido', prefix: 'R\$ ')),
        IconButton(
          tooltip: 'Remover faixa',
          constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
          onPressed: _phases.length <= 1 ? null : () => _setNow(() => _phases.removeAt(i)),
          icon: const Icon(Icons.remove_circle_outline_rounded),
        ),
      ]),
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

/// Barra do andamento: um trecho por fase, cheio na proporção das corridas feitas, com "Fase 1 · 6 de 6" embaixo.
class Campaign99Bar extends StatelessWidget {
  const Campaign99Bar({super.key, required this.status});
  final Campaign99Status status;

  @override
  Widget build(BuildContext context) {
    final c = status.config!;
    var left = status.done;
    return Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
      for (var i = 0; i < c.phases.length; i++) ...[
        if (i > 0) const SizedBox(width: 4),
        Expanded(
          flex: c.phases[i].rides,
          child: Builder(builder: (_) {
            final r = c.phases[i].rides;
            final n = left.clamp(0, r);
            left -= r;
            final full = n >= r;
            return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              ClipRRect(
                borderRadius: BorderRadius.circular(Radii.xs),
                child: LinearProgressIndicator(
                  value: n / r,
                  minHeight: 5,
                  backgroundColor: Neon.textDim.withValues(alpha: 0.18),
                  color: full ? Neon.okGreen : Neon.amber,
                ),
              ),
              const SizedBox(height: 4),
              FittedBox(
                fit: BoxFit.scaleDown,
                alignment: Alignment.centerLeft,
                child: Text(
                  // Completa: total acumulado, como a 99 mostra ("7 de 9")
                  c.completa
                      ? (n > 0 ? '${c.cumRides(i) - r + n} de ${c.cumRides(i)}' : '${c.cumRides(i)} corridas')
                      : 'Fase ${i + 1} · $n de $r',
                  maxLines: 1,
                  style: AppText.caption.copyWith(
                    color: full ? Neon.okGreen : (n > 0 ? Neon.text : Neon.textDim),
                    fontWeight: FontWeight.w600,
                    fontFeatures: const [FontFeature.tabularFigures()],
                  ),
                ),
              ),
            ]);
          }),
        ),
      ],
    ]);
  }
}
