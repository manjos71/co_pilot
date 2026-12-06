import 'dart:async';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import 'home_screen.dart' show OfferTile;
import 'manual_entry_screen.dart';
import 'trip_import.dart';

class HistoryScreen extends StatefulWidget {
  const HistoryScreen({super.key, required this.active});

  final bool active;

  @override
  State<HistoryScreen> createState() => _HistoryScreenState();
}

class _HistoryScreenState extends State<HistoryScreen> {
  List<OfferRecord> _items = const [];
  final Set<String> _selectedPlatforms = {}; // vazio = todos os apps
  final Set<String> _selectedStatuses = {}; // vazio = todos os status
  bool _isSyncing = false;
  String _version = ''; // ex.: v1.5.1 (121) — ao lado do título
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _load();
    Native.getAppVersion().then((v) {
      if (mounted) setState(() => _version = (v['versionDisplay'] ?? '').toString());
    });
    // Com a aba aberta, o histórico se atualiza sozinho: a oferta lida agora aparece sem sair e voltar da tela
    _timer = Timer.periodic(const Duration(seconds: 4), (_) {
      if (widget.active && !_isSyncing) _load();
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  void didUpdateWidget(covariant HistoryScreen old) {
    super.didUpdateWidget(old);
    if (widget.active && !old.active) _load();
  }

  Future<void> _load() async {
    try {
      final h = await Native.getHistory();
      // Cards manuais (corrida/bônus) e corridas aceitas sempre aparecem (ex.: PIN sem oferta, valor a preencher);
      // ofertas só lidas abaixo de R$ 4 são ruído de leitura
      if (mounted)
        setState(() => _items =
            h.where((o) => o.manual || o.isBonus || o.accepted || o.price >= 4.0).toList());
    } catch (_) {}
  }

  Future<void> _importFromPrint() async {
    final saved = await importTripFromPrint(context);
    if (!saved) return;
    await _load();
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
        backgroundColor: Color(0xFF15803D),
        content: Text('✓ Corrida importada do print para o histórico!'),
      ));
    }
  }

  /// Apaga o histórico inteiro só depois de confirmar (o botão fica ao lado do de sincronizar: um toque errado
  /// apagava tudo sem aviso).
  Future<void> _clear() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        backgroundColor: Neon.surface,
        title: Text('Apagar TODO o histórico?',
            style: TextStyle(color: Neon.red, fontWeight: FontWeight.bold)),
        content: Text(
          'Isso apaga as ${_items.length} corridas deste aparelho, de todos os dias, e não pode ser desfeito.\n\n'
          'Para sincronizar com o outro aparelho, use o botão de setas, não a lixeira.',
          style: TextStyle(color: Neon.white),
        ),
        actions: [
          FilledButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('CANCELAR'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: Text('APAGAR TUDO', style: TextStyle(color: Neon.red)),
          ),
        ],
      ),
    );
    if (ok != true) return;
    await Native.clearHistory();
    await _load();
  }

  /// Backup só do histórico: abre o menu de compartilhar ("Salvar no Drive" = sua conta Google).
  /// Restaurar: Configurações → Restaurar backup (o histórico é somado ao atual).
  Future<void> _backupHistory() async {
    // Conta Google conectada (Configurações): vai direto para a pasta do Amigão no Drive
    if (await Native.googleEmail() != null) {
      final r = await Native.driveBackup('historico');
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(
        content: Text(r['success'] == true
            ? '✓ Backup do histórico (${_items.length} cards) salvo na sua conta Google.'
            : (r['message']?.toString() ?? 'Falha ao salvar no Google Drive.')),
        backgroundColor: r['success'] == true ? const Color(0xFF15803D) : Neon.red,
        duration: const Duration(seconds: 5),
      ));
      return;
    }
    final res = await Native.exportBackup(kind: 'historico');
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      content: Text(res['success'] == true
          ? '✓ Backup do histórico (${_items.length} cards) gerado. Escolha "Salvar no Drive" para guardar na sua conta Google.'
          : (res['message']?.toString() ?? 'Erro ao gerar o backup.')),
      backgroundColor: res['success'] == true ? const Color(0xFF15803D) : Neon.red,
      duration: const Duration(seconds: 5),
    ));
  }

  Future<void> _syncHistory() async {
    setState(() => _isSyncing = true);
    try {
      final s = await Native.getSettings();
      final res =
          await Native.syncHistory(method: s.syncMethod, peerIp: s.peerSyncIp);
      final ok = (res['success'] as bool?) ?? false;
      final msg = (res['message'] as String?) ??
          (ok ? 'Sincronizado!' : 'Falha na sincronização.');
      await _load();
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(msg),
            backgroundColor: ok ? const Color(0xFF15803D) : Neon.red,
            duration: const Duration(seconds: 4),
          ),
        );
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
              content: Text('Erro ao sincronizar: $e'),
              backgroundColor: Neon.red),
        );
      }
    } finally {
      if (mounted) setState(() => _isSyncing = false);
    }
  }

  bool _matchesPlatform(OfferRecord o) {
    if (_selectedPlatforms.isEmpty) return true;
    return _selectedPlatforms
        .any((p) => o.source.toLowerCase() == p.toLowerCase());
  }

  bool _matchesStatus(OfferRecord o, String statusId) {
    // Bônus só entra no filtro "Bônus" (não é corrida: não tem semáforo nem duração)
    if (o.isBonus) return statusId == 'bonus';
    switch (statusId) {
      case 'bonus':
        return false;
      case 'manual':
        return o.manual;
      case 'canceled':
        return o.isCanceled;
      case 'good':
        return o.overallStatus.toUpperCase() == 'GOOD';
      case 'regular':
        return o.overallStatus.toUpperCase() == 'REGULAR';
      case 'bad':
        return o.overallStatus.toUpperCase() == 'BAD';
      case 'unwanted':
        return o.overallStatus.toUpperCase() == 'PURPLE' ||
            (o.matchedBlacklist != null && o.matchedBlacklist!.isNotEmpty) ||
            (o.badReason != null &&
                (o.badReason!.toLowerCase().contains('indesejado') || o.badReason!.toLowerCase().contains('área de risco')));
      case 'long_pickup':
        return o.overallStatus.toUpperCase() == 'BROWN' ||
            (o.badReason != null &&
                o.badReason!.toLowerCase().contains('embarque distante'));
      case 'accepted':
        return o.accepted;
      case 'completed':
        // Concluídas: aceitas, chegaram ao destino final (fim registrado) e sem cancelamento
        return o.isCompleted;
      case 'faster':
        return o.durationArrow == 'UP';
      case 'slower':
        return o.durationArrow == 'DOWN';
      default:
        return true;
    }
  }

  // Contadores de plataformas
  int get _countPlatformAll => _items.length;
  int get _countUber =>
      _items.where((o) => o.source.toLowerCase() == 'uber').length;
  int get _count99 =>
      _items.where((o) => o.source.toLowerCase() == '99').length;
  int get _countInDrive =>
      _items.where((o) => o.source.toLowerCase() == 'indrive').length;

  // Contador de status considerando as plataformas selecionadas
  int _countForStatus(String statusId) {
    final base = _items.where(_matchesPlatform);
    if (statusId == 'all') return base.length;
    return base.where((o) => _matchesStatus(o, statusId)).length;
  }

  List<OfferRecord> get _filteredItems {
    return _items.where((o) {
      final matchPlatform = _matchesPlatform(o);
      final matchStatus = _selectedStatuses.isEmpty ||
          _selectedStatuses.any((s) => _matchesStatus(o, s));
      return matchPlatform && matchStatus;
    }).toList();
  }

  Widget _buildPlatformChip({
    required String id,
    required String label,
    required int count,
    required Color activeColor,
    IconData? icon,
  }) {
    final isSelected = id == 'all'
        ? _selectedPlatforms.isEmpty
        : _selectedPlatforms.any((p) => p.toLowerCase() == id.toLowerCase());

    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: InkWell(
        onTap: () {
          setState(() {
            if (id == 'all') {
              _selectedPlatforms.clear();
            } else {
              final exists = _selectedPlatforms
                  .any((p) => p.toLowerCase() == id.toLowerCase());
              if (exists) {
                _selectedPlatforms
                    .removeWhere((p) => p.toLowerCase() == id.toLowerCase());
              } else {
                _selectedPlatforms.add(id);
              }
            }
          });
        },
        borderRadius: BorderRadius.circular(10),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
          decoration: BoxDecoration(
            color: isSelected
                ? activeColor.withValues(alpha: 0.18)
                : Neon.surfaceHi,
            borderRadius: BorderRadius.circular(10),
            border: Border.all(
              color: isSelected ? activeColor : Neon.white12,
              width: isSelected ? 1.5 : 1.0,
            ),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              if (icon != null) ...[
                Icon(icon,
                    size: 14, color: isSelected ? activeColor : Neon.textDim),
                const SizedBox(width: 5),
              ],
              Text(
                label,
                style: TextStyle(
                  color: isSelected ? Neon.white : Neon.textDim,
                  fontSize: 12,
                  fontWeight: isSelected ? FontWeight.w800 : FontWeight.w600,
                ),
              ),
              const SizedBox(width: 6),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                decoration: BoxDecoration(
                  color: isSelected
                      ? activeColor
                      : Neon.white.withValues(alpha: 0.08),
                  borderRadius: BorderRadius.circular(8),
                ),
                child: Text(
                  '$count',
                  style: TextStyle(
                    color: isSelected
                        ? (activeColor.computeLuminance() > 0.4
                            ? Neon.onAccent
                            : Neon.white)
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
    final isSelected = id == 'all'
        ? _selectedStatuses.isEmpty
        : _selectedStatuses.contains(id);

    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: InkWell(
        onTap: () {
          setState(() {
            if (id == 'all') {
              _selectedStatuses.clear();
            } else {
              if (_selectedStatuses.contains(id)) {
                _selectedStatuses.remove(id);
              } else {
                _selectedStatuses.add(id);
              }
            }
          });
        },
        borderRadius: BorderRadius.circular(20),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
          decoration: BoxDecoration(
            color: isSelected
                ? activeColor.withValues(alpha: 0.22)
                : Neon.surfaceHi,
            borderRadius: BorderRadius.circular(20),
            border: Border.all(
              color: isSelected ? activeColor : Neon.white12,
              width: isSelected ? 1.5 : 1.0,
            ),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              if (icon != null) ...[
                Icon(icon,
                    size: 14, color: isSelected ? activeColor : Neon.textDim),
                const SizedBox(width: 4),
              ],
              Text(
                label,
                style: TextStyle(
                  color: isSelected ? Neon.white : Neon.textDim,
                  fontSize: 12,
                  fontWeight: isSelected ? FontWeight.w800 : FontWeight.w600,
                ),
              ),
              const SizedBox(width: 6),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                decoration: BoxDecoration(
                  color: isSelected
                      ? activeColor
                      : Neon.white.withValues(alpha: 0.08),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Text(
                  '$count',
                  style: TextStyle(
                    color: isSelected
                        ? (activeColor.computeLuminance() > 0.4
                            ? Neon.onAccent
                            : Neon.white)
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
            backgroundColor:
                newStatus ? const Color(0xFF15803D) : const Color(0xFF374151),
            content: Row(
              children: [
                Icon(
                  newStatus ? Icons.check_circle_rounded : Icons.info_outline,
                  color: Neon.white,
                  size: 20,
                ),
                const SizedBox(width: 10),
                Text(
                  newStatus
                      ? '✓ Corrida marcada como ACEITA!'
                      : 'Marcação de aceite removida.',
                  style: const TextStyle(fontWeight: FontWeight.bold),
                ),
              ],
            ),
          ),
        );
      }
    } catch (_) {}
  }

  Future<void> _showItemOptions(OfferRecord item) async {
    final action = await showModalBottomSheet<String>(
      context: context,
      isScrollControlled:
          true, // muitas opções: rola em vez de estourar (overflow de 151 px)
      backgroundColor: Neon.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(16)),
      ),
      builder: (ctx) => SafeArea(
        child: ConstrainedBox(
          constraints:
              BoxConstraints(maxHeight: MediaQuery.of(ctx).size.height * 0.85),
          child: SingleChildScrollView(
            padding: const EdgeInsets.symmetric(vertical: 8),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                Container(
                  width: 40,
                  height: 4,
                  margin: const EdgeInsets.only(bottom: 12),
                  decoration: BoxDecoration(
                    color: Neon.white24,
                    borderRadius: BorderRadius.circular(2),
                  ),
                ),
                if (!item.isBonus)
                  ListTile(
                    leading: Icon(
                      item.accepted
                          ? Icons.check_circle
                          : Icons.check_circle_outline,
                      color: const Color(0xFF22C55E),
                      size: 24,
                    ),
                    title: Text(
                      item.accepted
                          ? 'Desmarcar Corrida Aceita'
                          : 'Marcar como Corrida Aceita',
                      style: const TextStyle(
                          fontWeight: FontWeight.bold, fontSize: 14),
                    ),
                    subtitle: Text(
                      item.accepted
                          ? 'Remover status de aceita'
                          : 'Registrar que esta corrida foi concluída',
                      style: TextStyle(color: Neon.textDim, fontSize: 12),
                    ),
                    onTap: () => Navigator.pop(ctx, 'toggle'),
                  ),
                ListTile(
                  leading: Icon(Icons.edit_rounded,
                      color: Neon.cyan, size: 24),
                  title: Text(item.isBonus ? 'Editar Bônus' : 'Editar Corrida',
                      style: const TextStyle(
                          fontWeight: FontWeight.bold, fontSize: 14)),
                  subtitle: Text(
                      'Valor, trechos, endereços, horários e observação',
                      style: TextStyle(color: Neon.textDim, fontSize: 12)),
                  onTap: () => Navigator.pop(ctx, 'edit'),
                ),
                if (!item.isBonus)
                  ListTile(
                    leading: Icon(Icons.document_scanner_rounded,
                        color: Neon.lime, size: 24),
                    title: const Text('Completar pelo Print',
                        style: TextStyle(
                            fontWeight: FontWeight.bold, fontSize: 14)),
                    subtitle: Text(
                        'Escolha 1 ou 2 prints dos detalhes da corrida (Uber, 99, inDrive): preenche valor, km, tempo, endereços e horários que faltam',
                        style: TextStyle(color: Neon.textDim, fontSize: 12)),
                    onTap: () => Navigator.pop(ctx, 'print'),
                  ),
                if ((item.pickupAddress ?? '').isNotEmpty)
                  ListTile(
                    leading: Icon(Icons.send_to_mobile_rounded,
                        color: Neon.lime, size: 24),
                    title: const Text('Embarque → GPS do celular',
                        style: TextStyle(
                            fontWeight: FontWeight.bold, fontSize: 14)),
                    subtitle: Text(item.pickupAddress!,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style:
                            TextStyle(color: Neon.textDim, fontSize: 12)),
                    onTap: () => Navigator.pop(ctx, 'gps_pickup'),
                  ),
                if ((item.dropoffAddress ?? '').isNotEmpty)
                  ListTile(
                    leading: Icon(Icons.send_to_mobile_rounded,
                        color: Neon.magenta, size: 24),
                    title: const Text('Destino → GPS do celular',
                        style: TextStyle(
                            fontWeight: FontWeight.bold, fontSize: 14)),
                    subtitle: Text(item.dropoffAddress!,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style:
                            TextStyle(color: Neon.textDim, fontSize: 12)),
                    onTap: () => Navigator.pop(ctx, 'gps_dropoff'),
                  ),
                if ((item.pickupAddress ?? '').isNotEmpty ||
                    (item.dropoffAddress ?? '').isNotEmpty)
                  ListTile(
                    leading: Icon(Icons.streetview_rounded,
                        color: Neon.amber, size: 24),
                    title: const Text('Street View no outro aparelho',
                        style: TextStyle(
                            fontWeight: FontWeight.bold, fontSize: 14)),
                    subtitle: Text(
                        'Abre o local de embarque no mapa do aparelho ligado',
                        style: TextStyle(color: Neon.textDim, fontSize: 12)),
                    onTap: () => Navigator.pop(ctx, 'map_peer'),
                  ),
                if (!item.isBonus && item.accepted)
                  ListTile(
                    leading: Icon(
                      item.isCanceled
                          ? Icons.undo_rounded
                          : Icons.cancel_outlined,
                      color: const Color(0xFFF87171),
                      size: 24,
                    ),
                    title: Text(
                      item.isCanceled
                          ? 'Desmarcar Cancelamento'
                          : 'Marcar como Cancelada',
                      style: const TextStyle(
                          fontWeight: FontWeight.bold, fontSize: 14),
                    ),
                    subtitle: Text('Corrida aceita que foi cancelada',
                        style: TextStyle(color: Neon.textDim, fontSize: 12)),
                    onTap: () => Navigator.pop(ctx, 'cancel'),
                  ),
                if (!item.isBonus) Divider(color: Neon.white12),
                ListTile(
                  leading: Icon(Icons.delete_outline,
                      color: Neon.red, size: 24),
                  title: Text(
                    item.isBonus
                        ? 'Excluir Bônus do Histórico'
                        : 'Excluir Corrida do Histórico',
                    style: TextStyle(
                        color: Neon.red,
                        fontWeight: FontWeight.bold,
                        fontSize: 14),
                  ),
                  subtitle: Text(
                    'Remover esta corrida permanentemente do histórico',
                    style: TextStyle(color: Neon.textDim, fontSize: 12),
                  ),
                  onTap: () => Navigator.pop(ctx, 'delete'),
                ),
              ],
            ),
          ),
        ),
      ),
    );

    Future<void> linkSend(String act, String address) async {
      final messenger = ScaffoldMessenger.of(context);
      messenger.showSnackBar(const SnackBar(
          content: Text('Enviando ao outro aparelho…'),
          duration: Duration(seconds: 8)));
      final r = await Native.linkSend(act, address);
      messenger.hideCurrentSnackBar();
      messenger.showSnackBar(SnackBar(
          content: Text(r.message),
          backgroundColor: r.success ? const Color(0xFF15803D) : Neon.red));
    }

    if (action == 'edit') {
      final saved = await Navigator.push<bool>(
        context,
        MaterialPageRoute(
          builder: (_) => ManualEntryScreen(
            type: item.isBonus ? ManualEntryType.bonus : ManualEntryType.ride,
            editing: item,
          ),
        ),
      );
      if (saved == true) await _load();
    } else if (action == 'print') {
      final saved = await completeTripFromPrints(context, item);
      if (saved) {
        await _load();
        if (!mounted) return;
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
            content: Text('✓ Card completado pelo print'),
            backgroundColor: Color(0xFF15803D)));
      }
    } else if (action == 'gps_pickup') {
      await linkSend('navigate', item.pickupAddress!);
    } else if (action == 'gps_dropoff') {
      await linkSend('navigate', item.dropoffAddress!);
    } else if (action == 'map_peer') {
      await linkSend(
          'map',
          (item.pickupAddress ?? '').isNotEmpty
              ? item.pickupAddress!
              : item.dropoffAddress!);
    } else if (action == 'cancel') {
      await Native.toggleCanceled(item.time);
      await _load();
    } else if (action == 'toggle') {
      await _toggleAccepted(item);
    } else if (action == 'delete') {
      await _deleteItem(item);
    }
  }

  /// "+": escolhe o tipo de card (corrida ou bônus) e abre o formulário.
  Future<void> _addManualEntry() async {
    final type = await showModalBottomSheet<ManualEntryType>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Neon.surface,
      shape: const RoundedRectangleBorder(
          borderRadius: BorderRadius.vertical(top: Radius.circular(16))),
      builder: (ctx) => SafeArea(
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Padding(
                padding: EdgeInsets.fromLTRB(16, 16, 16, 4),
                child: Text('Novo card no histórico',
                    style: TextStyle(
                        color: Neon.white,
                        fontSize: 15,
                        fontWeight: FontWeight.w900)),
              ),
              ListTile(
                leading: Icon(Icons.local_taxi_rounded, color: Neon.cyan),
                title: const Text('Corrida',
                    style: TextStyle(fontWeight: FontWeight.bold)),
                subtitle: Text(
                    'Valor, trechos, nota, endereços, aceite, início e fim',
                    style: TextStyle(color: Neon.textDim, fontSize: 12)),
                onTap: () => Navigator.pop(ctx, ManualEntryType.ride),
              ),
              ListTile(
                leading:
                    Icon(Icons.card_giftcard_rounded, color: Neon.amber),
                title: const Text('Bônus da plataforma',
                    style: TextStyle(fontWeight: FontWeight.bold)),
                subtitle: Text('Promoções, metas e incentivos',
                    style: TextStyle(color: Neon.textDim, fontSize: 12)),
                onTap: () => Navigator.pop(ctx, ManualEntryType.bonus),
              ),
              ListTile(
                leading: Icon(Icons.document_scanner_rounded,
                    color: Neon.cyan),
                title: const Text('Importar de print',
                    style: TextStyle(fontWeight: FontWeight.bold)),
                subtitle: Text(
                    'Print dos detalhes da corrida (Uber, 99, inDrive): o app lê e preenche',
                    style: TextStyle(color: Neon.textDim, fontSize: 12)),
                onTap: () {
                  Navigator.pop(ctx);
                  _importFromPrint();
                },
              ),
              const SizedBox(height: 8),
            ],
          ),
        ),
      ),
    );
    if (type == null || !mounted) return;
    final saved = await Navigator.push<bool>(
      context,
      MaterialPageRoute(builder: (_) => ManualEntryScreen(type: type)),
    );
    if (saved == true) {
      await _load();
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            backgroundColor: const Color(0xFF15803D),
            content: Text(type == ManualEntryType.bonus
                ? '✓ Bônus adicionado ao histórico!'
                : '✓ Corrida adicionada ao histórico!'),
          ),
        );
      }
    }
  }

  Future<void> _deleteItem(OfferRecord item) async {
    try {
      await Native.deleteHistoryItem(item.time);
      if (mounted) {
        setState(() {
          _items.removeWhere((o) => o.time == item.time);
        });
        ScaffoldMessenger.of(context).clearSnackBars();
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            duration: Duration(seconds: 2),
            backgroundColor: Color(0xFF991B1B),
            content: Row(
              children: [
                Icon(Icons.delete_sweep_outlined,
                    color: Neon.white, size: 20),
                SizedBox(width: 10),
                Text('✓ Corrida excluída do histórico!',
                    style: TextStyle(fontWeight: FontWeight.bold)),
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
          padding: const EdgeInsets.fromLTRB(16, 12, 8, 4),
          child: Row(
            children: [
              // Título e versão empilhados: lado a lado apertavam a linha no celular e os ícones de
              // sincronizar e limpar ficavam sobrepostos
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    FittedBox(
                      fit: BoxFit.scaleDown,
                      alignment: Alignment.centerLeft,
                      child: Text(
                        'HISTÓRICO',
                        style: TextStyle(
                          color: Neon.cyan,
                          fontSize: 18,
                          fontWeight: FontWeight.w900,
                          letterSpacing: 2,
                        ),
                      ),
                    ),
                    if (_version.isNotEmpty)
                      Text(_version,
                          style: TextStyle(color: Neon.cyan.withValues(alpha: 0.75), fontSize: 10.5, fontWeight: FontWeight.w700)),
                  ],
                ),
              ),
              if (_isSyncing)
                Padding(
                  padding: EdgeInsets.symmetric(horizontal: 10),
                  child: SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(
                        strokeWidth: 2, color: Neon.cyan),
                  ),
                )
              else
                IconButton(
                  onPressed: _addManualEntry,
                  tooltip: 'Adicionar card (corrida ou bônus)',
                  icon: Icon(Icons.add_circle_outline_rounded,
                      color: Neon.lime, size: 24),
                ),
              if (!_isSyncing)
                IconButton(
                  // Sincronizar tudo agora fica em Configurações; aqui, o backup do histórico (Google Drive)
                  onPressed: _backupHistory,
                  tooltip: 'Backup do histórico (salvar no Google Drive)',
                  icon: Icon(Icons.cloud_upload_rounded,
                      color: Neon.cyan, size: 22),
                ),
              if (_items.isNotEmpty) const SizedBox(width: 18),
              if (_items.isNotEmpty)
                IconButton(
                  onPressed: _clear,
                  tooltip: 'Limpar histórico',
                  icon: Icon(Icons.delete_outline,
                      color: Neon.textDim, size: 22),
                ),
            ],
          ),
        ),
        if (_items.isNotEmpty) ...[
          // Linha 1: Filtro de Plataformas (Todos Apps, Uber, 99, inDrive) - Multi-seleção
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
                  activeColor: Neon.white,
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

          // Linha 2: Filtro de Status (Todas, Boas, Atenção, Ruins, Áreas de Risco, Embarque Longo, Aceitas) - Multi-seleção
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 6),
            child: Row(
              children: [
                _buildFilterChip(
                  id: 'all',
                  label: 'Todas',
                  count: _countForStatus('all'),
                  activeColor: Neon.cyan,
                  icon: Icons.list_rounded,
                ),
                _buildFilterChip(
                  id: 'good',
                  label: 'Boas',
                  count: _countForStatus('good'),
                  activeColor: const Color(0xFF22C55E),
                  icon: Icons.check_circle_outline_rounded,
                ),
                _buildFilterChip(
                  id: 'regular',
                  label: 'Atenção',
                  count: _countForStatus('regular'),
                  activeColor: const Color(0xFFF59E0B),
                  icon: Icons.warning_amber_rounded,
                ),
                _buildFilterChip(
                  id: 'bad',
                  label: 'Ruins',
                  count: _countForStatus('bad'),
                  activeColor: const Color(0xFFEF4444),
                  icon: Icons.cancel_outlined,
                ),
                _buildFilterChip(
                  id: 'unwanted',
                  label: 'Áreas de Risco',
                  count: _countForStatus('unwanted'),
                  activeColor: Neon.purple,
                  icon: Icons.block_rounded,
                ),
                if (_countForStatus('long_pickup') > 0)
                  _buildFilterChip(
                    id: 'long_pickup',
                    label: 'Embarque Longo',
                    count: _countForStatus('long_pickup'),
                    activeColor: const Color(0xFFD97706),
                    icon: Icons.timer_outlined,
                  ),
                _buildFilterChip(
                  id: 'accepted',
                  label: 'Aceitas',
                  count: _countForStatus('accepted'),
                  activeColor: Neon.lime,
                  icon: Icons.check_box_rounded,
                ),
                _buildFilterChip(
                  id: 'completed',
                  label: 'Concluídas',
                  count: _countForStatus('completed'),
                  activeColor: const Color(0xFF38BDF8),
                  icon: Icons.flag_rounded,
                ),
                if (_countForStatus('canceled') > 0)
                  _buildFilterChip(
                    id: 'canceled',
                    label: 'Canceladas',
                    count: _countForStatus('canceled'),
                    activeColor: const Color(0xFFF87171),
                    icon: Icons.cancel_outlined,
                  ),
                if (_countForStatus('bonus') > 0)
                  _buildFilterChip(
                    id: 'bonus',
                    label: 'Bônus',
                    count: _countForStatus('bonus'),
                    activeColor: Neon.amber,
                    icon: Icons.card_giftcard_rounded,
                  ),
                if (_countForStatus('manual') > 0)
                  _buildFilterChip(
                    id: 'manual',
                    label: 'Manuais',
                    count: _countForStatus('manual'),
                    activeColor: Neon.magenta,
                    icon: Icons.edit_note_rounded,
                  ),
                _buildFilterChip(
                  id: 'faster',
                  label: 'Mais Rápidas (▲)',
                  count: _countForStatus('faster'),
                  activeColor: const Color(0xFF22C55E),
                  icon: Icons.arrow_upward_rounded,
                ),
                _buildFilterChip(
                  id: 'slower',
                  label: 'Mais Lentas (▼)',
                  count: _countForStatus('slower'),
                  activeColor: const Color(0xFFEF4444),
                  icon: Icons.arrow_downward_rounded,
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
                border: Border.all(color: Neon.white10),
              ),
              child: Row(
                children: [
                  Icon(Icons.touch_app_outlined, size: 14, color: Neon.cyan),
                  SizedBox(width: 6),
                  Expanded(
                    child: Text(
                      'Toque longo no card: editar, enviar endereço ao GPS do celular, marcar aceita/cancelada ou excluir.',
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
              ? Center(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text('Sem ofertas registradas.',
                          style: TextStyle(color: Neon.textDim)),
                      const SizedBox(height: 10),
                      TextButton.icon(
                        onPressed: _addManualEntry,
                        icon: const Icon(Icons.add_rounded),
                        label: const Text('Adicionar corrida ou bônus'),
                      ),
                    ],
                  ),
                )
              : (filtered.isEmpty
                  ? Center(
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          Icon(Icons.filter_list_off_rounded,
                              color: Neon.textDim, size: 40),
                          const SizedBox(height: 8),
                          Text(
                            'Nenhuma corrida encontrada para os filtros selecionados.',
                            style: TextStyle(color: Neon.textDim, fontSize: 13),
                          ),
                          const SizedBox(height: 10),
                          TextButton(
                            onPressed: () => setState(() {
                              _selectedPlatforms.clear();
                              _selectedStatuses.clear();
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
                      itemBuilder: (_, i) => filtered[i].isBonus
                          ? BonusTile(
                              bonus: filtered[i],
                              onLongPress: () => _showItemOptions(filtered[i]))
                          : OfferTile(
                              offer: filtered[i],
                              onLongPress: () => _showItemOptions(filtered[i]),
                            ),
                    )),
        ),
      ],
    );
  }
}

/// Card de BÔNUS da plataforma no histórico.
class BonusTile extends StatelessWidget {
  const BonusTile({super.key, required this.bonus, this.onLongPress});

  final OfferRecord bonus;
  final VoidCallback? onLongPress;

  static String _fmtDate(int ms) {
    final d = DateTime.fromMillisecondsSinceEpoch(ms);
    String two(int v) => v.toString().padLeft(2, '0');
    return '${two(d.day)}/${two(d.month)}/${two(d.year % 100)} ${two(d.hour)}:${two(d.minute)}';
  }

  @override
  Widget build(BuildContext context) {
    final value = bonus.price % 1 == 0
        ? bonus.price.toStringAsFixed(0)
        : bonus.price.toStringAsFixed(2).replaceAll('.', ',');
    return GestureDetector(
      onLongPress: onLongPress,
      behavior: HitTestBehavior.opaque,
      child: Container(
        padding: const EdgeInsets.all(14),
        decoration: BoxDecoration(
          color: Neon.amber.withValues(alpha: 0.08),
          borderRadius: BorderRadius.circular(14),
          border: Border.all(color: Neon.amber.withValues(alpha: 0.55)),
        ),
        child: Row(
          children: [
            Container(
              width: 42,
              height: 42,
              decoration: BoxDecoration(
                  color: Neon.amber.withValues(alpha: 0.18),
                  shape: BoxShape.circle),
              child: Icon(Icons.card_giftcard_rounded,
                  color: Neon.amber, size: 22),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('BÔNUS · ${bonus.source}',
                      style: TextStyle(
                          color: Neon.amber,
                          fontSize: 11,
                          fontWeight: FontWeight.w900,
                          letterSpacing: 1)),
                  const SizedBox(height: 2),
                  Text(
                      bonus.note?.isNotEmpty == true
                          ? bonus.note!
                          : 'Bônus da plataforma',
                      style: TextStyle(
                          color: Neon.white,
                          fontSize: 14,
                          fontWeight: FontWeight.w700)),
                  const SizedBox(height: 2),
                  Text(_fmtDate(bonus.time),
                      style:
                          TextStyle(color: Neon.textDim, fontSize: 11.5)),
                ],
              ),
            ),
            Row(
              crossAxisAlignment: CrossAxisAlignment.baseline,
              textBaseline: TextBaseline.alphabetic,
              children: [
                Text('R\$',
                    style: TextStyle(
                        color: Neon.amber,
                        fontSize: 14,
                        fontWeight: FontWeight.w800)),
                Text(value,
                    style: TextStyle(
                        color: Neon.amber,
                        fontSize: 26,
                        fontWeight: FontWeight.w900)),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
