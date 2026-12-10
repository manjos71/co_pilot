import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../theme.dart';

/// Data e hora DIGITADAS, sem calendário nem relógio: [dd/mm/aaaa]  [hh] : [mm].
///
/// - Etapa vazia: ao tocar, já abre com [defaultDate] (padrão: hoje) e a hora de agora; é só confirmar ou ajustar.
/// - Tocar num campo seleciona o que está nele: o que for digitado substitui.
/// - Hora com 2 dígitos (ou um dígito de 3 a 9) passa sozinha para os minutos; minutos completos fecham o teclado.
/// - Data digitada sem o ano ("08/12") fica com o ano de [defaultDate].
/// Dentro de um Form, o salvar só passa com data e hora válidas (ou tudo vazio, se [clearable]).
class TypedDateTimeField extends StatefulWidget {
  const TypedDateTimeField({
    super.key,
    required this.label,
    required this.value,
    required this.onChanged,
    this.clearable = true,
    this.defaultDate,
    this.clock = DateTime.now,
  });

  final String label;
  final DateTime? value;

  /// Recebe a data/hora quando fica completa e válida, ou null quando a etapa é limpa.
  final ValueChanged<DateTime?> onChanged;
  final bool clearable;

  /// Dia usado ao abrir uma etapa vazia e ano de uma data digitada sem ano. Padrão: hoje.
  final DateTime? defaultDate;
  final DateTime Function() clock;

  /// "dd/mm/aaaa", "dd/mm/aa" ou "dd/mm" (ano [fallbackYear]) → data; null se não existir (ex.: 31/02).
  static DateTime? parseDate(String s, int fallbackYear) {
    final m = RegExp(r'^(\d{1,2})/(\d{1,2})(?:/(\d{2}|\d{4}))?$').firstMatch(s.trim());
    if (m == null) return null;
    final d = int.parse(m.group(1)!);
    final mo = int.parse(m.group(2)!);
    var y = m.group(3) == null ? fallbackYear : int.parse(m.group(3)!);
    if (y < 100) y += 2000;
    if (y < 2000 || y > 2100) return null;
    final dt = DateTime(y, mo, d);
    if (dt.year != y || dt.month != mo || dt.day != d) return null;
    return dt;
  }

  @override
  State<TypedDateTimeField> createState() => _TypedDateTimeFieldState();
}

/// Só dígitos, com as barras postas sozinhas: "08122026" → "08/12/2026". Apagar uma barra apaga o dígito antes dela.
class DateMaskFormatter extends TextInputFormatter {
  static final _nonDigit = RegExp(r'\D');

  @override
  TextEditingValue formatEditUpdate(TextEditingValue oldValue, TextEditingValue newValue) {
    var digits = newValue.text.replaceAll(_nonDigit, '');
    if (newValue.text.length < oldValue.text.length && digits == oldValue.text.replaceAll(_nonDigit, '')) {
      final cut = newValue.selection.baseOffset.clamp(0, newValue.text.length);
      final before = newValue.text.substring(0, cut).replaceAll(_nonDigit, '').length;
      if (before > 0) digits = digits.substring(0, before - 1) + digits.substring(before);
    }
    if (digits.length > 8) digits = digits.substring(0, 8);
    final b = StringBuffer();
    for (var i = 0; i < digits.length; i++) {
      if (i == 2 || i == 4) b.write('/');
      b.write(digits[i]);
    }
    final text = b.toString();
    return TextEditingValue(text: text, selection: TextSelection.collapsed(offset: text.length));
  }
}

class _TypedDateTimeFieldState extends State<TypedDateTimeField> {
  final _date = TextEditingController();
  final _hour = TextEditingController();
  final _minute = TextEditingController();
  final _dateFocus = FocusNode();
  final _hourFocus = FocusNode();
  final _minuteFocus = FocusNode();
  final _fieldKey = GlobalKey<FormFieldState<void>>();

  /// Último valor enviado ao pai: a reconstrução do pai não apaga o que está sendo digitado.
  DateTime? _emitted;

  @override
  void initState() {
    super.initState();
    _fill(widget.value);
    _emitted = widget.value;
    _dateFocus.addListener(() => _onFocus(_dateFocus, _date));
    _hourFocus.addListener(() => _onFocus(_hourFocus, _hour));
    _minuteFocus.addListener(() => _onFocus(_minuteFocus, _minute));
  }

