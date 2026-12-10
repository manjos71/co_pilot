import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/settings_screen.dart';

void main() {
  final now = DateTime(2026, 12, 10, 15, 0);
  int ms(DateTime d) => d.millisecondsSinceEpoch;

  test('sem nenhum envio ainda', () {
    expect(syncStatusText(const {}, now), 'Aguardando o primeiro contato com o outro aparelho');
  });

  test('em dia: mostra com quem, por onde e a hora', () {
    final st = {
      'pushAt': ms(DateTime(2026, 12, 10, 14, 32)),
      'localAt': ms(DateTime(2026, 12, 10, 14, 31)),
      'device': 'SM-T505',
      'via': 'Bluetooth'
    };
    expect(syncPending(st), isFalse);
    expect(syncStatusText(st, now), 'Em dia com o SM-T505 (Bluetooth) • último envio às 14:32');
  });

  test('mudança daqui ainda não confirmada pelo outro aparelho', () {
    final st = {'pushAt': ms(DateTime(2026, 12, 9, 22, 5)), 'localAt': ms(DateTime(2026, 12, 10, 14, 40))};
    expect(syncPending(st), isTrue);
    expect(syncStatusText(st, now), 'Mudanças daqui aguardando o outro aparelho • último envio em 09/12 às 22:05');
  });
}
