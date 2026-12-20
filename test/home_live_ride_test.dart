import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/screens/home_screen.dart';

/// Início (18/12): a corrida em andamento cobre o card "Hoje" sozinha; o toque longo alterna os dois.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  List<dynamic> history = [];

  setUp(() {
    const channel = MethodChannel('ai.gcodeflow/native');
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async {
      switch (call.method) {
        case 'isAccessibilityEnabled':
          return true;
        case 'getSettings':
          return <String, dynamic>{};
        case 'getHistory':
          return history;
        case 'navEtaAccess':
          return true;
        default:
          return null;
      }
    });
  });

  Future<void> pump(WidgetTester tester) async {
    tester.view.physicalSize = const Size(640, 1280);
    tester.view.devicePixelRatio = 2.0; // 320 dp
    addTearDown(() {
      tester.view.resetPhysicalSize();
      tester.view.resetDevicePixelRatio();
    });
    await tester.pumpWidget(const MaterialApp(home: Scaffold(body: HomeScreen(active: true))));
    await tester.pumpAndSettle();
  }

  testWidgets('corrida aceita cobre o Hoje; toque longo alterna e volta', (tester) async {
    final accepted = DateTime.now().subtract(const Duration(minutes: 5)).millisecondsSinceEpoch;
    history = [
      {
        'time': accepted,
        'acceptedAt': accepted,
        'accepted': true,
        'source': 'Uber',
        'price': 30.0,
        'pickupMin': 8,
        'tripMin': 22,
        'totalMin': 30,
        'perHour': 60.0,
        'passengerName': 'Ana',
      },
    ];
    await pump(tester);
    expect(find.text('Corrida em andamento'), findsOneWidget);
    expect(find.text('A caminho'), findsOneWidget);
    expect(find.text('Hoje'), findsNothing);

    await tester.longPress(find.text('Corrida em andamento'));
    await tester.pumpAndSettle();
    expect(find.text('Hoje'), findsOneWidget);
    expect(find.textContaining('corrida em andamento: toque longo'), findsOneWidget);
    expect(find.text('Corrida em andamento'), findsNothing);

    await tester.longPress(find.text('Hoje'));
    await tester.pumpAndSettle();
    expect(find.text('Corrida em andamento'), findsOneWidget);
    expect(find.text('Toque longo: card Hoje'), findsNothing); // a dica some depois do primeiro uso
    expect(tester.takeException(), isNull);
  });

  testWidgets('sem corrida em andamento: o Hoje de sempre', (tester) async {
    history = [];
    await pump(tester);
    expect(find.text('Hoje'), findsOneWidget);
    expect(find.text('Corrida em andamento'), findsNothing);
    expect(tester.takeException(), isNull);
  });
}