  @override
  void didUpdateWidget(covariant TypedDateTimeField old) {
    super.didUpdateWidget(old);
    final editing = _dateFocus.hasFocus || _hourFocus.hasFocus || _minuteFocus.hasFocus;
    if (widget.value != _emitted && !editing) {
      _fill(widget.value);
      _emitted = widget.value;
    }
  }

  @override
  void dispose() {
    for (final c in [_date, _hour, _minute]) {
      c.dispose();
    }
    for (final f in [_dateFocus, _hourFocus, _minuteFocus]) {
      f.dispose();
    }
    super.dispose();
  }

  static String _two(int n) => n.toString().padLeft(2, '0');

  void _fill(DateTime? v) {
    _date.text = v == null ? '' : '${_two(v.day)}/${_two(v.month)}/${v.year}';
    _hour.text = v == null ? '' : _two(v.hour);
    _minute.text = v == null ? '' : _two(v.minute);
  }

  bool get _empty => _date.text.isEmpty && _hour.text.isEmpty && _minute.text.isEmpty;

  int get _fallbackYear => (widget.defaultDate ?? widget.value ?? widget.clock()).year;

  void _onFocus(FocusNode f, TextEditingController c) {
    if (f.hasFocus) {
      if (_empty) {
        // Etapa vazia: abre com o dia (hoje) e a hora de agora, prontos para confirmar ou ajustar
        final now = widget.clock();
        final d = widget.defaultDate ?? now;
        _fill(DateTime(d.year, d.month, d.day, now.hour, now.minute));
        _changed();
      }
      _selectAll(c);
    } else if (!identical(c, _date) && c.text.length == 1) {
      c.text = c.text.padLeft(2, '0'); // "7" vira "07" ao sair do campo
      _changed();
    } else if (!widget.clearable && _empty && widget.value != null &&
        !_dateFocus.hasFocus && !_hourFocus.hasFocus && !_minuteFocus.hasFocus) {
      // Etapa que não pode ficar vazia (aceite) apagada: volta o horário que tinha — não trava o salvar
      _fill(widget.value);
      _changed();
    }
  }

