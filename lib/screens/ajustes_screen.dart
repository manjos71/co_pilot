import 'dart:async';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import '../widgets/grouped_list.dart';
import '../widgets/ui_states.dart';
import 'campaign99_page.dart';
import 'home_screen.dart';
import 'indrive_campaign_page.dart';
import 'uber_mission_page.dart';
import 'goal_sheet.dart';
import 'voice_sheet.dart';
import 'indrive_wallet_sheet.dart';
import 'pause_sheet.dart';
import 'semaforo_hub.dart';
import 'settings_screen.dart';

/// Aba Ajustes: lista agrupada (estilo Ajustes do iOS) com busca no topo, que leva direto a qualquer ajuste
/// ou função do app. Cada linha abre uma subpágina (nível 2) dentro da própria aba: a barra de abas continua
/// visível e o "voltar" do Android volta para a lista.
class AjustesScreen extends StatefulWidget {
  const AjustesScreen(
      {super.key, required this.active, this.onNavigate, this.reselect});

  final bool active;

  /// Troca de aba (atalhos da busca para Semáforo, Corridas, Assistente).
  final ValueChanged<int>? onNavigate;

  /// Dispara quando a aba Ajustes é tocada de novo: volta para a lista.
  final Listenable? reselect;

  @override
  State<AjustesScreen> createState() => _AjustesScreenState();
}

class _AjustesScreenState extends State<AjustesScreen> {
  final _nav = GlobalKey<NavigatorState>();
  late final ValueNotifier<bool> _active = ValueNotifier(widget.active);

  @override
  void initState() {
    super.initState();
    widget.reselect?.addListener(_popToRoot);
  }

  @override
  void didUpdateWidget(covariant AjustesScreen old) {
    super.didUpdateWidget(old);
    _active.value = widget.active;
    if (old.reselect != widget.reselect) {
      old.reselect?.removeListener(_popToRoot);
      widget.reselect?.addListener(_popToRoot);
    }
  }

  @override
  void dispose() {
    widget.reselect?.removeListener(_popToRoot);
    _active.dispose();
    super.dispose();
  }

  void _popToRoot() => _nav.currentState?.popUntil((r) => r.isFirst);

  @override
  Widget build(BuildContext context) {
    return NavigatorPopHandler<Object?>(
      onPopWithResult: (_) => _nav.currentState?.maybePop(),
      child: Navigator(
        key: _nav,
        onGenerateRoute: (settings) => MaterialPageRoute<void>(
          settings: settings,
          builder: (_) => AmbientBackground(
            child: _AjustesRoot(active: _active, onNavigate: widget.onNavigate),
          ),
        ),
      ),
    );
  }
}

/// Uma linha da lista de Ajustes (e resultado da busca).
class AjustesEntry {
  const AjustesEntry({
    required this.group,
    required this.icon,
    required this.color,
    required this.title,
    this.subtitle,
    this.keywords = '',
    this.page,
    this.tab,
    this.segment,
    this.action,
  });

  final String group;
  final IconData icon;
  final Color color;
  final String title;
  final String? subtitle;

  /// Termos extras para a busca (o que tem dentro da subpágina).
  final String keywords;

  /// Subpágina (nível 2) aberta dentro da aba.
  final Widget Function(ValueNotifier<bool> active)? page;

  /// Atalho para outra aba (e segmento dela).
  final int? tab;
  final int? segment;
  final FutureOr<void> Function(BuildContext context)? action;

  /// Cada palavra buscada precisa ser o começo de alguma palavra da linha ("drive" não acha "inDrive").
  bool matches(String q) {
    final words = normalizeSearch(q)
        .split(RegExp(r'\s+'))
        .where((w) => w.isNotEmpty)
        .toList();
    if (words.isEmpty) return true;
    final hay = normalizeSearch('$title $group ${subtitle ?? ''} $keywords')
        .split(RegExp(r'[^a-z0-9]+'));
    return words.every((w) => hay.any((h) => h.startsWith(w)));
  }
}

