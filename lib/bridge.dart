import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import 'services/travel_time.dart';

/// Configurações do Semáforo para um aplicativo ou globais.
/// Ruim: abaixo deste valor é considerado prejudicial / rejeitado (Vermelho).
/// Bom: igual ou acima deste valor é considerado lucrativo / recomendado (Verde).
/// Entre Ruim e Bom: intermediário (Amarelo).
class SemaforoConfig {
  const SemaforoConfig({
    this.kmRuim = 1.90,
    this.kmBom = 2.00,
    this.horaRuim = 43.0,
    this.horaBom = 48.0,
    this.notaRuim = 4.80,
    this.notaBom = 4.90,
  });

  final double kmRuim;
  final double kmBom;
  final double horaRuim;
  final double horaBom;
  final double notaRuim;
  final double notaBom;

  SemaforoConfig copyWith({
    double? kmRuim,
    double? kmBom,
    double? horaRuim,
    double? horaBom,
    double? notaRuim,
    double? notaBom,
  }) {
    return SemaforoConfig(
      kmRuim: kmRuim ?? this.kmRuim,
      kmBom: kmBom ?? this.kmBom,
      horaRuim: horaRuim ?? this.horaRuim,
      horaBom: horaBom ?? this.horaBom,
      notaRuim: notaRuim ?? this.notaRuim,
      notaBom: notaBom ?? this.notaBom,
    );
  }

  Map<String, dynamic> toMap() => {
        'kmRuim': kmRuim,
        'kmBom': kmBom,
        'horaRuim': horaRuim,
        'horaBom': horaBom,
        'notaRuim': notaRuim,
        'notaBom': notaBom,
      };

  factory SemaforoConfig.fromMap(Map<dynamic, dynamic>? m) {
    if (m == null) return const SemaforoConfig();
    return SemaforoConfig(
      kmRuim: (m['kmRuim'] as num?)?.toDouble() ?? 1.90,
      kmBom: (m['kmBom'] as num?)?.toDouble() ?? 2.00,
      horaRuim: (m['horaRuim'] as num?)?.toDouble() ?? 43.0,
      horaBom: (m['horaBom'] as num?)?.toDouble() ?? 48.0,
      notaRuim: (m['notaRuim'] as num?)?.toDouble() ?? 4.80,
      notaBom: (m['notaBom'] as num?)?.toDouble() ?? 4.90,
    );
  }
}

/// Configurações compartilhadas com o Kotlin nativo.
class AppSettings {
  const AppSettings({
    this.overlayEnabled = true,
    this.overlayDurationSeconds = 5,
    this.overlayKmScale = 1.0,
    this.overlayDetailScale = 1.0,
    this.overlayRatingScale = 1.0,
    this.overlayShowTrips = true,
    this.mapNotifTablet = true,
    this.mapNotifPhone = true,
    this.mapNotifBoth = true,
    this.notifTripsTablet = true,
    this.notifTripsPhone = true,
    this.notifTripsBoth = true,
    this.hourDelta = 0.0,
    this.saveScreenshots = true,
    this.saveVideos = true,
    this.securityCamera = false,
    this.showPassengerTrips = true,
    this.overlayStyle = 'classica',
    this.overlayFields = 'nota,hora,km,distancia,tempo,valor',
    this.rideMarkersJson,
    this.customStorageDirUri,
    this.customStorageDirPath,
    this.global = const SemaforoConfig(),
    this.uber,
    this.app99,
    this.inDrive,
    this.uberEnabled = true,
    this.app99Enabled = true,
    this.inDriveEnabled = true,
    this.blacklistedAddresses = const [],
    this.zoneMapsJson,
    this.geminiApiKey,
    this.geminiModel = 'gemini-flash-lite-latest',
    this.redTriggers = const ['km', 'hour'],
    this.yellowTriggers = const ['km', 'hour', 'rating'],
    this.greenTriggers = const ['km', 'hour'],
    this.unwantedLocationEffect = 'purple_bg',
    this.inDriveMaxPickupMin = 10,
    this.inDriveFeePct = 12.81,
    this.showInDriveWallet = true,
    this.voiceAlerts = true,
    this.pauseMinutes = 20,
    this.goalAmount = 0,
    this.goalStart = 0,
    this.goalEnd = 0,
    this.inDrivePickupExcessEffect = 'brown_bg',
    this.syncMethod = 'bluetooth',
    this.peerSyncIp,
    this.tabletSplitMode = false,
    this.gpsApp = 'gmaps',
    this.linkTransport = 'auto',
    this.workMode = 'tablet_to_phone',
    this.mapMode = 'streetview',
    this.costConfigJson,
    this.gpsWindow = 'full',
    this.idlePopupEnabled = false,
    this.idlePopupMinutes = 5,
    this.idlePopupRepeat = true,
    this.aiConfigJson,
    this.gpsAddressesJson,
  });

  final bool overlayEnabled;
  final int overlayDurationSeconds;

  /// Tarja: escala da fonte do R\$/km e da linha "km • tempo • valor" (1,0 = padrão). Só deste aparelho.
  final double overlayKmScale;
  final double overlayDetailScale;
  /// Tarja: tamanho da nota e do nº de corridas do passageiro (só deste aparelho).
  final double overlayRatingScale;
  /// Tarja: mostra o nº de corridas do passageiro ao lado da nota.
  final bool overlayShowTrips;

  /// Notificações (oferta lida e corrida aceita) com os mapas do embarque e do destino, por aparelho.
  final bool mapNotifTablet;
  final bool mapNotifPhone;

  /// Última escolha na tela: a mudança vale nos dois aparelhos (true) ou só neste.
  final bool mapNotifBoth;

  /// Notificações: nº de corridas do passageiro na caixa da nota ("4,91 • 438"), por aparelho. Compartilhadas.
  final bool notifTripsTablet;
  final bool notifTripsPhone;

  /// Última escolha: ligar/desligar o nº de corridas vale nos dois aparelhos (true) ou só neste.
  final bool notifTripsBoth;
  final double hourDelta;
  final bool saveScreenshots;
  final bool saveVideos;
  /// Câmera de segurança do interior: gravação contínua em segundo plano (só deste aparelho).
  final bool securityCamera;
  /// Card do histórico: mostrar quantas corridas o passageiro já fez.
  final bool showPassengerTrips;

  /// Formato da tarja: 'classica' (fundo colorido, padrão) ou 'personalizada' (campos escolhidos, contornos).
  final String overlayStyle;

  /// Campos da tarja personalizada, na ordem (OverlayFields.kt).
  final String overlayFields;
  /// Marcadores de aceite/início/fim por plataforma (JSON); null = regras padrão. Viaja entre os aparelhos.
  final String? rideMarkersJson;
  final String? customStorageDirUri;
  final String? customStorageDirPath;
  final SemaforoConfig global;
  final SemaforoConfig? uber;
  final SemaforoConfig? app99;
  final SemaforoConfig? inDrive;
  final bool uberEnabled;
  final bool app99Enabled;
  final bool inDriveEnabled;
  final List<String> blacklistedAddresses;
  final String? zoneMapsJson;
  final String? geminiApiKey;
  final String geminiModel;
  final List<String> redTriggers;
  final List<String> yellowTriggers;
  final List<String> greenTriggers;
  final String unwantedLocationEffect; // 'purple_bg' ou 'purple_border'
  final int inDriveMaxPickupMin; // minutos máximos até o embarque no inDrive
  /// Taxa de serviço padrão do inDrive (% da tarifa, com impostos). Varia por região; a oferta pode trazer outra.
  final double inDriveFeePct;
  final bool showInDriveWallet; // linha da carteira do inDrive no Início
  final bool voiceAlerts; // avisos por voz: oferta com parada e lembrete no início
  final int pauseMinutes; // relatório: sem corrida por esse tempo ou mais = pausa

  /// Meta de ganho do turno: valor e período (início e prazo, ms desde a época); 0 = sem meta.
  final double goalAmount;
  final int goalStart;
  final int goalEnd;
  final String inDrivePickupExcessEffect; // 'brown_bg' ou 'brown_border'
  final String syncMethod; // 'bluetooth' ou 'wifi'
  final String? peerSyncIp; // IP opcional do outro aparelho no Wi-Fi Local (ex: 192.168.15.103)
  final bool tabletSplitMode; // Tablet em tela dividida: lê cards que ultrapassam a janela da plataforma
  final String gpsApp; // GPS padrão para navegação enviada: 'gmaps' | 'waze'
  final String linkTransport; // Ligação entre aparelhos: 'auto' | 'wifi' | 'bluetooth'
  /// Modo de trabalho: 'solo' | 'phone_to_tablet' | 'tablet_to_phone' | 'both_multimedia' (ver DeviceRole.kt).
  final String workMode;
  final String mapMode; // Botões de mapa abrem: 'streetview' (imagem da rua) | 'route' (trajeto até o endereço)
  final String? costConfigJson; // Custos do veículo (ver services/vehicle_cost.dart)
  final String gpsWindow; // GPS/Street View abrem neste aparelho: 'full' | 'split' | 'popup'
  final bool idlePopupEnabled; // Popup "sem corridas há X min"
  final int idlePopupMinutes;
  final bool idlePopupRepeat; // Reabrir o popup se continuar sem corridas
  final String? aiConfigJson; // Motor de IA do Assistente (provedor, chaves, modelos)
  final String? gpsAddressesJson; // Endereços salvos (embarque, paradas, destino) para enviar ao GPS

  // Compatibilidade com código legado
  double get minPerKm => global.kmBom;
  double get minPerHour => (global.horaBom + hourDelta).clamp(10.0, 300.0);
  String get mode => 'semaforo';

  SemaforoConfig getForApp(String appName) {
    final base = () {
      switch (appName.toLowerCase().trim()) {
        case 'uber':
          return uber ?? global;
        case '99':
          return app99 ?? global;
        case 'indrive':
          return inDrive ?? global;
        default:
          return global;
      }
    }();
    if (hourDelta == 0.0) return base;
    return base.copyWith(
      horaRuim: (base.horaRuim + hourDelta).clamp(5.0, 300.0),
      horaBom: (base.horaBom + hourDelta).clamp(10.0, 350.0),
    );
  }

