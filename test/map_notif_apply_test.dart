import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/settings_screen.dart';

/// v1.5.68: notificações com mapa ligadas/desligadas neste aparelho ou nos dois.
void main() {
  final base = AppSettings.fromMap(const {});

  test('padrão: ligadas nos dois aparelhos', () {
    expect(base.mapNotifTablet, isTrue);
    expect(base.mapNotifPhone, isTrue);
    expect(base.mapNotifBoth, isTrue);
  });

  test('desligar só neste aparelho (celular) não mexe no tablet', () {
    final s = mapNotifApply(base, tablet: false, on: false, both: false);
    expect(s.mapNotifPhone, isFalse);
    expect(s.mapNotifTablet, isTrue);
    expect(s.mapNotifBoth, isFalse);
  });

  test('desligar nos dois aparelhos (no tablet) desliga os dois', () {
    final s = mapNotifApply(base, tablet: true, on: false, both: true);
    expect(s.mapNotifTablet, isFalse);
    expect(s.mapNotifPhone, isFalse);
  });

  test('escolher "nos dois" iguala o outro aparelho a este', () {
    final soCelular = mapNotifApply(base, tablet: false, on: false, both: false);
    final s = mapNotifApply(soCelular, tablet: true, on: soCelular.mapNotifTablet, both: true);
    expect(s.mapNotifTablet, isTrue);
    expect(s.mapNotifPhone, isTrue);
    expect(s.mapNotifBoth, isTrue);
  });

  test('salva e volta pelo mapa do canal', () {
    final s = AppSettings.fromMap(mapNotifApply(base, tablet: true, on: false, both: false).toMap());
    expect(s.mapNotifTablet, isFalse);
    expect(s.mapNotifPhone, isTrue);
    expect(s.mapNotifBoth, isFalse);
  });

  group('nº de corridas nas notificações (v1.5.71)', () {
    test('padrão: mostra nos dois aparelhos', () {
      expect(base.notifTripsTablet, isTrue);
      expect(base.notifTripsPhone, isTrue);
      expect(base.notifTripsBoth, isTrue);
    });

    test('desligar só no tablet mantém o celular', () {
      final s = notifTripsApply(base, tablet: true, on: false, both: false);
      expect(s.notifTripsTablet, isFalse);
      expect(s.notifTripsPhone, isTrue);
      expect(s.notifTripsBoth, isFalse);
      // não mexe nas notificações com mapa
      expect(s.mapNotifTablet, isTrue);
    });

    test('desligar nos dois a partir do celular', () {
      final s = notifTripsApply(base, tablet: false, on: false, both: true);
      expect(s.notifTripsTablet, isFalse);
      expect(s.notifTripsPhone, isFalse);
    });

    test('ida e volta pelo mapa do canal', () {
      final s = AppSettings.fromMap(notifTripsApply(base, tablet: false, on: false, both: false).toMap());
      expect(s.notifTripsPhone, isFalse);
      expect(s.notifTripsTablet, isTrue);
      expect(s.notifTripsBoth, isFalse);
    });
  });
}