/// Minúsculas e sem acento: "Notificação" acha "notificacao".
String normalizeSearch(String s) {
  const from = 'áàâãäéèêëíìîïóòôõöúùûüç';
  const to = 'aaaaaeeeeiiiiooooouuuuc';
  final b = StringBuffer();
  for (final ch in s.toLowerCase().split('')) {
    final i = from.indexOf(ch);
    b.write(i >= 0 ? to[i] : ch);
  }
  return b.toString();
}

const _modeNames = {
  'solo': 'Só este aparelho',
  'phone_to_tablet': 'Celular → Tablet',
  'tablet_to_phone': 'Tablet → Celular',
  'both_multimedia': 'Tablet + Celular + multimídia',
};

/// Todas as linhas de Ajustes, com o valor atual de cada uma ([s]) no subtítulo.
List<AjustesEntry> ajustesEntries(AppSettings s, {required bool tablet}) {
  String onOff(bool v) => v ? 'Ligado' : 'Desligado';
  final notifHere = tablet ? s.mapNotifTablet : s.mapNotifPhone;
  Widget settingsPage(SettingsSection section, ValueNotifier<bool> a) =>
      ValueListenableBuilder<bool>(
        valueListenable: a,
        builder: (_, on, __) => SettingsScreen(section: section, active: on),
      );
  Widget homePage(HomeView view, ValueNotifier<bool> a) =>
      ValueListenableBuilder<bool>(
        valueListenable: a,
        builder: (_, on, __) => HomeScreen(view: view, active: on),
      );
  return [
    // ── Aparelho e conexão
    AjustesEntry(
      group: 'Aparelho e conexão',
      icon: Icons.devices_rounded,
      color: Neon.cyan,
      title: 'Modo de trabalho e GPS',
      subtitle: _modeNames[s.workMode] ?? s.workMode,
      keywords:
          'celular tablet pareado multimidia android auto waze google maps street view rota conexao '
          'wi-fi wifi bluetooth janela do gps tela dividida sincronizar sincronizacao',
      page: (a) => settingsPage(SettingsSection.aparelhos, a),
    ),
    AjustesEntry(
      group: 'Aparelho e conexão',
      icon: Icons.notifications_active_rounded,
      color: Neon.amber,
      title: 'Notificações com mapa',
      subtitle: '${onOff(notifHere)} neste aparelho',
      keywords: 'notificacao mapa embarque destino corridas do passageiro nota',
      page: (a) => settingsPage(SettingsSection.notificacoes, a),
    ),
    // ── Corridas
    AjustesEntry(
      group: 'Corridas',
      icon: Icons.local_gas_station_rounded,
      color: Neon.lime,
      title: 'Custos do veículo',
      subtitle: 'Custo por km na tarja, no histórico e no Assistente',
      keywords:
          'combustivel gasolina etanol consumo manutencao aluguel seguro custo lucro',
      page: (a) => settingsPage(SettingsSection.veiculo, a),
    ),
    AjustesEntry(
      group: 'Corridas',
      icon: Icons.account_balance_wallet_rounded,
      color: Neon.lime,
      title: 'Carteira do inDrive',
      subtitle: 'Saldo, recargas e aviso de saldo negativo na tarja',
      keywords: 'indrive saldo carteira recarga credito taxa servico negativo',
      action: (ctx) => showInDriveWalletSheet(ctx),
    ),
    AjustesEntry(
      group: 'Corridas',
      icon: Icons.stairs_rounded,
      color: Neon.amber,
      title: 'Campanha da 99',
      subtitle: 'Multiplica ou Completa: fases, bônus ou valor garantido e finalização (liga só no dia)',
      keywords: 'multiplica completa campanha fase faixa garantido bonus incentivo finalizacao tf 99',
      page: (a) => const Campaign99Page(),
    ),
    AjustesEntry(
      group: 'Corridas',
      icon: Icons.emoji_events_rounded,
      color: Neon.amber,
      title: 'Campanha do inDrive',
      subtitle: 'Bônus por número de corridas num período, na carteira no dia seguinte',
      keywords: 'indrive campanha bonus periodo meta corridas carteira',
      page: (a) => const InDriveCampaignPage(),
    ),
    AjustesEntry(
      group: 'Corridas',
      icon: Icons.record_voice_over_rounded,
      color: Neon.cyan,
      title: 'Avisos por voz',
      subtitle: '${onOff(s.voiceAlerts)}: oferta com parada, lembrete do endereço e corrida em área de risco',
      keywords: 'voz falar tts audio aviso parada paradas lembrete endereco som carro risco area roxo',
      action: (ctx) => showVoiceSheet(ctx),
    ),
    AjustesEntry(
      group: 'Corridas',
      icon: Icons.flag_circle_rounded,
      color: Neon.cyan,
      title: 'Meta do turno',
      subtitle: s.goalAmount > 0 && s.goalEnd > DateTime.now().millisecondsSinceEpoch
          ? 'R\$ ${s.goalAmount.round()} até ${goalTime(DateTime.fromMillisecondsSinceEpoch(s.goalEnd), DateTime.now())}'
          : 'Quanto quer ganhar e até quando; o Início mostra se chega no ritmo atual',
      keywords: 'meta objetivo alvo ganho turno prazo ritmo valor hora r\$/h quando chego',
      action: (ctx) => showGoalSheet(ctx),
    ),
    AjustesEntry(
      group: 'Corridas',
      icon: Icons.navigation_rounded,
      color: Neon.okGreen,
      title: 'Hora de chegada do Waze',
      subtitle: 'Corrida em andamento no Início: adiantado sobe o R\$/h, atrasado desce. Libere o acesso a notificações',
      keywords: 'waze google maps chegada eta notificacao notificações navegacao gps corrida andamento atrasado adiantado '
          'valor hora r\$/h tempo previsto',
      action: (ctx) => Native.openNavEtaAccess(),
    ),
    AjustesEntry(
      group: 'Corridas',
      icon: Icons.flag_rounded,
      color: Neon.amber,
      title: 'Missão da Uber',
      subtitle: 'Bônus por número de viagens, com fases ("faça mais 4 viagens")',
      keywords: 'uber missao missão campanha bonus viagens fase meta progresso',
      page: (a) => const UberMissionPage(),
    ),
    AjustesEntry(
      group: 'Corridas',
      icon: Icons.people_alt_rounded,
      color: Neon.purple,
      title: 'Nº de corridas do passageiro',
      subtitle: '${onOff(s.showPassengerTrips)} no histórico',
      keywords: 'passageiro corridas nota historico',
      page: (a) => settingsPage(SettingsSection.historico, a),
    ),
    // ── Captura e segurança
    AjustesEntry(
      group: 'Captura e segurança',
      icon: Icons.photo_library_rounded,
      color: Neon.lime,
      title: 'Prints e vídeo do interior',
      subtitle: [
        'Prints: ${s.saveScreenshots ? 'ligado' : 'desligado'}',
        if (s.securityCamera) 'câmera gravando',
      ].join(' • '),
      keywords:
          'print captura foto pasta armazenamento galeria camera frontal video gravar seguranca cabine',
      page: (a) => homePage(HomeView.captura, a),
    ),
    // ── Dados
    AjustesEntry(
      group: 'Dados',
      icon: Icons.cloud_sync_rounded,
      color: Neon.purple,
      title: 'Backup e restauração',
      subtitle: 'Google Drive, arquivo e mapas para compartilhar',
      keywords:
          'backup restaurar drive google conta salvar arquivo compartilhar mapas outro motorista',
      page: (a) => homePage(HomeView.backup, a),
    ),
    // ── Aparência
    AjustesEntry(
      group: 'Aparência',
      icon: Icons.palette_rounded,
      color: Neon.magenta,
      title: 'Tema',
      subtitle: Neon.theme.label,
      keywords:
          'tema escuro claro neon cappuccino areia nobre bege sistema cores modo noturno',
      page: (a) => settingsPage(SettingsSection.aparencia, a),
    ),
    // ── Atalhos (só aparecem na busca): levam a outra aba
    const AjustesEntry(
      group: 'Semáforo',
      icon: Icons.traffic_rounded,
      color: Color(0xFF30D158),
      title: 'Parâmetros do semáforo',
      keywords:
          'km hora nota preco limite verde amarelo vermelho bom ruim atencao uber 99 indrive taxa embarque longo',
      tab: 2,
      segment: 0,
    ),
    const AjustesEntry(
      group: 'Semáforo',
      icon: Icons.format_color_fill_rounded,
      color: Color(0xFF30D158),
      title: 'Cores, fonte e formato da tarja',
      keywords:
          'tarja cor fonte tamanho formato aparencia popup sem corridas marcadores',
      tab: 2,
      segment: 0,
    ),
    const AjustesEntry(
      group: 'Semáforo',
      icon: Icons.map_rounded,
      color: Color(0xFFBF5AF2),
      title: 'Áreas de risco e mapas',
      keywords:
          'mapa contorno area de risco bairro rua logradouro bloquear ia tarja roxa',
      tab: 2,
      segment: 1,
    ),
    const AjustesEntry(
      group: 'Corridas',
      icon: Icons.receipt_long_rounded,
      color: Color(0xFF0A84FF),
      title: 'Histórico de corridas',
      keywords:
          'historico corridas filtros aceitas concluidas canceladas lancar manual bonus importar',
      tab: 1,
    ),
    const AjustesEntry(
      group: 'Assistente',
      icon: Icons.auto_awesome_rounded,
      color: Color(0xFFBF5AF2),
      title: 'Assistente e relatório do turno',
      keywords:
          'ia gemini chave api relatorio ganhos turno faturamento perguntar',
      tab: 3,
    ),
    AjustesEntry(
      group: 'Assistente',
      icon: Icons.coffee_rounded,
      color: Neon.amber,
      title: 'Pausa no relatório',
      subtitle: '${s.pauseMinutes} min ou mais sem corrida',
      keywords: 'pausa intervalo descanso parada almoco relatorio r\$/h hora trabalhada aproveitamento ocioso',
      action: (ctx) => showPauseSheet(ctx),
    ),
    // ── Sobre
    AjustesEntry(
      group: 'Sobre',
      icon: Icons.new_releases_rounded,
      color: Neon.cyan,
      title: 'O Que Há de Novo',
      keywords: 'novidades versao atualizacao',
      action: showWhatsNewDialog,
    ),
  ];
}