  AppSettings copyWith({
    bool? overlayEnabled,
    int? overlayDurationSeconds,
    double? overlayKmScale,
    double? overlayDetailScale,
    double? overlayRatingScale,
    bool? overlayShowTrips,
    bool? mapNotifTablet,
    bool? mapNotifPhone,
    bool? mapNotifBoth,
    bool? notifTripsTablet,
    bool? notifTripsPhone,
    bool? notifTripsBoth,
    double? hourDelta,
    bool? saveScreenshots,
    bool? saveVideos,
    bool? securityCamera,
    bool? showPassengerTrips,
    String? overlayStyle,
    String? overlayFields,
    String? rideMarkersJson,
    String? customStorageDirUri,
    String? customStorageDirPath,
    SemaforoConfig? global,
    SemaforoConfig? uber,
    SemaforoConfig? app99,
    SemaforoConfig? inDrive,
    bool? uberEnabled,
    bool? app99Enabled,
    bool? inDriveEnabled,
    List<String>? blacklistedAddresses,
    String? zoneMapsJson,
    String? geminiApiKey,
    String? geminiModel,
    List<String>? redTriggers,
    List<String>? yellowTriggers,
    List<String>? greenTriggers,
    String? unwantedLocationEffect,
    int? inDriveMaxPickupMin,
    double? inDriveFeePct,
    bool? showInDriveWallet,
    bool? voiceAlerts,
    int? pauseMinutes,
    double? goalAmount,
    int? goalStart,
    int? goalEnd,
    String? inDrivePickupExcessEffect,
    String? syncMethod,
    String? peerSyncIp,
    bool? tabletSplitMode,
    String? gpsApp,
    String? linkTransport,
    String? workMode,
    String? mapMode,
    String? costConfigJson,
    String? gpsWindow,
    bool? idlePopupEnabled,
    int? idlePopupMinutes,
    bool? idlePopupRepeat,
    String? aiConfigJson,
    String? gpsAddressesJson,
  }) {
    return AppSettings(
      overlayEnabled: overlayEnabled ?? this.overlayEnabled,
      overlayDurationSeconds: overlayDurationSeconds ?? this.overlayDurationSeconds,
      overlayKmScale: overlayKmScale ?? this.overlayKmScale,
      overlayDetailScale: overlayDetailScale ?? this.overlayDetailScale,
      overlayRatingScale: overlayRatingScale ?? this.overlayRatingScale,
      overlayShowTrips: overlayShowTrips ?? this.overlayShowTrips,
      mapNotifTablet: mapNotifTablet ?? this.mapNotifTablet,
      mapNotifPhone: mapNotifPhone ?? this.mapNotifPhone,
      mapNotifBoth: mapNotifBoth ?? this.mapNotifBoth,
      notifTripsTablet: notifTripsTablet ?? this.notifTripsTablet,
      notifTripsPhone: notifTripsPhone ?? this.notifTripsPhone,
      notifTripsBoth: notifTripsBoth ?? this.notifTripsBoth,
      hourDelta: hourDelta ?? this.hourDelta,
      saveScreenshots: saveScreenshots ?? this.saveScreenshots,
      saveVideos: saveVideos ?? this.saveVideos,
      securityCamera: securityCamera ?? this.securityCamera,
      showPassengerTrips: showPassengerTrips ?? this.showPassengerTrips,
      overlayStyle: overlayStyle ?? this.overlayStyle,
      overlayFields: overlayFields ?? this.overlayFields,
      rideMarkersJson: rideMarkersJson ?? this.rideMarkersJson,
      customStorageDirUri: customStorageDirUri ?? this.customStorageDirUri,
      customStorageDirPath: customStorageDirPath ?? this.customStorageDirPath,
      global: global ?? this.global,
      uber: uber ?? this.uber,
      app99: app99 ?? this.app99,
      inDrive: inDrive ?? this.inDrive,
      uberEnabled: uberEnabled ?? this.uberEnabled,
      app99Enabled: app99Enabled ?? this.app99Enabled,
      inDriveEnabled: inDriveEnabled ?? this.inDriveEnabled,
      blacklistedAddresses: blacklistedAddresses ?? this.blacklistedAddresses,
      zoneMapsJson: zoneMapsJson ?? this.zoneMapsJson,
      geminiApiKey: geminiApiKey ?? this.geminiApiKey,
      geminiModel: geminiModel ?? this.geminiModel,
      redTriggers: redTriggers ?? this.redTriggers,
      yellowTriggers: yellowTriggers ?? this.yellowTriggers,
      greenTriggers: greenTriggers ?? this.greenTriggers,
      unwantedLocationEffect: unwantedLocationEffect ?? this.unwantedLocationEffect,
      inDriveMaxPickupMin: inDriveMaxPickupMin ?? this.inDriveMaxPickupMin,
      inDriveFeePct: inDriveFeePct ?? this.inDriveFeePct,
      showInDriveWallet: showInDriveWallet ?? this.showInDriveWallet,
      voiceAlerts: voiceAlerts ?? this.voiceAlerts,
      pauseMinutes: pauseMinutes ?? this.pauseMinutes,
      goalAmount: goalAmount ?? this.goalAmount,
      goalStart: goalStart ?? this.goalStart,
      goalEnd: goalEnd ?? this.goalEnd,
      inDrivePickupExcessEffect: inDrivePickupExcessEffect ?? this.inDrivePickupExcessEffect,
      syncMethod: syncMethod ?? this.syncMethod,
      peerSyncIp: peerSyncIp ?? this.peerSyncIp,
      tabletSplitMode: tabletSplitMode ?? this.tabletSplitMode,
      gpsApp: gpsApp ?? this.gpsApp,
      linkTransport: linkTransport ?? this.linkTransport,
      workMode: workMode ?? this.workMode,
      mapMode: mapMode ?? this.mapMode,
      costConfigJson: costConfigJson ?? this.costConfigJson,
      gpsWindow: gpsWindow ?? this.gpsWindow,
      idlePopupEnabled: idlePopupEnabled ?? this.idlePopupEnabled,
      idlePopupMinutes: idlePopupMinutes ?? this.idlePopupMinutes,
      idlePopupRepeat: idlePopupRepeat ?? this.idlePopupRepeat,
      aiConfigJson: aiConfigJson ?? this.aiConfigJson,
      gpsAddressesJson: gpsAddressesJson ?? this.gpsAddressesJson,
    );
  }

  Map<String, dynamic> toMap() => {
        'overlayEnabled': overlayEnabled,
        'overlayDurationSeconds': overlayDurationSeconds,
        'overlayKmScale': overlayKmScale,
        'overlayDetailScale': overlayDetailScale,
        'overlayRatingScale': overlayRatingScale,
        'overlayShowTrips': overlayShowTrips,
        'mapNotifTablet': mapNotifTablet,
        'mapNotifPhone': mapNotifPhone,
        'mapNotifBoth': mapNotifBoth,
        'notifTripsTablet': notifTripsTablet,
        'notifTripsPhone': notifTripsPhone,
        'notifTripsBoth': notifTripsBoth,
        'hourDelta': hourDelta,
        'saveScreenshots': saveScreenshots,
        'saveVideos': saveVideos,
        'securityCamera': securityCamera,
        'showPassengerTrips': showPassengerTrips,
        'overlayStyle': overlayStyle,
        'overlayFields': overlayFields,
        'rideMarkersJson': rideMarkersJson,
        'customStorageDirUri': customStorageDirUri,
        'customStorageDirPath': customStorageDirPath,
        'global': global.toMap(),
        'uber': uber?.toMap(),
        'app99': app99?.toMap(),
        'inDrive': inDrive?.toMap(),
        'uberEnabled': uberEnabled,
        'app99Enabled': app99Enabled,
        'inDriveEnabled': inDriveEnabled,
        'blacklistedAddresses': blacklistedAddresses,
        'zoneMapsJson': zoneMapsJson,
        'geminiApiKey': geminiApiKey,
        'geminiModel': geminiModel,
        'redTriggers': redTriggers,
        'yellowTriggers': yellowTriggers,
        'greenTriggers': greenTriggers,
        'unwantedLocationEffect': unwantedLocationEffect,
        'inDriveMaxPickupMin': inDriveMaxPickupMin,
        'inDriveFeePct': inDriveFeePct,
        'showInDriveWallet': showInDriveWallet,
        'voiceAlerts': voiceAlerts,
        'pauseMinutes': pauseMinutes,
        'goalAmount': goalAmount,
        'goalStart': goalStart,
        'goalEnd': goalEnd,
        'inDrivePickupExcessEffect': inDrivePickupExcessEffect,
        'syncMethod': syncMethod,
        'peerSyncIp': peerSyncIp,
        'tabletSplitMode': tabletSplitMode,
        'gpsApp': gpsApp,
        'linkTransport': linkTransport,
        'workMode': workMode,
        'mapMode': mapMode,
        'costConfigJson': costConfigJson,
        'gpsWindow': gpsWindow,
        'idlePopupEnabled': idlePopupEnabled,
        'idlePopupMinutes': idlePopupMinutes,
        'idlePopupRepeat': idlePopupRepeat,
        'aiConfigJson': aiConfigJson,
        'gpsAddressesJson': gpsAddressesJson,
      };

  factory AppSettings.fromMap(Map<dynamic, dynamic> m) {
    return AppSettings(
      overlayEnabled: (m['overlayEnabled'] as bool?) ?? true,
      overlayDurationSeconds: ((m['overlayDurationSeconds'] as num?)?.toInt() ?? 5).clamp(2, 8),
      overlayKmScale: ((m['overlayKmScale'] as num?)?.toDouble() ?? 1.0).clamp(1.0, 1.8),
      overlayDetailScale: ((m['overlayDetailScale'] as num?)?.toDouble() ?? 1.0).clamp(1.0, 1.8),
      overlayRatingScale: ((m['overlayRatingScale'] as num?)?.toDouble() ?? 1.0).clamp(1.0, 1.8),
      overlayShowTrips: (m['overlayShowTrips'] as bool?) ?? true,
      mapNotifTablet: (m['mapNotifTablet'] as bool?) ?? true,
      mapNotifPhone: (m['mapNotifPhone'] as bool?) ?? true,
      mapNotifBoth: (m['mapNotifBoth'] as bool?) ?? true,
      notifTripsTablet: (m['notifTripsTablet'] as bool?) ?? true,
      notifTripsPhone: (m['notifTripsPhone'] as bool?) ?? true,
      notifTripsBoth: (m['notifTripsBoth'] as bool?) ?? true,
      hourDelta: ((m['hourDelta'] as num?)?.toDouble() ?? 0.0).clamp(-15.0, 25.0),
      saveScreenshots: (m['saveScreenshots'] as bool?) ?? true,
      saveVideos: (m['saveVideos'] as bool?) ?? true,
      securityCamera: (m['securityCamera'] as bool?) ?? false,
      showPassengerTrips: (m['showPassengerTrips'] as bool?) ?? true,
      overlayStyle: (m['overlayStyle'] as String?) ?? 'classica',
      overlayFields: (m['overlayFields'] as String?) ?? 'nota,hora,km,distancia,tempo,valor',
      rideMarkersJson: m['rideMarkersJson'] as String?,
      customStorageDirUri: m['customStorageDirUri'] as String?,
      customStorageDirPath: m['customStorageDirPath'] as String?,
      global: SemaforoConfig.fromMap(m['global'] as Map<dynamic, dynamic>?),
      uber: m['uber'] != null ? SemaforoConfig.fromMap(m['uber'] as Map<dynamic, dynamic>) : null,
      app99: m['app99'] != null ? SemaforoConfig.fromMap(m['app99'] as Map<dynamic, dynamic>) : null,
      inDrive: m['inDrive'] != null ? SemaforoConfig.fromMap(m['inDrive'] as Map<dynamic, dynamic>) : null,
      uberEnabled: (m['uberEnabled'] as bool?) ?? true,
      app99Enabled: (m['app99Enabled'] as bool?) ?? true,
      inDriveEnabled: (m['inDriveEnabled'] as bool?) ?? true,
      blacklistedAddresses: (m['blacklistedAddresses'] as List<dynamic>?)
              ?.map((e) => e.toString())
              .toList() ??
          const [],
      zoneMapsJson: m['zoneMapsJson'] as String?,
      geminiApiKey: m['geminiApiKey'] as String?,
      geminiModel: (m['geminiModel'] as String?) ?? 'gemini-flash-lite-latest',
      redTriggers: (m['redTriggers'] as List<dynamic>?)?.map((e) => e.toString()).toList() ?? const ['km', 'hour'],
      yellowTriggers: (m['yellowTriggers'] as List<dynamic>?)?.map((e) => e.toString()).toList() ?? const ['km', 'hour', 'rating'],
      greenTriggers: (m['greenTriggers'] as List<dynamic>?)?.map((e) => e.toString()).toList() ?? const ['km', 'hour'],
      unwantedLocationEffect: (m['unwantedLocationEffect'] as String?) ?? 'purple_bg',
      inDriveMaxPickupMin: ((m['inDriveMaxPickupMin'] as num?)?.toInt() ?? 10).clamp(1, 60),
      inDriveFeePct: ((m['inDriveFeePct'] as num?)?.toDouble() ?? 12.81).clamp(0.0, 50.0),
      showInDriveWallet: (m['showInDriveWallet'] as bool?) ?? true,
      voiceAlerts: (m['voiceAlerts'] as bool?) ?? true,
      pauseMinutes: ((m['pauseMinutes'] as num?)?.toInt() ?? 20).clamp(5, 120),
      goalAmount: (m['goalAmount'] as num?)?.toDouble() ?? 0,
      goalStart: (m['goalStart'] as num?)?.toInt() ?? 0,
      goalEnd: (m['goalEnd'] as num?)?.toInt() ?? 0,
      inDrivePickupExcessEffect: (m['inDrivePickupExcessEffect'] as String?) ?? 'brown_bg',
      syncMethod: (m['syncMethod'] as String?) ?? 'bluetooth',
      peerSyncIp: m['peerSyncIp'] as String?,
      tabletSplitMode: (m['tabletSplitMode'] as bool?) ?? false,
      gpsApp: (m['gpsApp'] as String?) == 'waze' ? 'waze' : 'gmaps',
      linkTransport: ((m['linkTransport'] as String?) == 'wifi' || (m['linkTransport'] as String?) == 'bluetooth')
          ? m['linkTransport'] as String
          : 'auto',
      workMode: (m['workMode'] as String?) ?? 'tablet_to_phone',
      mapMode: (m['mapMode'] as String?) == 'route' ? 'route' : 'streetview',
      costConfigJson: m['costConfigJson'] as String?,
      gpsWindow: (m['gpsWindow'] == 'split' || m['gpsWindow'] == 'popup') ? m['gpsWindow'] as String : 'full',
      idlePopupEnabled: (m['idlePopupEnabled'] as bool?) ?? false,
      idlePopupMinutes: ((m['idlePopupMinutes'] as num?)?.toInt() ?? 5).clamp(1, 120),
      idlePopupRepeat: (m['idlePopupRepeat'] as bool?) ?? true,
      aiConfigJson: m['aiConfigJson'] as String?,
      gpsAddressesJson: m['gpsAddressesJson'] as String?,
    );
  }
}

