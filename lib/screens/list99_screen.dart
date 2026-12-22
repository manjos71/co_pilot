import 'package:flutter/material.dart';

import '../bridge.dart';
import '../services/day_report.dart';
import '../services/list99.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';
import '../widgets/ui_states.dart';

/// "Conferir com a lista" da 99, da Uber ou do inDrive (menu "+" do histórico): escolhe os prints, compara e grava só o que o motorista aceitar. Devolve
/// quantos cards mudaram, ou null se nada foi salvo.
Future<int?> openList99Check(BuildContext context) async {
  final messenger = ScaffoldMessenger.of(context);
  final List<String> uris;
  try {
    uris = await Native.pickListPrints();
  } catch (_) {
    messenger.showSnackBar(SnackBar(content: const Text('Não foi possível abrir os prints.'), backgroundColor: Neon.red));
    return null;
  }
  if (uris.isEmpty || !context.mounted) return null;
  return Navigator.of(context).push<int>(MaterialPageRoute(builder: (_) => List99Screen(uris: uris)));
}

/// Conferência em lote dos cards pela lista de corridas da plataforma (99, Uber ou inDrive): cada corrida com o que muda no card dela.
class List99Screen extends StatefulWidget {
  const List99Screen({super.key, required this.uris, this.controller});
  final List<String> uris;
  final List99Controller? controller;

  @override
  State<List99Screen> createState() => _List99ScreenState();
}

class _List99ScreenState extends State<List99Screen> {
  late final List99Controller _c = widget.controller ?? List99Controller();
  late List<String> _uris = widget.uris;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    _c.load(_uris);
  }

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  void _snack(String text, {bool bad = false}) =>
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text), backgroundColor: bad ? Neon.red : null));

  /// Outros prints, ou mais alguns junto dos que já foram lidos (o que faltou no meio da lista).
  Future<void> _pick({bool add = false}) async {
    try {
      final more = await Native.pickListPrints();
      if (more.isEmpty || !mounted) return;
      _uris = add ? {..._uris, ...more}.toList() : more;
      await _c.load(_uris);
    } catch (_) {
      if (mounted) _snack('Não foi possível abrir os prints.', bad: true);
    }
  }

  Future<void> _save() async {
    final items = _c.payload();
    if (items.isEmpty || _saving) return;
    setState(() => _saving = true);
    try {
      final (changed, created) = await Native.applyList99(items);
      if (mounted) Navigator.of(context).pop(changed + created);
    } catch (_) {
      if (!mounted) return;
      setState(() => _saving = false);
      _snack('Não foi possível salvar. Nada foi alterado.', bad: true);
    }
  }

  Future<void> _inform(List99Item i, List99Ask a) async {
    final text = await showInformAddress(context, a);
    if (text != null && mounted) _c.inform(i, a, text);
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: _c,
      builder: (context, _) => Scaffold(
        backgroundColor: Neon.bg,
        appBar: AppBar(title: const Text('Conferir com a lista')),
        body: StateView(
          loading: _c.loading,
          loadingMessage: _c.total > 1 ? 'Lendo os prints: ${_c.read} de ${_c.total}' : 'Lendo o print',
          error: _c.error,
          onRetry: () => _c.load(_uris),
          isEmpty: _c.items.isEmpty,
          // Print que o leitor recusou é erro (com o motivo); print sem corrida é vazio
          empty: _c.failed > 0
              ? ErrorState(title: 'Não consegui ler os prints', message: _c.failure, onRetry: () => _c.load(_uris))
              : EmptyState(
                  icon: Icons.image_search_rounded,
                  title: 'Nenhuma corrida nestes prints',
                  message: 'Use os prints do histórico de corridas da 99, da Uber ou do inDrive, com a data, o valor e os endereços.',
                  actionLabel: 'Escolher outros prints',
                  actionIcon: Icons.add_photo_alternate_rounded,
                  onAction: _pick,
                ),
          child: _content(),
        ),
        bottomNavigationBar: _c.selected == 0 ? null : _footer(),
      ),
    );
  }

  Widget _footer() {
    final n = _c.selected;
    return DecoratedBox(
      decoration: BoxDecoration(color: Neon.bg, border: Border(top: BorderSide(color: Glass.hairline))),
      child: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 10, 16, 12),
          child: FilledButton.icon(
            style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(48)),
            onPressed: _saving ? null : _save,
            icon: _saving
                ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : const Icon(Icons.check_rounded),
            label: Text(n == 1 ? 'Salvar 1 ajuste' : 'Salvar $n ajustes'),
          ),
        ),
      ),
    );
  }

  Widget _content() {
    final rows = <Widget>[_Summary(c: _c, onMore: () => _pick(add: true))];
    int? day;
    for (final i in _c.items) {
      final d = DateTime.fromMillisecondsSinceEpoch(i.at);
      final key = d.year * 10000 + d.month * 100 + d.day;
      if (key != day) {
        day = key;
        rows.add(Padding(
          padding: const EdgeInsets.fromLTRB(4, 18, 4, 8),
          child: Text(_dayText(d), style: AppText.headline),
        ));
      }
      rows.add(Padding(
        padding: const EdgeInsets.only(bottom: 10),
        child: _RideCard(item: i, showApp: _c.apps.length > 1, onToggle: (c) => _c.toggle(i, c), onInform: (a) => _inform(i, a)),
      ));
    }
    if (_c.missing.isNotEmpty) rows.add(_Missing(_c.missing));
    return ListView.builder(
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 28),
      itemCount: rows.length,
      itemBuilder: (_, k) => rows[k],
    );
  }

  static String _dayText(DateTime d) {
    const w = ['Segunda', 'Terça', 'Quarta', 'Quinta', 'Sexta', 'Sábado', 'Domingo'];
    String two(int v) => v.toString().padLeft(2, '0');
    return '${w[d.weekday - 1]}, ${two(d.day)}/${two(d.month)}';
  }
}