class _AjustesRoot extends StatefulWidget {
  const _AjustesRoot({required this.active, this.onNavigate});
  final ValueNotifier<bool> active;
  final ValueChanged<int>? onNavigate;

  @override
  State<_AjustesRoot> createState() => _AjustesRootState();
}

class _AjustesRootState extends State<_AjustesRoot> {
  AppSettings? _s;
  Object? _error;
  String _version = '';
  final _search = TextEditingController();
  String _q = '';

  @override
  void initState() {
    super.initState();
    _load();
    widget.active.addListener(_onActive);
  }

  @override
  void dispose() {
    widget.active.removeListener(_onActive);
    _search.dispose();
    super.dispose();
  }

  void _onActive() {
    if (widget.active.value) _load();
  }

  Future<void> _load() async {
    try {
      final s = await Native.getSettings();
      final ver = await Native.getAppVersion();
      if (!mounted) return;
      setState(() {
        _s = s;
        _error = null;
        _version = (ver['versionDisplay'] ?? '') as String;
      });
    } catch (e) {
      if (mounted && _s == null) setState(() => _error = e);
    }
  }

  Future<void> _open(AjustesEntry e) async {
    FocusScope.of(context).unfocus();
    if (e.action != null) {
      await e.action!(context);
      if (mounted) _load(); // o subtítulo da linha mostra o valor novo
      return;
    }
    if (e.tab != null) {
      if (e.segment != null) semaforoSegment.value = e.segment!;
      widget.onNavigate?.call(e.tab!);
      return;
    }
    if (e.page == null) return;
    await Navigator.of(context).push(MaterialPageRoute<void>(
      builder: (_) => AmbientBackground(
        child: AjustesSubpage(
            group: e.group, title: e.title, child: e.page!(widget.active)),
      ),
    ));
    _load(); // o subtítulo da linha mostra o valor novo
  }

