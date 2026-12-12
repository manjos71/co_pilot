import 'dart:convert';

/// Energia que move o carro agora: preço por unidade e rendimento (km por unidade).
class FuelKind {
  const FuelKind(this.id, this.label, this.unit, this.unitLong);
  final String id; // gasolina | etanol | diesel | gnv | eletrico
  final String label; // "Gasolina"
  final String unit; // "l", "m³", "kWh"
  final String unitLong; // "litro", "metro cúbico", "kWh"
  String get perUnit => 'km/$unit';
  bool get electric => id == 'eletrico';

  static const gasolina = FuelKind('gasolina', 'Gasolina', 'l', 'litro');
  static const etanol = FuelKind('etanol', 'Etanol', 'l', 'litro');
  static const diesel = FuelKind('diesel', 'Diesel', 'l', 'litro');
  static const gnv = FuelKind('gnv', 'GNV', 'm³', 'm³');
  static const eletrico = FuelKind('eletrico', 'Elétrico', 'kWh', 'kWh');
  static const all = [gasolina, etanol, diesel, gnv, eletrico];
  static FuelKind of(String? id) => all.firstWhere((f) => f.id == id, orElse: () => gasolina);
}

/// Tipo de motor do carro: define quais energias ele pode usar (GNV é kit à parte, perguntado ao motorista).
const powertrains = <(String, String)>[
  ('flex', 'Flex'),
  ('gasolina', 'Gasolina'),
  ('etanol', 'Etanol'),
  ('diesel', 'Diesel'),
  ('eletrico', 'Elétrico'),
];

/// Custo operacional por km do veículo (mesma conta do nativo, VehicleCost.kt). Settings.costConfigJson.
class VehicleCostConfig {
  VehicleCostConfig({
    this.vehicle = '',
    this.fipeBrand = '',
    this.fipeModel = '',
    this.fipeYear = '',
    this.fipeReference = '',
    double fuelPrice = 0,
    double kmPerLiter = 0,
    this.powertrain = 'flex',
    this.hasGnv = false,
    String fuelInUse = 'gasolina',
    Map<String, double>? fuelPrices,
    Map<String, double>? fuelEfficiency,
    this.tireSetPrice = 0,
    this.tireLifeKm = 0,
    this.oilChangePrice = 0,
    this.oilIntervalKm = 0,
    this.annualDocs = 0,
    this.annualKm = 0,
    this.maintenanceMonthly = 0,
    this.vehicleValue = 0,
    this.depreciationPct10k = 0,
    this.showOnOverlay = true,
    this.ownership = 'quitado',
    this.financingMonthly = 0,
    this.rentWeekly = 0,
    this.weeklyKm = 0,
    this.rentKmAllowanceWeekly = 0,
    this.rentExcessPerKm = 0,
  })  : fuelPrices = fuelPrices ?? {},
        fuelEfficiency = fuelEfficiency ?? {},
        _fuelInUse = fuelInUse {
    if (fuelPrice > 0) this.fuelPrice = fuelPrice;
    if (kmPerLiter > 0) this.kmPerLiter = kmPerLiter;
  }

  /// Tipo de motor: flex | gasolina | etanol | diesel | eletrico.
  String powertrain;

  /// Carro a combustão com kit GNV instalado.
  bool hasGnv;

  /// Preço por unidade (litro, m³, kWh) e rendimento (km por unidade) de cada energia.
  final Map<String, double> fuelPrices;
  final Map<String, double> fuelEfficiency;

  String _fuelInUse;

  bool get isElectric => powertrain == 'eletrico';

  /// Energias que este carro pode usar.
  List<FuelKind> get availableFuels => [
        if (isElectric) FuelKind.eletrico,
        if (powertrain == 'flex' || powertrain == 'gasolina') FuelKind.gasolina,
        if (powertrain == 'flex' || powertrain == 'etanol') FuelKind.etanol,
        if (powertrain == 'diesel') FuelKind.diesel,
        if (!isElectric && hasGnv) FuelKind.gnv,
      ];

  /// Energia em uso agora (a que vale para o custo por km e para a média do Início).
  FuelKind get fuelInUse {
    final av = availableFuels;
    return av.firstWhere((f) => f.id == _fuelInUse, orElse: () => av.first);
  }

  set fuelInUse(FuelKind f) => _fuelInUse = f.id;

  /// Preço por unidade da energia em uso (R\$/litro, R\$/m³ ou R\$/kWh).
  double get fuelPrice => fuelPrices[fuelInUse.id] ?? 0;
  set fuelPrice(double v) => fuelPrices[fuelInUse.id] = v;