  /// Depois do toque (que posiciona o cursor), seleciona tudo: digitar substitui.
  void _selectAll(TextEditingController c) {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) c.selection = TextSelection(baseOffset: 0, extentOffset: c.text.length);
    });
  }

  DateTime? _compose() {
    final d = TypedDateTimeField.parseDate(_date.text, _fallbackYear);
    final h = int.tryParse(_hour.text);
    final m = int.tryParse(_minute.text);
    if (d == null || h == null || m == null || h > 23 || m > 59) return null;
    return DateTime(d.year, d.month, d.day, h, m);
  }

  String? _validate() {
    if (_empty) return widget.clearable ? null : 'Informe a data e a hora';
    if (TypedDateTimeField.parseDate(_date.text, _fallbackYear) == null) return 'Data inválida (dd/mm/aaaa)';
    final h = int.tryParse(_hour.text);
    if (h == null || h > 23) return 'Hora inválida (0 a 23)';
    final m = int.tryParse(_minute.text);
    if (m == null || m > 59) return 'Minutos inválidos (0 a 59)';
    return null;
  }

  void _changed() {
    if (_empty) {
      if (widget.clearable && _emitted != null) {
        _emitted = null;
        widget.onChanged(null);
      }
    } else {
      final v = _compose();
      if (v != null && v != _emitted) {
        _emitted = v;
        widget.onChanged(v);
      }
    }
    final field = _fieldKey.currentState;
    if (field != null && field.hasError) field.validate();
    if (mounted) setState(() {}); // mostra/esconde o "Limpar"
  }

  void _onDateChanged(String s) {
    _changed();
    if (s.length == 10) _hourFocus.requestFocus(); // data completa: vai para a hora
  }

  /// Hora/minuto com um dígito que não pode ter um segundo (hora ≥ 3, minuto ≥ 6) já fica completa.
  void _completeSingle(TextEditingController c, String s, int maxFirst) {
    if (s.length == 1 && int.parse(s) > maxFirst) {
      c.value = TextEditingValue(text: '0$s', selection: const TextSelection.collapsed(offset: 2));
    }
  }

  void _onHourChanged(String s) {
    _completeSingle(_hour, s, 2);
    _changed();
    if (_hour.text.length == 2) _minuteFocus.requestFocus();
  }

  void _onMinuteChanged(String s) {
    _completeSingle(_minute, s, 5);
    _changed();
    if (_minute.text.length == 2) _minuteFocus.unfocus();
  }

  void _clear() {
    for (final f in [_dateFocus, _hourFocus, _minuteFocus]) {
      f.unfocus();
    }
    _fill(null);
    _changed();
  }

  @override
  Widget build(BuildContext context) {
    final dim = Neon.textDim;
    final style = TextStyle(color: Neon.white, fontSize: 17, fontWeight: FontWeight.w700);
    InputDecoration dec(String hint) => InputDecoration(
          hintText: hint,
          hintStyle: TextStyle(color: dim, fontSize: 15, fontWeight: FontWeight.w500),
          isDense: true,
          filled: true,
          fillColor: Neon.surfaceHi,
          contentPadding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
          border: OutlineInputBorder(borderRadius: BorderRadius.circular(10), borderSide: BorderSide.none),
          focusedBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(10),
            borderSide: BorderSide(color: Neon.cyan, width: 1.5),
          ),
        );
    final digits2 = [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(2)];

    return FormField<void>(
      key: _fieldKey,
      validator: (_) => _validate(),
      builder: (state) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          Row(
            children: [
              Icon(Icons.event_rounded, size: 16, color: Neon.cyan),
              const SizedBox(width: 6),
              Expanded(
                child: Text(widget.label,
                    style: TextStyle(color: Neon.white, fontSize: 13.5, fontWeight: FontWeight.w700)),
              ),
              if (widget.clearable && !_empty)
                InkWell(
                  onTap: _clear,
                  borderRadius: BorderRadius.circular(8),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                    child: Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Icon(Icons.close_rounded, size: 16, color: dim),
                        const SizedBox(width: 2),
                        Text('Limpar', style: TextStyle(color: dim, fontSize: 12)),
                      ],
                    ),
                  ),
                )
              else if (_empty)
                Text('toque para preencher', style: TextStyle(color: dim, fontSize: 11.5)),
            ],
          ),
          const SizedBox(height: 6),
          Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _date,
                  focusNode: _dateFocus,
                  keyboardType: TextInputType.number,
                  inputFormatters: [DateMaskFormatter()],
                  textInputAction: TextInputAction.next,
                  onEditingComplete: () => _hourFocus.requestFocus(),
                  onTap: () => _selectAll(_date),
                  onChanged: _onDateChanged,
                  style: style,
                  decoration: dec('dd/mm/aaaa'),
                ),
              ),
              const SizedBox(width: 10),
              SizedBox(
                width: 62,
                child: TextField(
                  controller: _hour,
                  focusNode: _hourFocus,
                  keyboardType: TextInputType.number,
                  inputFormatters: digits2,
                  textAlign: TextAlign.center,
                  textInputAction: TextInputAction.next,
                  onEditingComplete: () => _minuteFocus.requestFocus(),
                  onTap: () => _selectAll(_hour),
                  onChanged: _onHourChanged,
                  style: style,
                  decoration: dec('hh'),
                ),
              ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 4),
                child: Text(':', style: style),
              ),
              SizedBox(
                width: 62,
                child: TextField(
                  controller: _minute,
                  focusNode: _minuteFocus,
                  keyboardType: TextInputType.number,
                  inputFormatters: digits2,
                  textAlign: TextAlign.center,
                  textInputAction: TextInputAction.done,
                  onEditingComplete: () => _minuteFocus.unfocus(),
                  onTap: () => _selectAll(_minute),
                  onChanged: _onMinuteChanged,
                  style: style,
                  decoration: dec('mm'),
                ),
              ),
            ],
          ),
          if (state.hasError)
            Padding(
              padding: const EdgeInsets.only(top: 4, left: 4),
              child: Text(state.errorText!, style: TextStyle(color: Neon.red, fontSize: 12)),
            ),
        ],
      ),
    );
  }
}