  @override
  Widget build(BuildContext context) {
    final tablet = MediaQuery.of(context).size.shortestSide >= 600;
    return Material(
      type: MaterialType.transparency,
      child: StateView(
        loading: _s == null,
        error: _error,
        onRetry: () {
          setState(() => _error = null);
          _load();
        },
        isEmpty: false,
        empty: const SizedBox.shrink(),
        child: _s == null
            ? const SizedBox.shrink()
            : _list(ajustesEntries(_s!, tablet: tablet)),
      ),
    );
  }

  Widget _list(List<AjustesEntry> all) {
    final searching = _q.trim().isNotEmpty;
    final shown = searching
        ? all.where((e) => e.matches(_q)).toList()
        : all.where((e) => e.tab == null).toList();
    final groups = <String, List<AjustesEntry>>{};
    for (final e in shown) {
      groups.putIfAbsent(e.group, () => []).add(e);
    }
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      children: [
        LargeTitle('Ajustes',
            subtitle: _version.isEmpty ? null : 'Amigão $_version'),
        const SizedBox(height: 14),
        TextField(
          controller: _search,
          onChanged: (v) => setState(() => _q = v),
          textInputAction: TextInputAction.search,
          decoration: InputDecoration(
            hintText: 'Buscar ajuste ou função',
            prefixIcon: const Icon(Icons.search_rounded),
            suffixIcon: _q.isEmpty
                ? null
                : IconButton(
                    tooltip: 'Limpar busca',
                    icon: const Icon(Icons.close_rounded),
                    onPressed: () => setState(() {
                      _search.clear();
                      _q = '';
                    }),
                  ),
          ),
        ),
        const SizedBox(height: 18),
        if (shown.isEmpty)
          const EmptyState(
            compact: true,
            icon: Icons.search_off_rounded,
            title: 'Nada encontrado',
            message: 'Tente outra palavra, como "tema", "backup" ou "waze".',
          )
        else
          for (final g in groups.entries) ...[
            GroupedCard(
              label: g.key,
              children: [
                for (final e in g.value)
                  AjustesRow(entry: e, onTap: () => _open(e))
              ],
            ),
            const SizedBox(height: 22),
          ],
      ],
    );
  }
}