String _hhmm(int ms) {
  final t = DateTime.fromMillisecondsSinceEpoch(ms);
  return '${t.hour.toString().padLeft(2, '0')}:${t.minute.toString().padLeft(2, '0')}';
}

/// Total da lista e do Amigão, "Marcar todos" e o que ficou de fora.
class _Summary extends StatelessWidget {
  const _Summary({required this.c, required this.onMore});
  final List99Controller c;
  final VoidCallback onMore;

  @override
  Widget build(BuildContext context) {
    final n = c.rides;
    final now = c.cardTotal, after = c.cardTotalAfter;
    final changes = (after - now).abs() >= 0.01;
    Widget total(String label, Widget value) => Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(label, style: AppText.caption),
            const SizedBox(height: 2),
            FittedBox(fit: BoxFit.scaleDown, alignment: Alignment.centerLeft, child: value),
          ]),
        );
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.card(),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Text(n == 1 ? '1 corrida na lista' : '$n corridas na lista', style: AppText.headline),
        const SizedBox(height: 10),
        Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
          total(c.apps.length == 1 ? (c.apps.first == 'inDrive' ? 'No inDrive' : 'Na ${c.apps.first}') : 'Na lista',
              Text(DayReport.brl(c.listTotal), style: AppText.title)),
          const SizedBox(width: 12),
          total(
            changes ? 'Amigão, ao salvar' : 'No Amigão',
            Text.rich(TextSpan(children: [
              if (changes) ...[
                TextSpan(
                    text: DayReport.brl(now),
                    style: AppText.caption.copyWith(decoration: TextDecoration.lineThrough, decorationColor: Neon.textDim)),
                const TextSpan(text: '  '),
              ],
              TextSpan(text: DayReport.brl(after), style: AppText.title),
            ])),
          ),
        ]),
        if (c.apps.contains('inDrive')) ...[
          const SizedBox(height: 8),
          Text('A lista do inDrive mostra o valor já sem a taxa de 1%; o card fica com o valor oferecido.', style: AppText.caption),
        ],
        if (c.extrasTotal > 0) ...[
          const SizedBox(height: 8),
          Text('Fora desta soma: ${DayReport.brl(c.extrasTotal)} em recompensas.', style: AppText.caption),
        ],
        if (c.lost > 0 || c.failed > 0) ...[
          const SizedBox(height: 10),
          _Notice([
            if (c.lost > 0)
              c.lost == 1
                  ? 'Uma corrida ficou de fora: a data dela não aparece. Inclua o print de cima.'
                  : '${c.lost} corridas ficaram de fora: a data delas não aparece. Inclua os prints de cima.',
            if (c.failed > 0) c.failed == 1 ? 'Um print não foi lido.' : '${c.failed} prints não foram lidos.',
          ].join(' ')),
        ],
        const SizedBox(height: 8),
        Wrap(spacing: 8, runSpacing: 8, children: [
          if (c.proposals > 0 && !(c.allOn && c.onlyTyped))
            OutlinedButton.icon(
              style: OutlinedButton.styleFrom(minimumSize: const Size(44, 48)),
              onPressed: () => c.setAll(!c.allOn),
              icon: Icon(c.allOn ? Icons.remove_done_rounded : Icons.done_all_rounded, size: 18),
              label: Text(c.allOn ? 'Desmarcar todos' : 'Aceitar todos'),
            ),
          TextButton.icon(
            style: TextButton.styleFrom(minimumSize: const Size(44, 48)),
            onPressed: onMore,
            icon: const Icon(Icons.add_photo_alternate_outlined, size: 18),
            label: const Text('Incluir prints'),
          ),
        ]),
        if (c.routing)
          Padding(
            padding: const EdgeInsets.only(top: 6),
            child: Row(children: [
              SizedBox(width: 14, height: 14, child: CircularProgressIndicator(strokeWidth: 2, color: Neon.cyan)),
              const SizedBox(width: 8),
              Expanded(child: Text('Calculando a distância pelos endereços', style: AppText.caption)),
            ]),
          ),
      ]),
    );
  }
}

