import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/bridge.dart';
import 'package:gcodeflow/screens/maps_screen.dart';
import 'package:gcodeflow/widgets/semaforo_tarja.dart';

void main() {
  group('Semáforo Logic Tests', () {
    test('Calculates BAD status when \$/Km is below Ruim threshold (Image 3 case)', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 43.0,
        horaBom: 48.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      // Corrida da imagem 3: R$ 17, 10.2km, 23min, nota 5.0
      const widget = SemaforoTarjaWidget(
        source: 'inDrive',
        totalKm: 10.2,
        totalMin: 23,
        price: 17.0,
        rating: 5.0,
        config: cfg,
      );

      expect(widget.perKm, closeTo(1.666, 0.01));
      expect(widget.perHour, closeTo(44.347, 0.01));
      expect(widget.kmStatus, equals('BAD'));
      expect(widget.hourStatus, equals('REGULAR')); // 44.35 is between 43.0 and 48.0
      expect(widget.ratingStatus, equals('GOOD'));
      // Regra atualizada: Se $/Km está abaixo do mínimo, o background se torna VERMELHO (BAD)!
      expect(widget.overallStatus, equals('BAD'));
      expect(widget.badReason, equals('R\$/Km'));
    });

    test('Calculates GOOD status when all metrics exceed Bom thresholds', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 43.0,
        horaBom: 48.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      // Corrida lucrativa: R$ 35, 12km, 25min, nota 4.95
      const widget = SemaforoTarjaWidget(
        source: 'Uber',
        totalKm: 12.0,
        totalMin: 25,
        price: 35.0,
        rating: 4.95,
        config: cfg,
      );

      expect(widget.perKm, closeTo(2.916, 0.01));
      expect(widget.perHour, closeTo(84.0, 0.01));
      expect(widget.kmStatus, equals('GOOD'));
      expect(widget.hourStatus, equals('GOOD'));
      expect(widget.ratingStatus, equals('GOOD'));
      expect(widget.overallStatus, equals('GOOD'));
    });

    test('Calculates inDrive ride from user screenshot: R\$ 10,00, 3,5 km, 14 min (Nota 5.0)', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 40.0,
        horaBom: 45.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      // Corrida do print: 3,5 km e 14 min por R$ 10,00 (Embarque 2,3km/7min + Viagem 1,2km/7min)
      const widget = SemaforoTarjaWidget(
        source: 'inDrive',
        totalKm: 3.5,
        totalMin: 14,
        price: 10.0,
        rating: 5.0,
        config: cfg,
      );

      // 10.0 / 3.5 = 2.857... R$/Km (R$ 2,86/km)
      expect(widget.perKm, closeTo(2.857, 0.01));
      // 10.0 / (14 / 60) = 42.857... R$/Hora (R$ 42,86/h)
      expect(widget.perHour, closeTo(42.857, 0.01));
      // Com $/Km acima de 2.00 (2.86 >= 2.00), kmStatus é GOOD
      expect(widget.kmStatus, equals('GOOD'));
      // 42.86 $/Hora está entre 40.0 e 45.0 -> REGULAR
      expect(widget.hourStatus, equals('REGULAR'));
      // Nota 5.0 >= 4.90 -> GOOD
      expect(widget.ratingStatus, equals('GOOD'));
      expect(widget.overallStatus, equals('REGULAR'));
    });

    test('Calculates inDrive ride Isabela: R\$ 28,00, 22,3 km (4,9 + 17,4), 48 min (17 + 31), Nota 4.76', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 40.0,
        horaBom: 45.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      // Corrida Isabela: 4,9 km / 17 min (ponto A) + 17,4 km / 31 min (ponto B) = 22,3 km e 48 min
      const widget = SemaforoTarjaWidget(
        source: 'inDrive',
        totalKm: 22.3,
        totalMin: 48,
        price: 28.0,
        rating: 4.76,
        config: cfg,
      );

      // 28.0 / 22.3 = 1.2556... R$/Km -> 1.26 $/Km (RUIM / BAD)
      expect(widget.perKm, closeTo(1.256, 0.01));
      expect(widget.kmStatus, equals('BAD'));

      // 28.0 / (48 / 60) = 35.00 R$/Hora -> 35.00 $/Hora (RUIM / BAD, pois < 40.0)
      expect(widget.perHour, closeTo(35.0, 0.01));
      expect(widget.hourStatus, equals('BAD'));

      // Nota 4.76 < 4.80 -> RUIM / BAD
      expect(widget.ratingStatus, equals('BAD'));

      // Tarja Geral: BAD
      expect(widget.overallStatus, equals('BAD'));
    });

    test('Calculates inDrive ride 17min + 19min (36 min total), 22,3 km por R\$ 28,00', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 40.0,
        horaBom: 48.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      // Cenário com 17 min (Embarque) + 19 min (Viagem) = 36 min e 22,3 km
      const widget = SemaforoTarjaWidget(
        source: 'inDrive',
        totalKm: 22.3,
        totalMin: 36,
        price: 28.0,
        rating: 4.76,
        config: cfg,
      );

      // 28.0 / 22.3 = 1.256 $/Km (RUIM / BAD)
      expect(widget.perKm, closeTo(1.256, 0.01));
      expect(widget.kmStatus, equals('BAD'));

      // 28.0 / (36 / 60) = 46.667 $/Hora (REGULAR / ATENÇÃO, entre 40.0 e 48.0)
      expect(widget.perHour, closeTo(46.67, 0.01));
      expect(widget.hourStatus, equals('REGULAR'));

      // Nota 4.76 < 4.80 -> RUIM / BAD
      expect(widget.ratingStatus, equals('BAD'));

      // Se $/Km é BAD, a tarja é BAD (Vermelha)
      expect(widget.overallStatus, equals('BAD'));
      expect(widget.badReason, equals('R\$/Km'));
    });

    test('Calculates 99 card from screenshot: R\$ 7,90, 353m (3 min), 1,5 km (4 min), Nota 4.94', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 40.0,
        horaBom: 48.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      // 353m = 0.353 km. Total: 0.353 + 1.5 = 1.853 km. Minutos: 3 + 4 = 7 min.
      const widget = SemaforoTarjaWidget(
        source: '99',
        totalKm: 1.853,
        totalMin: 7,
        price: 7.90,
        rating: 4.94,
        config: cfg,
      );

      // 7.90 / 1.853 = ~4.26 R$/Km -> GOOD (>= 2.00)
      expect(widget.perKm, closeTo(4.26, 0.02));
      expect(widget.kmStatus, equals('GOOD'));

      // 7.90 / (7 / 60) = 67.71 R$/h -> GOOD (>= 48.0)
      expect(widget.perHour, closeTo(67.71, 0.05));
      expect(widget.hourStatus, equals('GOOD'));

      // Nota 4.94 >= 4.90 -> GOOD
      expect(widget.ratingStatus, equals('GOOD'));

      // Ambos bons -> GOOD (Verde)
      expect(widget.overallStatus, equals('GOOD'));
      expect(widget.badReason, isNull);
    });

    test('Identifies Blacklisted Address with PURPLE status', () {
      const cfg = SemaforoConfig();

      const widget = SemaforoTarjaWidget(
        source: '99',
        totalKm: 1.853,
        totalMin: 7,
        price: 7.90,
        rating: 4.94,
        config: cfg,
        isBlacklisted: true,
        matchedBlacklist: 'Picanço',
      );

      expect(widget.overallStatus, equals('PURPLE'));
      expect(widget.badReason, equals('Local Indesejado (Picanço)'));
    });

    test('Reports accurate badReason when hour is BAD, km is BAD, or both', () {
      const cfg = SemaforoConfig(
        kmRuim: 2.00,
        kmBom: 2.50,
        horaRuim: 40.0,
        horaBom: 50.0,
      );

      // Caso 1: Apenas Hora ruim (R$ 15, 5km, 30min -> 3.00 $/km [GOOD], 30.0 $/h [BAD])
      const hourBadWidget = SemaforoTarjaWidget(
        source: 'Uber',
        totalKm: 5.0,
        totalMin: 30,
        price: 15.0,
        config: cfg,
      );
      expect(hourBadWidget.overallStatus, equals('BAD'));
      expect(hourBadWidget.badReason, equals('R\$/Hora'));

      // Caso 2: Apenas Km ruim (R$ 15, 10km, 15min -> 1.50 $/km [BAD], 60.0 $/h [GOOD])
      const kmBadWidget = SemaforoTarjaWidget(
        source: 'Uber',
        totalKm: 10.0,
        totalMin: 15,
        price: 15.0,
        config: cfg,
      );
      expect(kmBadWidget.overallStatus, equals('BAD'));
      expect(kmBadWidget.badReason, equals('R\$/Km'));

      // Caso 3: Ambos ruins (R$ 15, 10km, 30min -> 1.50 $/km [BAD], 30.0 $/h [BAD])
      const bothBadWidget = SemaforoTarjaWidget(
        source: 'Uber',
        totalKm: 10.0,
        totalMin: 30,
        price: 15.0,
        config: cfg,
      );
      expect(bothBadWidget.overallStatus, equals('BAD'));
      expect(bothBadWidget.badReason, equals('R\$/Hora e R\$/Km'));
    });

    test('Properly parses trip with 1h 44 min (104 min) avoiding distorted R\$/hora', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 40.0,
        horaBom: 50.0,
      );

      // Corrida longa da Uber: 1h e 44 min (104 minutos totais), 85.0 km, R$ 120,00
      const widget = SemaforoTarjaWidget(
        source: 'Uber',
        totalKm: 85.0,
        totalMin: 104, // 1h (60m) + 44m = 104 min
        price: 120.0,
        config: cfg,
      );

      // 120.0 / 85.0 = 1.41 R$/km (RUIM / BAD pois < 1.90)
      expect(widget.perKm, closeTo(1.41, 0.01));
      expect(widget.kmStatus, equals('BAD'));

      // 120.0 / (104 / 60) = 69.23 R$/h (BOM / GOOD pois >= 50.0)
      // Se tivesse lido apenas 44 min seria 120 / (44/60) = 163.64 R$/h (absurdo distorcido!)
      expect(widget.perHour, closeTo(69.23, 0.05));
      expect(widget.hourStatus, equals('GOOD'));

      // Como $/Km é BAD, status geral é BAD e o motivo deve ser apenas $/Km
      expect(widget.overallStatus, equals('BAD'));
      expect(widget.badReason, equals('R\$/Km'));
    });

    test('Per-app settings override global config properly', () {
      const global = SemaforoConfig(kmRuim: 1.80, kmBom: 2.00);
      const uberCustom = SemaforoConfig(kmRuim: 2.20, kmBom: 2.50);

      const appSettings = AppSettings(
        global: global,
        uber: uberCustom,
        uberEnabled: true,
      );

      expect(appSettings.getForApp('Uber').kmRuim, equals(2.20));
      expect(appSettings.getForApp('99').kmRuim, equals(1.80)); // Fallback para global
    });

    test('AddressRule correctly handles logradouro, & municipio and < > conditions', () {
      // 1. Regra para toda a rua com & Município
      final rulePaloma = AddressRule.parse('Rua Paloma & Guarulhos');
      expect(rulePaloma.street, equals('Rua Paloma'));
      expect(rulePaloma.city, equals('Guarulhos'));
      expect(rulePaloma.operator, isNull);
      expect(rulePaloma.number, isNull);
      // Bate se tiver rua e município
      expect(rulePaloma.matches('Rua Paloma, 45 - Guarulhos'), isTrue);
      // Não bate se for outro município
      expect(rulePaloma.matches('Rua Paloma, 45 - Campinas'), isFalse);

      // 2. Regra com condição de número < 500
      final ruleFlor = AddressRule.parse('Rua Flor de Oliveira & Guarulhos [< 500]');
      expect(ruleFlor.street, equals('Rua Flor de Oliveira'));
      expect(ruleFlor.city, equals('Guarulhos'));
      expect(ruleFlor.operator, equals('<'));
      expect(ruleFlor.number, equals(500));
      expect(ruleFlor.toStorageString(), equals('Rua Flor de Oliveira & Guarulhos [< 500]'));

      // Número 150 < 500 -> bloqueado (true)
      expect(ruleFlor.matches('Rua Flor de Oliveira, 150 - Picanço, Guarulhos'), isTrue);
      // Número 650 NÃO é < 500 -> liberado (false)
      expect(ruleFlor.matches('Rua Flor de Oliveira, 650 - Picanço, Guarulhos'), isFalse);

      // 3. Regra com condição de número > 1000
      final ruleTimoteo = AddressRule.parse('Avenida Dr. Timóteo Penteado & Guarulhos [> 1000]');
      expect(ruleTimoteo.street, equals('Avenida Dr. Timóteo Penteado'));
      expect(ruleTimoteo.city, equals('Guarulhos'));
      expect(ruleTimoteo.operator, equals('>'));
      expect(ruleTimoteo.number, equals(1000));

      // Número 2392 > 1000 -> bloqueado (true)
      expect(ruleTimoteo.matches('Avenida Dr. Timóteo Penteado, 2392 - Picanço, Guarulhos'), isTrue);
      // Número 250 NÃO é > 1000 -> liberado (false)
      expect(ruleTimoteo.matches('Avenida Dr. Timóteo Penteado, 250 - Centro, Guarulhos'), isFalse);

      // 4. Regra "Rua A" não deve confundir com "Rua Anhumas" ou "Rua Arara" (Limite de Palavra)
      final ruleRuaA = AddressRule.parse('Rua A');
      expect(ruleRuaA.street, equals('Rua A'));
      expect(ruleRuaA.matchType, equals('contains'));
      expect(ruleRuaA.matches('Rua A, 120 - Vila Galvão'), isTrue);
      expect(ruleRuaA.matches('Rua A 45'), isTrue);
      expect(ruleRuaA.matches('Rua Anhumas, 300'), isFalse);
      expect(ruleRuaA.matches('Rua Arara, 100'), isFalse);
      expect(ruleRuaA.matches('Rua Afonso Celso'), isFalse);

      // 5. Regra com correspondência exata [=]
      final ruleUniaoExact = AddressRule.parse('rua união [=]');
      expect(ruleUniaoExact.street, equals('rua união'));
      expect(ruleUniaoExact.matchType, equals('exact'));
      expect(ruleUniaoExact.toStorageString(), equals('rua união [=]'));
      expect(ruleUniaoExact.matches('Rua União, 450'), isTrue);
      expect(ruleUniaoExact.matches('Rua União 12'), isTrue);
      expect(ruleUniaoExact.matches('Rua União dos Vencedores, 10'), isFalse);
    });

    test('Evaluates 99 card from screenshot: R\$ 7,90, 1,85 km, 7 min, Rating 4.94', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 40.0,
        horaBom: 48.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      // Total Km = 0.353 + 1.5 = 1.853 km
      // Total Min = 3 + 4 = 7 min
      const widget = SemaforoTarjaWidget(
        source: '99',
        totalKm: 1.853,
        totalMin: 7,
        price: 7.90,
        rating: 4.94,
        config: cfg,
      );

      // 7.90 / 1.853 = 4.26 R$/km (BOM >= 2.00)
      expect(widget.perKm, closeTo(4.26, 0.02));
      expect(widget.kmStatus, equals('GOOD'));

      // 7.90 / (7 / 60) = 67.71 R$/h (BOM >= 48.0)
      expect(widget.perHour, closeTo(67.71, 0.05));
      expect(widget.hourStatus, equals('GOOD'));

      // Nota 4.94 >= 4.90 (BOM)
      expect(widget.ratingStatus, equals('GOOD'));
      expect(widget.overallStatus, equals('GOOD'));
    });

    test('Evaluates inDrive ride from screenshot: R\$ 60,00, 26,8 km (6,6 + 20,2), 73 min (16 + 57 = 1h13m), Rating 4.79', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 43.0,
        horaBom: 48.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      // Embarque (Azul): 16 min e 6,6 km
      // Viagem (Verde Limão): 57 min e 20,2 km
      const widget = SemaforoTarjaWidget(
        source: 'inDrive',
        totalKm: 26.8,
        totalMin: 73,
        price: 60.0,
        rating: 4.79,
        config: cfg,
      );

      // Formatação de duração: 73 min -> "1h13m"
      expect(widget.formattedDuration, equals('1h13m'));

      // $/Km: 60 / 26.8 = 2.2388 -> R$ 2.24/km (BOM >= 2.00)
      expect(widget.perKm, closeTo(2.24, 0.01));
      expect(widget.kmStatus, equals('GOOD'));

      // $/Hora: 60 / (73 / 60) = 49.32 R$/h (BOM >= 48.0)
      expect(widget.perHour, closeTo(49.32, 0.01));
      expect(widget.hourStatus, equals('GOOD'));

      // Oferta Mínima calculada para atingir horaRuim (R$ 43/h): 43 * 1.216667 = 52.32 -> ceil = R$ 53
      expect(widget.minOfferPrice, closeTo(52.32, 0.05));
      expect(widget.minOfferPrice.ceil(), equals(53));

      // Valor Ideal calculado para atingir horaBom (R$ 48/h): 48 * 1.216667 = 58.40 -> ceil = R$ 59
      expect(widget.idealOfferPrice, closeTo(58.40, 0.05));
      expect(widget.idealOfferPrice.ceil(), equals(59));

      // Nota 4.79 está entre 4.80 e 4.90 (ou abaixo de 4.80 -> BAD)
      expect(widget.ratingStatus, equals('BAD'));
    });

    test('Evaluates 99 ride Card 1 from screenshot: R\$ 38,10, 18,8 km (2,4 + 16,4), 45 min (10 + 35), Rating 4.90', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 43.0,
        horaBom: 48.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      const widget = SemaforoTarjaWidget(
        source: '99',
        totalKm: 18.8,
        totalMin: 45,
        price: 38.10,
        rating: 4.90,
        config: cfg,
      );

      // $/Km: 38.10 / 18.8 = 2.026 -> R$ 2.03/km (BOM >= 2.00)
      expect(widget.perKm, closeTo(2.03, 0.01));
      expect(widget.kmStatus, equals('GOOD'));

      // $/Hora: 38.10 / (45 / 60) = 50.80 R$/h (BOM >= 48.0)
      expect(widget.perHour, closeTo(50.80, 0.01));
      expect(widget.hourStatus, equals('GOOD'));

      // Nota 4.90 >= 4.90 -> BOM
      expect(widget.ratingStatus, equals('GOOD'));
      expect(widget.overallStatus, equals('GOOD'));
    });

    test('Evaluates 99 ride Card 3 from screenshot: R\$ 13,20, 7,7 km (1,6 + 6,1), 23 min (6 + 17), Rating 4.90', () {
      const cfg = SemaforoConfig(
        kmRuim: 1.90,
        kmBom: 2.00,
        horaRuim: 43.0,
        horaBom: 48.0,
        notaRuim: 4.80,
        notaBom: 4.90,
      );

      const widget = SemaforoTarjaWidget(
        source: '99',
        totalKm: 7.7,
        totalMin: 23,
        price: 13.20,
        rating: 4.90,
        config: cfg,
      );

      // $/Km: 13.20 / 7.7 = 1.714 -> R$ 1.71/km (RUIM < 1.90)
      expect(widget.perKm, closeTo(1.71, 0.01));
      expect(widget.kmStatus, equals('BAD'));

      // $/Hora: 13.20 / (23 / 60) = 34.43 R$/h (RUIM < 43.0)
      expect(widget.perHour, closeTo(34.43, 0.01));
      expect(widget.hourStatus, equals('BAD'));

      // Nota 4.90 -> BOM
      expect(widget.ratingStatus, equals('GOOD'));
      expect(widget.overallStatus, equals('BAD'));
    });

    test('AppSettings serializes and deserializes new overlay trigger and inDrive pickup settings', () {
      const original = AppSettings(
        redTriggers: ['km', 'rating'],
        yellowTriggers: ['km', 'hour'],
        greenTriggers: ['km', 'hour', 'rating'],
        unwantedLocationEffect: 'purple_border',
        inDriveMaxPickupMin: 12,
        inDrivePickupExcessEffect: 'brown_border',
      );

      final map = original.toMap();
      expect(map['redTriggers'], equals(['km', 'rating']));
      expect(map['yellowTriggers'], equals(['km', 'hour']));
      expect(map['greenTriggers'], equals(['km', 'hour', 'rating']));
      expect(map['unwantedLocationEffect'], equals('purple_border'));
      expect(map['inDriveMaxPickupMin'], equals(12));
      expect(map['inDrivePickupExcessEffect'], equals('brown_border'));

      final parsed = AppSettings.fromMap(map);
      expect(parsed.redTriggers, equals(['km', 'rating']));
      expect(parsed.yellowTriggers, equals(['km', 'hour']));
      expect(parsed.greenTriggers, equals(['km', 'hour', 'rating']));
      expect(parsed.unwantedLocationEffect, equals('purple_border'));
      expect(parsed.inDriveMaxPickupMin, equals(12));
      expect(parsed.inDrivePickupExcessEffect, equals('brown_border'));
      expect(parsed.syncMethod, equals('bluetooth'));

      final wifiSettings = parsed.copyWith(syncMethod: 'wifi');
      final wifiMap = wifiSettings.toMap();
      expect(wifiMap['syncMethod'], equals('wifi'));
      expect(AppSettings.fromMap(wifiMap).syncMethod, equals('wifi'));
    });

    test('History multi-selection filter works for platforms and statuses', () {
      const base = OfferRecord(
        time: 1000,
        source: 'Uber',
        price: 20.0,
        pickupKm: 1.0,
        pickupMin: 5,
        tripKm: 5.0,
        tripMin: 15,
        totalKm: 6.0,
        totalMin: 20,
        rating: 4.9,
        perKm: 3.33,
        perHour: 60.0,
        score: 80,
        verdict: 'ACCEPT',
        overallStatus: 'GOOD',
        kmStatus: 'GOOD',
        hourStatus: 'GOOD',
        ratingStatus: 'GOOD',
      );

      final items = [
        base.copyWith(time: 1001, source: 'Uber', overallStatus: 'GOOD', accepted: true),
        base.copyWith(time: 1002, source: 'Uber', overallStatus: 'REGULAR', accepted: false),
        base.copyWith(time: 1003, source: '99', overallStatus: 'BAD', badReason: 'R\$/Km', accepted: false),
        base.copyWith(time: 1004, source: 'inDrive', overallStatus: 'PURPLE', matchedBlacklist: 'Rua Perigosa', accepted: false),
        base.copyWith(time: 1005, source: '99', overallStatus: 'GOOD', accepted: false),
        base.copyWith(time: 1006, source: 'inDrive', overallStatus: 'BROWN', badReason: 'Embarque Distante (14 min > 10 min)', accepted: false),
      ];

      bool matchesPlatform(OfferRecord o, Set<String> selectedPlatforms) {
        if (selectedPlatforms.isEmpty) return true;
        return selectedPlatforms.any((p) => o.source.toLowerCase() == p.toLowerCase());
      }

      bool matchesStatus(OfferRecord o, String statusId) {
        switch (statusId) {
          case 'good':
            return o.overallStatus == 'GOOD';
          case 'regular':
            return o.overallStatus == 'REGULAR';
          case 'bad':
            return o.overallStatus == 'BAD';
          case 'unwanted':
            return o.overallStatus == 'PURPLE' || (o.matchedBlacklist != null && o.matchedBlacklist!.isNotEmpty);
          case 'long_pickup':
            return o.overallStatus == 'BROWN' || (o.badReason != null && o.badReason!.contains('embarque distante'));
          case 'accepted':
            return o.accepted;
          default:
            return true;
        }
      }

      List<OfferRecord> applyFilter(Set<String> platforms, Set<String> statuses) {
        return items.where((o) {
          if (!matchesPlatform(o, platforms)) return false;
          if (statuses.isEmpty) return true;
          return statuses.any((s) => matchesStatus(o, s));
        }).toList();
      }

      // Filter: Uber and 99
      final uberAnd99 = applyFilter({'uber', '99'}, {});
      expect(uberAnd99.length, equals(4)); // 1001, 1002, 1003, 1005

      // Filter: Uber + 99 AND Boas
      final goodUberAnd99 = applyFilter({'uber', '99'}, {'good'});
      expect(goodUberAnd99.length, equals(2)); // 1001 (Uber), 1005 (99)

      // Filter: Boas + Atenção (all platforms)
      final goodAndRegular = applyFilter({}, {'good', 'regular'});
      expect(goodAndRegular.length, equals(3)); // 1001, 1002, 1005

      // Filter: inDrive + (unwanted OR long_pickup)
      final indriveAlerts = applyFilter({'indrive'}, {'unwanted', 'long_pickup'});
      expect(indriveAlerts.length, equals(2)); // 1004, 1006

      // Filter: Accepted only
      final acceptedOnly = applyFilter({}, {'accepted'});
      expect(acceptedOnly.length, equals(1)); // 1001
    });

    test('History filter categorizes items correctly', () {
      const base = OfferRecord(
        time: 1000,
        source: 'Uber',
        price: 20.0,
        pickupKm: 1.0,
        pickupMin: 5,
        tripKm: 5.0,
        tripMin: 15,
        totalKm: 6.0,
        totalMin: 20,
        rating: 4.9,
        perKm: 3.33,
        perHour: 60.0,
        score: 80,
        verdict: 'ACCEPT',
        overallStatus: 'GOOD',
        kmStatus: 'GOOD',
        hourStatus: 'GOOD',
        ratingStatus: 'GOOD',
      );

      final items = [
        base.copyWith(time: 1001, overallStatus: 'GOOD', accepted: true),
        base.copyWith(time: 1002, overallStatus: 'REGULAR', accepted: false),
        base.copyWith(time: 1003, overallStatus: 'BAD', badReason: 'R\$/Km', accepted: false),
        base.copyWith(time: 1004, overallStatus: 'PURPLE', matchedBlacklist: 'Rua Perigosa', accepted: false),
        base.copyWith(time: 1005, overallStatus: 'BROWN', badReason: 'Embarque Distante (14 min > 10 min)', accepted: false),
      ];

      final good = items.where((o) => o.overallStatus == 'GOOD').toList();
      final regular = items.where((o) => o.overallStatus == 'REGULAR').toList();
      final bad = items.where((o) => o.overallStatus == 'BAD').toList();
      final unwanted = items.where((o) =>
          o.overallStatus == 'PURPLE' ||
          (o.matchedBlacklist != null && o.matchedBlacklist!.isNotEmpty)).toList();
      final longPickup = items.where((o) =>
          o.overallStatus == 'BROWN' ||
          (o.badReason != null && o.badReason!.contains('Embarque Distante'))).toList();
      final accepted = items.where((o) => o.accepted).toList();

      expect(good.length, equals(1));
      expect(regular.length, equals(1));
      expect(bad.length, equals(1));
      expect(unwanted.length, equals(1));
      expect(longPickup.length, equals(1));
      expect(accepted.length, equals(1));
    });
  });
}
