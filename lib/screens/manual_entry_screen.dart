import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';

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
  final _pickupKm = TextEditingController();
  final _pickupMin = TextEditingController();
  final _tripKm = TextEditingController();
  final _tripMin = TextEditingController();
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
  /// Só a 99 paga taxa de deslocamento no cancelamento; preenchida, a corrida fica cancelada.
  bool get _hasCancelFee => !_isBonus && _source == '99';

  bool get _isBonus => widget.type == ManualEntryType.bonus;
  bool get _isEdit => widget.editing != null;

  @override
  void initState() {
    super.initState();
    final e = widget.editing;
    if (e == null) return;
    String n(num v) => v == 0 ? '' : (v % 1 == 0 ? v.toInt().toString() : v.toString().replaceAll('.', ','));
    _source = e.source;
    _price.text = n(e.price);
    _pickupKm.text = n(e.pickupKm);
    _pickupMin.text = n(e.pickupMin);
    _tripKm.text = n(e.tripKm);
    _tripMin.text = n(e.tripMin);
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
  }

  @override
  void dispose() {
    for (final c in [_price, _pickupKm, _pickupMin, _tripKm, _tripMin, _rating, _pickupAddress, _dropoffAddress, _note, _feePct, _tip, _toll, _cancelFee]) {
      c.dispose();
    }
    super.dispose();
  }

  static double? _num(String s) => double.tryParse(s.trim().replaceAll('R\$', '').replaceAll(' ', '').replaceAll(',', '.'));

  static String _fmt(DateTime d) {
    String two(int v) => v.toString().padLeft(2, '0');
    return '${two(d.day)}/${two(d.month)}/${two(d.year % 100)} ${two(d.hour)}:${two(d.minute)}';
  }

  Future<DateTime?> _pickDateTime(DateTime initial) async {
    final date = await showDatePicker(
      context: context,
      initialDate: initial,
      firstDate: DateTime.now().subtract(const Duration(days: 365)),
      lastDate: DateTime.now().add(const Duration(days: 60)),
    );
    if (date == null || !mounted) return null;
    final time = await showTimePicker(context: context, initialTime: TimeOfDay.fromDateTime(initial));
    if (time == null) return null;
    return DateTime(date.year, date.month, date.day, time.hour, time.minute);
  }

  Future<void> _save() async {
    if (!_formKey.currentState!.validate()) return;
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
        'pickupKm': _num(_pickupKm.text) ?? 0.0,
        'pickupMin': (_num(_pickupMin.text) ?? 0).round(),
        'tripKm': _num(_tripKm.text) ?? 0.0,
        'tripMin': (_num(_tripMin.text) ?? 0).round(),
        if (_num(_rating.text) != null) 'rating': _num(_rating.text),
        'pickupAddress': _pickupAddress.text.trim(),
        'dropoffAddress': _dropoffAddress.text.trim(),
        'acceptedAt': _acceptedAt.millisecondsSinceEpoch,
        'tip': _num(_tip.text) ?? 0.0,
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
        };
        if (!_isBonus) {
          upd.addAll({
            'pickupKm': _num(_pickupKm.text) ?? 0.0,
            'pickupMin': (_num(_pickupMin.text) ?? 0).round(),
            'tripKm': _num(_tripKm.text) ?? 0.0,
            'tripMin': (_num(_tripMin.text) ?? 0).round(),
            'rating': _num(_rating.text),
            'pickupAddress': _pickupAddress.text.trim(),
            'dropoffAddress': _dropoffAddress.text.trim(),
            // inDrive: taxa do card (vazio = padrão das Configurações)
            if (_source == 'inDrive') 'feePct': _num(_feePct.text),
            'tip': _num(_tip.text) ?? 0.0,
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

  InputDecoration _dec(String label, {String? hint, String? suffix}) => InputDecoration(
        labelText: label,
        hintText: hint,
        suffixText: suffix,
        isDense: true,
        filled: true,
        fillColor: Neon.surfaceHi,
        labelStyle: TextStyle(color: Neon.textDim, fontSize: 13),
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(10), borderSide: BorderSide.none),
      );

  Widget _numField(TextEditingController c, String label, {String? suffix, bool required = false, bool integer = false}) {
    return TextFormField(
      controller: c,
      keyboardType: TextInputType.numberWithOptions(decimal: !integer),
      style: TextStyle(color: Neon.white),
      decoration: _dec(label, suffix: suffix),
      validator: (v) {
        if ((v == null || v.trim().isEmpty)) return required ? 'Obrigatório' : null;
        final n = _num(v);
        if (n == null || n < 0) return 'Valor inválido';
        return null;
      },
    );
  }

  Widget _dateTile(String label, DateTime? value, ValueChanged<DateTime?> onChanged, {bool clearable = true}) {
    return InkWell(
      borderRadius: BorderRadius.circular(10),
      onTap: () async {
        final picked = await _pickDateTime(value ?? _acceptedAt);
        if (picked != null) setState(() => onChanged(picked));
      },
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
        decoration: BoxDecoration(color: Neon.surfaceHi, borderRadius: BorderRadius.circular(10)),
        child: Row(
          children: [
            Icon(Icons.event_rounded, size: 18, color: Neon.cyan),
            const SizedBox(width: 8),
            Expanded(
              child: Text(
                '$label: ${value != null ? _fmt(value) : '—'}',
                style: TextStyle(color: value != null ? Neon.white : Neon.textDim, fontSize: 13.5),
              ),
            ),
            if (clearable && value != null)
              GestureDetector(
                onTap: () => setState(() => onChanged(null)),
                child: Icon(Icons.close_rounded, size: 18, color: Neon.textDim),
              ),
          ],
        ),
      ),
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
            _numField(_price, _isBonus ? 'Valor do bônus (R\$)' : 'Valor da corrida (R\$)', required: true),
            const SizedBox(height: 10),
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
                    'Só se você cancelou e a 99 pagou o deslocamento (cancelamento julgado justo): a corrida fica como '
                    'CANCELADA e o valor conta nos ganhos do dia. Deixe o valor da corrida em 0.',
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
                validator: (v) => (v == null || v.trim().isEmpty) ? 'Descreva o bônus' : null,
              ),
            ] else ...[
              _section('TRECHOS'),
              Row(children: [
                Expanded(child: _numField(_pickupKm, 'Embarque', suffix: 'km')),
                const SizedBox(width: 8),
                Expanded(child: _numField(_pickupMin, 'Embarque', suffix: 'min', integer: true)),
              ]),
              const SizedBox(height: 10),
              Row(children: [
                Expanded(child: _numField(_tripKm, 'Viagem', suffix: 'km', required: true)),
                const SizedBox(width: 8),
                Expanded(child: _numField(_tripMin, 'Viagem', suffix: 'min', required: true, integer: true)),
              ]),
              const SizedBox(height: 10),
              _numField(_rating, 'Nota do passageiro (opcional)', suffix: '★'),
              _section('ENDEREÇOS'),
              TextFormField(controller: _pickupAddress, style: TextStyle(color: Neon.white), decoration: _dec('Embarque')),
              const SizedBox(height: 10),
              TextFormField(controller: _dropoffAddress, style: TextStyle(color: Neon.white), decoration: _dec('Destino')),
              _section('CICLO DA CORRIDA'),
              _dateTile('Início', _startedAt, (d) => _startedAt = d),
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
