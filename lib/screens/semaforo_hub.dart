import 'package:flutter/material.dart';

import 'maps_screen.dart';
import 'settings_screen.dart';

/// Segmento aberto na aba Semáforo: 0 = Parâmetros, 1 = Áreas de risco (os atalhos da busca de Ajustes mudam aqui).
final semaforoSegment = ValueNotifier<int>(0);

/// Aba Semáforo (hub): segmentos no topo dividem as regras da tarja e as áreas de risco (antiga aba Mapas).
class SemaforoHub extends StatelessWidget {
  const SemaforoHub({super.key, required this.active});
  final bool active;

  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<int>(
      valueListenable: semaforoSegment,
      builder: (context, seg, _) => Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 0),
            child: SizedBox(
              width: double.infinity,
              child: SegmentedButton<int>(
                showSelectedIcon: false,
                segments: const [
                  ButtonSegment(value: 0, icon: Icon(Icons.tune_rounded, size: 18), label: Text('Parâmetros')),
                  ButtonSegment(value: 1, icon: Icon(Icons.map_rounded, size: 18), label: Text('Áreas de risco')),
                ],
                selected: {seg},
                onSelectionChanged: (v) => semaforoSegment.value = v.first,
                style: const ButtonStyle(minimumSize: WidgetStatePropertyAll(Size(0, 44))),
              ),
            ),
          ),
          Expanded(
            // Os dois ficam vivos (estado, mapa carregado); só o visível atualiza sozinho
            child: IndexedStack(
              index: seg,
              children: [
                SettingsScreen(active: active && seg == 0),
                MapsScreen(active: active && seg == 1),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
