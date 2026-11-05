import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import 'home_screen.dart' show OfferTile;

class HistoryScreen extends StatefulWidget {
  const HistoryScreen({super.key, required this.active});

  final bool active;

  @override
  State<HistoryScreen> createState() => _HistoryScreenState();
}

class _HistoryScreenState extends State<HistoryScreen> {
  List<OfferRecord> _items = const [];

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant HistoryScreen old) {
    super.didUpdateWidget(old);
    if (widget.active && !old.active) _load();
  }

  Future<void> _load() async {
    try {
      final h = await Native.getHistory();
      if (mounted) setState(() => _items = h.where((o) => o.price >= 4.0).toList());
    } catch (_) {}
  }

  Future<void> _clear() async {
    await Native.clearHistory();
    await _load();
  }

  Future<void> _toggleAccepted(OfferRecord item) async {
    try {
      final newStatus = await Native.toggleAccepted(item.time);
      if (mounted) {
        setState(() {
          final idx = _items.indexWhere((o) => o.time == item.time);
          if (idx != -1) {
            _items[idx] = _items[idx].copyWith(accepted: newStatus);
          }
        });
        ScaffoldMessenger.of(context).clearSnackBars();
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            duration: const Duration(seconds: 2),
            backgroundColor: newStatus ? const Color(0xFF15803D) : const Color(0xFF374151),
            content: Row(
              children: [
                Icon(
                  newStatus ? Icons.check_circle_rounded : Icons.info_outline,
                  color: Colors.white,
                  size: 20,
                ),
                const SizedBox(width: 10),
                Text(
                  newStatus ? '✓ Corrida marcada como ACEITA!' : 'Marcação de aceite removida.',
                  style: const TextStyle(fontWeight: FontWeight.bold),
                ),
              ],
            ),
          ),
        );
      }
    } catch (_) {}
  }

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 16, 8, 4),
          child: Row(
            children: [
              const Expanded(
                child: Text('HISTÓRICO',
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                        color: Neon.cyan, fontSize: 18, fontWeight: FontWeight.w900, letterSpacing: 3)),
              ),
              if (_items.isNotEmpty)
                TextButton.icon(
                  onPressed: _clear,
                  icon: const Icon(Icons.delete_outline, size: 18),
                  label: const Text('Limpar'),
                ),
            ],
          ),
        ),
        if (_items.isNotEmpty) ...[
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
              decoration: BoxDecoration(
                color: Neon.surface,
                borderRadius: BorderRadius.circular(8),
                border: Border.all(color: Colors.white10),
              ),
              child: const Row(
                children: [
                  Icon(Icons.touch_app_outlined, size: 14, color: Neon.cyan),
                  SizedBox(width: 6),
                  Expanded(
                    child: Text(
                      'Toque longo no card para marcar ou desmarcar como corrida aceita.',
                      style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ],
        Expanded(
          child: _items.isEmpty
              ? const Center(child: Text('Sem ofertas registradas.', style: TextStyle(color: Neon.textDim)))
              : ListView.separated(
                  padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
                  itemCount: _items.length,
                  separatorBuilder: (_, __) => const SizedBox(height: 10),
                  itemBuilder: (_, i) => OfferTile(
                    offer: _items[i],
                    onLongPress: () => _toggleAccepted(_items[i]),
                  ),
                ),
        ),
      ],
    );
  }
}
