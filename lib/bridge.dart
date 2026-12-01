import 'dart:convert';

import 'package:flutter/services.dart';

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
    this.hourDelta = 0.0,
    this.saveScreenshots = true,
    this.saveVideos = true,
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
    this.inDrivePickupExcessEffect = 'brown_bg',
    this.syncMethod = 'bluetooth',
    this.peerSyncIp,
    this.tabletSplitMode = false,
    this.gpsApp = 'gmaps',
    this.linkTransport = 'auto',
    this.notifMapsTarget = 'auto',
    this.mapMode = 'streetview',
    this.costConfigJson,
    this.autoGpsBridge = false,
    this.phoneReadsMode = false,
    this.gpsWindow = 'full',
    this.idlePopupEnabled = false,
    this.idlePopupMinutes = 5,
    this.idlePopupRepeat = true,
    this.aiConfigJson,
    this.gpsAddressesJson,
  });

  final bool overlayEnabled;
  final int overlayDurationSeconds;
  final double hourDelta;
  final bool saveScreenshots;
  final bool saveVideos;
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
  final String inDrivePickupExcessEffect; // 'brown_bg' ou 'brown_border'
  final String syncMethod; // 'bluetooth' ou 'wifi'
  final String? peerSyncIp; // IP opcional do outro aparelho no Wi-Fi Local (ex: 192.168.15.103)
  final bool tabletSplitMode; // Tablet em tela dividida: lê cards que ultrapassam a janela da plataforma
  final String gpsApp; // GPS padrão para navegação enviada: 'gmaps' | 'waze'
  final String linkTransport; // Ligação entre aparelhos: 'auto' | 'wifi' | 'bluetooth'
  final String notifMapsTarget; // Botões de mapa abrem: 'auto' (tablet → celular ligado) | 'this' | 'peer'
  final String mapMode; // Botões de mapa abrem: 'streetview' (imagem da rua) | 'map' (mapa comum)
  final String? costConfigJson; // Custos do veículo (ver services/vehicle_cost.dart)
  final bool phoneReadsMode; // Caminho inverso: celular lê as corridas, tablet navega (sem Android Auto)
  final String gpsWindow; // GPS/Street View abrem neste aparelho: 'full' | 'split' | 'popup'
  final bool autoGpsBridge; // Ponte de GPS: envia sozinho embarque (aceite) e destino (início) ao celular ligado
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
    double? hourDelta,
    bool? saveScreenshots,
    bool? saveVideos,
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
    String? inDrivePickupExcessEffect,
    String? syncMethod,
    String? peerSyncIp,
    bool? tabletSplitMode,
    String? gpsApp,
    String? linkTransport,
    String? notifMapsTarget,
    String? mapMode,
    String? costConfigJson,
    bool? autoGpsBridge,
    bool? phoneReadsMode,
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
      hourDelta: hourDelta ?? this.hourDelta,
      saveScreenshots: saveScreenshots ?? this.saveScreenshots,
      saveVideos: saveVideos ?? this.saveVideos,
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
      inDrivePickupExcessEffect: inDrivePickupExcessEffect ?? this.inDrivePickupExcessEffect,
      syncMethod: syncMethod ?? this.syncMethod,
      peerSyncIp: peerSyncIp ?? this.peerSyncIp,
      tabletSplitMode: tabletSplitMode ?? this.tabletSplitMode,
      gpsApp: gpsApp ?? this.gpsApp,
      linkTransport: linkTransport ?? this.linkTransport,
      notifMapsTarget: notifMapsTarget ?? this.notifMapsTarget,
      mapMode: mapMode ?? this.mapMode,
      costConfigJson: costConfigJson ?? this.costConfigJson,
      autoGpsBridge: autoGpsBridge ?? this.autoGpsBridge,
      phoneReadsMode: phoneReadsMode ?? this.phoneReadsMode,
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
        'hourDelta': hourDelta,
        'saveScreenshots': saveScreenshots,
        'saveVideos': saveVideos,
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
        'inDrivePickupExcessEffect': inDrivePickupExcessEffect,
        'syncMethod': syncMethod,
        'peerSyncIp': peerSyncIp,
        'tabletSplitMode': tabletSplitMode,
        'gpsApp': gpsApp,
        'linkTransport': linkTransport,
        'notifMapsTarget': notifMapsTarget,
        'mapMode': mapMode,
        'costConfigJson': costConfigJson,
        'autoGpsBridge': autoGpsBridge,
        'phoneReadsMode': phoneReadsMode,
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
      hourDelta: ((m['hourDelta'] as num?)?.toDouble() ?? 0.0).clamp(-15.0, 15.0),
      saveScreenshots: (m['saveScreenshots'] as bool?) ?? true,
      saveVideos: (m['saveVideos'] as bool?) ?? true,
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
      inDrivePickupExcessEffect: (m['inDrivePickupExcessEffect'] as String?) ?? 'brown_bg',
      syncMethod: (m['syncMethod'] as String?) ?? 'bluetooth',
      peerSyncIp: m['peerSyncIp'] as String?,
      tabletSplitMode: (m['tabletSplitMode'] as bool?) ?? false,
      gpsApp: (m['gpsApp'] as String?) == 'waze' ? 'waze' : 'gmaps',
      linkTransport: ((m['linkTransport'] as String?) == 'wifi' || (m['linkTransport'] as String?) == 'bluetooth')
          ? m['linkTransport'] as String
          : 'auto',
      notifMapsTarget: (m['notifMapsTarget'] == 'peer' || m['notifMapsTarget'] == 'this') ? m['notifMapsTarget'] as String : 'auto',
      mapMode: (m['mapMode'] as String?) == 'map' ? 'map' : 'streetview',
      costConfigJson: m['costConfigJson'] as String?,
      autoGpsBridge: (m['autoGpsBridge'] as bool?) ?? false,
      phoneReadsMode: (m['phoneReadsMode'] as bool?) ?? false,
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
    this.reservation = false,
    this.acceptedAt,
    this.acceptedVia,
    this.arrivedAt,
    this.arrivedVia,
    this.canceledAt,
    this.canceledBy,
    this.offerPrice,
    this.tripStartedAt,
    this.tripStartedVia,
    this.tripEndedAt,
    this.actualDurationMin,
    this.durationDiffMin,
    this.durationArrow,
    this.costPerKm,
    this.operatingCost,
    this.feePct = 0,
    this.feeFromOffer = false,
    this.tip = 0,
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

  /// Extra/gorjeta lançado pelo motorista: entra inteiro no ganho (sem taxa).
  final double tip;

  /// Taxa de deslocamento paga pela plataforma na corrida CANCELADA (cancelamento julgado justo): conta nos ganhos.
  final double cancelFee;

  /// Valor pago ao motorista (tarifa − taxa da plataforma + extra/gorjeta). É o "ganho" nos relatórios.
  double get netPrice => _netPrice ?? price * (1 - feePct / 100) + tip;
  double get feeValue => price * feePct / 100;
  final double pickupKm;
  final int pickupMin;
  final double tripKm;
  final int tripMin;
  final double totalKm;
  final int totalMin;
  final double? rating;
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
  bool get isBonus => entryType == 'bonus';
  final bool reservation; // reserva agendada (ex: Uber Descubra): registrada sem notificação
  final int? acceptedAt; // instante exato do aceite (clique em Aceitar / tela "a caminho")
  final String? acceptedVia; // 'clique' | 'tela' | 'manual'
  final int? arrivedAt; // chegada ao embarque ("Cheguei" / "Estou aqui")
  final int? canceledAt; // cancelamento da corrida
  final String? canceledBy; // 'motorista' | 'passageiro' | 'desconhecido' | 'manual'
  bool get isCanceled => canceledAt != null;
  /// Corrida REALIZADA (definição do motorista): aceita E dada a ele pela plataforma — tem INÍCIO — e, no fim do
  /// trajeto, encerramento/pedido de avaliação (FIM); sem cancelamento. Aceita sem início pode ter ido para outro
  /// motorista: não conta. Cards feitos pelo motorista (manual ou print) valem pelo que ele informou.
  /// Única base dos ganhos e do filtro "Realizadas".
  bool get isCompleted => !isBonus && accepted && tripEndedAt != null && !isCanceled &&
      (tripStartedAt != null || manual || acceptedVia == 'print');

  /// Em andamento: iniciada, sem fim, sem cancelamento.
  bool get isInProgress => !isBonus && accepted && tripStartedAt != null && tripEndedAt == null && !isCanceled;
  final String? arrivedVia;
  final double? offerPrice; // valor original da oferta quando o valor combinado é outro (contra-oferta inDrive)
  final int? tripStartedAt; // instante do início da viagem (passageiro a bordo)
  final String? tripStartedVia; // 'clique' | 'tela'
  final int? tripEndedAt;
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
    int? tripEndedAt,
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
      reservation: reservation ?? this.reservation,
      acceptedAt: acceptedAt ?? this.acceptedAt,
      acceptedVia: acceptedVia ?? this.acceptedVia,
      arrivedAt: arrivedAt,
      arrivedVia: arrivedVia,
      canceledAt: canceledAt,
      canceledBy: canceledBy,
      offerPrice: offerPrice,
      tripStartedAt: tripStartedAt ?? this.tripStartedAt,
      tripStartedVia: tripStartedVia ?? this.tripStartedVia,
      tripEndedAt: tripEndedAt ?? this.tripEndedAt,
      actualDurationMin: actualDurationMin ?? this.actualDurationMin,
      durationDiffMin: durationDiffMin ?? this.durationDiffMin,
      durationArrow: durationArrow ?? this.durationArrow,
      costPerKm: costPerKm ?? this.costPerKm,
      operatingCost: operatingCost ?? this.operatingCost,
      feePct: feePct,
      feeFromOffer: feeFromOffer,
      tip: tip,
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
        reservation: (m['reservation'] as bool?) ?? false,
        acceptedAt: (m['acceptedAt'] as num?)?.toInt(),
        acceptedVia: m['acceptedVia'] as String?,
        arrivedAt: (m['arrivedAt'] as num?)?.toInt(),
        canceledAt: (m['canceledAt'] as num?)?.toInt(),
        canceledBy: m['canceledBy'] as String?,
        arrivedVia: m['arrivedVia'] as String?,
        offerPrice: (m['offerPrice'] as num?)?.toDouble(),
        tripStartedAt: (m['tripStartedAt'] as num?)?.toInt(),
        tripStartedVia: m['tripStartedVia'] as String?,
        tripEndedAt: (m['tripEndedAt'] as num?)?.toInt(),
        actualDurationMin: (m['actualDurationMin'] as num?)?.toInt(),
        durationDiffMin: (m['durationDiffMin'] as num?)?.toInt(),
        durationArrow: m['durationArrow'] as String?,
        costPerKm: (m['costPerKm'] as num?)?.toDouble(),
        operatingCost: (m['operatingCost'] as num?)?.toDouble(),
        feePct: (m['feePct'] as num?)?.toDouble() ?? 0,
        feeFromOffer: (m['feeFromOffer'] as bool?) ?? false,
        tip: (m['tip'] as num?)?.toDouble() ?? 0,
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

  static Future<AppSettings> getSettings() async {
    final m = await _channel.invokeMethod<Map<dynamic, dynamic>>('getSettings');
    return m == null ? const AppSettings() : AppSettings.fromMap(m);
  }

  static Future<void> saveSettings(AppSettings s) =>
      _channel.invokeMethod('saveSettings', s.toMap());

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
        .map((m) => {'street': '${m['street'] ?? ''}', 'city': '${m['city'] ?? ''}'})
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
    return out;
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

  static Future<void> clearHistory() => _channel.invokeMethod('clearHistory');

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
