import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/history_filters.dart';

void main() {
  final today = DateTime(2026, 12, 15);
  int at(int d, int h) => DateTime(2026, 12, d, h).millisecondsSinceEpoch;

  test('um dia: da meia-noite até a meia-noite seguinte', () {
    final f = HistoryDateFilter.day(today);
    expect(f.contains(at(15, 0)), isTrue);
    expect(f.contains(at(15, 23)), isTrue);
    expect(f.contains(at(14, 23)), isFalse);
    expect(f.contains(at(16, 0)), isFalse);
    expect(f.label(today), 'Hoje');
    expect(HistoryDateFilter.day(DateTime(2026, 12, 14)).label(today), 'Ontem');
    expect(HistoryDateFilter.day(DateTime(2026, 12, 9)).label(today), '09/12');
  });

  test('7 dias terminam hoje', () {
    final f = HistoryDateFilter.week(today);
    expect(f.contains(at(9, 6)), isTrue);
    expect(f.contains(at(8, 23)), isFalse);
    expect(f.label(today), '7 dias');
  });

  testWidgets('atalhos, setas e calendário na própria gaveta, sem overflow em 320 dp', (tester) async {
    tester.view.physicalSize = const Size(320, 640);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    HistoryDateFilter? value;
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: SingleChildScrollView(
          child: StatefulBuilder(
            builder: (_, set) => DateFilterBlock(
              value: value,
              today: today,
              onChanged: (v) => set(() => value = v),
            ),
          ),
        ),
      ),
    ));
    await tester.tap(find.text('Ontem'));
    await tester.pumpAndSettle();
    expect(value, HistoryDateFilter.day(DateTime(2026, 12, 14)));
    await tester.tap(find.byTooltip('Dia anterior'));
    await tester.pumpAndSettle();
    expect(value, HistoryDateFilter.day(DateTime(2026, 12, 13)));
    expect(find.text('13/12'), findsOneWidget); // o atalho "Outro dia" mostra a data escolhida
    await tester.tap(find.text('13/12'));
    await tester.pumpAndSettle();
    expect(find.byType(CalendarDatePicker), findsOneWidget);
    await tester.tap(find.text('10'));
    await tester.pumpAndSettle();
    expect(value, HistoryDateFilter.day(DateTime(2026, 12, 10)));
    await tester.tap(find.text('Todas'));
    await tester.pumpAndSettle();
    expect(value, isNull);
    expect(tester.takeException(), isNull);
  });
}
