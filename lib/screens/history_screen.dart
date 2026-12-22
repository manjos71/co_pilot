import 'dart:async';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import 'home_screen.dart' show OfferTile;
import 'list99_screen.dart';
import 'manual_entry_screen.dart';
import 'trip_import.dart';
import '../widgets/app_sheet.dart';
import '../widgets/platform_tabs.dart';
import 'history_display.dart';
import 'history_filters.dart';
import '../widgets/ui_states.dart';

/// Atalho "Ofertas antes de hoje" da exclusão em lote: ofertas NÃO aceitas lidas antes de [dayStartMs].
/// Corrida aceita (inclusive cancelada), bônus e card manual nunca entram.
List<OfferRecord> offersBefore(Iterable<OfferRecord> all, int dayStartMs) => all
    .where((o) => o.time < dayStartMs && !o.accepted && !o.isBonus && !o.manual)
    .toList();

/// Atalho "Tudo antes de hoje": todos os cards lidos antes de [dayStartMs], inclusive corridas aceitas, bônus e manuais.
List<OfferRecord> allBefore(Iterable<OfferRecord> all, int dayStartMs) =>
    all.where((o) => o.time < dayStartMs).toList();

class HistoryScreen extends StatefulWidget {
  const HistoryScreen({super.key, required this.active});

  final bool active;

  @override
  State<HistoryScreen> createState() => _HistoryScreenState();
}

class _HistoryScreenState extends State<HistoryScreen> {
  List<OfferRecord> _items = const [];
  // Histórico completo, inclusive as ofertas abaixo de R$ 4 que a lista esconde (entram em "Ofertas antes de hoje")
  List<OfferRecord> _all = const [];
  final Set<String> _selectedPlatforms = {}; // vazio = todos os apps
  final Set<String> _selectedStatuses = {}; // vazio = todos os status
  HistoryDateFilter? _dateFilter; // null = todas as datas
  String _version = ''; // ex.: v1.5.1 (121) — ao lado do título
  Timer? _timer;
  // Seleção para excluir em lote: "time" dos cards marcados (sobrevive à atualização automática de 4 s)
  bool _selecting = false;
  bool _deleting = false;
  final Set<int> _selection = {};
  // Estados da primeira carga (a atualização de 4 s que falhar depois mantém a lista na tela)
  bool _loaded = false;
  Object? _loadError;
  // Dica do toque longo: some depois de "Entendi" ou do primeiro toque longo (começa escondida para não piscar)
  bool _hintSeen = true;

