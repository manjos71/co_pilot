import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/history_screen.dart';

/// Atalho "Ofertas antes de hoje" da exclusão em lote (09/12).
void main() {
  final today = DateTime(2026, 12, 9).millisecondsSinceEpoch;
  final yesterday = DateTime(2026, 12, 8, 18, 30).millisecondsSinceEpoch;

  OfferRecord card(int time, {bool accepted = false, bool manual = false, String? entryType, double price = 9.5}) =>
      OfferRecord.fromMap({
        'time': time,
        'source': 'Uber',
        'price': price,
        'accepted': accepted,
        'manual': manual,
        if (entryType != null) 'entryType': entryType,
      });

  test('marca só as ofertas não aceitas de antes de hoje', () {
    final all = [
      card(today + 3600000), // oferta de hoje: fica
      card(yesterday), // oferta de ontem: entra
      card(yesterday - 1, price: 2.5), // ruído abaixo de R$ 4 que a lista esconde: entra também
      card(yesterday - 2, accepted: true), // corrida aceita: fica
      card(yesterday - 3, manual: true), // card manual: fica
      card(yesterday - 4, entryType: 'bonus', manual: true), // bônus: fica
    ];
    final picked = offersBefore(all, today).map((o) => o.time).toList();
    expect(picked, [yesterday, yesterday - 1]);
  });

  test('"Tudo antes de hoje" leva também corridas aceitas, manuais e bônus', () {
    final all = [
      card(today + 3600000), // de hoje: fica
      card(yesterday),
      card(yesterday - 2, accepted: true),
      card(yesterday - 3, manual: true),
      card(yesterday - 4, entryType: 'bonus', manual: true),
    ];
    expect(allBefore(all, today).map((o) => o.time).toList(),
        [yesterday, yesterday - 2, yesterday - 3, yesterday - 4]);
  });

  test('meia-noite em ponto já é hoje', () {
    expect(offersBefore([card(today)], today), isEmpty);
    expect(offersBefore([card(today - 1)], today).length, 1);
  });
}
