import 'dart:convert';

/// Custo operacional por km do veículo (mesma conta do nativo, VehicleCost.kt). Settings.costConfigJson.
class VehicleCostConfig {
  VehicleCostConfig({
    this.vehicle = '',
    this.fipeBrand = '',
    this.fipeModel = '',
    this.fipeYear = '',
    this.fipeReference = '',
    this.fuelPrice = 0,
    this.kmPerLiter = 0,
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
  });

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
  double fuelPrice; // R$ por litro
  double kmPerLiter; // consumo médio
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
  double get oil => oilIntervalKm > 0 ? oilChangePrice / oilIntervalKm : 0;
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
      return VehicleCostConfig(
        vehicle: _s(m, 'vehicle'),
        fipeBrand: _s(m, 'fipeBrand'),
        fipeModel: _s(m, 'fipeModel'),
        fipeYear: _s(m, 'fipeYear'),
        fipeReference: _s(m, 'fipeReference'),
        fuelPrice: _d(m, 'fuelPrice'),
        kmPerLiter: _d(m, 'kmPerLiter'),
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
        'fuelPrice': fuelPrice,
        'kmPerLiter': kmPerLiter,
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

  /// Linha para o contexto da IA.
  String describe() {
    if (perKm <= 0) return 'Custos do veículo não configurados.';
    final v = vehicle.isEmpty ? '' : 'Veículo $vehicle ($ownership). ';
    if (isRented) {
      return '${v}Carro ALUGADO. Custo operacional por km ${brl(perKm, 3)} = combustível ${brl(fuel, 3)} '
          '(R\$ ${fuelPrice.toStringAsFixed(2)}/l, ${kmPerLiter.toStringAsFixed(1)} km/l) + aluguel ${brl(rent, 3)} '
          '(R\$ ${rentWeekly.toStringAsFixed(0)}/semana, ${weeklyKm.toStringAsFixed(0)} km/semana) + km excedente ${brl(rentExcess, 3)}. '
          'Pneus, óleo, documentação, manutenção e depreciação são da locadora.';
    }
    return '${v}Carro ${ownership.toUpperCase()}. Custo operacional por km ${brl(perKm, 3)} = combustível ${brl(fuel, 3)} '
        '(R\$ ${fuelPrice.toStringAsFixed(2)}/l, ${kmPerLiter.toStringAsFixed(1)} km/l) + pneus ${brl(tires, 3)} + óleo ${brl(oil, 3)} '
        '+ documentação ${brl(docs, 3)} + manutenção ${brl(maintenance, 3)} (R\$ ${maintenanceMonthly.toStringAsFixed(0)}/mês) '
        '+ depreciação ${brl(depreciation, 3)}${isFinanced ? ' + parcela ${brl(financing, 3)} (R\$ ${financingMonthly.toStringAsFixed(0)}/mês)' : ''}. '
        'Os km das corridas não incluem o deslocamento vazio entre elas.';
  }
}
