import 'package:flutter/material.dart';

import '../bridge.dart';
import '../services/gemini_service.dart';
import '../services/vehicle_cost.dart';
import '../services/vehicle_lookup.dart';
import '../theme.dart';

/// "6,19" → 6.19; "60.000" → 60000; "0.10" → 0.1; "1.234,5" → 1234.5
double parseBrNumber(String raw) {
  var t = raw.trim().replaceAll(' ', '').replaceAll('R\$', '');
  if (t.isEmpty) return 0;
  if (t.contains(',')) {
    t = t.replaceAll('.', '').replaceAll(',', '.');
  } else if (RegExp(r'^\d{1,3}(\.\d{3})+$').hasMatch(t)) {
    t = t.replaceAll('.', ''); // ponto de milhar
  }
  return double.tryParse(t) ?? 0;
}

/// Settings → Custos do Veículo. Marca/modelo/ano pela Tabela FIPE (valor de mercado) e estimativa de pneus e óleo
/// pela IA; o motorista confere/edita. Resultado: custo operacional por km (somente leitura), usado na tarja
/// ("Custo R$ X" = deslocamento total da corrida × custo/km) e no Assistente.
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
  bool _busy = false;
  String? _status;

  /// Abastecimentos registrados: o rendimento e o preço de cada energia seguem eles (19/12).
  FuelLogStatus? _fuelLog;

  Future<void> _loadFuel() async {
    final f = await Native.fuelLog();
    if (mounted) setState(() => _fuelLog = f);
  }

  /// "Pelos abastecimentos: média de 4 (6,38 km/l) e preço do último (18/12)." — null sem abastecimento da energia.
  String? _fuelNote(FuelKind f) {
    final es = _fuelLog?.entriesOf(f.id) ?? const <FuelEntry>[];
    final avg = _fuelLog?.averageOf(f.id);
    if (es.isEmpty || avg == null) return null;
    final d = es.last.at;
    String two(int v) => v.toString().padLeft(2, '0');
    return 'Pelos abastecimentos: média de ${es.length} (${avg.toStringAsFixed(2).replaceAll('.', ',')} ${f.perUnit}) '
        'e preço do último (${two(d.day)}/${two(d.month)}). O preço digitado aqui já vem no próximo abastecimento.';
  }

  static const _own = 'quitado,financiado';
  static const _rent = 'alugado';

  /// (campo, rótulo, unidade, situações em que aparece)
  static const _fields = <(String, String, String, String)>[
    ('rentWeekly', 'Aluguel', 'R\$/semana', _rent),
    ('weeklyKm', 'Km rodados por semana', 'km', _rent),
    ('rentKmAllowanceWeekly', 'Franquia de km por semana (0 = livre)', 'km', _rent),
    ('rentExcessPerKm', 'Valor do km excedente', 'R\$/km', _rent),
    ('financingMonthly', 'Parcela do financiamento', 'R\$/mês', 'financiado'),
    ('tireSetPrice', 'Jogo de pneus', 'R\$', _own),
    ('tireLifeKm', 'Duração do jogo de pneus', 'km', _own),
    ('oilChangePrice', 'Troca de óleo (com filtro)', 'R\$', _own),
    ('oilIntervalKm', 'Troca de óleo a cada', 'km', _own),
    ('annualDocs', 'Documentação anual (IPVA, licenciamento, seguro)', 'R\$', _own),
    ('annualKm', 'Km rodados por ano', 'km', _own),
    ('maintenanceMonthly', 'Reserva de manutenção', 'R\$/mês', _own),
    ('vehicleValue', 'Valor de mercado do veículo', 'R\$', _own),
    ('depreciationPct10k', 'Depreciação a cada 10 mil km', '%', _own),
  ];

  double _get(String k) => switch (k) {
        'tireSetPrice' => _c.tireSetPrice,
        'tireLifeKm' => _c.tireLifeKm,
        'oilChangePrice' => _c.oilChangePrice,
        'oilIntervalKm' => _c.oilIntervalKm,
        'annualDocs' => _c.annualDocs,
        'annualKm' => _c.annualKm,
        'maintenanceMonthly' => _c.maintenanceMonthly,
        'vehicleValue' => _c.vehicleValue,
        'financingMonthly' => _c.financingMonthly,
        'rentWeekly' => _c.rentWeekly,
        'weeklyKm' => _c.weeklyKm,
        'rentKmAllowanceWeekly' => _c.rentKmAllowanceWeekly,
        'rentExcessPerKm' => _c.rentExcessPerKm,
        _ => _c.depreciationPct10k,
      };

  void _set(String k, double v) {
    switch (k) {
      case 'tireSetPrice': _c.tireSetPrice = v;
      case 'tireLifeKm': _c.tireLifeKm = v;
      case 'oilChangePrice': _c.oilChangePrice = v;
      case 'oilIntervalKm': _c.oilIntervalKm = v;
      case 'annualDocs': _c.annualDocs = v;
      case 'annualKm': _c.annualKm = v;
      case 'maintenanceMonthly': _c.maintenanceMonthly = v;
      case 'vehicleValue': _c.vehicleValue = v;
      case 'financingMonthly': _c.financingMonthly = v;
      case 'rentWeekly': _c.rentWeekly = v;
      case 'weeklyKm': _c.weeklyKm = v;
      case 'rentKmAllowanceWeekly': _c.rentKmAllowanceWeekly = v;
      case 'rentExcessPerKm': _c.rentExcessPerKm = v;
      default: _c.depreciationPct10k = v;
    }
  }

  String _fmt(double v) => v == 0 ? '' : (v % 1 == 0 ? v.toStringAsFixed(0) : v.toString()).replaceAll('.', ',');

  void _load(String? json) {
    _c = VehicleCostConfig.fromJson(json);
    for (final f in _fields) {
      (_ctrls[f.$1] ??= TextEditingController()).text = _fmt(_get(f.$1));
    }
    for (final k in FuelKind.all) {
      (_ctrls['price_${k.id}'] ??= TextEditingController()).text = _fmt(_c.fuelPrices[k.id] ?? 0);
      (_ctrls['eff_${k.id}'] ??= TextEditingController()).text = _fmt(_c.fuelEfficiency[k.id] ?? 0);
    }
  }

  /// Campos que não valem para o carro: troca de óleo não existe no elétrico.
  bool _fieldApplies(String k) => !(_c.isElectric && (k == 'oilChangePrice' || k == 'oilIntervalKm'));

  Widget _chips<T>(List<(T, String)> opts, T selected, ValueChanged<T> onPick) => Wrap(spacing: 8, runSpacing: 8, children: [
        for (final o in opts)
          ChoiceChip(label: Text(o.$2), selected: selected == o.$1, onSelected: (_) => onPick(o.$1)),
      ]);

  Widget _label(String t) => Padding(
        padding: const EdgeInsets.only(top: 6, bottom: 4),
        child: Text(t, style: TextStyle(color: Neon.white70, fontSize: 12, fontWeight: FontWeight.w700)),
      );

  Widget _numField(String key, String label, String suffix, ValueChanged<double> onValue) => TextField(
        controller: _ctrls[key],
        keyboardType: const TextInputType.numberWithOptions(decimal: true),
        decoration: InputDecoration(labelText: label, suffixText: suffix, isDense: true, border: const OutlineInputBorder()),
        onChanged: (t) {
          onValue(parseBrNumber(t));
          _emit();
        },
      );

  /// Motor e energia: tipo de motor, kit GNV, energia em uso agora e preço/rendimento de cada uma.
  List<Widget> _energySection() {
    final fuels = _c.availableFuels;
    final inUse = _c.fuelInUse;
    return [
      _label('Motor do carro'),
      _chips<String>(powertrains, _c.powertrain, (v) {
        _c.powertrain = v;
        _emit();
      }),
      if (!_c.isElectric) ...[
        _label('Usa GNV? (kit instalado no carro)'),
        _chips<bool>(const [(false, 'Não'), (true, 'Sim, tem kit GNV')], _c.hasGnv, (v) {
          _c.hasGnv = v;
          _emit();
        }),
      ],
      if (fuels.length > 1) ...[
        _label('Em uso agora'),
        _chips<String>([for (final f in fuels) (f.id, f.label)], inUse.id, (v) {
          _c.fuelInUse = FuelKind.of(v);
          _emit();
        }),
        Padding(
          padding: const EdgeInsets.only(top: 4),
          child: Text('O custo por km e a média do Início usam a energia em uso.',
              style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
        ),
      ],
      const SizedBox(height: 10),
      for (final f in fuels) ...[
        Padding(
          padding: const EdgeInsets.only(bottom: 8),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Expanded(
              child: _numField('price_${f.id}', fuels.length > 1 ? '${f.label}: preço do ${f.unitLong}' : 'Preço do ${f.unitLong}',
                  'R\$', (v) => _c.fuelPrices[f.id] = v),
            ),
            const SizedBox(width: 8),
            Expanded(child: _numField('eff_${f.id}', 'Rendimento', f.perUnit, (v) => _c.fuelEfficiency[f.id] = v)),
          ]),
        ),
        if (_fuelNote(f) case final note?)
          Padding(
            padding: const EdgeInsets.only(bottom: 10),
            child: Text(note, style: AppText.caption.copyWith(color: Neon.textDim)),
          ),
      ],
    ];
  }

  void _setField(String k, double v) {
    _set(k, v);
    _ctrls[k]?.text = _fmt(v);
  }

  @override
  void initState() {
    super.initState();
    _load(widget.json);
    _loadFuel();
  }

  @override
  void didUpdateWidget(covariant VehicleCostCard old) {
    super.didUpdateWidget(old);
    if (widget.json != old.json && widget.json != _lastEmitted) {
      setState(() => _load(widget.json));
      _loadFuel(); // um abastecimento mudou o preço ou a média
    }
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

  /// Lista com busca (marcas e modelos da FIPE são centenas).
  Future<Map<String, String>?> _pick(String title, List<Map<String, String>> items) {
    return showDialog<Map<String, String>>(
      context: context,
      builder: (ctx) {
        var q = '';
        return StatefulBuilder(builder: (ctx, setD) {
          final shown = items.where((e) => e['nome']!.toLowerCase().contains(q.toLowerCase())).toList();
          return AlertDialog(
            backgroundColor: Neon.surface,
            title: Text(title, style: const TextStyle(fontSize: 16)),
            contentPadding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
            content: SizedBox(
              width: double.maxFinite,
              height: 420,
              child: Column(children: [
                TextField(
                  autofocus: true,
                  decoration: const InputDecoration(hintText: 'Buscar…', isDense: true, prefixIcon: Icon(Icons.search)),
                  onChanged: (v) => setD(() => q = v),
                ),
                const SizedBox(height: 6),
                Expanded(
                  child: ListView.builder(
                    itemCount: shown.length,
                    itemBuilder: (_, i) => ListTile(
                      dense: true,
                      title: Text(shown[i]['nome']!, style: const TextStyle(fontSize: 13.5)),
                      onTap: () => Navigator.pop(ctx, shown[i]),
                    ),
                  ),
                ),
              ]),
            ),
            actions: [TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Cancelar'))],
          );
        });
      },
    );
  }

  Future<void> _chooseVehicle() async {
    setState(() {
      _busy = true;
      _status = 'Carregando marcas da Tabela FIPE…';
    });
    try {
      final brand = await _pick('Marca', await VehicleLookup.brands());
      if (brand == null) return;
      setState(() => _status = 'Carregando modelos…');
      final model = await _pick('Modelo', await VehicleLookup.models(brand['codigo']!));
      if (model == null) return;
      setState(() => _status = 'Carregando anos…');
      final year = await _pick('Ano', await VehicleLookup.years(brand['codigo']!, model['codigo']!));
      if (year == null) return;
      _c.fipeBrand = brand['codigo']!;
      _c.fipeModel = model['codigo']!;
      _c.fipeYear = year['codigo']!;
      _c.vehicle = '${brand['nome']} ${model['nome']} ${year['nome']}';
      // Motor pelo nome do modelo na FIPE ("... Elétrico", "... Diesel", "... Flex"); o motorista pode trocar
      final n = '${model['nome']} ${year['nome']}'.toLowerCase();
      if (RegExp(r'el[eé]tric|\bev\b|\bbev\b').hasMatch(n)) {
        _c.powertrain = 'eletrico';
      } else if (n.contains('diesel')) {
        _c.powertrain = 'diesel';
      } else if (n.contains('flex')) {
        _c.powertrain = 'flex';
      }
      _emit();
      await _fetchValues();
    } catch (e) {
      setState(() => _status = 'Não foi possível consultar a Tabela FIPE: $e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// Valor FIPE + estimativa de pneus e óleo pela IA. Sobrescreve os campos (o motorista pode corrigir depois).
  Future<void> _fetchValues() async {
    if (_c.fipeBrand.isEmpty) return;
    setState(() {
      _busy = true;
      _status = 'Buscando valor na Tabela FIPE…';
    });
    final msgs = <String>[];
    if (_c.isRented) {
      // Alugado: pneus, óleo, valor de mercado e depreciação são da locadora — nada a buscar
      setState(() {
        _busy = false;
        _status = 'Carro alugado: pneus, óleo e valor do carro ficam por conta da locadora.';
      });
      return;
    }
    try {
      final f = await VehicleLookup.fipeValue(_c.fipeBrand, _c.fipeModel, _c.fipeYear);
      if (f.value > 0) {
        _setField('vehicleValue', f.value);
        _c.fipeReference = f.reference;
        msgs.add('Valor FIPE ${VehicleCostConfig.brl(f.value, 0)} (${f.reference})');
      }
    } catch (e) {
      msgs.add('FIPE indisponível ($e)');
    }
    if (GeminiAssistantService.instance.isConfigured) {
      setState(() => _status = 'Estimando pneus e troca de óleo com a IA…');
      try {
        final p = await VehicleLookup.estimateParts(_c.vehicle);
        if (p.tireSet > 0) _setField('tireSetPrice', p.tireSet);
        if (p.tireLifeKm > 0) _setField('tireLifeKm', p.tireLifeKm);
        if (p.oilChange > 0) _setField('oilChangePrice', p.oilChange);
        if (p.oilIntervalKm > 0) _setField('oilIntervalKm', p.oilIntervalKm);
        msgs.add('Pneus e óleo: estimativa da IA — confira com o seu preço');
      } catch (e) {
        msgs.add('IA não estimou pneus/óleo ($e)');
      }
    } else {
      msgs.add('Configure a IA no Assistente para estimar pneus e óleo');
    }
    _emit();
    if (mounted) {
      setState(() {
        _busy = false;
        _status = msgs.join('\n');
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    String brl3(double v) => VehicleCostConfig.brl(v, 3);
    const green = Color(0xFF22C55E);
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Neon.surface,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: green.withValues(alpha: 0.5)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(children: [
            const Icon(Icons.local_gas_station_rounded, color: green, size: 20),
            const SizedBox(width: 8),
            Expanded(
              child: Text('Custos do Veículo', style: TextStyle(color: Neon.white, fontSize: 15, fontWeight: FontWeight.w900)),
            ),
            Switch(
              value: _c.showOnOverlay,
              activeTrackColor: green,
              onChanged: (v) {
                _c.showOnOverlay = v;
                _emit();
              },
            ),
          ]),
          Text('Na tarja: "Custo R\$ X" = deslocamento total da corrida × custo operacional por km.',
              style: TextStyle(color: Neon.textDim, fontSize: 12)),
          const SizedBox(height: 10),

          // Situação do carro: define quais custos entram
          Text('O carro é', style: TextStyle(color: Neon.white70, fontSize: 12, fontWeight: FontWeight.w700)),
          const SizedBox(height: 4),
          Wrap(spacing: 8, children: [
            for (final o in const [('quitado', 'Quitado'), ('financiado', 'Financiado'), ('alugado', 'Alugado')])
              ChoiceChip(
                label: Text(o.$2),
                selected: _c.ownership == o.$1,
                onSelected: (_) {
                  _c.ownership = o.$1;
                  _emit();
                },
              ),
          ]),
          Padding(
            padding: const EdgeInsets.only(top: 4, bottom: 6),
            child: Text(
              switch (_c.ownership) {
                'alugado' => 'Alugado: combustível + aluguel (e km excedente). Pneus, óleo, documentos, manutenção e depreciação são da locadora.',
                'financiado' => 'Financiado: todos os custos do carro próprio + a parcela do financiamento.',
                _ => 'Quitado: combustível, pneus, óleo, documentação, manutenção e depreciação.',
              },
              style: TextStyle(color: Neon.textDim, fontSize: 11.5),
            ),
          ),

          // Veículo (Tabela FIPE) + busca de valores
          Row(children: [
            Expanded(
              child: OutlinedButton.icon(
                onPressed: _busy ? null : _chooseVehicle,
                icon: const Icon(Icons.directions_car_rounded, size: 18),
                label: Text(_c.vehicle.isEmpty ? 'Escolher marca, modelo e ano' : _c.vehicle,
                    maxLines: 2, overflow: TextOverflow.ellipsis),
              ),
            ),
            if (_c.fipeBrand.isNotEmpty) ...[
              const SizedBox(width: 6),
              IconButton(
                tooltip: 'Buscar valores de novo',
                onPressed: _busy ? null : _fetchValues,
                icon: const Icon(Icons.travel_explore_rounded, color: green),
              ),
            ],
          ]),
          if (_busy) const Padding(padding: EdgeInsets.only(top: 6), child: LinearProgressIndicator(minHeight: 2)),
          if (_status != null)
            Padding(
              padding: const EdgeInsets.only(top: 6),
              child: Text(_status!, style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
            ),
          const SizedBox(height: 10),

          ..._energySection(),
          for (final f in _fields.where((f) => f.$4.split(',').contains(_c.ownership) && _fieldApplies(f.$1))) ...[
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
                  helperText: f.$1 == 'vehicleValue' && _c.fipeReference.isNotEmpty ? 'Tabela FIPE · ${_c.fipeReference}' : null,
                ),
                onChanged: (t) {
                  _set(f.$1, parseBrNumber(t));
                  _emit();
                },
              ),
            ),
            if (f.$1 == 'depreciationPct10k')
              Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: Wrap(spacing: 6, children: [
                  for (final p in const [1.0, 2.0, 3.0])
                    ChoiceChip(
                      label: Text('${p.toStringAsFixed(0)}%'),
                      selected: _c.depreciationPct10k == p,
                      onSelected: (_) {
                        _setField('depreciationPct10k', p);
                        _emit();
                      },
                    ),
                  Padding(
                    padding: EdgeInsets.only(top: 8),
                    child: Text('sugestões (mercado: 1% a 3%)', style: TextStyle(color: Neon.textDim, fontSize: 11)),
                  ),
                ]),
              ),
          ],

          // Somente leitura: custo operacional por km
          InputDecorator(
            decoration: const InputDecoration(
              labelText: 'Custo operacional por km (calculado)',
              border: OutlineInputBorder(),
              isDense: true,
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(brl3(_c.perKm), style: const TextStyle(color: green, fontSize: 20, fontWeight: FontWeight.w900)),
                const SizedBox(height: 4),
                Text(
                  _c.isRented
                      ? '${_c.isElectric ? 'energia' : 'combustível'} ${brl3(_c.fuel)} · aluguel ${brl3(_c.rent)} · km excedente ${brl3(_c.rentExcess)}'
                      : '${_c.isElectric ? 'energia' : 'combustível'} ${brl3(_c.fuel)} · pneus ${brl3(_c.tires)}'
                          '${_c.isElectric ? '' : ' · óleo ${brl3(_c.oil)}'}\n'
                          'documentação ${brl3(_c.docs)} · manutenção ${brl3(_c.maintenance)} · depreciação ${brl3(_c.depreciation)}'
                          '${_c.isFinanced ? ' · parcela ${brl3(_c.financing)}' : ''}',
                  style: TextStyle(color: Neon.white70, fontSize: 11.5, height: 1.4),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
