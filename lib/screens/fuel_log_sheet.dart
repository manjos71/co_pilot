import 'package:flutter/material.dart';

import '../bridge.dart';
import '../services/vehicle_cost.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';
import '../widgets/chart_view.dart';
import '../widgets/ui_states.dart';
import 'indrive_wallet_sheet.dart' show parseBrlAmount, walletBrl;

/// "12,5" (uma casa, vírgula).
String kmlText(double v) => v.toStringAsFixed(1).replaceAll('.', ',');

/// Custo por km com a média atual (preço do último abastecimento ÷ média acumulada) e a tendência em relação a antes
/// do último abastecimento: 1 = subiu, -1 = caiu, 0 = igual ou sem abastecimento anterior. [es] = uma energia só.
({double perKm, int trend})? fuelCostTrend(List<FuelEntry> es) {
  if (es.isEmpty) return null;
  double cost(FuelEntry e) => e.average > 0 ? e.price / e.average : 0;
  final now = cost(es.last);
  if (now <= 0) return null;
  if (es.length < 2) return (perKm: now, trend: 0);
  final before = cost(es[es.length - 2]);
  final d = now - before;
  return (perKm: now, trend: before <= 0 || d.abs() < 0.001 ? 0 : (d > 0 ? 1 : -1));
}

String _dm(DateTime d) => '${d.day.toString().padLeft(2, '0')}/${d.month.toString().padLeft(2, '0')}';

String _fmtField(double v) => v % 1 == 0 ? v.toStringAsFixed(0) : v.toStringAsFixed(2).replaceAll('.', ',');

/// Gráfico de linha do rendimento de cada abastecimento e da média acumulada (de uma energia).
ChartSpec fuelChart(List<FuelEntry> es, FuelKind kind) {
  final ys = [for (final e in es) ...[e.kmPerLiter, e.average]];
  final lo = ys.reduce((a, b) => a < b ? a : b), hi = ys.reduce((a, b) => a > b ? a : b);
  final step = hi - lo > 8 ? 2.0 : 1.0;
  return ChartSpec(
    title: '${kind.perUnit} por abastecimento',
    kind: ChartKind.line,
    xLabel: 'Abastecimento',
    yLabel: kind.perUnit,
    xStartMin: 0,
    xEndMin: (es.length - 1).toDouble(),
    xStepMin: 1,
    yStep: step,
    yMin: ((lo - step) / step).floorToDouble() * step,
    xTickLabels: [for (final e in es) _dm(e.at)],
    valueDecimals: 1,
    series: [
      ChartSeries('${kind.perUnit} do abastecimento',
          [for (var i = 0; i < es.length; i++) ChartPoint(i.toDouble(), es[i].kmPerLiter)]),
      ChartSeries('Média acumulada', [for (var i = 0; i < es.length; i++) ChartPoint(i.toDouble(), es[i].average)]),
    ],
  );
}

/// Estado compartilhado entre o corpo e o rodapé da gaveta.
class _FuelForm {
  _FuelForm(FuelLogStatus status, this.cfg, this.onFuelInUse)
      : status = ValueNotifier(status),
        fuel = ValueNotifier(cfg.fuelInUse) {
    _fillPrice();
  }
  final VehicleCostConfig cfg;
  final ValueChanged<FuelKind>? onFuelInUse;
  final ValueNotifier<FuelLogStatus> status;
  final ValueNotifier<FuelKind> fuel;
  final km = TextEditingController();
  final amount = TextEditingController();
  final price = TextEditingController();
  final saving = ValueNotifier<bool>(false);
  final undo = ValueNotifier<FuelEntry?>(null); // último apagado, para "Desfazer"
  final editing = ValueNotifier<FuelEntry?>(null); // abastecimento sendo corrigido

  void _fillPrice() {
    final p = cfg.fuelPrices[fuel.value.id] ?? 0;
    price.text = p > 0 ? p.toStringAsFixed(2).replaceAll('.', ',') : '';
  }

