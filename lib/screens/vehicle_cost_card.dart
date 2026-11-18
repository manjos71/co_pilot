import 'package:flutter/material.dart';

import '../services/vehicle_cost.dart';
import '../theme.dart';

/// Settings → Custos do Veículo. Calcula o custo por km (combustível, pneus, documentação, manutenção e
/// depreciação) que aparece na tarja como "Custo R$ X • Líquido R$ Y" e vai para o Assistente.
/// "6,19" → 6.19; "60.000" → 60000; "0.10" → 0.1; "1.234,5" → 1234.5
double parseBrNumber(String raw) {
  var t = raw.trim().replaceAll(' ', '');
  if (t.isEmpty) return 0;
  if (t.contains(',')) {
    t = t.replaceAll('.', '').replaceAll(',', '.');
  } else if (RegExp(r'^\d{1,3}(\.\d{3})+$').hasMatch(t)) {
    t = t.replaceAll('.', ''); // ponto de milhar
  }
  return double.tryParse(t) ?? 0;
}

class VehicleCostCard extends StatefulWidget {
  const VehicleCostCard({super.key, required this.json, required this.onChanged});
  final String? json;
  final ValueChanged<String> onChanged;

  @override
  State<VehicleCostCard> createState() => _VehicleCostCardState();
}

class _VehicleCostCardState extends State<VehicleCostCard> {
  late VehicleCostConfig _c;
  String? _lastEmitted;
  final _ctrls = <String, TextEditingController>{};

  static const _fields = <(String, String, String)>[
    ('fuelPrice', 'Preço do litro do combustível', 'R\$'),
    ('kmPerLiter', 'Consumo médio', 'km/l'),
    ('tireSetPrice', 'Jogo de pneus', 'R\$'),
    ('tireLifeKm', 'Duração do jogo de pneus', 'km'),
    ('annualDocs', 'Documentação anual (IPVA, licenciamento, seguro)', 'R\$'),
    ('annualKm', 'Km rodados por ano', 'km'),
    ('maintenancePerKm', 'Reserva de manutenção', 'R\$/km'),
    ('vehicleValue', 'Valor de mercado do veículo', 'R\$'),
    ('depreciationPct10k', 'Perda de valor a cada 10 mil km', '%'),
  ];

  double _get(String k) => switch (k) {
        'fuelPrice' => _c.fuelPrice,
        'kmPerLiter' => _c.kmPerLiter,
        'tireSetPrice' => _c.tireSetPrice,
        'tireLifeKm' => _c.tireLifeKm,
        'annualDocs' => _c.annualDocs,
        'annualKm' => _c.annualKm,
        'maintenancePerKm' => _c.maintenancePerKm,
        'vehicleValue' => _c.vehicleValue,
        _ => _c.depreciationPct10k,
      };

  void _set(String k, double v) {
    switch (k) {
      case 'fuelPrice': _c.fuelPrice = v;
      case 'kmPerLiter': _c.kmPerLiter = v;
      case 'tireSetPrice': _c.tireSetPrice = v;
      case 'tireLifeKm': _c.tireLifeKm = v;
      case 'annualDocs': _c.annualDocs = v;
      case 'annualKm': _c.annualKm = v;
      case 'maintenancePerKm': _c.maintenancePerKm = v;
      case 'vehicleValue': _c.vehicleValue = v;
      default: _c.depreciationPct10k = v;
    }
  }

  String _fmt(double v) => v == 0 ? '' : (v % 1 == 0 ? v.toStringAsFixed(0) : v.toString()).replaceAll('.', ',');

  void _load(String? json) {
    _c = VehicleCostConfig.fromJson(json);
    for (final f in _fields) {
      (_ctrls[f.$1] ??= TextEditingController()).text = _fmt(_get(f.$1));
    }
  }

  @override
  void initState() {
    super.initState();
    _load(widget.json);
  }

  @override
  void didUpdateWidget(covariant VehicleCostCard old) {
    super.didUpdateWidget(old);
    // Configurações carregadas depois (assíncrono) ou trocadas por fora
    if (widget.json != old.json && widget.json != _lastEmitted) setState(() => _load(widget.json));
  }

  @override
  void dispose() {
    for (final c in _ctrls.values) {
      c.dispose();
    }
    super.dispose();
  }

  void _emit() {
    _lastEmitted = _c.toJson();
    widget.onChanged(_lastEmitted!);
    setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    String brl(double v) => VehicleCostConfig.brl(v, 3);
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Neon.surface,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: const Color(0xFF22C55E).withValues(alpha: 0.5)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(children: [
            const Icon(Icons.local_gas_station_rounded, color: Color(0xFF22C55E), size: 20),
            const SizedBox(width: 8),
            const Expanded(
              child: Text('Custos do Veículo',
                  style: TextStyle(color: Colors.white, fontSize: 15, fontWeight: FontWeight.w900)),
            ),
            Switch(
              value: _c.showOnOverlay,
              activeTrackColor: const Color(0xFF22C55E),
              onChanged: (v) {
                _c.showOnOverlay = v;
                _emit();
              },
            ),
          ]),
          const Text(
            'Mostra na tarja "Custo R\$ X • Líquido R\$ Y" (km da oferta × custo por km). Campos vazios não contam.',
            style: TextStyle(color: Neon.textDim, fontSize: 12),
          ),
          const SizedBox(height: 10),
          for (final f in _fields)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: TextField(
                controller: _ctrls[f.$1],
                keyboardType: const TextInputType.numberWithOptions(decimal: true),
                decoration: InputDecoration(
                  labelText: f.$2,
                  suffixText: f.$3,
                  isDense: true,
                  border: const OutlineInputBorder(),
                ),
                onChanged: (t) {
                  _set(f.$1, parseBrNumber(t));
                  _emit();
                },
              ),
            ),
          const Text(
            'Depreciação: quanto o carro perde de valor a cada 10 mil km a mais (referência de mercado: 1% a 3%). '
            'Ex.: R\$ 60.000 × 2% = R\$ 1.200 a cada 10 mil km = R\$ 0,12/km.',
            style: TextStyle(color: Neon.textDim, fontSize: 11.5),
          ),
          const SizedBox(height: 10),
          Container(
            width: double.infinity,
            padding: const EdgeInsets.all(10),
            decoration: BoxDecoration(color: Neon.surfaceHi, borderRadius: BorderRadius.circular(10)),
            child: Text(
              'Custo por km: ${brl(_c.perKm)}\n'
              'combustível ${brl(_c.fuel)} · pneus ${brl(_c.tires)} · documentação ${brl(_c.docs)}\n'
              'manutenção ${brl(_c.maintenancePerKm)} · depreciação ${brl(_c.depreciation)}',
              style: const TextStyle(color: Colors.white, fontSize: 12.5, height: 1.4),
            ),
          ),
        ],
      ),
    );
  }
}
