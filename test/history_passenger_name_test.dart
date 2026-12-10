import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/home_screen.dart';

/// v1.5.68: nome do passageiro antes da nota no card do Histórico (para achar o card).
void main() {
  Map<String, dynamic> card({String? name, double? rating = 4.96, int? trips = 112}) => {
        'time': DateTime(2026, 12, 9, 12, 42).millisecondsSinceEpoch,
        'source': 'inDrive',
        'price': 19.0,
        'pickupKm': 1.2,
        'tripKm': 2.3,
        'pickupMin': 4,
        'tripMin': 9,
        'rating': rating,
        'accepted': true,
        'passengerName': name,
        'passengerTrips': trips,
      };

  test('nome curto, sem espaços sobrando; vazio some', () {
    expect(passengerShort('  Karen  '), 'Karen');
    expect(passengerShort('Maria   da Silva'), 'Maria da Silva');
    expect(passengerShort('Maria Aparecida dos Santos'), 'Maria Aparecida d…');
    expect(passengerShort(''), isNull);
    expect(passengerShort(null), isNull);
    expect(OfferRecord.fromMap(card(name: ' Karen ')).passengerName, 'Karen');
    expect(OfferRecord.fromMap(card(name: '  ')).passengerName, isNull);
  });

  Future<void> pump(WidgetTester tester, Map<String, dynamic> m) async {
    Native.showPassengerTrips.value = true;
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: OfferTile(offer: OfferRecord.fromMap(m)))));
  }

  testWidgets('card com nome: "Passageiro: Karen ★ 5.0 · 112 corridas"', (tester) async {
    await pump(tester, card(name: 'Karen'));
    expect(find.text('Passageiro '), findsOneWidget);
    expect(find.text('Karen'), findsOneWidget);
    expect(find.text('★ 5.0'), findsOneWidget);
    expect(find.text('· 112 corridas'), findsOneWidget);
    expect(find.text('Nota '), findsNothing);
  });

  testWidgets('card sem nome continua "Nota: ★ …"', (tester) async {
    await pump(tester, card());
    expect(find.text('Nota '), findsOneWidget);
    expect(find.text('Passageiro '), findsNothing);
  });

  testWidgets('só o nome (sem nota nem corridas) já mostra o selo', (tester) async {
    await pump(tester, card(name: 'Kel', rating: null, trips: null));
    expect(find.text('Passageiro '), findsOneWidget);
    expect(find.text('Kel'), findsOneWidget);
    expect(find.text('★ —'), findsOneWidget);
  });
}