class OfferRecord {
  /// Hora da leitura da oferta (o relógio do card), "HH:MM".
  String get readHhmm {
    final t = DateTime.fromMillisecondsSinceEpoch(time);
    return '${t.hour.toString().padLeft(2, '0')}:${t.minute.toString().padLeft(2, '0')}';
  }

  const OfferRecord({
    required this.time,
    required this.source,
    required this.price,
    required this.pickupKm,
    required this.pickupMin,
    required this.tripKm,
    required this.tripMin,
    required this.totalKm,
    required this.totalMin,
    required this.rating,
    this.passengerTrips,
    this.passengerTripsPlus = false,
    this.passengerName,
    required this.perKm,
    required this.perHour,
    required this.score,
    required this.verdict,
    required this.overallStatus,
    required this.kmStatus,
    required this.hourStatus,
    required this.ratingStatus,
    this.badReason,
    this.matchedBlacklist,
    this.accepted = false,
    this.entryType = 'offer',
    this.manual = false,
    this.note,
    this.pickupAddress,
    this.dropoffAddress,
    this.pickupAddressRaw,
    this.dropoffAddressRaw,
    this.pickupAddressVia,
    this.dropoffAddressVia,
    this.pickupNoNumber = false,
    this.dropoffNoNumber = false,
    this.pickupPoint,
    this.dropoffPoint,
    this.pickupBairroCorreios,
    this.pickupBairroDiffers = false,
    this.dropoffBairroCorreios,
    this.dropoffBairroDiffers = false,
    this.reservation = false,
    this.acceptedAt,
    this.acceptedVia,
    this.arrivedAt,
    this.arrivedVia,
    this.canceledAt,
    this.canceledBy,
    this.offerPrice,
    this.listedPrice,
    this.tripStartedAt,
    this.tripStartedVia,
    this.tripEndedVia,
    this.tripEndedAt,
    this.travelStartAt,
    this.bidNotTakenAt,
    this.actualDurationMin,
    this.durationDiffMin,
    this.durationArrow,
    this.costPerKm,
    this.operatingCost,
    this.feePct = 0,
    this.feeFromOffer = false,
    this.feeBonus = 0,
    this.tip = 0,
    this.toll = 0,
    this.cancelFee = 0,
    double? netPrice,
  }) : _netPrice = netPrice;

  final int time;
  final String source;
  final double price;

  /// Taxa de serviço descontada pela plataforma (%): só o inDrive cobra sobre a tarifa do card; Uber e 99 já mostram
  /// o valor do motorista. [feeFromOffer] = a oferta mostrou a taxa (ex. "Pagamento do serviço 1%").
  final double feePct;
  final bool feeFromOffer;
  final double? _netPrice;

  /// Parte da taxa do inDrive paga pelo bônus (separado da carteira): o motorista fica com esse valor.
  final double feeBonus;

  /// Extra/gorjeta lançado pelo motorista: entra inteiro no ganho (sem taxa).
  final double tip;

  /// Pedágio pago pelo motorista: custo da corrida, sai do líquido (o bruto/ganho não muda).
  final double toll;

  /// Taxa de deslocamento paga pela plataforma na corrida CANCELADA (cancelamento julgado justo): conta nos ganhos.
  final double cancelFee;

  /// Valor pago ao motorista (tarifa − taxa da plataforma + extra/gorjeta). É o "ganho" nos relatórios.
  double get netPrice => _netPrice ?? price * (1 - feePct / 100) + feeBonus + tip;

  /// Taxa da plataforma sobre a tarifa (inteira, venha do bônus ou da carteira).
  double get feeValue => price * feePct / 100;

  /// Taxa que saiu do bolso do motorista (a que o bônus não pagou).
  double get feeOwn => (feeValue - feeBonus).clamp(0.0, double.infinity);
  final double pickupKm;
  final int pickupMin;
  final double tripKm;
  final int tripMin;
  final double totalKm;
  final int totalMin;
  final double? rating;

  /// "+999 corridas", "438 corridas", "1 corrida", "passageiro novo" (null se o card não mostrou).
  String? get passengerTripsLabel {
    final n = passengerTrips;
    if (n == null) return null;
    if (n == 0 && !passengerTripsPlus) return 'passageiro novo';
    return '${passengerTripsPlus ? '+' : ''}$n ${n == 1 && !passengerTripsPlus ? 'corrida' : 'corridas'}';
  }

  /// Corridas do passageiro lidas no card da oferta (null = não lido; 0 = passageiro novo).
  final int? passengerTrips;
  /// "+999 corridas": [passengerTrips] é o mínimo.
  final bool passengerTripsPlus;

  /// Nome do passageiro (PIN da 99, "Encontro com" da Uber, tela da corrida da inDrive); null se não lido.
  final String? passengerName;
  final double perKm;
  final double perHour;
  final int score;
  final String verdict; // ACCEPT | MAYBE | REJECT
  final String overallStatus; // BAD | REGULAR | GOOD | PURPLE
  final String kmStatus;
  final String hourStatus;
  final String ratingStatus;
  final String? badReason;
  final String? matchedBlacklist;
  final bool accepted;
  final String entryType; // 'offer' (lida da tela) | 'ride' (corrida manual) | 'bonus' (bônus da plataforma)
  final bool manual; // card criado manualmente pelo motorista
  final String? note; // observação / descrição do bônus
  final String? pickupAddress;
  final String? dropoffAddress;

  /// Leitura que não passou na regra do endereço (tipo de logradouro, nome e número, ou o nome de um lugar): o campo fica vazio e
  /// a tela avisa [addressUnread]. Só ajuda a preencher, na edição.
  final String? pickupAddressRaw;
  final String? dropoffAddressRaw;

  /// Quem escreveu o endereço: 'manual' (motorista), 'gps' (coordenada que o app da corrida mandou ao Waze ou Maps), 'detalhes'
  /// (tela de detalhes da corrida), 'lista' (lista da 99) ou null (oferta).
  final String? pickupAddressVia;
  final String? dropoffAddressVia;

  /// Rua sem número: a própria plataforma mostrou assim.
  final bool pickupNoNumber;
  final bool dropoffNoNumber;

  /// Coordenada exata que o app da corrida mandou ao GPS.
  final GeoPoint? pickupPoint;
  final GeoPoint? dropoffPoint;

  static const addressUnread = 'Endereço não lido';

  /// O app deveria ter lido o endereço deste card? Bônus e card feito pelo motorista não avisam.
  bool get readsAddress => !isBonus && !manual;

  /// Embarque ou destino para a tela: o endereço, [addressUnread], ou null quando não há o que dizer.
  String? addressLabel({required bool pickup}) {
    final a = (pickup ? pickupAddress : dropoffAddress)?.trim() ?? '';
    return a.isNotEmpty ? a : (readsAddress ? addressUnread : null);
  }

  /// "pelo GPS" ou "sem número"; null = nada a dizer.
  String? addressNote({required bool pickup}) {
    if ((pickup ? pickupAddress : dropoffAddress)?.trim().isEmpty ?? true) return null;
    if ((pickup ? pickupAddressVia : dropoffAddressVia) == 'gps') return 'pelo GPS';
    return (pickup ? pickupNoNumber : dropoffNoNumber) ? 'sem número' : null;
  }

  /// Bairro dos Correios (base de CEP) do embarque/destino; [pickupBairroDiffers] = a plataforma mostrou outro.
  final String? pickupBairroCorreios;
  final bool pickupBairroDiffers;
  final String? dropoffBairroCorreios;
  final bool dropoffBairroDiffers;
  bool get isBonus => entryType == 'bonus';
  final bool reservation; // reserva agendada (ex: Uber Descubra): registrada sem notificação
  final int? acceptedAt; // instante exato do aceite (clique em Aceitar / tela "a caminho")
  final String? acceptedVia; // 'clique' | 'tela' | 'manual'
  final int? arrivedAt; // chegada ao embarque ("Cheguei" / "Estou aqui")
  final int? canceledAt; // cancelamento da corrida
  final String? canceledBy; // 'motorista' | 'passageiro' | 'desconhecido' | 'manual'
  bool get isCanceled => canceledAt != null;
  /// Corrida CONCLUÍDA (definição do motorista): aceita E dada a ele pela plataforma — tem INÍCIO — e, no fim do
  /// trajeto, encerramento/pedido de avaliação (FIM); sem cancelamento. Aceita sem início pode ter ido para outro
  /// motorista: não conta. Cards feitos pelo motorista (manual ou print) valem pelo que ele informou.
  /// Única base dos ganhos e do filtro "Concluídas".
  bool get isCompleted => !isBonus && accepted && tripEndedAt != null && !isCanceled &&
      (tripStartedAt != null || manual || acceptedVia == 'print');

  /// R\$/hora corrigido pelo tempo real da corrida concluída (proporcional ao previsto ÷ real): o dobro do tempo
  /// dá metade do R\$/hora inicial; metade do tempo, o dobro.
  double? get realPerHour {
    final real = actualDurationMin ?? 0;
    if (!isCompleted || real <= 0 || totalMin <= 0 || perHour <= 0) return null;
    return perHour * totalMin / real;
  }

  /// Em andamento: iniciada, sem fim, sem cancelamento.
  bool get isInProgress => !isBonus && accepted && tripStartedAt != null && tripEndedAt == null && !isCanceled;
  final String? arrivedVia;
  final double? offerPrice; // valor original da oferta quando o valor combinado é outro (contra-oferta inDrive)
  final double? listedPrice; // 99: valor do card antes do valor final da plataforma (tela final ou "Ganhos aumentados")

  /// Valor estimado quando a plataforma pagou outro depois do fim; null sem ajuste. Fica riscado ao lado do pago.
  double? get adjustedFrom {
    final l = listedPrice;
    return l != null && l > 0 && (l - price).abs() >= 0.01 ? l : null;
  }
  final int? tripStartedAt; // instante do início da viagem (passageiro a bordo)
  final String? tripStartedVia; // 'clique' | 'tela'
  /// Como o fim foi visto: 'marcador 1º: "Cobrar pagamento"', 'editado', 'inferido: …'.
  final String? tripEndedVia;
  final int? tripEndedAt;

  /// Início do DESLOCAMENTO ao embarque (calculado na tela, não gravado): o aceite; na corrida aceita durante
  /// outra (de qualquer plataforma), o fim da anterior. Base da duração real e das horas em corrida.
  final int? travelStartAt;

  /// inDrive: contraproposta aceita que o passageiro não pegou (veio outra corrida): segue aceita, sem etapas.
  final int? bidNotTakenAt;
  final int? actualDurationMin;
  final int? durationDiffMin;
  final String? durationArrow; // UP (mais rápida) | DOWN (mais lenta) | EQUAL
  final double? costPerKm; // custo operacional por km no momento do registro (Settings → Custos do Veículo)
  final double? operatingCost; // custo operacional da corrida = deslocamento total × custo/km

