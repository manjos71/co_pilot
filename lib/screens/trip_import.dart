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
              Text('Início: ${fmt(startMs)}   Fim: ${fmt(endMs)}', style: const TextStyle(color: Neon.textDim, fontSize: 12)),
              const SizedBox(height: 10),
              field('Valor (R\$)', price, kb: const TextInputType.numberWithOptions(decimal: true)),
              Row(children: [
                Expanded(child: field('Distância (km)', km, kb: const TextInputType.numberWithOptions(decimal: true))),
                const SizedBox(width: 8),
                Expanded(child: field('Duração (min)', min, kb: TextInputType.number)),
              ]),
              field('Embarque', pickup, lines: 3),
              field('Destino', dropoff, lines: 3),
              const Text('Confira e complete o que faltar antes de salvar.',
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
