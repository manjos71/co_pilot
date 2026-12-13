import 'dart:async';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import '../widgets/ui_states.dart';
import 'ajustes_screen.dart';
import 'indrive_wallet_sheet.dart' show walletBrl, parseBrlAmount;

String _iso(DateTime d) =>
    '${d.year}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';
DateTime _date(String iso) => DateTime.tryParse(iso) ?? DateTime.now();
String _ddmm(String iso) {
  final d = _date(iso);
  return '${d.day.toString().padLeft(2, '0')}/${d.month.toString().padLeft(2, '0')}';
}

/// "12/12": dia em que o bônus entra na carteira (o seguinte ao fim).
String inDriveCreditDay(InDriveCampaignConfig c) {
  final d = _date(c.end).add(const Duration(days: 1));
  return '${d.day.toString().padLeft(2, '0')}/${d.month.toString().padLeft(2, '0')}';
}

Future<void> openInDriveCampaignPage(BuildContext context, {String back = 'Voltar'}) =>
    Navigator.of(context).push(MaterialPageRoute<void>(
      builder: (_) => AmbientBackground(
        child: AjustesSubpage(
            group: 'Corridas', title: 'Campanha do inDrive', backLabel: back, child: const InDriveCampaignPage()),
      ),
    ));

/// Campanha do inDrive por período: N corridas de um dia a outro rendem um bônus na carteira no dia seguinte.
class InDriveCampaignPage extends StatefulWidget {
  const InDriveCampaignPage({super.key});

  @override
  State<InDriveCampaignPage> createState() => _InDriveCampaignPageState();
}