  OfferRecord copyWith({
    int? time,
    String? source,
    double? price,
    double? pickupKm,
    int? pickupMin,
    double? tripKm,
    int? tripMin,
    double? totalKm,
    int? totalMin,
    double? rating,
    int? passengerTrips,
    bool? passengerTripsPlus,
    String? passengerName,
    double? perKm,
    double? perHour,
    int? score,
    String? verdict,
    String? overallStatus,
    String? kmStatus,
    String? hourStatus,
    String? ratingStatus,
    String? badReason,
    String? matchedBlacklist,
    bool? accepted,
    bool? reservation,
    int? acceptedAt,
    String? acceptedVia,
    int? tripStartedAt,
    String? tripStartedVia,
    String? tripEndedVia,
    int? tripEndedAt,
    int? travelStartAt,
    int? actualDurationMin,
    int? durationDiffMin,
    String? durationArrow,
    double? costPerKm,
    double? operatingCost,
  }) {
    return OfferRecord(
      time: time ?? this.time,
      source: source ?? this.source,
      price: price ?? this.price,
      pickupKm: pickupKm ?? this.pickupKm,
      pickupMin: pickupMin ?? this.pickupMin,
      tripKm: tripKm ?? this.tripKm,
      tripMin: tripMin ?? this.tripMin,
      totalKm: totalKm ?? this.totalKm,
      totalMin: totalMin ?? this.totalMin,
      rating: rating ?? this.rating,
      passengerTrips: passengerTrips ?? this.passengerTrips,
      passengerTripsPlus: passengerTripsPlus ?? this.passengerTripsPlus,
      passengerName: passengerName ?? this.passengerName,
      perKm: perKm ?? this.perKm,
      perHour: perHour ?? this.perHour,
      score: score ?? this.score,
      verdict: verdict ?? this.verdict,
      overallStatus: overallStatus ?? this.overallStatus,
      kmStatus: kmStatus ?? this.kmStatus,
      hourStatus: hourStatus ?? this.hourStatus,
      ratingStatus: ratingStatus ?? this.ratingStatus,
      badReason: badReason ?? this.badReason,
      matchedBlacklist: matchedBlacklist ?? this.matchedBlacklist,
      accepted: accepted ?? this.accepted,
      entryType: entryType,
      manual: manual,
      note: note,
      pickupAddress: pickupAddress,
      dropoffAddress: dropoffAddress,
      pickupAddressRaw: pickupAddressRaw,
      dropoffAddressRaw: dropoffAddressRaw,
      pickupAddressVia: pickupAddressVia,
      dropoffAddressVia: dropoffAddressVia,
      pickupNoNumber: pickupNoNumber,
      dropoffNoNumber: dropoffNoNumber,
      pickupPoint: pickupPoint,
      dropoffPoint: dropoffPoint,
      pickupBairroCorreios: pickupBairroCorreios,
      pickupBairroDiffers: pickupBairroDiffers,
      dropoffBairroCorreios: dropoffBairroCorreios,
      dropoffBairroDiffers: dropoffBairroDiffers,
      reservation: reservation ?? this.reservation,
      acceptedAt: acceptedAt ?? this.acceptedAt,
      acceptedVia: acceptedVia ?? this.acceptedVia,
      arrivedAt: arrivedAt,
      arrivedVia: arrivedVia,
      canceledAt: canceledAt,
      canceledBy: canceledBy,
      offerPrice: offerPrice,
      listedPrice: listedPrice,
      tripStartedAt: tripStartedAt ?? this.tripStartedAt,
      tripStartedVia: tripStartedVia ?? this.tripStartedVia,
      tripEndedVia: tripEndedVia ?? this.tripEndedVia,
      tripEndedAt: tripEndedAt ?? this.tripEndedAt,
      travelStartAt: travelStartAt ?? this.travelStartAt,
      bidNotTakenAt: bidNotTakenAt,
      actualDurationMin: actualDurationMin ?? this.actualDurationMin,
      durationDiffMin: durationDiffMin ?? this.durationDiffMin,
      durationArrow: durationArrow ?? this.durationArrow,
      costPerKm: costPerKm ?? this.costPerKm,
      operatingCost: operatingCost ?? this.operatingCost,
      feePct: feePct,
      feeFromOffer: feeFromOffer,
      feeBonus: feeBonus,
      tip: tip,
      toll: toll,
      cancelFee: cancelFee,
      netPrice: price == null ? _netPrice : null,
    );
  }

  factory OfferRecord.fromMap(Map<dynamic, dynamic> m) => OfferRecord(
        time: (m['time'] as num?)?.toInt() ?? DateTime.now().millisecondsSinceEpoch,
        source: (m['source'] as String?) ?? '',
        // Campo faltando não pode derrubar a lista inteira (24/11: card "PIN sem oferta" sem km/min sumia com o Histórico)
        price: (m['price'] as num?)?.toDouble() ?? 0.0,
        pickupKm: (m['pickupKm'] as num?)?.toDouble() ?? 0.0,
        pickupMin: (m['pickupMin'] as num?)?.toInt() ?? 0,
        tripKm: (m['tripKm'] as num?)?.toDouble() ?? 0.0,
        tripMin: (m['tripMin'] as num?)?.toInt() ?? 0,
        totalKm: (m['totalKm'] as num?)?.toDouble() ??
            (((m['pickupKm'] as num?) ?? 0).toDouble() + ((m['tripKm'] as num?) ?? 0).toDouble()),
        totalMin: (m['totalMin'] as num?)?.toInt() ??
            (((m['pickupMin'] as num?) ?? 0).toInt() + ((m['tripMin'] as num?) ?? 0).toInt()),
        rating: (m['rating'] as num?)?.toDouble(),
        passengerTrips: (m['passengerTrips'] as num?)?.toInt(),
        passengerTripsPlus: (m['passengerTripsPlus'] as bool?) ?? false,
        passengerName: (m['passengerName'] as String?)?.trim().isEmpty ?? true ? null : (m['passengerName'] as String).trim(),
        perKm: (m['perKm'] as num?)?.toDouble() ?? 0.0,
        perHour: (m['perHour'] as num?)?.toDouble() ?? 0.0,
        score: (m['score'] as num?)?.toInt() ?? 50,
        verdict: (m['verdict'] as String?) ?? 'REJECT',
        overallStatus: (m['overallStatus'] as String?) ?? 'REGULAR',
        kmStatus: (m['kmStatus'] as String?) ?? 'REGULAR',
        hourStatus: (m['hourStatus'] as String?) ?? 'REGULAR',
        ratingStatus: (m['ratingStatus'] as String?) ?? 'REGULAR',
        badReason: m['badReason'] as String?,
        matchedBlacklist: m['matchedBlacklist'] as String?,
        accepted: (m['accepted'] as bool?) ?? false,
        entryType: (m['entryType'] as String?) ?? 'offer',
        manual: (m['manual'] as bool?) ?? false,
        note: m['note'] as String?,
        pickupAddress: m['pickupAddress'] as String?,
        dropoffAddress: m['dropoffAddress'] as String?,
        pickupAddressRaw: m['pickupAddressRaw'] as String?,
        dropoffAddressRaw: m['dropoffAddressRaw'] as String?,
        pickupAddressVia: m['pickupAddressVia'] as String?,
        dropoffAddressVia: m['dropoffAddressVia'] as String?,
        pickupNoNumber: (m['pickupNoNumber'] as bool?) ?? false,
        dropoffNoNumber: (m['dropoffNoNumber'] as bool?) ?? false,
        pickupPoint: GeoPoint.of(m['pickupLat'], m['pickupLng']),
        dropoffPoint: GeoPoint.of(m['dropoffLat'], m['dropoffLng']),
        pickupBairroCorreios: (m['pickupBairroCorreios'] as String?)?.trim().isEmpty ?? true
            ? null
            : (m['pickupBairroCorreios'] as String).trim(),
        pickupBairroDiffers: (m['pickupBairroDiffers'] as bool?) ?? false,
        dropoffBairroCorreios: (m['dropoffBairroCorreios'] as String?)?.trim().isEmpty ?? true
            ? null
            : (m['dropoffBairroCorreios'] as String).trim(),
        dropoffBairroDiffers: (m['dropoffBairroDiffers'] as bool?) ?? false,
        reservation: (m['reservation'] as bool?) ?? false,
        acceptedAt: (m['acceptedAt'] as num?)?.toInt(),
        acceptedVia: m['acceptedVia'] as String?,
        arrivedAt: (m['arrivedAt'] as num?)?.toInt(),
        canceledAt: (m['canceledAt'] as num?)?.toInt(),
        canceledBy: m['canceledBy'] as String?,
        arrivedVia: m['arrivedVia'] as String?,
        offerPrice: (m['offerPrice'] as num?)?.toDouble(),
        listedPrice: (m['listedPrice'] as num?)?.toDouble(),
        tripStartedAt: (m['tripStartedAt'] as num?)?.toInt(),
        tripStartedVia: m['tripStartedVia'] as String?,
        tripEndedVia: m['tripEndedVia'] as String?,
        tripEndedAt: (m['tripEndedAt'] as num?)?.toInt(),
        bidNotTakenAt: (m['bidNotTakenAt'] as num?)?.toInt(),
        actualDurationMin: (m['actualDurationMin'] as num?)?.toInt(),
        durationDiffMin: (m['durationDiffMin'] as num?)?.toInt(),
        durationArrow: m['durationArrow'] as String?,
        costPerKm: (m['costPerKm'] as num?)?.toDouble(),
        operatingCost: (m['operatingCost'] as num?)?.toDouble(),
        feePct: (m['feePct'] as num?)?.toDouble() ?? 0,
        feeFromOffer: (m['feeFromOffer'] as bool?) ?? false,
        feeBonus: (m['feeBonus'] as num?)?.toDouble() ?? 0,
        tip: (m['tip'] as num?)?.toDouble() ?? 0,
        toll: (m['toll'] as num?)?.toDouble() ?? 0,
        cancelFee: (m['cancelFee'] as num?)?.toDouble() ?? 0,
        netPrice: (m['netPrice'] as num?)?.toDouble(),
      );
}

class Native {
  static const _channel = MethodChannel('ai.gcodeflow/native');

  static Future<bool> isAccessibilityEnabled() async =>
      (await _channel.invokeMethod<bool>('isAccessibilityEnabled')) ?? false;

  static Future<void> openAccessibilitySettings() =>
      _channel.invokeMethod('openAccessibilitySettings');

  static Future<bool> toggleAccepted(int time) async {
    final res = await _channel.invokeMethod<bool>('toggleAccepted', {'time': time});
    return res ?? false;
  }

  static Future<bool> deleteHistoryItem(int time) async {
    final res = await _channel.invokeMethod<bool>('deleteHistoryItem', {'time': time});
    return res ?? false;
  }

  /// Exclusão em lote (seleção no Histórico). Retorna quantos cards saíram.
  static Future<int> deleteHistoryItems(List<int> times) async {
    if (times.isEmpty) return 0;
    final res = await _channel.invokeMethod<int>('deleteHistoryItems', {'times': times});
    return res ?? 0;
  }

  /// Card do histórico mostra o nº de corridas do passageiro (ajuste do Semáforo): atualizado ao ler/salvar os ajustes.
  static final ValueNotifier<bool> showPassengerTrips = ValueNotifier(true);

  static Future<AppSettings> getSettings() async {
    final m = await _channel.invokeMethod<Map<dynamic, dynamic>>('getSettings');
    final s = m == null ? const AppSettings() : AppSettings.fromMap(m);
    showPassengerTrips.value = s.showPassengerTrips;
    return s;
  }

  static Future<void> saveSettings(AppSettings s) {
    showPassengerTrips.value = s.showPassengerTrips;
    return _channel.invokeMethod('saveSettings', s.toMap());
  }

  /// Câmera de segurança do interior: pede câmera/microfone (1ª vez) e começa a gravar em segundo plano.
  /// Retorna {ok, message, audio}.
  static Future<Map<String, dynamic>> securityCameraStart() async {
    final m = await _channel.invokeMethod<Map<dynamic, dynamic>>('securityCameraStart');
    return Map<String, dynamic>.from(m ?? const {'ok': false, 'message': 'Sem resposta do aparelho'});
  }

  static Future<void> securityCameraStop() => _channel.invokeMethod('securityCameraStop');

  /// Marcadores de corrida padrão (regras de hoje escritas como marcadores), em JSON.
  static Future<String> rideMarkerDefaults() async =>
      await _channel.invokeMethod<String>('rideMarkerDefaults') ?? '{}';

