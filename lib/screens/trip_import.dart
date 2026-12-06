import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';

/// Histórico, caminho reverso: cria um card a partir do(s) print(s) da tela de DETALHES de uma corrida feita.
/// Uber e 99 mostram as informações em 2 telas (rolagem não cabe num print): o app pergunta pelo
/// print complementar; sem ele, salva o que tiver. O card sai no mesmo formato dos registrados automaticamente.
Future<bool> importTripFromPrint(BuildContext context) async {
  final messenger = ScaffoldMessenger.of(context);
  var data = await Native.importTripImage();
  if (data == null) return false;
  if (data['success'] != true) {
    if (data['canceled'] != true) {
      messenger.showSnackBar(SnackBar(content: Text('${data['message']}'), backgroundColor: Neon.red));
    }
    return false;
  }
  final source = data['source'] as String?;
  if (!context.mounted) return false;
  if (source != 'inDrive') {
    final missing = <String>[
      if (data['pickup'] == null) 'endereços',
      if (data['price'] == null) 'valor',
      if (data['durationMin'] == null || data['distanceKm'] == null) 'duração/distância',
    ];
    final more = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        backgroundColor: Neon.surface,
        title: const Text('Print complementar'),
        content: Text(
          '${source ?? 'Esta plataforma'} mostra os detalhes em 2 telas. '
          '${missing.isEmpty ? '' : 'Falta: ${missing.join(', ')}. '}'
          'Tem o print da outra parte (rolada) da mesma corrida?',
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Não, salvar assim')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Sim, escolher')),
        ],
      ),
    );
    if (more == true) {
      final b = await Native.importTripImage();
      if (b != null && b['success'] == true) {
        // O 1º print manda; o 2º preenche o que faltou
        data = {
          for (final k in {...data.keys, ...b.keys})
            k: (data[k] == null || (data[k] is List && (data[k] as List).isEmpty)) ? b[k] : data[k],
        };
        final start = data['startMs'] as int?;
        final dur = data['durationMin'] as int?;
        if (data['endMs'] == null && start != null && dur != null) data['endMs'] = start + dur * 60000;
      }
    }
  }
  if (!context.mounted) return false;
  return await _reviewAndSave(context, data);
}

Future<bool> _reviewAndSave(BuildContext context, Map<String, dynamic> d) async {
  String source = (d['source'] as String?) ?? 'Uber';
  final price = TextEditingController(text: (d['price'] as num?)?.toStringAsFixed(2).replaceAll('.', ',') ?? '');
  final km = TextEditingController(text: (d['distanceKm'] as num?)?.toString().replaceAll('.', ',') ?? '');
  final min = TextEditingController(text: (d['durationMin'] as num?)?.toString() ?? '');
  final pickup = TextEditingController(text: d['pickup'] as String? ?? '');
  final dropoff = TextEditingController(text: d['dropoff'] as String? ?? '');
  final startMs = d['startMs'] as int?;
  final endMs = d['endMs'] as int?;
  String fmt(int? ms) {
    if (ms == null) return '—';
    final t = DateTime.fromMillisecondsSinceEpoch(ms);
    String two(int v) => v.toString().padLeft(2, '0');
    return '${two(t.day)}/${two(t.month)}/${t.year % 100} ${two(t.hour)}:${two(t.minute)}';
  }

  Widget field(String label, TextEditingController c, {TextInputType? kb, int lines = 1}) => Padding(
        padding: const EdgeInsets.only(bottom: 8),
        child: TextField(
          controller: c,
          keyboardType: kb,
          minLines: 1,
          maxLines: lines,
          decoration: InputDecoration(labelText: label, isDense: true, border: const OutlineInputBorder()),
        ),
      );

  final ok = await showDialog<bool>(
    context: context,
    builder: (ctx) => StatefulBuilder(
      builder: (ctx, setD) => AlertDialog(
        backgroundColor: Neon.surface,
        title: const Text('Corrida lida do print'),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Wrap(spacing: 6, children: [
                for (final p in const ['Uber', '99', 'inDrive'])
                  ChoiceChip(label: Text(p), selected: source == p, onSelected: (_) => setD(() => source = p)),
              ]),
              const SizedBox(height: 8),
              Text('Início: ${fmt(startMs)}   Fim: ${fmt(endMs)}', style: TextStyle(color: Neon.textDim, fontSize: 12)),
              const SizedBox(height: 10),
              field('Valor (R\$)', price, kb: const TextInputType.numberWithOptions(decimal: true)),
              Row(children: [
                Expanded(child: field('Distância (km)', km, kb: const TextInputType.numberWithOptions(decimal: true))),
                const SizedBox(width: 8),
                Expanded(child: field('Duração (min)', min, kb: TextInputType.number)),
              ]),
              field('Embarque', pickup, lines: 3),
              field('Destino', dropoff, lines: 3),
              Text('Confira e complete o que faltar antes de salvar.',
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
            ],
          ),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancelar')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Salvar no histórico')),
        ],
      ),
    ),
  );
  if (ok != true) return false;
  double? parseNum(TextEditingController c) => double.tryParse(c.text.trim().replaceAll(',', '.'));
  final time = startMs ?? endMs ?? DateTime.now().millisecondsSinceEpoch;
  await Native.addManualHistoryEntry({
    'type': 'ride',
    'auto': true, // mesmo formato dos cards registrados automaticamente
    'source': source,
    'price': parseNum(price) ?? 0.0,
    'tripKm': parseNum(km) ?? 0.0,
    'tripMin': int.tryParse(min.text.trim()) ?? 0,
    'pickupAddress': pickup.text.trim(),
    'dropoffAddress': dropoff.text.trim(),
    'time': time,
    'acceptedAt': time,
    'acceptedVia': 'print',
    if (startMs != null) 'tripStartedAt': startMs,
    'tripEndedAt': endMs ?? time,
    'note': 'Importado de print',
  });
  return true;
}


