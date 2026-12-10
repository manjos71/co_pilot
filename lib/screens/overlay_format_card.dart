import 'package:flutter/material.dart';

import '../theme.dart';

/// Campos da tarja personalizada (mesmas chaves e títulos de OverlayFields.kt).
const overlayFieldLabels = <String, String>{
  'nota': 'Nota do passageiro (★ e nº de viagens)',
  'hora': 'Ganho por hora',
  'km': 'Ganho por km',
  'distancia': 'Distância total',
  'tempo': 'Tempo da viagem',
  'valor': 'Valor da corrida',
  'embarque': 'Embarque (km e min)',
  'custo': 'Custo da corrida',
  'lucro': 'Lucro da corrida',
};

const _boxTitles = <String, String>{
  'hora': 'GANHO POR HORA',
  'km': 'GANHO POR KM',
  'distancia': 'DISTÂNCIA TOTAL',
  'tempo': 'TEMPO DA VIAGEM',
  'valor': 'VALOR DA CORRIDA',
  'embarque': 'EMBARQUE',
  'custo': 'CUSTO DA CORRIDA',
  'lucro': 'LUCRO DA CORRIDA',
};

const _defaultFields = 'nota,hora,km,distancia,tempo,valor';

/// Tarja personalizada pronta, mas DESLIGADA por ora (igual a OverlayFields.CUSTOM_ENABLED no Kotlin):
/// o card "Formato da Tarja" não aparece no Semáforo e a tarja é sempre a clássica.
const kCustomOverlayEnabled = false;

/// Lista válida, sem repetição; vazia → padrão (igual ao Kotlin).
List<String> parseOverlayFields(String csv) {
  final out = <String>[];
  for (final f in csv.split(',')) {
    final k = f.trim().toLowerCase();
    if (overlayFieldLabels.containsKey(k) && !out.contains(k)) out.add(k);
  }
  return out.isEmpty ? _defaultFields.split(',') : out;
}

/// Linhas de caixas: [destaque, 2º] e depois de 3 em 3 (a nota vai no cabeçalho).
List<List<String>> overlayRows(List<String> fields) {
  final boxes = fields.where((f) => f != 'nota').toList();
  if (boxes.isEmpty) return const [];
  final rows = <List<String>>[boxes.take(2).toList()];
  for (var i = 2; i < boxes.length; i += 3) {
    rows.add(boxes.sublist(i, (i + 3).clamp(0, boxes.length)));
  }
  return rows;
}

/// Semáforo → Geral: formato da tarja. Clássica (padrão, fundo na cor do semáforo) ou Personalizada (o motorista
/// escolhe os campos e a ordem; fundo escuro e contornos vermelho/amarelo/verde conforme os parâmetros da plataforma).
class OverlayFormatCard extends StatelessWidget {
  const OverlayFormatCard({super.key, required this.style, required this.fields, required this.onChanged});

  final String style;
  final String fields;
  final void Function(String style, String fields) onChanged;

  bool get _custom => style == 'personalizada';

