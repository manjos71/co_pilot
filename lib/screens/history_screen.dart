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
  String _platformFilter = 'all'; // 'all', 'Uber', '99', 'inDrive'
  String _statusFilter = 'all'; // 'all', 'good', 'regular', 'bad', 'unwanted', 'long_pickup', 'accepted'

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

  // Contadores globais por plataforma
  int get _countPlatformAll => _items.length;
  int get _countUber => _items.where((o) => o.source.toLowerCase() == 'uber').length;
  int get _count99 => _items.where((o) => o.source.toLowerCase() == '99').length;
  int get _countInDrive => _items.where((o) => o.source.toLowerCase() == 'indrive').length;

  // Itens filtrados pela plataforma selecionada
  List<OfferRecord> get _platformItems {
    if (_platformFilter == 'all') return _items;
    return _items.where((o) => o.source.toLowerCase() == _platformFilter.toLowerCase()).toList();
  }

  // Contadores de status baseados na plataforma atual
  int get _countAll => _platformItems.length;
  int get _countGood => _platformItems.where((o) => o.overallStatus.toUpperCase() == 'GOOD').length;
  int get _countRegular => _platformItems.where((o) => o.overallStatus.toUpperCase() == 'REGULAR').length;
  int get _countBad => _platformItems.where((o) => o.overallStatus.toUpperCase() == 'BAD').length;
  int get _countUnwanted => _platformItems.where((o) =>
      o.overallStatus.toUpperCase() == 'PURPLE' ||
      (o.matchedBlacklist != null && o.matchedBlacklist!.isNotEmpty) ||
      (o.badReason != null && o.badReason!.toLowerCase().contains('indesejado'))).length;
  int get _countLongPickup => _platformItems.where((o) =>
      o.overallStatus.toUpperCase() == 'BROWN' ||
      (o.badReason != null && o.badReason!.toLowerCase().contains('embarque distante'))).length;
  int get _countAccepted => _platformItems.where((o) => o.accepted).length;

  List<OfferRecord> get _filteredItems {
    final base = _platformItems;
    switch (_statusFilter) {
      case 'good':
        return base.where((o) => o.overallStatus.toUpperCase() == 'GOOD').toList();
      case 'regular':
        return base.where((o) => o.overallStatus.toUpperCase() == 'REGULAR').toList();
      case 'bad':
        return base.where((o) => o.overallStatus.toUpperCase() == 'BAD').toList();
      case 'unwanted':
        return base.where((o) =>
            o.overallStatus.toUpperCase() == 'PURPLE' ||
            (o.matchedBlacklist != null && o.matchedBlacklist!.isNotEmpty) ||
            (o.badReason != null && o.badReason!.toLowerCase().contains('indesejado'))).toList();
      case 'long_pickup':
        return base.where((o) =>
            o.overallStatus.toUpperCase() == 'BROWN' ||
            (o.badReason != null && o.badReason!.toLowerCase().contains('embarque distante'))).toList();
      case 'accepted':
        return base.where((o) => o.accepted).toList();
      default:
        return base;
    }
  }

  Widget _buildPlatformChip({
    required String id,
    required String label,
    required int count,
    required Color activeColor,
    IconData? icon,
  }) {
    final isSelected = _platformFilter.toLowerCase() == id.toLowerCase();
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: InkWell(
        onTap: () => setState(() => _platformFilter = id),
        borderRadius: BorderRadius.circular(10),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
          decoration: BoxDecoration(
            color: isSelected ? activeColor.withValues(alpha: 0.18) : Neon.surfaceHi,
            borderRadius: BorderRadius.circular(10),
            border: Border.all(
              color: isSelected ? activeColor : Colors.white12,
              width: isSelected ? 1.5 : 1.0,
            ),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              if (icon != null) ...[
                Icon(icon, size: 14, color: isSelected ? activeColor : Neon.textDim),
                const SizedBox(width: 5),
              ],
              Text(
                label,
                style: TextStyle(
                  color: isSelected ? Colors.white : Neon.textDim,
                  fontSize: 12,
                  fontWeight: isSelected ? FontWeight.w800 : FontWeight.w600,
                ),
              ),
              const SizedBox(width: 6),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                decoration: BoxDecoration(
                  color: isSelected ? activeColor : Colors.white.withValues(alpha: 0.08),
                  borderRadius: BorderRadius.circular(8),
                ),
                child: Text(
                  '$count',
                  style: TextStyle(
                    color: isSelected
                        ? (activeColor.computeLuminance() > 0.4 ? Colors.black : Colors.white)
                        : Neon.textDim,
                    fontSize: 10.5,
                    fontWeight: FontWeight.w900,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildFilterChip({
    required String id,
    required String label,
    required int count,
    required Color activeColor,
    IconData? icon,
  }) {
    final isSelected = _statusFilter == id;
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: InkWell(
        onTap: () => setState(() => _statusFilter = id),
        borderRadius: BorderRadius.circular(20),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
          decoration: BoxDecoration(
            color: isSelected ? activeColor.withValues(alpha: 0.22) : Neon.surfaceHi,
            borderRadius: BorderRadius.circular(20),
            border: Border.all(
              color: isSelected ? activeColor : Colors.white12,
              width: isSelected ? 1.5 : 1.0,
            ),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              if (icon != null) ...[
                Icon(icon, size: 14, color: isSelected ? activeColor : Neon.textDim),
                const SizedBox(width: 4),
              ],
              Text(
                label,
                style: TextStyle(
                  color: isSelected ? Colors.white : Neon.textDim,
                  fontSize: 12,
                  fontWeight: isSelected ? FontWeight.w800 : FontWeight.w600,
                ),
              ),
              const SizedBox(width: 6),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                decoration: BoxDecoration(
                  color: isSelected ? activeColor : Colors.white.withValues(alpha: 0.08),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Text(
                  '$count',
                  style: TextStyle(
                    color: isSelected
                        ? (activeColor.computeLuminance() > 0.4 ? Colors.black : Colors.white)
                        : Neon.textDim,
                    fontSize: 10.5,
                    fontWeight: FontWeight.w900,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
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
    final filtered = _filteredItems;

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
          // Linha 1: Filtro de Plataformas (Todos Apps, Uber, 99, inDrive)
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.fromLTRB(16, 2, 16, 6),
            child: Row(
              children: [
                _buildPlatformChip(
                  id: 'all',
                  label: 'Todos Apps',
                  count: _countPlatformAll,
                  activeColor: Neon.cyan,
                  icon: Icons.apps_rounded,
                ),
                _buildPlatformChip(
                  id: 'Uber',
                  label: 'Uber',
                  count: _countUber,
                  activeColor: Colors.white,
                  icon: Icons.directions_car,
                ),
                _buildPlatformChip(
                  id: '99',
                  label: '99',
                  count: _count99,
                  activeColor: const Color(0xFFFFC800),
                  icon: Icons.local_taxi,
                ),
                _buildPlatformChip(
                  id: 'inDrive',
                  label: 'inDrive',
                  count: _countInDrive,
                  activeColor: const Color(0xFF76BC21),
                  icon: Icons.speed,
                ),
              ],
            ),
          ),

          // Linha 2: Filtro de Status (Todas, Boas, Atenção, Ruins, Locais Indesejados, Embarque Longo, Aceitas)
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 6),
            child: Row(
              children: [
                _buildFilterChip(
                  id: 'all',
                  label: 'Todas',
                  count: _countAll,
                  activeColor: Neon.cyan,
                  icon: Icons.list_rounded,
                ),
                _buildFilterChip(
                  id: 'good',
                  label: 'Boas',
                  count: _countGood,
                  activeColor: const Color(0xFF22C55E),
                  icon: Icons.check_circle_outline_rounded,
                ),
                _buildFilterChip(
                  id: 'regular',
                  label: 'Atenção',
                  count: _countRegular,
                  activeColor: const Color(0xFFF59E0B),
                  icon: Icons.warning_amber_rounded,
                ),
                _buildFilterChip(
                  id: 'bad',
                  label: 'Ruins',
                  count: _countBad,
                  activeColor: const Color(0xFFEF4444),
                  icon: Icons.cancel_outlined,
                ),
                _buildFilterChip(
                  id: 'unwanted',
                  label: 'Locais Indesejados',
                  count: _countUnwanted,
                  activeColor: const Color(0xFFA855F7),
                  icon: Icons.block_rounded,
                ),
                if (_countLongPickup > 0)
                  _buildFilterChip(
                    id: 'long_pickup',
                    label: 'Embarque Longo',
                    count: _countLongPickup,
                    activeColor: const Color(0xFFD97706),
                    icon: Icons.timer_outlined,
                  ),
                _buildFilterChip(
                  id: 'accepted',
                  label: 'Aceitas',
                  count: _countAccepted,
                  activeColor: Neon.lime,
                  icon: Icons.check_box_rounded,
                ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 8),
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
              : (filtered.isEmpty
                  ? Center(
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          const Icon(Icons.filter_list_off_rounded, color: Neon.textDim, size: 40),
                          const SizedBox(height: 8),
                          const Text(
                            'Nenhuma corrida com este filtro.',
                            style: TextStyle(color: Neon.textDim, fontSize: 13),
                          ),
                          const SizedBox(height: 10),
                          TextButton(
                            onPressed: () => setState(() {
                              _platformFilter = 'all';
                              _statusFilter = 'all';
                            }),
                            child: const Text('Limpar filtros'),
                          ),
                        ],
                      ),
                    )
                  : ListView.separated(
                      padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
                      itemCount: filtered.length,
                      separatorBuilder: (_, __) => const SizedBox(height: 10),
                      itemBuilder: (_, i) => OfferTile(
                        offer: filtered[i],
                        onLongPress: () => _toggleAccepted(filtered[i]),
                      ),
                    )),
        ),
      ],
    );
  }
}
