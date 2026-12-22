import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/services/live_ride.dart';
import 'package:gcodeflow/services/day_report.dart';
import 'package:gcodeflow/theme.dart';
import 'package:gcodeflow/widgets/live_ride_card.dart';

/// Corrida em andamento no Início (18/12): R\$/h ao vivo contra o previsto, com a hora de chegada do Waze.
void main() {
  DateTime t(int h, int m, [int s = 0]) => DateTime(2026, 12, 18, h, m, s);
  int ms(DateTime d) => d.millisecondsSinceEpoch;

  /// Uber aceita às 15:10: embarque 12 min + viagem 38 min = 50 min, R\$ 65,60/h previstos.
  OfferRecord uber({DateTime? started, DateTime? ended, Map<String, Object?> extra = const {}}) => OfferRecord.fromMap({
        'time': ms(t(15, 10)),
        'acceptedAt': ms(t(15, 10)),
        'accepted': true,
        'source': 'Uber',
        'price': 54.67,
        'pickupMin': 12,
        'tripMin': 38,
        'totalMin': 50,
        'tripKm': 19,
        'perHour': 65.60,
        'passengerName': 'Gabriela',
        'dropoffAddress': 'Estrada do Elenco, 801 - Taboão, Guarulhos - SP',
        if (started != null) 'tripStartedAt': ms(started),
        if (ended != null) 'tripEndedAt': ms(ended),
        ...extra,
      });

  NavEtaInfo waze(DateTime eta, DateTime readAt) => NavEtaInfo(etaAt: ms(eta), at: ms(readAt));

  group('conta', () {
    test('a caminho no tempo: R\$/h é o previsto', () {
      final l = LiveRide.from([uber()], now: t(15, 16))!;
      expect(l.phase, LivePhase.toPickup);
      expect(l.projectedMin, closeTo(50, 0.01));
      expect(l.pace, LivePace.onTime);
      expect(l.livePerHour, closeTo(65.60, 0.01));
    });

    test('embarque passou do previsto: atrasa e o R\$/h cai minuto a minuto', () {
      final l = LiveRide.from([uber()], now: t(15, 30))!; // 20 min a caminho (previstos 12)
      expect(l.projectedMin, closeTo(58, 0.01));
      expect(l.pace, LivePace.late);
      expect(l.aheadMin, closeTo(-8, 0.01));
      expect(l.livePerHour, closeTo(65.60 * 50 / 58, 0.01));
    });

    test('chegou antes ao embarque: adiantado e o R\$/h sobe', () {
      final l = LiveRide.from([uber(started: t(15, 18))], now: t(15, 30))!; // embarque em 8 min (previstos 12)
      expect(l.phase, LivePhase.onTrip);
      expect(l.projectedMin, closeTo(46, 0.01));
      expect(l.pace, LivePace.ahead);
      expect(l.livePerHour! > 65.60, isTrue);
      expect(l.phaseElapsedMin, closeTo(12, 0.01));
    });

    test('Waze diz que chega antes: adiantado durante a viagem', () {
      final l = LiveRide.from([uber(started: t(15, 18))], now: t(15, 30), nav: waze(t(15, 50), t(15, 29, 50)))!;
      expect(l.nav, isNotNull);
      expect(l.remainingMin, closeTo(20, 0.01));
      expect(l.projectedMin, closeTo(40, 0.01));
      expect(l.livePerHour, closeTo(65.60 * 50 / 40, 0.01));
      expect(l.endAt, t(15, 50));
    });

    test('Waze diz que chega depois: atrasado antes de passar do previsto', () {
      final l = LiveRide.from([uber(started: t(15, 22))], now: t(15, 30), nav: waze(t(16, 15), t(15, 30)))!;
      expect(l.pace, LivePace.late);
      expect(l.livePerHour! < 65.60, isTrue);
    });

    test('Waze desatualizado ou ainda no "chegou" do embarque: vale a previsão', () {
      final antigo = LiveRide.from([uber(started: t(15, 18))], now: t(15, 30), nav: waze(t(15, 50), t(15, 26)))!;
      expect(antigo.nav, isNull);
      expect(antigo.remainingMin, closeTo(26, 0.01));
      // 30 s depois do início, o Waze ainda mostra a chegada ao embarque (agora): viagem curta demais
      final chegou = LiveRide.from([uber(started: t(15, 18))], now: t(15, 18, 30), nav: waze(t(15, 18, 30), t(15, 18, 30)))!;
      expect(chegou.nav, isNull);
    });

    test('concluída, cancelada, lance que não veio ou fim perdido: volta ao Hoje', () {
      expect(LiveRide.from([uber(started: t(15, 18), ended: t(15, 56))], now: t(15, 57)), isNull);
      expect(LiveRide.from([uber(extra: {'canceledAt': ms(t(15, 14))})], now: t(15, 15)), isNull);
      expect(LiveRide.from([uber(extra: {'bidNotTakenAt': ms(t(15, 20))})], now: t(15, 21)), isNull);
      // Iniciada às 15:18 com 38 min previstos: depois de 1h46 (2×38 + 30) é fim que a leitura perdeu
      expect(LiveRide.from([uber(started: t(15, 18))], now: t(17, 10)), isNull);
      // Aceita sem início há mais de 1 h (embarque de 12 min): também
      expect(LiveRide.from([uber()], now: t(16, 20)), isNull);
    });

    test('encadeada: mostra a que está em viagem e, no fim dela, a seguinte a partir do fim', () {
      final a = OfferRecord.fromMap({
        'time': ms(t(15, 0)), 'acceptedAt': ms(t(15, 0)), 'accepted': true, 'source': '99', 'price': 20.0,
        'pickupMin': 5, 'tripMin': 30, 'totalMin': 35, 'perHour': 34.3, 'tripStartedAt': ms(t(15, 5)),
      });
      final b = OfferRecord.fromMap({
        'time': ms(t(15, 20)), 'acceptedAt': ms(t(15, 20)), 'accepted': true, 'source': 'Uber', 'price': 15.0,
        'pickupMin': 6, 'tripMin': 14, 'totalMin': 20, 'perHour': 45.0,
      });
      final emViagem = LiveRide.from([a, b], now: t(15, 25))!;
      expect(emViagem.ride.source, '99');
      expect(emViagem.chained, 1);

      final aFim = OfferRecord.fromMap({
        'time': ms(t(15, 0)), 'acceptedAt': ms(t(15, 0)), 'accepted': true, 'source': '99', 'price': 20.0,
        'pickupMin': 5, 'tripMin': 30, 'totalMin': 35, 'perHour': 34.3, 'tripStartedAt': ms(t(15, 5)),
        'tripEndedAt': ms(t(15, 35)),
      });
      final seguinte = LiveRide.from([aFim, b], now: t(15, 38))!;
      expect(seguinte.ride.source, 'Uber');
      expect(seguinte.chained, 0);
      expect(seguinte.travelStart, t(15, 35)); // o deslocamento começa no fim da anterior
      expect(seguinte.elapsedMin, closeTo(3, 0.01));
      expect(seguinte.pace, LivePace.onTime);
    });

    test('card recuperado sem previsão: R\$/h pelo tempo real até agora', () {
      final r = OfferRecord.fromMap({
        'time': ms(t(15, 18)), 'acceptedAt': ms(t(15, 18)), 'accepted': true, 'source': 'Uber', 'price': 41.55,
        'tripStartedAt': ms(t(15, 18)), 'offerUnread': true,
      });
      final l = LiveRide.from([r], now: t(15, 38))!;
      expect(l.pace, LivePace.unknown);
      expect(l.livePerHour, closeTo(41.55 * 3, 0.01)); // R$ 41,55 em 20 min
    });
  });

  group('card', () {
    Future<void> pump(WidgetTester tester, LiveRide l, {bool navAccess = true}) async {
      tester.view.physicalSize = const Size(640, 1280);
      tester.view.devicePixelRatio = 2.0; // 320 dp
      addTearDown(() {
        tester.view.resetPhysicalSize();
        tester.view.resetDevicePixelRatio();
      });
      await tester.pumpWidget(MaterialApp(
        home: Scaffold(
          body: ListView(padding: const EdgeInsets.all(16), children: [
            LiveRideCard(live: l, showHint: true, navAccess: navAccess, onEnableNav: () {}),
          ]),
        ),
      ));
      await tester.pump();
    }

    for (final theme in [AppTheme.escuro, AppTheme.claro]) {
      testWidgets('320 px no tema ${theme.name}: adiantado pelo Waze, sem estouro', (tester) async {
        Neon.apply(theme);
        addTearDown(() => Neon.apply(AppTheme.escuro));
        final l = LiveRide.from([uber(started: t(15, 18))], now: t(15, 30), nav: waze(t(15, 50), t(15, 30)))!;
        await pump(tester, l);
        expect(find.text('Corrida em andamento'), findsOneWidget);
        expect(find.text('Em viagem'), findsOneWidget);
        expect(find.text('▲ 10 min adiantado'), findsOneWidget);
        expect(find.textContaining('R\$ 82,00/h'), findsOneWidget);
        // Valor da corrida em destaque, ao lado do R\$/h
        expect(find.text(DayReport.brl(l.ride.netPrice)), findsOneWidget);
        expect(find.text('fim ~15:50 · Waze'), findsOneWidget);
        expect(find.text('Toque longo: card Hoje'), findsOneWidget);
        expect(tester.takeException(), isNull);
      });
    }

    testWidgets('card ainda sem valor: avisa, sem R\$ 0,00', (tester) async {
      final l = LiveRide.from([uber(started: t(15, 18), extra: {'price': 0.0})], now: t(15, 30))!;
      await pump(tester, l);
      expect(find.textContaining('valor ainda não lido'), findsOneWidget);
      expect(find.textContaining('R\$ 0,00'), findsNothing);
      expect(tester.takeException(), isNull);
    });

    testWidgets('sem acesso às notificações: oferece liberar (alvo de 48 px)', (tester) async {
      final l = LiveRide.from([uber()], now: t(15, 30))!;
      await pump(tester, l, navAccess: false);
      expect(find.text('A caminho'), findsOneWidget);
      expect(find.textContaining('atrasado'), findsOneWidget);
      final btn = find.ancestor(of: find.text('Ler a hora de chegada do Waze'), matching: find.byType(TextButton));
      expect(tester.getSize(btn).height, greaterThanOrEqualTo(48));
      expect(tester.takeException(), isNull);
    });
  });
}