  /// {running, since, file, error, folder}
  static Future<Map<String, dynamic>> securityCameraStatus() async {
    final m = await _channel.invokeMethod<Map<dynamic, dynamic>>('securityCameraStatus');
    return Map<String, dynamic>.from(m ?? const {});
  }

  static Future<Map<dynamic, dynamic>> testOverlay({
    String source = 'inDrive',
    double price = 17.0,
    double totalKm = 10.2,
    int totalMin = 23,
    double rating = 5.0,
    List<String> rawTexts = const [],
  }) async {
    final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('testOverlay', {
      'source': source,
      'price': price,
      'totalKm': totalKm,
      'totalMin': totalMin,
      'rating': rating,
      'rawTexts': rawTexts,
    });
    return res ?? {};
  }

  static Future<Map<String, dynamic>> analyzeScreenshot() async {
    final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('analyzeScreenshot');
    if (res == null) return {'success': false, 'message': 'Operação cancelada.'};
    return res.map((k, v) => MapEntry(k.toString(), v));
  }

  static Future<Map<String, dynamic>> pickStorageFolder() async {
    try {
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('pickStorageFolder');
      if (res == null) return {'success': false, 'message': 'Operação cancelada.'};
      return res.map((k, v) => MapEntry(k.toString(), v));
    } catch (e) {
      return {'success': false, 'message': 'Erro ao chamar seletor nativo: $e'};
    }
  }

  static Future<void> resetStorageFolder() async {
    try {
      await _channel.invokeMethod('resetStorageFolder');
    } catch (_) {}
  }