  @override
  void initState() {
    super.initState();
    _load();
    Native.uiFlag(_hintFlag).then((seen) {
      if (mounted && !seen) setState(() => _hintSeen = false);
    });
    _loadDisplay();
    Native.getAppVersion().then((v) {
      if (mounted)
        setState(() => _version = (v['versionDisplay'] ?? '').toString());
    });
    // Com a aba aberta, o histórico se atualiza sozinho: a oferta lida agora aparece sem sair e voltar da tela
    _timer = Timer.periodic(const Duration(seconds: 4), (_) {
      if (widget.active) _load();
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    _filterRev.dispose();
    _displayRev.dispose();
    super.dispose();
  }

  @override
  void didUpdateWidget(covariant HistoryScreen old) {
    super.didUpdateWidget(old);
    if (widget.active && !old.active) _load();
    // Saiu da aba: a seleção não fica pendurada (e o "voltar" do Android volta a funcionar normalmente)
    if (!widget.active && old.active && _selecting) {
      _selecting = false;
      _selection.clear();
    }
  }

  InDriveCampaignStatus? _idc; // campanha do inDrive em andamento (só no período)
  UberMissionsStatus? _um; // missão da Uber em andamento (só no período)

  Future<void> _load() async {
    try {
      final h = await Native.getHistory();
      final idc = await Native.inDriveCampaign();
      final um = await Native.uberMissions();
      // Cards manuais (corrida/bônus) e corridas aceitas sempre aparecem (ex.: PIN sem oferta, valor a preencher);
      // ofertas só lidas abaixo de R$ 4 são ruído de leitura
      if (!mounted) return;
      setState(() {
        _loaded = true;
        _loadError = null;
        _all = h;
        _idc = idc?.active == true ? idc : null; // fora do período, nada da campanha aparece
        _um = um;
        _items = h
            .where((o) => o.manual || o.isBonus || o.accepted || o.price >= 4.0)
            .toList();
        // Card que sumiu (excluído no outro aparelho) sai da seleção: a contagem fica certa
        if (_selection.isNotEmpty) {
          final alive = {for (final o in h) o.time};
          _selection.retainWhere(alive.contains);
        }
      });
    } catch (e) {
      if (mounted && !_loaded) setState(() => _loadError = e);
    }
  }

  // ───────────── Seleção para excluir em lote ─────────────

  int get _todayStartMs {
    final n = DateTime.now();
    return DateTime(n.year, n.month, n.day).millisecondsSinceEpoch;
  }

  /// Inclui as ofertas abaixo de R$ 4 que a lista não mostra.
  List<OfferRecord> get _offersBeforeToday => offersBefore(_all, _todayStartMs);

  void _startSelecting([OfferRecord? first]) => setState(() {
        _selecting = true;
        if (first != null) _selection.add(first.time);
      });

  void _stopSelecting() => setState(() {
        _selecting = false;
        _selection.clear();
      });

  void _toggleSelected(OfferRecord o) => setState(() {
        if (!_selection.remove(o.time)) _selection.add(o.time);
      });

  /// Marca o grupo inteiro; se já estava todo marcado, desmarca.
  void _toggleGroup(List<OfferRecord> group) => setState(() {
        final times = group.map((o) => o.time);
        if (times.every(_selection.contains)) {
          _selection.removeAll(times);
        } else {
          _selection.addAll(times);
        }
      });

  Future<void> _deleteSelected() async {
    if (_selection.isEmpty || _deleting) return;
    final byTime = {for (final o in _all) o.time: o};
    final chosen =
        _selection.map((t) => byTime[t]).whereType<OfferRecord>().toList();
    if (chosen.isEmpty) return;
    final bonus = chosen.where((o) => o.isBonus).length;
    final rides = chosen.where((o) => !o.isBonus && o.accepted).length;
    final manual =
        chosen.where((o) => !o.isBonus && !o.accepted && o.manual).length;
    final offers = chosen.length - bonus - rides - manual;
    final visible = {for (final o in _items) o.time};
    final hidden = chosen.where((o) => !visible.contains(o.time)).length;
    String plural(int n, String one, String many) => n == 1 ? one : many;
    // Com dois aparelhos, o app sincroniza logo depois (o outro apaga os mesmos cards)
    var solo = false;
    try {
      solo = (await Native.getSettings()).workMode == 'solo';
    } catch (_) {}
    if (!mounted) return;

    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        backgroundColor: Neon.surface,
        title: Text(
            'Excluir ${chosen.length} ${plural(chosen.length, 'card', 'cards')}?',
            style: TextStyle(color: Neon.red, fontWeight: FontWeight.bold)),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            if (offers > 0)
              Text(
                  '• $offers ${plural(offers, 'oferta não aceita', 'ofertas não aceitas')}'
                  '${hidden > 0 ? ' ($hidden abaixo de R\$ 4, que a lista não mostra)' : ''}',
                  style: TextStyle(color: Neon.white)),
            if (rides > 0)
              Text(
                  '• $rides ${plural(rides, 'corrida aceita', 'corridas aceitas')}: '
                  '${plural(rides, 'sai', 'saem')} dos ganhos e dos relatórios',
                  style: const TextStyle(
                      color: Color(0xFFF87171), fontWeight: FontWeight.bold)),
            if (bonus > 0)
              Text('• $bonus ${plural(bonus, 'bônus', 'bônus')}',
                  style: const TextStyle(
                      color: Color(0xFFF87171), fontWeight: FontWeight.bold)),
            if (manual > 0)
              Text(
                  '• $manual ${plural(manual, 'card manual', 'cards manuais')}',
                  style: TextStyle(color: Neon.white)),
            const SizedBox(height: 12),
            Text(
              solo
                  ? 'Não pode ser desfeito.'
                  : 'Não pode ser desfeito. O outro aparelho apaga os mesmos cards: a sincronização começa em seguida.',
              style: TextStyle(color: Neon.textDim, fontSize: 12.5),
            ),
          ],
        ),
        actions: [
          FilledButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('CANCELAR'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: Text('EXCLUIR',
                style: TextStyle(color: Neon.red, fontWeight: FontWeight.bold)),
          ),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    setState(() => _deleting = true);
    int n = 0;
    try {
      n = await Native.deleteHistoryItems(chosen.map((o) => o.time).toList());
    } catch (_) {}
    if (!mounted) return;
    setState(() {
      _deleting = false;
      _selecting = false;
      _selection.clear();
    });
    await _load();
    if (!mounted) return;
    ScaffoldMessenger.of(context).clearSnackBars();
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      duration: const Duration(seconds: 3),
      backgroundColor: n > 0 ? const Color(0xFF991B1B) : Neon.red,
      content: Text(n > 0
          ? '✓ $n ${plural(n, 'card excluído', 'cards excluídos')} do histórico.'
              '${solo ? '' : ' Sincronizando com o outro aparelho…'}'
          : 'Nada foi excluído (os cards já não estavam no histórico).'),
    ));
  }

  Widget _selectChip({
    required IconData icon,
    required String label,
    required Color color,
    VoidCallback? onTap,
    bool on = false,
  }) {
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: GlassChip(
          icon: on ? Icons.check_box_rounded : icon,
          label: label,
          color: color,
          selected: on,
          onTap: onTap),
    );
  }

  /// Cabeçalho do modo seleção: sair, contagem, EXCLUIR e os atalhos de marcação.
  Widget _buildSelectionHeader() {
    final before = _offersBeforeToday;
    final everything = allBefore(_all, _todayStartMs);
    final visible = _filteredItems;
    final beforeOn =
        before.isNotEmpty && before.every((o) => _selection.contains(o.time));
    final everythingOn = everything.isNotEmpty &&
        everything.every((o) => _selection.contains(o.time));
    final visibleOn =
        visible.isNotEmpty && visible.every((o) => _selection.contains(o.time));
    final n = _selection.length;
    return Padding(
      padding: const EdgeInsets.fromLTRB(4, 8, 12, 4),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              IconButton(
                onPressed: _deleting ? null : _stopSelecting,
                tooltip: 'Sair da seleção',
                icon: Icon(Icons.close_rounded, color: Neon.white, size: 24),
              ),
              Expanded(
                child: Text(
                  n == 0
                      ? 'Toque nos cards para marcar'
                      : '$n ${n == 1 ? 'selecionado' : 'selecionados'}',
                  style: TextStyle(
                      color: Neon.white,
                      fontSize: 16,
                      fontWeight: FontWeight.w900),
                ),
              ),
              FilledButton.icon(
                onPressed: n == 0 || _deleting ? null : _deleteSelected,
                style: FilledButton.styleFrom(
                  backgroundColor: Neon.red,
                  foregroundColor: Colors.white,
                  disabledBackgroundColor: Neon.surfaceHi,
                  disabledForegroundColor: Neon.textDim,
                ),
                icon: _deleting
                    ? const SizedBox(
                        width: 16,
                        height: 16,
                        child: CircularProgressIndicator(
                            strokeWidth: 2, color: Colors.white))
                    : const Icon(Icons.delete_rounded, size: 18),
                label: const Text('EXCLUIR',
                    style: TextStyle(fontWeight: FontWeight.w900)),
              ),
            ],
          ),
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.fromLTRB(12, 4, 4, 2),
            child: Row(
              children: [
                _selectChip(
                  icon: Icons.history_rounded,
                  label: 'Ofertas antes de hoje (${before.length})',
                  color: Neon.amber,
                  on: beforeOn,
                  onTap: before.isEmpty ? null : () => _toggleGroup(before),
                ),
                _selectChip(
                  icon: Icons.event_busy_rounded,
                  label: 'Tudo antes de hoje (${everything.length})',
                  color: const Color(0xFFF87171),
                  on: everythingOn,
                  onTap: everything.isEmpty
                      ? null
                      : () => _toggleGroup(everything),
                ),
                _selectChip(
                  icon: Icons.select_all_rounded,
                  label: 'Toda a lista (${visible.length})',
                  color: Neon.cyan,
                  on: visibleOn,
                  onTap: visible.isEmpty ? null : () => _toggleGroup(visible),
                ),
                if (n > 0)
                  _selectChip(
                    icon: Icons.remove_done_rounded,
                    label: 'Desmarcar tudo',
                    color: Neon.textDim,
                    onTap: () => setState(_selection.clear),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  /// Card da lista; no modo seleção, o toque marca/desmarca (os botões do card ficam inativos).
  Widget _buildTile(OfferRecord o) {
    final tile = o.isBonus
        ? BonusTile(
            bonus: o,
            onLongPress: _selecting ? null : () => _showItemOptions(o))
        : OfferTile(
            offer: o,
            showAddresses: _display.addresses,
            showMarkers: _display.markers,
            showDetails: _display.details,
            campaignTag: _idc?.tagFor(o.time) ?? _um?.tagFor(o.time),
            onLongPress: _selecting ? null : () => _showItemOptions(o));
    if (!_selecting) return tile;
    final sel = _selection.contains(o.time);
    final radius = BorderRadius.circular(o.isBonus ? 14 : 18);
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: () => _toggleSelected(o),
      onLongPress: () => _toggleSelected(o),
      child: Stack(
        clipBehavior: Clip.none,
        children: [
          IgnorePointer(child: Opacity(opacity: sel ? 1.0 : 0.6, child: tile)),
          if (sel)
            Positioned.fill(
              child: IgnorePointer(
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    color: Neon.red.withValues(alpha: 0.08),
                    borderRadius: radius,
                    border: Border.all(color: Neon.red, width: 2.5),
                  ),
                ),
              ),
            ),
          Positioned(
            top: -4,
            right: -4,
            child: Container(
              width: 28,
              height: 28,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: sel ? Neon.red : Neon.surface,
                border:
                    Border.all(color: sel ? Neon.red : Neon.white60, width: 2),
              ),
              child: sel
                  ? const Icon(Icons.check_rounded,
                      size: 18, color: Colors.white)
                  : null,
            ),
          ),
        ],
      ),
    );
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

  /// Conferência em lote com os prints da lista da 99, da Uber ou do inDrive: grava só o que o motorista aceitar, e dá para desfazer.
  Future<void> _checkList99() async {
    final n = await openList99Check(context);
    if (n == null || !mounted) return;
    await _load();
    if (!mounted) return;
    final messenger = ScaffoldMessenger.of(context);
    messenger.showSnackBar(SnackBar(
      duration: const Duration(seconds: 12),
      content: Text(n == 1 ? '1 corrida atualizada pela lista.' : '$n corridas atualizadas pela lista.'),
      action: SnackBarAction(label: 'Desfazer', onPressed: _undoList99),
    ));
  }

  Future<void> _undoList99() async {
    (int, int)? r;
    try {
      r = await Native.undoList99();
    } catch (_) {}
    if (!mounted) return;
    await _load();
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      backgroundColor: r == null ? Neon.red : null,
      content: Text(r == null ? 'Não foi possível desfazer.' : _undoneText(r)),
    ));
  }

  static String _undoneText((int, int) r) {
    final (undone, kept) = r;
    if (kept == 0) return 'Desfeito: os cards voltaram ao que eram.';
    final stay = kept == 1
        ? '1 card mudou depois da conferência e ficou como está.'
        : '$kept cards mudaram depois da conferência e ficaram como estão.';
    if (undone == 0) return 'Nada foi desfeito: $stay';
    return 'Desfeito em ${undone == 1 ? '1 card' : '$undone cards'}. $stay';
  }

  /// "Limpar histórico": apaga todos os cards neste aparelho e no outro (cada card vai como exclusão pela
  /// sincronização em tempo real). Irreversível nos dois: antes, oferece o backup do histórico.
  Future<void> _clear() async {
    final n = _items.length;
    final choice = await showActionSheet<String>(
      context,
      title: 'Apagar todo o histórico?',
      subtitle: 'Apaga as $n corridas neste aparelho e no outro. Não pode ser desfeito.',
      actions: const [
        SheetAction(
          value: 'backup',
          label: 'Fazer backup e apagar',
          subtitle: 'Guarda uma cópia antes de apagar',
          icon: Icons.cloud_upload_rounded,
        ),
        SheetAction(
          value: 'clear',
          label: 'Apagar sem backup',
          subtitle: 'Neste aparelho e no outro',
          icon: Icons.delete_forever_rounded,
          destructive: true,
        ),
      ],
    );
    if (!mounted || choice == null) return;
    if (choice == 'backup') {
      final b = await _runHistoryBackup(failSuffix: ' Nada foi apagado.');
      if (!mounted || b == _BackupResult.failed) return;
      // Pelo menu de compartilhar não dá para saber se a cópia foi guardada: confirma antes de apagar
      if (b == _BackupResult.shared && !await _confirmClearAfterShare(n)) return;
    }
    final gone = await Native.clearHistory();
    await _load();
    if (!mounted) return;
    _snack('Histórico apagado: $gone corrida(s). O outro aparelho apaga as mesmas assim que receber.');
  }

  /// Depois do menu de compartilhar: a cópia foi guardada? Só então apaga.
  Future<bool> _confirmClearAfterShare(int n) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Apagar agora?'),
        content: Text('Depois de guardar a cópia, apague as $n corridas neste aparelho e no outro.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancelar')),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: Text('Apagar tudo', style: TextStyle(color: Neon.red)),
          ),
        ],
      ),
    );
    return ok == true;
  }

  /// "Sem internet" + " Nada foi apagado." → "Sem internet. Nada foi apagado."
  static String _withSuffix(String m, String suffix) =>
      suffix.isEmpty ? m : '${RegExp(r'[.!?]$').hasMatch(m.trim()) ? m.trim() : '${m.trim()}.'}$suffix';

  void _snack(String text, {bool error = false, bool ok = false}) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      content: Text(text),
      backgroundColor: error ? Neon.red : (ok ? const Color(0xFF15803D) : null),
      duration: const Duration(seconds: 5),
    ));
  }

  /// Backup só do histórico: abre o menu de compartilhar ("Salvar no Drive" = sua conta Google).
  /// Restaurar: Configurações → Restaurar backup (o histórico é somado ao atual).
  Future<void> _backupHistory() async {
    await _runHistoryBackup();
  }

  /// Faz o backup do histórico: direto na conta Google conectada ([_BackupResult.drive]) ou pelo menu de compartilhar
  /// ([_BackupResult.shared], arquivo gerado — guardar é com o motorista). Mostra o resultado ([failSuffix] vai no
  /// fim da mensagem de falha).
  Future<_BackupResult> _runHistoryBackup({String failSuffix = ''}) async {
    final n = _items.length;
    // Conta Google conectada (Configurações): vai direto para a pasta do Amigão no Drive
    if (await Native.googleEmail() != null) {
      final r = await Native.driveBackup('historico');
      if (!mounted) return _BackupResult.failed;
      final ok = r['success'] == true;
      _snack(
        ok
            ? '✓ Backup do histórico ($n cards) salvo na sua conta Google.'
            : _withSuffix(r['message']?.toString() ?? 'Falha ao salvar no Google Drive.', failSuffix),
        error: !ok,
        ok: ok,
      );
      return ok ? _BackupResult.drive : _BackupResult.failed;
    }
    final res = await Native.exportBackup(kind: 'historico');
    if (!mounted) return _BackupResult.failed;
    final ok = res['success'] == true;
    _snack(
      ok
          ? '✓ Backup do histórico ($n cards) gerado. Escolha "Salvar no Drive" para guardar na sua conta Google.'
          : _withSuffix(res['message']?.toString() ?? 'Erro ao gerar o backup.', failSuffix),
      error: !ok,
      ok: ok,
    );
    return ok ? _BackupResult.shared : _BackupResult.failed;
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
                (o.badReason!.toLowerCase().contains('indesejado') ||
                    o.badReason!.toLowerCase().contains('área de risco')));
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

  bool _matchesDate(OfferRecord o) => _dateFilter == null || _dateFilter!.contains(o.time);

  int _countPlatform(String id) =>
      _items.where((o) => _matchesDate(o) && o.source.toLowerCase() == id.toLowerCase()).length;

  // Contador de status considerando as plataformas e a data selecionadas
  int _countForStatus(String statusId) {
    final base = _items.where((o) => _matchesPlatform(o) && _matchesDate(o));
    if (statusId == 'all') return base.length;
    return base.where((o) => _matchesStatus(o, statusId)).length;
  }

  List<OfferRecord> get _filteredItems {
    return _items.where((o) {
      final matchPlatform = _matchesPlatform(o) && _matchesDate(o);
      final matchStatus = _selectedStatuses.isEmpty ||
          _selectedStatuses.any((s) => _matchesStatus(o, s));
      return matchPlatform && matchStatus;
    }).toList();
  }

  // ───────────── Filtros ─────────────
  // Aplicativo: abas deslizantes no cabeçalho (seleção única). Situação: botão "Filtros", que abre a
  // gaveta no celular e um painel suspenso no tablet.

  /// Avisa o painel/gaveta de filtros aberto para redesenhar marcações e contagens.
  final _filterRev = ValueNotifier<int>(0);
  final _filterMenu = MenuController();
  bool _filterOpen = false;

  /// Tela larga (tablet ou celular deitado): cabeçalho numa linha só e filtros em painel suspenso.
  bool get _wide => MediaQuery.sizeOf(context).width >= 600;

  String? get _platform =>
      _selectedPlatforms.isEmpty ? null : _selectedPlatforms.first;

  void _setPlatform(String? id) => _changeFilters(() {
        _selectedPlatforms.clear();
        if (id != null) _selectedPlatforms.add(id);
      });

  int get _activeFilterCount => _selectedStatuses.length + (_dateFilter == null ? 0 : 1);

  void _changeFilters(VoidCallback fn) {
    setState(fn);
    _filterRev.value++;
  }

  void _toggleStatus(String id) {
    if (!_selectedStatuses.remove(id)) _selectedStatuses.add(id);
  }

  void _clearFilters() {
    _selectedPlatforms.clear();
    _selectedStatuses.clear();
    _dateFilter = null;
  }

  /// Filtros ligados, para o botão "Filtros" (a data entra como um deles: "Hoje", "7 dias", "12/12").
  List<HistoryFilter> get _activeStatusFilters => [
        if (_dateFilter != null)
          HistoryFilter('date', _dateFilter!.label(dayStart(DateTime.now())), Icons.event_rounded, Neon.cyan),
        for (final g in historyFilterGroups())
          for (final f in g.filters)
            if (_selectedStatuses.contains(f.id)) f,
      ];

  Map<String?, int> get _platformCounts => {
        null: _items.where(_matchesDate).length,
        for (final t in PlatformTabs.defaultTabs)
          if (t.id != null) t.id: _countPlatform(t.id!),
      };

  String get _filterScope => _platform == null
      ? 'Contagem em todos os aplicativos'
      : 'Contagem no $_platform';

  void _setFilterOpen(bool v) {
    // O menu avisa ao fechar até durante a montagem da tela: atualiza depois do quadro
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && _filterOpen != v) setState(() => _filterOpen = v);
    });
  }

  Widget _filterGrid({double? width}) => ValueListenableBuilder<int>(
        valueListenable: _filterRev,
        builder: (_, __, ___) => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            DateFilterBlock(
              value: _dateFilter,
              onChanged: (v) => _changeFilters(() => _dateFilter = v),
            ),
            FilterGrid(
              width: width,
              groups: historyFilterGroups(),
              count: _countForStatus,
              isOn: _selectedStatuses.contains,
              onToggle: (id) => _changeFilters(() => _toggleStatus(id)),
            ),
          ],
        ),
      );

  Widget _filterFooter(VoidCallback close) => ValueListenableBuilder<int>(
        valueListenable: _filterRev,
        builder: (_, __, ___) {
          final n = _filteredItems.length;
          return Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: _activeFilterCount == 0
                      ? null
                      : () => _changeFilters(() {
                            _selectedStatuses.clear();
                            _dateFilter = null;
                          }),
                  child: const Text('Limpar'),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                flex: 2,
                child: FilledButton(
                  onPressed: close,
                  child: Text(n == 1 ? 'Ver 1 card' : 'Ver $n cards'),
                ),
              ),
            ],
          );
        },
      );

  Future<void> _openFilters() async {
    if (_wide) {
      _filterMenu.isOpen ? _filterMenu.close() : _filterMenu.open();
      return;
    }
    setState(() => _filterOpen = true);
    await showAppSheet<void>(
      context,
      title: 'Filtros',
      subtitle: _filterScope,
      icon: Icons.tune_rounded,
      builder: (ctx) => _filterGrid(),
      footer: (ctx) => _filterFooter(() => Navigator.pop(ctx)),
    );
    if (mounted) setState(() => _filterOpen = false);
  }

  /// Painel suspenso do tablet: vidro fosco (camada única), grade Bento e rodapé com a ação.
  Widget _filterPopover() {
    const width = 440.0;
    const pad = 16.0;
    return SizedBox(
      width: width,
      child: FrostedGlass(
        radius: Radii.xl,
        padding: const EdgeInsets.fromLTRB(pad, 14, pad, pad),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text('Filtros', style: AppText.title),
            const SizedBox(height: 2),
            Text(_filterScope,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: AppText.caption.copyWith(color: Neon.textDim)),
            ConstrainedBox(
              constraints: BoxConstraints(
                  maxHeight: MediaQuery.sizeOf(context).height * 0.6),
              child: SingleChildScrollView(
                  primary: false, // o menu e a lista já usam o controlador principal
                  child: _filterGrid(width: width - pad * 2)),
            ),
            const SizedBox(height: 14),
            _filterFooter(_filterMenu.close),
          ],
        ),
      ),
    );
  }

  Widget _filtersControl({required bool compact}) {
    final button = FiltersButton(
      active: _activeStatusFilters,
      compact: compact,
      open: _filterOpen,
      onTap: _openFilters,
    );
    if (!_wide) return button;
    return MenuAnchor(
      controller: _filterMenu,
      alignmentOffset: const Offset(0, 8),
      onOpen: () => _setFilterOpen(true),
      onClose: () => _setFilterOpen(false),
      style: const MenuStyle(
        backgroundColor: WidgetStatePropertyAll(Colors.transparent),
        shadowColor: WidgetStatePropertyAll(Colors.transparent),
        surfaceTintColor: WidgetStatePropertyAll(Colors.transparent),
        elevation: WidgetStatePropertyAll(0),
        padding: WidgetStatePropertyAll(EdgeInsets.zero),
      ),
      menuChildren: [_filterPopover()],
      child: button,
    );
  }

  // ───────────── Exibição ─────────────
  // O que o card mostra (endereços e marcadores), ao lado de "Filtros". Fica só neste aparelho e muda na hora:
  // gaveta no celular e painel suspenso na tela larga. Em celular de 320 dp o botão não cabe na fileira (as abas
  // de aplicativo ficam ao lado de "Filtros", na mesma fileira) e a opção vai para o menu "Mais opções".

  CardDisplay _display = const CardDisplay();
  final _displayRev = ValueNotifier<int>(0);
  final _displayMenu = MenuController();
  bool _displayOpen = false;

  Future<void> _loadDisplay() async {
    final noAddresses = await Native.uiFlag(CardDisplay.addressesHiddenFlag);
    final noMarkers = await Native.uiFlag(CardDisplay.markersHiddenFlag);
    final noDetails = await Native.uiFlag(CardDisplay.detailsHiddenFlag);
    if (mounted) setState(() => _display = CardDisplay(addresses: !noAddresses, markers: !noMarkers, details: !noDetails));
  }

  void _setDisplay(CardDisplay v) {
    setState(() => _display = v);
    _displayRev.value++;
    Native.setUiFlag(CardDisplay.addressesHiddenFlag, !v.addresses);
    Native.setUiFlag(CardDisplay.markersHiddenFlag, !v.markers);
    Native.setUiFlag(CardDisplay.detailsHiddenFlag, !v.details);
  }

  /// Cabem os dois botões (só ícone) na fileira, ao lado das abas de aplicativo?
  static bool _displayFits(double rowWidth) =>
      rowWidth - PlatformTabs.widthOf(PlatformTabs.defaultTabs) - 8 >= CardDisplay.iconPairWidth;

  bool get _displayInline => _wide || _displayFits(MediaQuery.sizeOf(context).width - 32);

  Widget _displayPanel() => ValueListenableBuilder<int>(
        valueListenable: _displayRev,
        builder: (_, __, ___) => DisplayPanel(display: _display, onChanged: _setDisplay),
      );

  void _setDisplayOpen(bool v) {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && _displayOpen != v) setState(() => _displayOpen = v);
    });
  }

  Future<void> _openDisplay() async {
    if (_wide && _displayInline) {
      _displayMenu.isOpen ? _displayMenu.close() : _displayMenu.open();
      return;
    }
    setState(() => _displayOpen = true);
    await showAppSheet<void>(
      context,
      title: 'Exibição',
      subtitle: 'O que aparece no card',
      icon: Icons.visibility_rounded,
      builder: (ctx) => _displayPanel(),
    );
    if (mounted) setState(() => _displayOpen = false);
  }

  /// Painel suspenso da tela larga: vidro fosco (camada única) com os interruptores.
  Widget _displayPopover() {
    const width = 380.0;
    return SizedBox(
      width: width,
      child: FrostedGlass(
        radius: Radii.xl,
        padding: const EdgeInsets.fromLTRB(16, 14, 16, 16),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text('Exibição', style: AppText.title),
            const SizedBox(height: 2),
            Text('O que aparece no card', style: AppText.caption.copyWith(color: Neon.textDim)),
            const SizedBox(height: 12),
            _displayPanel(),
          ],
        ),
      ),
    );
  }

  Widget _displayControl({required bool compact}) {
    final button = DisplayButton(
      display: _display,
      compact: compact,
      open: _displayOpen,
      onTap: _openDisplay,
    );
    if (!_wide) return button;
    return MenuAnchor(
      controller: _displayMenu,
      alignmentOffset: const Offset(0, 8),
      onOpen: () => _setDisplayOpen(true),
      onClose: () => _setDisplayOpen(false),
      style: const MenuStyle(
        backgroundColor: WidgetStatePropertyAll(Colors.transparent),
        shadowColor: WidgetStatePropertyAll(Colors.transparent),
        surfaceTintColor: WidgetStatePropertyAll(Colors.transparent),
        elevation: WidgetStatePropertyAll(0),
        padding: WidgetStatePropertyAll(EdgeInsets.zero),
      ),
      menuChildren: [_displayPopover()],
      child: button,
    );
  }

  /// Fileira de filtros: "Filtros" e "Exibição" à esquerda, aplicativos à direita.
  Widget _filterRow() {
    final tabs = PlatformTabs(
      selected: _platform,
      counts: _platformCounts,
      onChanged: _setPlatform,
    );
    return LayoutBuilder(builder: (context, box) {
      final room =
          box.maxWidth - PlatformTabs.widthOf(PlatformTabs.defaultTabs) - 8;
      // Sem espaço para o segundo botão (320 dp): só "Filtros", e a exibição vai para "Mais opções"
      if (room < CardDisplay.iconPairWidth) {
        return Row(
          children: [
            Flexible(
              child: Align(
                alignment: Alignment.centerLeft,
                child: _filtersControl(compact: true),
              ),
            ),
            const SizedBox(width: 8),
            tabs,
          ],
        );
      }
      return Row(
        children: [
          Flexible(
            child: Align(
              alignment: Alignment.centerLeft,
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Flexible(child: _filtersControl(compact: room < 150)),
                  const SizedBox(width: 8),
                  _displayControl(compact: room < 300),
                ],
              ),
            ),
          ),
          const SizedBox(width: 8),
          tabs,
        ],
      );
    });
  }

  Widget _headerActions() => Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          IconButton(
            onPressed: _addManualEntry,
            tooltip: 'Adicionar ou conferir cards',
            icon: Icon(Icons.add_circle_outline_rounded,
                color: Neon.lime, size: 26),
          ),
          const SizedBox(width: 8),
          IconButton(
            onPressed: _showMoreMenu,
            tooltip: 'Mais opções',
            icon: Icon(Icons.more_horiz_rounded, color: Neon.textDim, size: 26),
          ),
        ],
      );

  /// Cabeçalho adaptável: no celular, título + ações e, embaixo, a fileira de filtros; na tela larga,
  /// tudo numa linha só.
  Widget _buildHeader() {
    final hasItems = _items.isNotEmpty;
    if (_wide && !_selecting) {
      return Padding(
        padding: const EdgeInsets.fromLTRB(20, 12, 12, 8),
        child: Row(
          children: [
            LargeTitle('Corridas', subtitle: _version),
            const SizedBox(width: 24),
            if (hasItems) Expanded(child: _filterRow()) else const Spacer(),
            const SizedBox(width: 12),
            _headerActions(),
          ],
        ),
      );
    }
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (_selecting)
          _buildSelectionHeader()
        else
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 12, 8, 4),
            child: Row(
              children: [
                Expanded(child: LargeTitle('Corridas', subtitle: _version)),
                _headerActions(),
              ],
            ),
          ),
        if (hasItems)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 10),
            child: _filterRow(),
          ),
      ],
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
        unawaited(_load()); // traz a hora do aceite gravada (a da leitura)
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
    _dismissHint(); // já descobriu o toque longo
    final action = await showActionSheet<String>(
      context,
      title: item.isBonus ? 'Bônus' : 'Corrida',
      subtitle: [
        item.source,
        if (item.price > 0)
          'R\$ ${item.price.toStringAsFixed(2).replaceAll('.', ',')}',
      ].where((t) => t.isNotEmpty).join(' · '),
      actions: [
        if (!item.isBonus)
          SheetAction(
            value: 'toggle',
            label: item.accepted
                ? 'Desmarcar corrida aceita'
                : 'Marcar como corrida aceita',
            subtitle: item.accepted
                ? 'Tira o aceite, a chegada, o início e o fim'
                : 'Aceite às ${item.readHhmm}, hora da leitura',
            icon:
                item.accepted ? Icons.check_circle : Icons.check_circle_outline,
            color: Neon.okGreen,
          ),
        SheetAction(
          value: 'edit',
          label: item.isBonus ? 'Editar bônus' : 'Editar corrida',
          subtitle: 'Valor, trechos, endereços, horários e observação',
          icon: Icons.edit_rounded,
          color: Neon.cyan,
        ),
        // 99: conferida em lote, pela lista ("+" → Conferir com a lista), e não card a card (21/12)
        if (!item.isBonus && item.source != '99')
          SheetAction(
            value: 'print',
            label: 'Completar pelo print',
            subtitle: '1 ou 2 prints dos detalhes preenchem o que falta',
            icon: Icons.document_scanner_rounded,
            color: Neon.lime,
          ),
        if (!item.isBonus && item.accepted)
          SheetAction(
            value: 'cancel',
            label: item.isCanceled
                ? 'Desmarcar cancelamento'
                : 'Marcar como cancelada',
            subtitle: 'Corrida aceita que foi cancelada',
            icon: item.isCanceled ? Icons.undo_rounded : Icons.cancel_outlined,
            color: Neon.red,
          ),
        SheetAction(
          value: 'select',
          label: 'Selecionar vários para excluir',
          subtitle: 'Marca este card e outros e exclui de uma vez',
          icon: Icons.checklist_rounded,
          color: Neon.amber,
        ),
        SheetAction(
          value: 'delete',
          label: item.isBonus ? 'Excluir bônus' : 'Excluir corrida',
          subtitle: 'Remove este card do histórico',
          icon: Icons.delete_outline,
          destructive: true,
        ),
      ],
    );
    if (action == null || !mounted) return;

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
    } else if (action == 'cancel') {
      await Native.toggleCanceled(item.time);
      await _load();
    } else if (action == 'toggle') {
      await _toggleAccepted(item);
    } else if (action == 'delete') {
      await _deleteItem(item);
    } else if (action == 'select') {
      _startSelecting(item);
    }
  }

  /// "+": escolhe o tipo de card (corrida ou bônus) e abre o formulário.
  Future<void> _addManualEntry() async {
    final choice = await showActionSheet<String>(
      context,
      title: 'Adicionar ou conferir',
      actions: [
        SheetAction(
          value: 'list99',
          label: 'Conferir com a lista',
          subtitle: 'Prints do histórico da 99, Uber ou inDrive: corrige os cards de uma vez',
          icon: Icons.fact_check_rounded,
          color: Neon.okGreen,
        ),
        SheetAction(
          value: 'ride',
          label: 'Corrida',
          subtitle: 'Valor, trechos, nota, endereços, aceite, início e fim',
          icon: Icons.local_taxi_rounded,
          color: Neon.cyan,
        ),
        SheetAction(
          value: 'bonus',
          label: 'Bônus da plataforma',
          subtitle: 'Promoções, metas e incentivos',
          icon: Icons.card_giftcard_rounded,
          color: Neon.amber,
        ),
        SheetAction(
          value: 'print',
          label: 'Importar de print',
          subtitle: 'Print dos detalhes da corrida: o app lê e preenche',
          icon: Icons.document_scanner_rounded,
          color: Neon.lime,
        ),
      ],
    );
    if (choice == null || !mounted) return;
    if (choice == 'list99') {
      await _checkList99();
      return;
    }
    if (choice == 'print') {
      await _importFromPrint();
      return;
    }
    final type =
        choice == 'bonus' ? ManualEntryType.bonus : ManualEntryType.ride;
    if (!mounted) return;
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
                Icon(Icons.delete_sweep_outlined, color: Neon.white, size: 20),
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

  // ───────────── Dica do toque longo (aparece uma vez) ─────────────

  static const _hintFlag = 'corridas_dica_toque_longo';

  void _dismissHint() {
    if (_hintSeen) return;
    setState(() => _hintSeen = true);
    Native.setUiFlag(_hintFlag);
  }

  Widget _hintCard(IconData icon, Color color, String text,
      {VoidCallback? onDismiss}) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
      child: Container(
        padding: EdgeInsets.fromLTRB(12, 8, onDismiss == null ? 12 : 4, 8),
        decoration: Glass.card(),
        child: Row(
          children: [
            Icon(icon, size: 18, color: color),
            const SizedBox(width: 10),
            Expanded(
              child: Text(text,
                  style: AppText.caption.copyWith(color: Neon.textDim)),
            ),
            if (onDismiss != null) ...[
              const SizedBox(width: 8),
              TextButton(onPressed: onDismiss, child: const Text('Entendi')),
            ],
          ],
        ),
      ),
    );
  }

  /// ⋯ do cabeçalho: ações menos usadas do histórico.
  Future<void> _showMoreMenu() async {
    final action = await showActionSheet<String>(
      context,
      title: 'Corridas',
      actions: [
        SheetAction(
          value: 'backup',
          label: 'Backup do histórico',
          subtitle: 'Salvar uma cópia no Google Drive',
          icon: Icons.cloud_upload_rounded,
          color: Neon.cyan,
        ),
        if (_items.isNotEmpty && !_displayInline)
          SheetAction(
            value: 'display',
            label: 'Exibição',
            subtitle: 'Mostrar ou ocultar endereços, marcadores e detalhes no card',
            icon: Icons.visibility_rounded,
            color: Neon.cyan,
          ),
        if (_items.isNotEmpty)
          SheetAction(
            value: 'select',
            label: 'Selecionar cards para excluir',
            subtitle: 'Ex.: todas as ofertas de antes de hoje',
            icon: Icons.checklist_rounded,
            color: Neon.amber,
          ),
        if (_items.isNotEmpty)
          SheetAction(
            value: 'clear',
            label: 'Limpar histórico',
            subtitle: 'Apaga todos os cards, neste aparelho e no outro',
            icon: Icons.delete_outline,
            destructive: true,
          ),
      ],
    );
    if (!mounted) return;
    switch (action) {
      case 'backup':
        await _backupHistory();
      case 'display':
        await _openDisplay();
      case 'select':
        _startSelecting();
      case 'clear':
        await _clear();
    }
  }

  @override
  Widget build(BuildContext context) {
    final filtered = _filteredItems;

    // No modo seleção, o "voltar" do Android sai da seleção em vez de sair do app
    return PopScope(
      canPop: !_selecting && !((_filterOpen || _displayOpen) && _wide),
      onPopInvokedWithResult: (didPop, _) {
        if (didPop) return;
        if (_filterMenu.isOpen) {
          _filterMenu.close();
        } else if (_displayMenu.isOpen) {
          _displayMenu.close();
        } else if (_selecting && !_deleting) {
          _stopSelecting();
        }
      },
      child: Column(
        children: [
          _buildHeader(),
          if (_items.isNotEmpty) ...[
            if (_selecting)
              _hintCard(
                Icons.checklist_rounded,
                Neon.amber,
                'Toque nos cards para marcar ou desmarcar. "Ofertas antes de hoje" deixa as corridas aceitas, '
                'bônus e cards manuais; "Tudo antes de hoje" leva tudo, inclusive as corridas aceitas.',
              )
            else if (!_hintSeen)
              _hintCard(
                Icons.touch_app_outlined,
                Neon.cyan,
                'Toque longo no card: editar, enviar endereço ao GPS do celular, marcar aceita ou cancelada, '
                'excluir ou selecionar vários.',
                onDismiss: _dismissHint,
              ),
          ],
          Expanded(
            child: !_loaded || _loadError != null
                ? StateView(
                    loading: !_loaded,
                    error: _loadError,
                    onRetry: () {
                      setState(() => _loadError = null);
                      _load();
                    },
                    isEmpty: false,
                    empty: const SizedBox.shrink(),
                    child: const SizedBox.shrink(),
                  )
                : _items.isEmpty
                    ? EmptyState(
                        icon: Icons.receipt_long_rounded,
                        title: 'Nenhuma corrida ainda',
                        message:
                            'As ofertas lidas no Uber, 99 e inDrive aparecem aqui. Você também pode lançar à mão.',
                        actionLabel: 'Adicionar corrida ou bônus',
                        actionIcon: Icons.add_rounded,
                        onAction: _addManualEntry,
                      )
                    : (filtered.isEmpty
                        ? EmptyState(
                            icon: Icons.filter_list_off_rounded,
                            title: 'Nada com esses filtros',
                            message:
                                'Nenhuma corrida combina com os filtros selecionados.',
                            actionLabel: 'Limpar filtros',
                            actionIcon: Icons.filter_alt_off_rounded,
                            onAction: () => _changeFilters(_clearFilters),
                          )
                        : ListView.separated(
                            padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
                            itemCount: filtered.length,
                            separatorBuilder: (_, __) =>
                                const SizedBox(height: 10),
                            itemBuilder: (_, i) => _buildTile(filtered[i]),
                          )),
          ),
        ],
      ),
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
                      style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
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

/// Como terminou o backup do histórico antes de apagar.
enum _BackupResult { drive, shared, failed }