  /// Troca a energia: fora da correção, ela passa a ser a "em uso agora" (vale no Início e no custo por km).
  void pickFuel(FuelKind k) {
    if (k.id == fuel.value.id) return;
    fuel.value = k;
    if (editing.value == null) {
      _fillPrice();
      onFuelInUse?.call(k);
    }
  }

  void startEdit(FuelEntry e) {
    editing.value = e;
    fuel.value = FuelKind.of(e.fuel);
    km.text = _fmtField(e.km);
    amount.text = _fmtField(e.amount);
    price.text = _fmtField(e.price);
  }

  void cancelEdit() {
    editing.value = null;
    fuel.value = cfg.fuelInUse;
    km.clear();
    amount.clear();
    _fillPrice();
  }

  double? get kmV => parseBrlAmount(km.text);
  double? get amountV => parseBrlAmount(amount.text);
  double? get priceV => parseBrlAmount(price.text);
  double? get units => amountV != null && priceV != null ? amountV! / priceV! : null;
  double? get perUnit => units != null && kmV != null && units! > 0 ? kmV! / units! : null;
  bool get valid => perUnit != null;
}

/// Gaveta "Abastecimento" (ou "Recarga", no elétrico): registra odômetro parcial + valor pago, mostra a média da
/// energia em uso e o gráfico; toque num abastecimento corrige, deslizar apaga (com "Desfazer").
/// [onFuelInUse] grava a troca da energia em uso nas configurações.
Future<FuelLogStatus?> showFuelLogSheet(BuildContext context,
    {required VehicleCostConfig cfg, ValueChanged<FuelKind>? onFuelInUse}) async {
  final status = await Native.fuelLog();
  if (!context.mounted) return null;
  if (status == null) {
    ScaffoldMessenger.of(context)
        .showSnackBar(const SnackBar(content: Text('Não foi possível ler os abastecimentos.')));
    return null;
  }
  final form = _FuelForm(status, cfg, onFuelInUse);
  final electric = cfg.isElectric;
  final saved = await showAppSheet<({FuelLogStatus status, bool edited})>(
    context,
    title: electric ? 'Recarga' : 'Abastecimento',
    subtitle: electric ? 'Odômetro parcial e valor da recarga' : 'Odômetro parcial e valor pago',
    icon: electric ? Icons.ev_station_rounded : Icons.local_gas_station_rounded,
    iconColor: Neon.cyan,
    builder: (ctx) => _FuelBody(form: form),
    footer: (ctx) => _FuelFooter(form: form),
  );
  if (saved != null && context.mounted) {
    final k = form.fuel.value;
    final avg = saved.status.averageOf(k.id);
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
        content: Text(saved.edited
            ? 'Abastecimento corrigido${avg == null ? '' : ' · média ${kmlText(avg)} ${k.perUnit}'}'
            : '${kmlText(form.units ?? 0)} ${k.unit} · ${kmlText(form.perUnit ?? 0)} ${k.perUnit}'
                '${avg == null ? '' : ' · média ${kmlText(avg)} ${k.perUnit}'}')));
  }
  return saved?.status ?? form.status.value;
}

class _FuelBody extends StatelessWidget {
  const _FuelBody({required this.form});
  final _FuelForm form;

  Future<void> _delete(BuildContext context, FuelEntry e) async {
    if (form.editing.value?.id == e.id) form.cancelEdit();
    try {
      final r = await Native.deleteFuelEntry(e.id);
      if (r != null) form.status.value = r;
      form.undo.value = e;
    } catch (_) {
      if (context.mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(const SnackBar(content: Text('Não foi possível apagar. Tente de novo.')));
      }
    }
  }

  Future<void> _undo() async {
    final e = form.undo.value;
    if (e == null) return;
    form.undo.value = null;
    try {
      final r = await Native.deleteFuelEntry(e.id, deleted: false);
      if (r != null) form.status.value = r;
    } catch (_) {}
  }