  /// Completar card: escolhe 1 ou 2 prints da tela de DETALHES (abre em DCIM/Screenshots) e devolve os campos
  /// lidos já juntados (o 1º print manda, o 2º preenche o que faltou).
  static Future<Map<String, dynamic>?> pickTripPrints() async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('pickTripPrints');
    return r?.map((k, v) => MapEntry(k.toString(), v));
  }

  /// Conferência com a lista da 99: prints escolhidos juntos (vazio = nenhum).
  static Future<List<String>> pickListPrints() async =>
      (await _channel.invokeMethod<List<dynamic>>('pickListPrints') ?? const []).cast<String>();

  /// Lê um print da lista: {ok, rides, page} ou {ok: false, message}.
  static Future<Map<String, dynamic>> readListPrint(String uri) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('readListPrint', {'uri': uri});
    return r?.map((k, v) => MapEntry(k.toString(), v)) ?? const {'ok': false};
  }

  /// Prints lidos ([pages]) contra o histórico. Não grava nada.
  static Future<Map<dynamic, dynamic>> reviewList99(List<String> pages) async =>
      await _channel.invokeMethod<Map<dynamic, dynamic>>('reviewList99', {'pages': pages}) ?? const {};

  /// Grava o que o motorista aceitou: (cards alterados, cards criados).
  static Future<(int, int)> applyList99(List<Map<String, dynamic>> items) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('applyList99', {'items': items});
    return ((r?['changed'] as num?)?.toInt() ?? 0, (r?['created'] as num?)?.toInt() ?? 0);
  }

  /// Desfaz a última conferência: (cards desfeitos, cards que mudaram depois e ficaram); null = nada a desfazer.
  static Future<(int, int)?> undoList99() async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('undoList99');
    return r == null ? null : ((r['undone'] as num?)?.toInt() ?? 0, (r['kept'] as num?)?.toInt() ?? 0);
  }

  /// Endereço digitado pela regra do app: [ok] com tipo de logradouro, nome e número, ou o nome de um lugar.
  static Future<({String text, bool ok})> checkAddress(String text) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('checkAddress', {'text': text});
    return (text: (r?['text'] as String?) ?? text, ok: r?['ok'] == true);
  }

  /// Caminho reverso: escolhe o print dos detalhes de uma corrida e devolve os campos lidos (ou null).
  static Future<Map<String, dynamic>?> importTripImage() async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('importTripImage');
    return r?.map((k, v) => MapEntry(k.toString(), v));
  }

  /// Grava uma linha no diário de diagnóstico do app (files/diag.log).
  static Future<void> diagLog(String tag, String message) async {
    try {
      await _channel.invokeMethod('diagLog', {'tag': tag, 'message': message});
    } catch (_) {}
  }

  /// Salva um texto em Downloads/Amigão. Retorna o caminho exibível ou null.
  static Future<String?> saveTextFile(String fileName, String content) async {
    try {
      return await _channel.invokeMethod<String>('saveTextFile', {'name': fileName, 'content': content});
    } catch (_) {
      return null;
    }
  }

  /// Fala o aviso de exemplo (Ajustes → Avisos por voz → "Ouvir exemplo").
  static Future<void> speakTest() async {
    try {
      await _channel.invokeMethod('speakTest');
    } catch (_) {}
  }

  /// Abre o compartilhamento do Android com a imagem PNG (WhatsApp, e-mail, Drive…). False se não abriu.
  static Future<bool> shareImage(Uint8List png, String fileName, String subject) async {
    try {
      return await _channel
              .invokeMethod<bool>('shareImage', {'bytes': png, 'name': fileName, 'subject': subject}) ??
          false;
    } catch (_) {
      return false;
    }
  }

  /// Salva a imagem PNG em Imagens/Amigão (aparece na galeria). Retorna o caminho ou null se falhou.
  static Future<String?> saveImage(Uint8List png, String fileName) async {
    try {
      return await _channel.invokeMethod<String>('saveImage', {'bytes': png, 'name': fileName});
    } catch (_) {
      return null;
    }
  }

  /// Cria um card manual no histórico. [data]['type']: 'ride' (corrida) ou 'bonus' (bônus da plataforma).
  static Future<int?> addManualHistoryEntry(Map<String, dynamic> data) async {
    final res = await _channel.invokeMethod<num>('addManualHistoryEntry', data);
    return res?.toInt();
  }

  /// Marca/desmarca manualmente uma corrida como cancelada. Retorna o novo estado.
  static Future<bool> toggleCanceled(int time) async {
    final res = await _channel.invokeMethod<bool>('toggleCanceled', {'time': time});
    return res ?? false;
  }

  // ---------------------------------------------------------------- ligação com o outro aparelho

  /// Botão de mapa: o nativo decide onde abrir (celular ligado ou este aparelho, conforme as Settings).
  static Future<({bool success, String message})> openMap(String address) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('openMap', {'address': address});
    return (success: (r?['success'] as bool?) ?? false, message: (r?['message'] as String?) ?? '');
  }

  /// Envia um endereço ao OUTRO aparelho: action 'navigate' (GPS padrão) ou 'map' (mapa/Street View).
  static Future<({bool success, String message})> linkSend(String action, String address) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('linkSend', {'action': action, 'address': address});
    return (success: (r?['success'] as bool?) ?? false, message: (r?['message'] as String?) ?? 'Falha no envio');
  }

  /// Procura o outro aparelho na rede e informa qual é.
  static Future<({bool success, String message})> linkTest() async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('linkTest');
    return (success: (r?['success'] as bool?) ?? false, message: (r?['message'] as String?) ?? 'Falha');
  }

  /// Abre neste aparelho: 'navigate' (GPS padrão) ou 'map'.
  static Future<bool> openLocal(String action, String address) async =>
      (await _channel.invokeMethod<bool>('openLocal', {'action': action, 'address': address})) ?? false;

  /// Ruas dentro do contorno pelo localizador de endereços do Android: lista de {street, city}.
  static Future<List<Map<String, String>>> streetsInContour(List<List<double>> points) async {
    final l = await _channel.invokeMethod<List<dynamic>>('streetsInContour', {'points': points}) ?? const [];
    return l
        .whereType<Map>()
        .map((m) => {'street': '${m['street'] ?? ''}', 'city': '${m['city'] ?? ''}', 'neighborhood': '${m['neighborhood'] ?? ''}'})
        .where((m) => m['street']!.isNotEmpty)
        .toList();
  }

  /// Edita um card do histórico (recalcula R\$/km, R\$/hora e semáforo).
  static Future<bool> updateHistoryItem(int time, Map<String, dynamic> data) async =>
      (await _channel.invokeMethod<bool>('updateHistoryItem', {'time': time, 'data': data})) ?? false;

  static Future<List<OfferRecord>> getHistory() async {
    final l = await _channel.invokeMethod<List<dynamic>>('getHistory') ?? const [];
    // Um card com defeito é pulado (e registrado no diário), nunca esvazia o Histórico inteiro
    final out = <OfferRecord>[];
    for (final e in l) {
      try {
        out.add(OfferRecord.fromMap(e as Map<dynamic, dynamic>));
      } catch (err) {
        try {
          await _channel.invokeMethod('diagLog', {'tag': 'HISTORICO', 'message': 'card ilegível pulado na tela: ${(e as Map)['time']} ($err)'});
        } catch (_) {}
      }
    }
    // Duração real do deslocamento ao embarque até o fim (sem gravar nada)
    return withTravelStarts(out);
  }

  static Future<Map<String, dynamic>> getAppVersion() async {
    try {
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('getAppVersion');
      if (res != null) {
        return res.map((k, v) => MapEntry(k.toString(), v));
      }
    } catch (_) {}
    return {
      'versionName': '1.3.7',
      'versionCode': 16,
      'versionDisplay': 'v1.3.7 (16)',
    };
  }

  /// Apaga todos os cards (neste aparelho e, pela sincronização, no outro). Devolve quantos saíram.
  /// Ganhos guardados no "Limpar histórico" (relatório do mês): somados ao histórico, sem repetir o mesmo card.
  static Future<List<OfferRecord>> earningsArchive() async {
    final raw = await _channel.invokeMethod<List<dynamic>>('earningsArchive') ?? const [];
    final out = <OfferRecord>[];
    for (final e in raw) {
      try {
        out.add(OfferRecord.fromMap(e as Map<dynamic, dynamic>));
      } catch (_) {}
    }
    return out;
  }

  static Future<int> clearHistory() async => (await _channel.invokeMethod<int>('clearHistory')) ?? 0;

  /// Últimos valores usados nos campos variáveis dos prompts: {"litro":"6,19","km/l":"11"}.
  static Future<String?> getAppTheme() async {
    try {
      return await _channel.invokeMethod<String>('getAppTheme');
    } catch (_) {
      return null;
    }
  }

  static Future<void> setAppTheme(String name) async {
    try {
      await _channel.invokeMethod('setAppTheme', {'name': name});
    } catch (_) {}
  }

  static Future<Map<String, String>> getPromptVars() async {
    try {
      final raw = await _channel.invokeMethod<String>('getPromptVars') ?? '{}';
      return (jsonDecode(raw) as Map).map((k, v) => MapEntry(k.toString(), v.toString()));
    } catch (_) {
      return {};
    }
  }

  static Future<void> savePromptVars(Map<String, String> vars) async {
    try {
      await _channel.invokeMethod('savePromptVars', {'json': jsonEncode(vars)});
    } catch (_) {}
  }

  static Future<List<String>> getSavedPrompts() async {
    try {
      final res = await _channel.invokeMethod<List<dynamic>>('getSavedPrompts');
      return res?.map((e) => e.toString()).toList() ?? const [];
    } catch (_) {
      return const [];
    }
  }

  static Future<bool> savePrompt(String prompt) async {
    try {
      final res = await _channel.invokeMethod<bool>('savePrompt', {'prompt': prompt});
      return res ?? false;
    } catch (_) {
      return false;
    }
  }

  static Future<bool> deleteSavedPrompt(String prompt) async {
    try {
      final res = await _channel.invokeMethod<bool>('deleteSavedPrompt', {'prompt': prompt});
      return res ?? false;
    } catch (_) {
      return false;
    }
  }

  // ---- Conta Google e backup no Drive (pasta oculta do app: só o Amigão vê esses arquivos)
  static Future<String?> googleEmail() async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('googleStatus');
      return r?['email'] as String?;
    } catch (_) {
      return null;
    }
  }

  static Future<Map<String, dynamic>> googleSignIn() async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('googleSignIn');
      return r?.map((k, v) => MapEntry(k.toString(), v)) ?? {'success': false};
    } catch (e) {
      return {'success': false, 'message': '$e'};
    }
  }

  static Future<void> googleSignOut() async {
    try {
      await _channel.invokeMethod('googleSignOut');
    } catch (_) {}
  }

  /// [kind]: 'geral' (sem histórico) ou 'historico'.
  static Future<Map<String, dynamic>> driveBackup(String kind) async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('driveBackup', {'kind': kind});
      return r?.map((k, v) => MapEntry(k.toString(), v)) ?? {'success': false};
    } catch (e) {
      return {'success': false, 'message': '$e'};
    }
  }

  static Future<Map<String, dynamic>> driveRestore(String kind) async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('driveRestore', {'kind': kind});
      return r?.map((k, v) => MapEntry(k.toString(), v)) ?? {'success': false};
    } catch (e) {
      return {'success': false, 'message': '$e'};
    }
  }

  /// Backup em arquivo, aberto no menu de compartilhar ("Salvar no Drive" = sua conta Google).
  /// [kind]: 'geral' (configurações, mapas, prompts — sem histórico), 'historico' ou 'completo'.
  static Future<Map<String, dynamic>> exportBackup({String kind = 'completo'}) async {
    try {
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('exportBackup', {'kind': kind});
      if (res != null) {
        return res.map((k, v) => MapEntry(k.toString(), v));
      }
    } catch (e) {
      return {'success': false, 'message': 'Erro ao exportar: $e'};
    }
    return {'success': false, 'message': 'Falha na exportação.'};
  }

  static Future<Map<String, dynamic>> pickBackupFile() async {
    try {
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('pickBackupFile');
      if (res != null) {
        return res.map((k, v) => MapEntry(k.toString(), v));
      }
    } catch (e) {
      return {'success': false, 'message': 'Erro ao selecionar: $e'};
    }
    return {'success': false, 'message': 'Operação cancelada.'};
  }

  static Future<Map<String, dynamic>> restoreBackup(String json) async {
    try {
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('restoreBackup', {'json': json});
      if (res != null) {
        return res.map((k, v) => MapEntry(k.toString(), v));
      }
    } catch (e) {
      return {'success': false, 'message': 'Erro ao restaurar: $e'};
    }
    return {'success': false, 'message': 'Falha na restauração.'};
  }

  static Future<Map<String, dynamic>> startSpeechInput() async {
    try {
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('startSpeechInput');
      if (res != null) {
        return res.map((k, v) => MapEntry(k.toString(), v));
      }
    } catch (e) {
      return {'success': false, 'message': 'Erro no reconhecimento de voz: $e'};
    }
    return {'success': false, 'message': 'Operação cancelada.'};
  }

  static Future<Map<String, dynamic>> pickAttachment() async {
    try {
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('pickAttachment');
      if (res != null) {
        return res.map((k, v) => MapEntry(k.toString(), v));
      }
    } catch (e) {
      return {'success': false, 'message': 'Erro ao anexar arquivo: $e'};
    }
    return {'success': false, 'message': 'Operação cancelada.'};
  }

  static Future<String?> getLocalIp() async {
    try {
      final res = await _channel.invokeMethod<String>('getLocalIp');
      return res;
    } catch (_) {
      return null;
    }
  }

  /// Histórico em tempo real: {pushAt, localAt, device, via} (último envio confirmado e última mudança daqui).
  /// Marca da interface guardada só neste aparelho (ex.: dica que aparece uma vez).
  static Future<bool> uiFlag(String name) async {
    try {
      return (await _channel.invokeMethod<bool>('uiFlag', {'name': name})) ?? false;
    } catch (_) {
      return false;
    }
  }

  static Future<void> setUiFlag(String name, [bool value = true]) async {
    try {
      await _channel.invokeMethod('setUiFlag', {'name': name, 'value': value});
    } catch (_) {}
  }

  /// Carteira do inDrive (saldo pré-pago): null se o canal nativo não respondeu.
  static Future<InDriveWalletStatus?> inDriveWallet() async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('inDriveWallet');
      return r == null ? null : InDriveWalletStatus.fromMap(r);
    } catch (_) {
      return null;
    }
  }

  /// Saldo que a carteira do inDrive mostra agora (primeira vez ou correção).
  static Future<InDriveWalletStatus?> setInDriveBalance(double amount) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('setInDriveBalance', {'amount': amount});
    return r == null ? null : InDriveWalletStatus.fromMap(r);
  }

  /// Recarga feita na carteira do inDrive.
  static Future<InDriveWalletStatus?> addInDriveRecharge(double amount) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('addInDriveRecharge', {'amount': amount});
    return r == null ? null : InDriveWalletStatus.fromMap(r);
  }

  /// Bônus que o inDrive mostra agora (separado da carteira; paga as taxas primeiro). Zero = acabou.
  static Future<InDriveWalletStatus?> setInDriveBonus(double amount) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('setInDriveBonus', {'amount': amount});
    return r == null ? null : InDriveWalletStatus.fromMap(r);
  }

  /// Abastecimentos: litros, km/l de cada um e média geral.
  static Future<FuelLogStatus?> fuelLog() async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('fuelLog');
      return r == null ? null : FuelLogStatus.fromMap(r);
    } catch (_) {
      return null;
    }
  }

  /// Novo abastecimento: km do odômetro parcial, valor pago, preço por unidade e a energia (gasolina, gnv, eletrico…).
  static Future<FuelLogStatus?> addFuelEntry(
      {required double km, required double amount, required double price, required String fuel}) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'addFuelEntry', {'km': km, 'amount': amount, 'price': price, 'fuel': fuel});
    return r == null ? null : FuelLogStatus.fromMap(r);
  }

  /// Corrige um abastecimento lançado errado.
  static Future<FuelLogStatus?> editFuelEntry(int id,
      {required double km, required double amount, required double price, required String fuel}) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'editFuelEntry', {'id': id, 'km': km, 'amount': amount, 'price': price, 'fuel': fuel});
    return r == null ? null : FuelLogStatus.fromMap(r);
  }

  /// Apaga um abastecimento (ou desfaz a exclusão com [deleted] = false).
  static Future<FuelLogStatus?> deleteFuelEntry(int id, {bool deleted = true}) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('deleteFuelEntry', {'id': id, 'deleted': deleted});
    return r == null ? null : FuelLogStatus.fromMap(r);
  }

  /// Leituras do odômetro parcial do turno (informadas no Assistente), da mais antiga à mais nova.
  static Future<List<OdometerReading>> odometerLog() async {
    try {
      final r = await _channel.invokeMethod<List<dynamic>>('odometerLog');
      return [for (final e in r ?? const []) OdometerReading.fromMap(e as Map)];
    } catch (_) {
      return const [];
    }
  }

  /// [at]: hora da leitura (ex.: fim de um turno que já acabou); sem ela, agora.
  static Future<List<OdometerReading>> addOdometer(double km, {DateTime? at, bool start = false}) async {
    final r = await _channel.invokeMethod<List<dynamic>>('addOdometer',
        {'km': km, if (at != null) 'at': at.millisecondsSinceEpoch, if (start) 'kind': 'start'});
    return [for (final e in r ?? const []) OdometerReading.fromMap(e as Map)];
  }

  /// Hora de chegada da navegação (notificação do Waze/Google Maps, deste aparelho ou do outro); null sem navegação.
  static Future<NavEtaInfo?> navEta() async {
    try {
      final m = await _channel.invokeMethod<Map<dynamic, dynamic>>('navEta');
      return m == null ? null : NavEtaInfo.fromMap(m);
    } catch (_) {
      return null;
    }
  }

  /// "Acesso a notificações" liberado para o Amigão (sem ele, a corrida em andamento usa a previsão da oferta).
  static Future<bool> navEtaAccess() async {
    try {
      return await _channel.invokeMethod<bool>('navEtaAccess') ?? false;
    } catch (_) {
      return false;
    }
  }

  /// Abre a tela do Android que libera o acesso a notificações para o Amigão.
  static Future<bool> openNavEtaAccess() async => await _channel.invokeMethod<bool>('openNavEtaAccess') ?? false;

  /// Km de carro do [from] até o [to] (Geocoder do Android + rota do OpenStreetMap). A coordenada exata ([fromAt], [toAt]), quando
  /// o app da corrida a mandou ao GPS, vale no lugar do endereço procurado. Falha → [RouteError].
  static Future<RouteInfo> routeDistance(String from, String to, {GeoPoint? fromAt, GeoPoint? toAt}) async {
    final m = await _channel.invokeMethod<Map<dynamic, dynamic>>('routeDistance', {
      'from': from,
      'to': to,
      if (fromAt != null) ...{'fromLat': fromAt.lat, 'fromLng': fromAt.lng},
      if (toAt != null) ...{'toLat': toAt.lat, 'toLng': toAt.lng},
    });
    if (m == null || m['ok'] != true) {
      throw RouteError((m?['code'] as String?) ?? 'error',
          (m?['message'] as String?)?.trim().isNotEmpty == true ? m!['message'] as String : 'Não foi possível calcular a rota agora.');
    }
    return RouteInfo(
      km: (m['km'] as num).toDouble(),
      min: (m['min'] as num?)?.toInt() ?? 0,
      from: (m['from'] as String?) ?? from,
      to: (m['to'] as String?) ?? to,
    );
  }

  static Future<List<OdometerReading>> deleteOdometer(int id, {bool deleted = true}) async {
    final r = await _channel.invokeMethod<List<dynamic>>('deleteOdometer', {'id': id, 'deleted': deleted});
    return [for (final e in r ?? const []) OdometerReading.fromMap(e as Map)];
  }

  /// Ruas que o Amigão sugere para o mapa de risco (bairro dos Correios é do mapa) e esperam a aprovação.
  static Future<List<RiskPending>> riskPending() async {
    final r = await _channel.invokeMethod<List<dynamic>>('riskPending');
    return [for (final m in (r ?? const [])) RiskPending.fromMap(m as Map<dynamic, dynamic>)];
  }

  /// Aprova (entra no mapa) ou recusa (não volta a ser sugerida) uma rua pendente; retorna quantas ainda esperam.
  static Future<int> riskDecide(String id, {required bool approve}) async {
    final r = await _channel.invokeMethod<int>('riskDecide', {'id': id, 'approve': approve});
    return r ?? 0;
  }

  /// Campanha da 99 por fases: configuração e, se é hoje, o andamento.
  static Future<Campaign99Status?> campaign99() async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('campaign99');
      return r == null ? null : Campaign99Status.fromMap(r);
    } catch (_) {
      return null;
    }
  }

  /// Salva a campanha (null desliga).
  static Future<Campaign99Status?> setCampaign99(Campaign99Config? c) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'setCampaign99', {'config': c == null ? null : jsonEncode(c.toJson())});
    return r == null ? null : Campaign99Status.fromMap(r);
  }

  /// Campanha do inDrive por período (bônus na carteira no dia seguinte).
  static Future<InDriveCampaignStatus?> inDriveCampaign() async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('inDriveCampaign');
      return r == null ? null : InDriveCampaignStatus.fromMap(r);
    } catch (_) {
      return null;
    }
  }

  static Future<InDriveCampaignStatus?> setInDriveCampaign(InDriveCampaignConfig? c) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'setInDriveCampaign', {'config': c == null ? null : jsonEncode(c.toJson())});
    return r == null ? null : InDriveCampaignStatus.fromMap(r);
  }

  /// Missões da Uber (a atual e as próximas já escolhidas).
  static Future<UberMissionsStatus?> uberMissions() async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('uberMissions');
      return r == null ? null : UberMissionsStatus.fromMap(r);
    } catch (_) {
      return null;
    }
  }

  static Future<UberMissionsStatus?> setUberMissions(List<UberMission> missions) async {
    final r = await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'setUberMissions', {'missions': jsonEncode([for (final m in missions) m.toJson()])});
    return r == null ? null : UberMissionsStatus.fromMap(r);
  }

  static Future<Map<String, dynamic>> historyPushStatus() async {
    try {
      final r = await _channel.invokeMethod<Map<dynamic, dynamic>>('historyPushStatus');
      return Map<String, dynamic>.from(r ?? const {});
    } catch (_) {
      return const {};
    }
  }

  static Future<Map<String, dynamic>> syncHistory({String? method, String? peerIp}) async {
    try {
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('syncHistory', {
        if (method != null) 'method': method,
        if (peerIp != null) 'peerIp': peerIp,
      });
      if (res != null) {
        return res.map((k, v) => MapEntry(k.toString(), v));
      }
    } catch (e) {
      return {'success': false, 'message': 'Erro na sincronização: $e'};
    }
    return {'success': false, 'message': 'Falha na comunicação de sincronização.'};
  }
}
/// github


