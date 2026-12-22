import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import '../widgets/typed_date_time_field.dart';

/// Tipo de card manual do histórico.
enum ManualEntryType { ride, bonus }

/// Formulário para criar um card manual no histórico:
/// - Corrida: todas as informações cabíveis (valor, trechos, nota, endereços, aceite/início/fim)
/// - Bônus da plataforma: valor, data e descrição
class ManualEntryScreen extends StatefulWidget {
  const ManualEntryScreen({super.key, required this.type, this.editing});

  final ManualEntryType type;

  /// Card existente do histórico a editar (null = criar novo).
  final OfferRecord? editing;

  @override
  State<ManualEntryScreen> createState() => _ManualEntryScreenState();
}

class _ManualEntryScreenState extends State<ManualEntryScreen> {
  final _formKey = GlobalKey<FormState>();
  String _source = 'Uber';
  DateTime _acceptedAt = DateTime.now();
  DateTime? _startedAt;
  DateTime? _endedAt;
  bool _reservation = false;
  bool _saving = false;

  final _price = TextEditingController();
  /// Valor que a plataforma pagou depois do fim, quando a leitura escapou; o valor da corrida fica riscado ao lado.
  final _adjusted = TextEditingController();
  bool get _hasAdjusted => !_isBonus && (widget.editing?.source ?? _source) != 'inDrive';
  final _pickupKm = TextEditingController();
  final _pickupMin = TextEditingController();
  final _totalKm = TextEditingController();
  final _totalMin = TextEditingController();
  final _rating = TextEditingController();
  final _pickupAddress = TextEditingController();
  final _dropoffAddress = TextEditingController();
  final _note = TextEditingController();
  /// inDrive: taxa de serviço do card (%); vazio = a padrão das Configurações.
  final _feePct = TextEditingController();
  /// Extra/gorjeta: somado ao valor do motorista, sem taxa.
  final _tip = TextEditingController();
  final _toll = TextEditingController();
  /// Corrida cancelada: taxa de deslocamento paga pela plataforma.
  final _cancelFee = TextEditingController();
  /// Distância pela rota de carro entre o embarque e o destino (18/12): card recuperado só com os endereços.
  final _pickupFocus = FocusNode();
  final _dropoffFocus = FocusNode();
  bool _routing = false;
  /// A distância percorrida veio da rota (e não do motorista): endereço trocado → calcula de novo.
  bool _kmFromRoute = false;
  String? _routeKey;
  String? _routeNote;
  bool _routeFailed = false;

  /// Só a 99 paga taxa de deslocamento no cancelamento; preenchida, a corrida fica cancelada.
  bool get _hasCancelFee => !_isBonus && _source == '99';

  bool get _isBonus => widget.type == ManualEntryType.bonus;
  bool get _isEdit => widget.editing != null;

  @override
  void initState() {
    super.initState();
    // Saiu do campo de endereço com os dois preenchidos e a distância vazia: calcula pela rota
    _pickupFocus.addListener(() {
      if (!_pickupFocus.hasFocus) _calcRoute(auto: true);
    });
    _dropoffFocus.addListener(() {
      if (!_dropoffFocus.hasFocus) _calcRoute(auto: true);
    });
    final e = widget.editing;
    if (e == null) return;
    String n(num v) => v == 0 ? '' : (v % 1 == 0 ? v.toInt().toString() : v.toString().replaceAll('.', ','));
    _source = e.source;
    _price.text = n(e.adjustedFrom ?? e.price);
    if (e.adjustedFrom != null) _adjusted.text = n(e.price);
    _pickupKm.text = n(e.pickupKm);
    _pickupMin.text = n(e.pickupMin);
    // Distância percorrida e tempo total (embarque + viagem): dão o R\$/km e o R\$/h do card
    _totalKm.text = n(_r2(e.pickupKm + e.tripKm));
    _totalMin.text = n(e.pickupMin + e.tripMin);
    _rating.text = e.rating != null ? n(e.rating!) : '';
    _pickupAddress.text = e.pickupAddress ?? '';
    _dropoffAddress.text = e.dropoffAddress ?? '';
    _note.text = e.note ?? '';
    if (e.feeFromOffer) _feePct.text = n(e.feePct);
    _tip.text = n(e.tip);
    _toll.text = n(e.toll);
    _cancelFee.text = n(e.cancelFee);
    _acceptedAt = DateTime.fromMillisecondsSinceEpoch(e.acceptedAt ?? e.time);
    if (e.tripStartedAt != null) _startedAt = DateTime.fromMillisecondsSinceEpoch(e.tripStartedAt!);
    if (e.tripEndedAt != null) _endedAt = DateTime.fromMillisecondsSinceEpoch(e.tripEndedAt!);
    _reservation = e.reservation;
    if (!_isBonus) WidgetsBinding.instance.addPostFrameCallback((_) => _calcRoute(auto: true));
  }