class _Notice extends StatelessWidget {
  const _Notice(this.text);
  final String text;

  @override
  Widget build(BuildContext context) => Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Icon(Icons.info_outline_rounded, size: 16, color: Neon.amber),
        const SizedBox(width: 8),
        Expanded(child: Text(text, style: AppText.caption.copyWith(color: Neon.amber))),
      ]);
}

/// Uma corrida da lista: cabeçalho, mudanças para marcar e os endereços sem número.
class _RideCard extends StatelessWidget {
  const _RideCard({required this.item, this.showApp = false, required this.onToggle, required this.onInform});
  final List99Item item;

  /// Prints de mais de uma plataforma: cada corrida diz de qual é.
  final bool showApp;
  final ValueChanged<List99Change> onToggle;
  final ValueChanged<List99Ask> onInform;

  (String, Color, IconData) get _badge {
    final n = item.changes.length;
    if (item.extra != null) return ('Bônus', Neon.lilac, Icons.card_giftcard_rounded);
    if (item.state == 'archived') return ('Já contada', Neon.textDim, Icons.inventory_2_outlined);
    if (item.state == 'running') return ('Em andamento', Neon.textDim, Icons.timelapse_rounded);
    if (item.state == 'new') return ('Sem card', Neon.amber, Icons.help_outline_rounded);
    if (!item.sure && item.note != null) return ('Confira', Neon.amber, Icons.help_outline_rounded);
    if (n == 0) return item.asks.isEmpty ? ('Confere', Neon.okGreen, Icons.check_circle_rounded) : ('Sem número', Neon.amber, Icons.edit_location_alt_outlined);
    return (n == 1 ? '1 ajuste' : '$n ajustes', Neon.cyan, Icons.tune_rounded);
  }

