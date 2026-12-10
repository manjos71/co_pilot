import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';

/// v1.5.75: bairro dos Correios gravado no card do histórico.
void main() {
  test('lê o bairro dos Correios do card', () {
    final r = OfferRecord.fromMap(const {
      'source': 'Uber',
      'price': 30.04,
      'pickupAddress': 'Avenida Silvestre Pires de Freitas, Taboão, Guarulhos',
      'pickupBairroCorreios': 'Jardim Paraíso',
      'pickupBairroDiffers': true,
      'dropoffAddress': 'Rua Marli, 316, Bananal, Guarulhos',
      'dropoffBairroCorreios': 'Bananal',
      'dropoffBairroDiffers': false,
    });
    expect(r.pickupBairroCorreios, 'Jardim Paraíso');
    expect(r.pickupBairroDiffers, isTrue);
    expect(r.dropoffBairroCorreios, 'Bananal');
    expect(r.dropoffBairroDiffers, isFalse);
  });

  test('card antigo, sem o campo', () {
    final r = OfferRecord.fromMap(const {'source': '99', 'price': 10.0, 'pickupBairroCorreios': ''});
    expect(r.pickupBairroCorreios, isNull);
    expect(r.dropoffBairroCorreios, isNull);
    expect(r.pickupBairroDiffers, isFalse);
  });
}