  @override
  Widget build(BuildContext context) {
    final dim = AppText.caption.copyWith(color: Neon.textDim);
    final fuels = form.cfg.availableFuels;
    return AnimatedBuilder(
      animation: Listenable.merge([form.fuel, form.editing]),
      builder: (context, _) {
        final k = form.fuel.value;
        final editing = form.editing.value;
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [
            if (editing != null)
              Container(
                margin: const EdgeInsets.only(bottom: 12),
                padding: const EdgeInsets.fromLTRB(12, 4, 4, 4),
                decoration: ShapeDecoration(color: Neon.cyan.withValues(alpha: 0.12), shape: Radii.shape(Radii.sm)),
                child: Row(children: [
                  Icon(Icons.edit_rounded, size: 18, color: Neon.cyan),
                  const SizedBox(width: 8),
                  Expanded(child: Text('Corrigindo o abastecimento de ${_dm(editing.at)}', style: AppText.body)),
                  TextButton(onPressed: form.cancelEdit, child: const Text('Cancelar')),
                ]),
              ),
            if (fuels.length > 1) ...[
              Text(editing != null ? 'Energia deste abastecimento' : 'Em uso agora', style: dim),
              const SizedBox(height: 6),
              Wrap(spacing: 8, runSpacing: 8, children: [
                for (final f in fuels)
                  ChoiceChip(label: Text(f.label), selected: f.id == k.id, onSelected: (_) => form.pickFuel(f)),
              ]),
              const SizedBox(height: 14),
            ],
            TextField(
              controller: form.km,
              autofocus: editing == null,
              keyboardType: const TextInputType.numberWithOptions(decimal: true),
              decoration: InputDecoration(
                labelText: 'Odômetro parcial',
                suffixText: 'km',
                helperMaxLines: 2,
                helperText: k.electric
                    ? 'Os km desde a última recarga (antes de zerar).'
                    : 'Os km desde o último abastecimento (antes de zerar).',
              ),
            ),
            const SizedBox(height: 12),
            Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Expanded(
                child: TextField(
                  controller: form.amount,
                  keyboardType: const TextInputType.numberWithOptions(decimal: true),
                  decoration: const InputDecoration(labelText: 'Valor pago', prefixText: 'R\$ '),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: TextField(
                  controller: form.price,
                  keyboardType: const TextInputType.numberWithOptions(decimal: true),
                  decoration: InputDecoration(labelText: 'Preço do ${k.unitLong}', prefixText: 'R\$ '),
                ),
              ),
            ]),
            const SizedBox(height: 8),
            AnimatedBuilder(
              animation: Listenable.merge([form.km, form.amount, form.price]),
              builder: (_, __) {
                final u = form.units, r = form.perUnit;
                if (u == null) return const SizedBox.shrink();
                final unitText = k.unit == 'l' ? 'litros' : k.unit;
                return Text(
                  '${kmlText(u)} $unitText${r == null ? '' : ' · ${kmlText(r)} ${k.perUnit} neste abastecimento'}',
                  style: AppText.body.copyWith(color: Neon.cyan, fontWeight: FontWeight.w600),
                );
              },
            ),
            const SizedBox(height: 20),
            ValueListenableBuilder<FuelLogStatus>(
              valueListenable: form.status,
              builder: (context, s, _) {
                final es = s.entriesOf(k.id);
                final sum = s.byFuel[k.id];
                if (es.isEmpty || sum == null) {
                  return Column(children: [
                    _undoRow(dim),
                    EmptyState(
                      compact: true,
                      icon: k.electric ? Icons.ev_station_rounded : Icons.local_gas_station_rounded,
                      title: 'Nenhum abastecimento de ${k.label.toLowerCase()} ainda',
                      message: 'Ao abastecer, anote o odômetro parcial e o valor pago. A média de ${k.perUnit} aparece '
                          'aqui e fica mais certa a cada abastecimento.',
                    ),
                  ]);
                }
                final unitsText = k.unit == 'l' ? 'litros' : k.unit;
                return Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(fuels.length > 1 ? 'Média · ${k.label}' : 'Média geral', style: dim),
                    Text('${kmlText(sum.average)} ${k.perUnit}',
                        style: AppText.largeTitle.copyWith(fontFeatures: const [FontFeature.tabularFigures()])),
                    Text(
                      '${sum.count} ${sum.count == 1 ? 'abastecimento' : 'abastecimentos'} · '
                      '${sum.totalKm.round()} km · ${kmlText(sum.totalLiters)} $unitsText',
                      style: dim,
                    ),
                    if (es.length >= 2) ...[
                      const SizedBox(height: 16),
                      ChartView(spec: fuelChart(es, k)),
                    ],
                    const SizedBox(height: 16),
                    _undoRow(dim),
                    Text('Toque para corrigir · deslize para apagar', style: dim),
                    const SizedBox(height: 4),
                    for (final e in es.reversed) _entryRow(context, e, k, editing?.id == e.id),
                  ],
                );
              },
            ),
          ],
        );
      },
    );
  }

  Widget _undoRow(TextStyle dim) => ValueListenableBuilder<FuelEntry?>(
        valueListenable: form.undo,
        builder: (_, u, __) => u == null
            ? const SizedBox.shrink()
            : Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: Row(children: [
                  Expanded(child: Text('Abastecimento de ${_dm(u.at)} apagado', style: dim)),
                  TextButton(onPressed: _undo, child: const Text('Desfazer')),
                ]),
              ),
      );

  Widget _entryRow(BuildContext context, FuelEntry e, FuelKind k, bool selected) {
    final unitText = k.unit == 'l' ? 'l' : k.unit;
    return Dismissible(
      key: ValueKey(e.id),
      direction: DismissDirection.endToStart,
      background: Container(
        alignment: Alignment.centerRight,
        padding: const EdgeInsets.only(right: 16),
        color: Neon.red.withValues(alpha: 0.18),
        child: Icon(Icons.delete_rounded, color: Neon.red),
      ),
      onDismissed: (_) => _delete(context, e),
      child: Pressable(
        onTap: () => form.startEdit(e),
        onLongPress: () => form.startEdit(e),
        child: Container(
          constraints: const BoxConstraints(minHeight: 52),
          padding: const EdgeInsets.symmetric(vertical: 6, horizontal: 4),
          decoration: selected
              ? ShapeDecoration(color: Neon.cyan.withValues(alpha: 0.10), shape: Radii.shape(Radii.sm))
              : null,
          child: Row(children: [
            SizedBox(width: 48, child: Text(_dm(e.at), style: AppText.body)),
            Expanded(
              child: Text(
                '${e.km.round()} km · ${kmlText(e.liters)} $unitText\n${walletBrl(e.amount)}',
                style: AppText.caption.copyWith(color: Neon.textDim),
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
              ),
            ),
            const SizedBox(width: 8),
            Text('${kmlText(e.kmPerLiter)} ${k.perUnit}', style: AppText.body.copyWith(fontWeight: FontWeight.w700)),
          ]),
        ),
      ),
    );
  }
}