  /// Rendimento da energia em uso (km/l, km/m³ ou km/kWh).
  double get kmPerLiter => fuelEfficiency[fuelInUse.id] ?? 0;
  set kmPerLiter(double v) => fuelEfficiency[fuelInUse.id] = v;

  /// Situação do carro: 'quitado' | 'financiado' | 'alugado' — define quais custos entram.
  String ownership;
  double financingMonthly; // parcela do financiamento (R$/mês)
  double rentWeekly; // aluguel (R$/semana)
  double weeklyKm; // km rodados por semana (divide o aluguel)
  double rentKmAllowanceWeekly; // franquia de km por semana do aluguel (0 = livre)
  double rentExcessPerKm; // valor do km excedente (R$/km)

  bool get isRented => ownership == 'alugado';
  bool get isFinanced => ownership == 'financiado';

  String vehicle; // "Marca Modelo Ano" escolhido na FIPE
  String fipeBrand, fipeModel, fipeYear, fipeReference; // códigos FIPE e mês de referência do valor
  double tireSetPrice; // jogo de pneus (R$)
  double tireLifeKm; // duração do jogo (km)
  double oilChangePrice; // troca de óleo com filtro (R$)
  double oilIntervalKm; // intervalo da troca (km)
  double annualDocs; // documentação anual: IPVA, licenciamento, seguro (R$)
  double annualKm; // km rodados por ano (divide os custos anuais e mensais)
  double maintenanceMonthly; // reserva de manutenção (R$ por mês)
  double vehicleValue; // valor de mercado (R$)
  double depreciationPct10k; // perda de valor a cada 10.000 km (%), definida pelo motorista
  bool showOnOverlay;

  double get fuel => kmPerLiter > 0 ? fuelPrice / kmPerLiter : 0;
  double get tires => tireLifeKm > 0 ? tireSetPrice / tireLifeKm : 0;
  double get oil => !isElectric && oilIntervalKm > 0 ? oilChangePrice / oilIntervalKm : 0;
  double get docs => annualKm > 0 ? annualDocs / annualKm : 0;
  double get maintenance => annualKm > 0 ? maintenanceMonthly / (annualKm / 12) : 0;
  double get depreciation => vehicleValue * depreciationPct10k / 100 / 10000;
  /// Custo operacional por km (somente leitura na tela).
  double get financing => isFinanced && annualKm > 0 ? financingMonthly / (annualKm / 12) : 0;
  double get rent => isRented && weeklyKm > 0 ? rentWeekly / weeklyKm : 0;
  double get rentExcess => isRented && weeklyKm > 0 && rentKmAllowanceWeekly > 0 && weeklyKm > rentKmAllowanceWeekly
      ? (weeklyKm - rentKmAllowanceWeekly) * rentExcessPerKm / weeklyKm
      : 0;

  /// Custo operacional por km. Alugado: combustível + aluguel (+ km excedente) — pneus, óleo, documentação,
  /// manutenção e depreciação são da locadora. Financiado: tudo do quitado + parcela.
  double get perKm => isRented
      ? fuel + rent + rentExcess
      : fuel + tires + oil + docs + maintenance + depreciation + financing;

  static double _d(Map m, String k) => (m[k] as num?)?.toDouble() ?? 0;
  static String _s(Map m, String k) => (m[k] ?? '').toString();

  factory VehicleCostConfig.fromJson(String? raw) {
    if (raw == null || raw.isEmpty) return VehicleCostConfig();
    try {
      final m = jsonDecode(raw) as Map;
      Map<String, double> nums(Object? v) => {
            if (v is Map)
              for (final e in v.entries)
                if (e.value is num) e.key.toString(): (e.value as num).toDouble(),
          };
      final prices = nums(m['fuelPrices']), eff = nums(m['fuelEfficiency']);
      final inUse = (m['fuelInUse'] as String?) ?? 'gasolina';
      // Versão anterior: um preço e um consumo só, da gasolina
      if (!m.containsKey('fuelPrices')) {
        if (_d(m, 'fuelPrice') > 0) prices[inUse] = _d(m, 'fuelPrice');
        if (_d(m, 'kmPerLiter') > 0) eff[inUse] = _d(m, 'kmPerLiter');
      }
      return VehicleCostConfig(
        powertrain: powertrains.any((p) => p.$1 == m['powertrain']) ? m['powertrain'] as String : 'flex',
        hasGnv: m['hasGnv'] == true,
        fuelInUse: inUse,
        fuelPrices: prices,
        fuelEfficiency: eff,
        vehicle: _s(m, 'vehicle'),
        fipeBrand: _s(m, 'fipeBrand'),
        fipeModel: _s(m, 'fipeModel'),
        fipeYear: _s(m, 'fipeYear'),
        fipeReference: _s(m, 'fipeReference'),
        tireSetPrice: _d(m, 'tireSetPrice'),
        tireLifeKm: _d(m, 'tireLifeKm'),
        oilChangePrice: _d(m, 'oilChangePrice'),
        oilIntervalKm: _d(m, 'oilIntervalKm'),
        annualDocs: _d(m, 'annualDocs'),
        annualKm: _d(m, 'annualKm'),
        // versão anterior guardava R$/km; convertida para mensal com os km/ano
        maintenanceMonthly: m.containsKey('maintenanceMonthly')
            ? _d(m, 'maintenanceMonthly')
            : _d(m, 'maintenancePerKm') * (_d(m, 'annualKm') / 12),
        vehicleValue: _d(m, 'vehicleValue'),
        depreciationPct10k: _d(m, 'depreciationPct10k'),
        showOnOverlay: (m['showOnOverlay'] as bool?) ?? true,
        ownership: const ['quitado', 'financiado', 'alugado'].contains(m['ownership']) ? m['ownership'] as String : 'quitado',
        financingMonthly: _d(m, 'financingMonthly'),
        rentWeekly: _d(m, 'rentWeekly'),
        weeklyKm: _d(m, 'weeklyKm'),
        rentKmAllowanceWeekly: _d(m, 'rentKmAllowanceWeekly'),
        rentExcessPerKm: _d(m, 'rentExcessPerKm'),
      );
    } catch (_) {
      return VehicleCostConfig();
    }
  }