class _InDriveCampaignPageState extends State<InDriveCampaignPage> {
  InDriveCampaignStatus? _status;
  Object? _error;
  bool _loading = true;
  bool _on = false;
  String _start = '';
  String _end = '';
  int _adjust = 0; // corridas que o Amigão não viu
  final _rides = TextEditingController();
  final _bonus = TextEditingController();
  Timer? _debounce;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    if (_debounce?.isActive == true) {
      _debounce!.cancel();
      _save();
    }
    super.dispose();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    final s = await Native.inDriveCampaign();
    if (!mounted) return;
    if (s == null) {
      setState(() {
        _loading = false;
        _error = 'sem resposta do serviço';
      });
      return;
    }
    final c = s.config;
    final now = DateTime.now();
    // Campanha que já acabou (passou o dia do bônus) volta como desligada: o motorista liga a próxima
    final over = c != null && _iso(now).compareTo(_iso(_date(c.end).add(const Duration(days: 1)))) > 0;
    setState(() {
      _status = s;
      _on = c != null && !over;
      _start = (c != null && !over) ? c.start : _iso(now);
      _end = (c != null && !over) ? c.end : _iso(now.add(const Duration(days: 1)));
      _rides.text = '${(c != null && !over) ? c.rides : 9}';
      _adjust = (c != null && !over) ? c.adjust : 0;
      _bonus.text = (c != null && !over ? c.bonus : 36).toStringAsFixed(2).replaceAll('.', ',').replaceAll(',00', '');
      _loading = false;
    });
  }

  InDriveCampaignConfig? _config() {
    final r = int.tryParse(_rides.text.trim()) ?? 0;
    if (r <= 0) return null;
    return InDriveCampaignConfig(
        start: _start, end: _end, rides: r, bonus: parseBrlAmount(_bonus.text) ?? 0, adjust: _adjust);
  }

  Future<void> _save() async {
    try {
      final s = await Native.setInDriveCampaign(_on ? _config() : null);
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

  Future<void> _pickPeriod() async {
    final now = DateTime.now();
    final r = await showDateRangePicker(
      context: context,
      firstDate: now.subtract(const Duration(days: 30)),
      lastDate: now.add(const Duration(days: 60)),
      initialDateRange: DateTimeRange(start: _date(_start), end: _date(_end)),
      helpText: 'Período da campanha',
      saveText: 'Usar',
    );
    if (r == null || !mounted) return;
    setState(() {
      _start = _iso(r.start);
      _end = _iso(r.end);
    });
    _save();
  }

  @override
  Widget build(BuildContext context) {
    if (_error != null) {
      return ErrorState(
          message: 'Não deu para ler a campanha.', details: '$_error', onRetry: _load, compact: true);
    }
    if (_loading) return const SizedBox(height: 160, child: LoadingState());
    final dim = AppText.caption.copyWith(color: Neon.textDim);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Container(
          decoration: Glass.card(radius: Radii.md),
          child: SwitchListTile(
            shape: Radii.shape(Radii.md),
            value: _on,
            onChanged: (v) {
              setState(() => _on = v);
              _save();
            },
            title: Text('Campanha ativa', style: AppText.headline),
            subtitle: Text(
              'Ligue quando o inDrive oferecer bônus por número de corridas num período. '
              'Fora do período nada aparece.',
              style: dim,
            ),
          ),
        ),
        if (_on) ...[
          if (_status?.active == true && _status?.config != null) ...[
            const SizedBox(height: 12),
            _progressCard(_status!),
            const SizedBox(height: 8),
            _adjustRow(),
          ],
          const SizedBox(height: 16),
          Container(
            decoration: Glass.card(radius: Radii.md),
            child: ListTile(
              shape: Radii.shape(Radii.md),
              minVerticalPadding: 12,
              leading: Icon(Icons.date_range_rounded, color: Neon.cyan),
              title: Text('Período', style: AppText.body),
              subtitle: Text(_start == _end ? 'Dia ${_ddmm(_start)}' : 'De ${_ddmm(_start)} a ${_ddmm(_end)}',
                  style: AppText.headline),
              trailing: Icon(Icons.chevron_right_rounded, color: Neon.textDim),
              onTap: _pickPeriod,
            ),
          ),
          const SizedBox(height: 16),
          Row(children: [
            Expanded(
              child: TextField(
                controller: _rides,
                keyboardType: TextInputType.number,
                onChanged: (_) => _changed(),
                decoration: const InputDecoration(labelText: 'Corridas', isDense: true),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: TextField(
                controller: _bonus,
                keyboardType: const TextInputType.numberWithOptions(decimal: true),
                onChanged: (_) => _changed(),
                decoration: const InputDecoration(labelText: 'Bônus', prefixText: 'R\$ ', isDense: true),
              ),
            ),
          ]),
          const SizedBox(height: 10),
          Text(
            'Contam as corridas do inDrive concluídas no período. Batida a meta, o bônus entra na carteira do '
            'inDrive no dia seguinte ao fim.',
            style: dim,
          ),
        ],
      ],
    );
  }

  void _setAdjust(int v) {
    setState(() => _adjust = v);
    _save();
  }

  /// Corridas que a campanha do inDrive contou e o Amigão não viu (como na campanha da 99).
  Widget _adjustRow() => Container(
        padding: const EdgeInsets.fromLTRB(14, 6, 6, 6),
        decoration: Glass.card(radius: Radii.md),
        child: Row(children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('Corridas que o Amigão não viu', style: AppText.body),
              Text('Some à contagem se o inDrive mostra mais concluídas',
                  style: AppText.caption.copyWith(color: Neon.textDim)),
            ]),
          ),
          IconButton(
            tooltip: 'Menos uma',
            constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
            onPressed: _adjust <= -20 ? null : () => _setAdjust(_adjust - 1),
            icon: const Icon(Icons.remove_rounded),
          ),
          SizedBox(width: 28, child: Text('$_adjust', textAlign: TextAlign.center, style: AppText.headline)),
          IconButton(
            tooltip: 'Mais uma',
            constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
            onPressed: () => _setAdjust(_adjust + 1),
            icon: const Icon(Icons.add_rounded),
          ),
        ]),
      );

  Widget _progressCard(InDriveCampaignStatus s) {
    final c = s.config!;
    final hit = s.done >= c.rides;
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(14),
      decoration: Glass.card(radius: Radii.md),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(children: [
            Expanded(child: Text('${s.done} de ${c.rides} corridas', style: AppText.headline)),
            Text(walletBrl(c.bonus),
                style: AppText.headline.copyWith(
                    color: Neon.amber, fontFeatures: const [FontFeature.tabularFigures()])),
          ]),
          const SizedBox(height: 8),
          ClipRRect(
            borderRadius: BorderRadius.circular(Radii.xs),
            child: LinearProgressIndicator(
              value: (s.done / c.rides).clamp(0, 1).toDouble(),
              minHeight: 5,
              backgroundColor: Neon.textDim.withValues(alpha: 0.18),
              color: Neon.amber,
            ),
          ),
          const SizedBox(height: 8),
          Text(
            hit
                ? 'Meta batida: o bônus entra na carteira em ${inDriveCreditDay(c)}.'
                : 'Faltam ${c.rides - s.done} até ${_ddmm(c.end)}. Bônus na carteira em ${inDriveCreditDay(c)}.',
            style: AppText.caption.copyWith(color: hit ? Neon.okGreen : Neon.textDim),
          ),
        ],
      ),
    );
  }
}