/// Completa um card do histórico com os dados que faltam, lidos de 1 ou 2 prints da tela de DETALHES da corrida
/// (Uber e 99 não deixam rolar o print: a 2ª imagem traz o resto). Só preenche o que o card não tem; o motorista
/// confere e pode corrigir antes de salvar.
Future<bool> completeTripFromPrints(BuildContext context, OfferRecord item) async {
  final messenger = ScaffoldMessenger.of(context);
  final d = await Native.pickTripPrints();
  if (d == null) return false;
  if (d['success'] != true) {
    if (d['canceled'] != true) {
      messenger.showSnackBar(SnackBar(content: Text('${d['message']}'), backgroundColor: Neon.red));
    }
    return false;
  }
  if (!context.mounted) return false;

  final pPrice = (d['price'] as num?)?.toDouble();
  final pKm = (d['distanceKm'] as num?)?.toDouble();
  final pMin = (d['durationMin'] as num?)?.toInt();
  final pPickup = d['pickup'] as String?;
  final pDropoff = d['dropoff'] as String?;
  final pStart = (d['startMs'] as num?)?.toInt();
  final pEnd = (d['endMs'] as num?)?.toInt();
  final pSource = d['source'] as String?;

  // Só o que falta no card vem do print
  final fromPrint = <String>{};
  T pick<T>(String key, bool missing, T cardValue, T? printValue) {
    if (missing && printValue != null) {
      fromPrint.add(key);
      return printValue;
    }
    return cardValue;
  }

  final price = pick('price', item.price <= 0, item.price, pPrice);
  final km = pick('km', item.totalKm <= 0.1, item.tripKm, pKm);
  final min = pick('min', item.totalMin <= 0, item.tripMin, pMin);
  final pickup = pick('pickup', (item.pickupAddress ?? '').trim().isEmpty, item.pickupAddress ?? '', pPickup);
  final dropoff = pick('dropoff', (item.dropoffAddress ?? '').trim().isEmpty, item.dropoffAddress ?? '', pDropoff);
  final start = pick<int?>('start', item.tripStartedAt == null, item.tripStartedAt, pStart);
  final end = pick<int?>('end', item.tripEndedAt == null, item.tripEndedAt, pEnd);

  final priceC = TextEditingController(text: price > 0 ? price.toStringAsFixed(2).replaceAll('.', ',') : '');
  final kmC = TextEditingController(text: km > 0 ? km.toString().replaceAll('.', ',') : '');
  final minC = TextEditingController(text: min > 0 ? '$min' : '');
  final pickupC = TextEditingController(text: pickup);
  final dropoffC = TextEditingController(text: dropoff);

  String fmt(int? ms) {
    if (ms == null) return '—';
    final t = DateTime.fromMillisecondsSinceEpoch(ms);
    String two(int v) => v.toString().padLeft(2, '0');
    return '${two(t.day)}/${two(t.month)} ${two(t.hour)}:${two(t.minute)}';
  }

  // Avisos: print de outra plataforma ou de outro horário
  final warnings = <String>[
    if (pSource != null && pSource.toLowerCase() != item.source.toLowerCase())
      'O print parece ser da $pSource e o card é da ${item.source}.',
    if (pStart != null && (pStart - item.time).abs() > 3 * 3600 * 1000)
      'O horário do print (${fmt(pStart)}) está longe do card (${fmt(item.time)}).',
  ];

  Widget field(String label, TextEditingController c, String key, {TextInputType? kb, int lines = 1}) => Padding(
        padding: const EdgeInsets.only(bottom: 8),
        child: TextField(
          controller: c,
          keyboardType: kb,
          minLines: 1,
          maxLines: lines,
          decoration: InputDecoration(
            labelText: fromPrint.contains(key) ? '$label • do print' : label,
            labelStyle: fromPrint.contains(key) ? TextStyle(color: Neon.lime) : null,
            isDense: true,
            border: const OutlineInputBorder(),
          ),
        ),
      );

  final ok = await showDialog<bool>(
    context: context,
    builder: (ctx) => AlertDialog(
      backgroundColor: Neon.surface,
      title: Text('Completar ${item.source} de ${fmt(item.time)}'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              fromPrint.isEmpty
                  ? 'O print não trouxe nada que falte neste card.'
                  : 'Lido de ${d['count'] ?? 1} print(s). Os campos marcados "do print" estavam faltando.',
              style: TextStyle(color: Neon.textDim, fontSize: 12),
            ),
            for (final w in warnings)
              Padding(
                padding: const EdgeInsets.only(top: 6),
                child: Text('⚠️ $w', style: TextStyle(color: Neon.amber, fontSize: 12)),
              ),
            const SizedBox(height: 10),
            field('Valor (R\$)', priceC, 'price', kb: const TextInputType.numberWithOptions(decimal: true)),
            Row(children: [
              Expanded(child: field('Distância (km)', kmC, 'km', kb: const TextInputType.numberWithOptions(decimal: true))),
              const SizedBox(width: 8),
              Expanded(child: field('Duração (min)', minC, 'min', kb: TextInputType.number)),
            ]),
            field('Embarque', pickupC, 'pickup', lines: 3),
            field('Destino', dropoffC, 'dropoff', lines: 3),
            Text(
              'Início: ${fmt(start)}${fromPrint.contains('start') ? ' (do print)' : ''}   '
              'Fim: ${fmt(end)}${fromPrint.contains('end') ? ' (do print)' : ''}',
              style: TextStyle(color: Neon.textDim, fontSize: 12),
            ),
          ],
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancelar')),
        FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Salvar no card')),
      ],
    ),
  );
  if (ok != true) return false;

  double? toNum(TextEditingController c) => double.tryParse(c.text.trim().replaceAll(',', '.'));
  final data = <String, dynamic>{
    if (toNum(priceC) != null) 'price': toNum(priceC),
    'pickupAddress': pickupC.text.trim(),
    'dropoffAddress': dropoffC.text.trim(),
  };
  // Distância/duração do print = viagem inteira: só entram se o card não tinha km/min
  if (fromPrint.contains('km') && toNum(kmC) != null) data..['tripKm'] = toNum(kmC)..['pickupKm'] = 0.0;
  if (!fromPrint.contains('km') && toNum(kmC) != null && toNum(kmC) != item.tripKm) data['tripKm'] = toNum(kmC);
  final m = int.tryParse(minC.text.trim());
  if (fromPrint.contains('min') && m != null) data..['tripMin'] = m..['pickupMin'] = 0;
  if (!fromPrint.contains('min') && m != null && m != item.tripMin) data['tripMin'] = m;
  if (fromPrint.contains('start') && start != null) data['tripStartedAt'] = start;
  if (fromPrint.contains('end') && end != null) data['tripEndedAt'] = end;
  if (item.acceptedAt == null && (start ?? end) != null) data['acceptedAt'] = start ?? end;
  if (fromPrint.isNotEmpty) {
    final n = (item.note ?? '').trim();
    data['note'] = '${n.isEmpty ? '' : '$n • '}completado pelo print';
  }
  final saved = await Native.updateHistoryItem(item.time, data);
  await Native.diagLog('HISTORICO', 'card ${item.time} completado pelo print: ${fromPrint.join(', ')} ${saved ? 'ok' : 'falhou'}');
  return saved;
}