  @override
  void dispose() {
    for (final c in [_price, _adjusted, _pickupKm, _pickupMin, _totalKm, _totalMin, _rating, _pickupAddress, _dropoffAddress, _note, _feePct, _tip, _toll, _cancelFee]) {
      c.dispose();
    }
    _pickupFocus.dispose();
    _dropoffFocus.dispose();
    super.dispose();
  }

  static String _kmText(double v) => v.toStringAsFixed(1).replaceAll('.', ',').replaceAll(RegExp(r',0$'), '');

  /// Distância percorrida pela rota de carro do embarque ao destino (somados os km até o embarque, se houver).
  /// [auto]: só com a distância vazia (ou já vinda da rota) e endereços novos; a falha fica na linha abaixo do botão.
  Future<void> _calcRoute({bool auto = false}) async {
    final from = _pickupAddress.text.trim(), to = _dropoffAddress.text.trim();
    if (_isBonus || from.isEmpty || to.isEmpty || _routing) return;
    final key = '$from|$to';
    if (auto && (key == _routeKey || !((_num(_totalKm.text) ?? 0) <= 0 || _kmFromRoute))) return;
    _routeKey = key;
    setState(() => _routing = true);
    try {
      // Endereço que o motorista não mudou: vale a coordenada exata que o app da corrida mandou ao GPS
      final e = widget.editing;
      final r = await Native.routeDistance(from, to,
          fromAt: from == (e?.pickupAddress ?? '').trim() && e?.pickupAddressVia != 'manual' ? e?.pickupPoint : null,
          toAt: to == (e?.dropoffAddress ?? '').trim() && e?.dropoffAddressVia != 'manual' ? e?.dropoffPoint : null);
      if (!mounted) return;
      final stale = '${_pickupAddress.text.trim()}|${_dropoffAddress.text.trim()}' != key;
      final pk = _num(_pickupKm.text) ?? 0.0;
      setState(() {
        _routing = false;
        if (stale) return; // endereço mudou durante o cálculo: o próximo cálculo vale
        _kmFromRoute = true;
        _routeFailed = false;
        _totalKm.text = _kmText(_r2(pk + r.km));
        final time = (_num(_totalMin.text) ?? 0) <= 0 ? _proposedTime(r.min) : null;
        if (time != null) {
          _totalMin.text = '${time.total}';
          if (time.pickup > 0 && (_num(_pickupMin.text) ?? 0) <= 0) _pickupMin.text = '${time.pickup}';
        }
        _routeNote = 'Rota de carro: ${_kmText(r.km)} km'
            '${r.min > 0 ? ' (~${r.min} min sem trânsito)' : ''}'
            '${pk > 0 ? ', mais ${_kmText(pk)} km até o embarque' : ''}. '
            '${time == null ? '' : 'Tempo: ${time.total} min, ${time.why}. '}'
            'De ${r.from} até ${r.to}. Confira se os endereços achados são os da corrida.';
      });
    } catch (e) {
      if (!mounted) return;
      final msg = e is RouteError ? e.message : 'Não foi possível calcular a rota agora.';
      setState(() {
        _routing = false;
        _routeFailed = true;
        _routeNote = msg;
      });
      if (!auto) _snack(msg);
    }
  }

  /// Tempo proposto junto da distância (21/12): do começo do deslocamento até a entrega, pelos horários do card. Sem o fim, o da rota,
  /// que não inclui a ida até o passageiro.
  ({int total, int pickup, String why})? _proposedTime(int routeMin) {
    final e = widget.editing;
    final end = _endedAt;
    if (end != null) {
      // Aceita com o passageiro anterior a bordo: o deslocamento começou quando ele desceu
      final chained = e?.travelStartAt != null && e?.acceptedAt == _acceptedAt.millisecondsSinceEpoch;
      final from = chained ? DateTime.fromMillisecondsSinceEpoch(e!.travelStartAt!) : _acceptedAt;
      final total = end.difference(from).inMinutes;
      if (total > 0) {
        String hm(DateTime d) => '${d.hour.toString().padLeft(2, '0')}:${d.minute.toString().padLeft(2, '0')}';
        final go = _startedAt == null ? 0 : _startedAt!.difference(from).inMinutes.clamp(0, total);
        return (total: total, pickup: go, why: 'do começo do deslocamento (${hm(from)}) até a entrega (${hm(end)})');
      }
    }
    if (routeMin <= 0) return null;
    final go = (_num(_pickupMin.text) ?? 0).round();
    return (total: go + routeMin, pickup: go, why: go > 0 ? 'o da rota mais o do embarque' : 'só o da rota, sem o deslocamento até o embarque');
  }