/// Carteira do inDrive: saldo estimado (saldo informado + recargas − taxas das corridas aceitas e concluídas) e o
/// bônus, separado da carteira, que paga as taxas primeiro.
class InDriveWalletStatus {
  const InDriveWalletStatus({
    required this.configured,
    required this.balance,
    required this.projected,
    this.reserved = 0,
    this.bonus = 0,
    this.reservedFromBonus = 0,
    this.lastRechargeAmount,
    this.lastRechargeAt,
  });

  /// O motorista já informou o saldo uma vez (sem isso, nada aparece).
  final bool configured;

  /// Saldo agora (já sem as taxas das corridas aceitas e ainda abertas).
  final double balance;

  /// Saldo com mais uma oferta (igual a [balance] quando não há oferta).
  final double projected;

  /// Taxas já descontadas no aceite de corridas ainda abertas (voltam se a corrida for cancelada).
  final double reserved;

  /// Bônus que resta (só paga taxa; enquanto houver, a carteira não muda). Já sem as taxas reservadas que ele cobre.
  final double bonus;

  /// Quanto de [reserved] sai do bônus (o resto sai da carteira).
  final double reservedFromBonus;
  final double? lastRechargeAmount;
  final DateTime? lastRechargeAt;

  factory InDriveWalletStatus.fromMap(Map<dynamic, dynamic> m) {
    final at = (m['lastRechargeAt'] as num?)?.toInt();
    return InDriveWalletStatus(
      configured: m['configured'] == true,
      balance: (m['balance'] as num?)?.toDouble() ?? 0,
      projected: (m['projected'] as num?)?.toDouble() ?? 0,
      reserved: (m['reserved'] as num?)?.toDouble() ?? 0,
      bonus: (m['bonus'] as num?)?.toDouble() ?? 0,
      reservedFromBonus: (m['reservedFromBonus'] as num?)?.toDouble() ?? 0,
      lastRechargeAmount: (m['lastRechargeAmount'] as num?)?.toDouble(),
      lastRechargeAt: at == null || at <= 0 ? null : DateTime.fromMillisecondsSinceEpoch(at),
    );
  }
}

/// Um abastecimento: odômetro parcial, valor pago, preço por unidade, unidades (litros, m³, kWh), rendimento e a
/// média acumulada da energia dele até ali.
class FuelEntry {
  const FuelEntry({
    required this.id,
    required this.fuel,
    required this.km,
    required this.amount,
    required this.price,
    required this.liters,
    required this.kmPerLiter,
    required this.average,
  });
  final int id;
  final String fuel; // gasolina | etanol | diesel | gnv | eletrico
  final double km, amount, price, liters, kmPerLiter, average;
  DateTime get at => DateTime.fromMillisecondsSinceEpoch(id);

  factory FuelEntry.fromMap(Map<dynamic, dynamic> m) {
    double d(String k) => (m[k] as num?)?.toDouble() ?? 0;
    return FuelEntry(
      id: (m['id'] as num).toInt(),
      fuel: (m['fuel'] as String?) ?? 'gasolina',
      km: d('km'),
      amount: d('amount'),
      price: d('price'),
      liters: d('liters'),
      kmPerLiter: d('kmPerLiter'),
      average: d('average'),
    );
  }
}

/// Resumo de uma energia: média (soma dos km ÷ soma das unidades), totais e quantidade.
class FuelSummary {
  const FuelSummary({this.average = 0, this.totalKm = 0, this.totalLiters = 0, this.count = 0});
  final double average, totalKm, totalLiters;
  final int count;
}

/// Registro de abastecimentos (do mais antigo ao mais novo) e o resumo de cada energia.
class FuelLogStatus {
  const FuelLogStatus({this.entries = const [], this.byFuel = const {}});
  final List<FuelEntry> entries;
  final Map<String, FuelSummary> byFuel;

  List<FuelEntry> entriesOf(String fuel) => [for (final e in entries) if (e.fuel == fuel) e];
  double? averageOf(String fuel) => byFuel[fuel]?.average;

  factory FuelLogStatus.fromMap(Map<dynamic, dynamic> m) {
    final bf = <String, FuelSummary>{};
    final raw = m['byFuel'];
    if (raw is Map) {
      raw.forEach((k, v) {
        if (v is! Map) return;
        double d(String key) => (v[key] as num?)?.toDouble() ?? 0;
        bf[k.toString()] = FuelSummary(
            average: d('average'), totalKm: d('totalKm'), totalLiters: d('totalLiters'), count: (v['count'] as num?)?.toInt() ?? 0);
      });
    }
    return FuelLogStatus(
      entries: [for (final e in (m['entries'] as List? ?? const [])) FuelEntry.fromMap(e as Map)],
      byFuel: bf,
    );
  }
}

/// Hora de chegada lida da navegação: [etaAt] lida em [at] (ms), do [app] ("Waze"/"Google Maps"); [peer] = veio do
/// outro aparelho (o Waze roda no celular e o Início pode estar no tablet).
class NavEtaInfo {
  const NavEtaInfo({required this.etaAt, required this.at, this.app = 'Waze', this.how = '', this.remainingKm, this.peer = false});
  final int etaAt;
  final int at;
  final String app;
  final String how;
  final double? remainingKm;
  final bool peer;
  DateTime get eta => DateTime.fromMillisecondsSinceEpoch(etaAt);
  factory NavEtaInfo.fromMap(Map<dynamic, dynamic> m) => NavEtaInfo(
        etaAt: (m['etaAt'] as num).toInt(),
        at: (m['at'] as num).toInt(),
        app: (m['app'] as String?) ?? 'Waze',
        how: (m['how'] as String?) ?? '',
        remainingKm: (m['km'] as num?)?.toDouble(),
        peer: m['peer'] == true,
      );
}

/// Coordenada que o app da corrida mandou ao GPS.
class GeoPoint {
  const GeoPoint(this.lat, this.lng);
  final double lat;
  final double lng;

  static GeoPoint? of(Object? lat, Object? lng) => lat is num && lng is num ? GeoPoint(lat.toDouble(), lng.toDouble()) : null;

  @override
  bool operator ==(Object other) => other is GeoPoint && other.lat == lat && other.lng == lng;
  @override
  int get hashCode => Object.hash(lat, lng);
}

/// Rota de carro entre dois endereços: [km] e [min] (sem trânsito), com os endereços como o mapa os achou.
class RouteInfo {
  const RouteInfo({required this.km, required this.min, required this.from, required this.to});
  final double km;
  final int min;
  final String from;
  final String to;
}

/// Rota não calculada: [code] (offline, from_not_found, to_not_found, too_far, no_route...) e a frase para o motorista.
class RouteError implements Exception {
  const RouteError(this.code, this.message);
  final String code;
  final String message;
  @override
  String toString() => message;
}

/// Leitura do odômetro parcial do turno (zerado no começo do turno): km rodados e quando foi informada.
class OdometerReading {
  const OdometerReading(this.id, this.km, {this.isStart = false});
  final int id; // momento da leitura (ms)
  final double km;

  /// Odômetro no início de uma sessão (sem ele, a sessão continua de onde parou; a 1ª começa em 0). Falso = no fim.
  final bool isStart;
  DateTime get at => DateTime.fromMillisecondsSinceEpoch(id);
  factory OdometerReading.fromMap(Map<dynamic, dynamic> m) =>
      OdometerReading((m['id'] as num).toInt(), (m['km'] as num).toDouble(), isStart: m['kind'] == 'start');
}

/// Fase da campanha: corridas pedidas a mais que a anterior e, na Multiplica, % sobre o valor original de cada uma;
/// na Completa, [guarantee] é o valor garantido (R\$) ao chegar ao total de corridas até ela.
class Campaign99Phase {
  const Campaign99Phase(this.rides, this.pct, {this.guarantee = 0});
  final int rides;
  final double pct;
  final double guarantee;
}

/// Formato da campanha da 99: Multiplica (+% por corrida) ou Completa (valor garantido por faixa).
enum Campaign99Kind { multiplica, completa }

/// Campanha da 99 por fases (Multiplica 99 ou Completa 99). Vale só no [day] ("yyyy-MM-dd").
class Campaign99Config {
  const Campaign99Config({
    required this.day,
    required this.phases,
    this.kind = Campaign99Kind.multiplica,
    this.cap = 300,
    this.tfMin = 80,
    this.adjust = 0,
    this.start = '00:00',
    this.end = '23:59',
  });

  final String day;
  final Campaign99Kind kind;
  bool get completa => kind == Campaign99Kind.completa;

  /// Horário da campanha no dia ("HH:MM"): só contam as corridas dentro dele.
  final String start;
  final String end;
  bool get allDay => start == '00:00' && end == '23:59';
  final List<Campaign99Phase> phases;
  final double cap;
  final double tfMin;
  final int adjust;

  static const template = [
    Campaign99Phase(8, 7),
    Campaign99Phase(3, 20),
    Campaign99Phase(2, 52),
  ];

  /// Completa 99 de 20/12/2026, 11:00–13:59: 6 corridas → R\$ 101, 9 → R\$ 161, 11 → R\$ 216.
  static const templateCompleta = [
    Campaign99Phase(6, 0, guarantee: 101),
    Campaign99Phase(3, 0, guarantee: 161),
    Campaign99Phase(2, 0, guarantee: 216),
  ];

  /// Total de corridas até a fase [i] (inclusive).
  int cumRides(int i) => phases.take(i + 1).fold(0, (a, p) => a + p.rides);

  int get totalRides => phases.fold(0, (a, p) => a + p.rides);

  Map<String, dynamic> toJson() => {
        'day': day,
        'kind': kind.name,
        'start': start,
        'end': end,
        'phases': [
          for (final p in phases) {'rides': p.rides, 'pct': p.pct, 'guarantee': p.guarantee}
        ],
        'cap': cap,
        'tfMin': tfMin,
        'adjust': adjust,
      };

  static Campaign99Config? fromJsonString(String? raw) {
    if (raw == null || raw.isEmpty) return null;
    try {
      final m = jsonDecode(raw) as Map<String, dynamic>;
      final day = (m['day'] as String?) ?? '';
      if (day.isEmpty) return null;
      return Campaign99Config(
        day: day,
        kind: m['kind'] == 'completa' ? Campaign99Kind.completa : Campaign99Kind.multiplica,
        phases: [
          for (final p in (m['phases'] as List? ?? const []))
            Campaign99Phase((p['rides'] as num).toInt(), (p['pct'] as num).toDouble(),
                guarantee: (p['guarantee'] as num?)?.toDouble() ?? 0),
        ],
        cap: (m['cap'] as num?)?.toDouble() ?? 0,
        tfMin: (m['tfMin'] as num?)?.toDouble() ?? 0,
        adjust: (m['adjust'] as num?)?.toInt() ?? 0,
        start: (m['start'] as String?) ?? '00:00',
        end: (m['end'] as String?) ?? '23:59',
      );
    } catch (_) {
      return null;
    }
  }
}

/// Andamento da campanha da 99 (só quando [active], isto é, a campanha é hoje).
class Campaign99Status {
  const Campaign99Status({
    required this.config,
    required this.active,
    required this.today,
    this.running = false,
    this.done = 0,
    this.phaseIdx = 0,
    this.inPhase = 0,
    this.phaseRides = 0,
    this.bonus = 0,
    this.phaseBonus = const [],
    this.pendingBonus = 0,
    this.concluded = 0,
    this.notFinished = 0,
    this.open = 0,
    this.tf,
    this.eligible = true,
    this.cancelsLeft,
    this.nextPct,
    this.earned = 0,
    this.guarantee = 0,
    this.nextGuarantee,
  });

  final Campaign99Config? config;
  final bool active;
  final String today;

  /// Dentro do horário da campanha agora.
  final bool running;
  final int done;
  final int phaseIdx;
  final int inPhase;
  final int phaseRides;
  final double bonus;
  final List<double> phaseBonus;

