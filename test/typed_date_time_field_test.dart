import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/widgets/typed_date_time_field.dart';

/// Data e hora digitadas no card do histórico (09/12): sem calendário nem relógio.
void main() {
  final now = DateTime(2026, 12, 9, 9, 41);
  DateTime clock() => now;

  Finder fields() => find.byType(TextField);
  Finder dateField() => fields().at(0);
  Finder hourField() => fields().at(1);
  Finder minuteField() => fields().at(2);
  TextEditingController ctl(WidgetTester t, Finder f) => t.widget<TextField>(f).controller!;

  Future<List<DateTime?>> pumpField(
    WidgetTester tester, {
    DateTime? value,
    bool clearable = true,
    DateTime? defaultDate,
    GlobalKey<FormState>? formKey,
  }) async {
    final emitted = <DateTime?>[];
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: Form(
          key: formKey,
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: TypedDateTimeField(
              label: 'Fim',
              value: value,
              clearable: clearable,
              defaultDate: defaultDate,
              clock: clock,
              onChanged: emitted.add,
            ),
          ),
        ),
      ),
    ));
    return emitted;
  }

  testWidgets('etapa vazia abre com o dia de hoje e a hora de agora', (tester) async {
    final emitted = await pumpField(tester);
    expect(find.text('toque para preencher'), findsOneWidget);

    await tester.tap(dateField());
    await tester.pump();
    expect(ctl(tester, dateField()).text, '09/12/2026');
    expect(ctl(tester, hourField()).text, '09');
    expect(ctl(tester, minuteField()).text, '41');
    expect(emitted.last, DateTime(2026, 12, 9, 9, 41));
    expect(find.text('Limpar'), findsOneWidget);
  });

  testWidgets('tocar na hora seleciona tudo: digitar substitui e passa para os minutos', (tester) async {
    final emitted = await pumpField(tester, value: DateTime(2026, 12, 9, 6, 49));

    await tester.tap(hourField());
    await tester.pump();
    final sel = ctl(tester, hourField()).selection;
    expect([sel.start, sel.end], [0, 2]);

    await tester.enterText(hourField(), '7'); // um dígito de 3 a 9 já completa a hora
    await tester.pump();
    expect(ctl(tester, hourField()).text, '07');
    expect(tester.widget<TextField>(minuteField()).focusNode!.hasFocus, isTrue);

    await tester.enterText(minuteField(), '01');
    await tester.pump();
    expect(emitted.last, DateTime(2026, 12, 9, 7, 1));
    expect(tester.widget<TextField>(minuteField()).focusNode!.hasFocus, isFalse); // minutos completos fecham o teclado
  });

  testWidgets('data digitada sem o ano fica com o ano do card; as barras entram sozinhas', (tester) async {
    final emitted = await pumpField(tester, value: DateTime(2026, 12, 9, 6, 49), defaultDate: DateTime(2026, 12, 9));
    await tester.enterText(dateField(), '0812');
    await tester.pump();
    expect(ctl(tester, dateField()).text, '08/12');
    expect(emitted.last, DateTime(2026, 12, 8, 6, 49));
  });

  testWidgets('hora inválida segura o salvar com aviso', (tester) async {
    final formKey = GlobalKey<FormState>();
    final emitted = await pumpField(tester, value: DateTime(2026, 12, 9, 6, 49), formKey: formKey);
    await tester.enterText(hourField(), '25');
    await tester.pump();
    expect(emitted, isEmpty); // 25 h não vira valor
    expect(formKey.currentState!.validate(), isFalse);
    await tester.pump();
    expect(find.text('Hora inválida (0 a 23)'), findsOneWidget);

    await tester.enterText(hourField(), '15');
    await tester.pump();
    expect(find.text('Hora inválida (0 a 23)'), findsNothing); // corrigiu: o aviso some
    expect(emitted.last, DateTime(2026, 12, 9, 15, 49));
  });

  testWidgets('Limpar apaga a etapa; aceite não pode ficar vazio', (tester) async {
    final emitted = await pumpField(tester, value: DateTime(2026, 12, 9, 6, 49));
    await tester.tap(find.text('Limpar'));
    await tester.pump();
    expect(emitted.last, isNull);
    expect(ctl(tester, dateField()).text, isEmpty);

    final formKey = GlobalKey<FormState>();
    final accept = await pumpField(tester, value: DateTime(2026, 12, 9, 6, 49), clearable: false, formKey: formKey);
    expect(find.text('Limpar'), findsNothing);
    await tester.enterText(dateField(), '');
    await tester.enterText(hourField(), '');
    await tester.enterText(minuteField(), '');
    await tester.pump();
    expect(accept.contains(null), isFalse);
    expect(formKey.currentState!.validate(), isFalse);
  });

  test('datas digitadas', () {
    expect(TypedDateTimeField.parseDate('08/12/2026', 2025), DateTime(2026, 12, 8));
    expect(TypedDateTimeField.parseDate('08/12', 2026), DateTime(2026, 12, 8));
    expect(TypedDateTimeField.parseDate('8/1/27', 2026), DateTime(2027, 1, 8));
    expect(TypedDateTimeField.parseDate('31/02/2026', 2026), isNull);
    expect(TypedDateTimeField.parseDate('08/12/202', 2026), isNull);
    expect(TypedDateTimeField.parseDate('', 2026), isNull);
  });

  test('máscara da data', () {
    final f = DateMaskFormatter();
    TextEditingValue v(String s, [int? cursor]) =>
        TextEditingValue(text: s, selection: TextSelection.collapsed(offset: cursor ?? s.length));
    expect(f.formatEditUpdate(v(''), v('08122026')).text, '08/12/2026');
    expect(f.formatEditUpdate(v(''), v('081220269')).text, '08/12/2026'); // no máximo 8 dígitos
    expect(f.formatEditUpdate(v('08/1'), v('08/12')).text, '08/12');
    // Apagar a barra apaga o dígito antes dela (senão a barra voltava e o apagar não andava)
    expect(f.formatEditUpdate(v('08/12', 3), v('0812', 2)).text, '01/2');
  });
}