class AjustesRow extends StatelessWidget {
  const AjustesRow({super.key, required this.entry, required this.onTap});
  final AjustesEntry entry;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => ListRow(
        icon: entry.icon,
        color: entry.color,
        title: entry.title,
        subtitle: entry.subtitle,
        onTap: onTap,
        trailingIcon: entry.tab != null
            ? Icons.north_east_rounded
            : Icons.chevron_right_rounded,
      );
}

/// Subpágina de Ajustes (nível 2): voltar com alvo de 44 px, título grande e o conteúdo rolável.
class AjustesSubpage extends StatelessWidget {
  const AjustesSubpage(
      {super.key,
      required this.group,
      required this.title,
      this.backLabel = 'Ajustes',
      required this.child});
  final String group;
  final String title;
  final String backLabel;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Material(
      type: MaterialType.transparency,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(8, 8, 16, 28),
        keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
        children: [
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              onPressed: () => Navigator.of(context).maybePop(),
              style: TextButton.styleFrom(minimumSize: const Size(44, 44)),
              icon: const Icon(Icons.chevron_left_rounded, size: 26),
              label: Text(backLabel),
            ),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(8, 4, 0, 16),
            child: LargeTitle(title, subtitle: group),
          ),
          Padding(padding: const EdgeInsets.only(left: 8), child: child),
        ],
      ),
    );
  }
}