  @override
  Widget build(BuildContext context) {
    final (label, color, icon) = _badge;
    final card = item.card;
    // A lista do inDrive mostra a hora do fim
    final ended = item.app == 'inDrive';
    final when = ended
        ? 'fim às ${_hhmm(item.at)}${card == null ? '' : ' · aceita às ${_hhmm(card.acceptedAt)}'}'
        : card == null || item.extra != null || _hhmm(card.acceptedAt) == _hhmm(item.at)
            ? _hhmm(item.at)
            : '${_hhmm(item.at)} · aceita às ${_hhmm(card.acceptedAt)}';
    final create = item.change('create');
    // Sem card: endereço e distância só fazem sentido se ele for criado
    final dependent = create != null && !create.on;
    return Container(
      padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
      decoration: Glass.card(radius: Radii.md),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(item.price == null ? 'Sem valor no print' : DayReport.brl(item.price!), style: AppText.headline),
              const SizedBox(height: 1),
              Text([if (showApp) item.app, when, if (item.extra != null) item.extra!, if (item.cash == true) 'em dinheiro'].join(' · '),
                  style: AppText.caption),
            ]),
          ),
          const SizedBox(width: 8),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
            decoration: ShapeDecoration(color: color.withValues(alpha: 0.14), shape: Radii.shape(Radii.xs)),
            child: Row(mainAxisSize: MainAxisSize.min, children: [
              Icon(icon, size: 14, color: color),
              const SizedBox(width: 4),
              Text(label, style: AppText.caption.copyWith(color: color, fontWeight: FontWeight.w700)),
            ]),
          ),
        ]),
        const SizedBox(height: 6),
        if (item.pickup != null) _place(Icons.trip_origin_rounded, item.pickup!),
        if (item.dropoff != null) _place(Icons.place_rounded, item.dropoff!),
        if (item.note != null)
          Padding(
            padding: const EdgeInsets.only(top: 6),
            child: item.extra != null && item.sure ? Text(item.note!, style: AppText.caption) : _Notice(item.note!),
          ),
        if (item.changes.isNotEmpty) ...[
          const SizedBox(height: 8),
          Divider(color: Glass.hairline),
          for (final c in item.changes)
            _ChangeRow(change: c, enabled: !dependent || c.key == 'create', onTap: () => onToggle(c)),
        ],
        for (final a in item.asks) _askRow(a),
        if (item.routeError != null)
          Padding(padding: const EdgeInsets.only(top: 4), child: Text('Distância: ${item.routeError}', style: AppText.caption)),
      ]),
    );
  }

  Widget _place(IconData icon, String text) => Padding(
        padding: const EdgeInsets.only(top: 2),
        child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Padding(padding: const EdgeInsets.only(top: 2), child: Icon(icon, size: 13, color: Neon.textDim)),
          const SizedBox(width: 6),
          Expanded(child: Text(text, maxLines: 2, overflow: TextOverflow.ellipsis, style: AppText.caption)),
        ]),
      );

  /// O que falta no endereço da lista e o que o card tem. Sem a rua ("448 , Cidade São Mateus") ou só com o fim do nome dela
  /// ("Hunnicutt, Vila Rio de Janeiro"), a lista não diz que a rua é outra.
  static String askText(List99Ask a) {
    final unread = OfferRecord.addressUnread.toLowerCase();
    // "R. São Manoel 3." já termina em ponto
    final card = 'No card: ${(a.current ?? unread).replaceFirst(RegExp(r'\.+$'), '')}.';
    // A rua da lista já entrou no card vazio: o número fica para quem souber
    if (a.optional) return '${a.label}: ${theApp(a.app)} não mostra o número. Se quiser, informe.';
    if (a.street == null && a.app != '99') return '${a.label}: a lista ${ofApp(a.app)} mostra só "${a.seen}", sem o número. $card';
    if (a.street == null) {
      final what = RegExp(r'^\s*\d').hasMatch(a.seen)
          ? 'a lista mostra só o número e o bairro, sem a rua'
          : 'a lista mostra só parte do nome da rua, sem o número';
      return '${a.label}: $what. $card';
    }
    if (a.current == null) return '${a.label}: $unread no card, e a lista não mostra o número.';
    if (a.same) return '${a.label}: a lista também não mostra o número. $card';
    return '${a.label}: a lista mostra outra rua, sem o número. $card';
  }

  /// A lista mostrou o endereço sem o número: sem ele não completa nem troca o do card.
  Widget _askRow(List99Ask a) => Padding(
        padding: const EdgeInsets.only(top: 8),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(askText(a), style: AppText.caption.copyWith(color: Neon.amber)),
          TextButton.icon(
            style: TextButton.styleFrom(minimumSize: const Size(44, 48), padding: const EdgeInsets.symmetric(horizontal: 8)),
            onPressed: () => onInform(a),
            icon: const Icon(Icons.edit_location_alt_rounded, size: 18),
            label: Text(a.pickup ? 'Informar o embarque' : 'Informar o destino'),
          ),
        ]),
      );
}

/// Linha de uma mudança: a linha inteira marca e desmarca. O que sai fica riscado, seguido do que entra.
class _ChangeRow extends StatelessWidget {
  const _ChangeRow({required this.change, required this.enabled, required this.onTap});
  final List99Change change;
  final bool enabled;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final on = change.on && enabled;
    final before = change.before;
    return Semantics(
      container: true,
      checked: on,
      enabled: enabled,
      label: '${change.label}: ${before == null ? '' : 'de $before '}para ${change.after}. ${change.why}',
      onTap: enabled ? onTap : null,
      excludeSemantics: true,
      child: Opacity(
        opacity: enabled ? 1 : 0.45,
        child: Pressable(
          scale: 0.985,
          onTap: enabled ? onTap : null,
          child: ConstrainedBox(
            constraints: const BoxConstraints(minHeight: 48),
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: 8),
              child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                AnimatedSwitcher(
                  duration: Motion.fast,
                  child: Icon(on ? Icons.check_circle_rounded : Icons.radio_button_unchecked_rounded,
                      key: ValueKey(on), size: 24, color: on ? Neon.okGreen : Neon.textDim),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(change.label, style: AppText.caption.copyWith(fontWeight: FontWeight.w700)),
                    const SizedBox(height: 1),
                    Text.rich(TextSpan(children: [
                      if (before != null)
                        TextSpan(
                          text: before,
                          style: AppText.body.copyWith(color: Neon.textDim, decoration: TextDecoration.lineThrough, decorationColor: Neon.textDim),
                        ),
                      if (before != null) TextSpan(text: change.isAddress ? '\n' : '  '),
                      TextSpan(text: change.after, style: AppText.body.copyWith(fontWeight: FontWeight.w600)),
                    ])),
                    const SizedBox(height: 1),
                    Text(change.why, style: AppText.caption),
                  ]),
                ),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}

/// Corridas concluídas no Amigão, entre a primeira e a última conferidas, que a lista não mostrou.
class _Missing extends StatelessWidget {
  const _Missing(this.rides);
  final List<List99Missing> rides;