class _FuelFooter extends StatelessWidget {
  const _FuelFooter({required this.form});
  final _FuelForm form;

  Future<void> _save(BuildContext context) async {
    final km = form.kmV, amount = form.amountV, price = form.priceV;
    if (km == null || amount == null || price == null) return;
    final editing = form.editing.value;
    form.saving.value = true;
    try {
      final fuel = form.fuel.value.id;
      final r = editing != null
          ? await Native.editFuelEntry(editing.id, km: km, amount: amount, price: price, fuel: fuel)
          : await Native.addFuelEntry(km: km, amount: amount, price: price, fuel: fuel);
      if (r != null && context.mounted) Navigator.pop(context, (status: r, edited: editing != null));
    } catch (_) {
      form.saving.value = false;
      if (context.mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(const SnackBar(content: Text('Não foi possível salvar. Tente de novo.')));
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: Listenable.merge([form.km, form.amount, form.price, form.saving, form.editing]),
      builder: (context, _) {
        final saving = form.saving.value;
        return SizedBox(
          width: double.infinity,
          child: FilledButton(
            onPressed: !form.valid || saving ? null : () => _save(context),
            child: saving
                ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : Text(form.editing.value != null ? 'Salvar correção' : 'Salvar abastecimento'),
          ),
        );
      },
    );
  }
}
