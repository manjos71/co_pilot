import 'dart:convert';

/// Custos do veículo por km (mesma conta do nativo, VehicleCost.kt). Settings.costConfigJson.
class VehicleCostConfig {
  VehicleCostConfig({
    this.fuelPrice = 0,
    this.kmPerLiter = 0,
    this.tireSetPrice = 0,
    this.tireLifeKm = 0,
    this.annualDocs = 0,
    this.annualKm = 0,
    this.maintenancePerKm = 0,
    this.vehicleValue = 0,
    this.depreciationPct10k = 0,
    this.showOnOverlay = true,
  });

  double fuelPrice; // R$ por litro
  double kmPerLiter; // consumo médio
  double tireSetPrice; // jogo de pneus (R$)
  double tireLifeKm; // duração estimada do jogo (km)
  double annualDocs; // documentação anual: IPVA, licenciamento, seguro (R$)
  double annualKm; // km rodados por ano (para dividir os custos anuais)
  double maintenancePerKm; // reserva de manutenção (R$/km)
  double vehicleValue; // valor de mercado do veículo (R$)
  double depreciationPct10k; // perda de valor a cada 10.000 km (%)
  bool showOnOverlay;

  double get fuel => kmPerLiter > 0 ? fuelPrice / kmPerLiter : 0;
  double get tires => tireLifeKm > 0 ? tireSetPrice / tireLifeKm : 0;
  double get docs => annualKm > 0 ? annualDocs / annualKm : 0;
  double get depreciation => vehicleValue * depreciationPct10k / 100 / 10000;
  double get perKm => fuel + tires + docs + maintenancePerKm + depreciation;

  static double _d(Map m, String k) => (m[k] as num?)?.toDouble() ?? 0;

  factory VehicleCostConfig.fromJson(String? raw) {
    if (raw == null || raw.isEmpty) return VehicleCostConfig();
    try {
      final m = jsonDecode(raw) as Map;
      return VehicleCostConfig(
        fuelPrice: _d(m, 'fuelPrice'),
        kmPerLiter: _d(m, 'kmPerLiter'),
        tireSetPrice: _d(m, 'tireSetPrice'),
        tireLifeKm: _d(m, 'tireLifeKm'),
        annualDocs: _d(m, 'annualDocs'),
        annualKm: _d(m, 'annualKm'),
        maintenancePerKm: _d(m, 'maintenancePerKm'),
        vehicleValue: _d(m, 'vehicleValue'),
        depreciationPct10k: _d(m, 'depreciationPct10k'),
        showOnOverlay: (m['showOnOverlay'] as bool?) ?? true,
      );
    } catch (_) {
      return VehicleCostConfig();
    }
  }

  String toJson() => jsonEncode({
        'fuelPrice': fuelPrice,
        'kmPerLiter': kmPerLiter,
        'tireSetPrice': tireSetPrice,
        'tireLifeKm': tireLifeKm,
        'annualDocs': annualDocs,
        'annualKm': annualKm,
        'maintenancePerKm': maintenancePerKm,
        'vehicleValue': vehicleValue,
        'depreciationPct10k': depreciationPct10k,
        'showOnOverlay': showOnOverlay,
      });

  static String brl(double v, [int dec = 2]) => 'R\$ ${v.toStringAsFixed(dec).replaceAll('.', ',')}';

  /// Linha para o contexto da IA.
  String describe() => perKm <= 0
      ? 'Custos do veículo não configurados.'
      : 'Custo por km ${brl(perKm, 3)} = combustível ${brl(fuel, 3)} (R\$ ${fuelPrice.toStringAsFixed(2)}/l, ${kmPerLiter.toStringAsFixed(1)} km/l) '
          '+ pneus ${brl(tires, 3)} + documentação ${brl(docs, 3)} + manutenção ${brl(maintenancePerKm, 3)} + depreciação ${brl(depreciation, 3)}. '
          'Os km das corridas não incluem o deslocamento vazio entre elas.';
}