  @override
  Widget build(BuildContext context) => Container(
        margin: const EdgeInsets.only(top: 12),
        padding: const EdgeInsets.all(14),
        decoration: Glass.card(radius: Radii.md, tint: Neon.amber),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(rides.length == 1 ? 'Só no Amigão: 1 corrida' : 'Só no Amigão: ${rides.length} corridas', style: AppText.headline),
          const SizedBox(height: 2),
          Text('Não apareceram nestes prints. Pode ser card repetido ou um trecho da lista que faltou. Nada muda nelas aqui.', style: AppText.caption),
          for (final r in rides)
            Padding(
              padding: const EdgeInsets.only(top: 8),
              child: Text('${_hhmm(r.at)} · ${DayReport.brl(r.price)}${r.pickup == null ? '' : ' · ${r.pickup}'}', style: AppText.body),
            ),
        ]),
      );
}

/// Gaveta para completar o endereço que a lista mostra sem o número. Devolve o endereço que passou na regra, ou null.
Future<String?> showInformAddress(BuildContext context, List99Ask ask) {
  final key = GlobalKey<_InformAddressState>();
  return showAppSheet<String>(
    context,
    title: ask.pickup ? 'Informar o embarque' : 'Informar o destino',
    subtitle: 'Na lista ${ofApp(ask.app)}: ${ask.seen}',
    icon: Icons.edit_location_alt_rounded,
    builder: (_) => _InformAddress(key: key, ask: ask),
    footer: (_) => FilledButton.icon(
      style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(48)),
      onPressed: () => key.currentState?.submit(),
      icon: const Icon(Icons.check_rounded),
      label: const Text('Usar este endereço'),
    ),
  );
}

class _InformAddress extends StatefulWidget {
  const _InformAddress({super.key, required this.ask});
  final List99Ask ask;

  @override
  State<_InformAddress> createState() => _InformAddressState();
}

class _InformAddressState extends State<_InformAddress> {
  late final _street = TextEditingController(text: widget.ask.street ?? '');
  // "823 , Vila Antonieta": a lista mostrou só o número
  late final _number = TextEditingController(text: widget.ask.street == null ? RegExp(r'^\s*(\d{1,5})\s*,').firstMatch(widget.ask.seen)?.group(1) ?? '' : '');
  late final _rest = TextEditingController(text: widget.ask.rest ?? '');
  String? _error;

  @override
  void dispose() {
    _street.dispose();
    _number.dispose();
    _rest.dispose();
    super.dispose();
  }

  Future<void> submit() async {
    final text = [_street, _number, _rest].map((c) => c.text.trim()).where((t) => t.isNotEmpty).join(', ');
    final r = await Native.checkAddress(text);
    if (!mounted) return;
    if (r.ok) {
      Navigator.of(context).pop(r.text);
    } else {
      setState(() => _error = 'Use o tipo da rua, o nome e o número (Rua Granito, 337), ou o nome do lugar (escola, academia, shopping).');
    }
  }

  Widget _field(TextEditingController c, String label, {bool number = false, bool focus = false}) => Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: TextField(
          controller: c,
          autofocus: focus,
          keyboardType: number ? TextInputType.number : TextInputType.streetAddress,
          textCapitalization: TextCapitalization.words,
          textInputAction: TextInputAction.done,
          decoration: InputDecoration(labelText: label),
          onChanged: (_) {
            if (_error != null) setState(() => _error = null);
          },
          onSubmitted: (_) => submit(),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final known = widget.ask.street != null;
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, mainAxisSize: MainAxisSize.min, children: [
      const SizedBox(height: 8),
      _field(_street, 'Rua ou nome do lugar', focus: !known),
      _field(_number, 'Número', number: true, focus: known),
      _field(_rest, 'Bairro e cidade'),
      if (_error != null) Text(_error!, style: AppText.caption.copyWith(color: Neon.red)),
    ]);
  }
}