  String toJson() => jsonEncode({
        'vehicle': vehicle,
        'fipeBrand': fipeBrand,
        'fipeModel': fipeModel,
        'fipeYear': fipeYear,
        'fipeReference': fipeReference,
        // fuelPrice/kmPerLiter = os da energia em uso (o nativo, VehicleCost.kt, calcula com eles)
        'fuelPrice': fuelPrice,
        'kmPerLiter': kmPerLiter,
        'powertrain': powertrain,
        'hasGnv': hasGnv,
        'fuelInUse': fuelInUse.id,
        'fuelPrices': fuelPrices,
        'fuelEfficiency': fuelEfficiency,
        'tireSetPrice': tireSetPrice,
        'tireLifeKm': tireLifeKm,
        'oilChangePrice': oilChangePrice,
        'oilIntervalKm': oilIntervalKm,
        'annualDocs': annualDocs,
        'annualKm': annualKm,
        'maintenanceMonthly': maintenanceMonthly,
        'vehicleValue': vehicleValue,
        'depreciationPct10k': depreciationPct10k,
        'showOnOverlay': showOnOverlay,
        'ownership': ownership,
        'financingMonthly': financingMonthly,
        'rentWeekly': rentWeekly,
        'weeklyKm': weeklyKm,
        'rentKmAllowanceWeekly': rentKmAllowanceWeekly,
        'rentExcessPerKm': rentExcessPerKm,
      });

  static String brl(double v, [int dec = 2]) => 'R\$ ${v.toStringAsFixed(dec).replaceAll('.', ',')}';

  String get _energy {
    final f = fuelInUse;
    return '${f.label}: R\$ ${fuelPrice.toStringAsFixed(2)}/${f.unit}, ${kmPerLiter.toStringAsFixed(1)} ${f.perUnit}';
  }

  /// Linha para o contexto da IA.
  String describe() {
    if (perKm <= 0) return 'Custos do veículo não configurados.';
    final v = vehicle.isEmpty ? '' : 'Veículo $vehicle ($ownership). ';
    if (isRented) {
      return '${v}Carro ALUGADO. Custo operacional por km ${brl(perKm, 3)} = combustível ${brl(fuel, 3)} '
          '($_energy) + aluguel ${brl(rent, 3)} '
          '(R\$ ${rentWeekly.toStringAsFixed(0)}/semana, ${weeklyKm.toStringAsFixed(0)} km/semana) + km excedente ${brl(rentExcess, 3)}. '
          'Pneus, óleo, documentação, manutenção e depreciação são da locadora.';
    }
    return '${v}Carro ${ownership.toUpperCase()}. Custo operacional por km ${brl(perKm, 3)} = combustível ${brl(fuel, 3)} '
        '($_energy) + pneus ${brl(tires, 3)} + óleo ${brl(oil, 3)} '
        '+ documentação ${brl(docs, 3)} + manutenção ${brl(maintenance, 3)} (R\$ ${maintenanceMonthly.toStringAsFixed(0)}/mês) '
        '+ depreciação ${brl(depreciation, 3)}${isFinanced ? ' + parcela ${brl(financing, 3)} (R\$ ${financingMonthly.toStringAsFixed(0)}/mês)' : ''}. '
        'Os km das corridas não incluem o deslocamento vazio entre elas.';
  }
}