  /// Bônus da fase atual, ainda não cumprida: só é pago se ela for cumprida (fora de [bonus]).
  final double pendingBonus;
  final int concluded;
  final int notFinished;
  final int open;
  final double? tf;
  final bool eligible;
  final int? cancelsLeft;
  final double? nextPct;

  /// Completa: ganho das corridas no horário, valor garantido da faixa alcançada (0 sem faixa) e o da próxima.
  /// Nela, [bonus] é a diferença que a 99 paga e [pendingBonus] a que pagaria na próxima faixa com o ganho de agora.
  final double earned;
  final double guarantee;
  final double? nextGuarantee;

  bool get finished => config != null && phaseIdx >= config!.phases.length;

  /// Fora do horário hoje: "começa às 16:00" / "encerrada às 20:00"; null dentro dele ou o dia todo.
  String? get windowNote {
    final c = config;
    if (c == null || running || c.allDay) return null;
    final now = DateTime.now();
    final hm = '${now.hour.toString().padLeft(2, '0')}:${now.minute.toString().padLeft(2, '0')}';
    return hm.compareTo(c.start) < 0 ? 'começa às ${c.start}' : 'encerrada às ${c.end}';
  }

  factory Campaign99Status.fromMap(Map<dynamic, dynamic> m) => Campaign99Status(
        config: Campaign99Config.fromJsonString(m['config'] as String?),
        active: m['active'] == true,
        today: (m['today'] as String?) ?? '',
        running: m['running'] == true,
        done: (m['done'] as num?)?.toInt() ?? 0,
        phaseIdx: (m['phaseIdx'] as num?)?.toInt() ?? 0,
        inPhase: (m['inPhase'] as num?)?.toInt() ?? 0,
        phaseRides: (m['phaseRides'] as num?)?.toInt() ?? 0,
        bonus: (m['bonus'] as num?)?.toDouble() ?? 0,
        phaseBonus: [for (final v in (m['phaseBonus'] as List? ?? const [])) (v as num).toDouble()],
        pendingBonus: (m['pendingBonus'] as num?)?.toDouble() ?? 0,
        concluded: (m['concluded'] as num?)?.toInt() ?? 0,
        notFinished: (m['notFinished'] as num?)?.toInt() ?? 0,
        open: (m['open'] as num?)?.toInt() ?? 0,
        tf: (m['tf'] as num?)?.toDouble(),
        eligible: m['eligible'] != false,
        cancelsLeft: (m['cancelsLeft'] as num?)?.toInt(),
        nextPct: (m['nextPct'] as num?)?.toDouble(),
        earned: (m['earned'] as num?)?.toDouble() ?? 0,
        guarantee: (m['guarantee'] as num?)?.toDouble() ?? 0,
        nextGuarantee: (m['nextGuarantee'] as num?)?.toDouble(),
      );
}

/// Campanha do inDrive: [rides] corridas concluídas de [start] a [end] ("yyyy-MM-dd") rendem [bonus] na carteira.
class InDriveCampaignConfig {
  const InDriveCampaignConfig(
      {required this.start, required this.end, required this.rides, required this.bonus, this.adjust = 0});
  final String start;
  final String end;
  final int rides;
  final double bonus;

  /// Corridas que o Amigão não viu (ou contou a mais), somadas à contagem.
  final int adjust;

  Map<String, dynamic> toJson() => {'start': start, 'end': end, 'rides': rides, 'bonus': bonus, 'adjust': adjust};

  static InDriveCampaignConfig? fromJsonString(String? raw) {
    if (raw == null || raw.isEmpty) return null;
    try {
      final m = jsonDecode(raw) as Map<String, dynamic>;
      final c = InDriveCampaignConfig(
        start: (m['start'] as String?) ?? '',
        end: (m['end'] as String?) ?? '',
        rides: (m['rides'] as num?)?.toInt() ?? 0,
        bonus: (m['bonus'] as num?)?.toDouble() ?? 0,
        adjust: (m['adjust'] as num?)?.toInt() ?? 0,
      );
      return c.start.isEmpty || c.end.isEmpty || c.rides <= 0 ? null : c;
    } catch (_) {
      return null;
    }
  }
}

/// Fase de uma missão da Uber: [rides] viagens a mais que a fase anterior rendem [bonus].
class UberMissionPhase {
  const UberMissionPhase(this.rides, this.bonus);
  final int rides;
  final double bonus;
}

/// Onde a missão está: fase atual (0 = primeira), viagens nela / meta dela, bônus já ganho.
typedef UberMissionProgress = ({int done, int phase, int inPhase, int target, double earned, bool complete});

/// Missão da Uber: de [start] a [end] (data e hora), viagens concluídas rendem bônus por fase, na hora em que a fase
/// é batida. Ex.: 32 viagens → R\$ 61, depois +4 viagens → +R\$ 11.
class UberMission {
  const UberMission(
      {required this.id, required this.start, required this.end, required this.phases, this.adjust = 0});
  final int id;
  final DateTime start;
  final DateTime end;
  final List<UberMissionPhase> phases;

  /// Viagens que o Amigão não viu (ou contou a mais), somadas à contagem.
  final int adjust;

  UberMission copyWith({int? adjust}) =>
      UberMission(id: id, start: start, end: end, phases: phases, adjust: adjust ?? this.adjust);

  int get totalRides => phases.fold(0, (a, p) => a + p.rides);
  double get totalBonus => phases.fold(0.0, (a, p) => a + p.bonus);
  bool activeAt(DateTime now) => !now.isBefore(start) && now.isBefore(end);

  UberMissionProgress progress(int done) {
    var before = 0;
    var earned = 0.0;
    for (var i = 0; i < phases.length; i++) {
      final p = phases[i];
      if (done < before + p.rides) {
        return (done: done, phase: i, inPhase: done - before, target: p.rides, earned: earned, complete: false);
      }
      earned += p.bonus;
      before += p.rides;
    }
    final last = phases.last;
    return (done: done, phase: phases.length - 1, inPhase: last.rides, target: last.rides, earned: earned, complete: true);
  }

  Map<String, dynamic> toJson() => {
        'id': id,
        'start': start.millisecondsSinceEpoch,
        'end': end.millisecondsSinceEpoch,
        'phases': [for (final p in phases) {'rides': p.rides, 'bonus': p.bonus}],
        'adjust': adjust,
      };

  static UberMission? fromJsonString(String? raw) {
    if (raw == null || raw.isEmpty) return null;
    try {
      final m = jsonDecode(raw) as Map<String, dynamic>;
      final start = (m['start'] as num?)?.toInt() ?? 0;
      final end = (m['end'] as num?)?.toInt() ?? 0;
      final phases = [
        for (final p in (m['phases'] as List? ?? const []))
          UberMissionPhase(((p as Map)['rides'] as num?)?.toInt() ?? 0, (p['bonus'] as num?)?.toDouble() ?? 0),
      ].where((p) => p.rides > 0).toList();
      if (start <= 0 || end <= start || phases.isEmpty) return null;
      return UberMission(
        id: (m['id'] as num?)?.toInt() ?? start,
        start: DateTime.fromMillisecondsSinceEpoch(start),
        end: DateTime.fromMillisecondsSinceEpoch(end),
        phases: phases,
        adjust: (m['adjust'] as num?)?.toInt() ?? 0,
      );
    } catch (_) {
      return null;
    }
  }
}

/// Uma missão e os "time" dos cards que contam nela, na ordem em que terminaram.
class UberMissionEntry {
  const UberMissionEntry(this.mission, this.rideTimes);
  final UberMission mission;
  final List<int> rideTimes;
  int get done => (rideTimes.length + mission.adjust).clamp(0, 1 << 30);
  UberMissionProgress get progress => mission.progress(done);
}

class UberMissionsStatus {
  const UberMissionsStatus({required this.missions, this.currentId});

  /// Missões que ainda não acabaram, pela ordem de início.
  final List<UberMissionEntry> missions;
  final int? currentId;

  UberMissionEntry? get current {
    for (final e in missions) {
      if (e.mission.id == currentId) return e;
    }
    return null;
  }

  /// "Missão Uber: viagem 5/32 para R\$ 61" do card [time], ou null se ele não conta.
  String? tagFor(int time) {
    final e = current;
    if (e == null) return null;
    final i = e.rideTimes.indexOf(time);
    // Com viagens somadas à mão, a posição de cada card anda junto
    final n = i + 1 + e.mission.adjust;
    if (i < 0 || n < 1 || n > e.mission.totalRides) return null;
    final p = e.mission.progress(n);
    String brl(double v) => v % 1 == 0 ? v.toInt().toString() : v.toStringAsFixed(2).replaceAll('.', ',');
    // A viagem que fecha a fase fica na fase que ela fechou
    final ph = p.inPhase == 0 && p.phase > 0 ? p.phase - 1 : (p.complete ? e.mission.phases.length - 1 : p.phase);
    final before = e.mission.phases.take(ph).fold(0, (a, x) => a + x.rides);
    final f = e.mission.phases[ph];
    return 'Missão Uber${ph > 0 ? ' (fase ${ph + 1})' : ''}: viagem ${n - before}/${f.rides} '
        'para ${ph > 0 ? '+' : ''}R\$ ${brl(f.bonus)}';
  }

  factory UberMissionsStatus.fromMap(Map<dynamic, dynamic> m) => UberMissionsStatus(
        currentId: (m['currentId'] as num?)?.toInt(),
        missions: [
          for (final x in (m['missions'] as List? ?? const []))
            if (UberMission.fromJsonString((x as Map)['config'] as String?) case final u?)
              UberMissionEntry(u, [for (final v in (x['rideTimes'] as List? ?? const [])) (v as num).toInt()]),
        ],
      );
}

class InDriveCampaignStatus {
  const InDriveCampaignStatus(
      {this.config, required this.active, required this.today, this.done = 0, this.rideTimes = const []});
  final InDriveCampaignConfig? config;
  final bool active;
  final String today;
  final int done;

  /// "time" dos cards que contam, na ordem em que terminaram.
  final List<int> rideTimes;

  /// "corrida 7/9 para bônus R\$ 36" do card [time], ou null se ele não conta.
  String? tagFor(int time) {
    final c = config;
    if (c == null) return null;
    final i = rideTimes.indexOf(time);
    final n = i + 1 + c.adjust; // com corridas somadas à mão, a posição de cada card anda junto
    if (i < 0 || n < 1) return null;
    final b = c.bonus % 1 == 0 ? c.bonus.toInt().toString() : c.bonus.toStringAsFixed(2).replaceAll('.', ',');
    return 'Campanha inDrive: corrida $n/${c.rides} para bônus R\$ $b';
  }

  factory InDriveCampaignStatus.fromMap(Map<dynamic, dynamic> m) => InDriveCampaignStatus(
        config: InDriveCampaignConfig.fromJsonString(m['config'] as String?),
        active: m['active'] == true,
        today: (m['today'] as String?) ?? '',
        done: (m['done'] as num?)?.toInt() ?? 0,
        rideTimes: [for (final v in (m['rideTimes'] as List? ?? const [])) (v as num).toInt()],
      );
}

/// Rua sugerida para o mapa de risco, pendente de aprovação do motorista.
class RiskPending {
  const RiskPending({
    required this.id,
    required this.street,
    required this.city,
    required this.bairro,
    required this.mapName,
    this.example = '',
    this.seen = 1,
    this.lastAt = 0,
  });

  final String id;
  final String street;
  final String city;
  final String bairro;
  final String mapName;

  /// Endereço da oferta em que a rua apareceu.
  final String example;

  /// Quantas ofertas com essa rua o Amigão leu.
  final int seen;
  final int lastAt;

  factory RiskPending.fromMap(Map<dynamic, dynamic> m) => RiskPending(
        id: (m['id'] as String?) ?? '',
        street: (m['street'] as String?) ?? '',
        city: (m['city'] as String?) ?? '',
        bairro: (m['bairro'] as String?) ?? '',
        mapName: (m['mapName'] as String?) ?? '',
        example: (m['example'] as String?) ?? '',
        seen: (m['seen'] as num?)?.toInt() ?? 1,
        lastAt: (m['lastAt'] as num?)?.toInt() ?? 0,
      );
}