  /// O que o app sabe do endereço que está no campo: leitura recusada, sem número ou vindo do GPS. Some quando o motorista mexe nele.
  String? _addressHint({required bool pickup}) {
    final e = widget.editing;
    if (e == null) return null;
    final text = (pickup ? _pickupAddress : _dropoffAddress).text.trim();
    if (text != ((pickup ? e.pickupAddress : e.dropoffAddress) ?? '').trim()) return null;
    if (text.isEmpty) {
      final raw = pickup ? e.pickupAddressRaw : e.dropoffAddressRaw;
      if (!e.readsAddress) return null;
      return raw == null ? OfferRecord.addressUnread : '${OfferRecord.addressUnread}. A leitura foi: "$raw"';
    }
    return switch (e.addressNote(pickup: pickup)) {
      'pelo GPS' => 'Da coordenada exata que o app da corrida mandou ao GPS.',
      'sem número' => 'Sem número: a plataforma mostrou só a rua.',
      _ => null,
    };
  }

  Widget _routeButton() {
    final ready = _pickupAddress.text.trim().isNotEmpty && _dropoffAddress.text.trim().isNotEmpty;
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const SizedBox(height: 10),
      OutlinedButton.icon(
        style: OutlinedButton.styleFrom(minimumSize: const Size(44, 48)),
        onPressed: !ready || _routing ? null : () => _calcRoute(),
        icon: _routing
            ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
            : const Icon(Icons.route_rounded, size: 18),
        label: Text(_routing ? 'Calculando a rota…' : 'Calcular a distância pela rota'),
      ),
      if (_routeNote != null)
        Padding(
          padding: const EdgeInsets.only(top: 4),
          child: Text(_routeNote!,
              style: AppText.caption.copyWith(color: _routeFailed ? Neon.amber : Neon.textDim)),
        ),
    ]);
  }

  static double _r2(double v) => (v * 100).round() / 100;

  static double? _num(String s) => double.tryParse(s.trim().replaceAll('R\$', '').replaceAll(' ', '').replaceAll(',', '.'));

  Future<void> _save() async {
    if (!_formKey.currentState!.validate()) return;
    // Nenhum campo é obrigatório: o que ficar em branco só deixa de mostrar o resultado que depende dele ([_missing])
    final totalKm = _num(_totalKm.text) ?? 0.0;
    final totalMin = (_num(_totalMin.text) ?? 0).round();
    final pickupKm = _num(_pickupKm.text) ?? 0.0;
    final pickupMin = (_num(_pickupMin.text) ?? 0).round();
    if (!_isBonus && (pickupKm > totalKm + 0.001 || pickupMin > totalMin)) {
      _snack('O embarque não pode ser maior que a distância percorrida ou o tempo total.');
      return;
    }
    final tripKm = _r2(totalKm - pickupKm);
    final tripMin = totalMin - pickupMin;
    if (_startedAt != null && _startedAt!.isBefore(_acceptedAt)) {
      _snack('O início não pode ser antes do aceite.');
      return;
    }
    if (_endedAt != null && _endedAt!.isBefore(_startedAt ?? _acceptedAt)) {
      _snack('O fim não pode ser antes do início/aceite.');
      return;
    }
    setState(() => _saving = true);
    final data = <String, dynamic>{
      'type': _isBonus ? 'bonus' : 'ride',
      'source': _source,
      'price': _num(_price.text) ?? 0.0,
      'time': _acceptedAt.millisecondsSinceEpoch,
      'note': _note.text.trim(),
    };
    if (!_isBonus) {
      data.addAll({
        'pickupKm': pickupKm,
        'pickupMin': pickupMin,
        'tripKm': tripKm,
        'tripMin': tripMin,
        if (_num(_rating.text) != null) 'rating': _num(_rating.text),
        'pickupAddress': _pickupAddress.text.trim(),
        'dropoffAddress': _dropoffAddress.text.trim(),
        'acceptedAt': _acceptedAt.millisecondsSinceEpoch,
        'tip': _num(_tip.text) ?? 0.0,
        if (_hasAdjusted) 'adjustedPrice': _num(_adjusted.text),
        if (_source == 'inDrive') 'toll': _num(_toll.text) ?? 0.0,
        if (_hasCancelFee) 'cancelFee': _num(_cancelFee.text) ?? 0.0,
        if (_startedAt != null) 'tripStartedAt': _startedAt!.millisecondsSinceEpoch,
        if (_endedAt != null) 'tripEndedAt': _endedAt!.millisecondsSinceEpoch,
        'reservation': _reservation,
      });
    }
    try {
      if (_isEdit) {
        final e = widget.editing!;
        final upd = <String, dynamic>{
          'price': _num(_price.text) ?? e.price,
          'note': _note.text.trim(),
          // Plataforma trocada na edição (ex.: bônus lançado na Uber que era da 99)
          if (_source != e.source) 'source': _source,
        };
        if (!_isBonus) {
          upd.addAll({
            'pickupKm': pickupKm,
            'pickupMin': pickupMin,
            'tripKm': tripKm,
            'tripMin': tripMin,
            'rating': _num(_rating.text),
            'pickupAddress': _pickupAddress.text.trim(),
            'dropoffAddress': _dropoffAddress.text.trim(),
            // inDrive: taxa do card (vazio = padrão das Configurações)
            if (_source == 'inDrive') 'feePct': _num(_feePct.text),
            'tip': _num(_tip.text) ?? 0.0,
            if (_hasAdjusted) 'adjustedPrice': _num(_adjusted.text),
            if (_source == 'inDrive') 'toll': _num(_toll.text) ?? 0.0,
            if (_hasCancelFee) 'cancelFee': _num(_cancelFee.text) ?? 0.0,
            // só grava aceite se já existia ou se o motorista alterou
            if (e.acceptedAt != null || e.accepted) 'acceptedAt': _acceptedAt.millisecondsSinceEpoch,
            'tripStartedAt': _startedAt?.millisecondsSinceEpoch ?? 0,
            'tripEndedAt': _endedAt?.millisecondsSinceEpoch ?? 0,
          });
        }
        await Native.updateHistoryItem(e.time, upd);
        if (mounted) Navigator.pop(context, true);
        return;
      }
      await Native.addManualHistoryEntry(data);
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) {
        setState(() => _saving = false);
        _snack('Erro ao salvar: $e');
      }
    }
  }

  void _snack(String msg) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg), backgroundColor: Neon.red));
  }

  InputDecoration _dec(String label, {String? hint, String? suffix, String? helper}) => InputDecoration(
        labelText: label,
        hintText: hint,
        helperText: helper,
        helperMaxLines: 3,
        helperStyle: AppText.caption.copyWith(color: helper != null && helper.startsWith('Da coordenada') ? Neon.textDim : Neon.amber),
        suffixText: suffix,
        isDense: true,
        filled: true,
        fillColor: Neon.surfaceHi,
        labelStyle: TextStyle(color: Neon.textDim, fontSize: 13),
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(10), borderSide: BorderSide.none),
      );

  /// Campos em branco e o que deixa de aparecer por causa deles (aviso, não impede salvar).
  List<String> _missing() {
    bool blank(TextEditingController c) => (_num(c.text) ?? 0) <= 0;
    if (_isBonus) {
      return [
        if (widget.editing == null && blank(_price)) 'Sem o valor: o bônus não soma nos ganhos.',
        if (_note.text.trim().isEmpty) 'Sem a descrição: o card mostra só "Bônus".',
      ];
    }
    final e = widget.editing;
    final counted = e == null || e.manual || e.acceptedVia == 'print' || _startedAt != null;
    return [
      if (e == null && blank(_price) && !(_hasCancelFee && !blank(_cancelFee)))
        'Sem o valor da corrida: ela não soma nos ganhos do dia e do mês.',
      if (blank(_totalKm))
        'Sem a distância percorrida: o card não mostra o R\$/km (nem o custo do veículo pela distância). '
            'Com o embarque e o destino, "Calcular a distância pela rota" preenche.',
      if (blank(_totalMin)) 'Sem o tempo total: o card não mostra o R\$/h.',
      if (_endedAt == null) 'Sem o fim: a corrida não conta como concluída nos ganhos.',
      if (_endedAt != null && !counted) 'Sem o embarque: a corrida não conta como concluída nos ganhos.',
      if (_pickupAddress.text.trim().isEmpty && _dropoffAddress.text.trim().isEmpty)
        'Sem os endereços: o card não mostra os botões de mapa.',
    ];
  }

  Widget _missingBox() {
    final m = _missing();
    if (m.isEmpty) return const SizedBox.shrink();
    return Container(
      margin: const EdgeInsets.only(top: 16),
      padding: const EdgeInsets.all(12),
      decoration: Glass.card(radius: Radii.md, tint: Neon.amber),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          Icon(Icons.info_outline_rounded, size: 18, color: Neon.amber),
          const SizedBox(width: 8),
          Expanded(child: Text('Pode salvar assim. Só fica de fora:', style: AppText.headline)),
        ]),
        const SizedBox(height: 6),
        for (final t in m)
          Padding(
            padding: const EdgeInsets.only(top: 4),
            child: Text('• $t', style: AppText.caption.copyWith(color: Neon.textDim)),
          ),
      ]),
    );
  }

  Widget _numField(TextEditingController c, String label, {String? suffix, bool integer = false}) {
    return TextFormField(
      controller: c,
      keyboardType: TextInputType.numberWithOptions(decimal: !integer),
      style: TextStyle(color: Neon.white),
      decoration: _dec(label, suffix: suffix),
      onChanged: (_) => setState(() {
        // Distância digitada pelo motorista: a rota não a troca mais sozinha
        if (identical(c, _totalKm)) _kmFromRoute = false;
      }),
      validator: (v) {
        if ((v == null || v.trim().isEmpty)) return null;
        final n = _num(v);
        if (n == null || n < 0) return 'Valor inválido';
        return null;
      },
    );
  }

  /// Data e hora digitadas (sem calendário/relógio). Etapa vazia abre com o dia do aceite (hoje, num card de hoje)
  /// e a hora de agora, para só confirmar ou ajustar.
  Widget _dateTile(String label, DateTime? value, ValueChanged<DateTime?> onChanged, {bool clearable = true}) {
    return TypedDateTimeField(
      label: label,
      value: value,
      clearable: clearable,
      defaultDate: _acceptedAt,
      onChanged: (d) => setState(() => onChanged(d)),
    );
  }

  Widget _section(String title) => Padding(
        padding: const EdgeInsets.only(top: 16, bottom: 8),
        child: Text(title, style: TextStyle(color: Neon.cyan, fontSize: 12, fontWeight: FontWeight.w900, letterSpacing: 1.2)),
      );

  @override
  Widget build(BuildContext context) {
    const platforms = ['Uber', '99', 'inDrive'];
    return Scaffold(
      backgroundColor: Neon.bg,
      appBar: AppBar(
        backgroundColor: Neon.surface,
        title: Text(_isEdit
            ? (_isBonus ? 'Editar bônus' : 'Editar corrida')
            : (_isBonus ? 'Novo bônus da plataforma' : 'Nova corrida (manual)')),
      ),
      body: Form(
        key: _formKey,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
          children: [
            Padding(
              padding: const EdgeInsets.only(top: 8),
              child: Text('Nenhum campo é obrigatório: o que ficar em branco só deixa de mostrar o resultado que depende dele.',
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
            ),
            _section('PLATAFORMA'),
            Wrap(
              spacing: 8,
              children: [
                for (final p in platforms)
                  ChoiceChip(
                    label: Text(p),
                    selected: _source == p,
                    onSelected: (_) => setState(() => _source = p),
                  ),
              ],
            ),
            _section(_isBonus ? 'BÔNUS' : 'VALOR E ACEITE'),
            _numField(_price, _isBonus ? 'Valor do bônus (R\$)' : 'Valor da corrida (R\$)'),
            const SizedBox(height: 10),
            if (_hasAdjusted) ...[
              _numField(_adjusted, 'Valor ajustado pela plataforma (R\$)'),
              Padding(
                padding: const EdgeInsets.only(top: 4, bottom: 10),
                child: Text(
                  'Se a plataforma pagou outro valor depois do fim: os ganhos usam este e o valor da corrida fica riscado.',
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                ),
              ),
            ],
            if (!_isBonus) ...[
              _numField(_tip, 'Extra / gorjeta (R\$)'),
              Padding(
                padding: const EdgeInsets.only(top: 4, bottom: 10),
                child: Text(
                  'Somado ao valor que fica com o motorista, sem taxa da plataforma.',
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                ),
              ),
              if (_hasCancelFee) ...[
                _numField(_cancelFee, 'Taxa de deslocamento — corrida cancelada (R\$)'),
                Padding(
                  padding: const EdgeInsets.only(top: 4, bottom: 10),
                  child: Text(
                    'Se a 99 pagou o deslocamento num cancelamento (seu ou do passageiro): a corrida fica como '
                    'CANCELADA e a taxa conta nos ganhos do dia. Em corrida nova, deixe o valor da corrida em 0.',
                    style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                  ),
                ),
              ],
            ],
            if (!_isBonus && _source == 'inDrive') ...[
              _numField(_feePct, 'Taxa de serviço do inDrive (%)', suffix: '%'),
              Padding(
                padding: const EdgeInsets.only(top: 4, bottom: 10),
                child: Text(
                  'Deixe vazio para usar a taxa padrão das Configurações. Corrida com taxa diferenciada (ex.: 1%): informe aqui.',
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                ),
              ),
              _numField(_toll, 'Pedágio pago por você (R\$)'),
              Padding(
                padding: const EdgeInsets.only(top: 4, bottom: 10),
                child: Text(
                  'No inDrive o pedágio é por conta do motorista: sai do líquido (lucro) do dia. O valor bruto da corrida não muda.',
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                ),
              ),
            ],
            _dateTile(_isBonus ? 'Data' : 'Aceite', _acceptedAt, (d) => _acceptedAt = d ?? _acceptedAt, clearable: false),
            if (_isBonus) ...[
              const SizedBox(height: 10),
              TextFormField(
                controller: _note,
                style: TextStyle(color: Neon.white),
                decoration: _dec('Descrição', hint: 'Ex: Promoção 20 viagens, Meta semanal'),
                onChanged: (_) => setState(() {}),
              ),
            ] else ...[
              _section('DISTÂNCIA E TEMPO'),
              Row(children: [
                Expanded(child: _numField(_totalKm, 'Distância percorrida', suffix: 'km')),
                const SizedBox(width: 8),
                Expanded(child: _numField(_totalMin, 'Tempo total', suffix: 'min', integer: true)),
              ]),
              Padding(
                padding: const EdgeInsets.only(top: 4, bottom: 10),
                child: Text(
                  'Embarque + viagem: é o que dá o R\$/km e o R\$/h do card.',
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                ),
              ),
              Row(children: [
                Expanded(child: _numField(_pickupKm, 'Até o embarque (opcional)', suffix: 'km')),
                const SizedBox(width: 8),
                Expanded(child: _numField(_pickupMin, 'Até o embarque', suffix: 'min', integer: true)),
              ]),
              Padding(
                padding: const EdgeInsets.only(top: 4, bottom: 10),
                child: Text(
                  'Parte da distância e do tempo acima, se quiser separar o trecho até o passageiro.',
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                ),
              ),
              _numField(_rating, 'Nota do passageiro (opcional)', suffix: '★'),
              _section('ENDEREÇOS'),
              TextFormField(
                  controller: _pickupAddress,
                  focusNode: _pickupFocus,
                  style: TextStyle(color: Neon.white),
                  decoration: _dec('Embarque', helper: _addressHint(pickup: true)),
                  onChanged: (_) => setState(() {})),
              const SizedBox(height: 10),
              TextFormField(
                  controller: _dropoffAddress,
                  focusNode: _dropoffFocus,
                  style: TextStyle(color: Neon.white),
                  decoration: _dec('Destino', helper: _addressHint(pickup: false)),
                  onChanged: (_) => setState(() {})),
              _routeButton(),
              _section('CICLO DA CORRIDA'),
              _dateTile('Embarque', _startedAt, (d) => _startedAt = d),
              const SizedBox(height: 10),
              _dateTile('Fim', _endedAt, (d) => _endedAt = d),
              const SizedBox(height: 4),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                value: _reservation,
                onChanged: (v) => setState(() => _reservation = v),
                title: Text('Corrida de reserva', style: TextStyle(color: Neon.white, fontSize: 14)),
              ),
              TextFormField(
                controller: _note,
                style: TextStyle(color: Neon.white),
                decoration: _dec('Observação (opcional)'),
                maxLines: 2,
              ),
            ],
            _missingBox(),
            const SizedBox(height: 24),
            FilledButton.icon(
              onPressed: _saving ? null : _save,
              icon: _saving
                  ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                  : const Icon(Icons.check_rounded),
              label: Text(_isEdit ? 'Salvar alterações' : (_isBonus ? 'Salvar bônus' : 'Salvar corrida')),
            ),
          ],
        ),
      ),
    );
  }
}