  @override
  Widget build(BuildContext context) {
    final chosen = parseOverlayFields(fields);
    // Ordem da lista: escolhidos (na ordem da tarja) e depois os demais
    final order = [...chosen, ...overlayFieldLabels.keys.where((k) => !chosen.contains(k))];

    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(children: [
            Icon(Icons.dashboard_customize_rounded, color: Neon.cyan, size: 20),
            const SizedBox(width: 8),
            Expanded(
              child: Text('Formato da Tarja',
                  style: TextStyle(color: Neon.white, fontSize: 14, fontWeight: FontWeight.w800)),
            ),
          ]),
          const SizedBox(height: 10),
          _option(
            selected: !_custom,
            title: 'Clássica (padrão)',
            hint: 'Fundo na cor do semáforo, R\$/hora em destaque.',
            onTap: () => onChanged('classica', chosen.join(',')),
          ),
          const SizedBox(height: 8),
          _option(
            selected: _custom,
            title: 'Personalizada',
            hint: 'Você escolhe os campos. Fundo escuro e contornos vermelho, amarelo ou verde '
                'conforme os parâmetros da plataforma.',
            onTap: () => onChanged('personalizada', chosen.join(',')),
          ),
          if (_custom) ...[
            const SizedBox(height: 12),
            Text(
              'Marque os campos e arraste (≡) para ordenar. O 1º campo é o destaque (caixa grande).',
              style: TextStyle(color: Neon.textDim, fontSize: 12),
            ),
            const SizedBox(height: 6),
            ReorderableListView(
              shrinkWrap: true,
              physics: const NeverScrollableScrollPhysics(),
              buildDefaultDragHandles: false,
              onReorder: (from, to) {
                final list = [...order];
                if (to > from) to--;
                list.insert(to, list.removeAt(from));
                onChanged(style, list.where(chosen.contains).join(','));
              },
              children: [
                for (var i = 0; i < order.length; i++)
                  _fieldRow(i, order[i], chosen),
              ],
            ),
            const SizedBox(height: 10),
            Text('Prévia', style: TextStyle(color: Neon.textDim, fontSize: 12, fontWeight: FontWeight.w700)),
            const SizedBox(height: 6),
            _preview(chosen),
          ],
        ],
      ),
    );
  }

  Widget _option({required bool selected, required String title, required String hint, required VoidCallback onTap}) {
    return InkWell(
      borderRadius: BorderRadius.circular(10),
      onTap: selected ? null : onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(10),
          border: Border.all(color: selected ? Neon.cyan : Neon.white12, width: selected ? 2 : 1),
        ),
        child: Row(children: [
          Icon(selected ? Icons.radio_button_checked : Icons.radio_button_off,
              color: selected ? Neon.cyan : Neon.textDim, size: 20),
          const SizedBox(width: 8),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(title, style: TextStyle(color: Neon.white, fontWeight: FontWeight.w800, fontSize: 13)),
              Text(hint, style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
            ]),
          ),
        ]),
      ),
    );
  }

  Widget _fieldRow(int index, String key, List<String> chosen) {
    final on = chosen.contains(key);
    return Row(
      key: ValueKey('campo-$key'),
      children: [
        Checkbox(
          value: on,
          activeColor: Neon.okGreen,
          onChanged: (v) {
            final next = [...chosen];
            if (v == true) {
              next.add(key);
            } else {
              if (next.length <= 1) return; // pelo menos um campo
              next.remove(key);
            }
            onChanged(style, next.join(','));
          },
        ),
        Expanded(
          child: Text(
            overlayFieldLabels[key]!,
            style: TextStyle(color: on ? Neon.white : Neon.textDim, fontSize: 13),
          ),
        ),
        ReorderableDragStartListener(
          index: index,
          child: Padding(
            padding: const EdgeInsets.all(8),
            child: Icon(Icons.drag_handle_rounded, color: Neon.textDim),
          ),
        ),
      ],
    );
  }

  /// Miniatura da tarja: só os títulos, contorno verde (corrida boa).
  Widget _preview(List<String> chosen) {
    const green = Color(0xFF22C55E);
    const gold = Color(0xFFD4B062);
    Widget box(String key, int flex, bool hero) => Expanded(
          flex: flex,
          child: Container(
            height: hero ? 54 : 44,
            margin: const EdgeInsets.all(3),
            alignment: Alignment.center,
            padding: const EdgeInsets.symmetric(horizontal: 4),
            decoration: BoxDecoration(
              color: green.withValues(alpha: 0.10),
              borderRadius: BorderRadius.circular(10),
              border: Border.all(color: green, width: 2),
            ),
            child: Text(
              _boxTitles[key]!,
              textAlign: TextAlign.center,
              maxLines: 2,
              style: const TextStyle(color: gold, fontSize: 8.5, fontWeight: FontWeight.w800),
            ),
          ),
        );
    final rows = overlayRows(chosen);
    return Container(
      padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(
        color: const Color(0xFF0F1D19),
        borderRadius: BorderRadius.circular(12),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (chosen.contains('nota'))
            Container(
              margin: const EdgeInsets.all(3),
              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(10),
                border: Border.all(color: green, width: 2),
              ),
              child: const Text('★ 4,91  •  250 viagens',
                  style: TextStyle(color: Colors.white, fontSize: 11, fontWeight: FontWeight.w700)),
            ),
          for (var r = 0; r < rows.length; r++)
            Row(children: [
              for (var c = 0; c < rows[r].length; c++)
                box(rows[r][c], r == 0 && rows[r].length == 2 ? (c == 0 ? 7 : 4) : 1, r == 0),
            ]),
        ],
      ),
    );
  }
}
