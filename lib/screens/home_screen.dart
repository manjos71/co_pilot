import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import 'campaign99_page.dart';
import 'indrive_campaign_page.dart';
import 'uber_mission_page.dart';
import 'goal_sheet.dart';
import '../services/earnings_goal.dart';
import 'fuel_log_sheet.dart';
import 'indrive_wallet_sheet.dart';
import '../widgets/app_sheet.dart';
import '../widgets/semaforo_tarja.dart';
import '../widgets/ui_states.dart';
import '../widgets/bento.dart';
import '../services/day_report.dart';
import '../services/live_ride.dart';
import '../widgets/live_ride_card.dart';
import '../services/vehicle_cost.dart';

/// Nome do passageiro no card do Histórico: sem espaços sobrando e curto (até 18 letras, com "…").
String? passengerShort(String? name) {
  final n = name?.trim().replaceAll(RegExp(r'\s+'), ' ');
  if (n == null || n.isEmpty || n == 'null') return null;
  return n.length > 18 ? '${n.substring(0, 17)}…' : n;
}

/// Partes da antiga aba Configurações: o painel do Início e as subpáginas Captura e Backup da aba Ajustes.
enum HomeView { inicio, captura, backup }

/// Abre "O Que Há de Novo" de qualquer tela (Início e Ajustes → Sobre).
void showWhatsNewDialog(BuildContext context) => _HomeScreenState._whatsNew(context);

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, required this.active, this.view = HomeView.inicio, this.onNavigate});

  final bool active;
  final HomeView view;

  /// Troca de aba a partir de um cartão do Início (índice da barra de abas).
  final ValueChanged<int>? onNavigate;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  bool _accessibilityOn = false;
  AppSettings _settings = const AppSettings();
  List<OfferRecord> _history = const [];
  List<OfferRecord> _allHistory = const []; // inclusive bônus e cards abaixo de R\$ 4 (relatório do dia)
  bool _loaded = false;
  String _versionDisplay = '';
  Timer? _timer;
  String? _googleEmail; // conta Google conectada (backup no Drive)
  String? _driveBusy; // ação do Drive em andamento
  Map<String, dynamic> _camera = const {}; // câmera de segurança: {running, since, file, error, folder}
  InDriveWalletStatus? _wallet; // carteira do inDrive (saldo pré-pago)
  FuelLogStatus? _fuel; // abastecimentos (km/l real)
  static const _galleryPrintEnabled = false; // cartão "Analisar print" (print da galeria) no Início
  Campaign99Status? _campaign; // campanha da 99 (só no dia dela)
  InDriveCampaignStatus? _idCampaign; // campanha do inDrive (só no período)
  UberMissionsStatus? _uberMission; // missões da Uber (a linha só aparece com uma em andamento)
  bool _cameraBusy = false;

  /// Corrida em andamento: cobre o card "Hoje" sozinha do aceite ao fim; o toque longo alterna os dois.
  LiveRide? _live;
  NavEtaInfo? _navEta; // hora de chegada do Waze (deste aparelho ou do outro)
  bool _navAccess = true; // "Acesso a notificações" liberado
  bool _showToday = false; // o motorista pediu o "Hoje" durante esta corrida
  bool _liveHintSeen = false; // a dica do toque longo some depois do primeiro uso

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _refresh();
    Native.googleEmail().then((e) {
      if (mounted) setState(() => _googleEmail = e);
    });
    _timer = Timer.periodic(const Duration(seconds: 2), (_) {
      if (widget.active) _refresh();
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _refresh();
  }

  Future<void> _refresh() async {
    try {
      final results = await Future.wait([
        Native.isAccessibilityEnabled(),
        Native.getSettings(),
        widget.view == HomeView.inicio ? Native.getHistory() : Future.value(const <OfferRecord>[]),
        Native.getAppVersion(),
        Native.securityCameraStatus(),
        widget.view == HomeView.inicio ? Native.inDriveWallet() : Future.value(null),
        widget.view == HomeView.inicio ? Native.campaign99() : Future.value(null),
        widget.view == HomeView.inicio ? Native.inDriveCampaign() : Future.value(null),
        widget.view == HomeView.inicio ? Native.fuelLog() : Future.value(null),
        widget.view == HomeView.inicio ? Native.uberMissions() : Future.value(null),
        widget.view == HomeView.inicio ? Native.navEta() : Future.value(null),
        widget.view == HomeView.inicio ? Native.navEtaAccess() : Future.value(true),
      ]);
      if (!mounted) return;
      final verInfo = results[3] as Map<String, dynamic>;
      setState(() {
        _loaded = true;
        _camera = results[4] as Map<String, dynamic>;
        _wallet = results[5] as InDriveWalletStatus?;
        _campaign = results[6] as Campaign99Status?;
        _idCampaign = results[7] as InDriveCampaignStatus?;
        _fuel = results[8] as FuelLogStatus?;
        _uberMission = results[9] as UberMissionsStatus?;
        _accessibilityOn = results[0] as bool;
        _settings = results[1] as AppSettings;
        DayReport.pauseMinutes = _settings.pauseMinutes;
        _allHistory = results[2] as List<OfferRecord>;
        _history = _allHistory.where((o) => o.price >= 4.0).toList();
        _navEta = results[10] as NavEtaInfo?;
        _navAccess = results[11] as bool;
        if (widget.view == HomeView.inicio) {
          final live = LiveRide.from(_allHistory, now: DateTime.now(), nav: _navEta);
          // Corrida nova (ou a encadeada que começou): cobre o "Hoje" de novo
          if (live?.ride.time != _live?.ride.time) _showToday = false;
          _live = live;
        }
        _versionDisplay = (verInfo['versionDisplay'] ?? '') as String;
      });
    } catch (_) {
      // Canal nativo indisponível fora do Android
    }
  }

  Future<void> _setOverlay(bool on) async {
    final next = _settings.copyWith(overlayEnabled: on);
    setState(() => _settings = next);
    await Native.saveSettings(next);
  }

  Future<void> _setSaveScreenshots(bool on) async {
    final next = _settings.copyWith(saveScreenshots: on);
    setState(() => _settings = next);
    await Native.saveSettings(next);
  }

  /// Câmera de segurança: ligar pede câmera/microfone (1ª vez) e começa a gravar em segundo plano.
  Future<void> _setSecurityCamera(bool on) async {
    if (_cameraBusy) return;
    setState(() => _cameraBusy = true);
    try {
      if (on) {
        final r = await Native.securityCameraStart();
        final ok = r['ok'] == true;
        final next = _settings.copyWith(securityCamera: ok);
        if (mounted) setState(() => _settings = next);
        await Native.saveSettings(next);
        _snack((r['message'] ?? (ok ? 'Gravando o interior.' : 'Não foi possível ligar a câmera.')) as String, ok);
      } else {
        await Native.securityCameraStop();
        final next = _settings.copyWith(securityCamera: false);
        if (mounted) setState(() => _settings = next);
        await Native.saveSettings(next);
        _snack('Gravação do interior desligada.', true);
      }
      final st = await Native.securityCameraStatus();
      if (mounted) setState(() => _camera = st);
    } catch (e) {
      _snack('Câmera: $e', false);
    } finally {
      if (mounted) setState(() => _cameraBusy = false);
    }
  }

  /// Linha de estado da câmera embaixo do interruptor.
  Widget _cameraStatusLine() {
    final running = _camera['running'] == true;
    final error = _camera['error'] as String?;
    final since = (_camera['since'] as num?)?.toInt() ?? 0;
    final folder = (_camera['folder'] as String?) ?? 'Movies/amigão/CameraSeguranca';
    String text;
    Color color;
    if (running) {
      final t = DateTime.fromMillisecondsSinceEpoch(since);
      text = '● Gravando desde ${t.hour.toString().padLeft(2, '0')}:${t.minute.toString().padLeft(2, '0')}'
          ' — trechos de 10 min em $folder (os mais antigos são apagados quando passa de 8 GB)';
      color = const Color(0xFF38BDF8);
    } else if (error != null && error.isNotEmpty) {
      text = 'Parada: $error';
      color = Neon.red;
    } else {
      text = 'Parada — abra o app para voltar a gravar.';
      color = Neon.amber;
    }
    return Padding(
      padding: const EdgeInsets.only(left: 38, top: 6),
      child: Text(text, style: TextStyle(color: color, fontSize: 11.5, fontWeight: FontWeight.w600)),
    );
  }

  // ---------------------------------------------------------------- conta Google / Drive
  void _snack(String msg, bool ok) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      content: Text(msg),
      backgroundColor: ok ? const Color(0xFF15803D) : Neon.red,
      duration: const Duration(seconds: 5),
    ));
  }

  Future<void> _googleConnect() async {
    if (_googleEmail != null) {
      await Native.googleSignOut();
      if (mounted) setState(() => _googleEmail = null);
      return;
    }
    final r = await Native.googleSignIn();
    if (r['success'] == true) {
      setState(() => _googleEmail = r['email'] as String?);
      _snack('✓ Conta Google conectada: ${r['email']}', true);
    } else if (r['message'] != null && r['message'] != 'Login cancelado.') {
      _snack(r['message'].toString(), false);
    }
  }

  Future<void> _driveAction(String kind, {required bool restore}) async {
    if (_googleEmail == null) {
      await _googleConnect();
      if (_googleEmail == null) return;
    }
    if (restore) {
      final ok = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          backgroundColor: Neon.surface,
          title: Text(
              kind == 'historico' ? 'Restaurar histórico da conta Google?' : 'Restaurar backup geral da conta Google?'),
          content: Text(kind == 'historico'
              ? 'As corridas do backup são SOMADAS ao histórico deste aparelho. Nada é apagado.'
              : 'Semáforo, mapas, custos, IA e prompts do backup substituem os atuais (menos os ajustes próprios deste aparelho). O histórico não muda.'),
          actions: [
            TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancelar')),
            FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Restaurar')),
          ],
        ),
      );
      if (ok != true) return;
    }
    setState(() => _driveBusy = '$kind${restore ? '-r' : ''}');
    final r = restore ? await Native.driveRestore(kind) : await Native.driveBackup(kind);
    if (!mounted) return;
    setState(() => _driveBusy = null);
    if (restore && r['success'] == true) {
      await _refresh();
      _snack(
          kind == 'historico'
              ? '✓ Histórico restaurado: ${r['historyCount'] ?? 0} corrida(s) nova(s) somadas.'
              : '✓ Backup geral restaurado (${r['mapsCount'] ?? 0} mapa(s), ${r['promptsCount'] ?? 0} prompt(s) novo(s)).',
          true);
    } else {
      _snack(r['message']?.toString() ?? (r['success'] == true ? '✓ Feito.' : 'Falhou.'), r['success'] == true);
    }
  }

  Widget _driveButton(String label, IconData icon, String kind, {required bool restore}) {
    final busy = _driveBusy == '$kind${restore ? '-r' : ''}';
    return OutlinedButton.icon(
      onPressed: _driveBusy != null ? null : () => _driveAction(kind, restore: restore),
      icon: busy
          ? SizedBox(width: 15, height: 15, child: CircularProgressIndicator(strokeWidth: 2, color: Neon.cyan))
          : Icon(icon, size: 17, color: Neon.cyan),
      label: Text(label, style: TextStyle(color: Neon.cyan, fontWeight: FontWeight.bold, fontSize: 11.5)),
      style: OutlinedButton.styleFrom(
        side: BorderSide(color: Neon.cyan),
        padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 8),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
      ),
    );
  }

  Future<void> _exportBackup() async {
    try {
      final res = await Native.exportBackup(kind: 'geral');
      if (!mounted) return;
      if (res['success'] == true) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text(
                '✓ Backup geral (sem histórico) gerado. Escolha "Salvar no Drive" para guardar na sua conta Google.'),
            backgroundColor: Color(0xFF15803D),
            duration: Duration(seconds: 4),
          ),
        );
      } else {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(res['message']?.toString() ?? 'Erro ao exportar backup.'),
            backgroundColor: Neon.amber,
          ),
        );
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text('Erro ao exportar backup: $e'),
            backgroundColor: const Color(0xFFEF4444),
          ),
        );
      }
    }
  }

  /// Mapas num arquivo para compartilhar (WhatsApp, e-mail, Drive): quem recebe usa "RESTAURAR MAPAS".
  Future<void> _shareMaps() async {
    final res = await Native.exportBackup(kind: 'mapas');
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      content: Text(res['success'] == true
          ? '✓ Arquivo dos mapas gerado. Escolha onde enviar; quem receber toca em "RESTAURAR MAPAS" no Amigão.'
          : (res['message']?.toString() ?? 'Erro ao gerar o arquivo dos mapas.')),
      backgroundColor: res['success'] == true ? const Color(0xFF15803D) : Neon.red,
      duration: const Duration(seconds: 5),
    ));
  }

  Future<void> _restoreBackup() async {
    try {
      final pickRes = await Native.pickBackupFile();
      if (!mounted) return;
      if (pickRes['success'] != true || pickRes['content'] == null) {
        if (pickRes['message'] != null && pickRes['message'] != 'Nenhum arquivo selecionado.') {
          ScaffoldMessenger.of(context).showSnackBar(
            SnackBar(
              content: Text(pickRes['message'].toString()),
              backgroundColor: Neon.amber,
            ),
          );
        }
        return;
      }

      final content = pickRes['content'].toString();
      Map<String, dynamic> parsed;
      try {
        parsed = jsonDecode(content) as Map<String, dynamic>;
      } catch (_) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text('O arquivo selecionado não é um JSON de backup válido do Amigão.'),
            backgroundColor: Color(0xFFEF4444),
          ),
        );
        return;
      }

      final historyList = (parsed['history'] as List<dynamic>?) ?? [];
      final promptsList = (parsed['saved_prompts'] as List<dynamic>?) ?? [];
      int mapsCount = 0;
      // Arquivo só de mapas (compartilhado por outro motorista): soma aos mapas daqui, nada mais muda
      final mapsOnly = parsed['maps'] is List && parsed['settings'] == null && parsed['history'] == null;
      if (mapsOnly) mapsCount = (parsed['maps'] as List).length;
      if (parsed['settings'] is Map) {
        final st = parsed['settings'] as Map<dynamic, dynamic>;
        if (st['zoneMapsJson'] is String) {
          try {
            mapsCount = (jsonDecode(st['zoneMapsJson'] as String) as List<dynamic>).length;
          } catch (_) {}
        }
      }

      final timeMillis = parsed['timestamp'] as num?;
      String dateStr = 'Data desconhecida';
      if (timeMillis != null) {
        final dt = DateTime.fromMillisecondsSinceEpoch(timeMillis.toInt());
        dateStr =
            '${dt.day.toString().padLeft(2, '0')}/${dt.month.toString().padLeft(2, '0')}/${dt.year} ${dt.hour.toString().padLeft(2, '0')}:${dt.minute.toString().padLeft(2, '0')}';
      }

      final confirm = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          backgroundColor: Neon.surfaceHi,
          title: Row(
            children: [
              Icon(Icons.cloud_download, color: Neon.purple, size: 24),
              SizedBox(width: 10),
              Text('Restaurar Backup', style: TextStyle(color: Neon.white, fontWeight: FontWeight.bold, fontSize: 18)),
            ],
          ),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                mapsOnly
                    ? 'Deseja adicionar os mapas deste arquivo?'
                    : 'Deseja restaurar as configurações e dados deste backup?',
                style: TextStyle(color: Neon.white70, fontSize: 13.5),
              ),
              const SizedBox(height: 14),
              Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: Neon.surface,
                  borderRadius: BorderRadius.circular(8),
                  border: Border.all(color: Neon.white12),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('• Data do Backup: $dateStr',
                        style: TextStyle(color: Neon.white, fontSize: 12.5, fontWeight: FontWeight.w600)),
                    const SizedBox(height: 4),
                    Text('• Mapas e Zonas Cadastradas: $mapsCount', style: TextStyle(color: Neon.cyan, fontSize: 12)),
                    if (!mapsOnly) ...[
                      const SizedBox(height: 4),
                      Text('• Corridas no Histórico: ${historyList.length}',
                          style: TextStyle(color: Neon.lime, fontSize: 12)),
                      const SizedBox(height: 4),
                      Text('• Prompts da IA Salvos: ${promptsList.length}',
                          style: TextStyle(color: Neon.purple, fontSize: 12)),
                    ],
                  ],
                ),
              ),
              const SizedBox(height: 12),
              Text(
                mapsOnly
                    ? 'Os mapas do arquivo são SOMADOS aos seus: nenhum mapa seu é apagado, e o semáforo, os custos e o histórico não mudam. Um mapa que você já tinha recebido fica com o contorno do arquivo (a não ser que você tenha redesenhado o seu depois) e ganha as ruas novas; as ruas que você acrescentou continuam.'
                    : 'O histórico do backup é SOMADO ao atual (nada é apagado). As configurações do backup substituem as atuais, menos os ajustes próprios deste aparelho.',
                style: TextStyle(color: Neon.amber, fontSize: 11.5),
              ),
            ],
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(ctx, false),
              child: Text('CANCELAR', style: TextStyle(color: Neon.textDim)),
            ),
            ElevatedButton(
              onPressed: () => Navigator.pop(ctx, true),
              style: ElevatedButton.styleFrom(backgroundColor: Neon.purple),
              child: Text('RESTAURAR AGORA', style: TextStyle(color: Neon.white, fontWeight: FontWeight.bold)),
            ),
          ],
        ),
      );

      if (confirm != true) return;

      final res = await Native.restoreBackup(content);
      await _refresh();
      if (!mounted) return;

      if (res['success'] == true) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(mapsOnly
                ? '✓ ${res['message'] ?? 'Mapas restaurados.'}'
                : '✓ Backup restaurado com sucesso! Configurações, mapas e histórico atualizados.'),
            backgroundColor: Color(0xFF15803D),
            duration: Duration(seconds: 4),
          ),
        );
      } else {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(res['message']?.toString() ?? 'Erro ao restaurar backup.'),
            backgroundColor: Neon.red,
          ),
        );
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text('Erro na restauração: $e'),
            backgroundColor: const Color(0xFFEF4444),
          ),
        );
      }
    }
  }

  Future<void> _toggleAcceptedHome(OfferRecord offer) async {
    final newStatus = await Native.toggleAccepted(offer.time);
    await _refresh();
    if (!mounted) return;
    ScaffoldMessenger.of(context).clearSnackBars();
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        duration: const Duration(seconds: 2),
        backgroundColor: newStatus ? const Color(0xFF15803D) : const Color(0xFF374151),
        content: Row(
          children: [
            Icon(newStatus ? Icons.check_circle_rounded : Icons.info_outline, color: Neon.white, size: 20),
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

  /// Linha da carteira do inDrive: aparece sempre que "Exibir carteira inDrive" está ligado (Ajustes).
  bool get _showWallet => _wallet != null && _settings.showInDriveWallet;

  Widget _walletLine(InDriveWalletStatus w) {
    // A taxa da corrida aceita já sai do saldo no aceite (a gaveta explica)
    final v = w.balance;
    return Pressable(
      onTap: () async {
        await showInDriveWalletSheet(context);
        _refresh();
      },
      child: Container(
        constraints: const BoxConstraints(minHeight: 52),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        decoration: Glass.card(radius: Radii.md),
        child: Row(
          children: [
            ClipRSuperellipse(
              borderRadius: BorderRadius.circular(6),
              child: Image.asset('assets/images/logo_indrive.png', width: 22, height: 22),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(w.configured ? 'Carteira inDrive' : 'Carteira inDrive · informar saldo',
                      maxLines: 1, overflow: TextOverflow.ellipsis, style: AppText.body.copyWith(color: Neon.textDim)),
                  // Bônus separado da carteira: paga as próximas taxas
                  if (w.configured && w.bonus > 0.005)
                    Text('Bônus ${walletBrl(w.bonus)}',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: AppText.caption.copyWith(color: Neon.lime, fontWeight: FontWeight.w600)),
                ],
              ),
            ),
            const SizedBox(width: 8),
            if (w.configured)
              Text(
                walletBrl(v),
                style: AppText.headline.copyWith(
                  color: v < 0 ? Neon.red : Neon.text,
                  fontFeatures: const [FontFeature.tabularFigures()],
                ),
              ),
            const SizedBox(width: 2),
            Icon(w.configured ? Icons.chevron_right_rounded : Icons.add_rounded, size: 20, color: Neon.textDim),
          ],
        ),
      ),
    );
  }

  /// Linha do consumo: média da energia em uso agora (km/l, km/m³ ou km/kWh); toque abre a gaveta para registrar.
  Widget _fuelLine(FuelLogStatus f) {
    final cfg = VehicleCostConfig.fromJson(_settings.costConfigJson);
    final k = cfg.fuelInUse;
    final avg = f.averageOf(k.id);
    final multi = cfg.availableFuels.length > 1;
    // Quanto custa cada km com essa média e se subiu (seta vermelha) ou caiu (verde) desde antes do último abastecimento
    final cost = fuelCostTrend(f.entriesOf(k.id));
    return Pressable(
      onTap: () async {
        final r = await showFuelLogSheet(context, cfg: cfg, onFuelInUse: (nk) async {
          // Troca da energia em uso feita na gaveta: grava nas configurações (custo por km e média do Início)
          final c = VehicleCostConfig.fromJson(_settings.costConfigJson)..fuelInUse = nk;
          final next = _settings.copyWith(costConfigJson: c.toJson());
          if (mounted) setState(() => _settings = next);
          await Native.saveSettings(next);
        });
        if (r != null && mounted) setState(() => _fuel = r);
      },
      child: Container(
        constraints: const BoxConstraints(minHeight: 52),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        decoration: Glass.card(radius: Radii.md),
        child: Row(
          children: [
            Icon(k.electric ? Icons.ev_station_rounded : Icons.local_gas_station_rounded, size: 22, color: Neon.cyan),
            const SizedBox(width: 10),
            Expanded(
              child: Text(
                avg == null
                    ? (k.electric ? 'Registrar recarga' : 'Registrar abastecimento')
                    : (multi ? k.label : 'Consumo médio'),
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: AppText.body.copyWith(color: Neon.textDim),
              ),
            ),
            if (avg != null) ...[
              const SizedBox(width: 8),
              Column(
                crossAxisAlignment: CrossAxisAlignment.end,
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(
                    '${kmlText(avg)} ${k.perUnit}',
                    style: AppText.headline.copyWith(fontFeatures: const [FontFeature.tabularFigures()]),
                  ),
                  if (cost != null)
                    Row(mainAxisSize: MainAxisSize.min, children: [
                      Text(
                        '(${walletBrl(cost.perKm)}/km)',
                        style: AppText.caption
                            .copyWith(color: Neon.textDim, fontFeatures: const [FontFeature.tabularFigures()]),
                      ),
                      if (cost.trend != 0)
                        Semantics(
                          label: cost.trend > 0 ? 'custo por km subiu' : 'custo por km caiu',
                          child: Icon(cost.trend > 0 ? Icons.arrow_upward_rounded : Icons.arrow_downward_rounded,
                              size: 16, color: cost.trend > 0 ? Neon.red : Neon.okGreen),
                        ),
                    ]),
                ],
              ),
            ],
            const SizedBox(width: 2),
            Icon(avg == null ? Icons.add_rounded : Icons.chevron_right_rounded, size: 20, color: Neon.textDim),
          ],
        ),
      ),
    );
  }

  /// Campanha da 99 de hoje: fase, corridas, bônus e finalização numa linha, com a barra das fases embaixo.
  Widget _campaignLine(Campaign99Status s) {
    final c = s.config!;
    final tfBad = !s.eligible;
    return Pressable(
      onTap: () async {
        await openCampaign99Page(context, back: 'Início');
        _refresh();
      },
      child: Container(
        constraints: const BoxConstraints(minHeight: 52),
        padding: const EdgeInsets.fromLTRB(14, 10, 14, 10),
        decoration: Glass.card(radius: Radii.md),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(children: [
              ClipRSuperellipse(
                borderRadius: BorderRadius.circular(6),
                child: Image.asset('assets/images/logo_99.png', width: 22, height: 22),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Text(
                  c.completa
                      ? (s.windowNote != null && s.done == 0
                          ? 'Completa 99 · ${s.windowNote}'
                          : 'Completa 99 · ${s.done}/${s.finished ? c.totalRides : c.cumRides(s.phaseIdx)}'
                              '${s.phaseIdx > 0 ? ' · garantido ${walletBrl(s.guarantee)}' : ''}'
                              '${s.windowNote != null ? ' · ${s.windowNote}' : ''}')
                      : s.finished
                          ? 'Multiplica 99 cumprida'
                          : s.windowNote != null && s.done == 0
                              ? 'Multiplica 99 · ${s.windowNote}'
                              : 'Multiplica 99 · Fase ${s.phaseIdx + 1} · ${s.done}/${c.totalRides}'
                                  '${s.windowNote != null ? ' · ${s.windowNote}' : ''}',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppText.body.copyWith(color: Neon.textDim),
                ),
              ),
              const SizedBox(width: 8),
              Text('+${walletBrl(s.bonus)}',
                  style:
                      AppText.headline.copyWith(color: Neon.amber, fontFeatures: const [FontFeature.tabularFigures()])),
              if (s.tf != null) ...[
                const SizedBox(width: 8),
                Text('TF ${s.tf!.round()}%',
                    style:
                        AppText.caption.copyWith(color: tfBad ? Neon.red : Neon.textDim, fontWeight: FontWeight.w700)),
              ],
              const SizedBox(width: 2),
              Icon(Icons.chevron_right_rounded, size: 20, color: Neon.textDim),
            ]),
            const SizedBox(height: 8),
            Campaign99Bar(status: s),
          ],
        ),
      ),
    );
  }

  /// Campanha do inDrive no período: "Campanha inDrive · 7/9 · bônus R$ 36".
  Future<void> _openGoal() async {
    if (await showGoalSheet(context)) _refresh();
  }

  /// Toque longo no card do topo: com corrida em andamento alterna corrida ↔ "Hoje"; sem ela, abre a meta do turno.
  void _onTodayLongPress() {
    if (_live == null) {
      _openGoal();
      return;
    }
    setState(() {
      _showToday = !_showToday;
      _liveHintSeen = true;
    });
  }

  Future<void> _enableNavEta() async {
    try {
      await Native.openNavEtaAccess();
    } catch (_) {
      _snack('Não foi possível abrir o acesso a notificações.', false);
    }
  }

  /// Meta do turno numa linha: carinha, "R$ 180 de 300" e, pelo ritmo atual, "chega 21:40" ou o R$/h que precisa
  /// até o prazo ("R$ 52/h até 23h"). Só aparece com meta no período.
  Widget _goalLine(GoalStatus g) {
    final now = g.now;
    final ok = g.onTrack;
    final color = switch (g.mood) { GoalMood.happy => Neon.okGreen, GoalMood.worried => Neon.amber, _ => Neon.red };
    final right = g.reached
        ? 'Meta batida'
        : ok
            ? 'chega ${goalTime(g.eta!, now)}'
            : g.neededRate != null
                ? '${goalBrl(g.neededRate!)}/h até ${goalTime(g.end, now, short: true)}'
                : '';
    return Pressable(
      onTap: _openGoal,
      child: Container(
        constraints: const BoxConstraints(minHeight: 48),
        padding: const EdgeInsets.fromLTRB(14, 10, 14, 8),
        decoration: Glass.card(radius: Radii.md),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Row(children: [
            Text(g.mood.emoji, style: const TextStyle(fontSize: 20)),
            const SizedBox(width: 10),
            Expanded(
              child: Text(
                '${goalBrl(g.earned)} de ${g.amount.round()}',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: AppText.body.copyWith(color: Neon.textDim),
              ),
            ),
            const SizedBox(width: 8),
            Text(right,
                style: AppText.headline.copyWith(color: color, fontFeatures: const [FontFeature.tabularFigures()])),
          ]),
          const SizedBox(height: 7),
          ClipRRect(
            borderRadius: BorderRadius.circular(Radii.xs),
            child: LinearProgressIndicator(
              value: g.progress,
              minHeight: 3,
              backgroundColor: Neon.textDim.withValues(alpha: 0.18),
              color: color,
            ),
          ),
          // Atrasada: além do R$/h que precisa, quando chegaria mantendo o ritmo de agora
          if (!ok && g.rate != null && g.eta != null) ...[
            const SizedBox(height: 6),
            Align(
              alignment: Alignment.centerLeft,
              child: Text('No ritmo de ${goalBrl(g.rate!)}/h, chega ${goalTime(g.eta!, now)}',
                  maxLines: 1, overflow: TextOverflow.ellipsis, style: AppText.caption.copyWith(color: Neon.textDim)),
            ),
          ],
        ]),
      ),
    );
  }

  /// Missão da Uber em andamento: "Missão Uber · 8/10" e o bônus da fase; batida a fase, a próxima ("+4 viagens").
  Widget _uberMissionLine(UberMissionEntry e) {
    final m = e.mission;
    final p = e.progress;
    final color = p.complete ? Neon.okGreen : Neon.amber;
    final label = p.complete ? 'Missão Uber cumprida' : 'Missão Uber · ${p.inPhase}/${p.target}';
    return Pressable(
      onTap: () async {
        await openUberMissionPage(context, back: 'Início');
        _refresh();
      },
      child: Container(
        constraints: const BoxConstraints(minHeight: 52),
        padding: const EdgeInsets.fromLTRB(14, 10, 14, 10),
        decoration: Glass.card(radius: Radii.md),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(children: [
              ClipRSuperellipse(
                borderRadius: BorderRadius.circular(6),
                child: Image.asset('assets/images/logo_uber.png', width: 22, height: 22),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Text(label,
                    maxLines: 1, overflow: TextOverflow.ellipsis, style: AppText.body.copyWith(color: Neon.textDim)),
              ),
              const SizedBox(width: 8),
              Text(p.complete ? missionBrl(p.earned) : missionBrl(m.phases[p.phase].bonus, plus: p.phase > 0),
                  style: AppText.headline.copyWith(color: color, fontFeatures: const [FontFeature.tabularFigures()])),
              const SizedBox(width: 2),
              Icon(Icons.chevron_right_rounded, size: 20, color: Neon.textDim),
            ]),
            const SizedBox(height: 8),
            ClipRRect(
              borderRadius: BorderRadius.circular(Radii.xs),
              child: LinearProgressIndicator(
                value: (p.inPhase / p.target).clamp(0, 1).toDouble(),
                minHeight: 5,
                backgroundColor: Neon.textDim.withValues(alpha: 0.18),
                color: color,
              ),
            ),
            if (p.earned > 0 && !p.complete) ...[
              const SizedBox(height: 6),
              Text('Fase ${p.phase + 1} · ${missionBrl(p.earned)} garantidos',
                  style: AppText.caption.copyWith(color: Neon.okGreen)),
            ],
          ],
        ),
      ),
    );
  }

  Widget _idCampaignLine(InDriveCampaignStatus s) {
    final c = s.config!;
    final hit = s.done >= c.rides;
    return Pressable(
      onTap: () async {
        await openInDriveCampaignPage(context, back: 'Início');
        _refresh();
      },
      child: Container(
        constraints: const BoxConstraints(minHeight: 52),
        padding: const EdgeInsets.fromLTRB(14, 10, 14, 10),
        decoration: Glass.card(radius: Radii.md),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(children: [
              ClipRSuperellipse(
                borderRadius: BorderRadius.circular(6),
                child: Image.asset('assets/images/logo_indrive.png', width: 22, height: 22),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Text(
                  hit ? 'Campanha inDrive cumprida' : 'Campanha inDrive · ${s.done}/${c.rides}',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppText.body.copyWith(color: Neon.textDim),
                ),
              ),
              const SizedBox(width: 8),
              Text(walletBrl(c.bonus),
                  style: AppText.headline.copyWith(
                      color: hit ? Neon.okGreen : Neon.amber, fontFeatures: const [FontFeature.tabularFigures()])),
              const SizedBox(width: 2),
              Icon(Icons.chevron_right_rounded, size: 20, color: Neon.textDim),
            ]),
            const SizedBox(height: 8),
            ClipRRect(
              borderRadius: BorderRadius.circular(Radii.xs),
              child: LinearProgressIndicator(
                value: (s.done / c.rides).clamp(0, 1).toDouble(),
                minHeight: 5,
                backgroundColor: Neon.textDim.withValues(alpha: 0.18),
                color: hit ? Neon.okGreen : Neon.amber,
              ),
            ),
          ],
        ),
      ),
    );
  }

  Future<void> _showItemOptionsHome(OfferRecord item) async {
    final action = await showActionSheet<String>(
      context,
      title: 'Última corrida lida',
      actions: [
        SheetAction(
          value: 'toggle',
          label: item.accepted ? 'Desmarcar corrida aceita' : 'Marcar como corrida aceita',
          subtitle: item.accepted
              ? 'Tira o aceite, a chegada, o início e o fim'
              : 'Aceite às ${item.readHhmm}, hora da leitura',
          icon: item.accepted ? Icons.check_circle : Icons.check_circle_outline,
          color: Neon.okGreen,
        ),
        const SheetAction(
          value: 'delete',
          label: 'Excluir corrida',
          subtitle: 'Remove este card do histórico',
          icon: Icons.delete_outline,
          destructive: true,
        ),
      ],
    );
    if (!mounted) return;

    if (action == 'toggle') {
      await _toggleAcceptedHome(item);
    } else if (action == 'delete') {
      await Native.deleteHistoryItem(item.time);
      await _refresh();
      if (mounted) {
        ScaffoldMessenger.of(context).clearSnackBars();
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            duration: Duration(seconds: 2),
            backgroundColor: Color(0xFF991B1B),
            content: Row(
              children: [
                Icon(Icons.delete_sweep_outlined, color: Neon.white, size: 20),
                SizedBox(width: 10),
                Text('✓ Corrida excluída!', style: TextStyle(fontWeight: FontWeight.bold)),
              ],
            ),
          ),
        );
      }
    }
  }

  static void _whatsNew(BuildContext context) {
    showDialog(
      context: context,
      builder: (ctx) => AlertDialog(
        backgroundColor: Neon.surfaceHi,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: BorderSide(color: Neon.cyan, width: 1.5),
        ),
        title: Row(
          children: [
            Container(
              padding: const EdgeInsets.all(6),
              decoration: BoxDecoration(
                color: Neon.cyan.withValues(alpha: 0.15),
                shape: BoxShape.circle,
              ),
              child: Icon(Icons.new_releases_rounded, color: Neon.cyan, size: 24),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'O Que Há de Novo',
                    style: TextStyle(color: Neon.white, fontWeight: FontWeight.w900, fontSize: 18),
                  ),
                  Text(
                    'Novidades e melhorias do Amigão',
                    style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                  ),
                ],
              ),
            ),
          ],
        ),
        content: SizedBox(
          width: double.maxFinite,
          child: SingleChildScrollView(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                _whatsNewItem(
                  icon: Icons.payments_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Valor da Corrida em Andamento em Destaque (v1.5.149)',
                  description:
                      'O cartão da corrida em andamento, no Início, mostra o valor da corrida em letra grande, ao lado do '
                      'R\$/h ao vivo. Se o valor ainda não foi lido, ele avisa em vez de mostrar R\$ 0,00.',
                ),
                _whatsNewItem(
                  icon: Icons.document_scanner_rounded,
                  iconColor: Neon.lime,
                  title: 'Card Vazio Preenchido pelo Print (v1.5.148)',
                  description:
                      'No toque em Aceitar, o Amigão guarda um print da tela, com a oferta ainda à vista. No pop-up "Preencher '
                      'card", ele já abre nesse print: toque em "Usar este print" e o valor, a distância, o tempo e os '
                      'endereços que faltam são preenchidos. Confira e toque em Salvar. Serve também com o print da oferta '
                      'lida, da tela final da 99 ou dos detalhes da viagem. Endereço digitado ou pelo GPS não muda.',
                ),
                _whatsNewItem(
                  icon: Icons.speed_rounded,
                  iconColor: Neon.lilac,
                  title: 'Atraso de Leitura das Ofertas Registrado (v1.5.147)',
                  description:
                      'Cada oferta lida pelo evento da tela grava no diagnóstico quanto tempo levou desde o evento: quanto '
                      'ficou parado antes de chegar ao Amigão e quanto a leitura levou. Serve para achar a causa dos atrasos '
                      'de leitura. Nenhuma mudança no que aparece na tarja.',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Conferir com a Lista da Uber e do inDrive (v1.5.146)',
                  description:
                      'No "+" do Histórico, "Conferir com a lista" agora lê também os prints do histórico da Uber e do '
                      'inDrive (a plataforma é reconhecida pelo print). Como na 99: aceitar todos ou um por um, e desfazer '
                      'depois. Na Uber, a distância e o tempo da viagem vêm da lista, e valor maior segue a regra do riscado. '
                      'As listas não mostram o número: o endereço com número do card fica, e o card sem endereço recebe a rua '
                      '— o número você informa se quiser. No inDrive, a lista mostra a hora do fim e o valor já sem a taxa de '
                      '1%; o card continua com o valor oferecido. Endereço pelo GPS ou digitado por você não muda.',
                ),
                _whatsNewItem(
                  icon: Icons.percent_rounded,
                  iconColor: Neon.cyan,
                  title: 'Taxa de 1% do inDrive Guardada no Card (v1.5.146)',
                  description:
                      'O card criado pela tela da corrida aceita guarda a taxa que ela mostra ("Pagamento do serviço 1%"). '
                      'Uma leitura acima da taxa normal (como "19%") é o 1% mal lido.',
                ),
                _whatsNewItem(
                  icon: Icons.card_giftcard_rounded,
                  iconColor: Neon.amber,
                  title: 'Card de Recompensas da 99 Excluído Não Volta (v1.5.146)',
                  description:
                      'O card de recompensas que você excluir não é criado de novo ao abrir a central de ganhos da 99. '
                      'Histórico de 21/12 corrigido: a corrida da Uber das 15:26 em um card só, com o destino e os horários '
                      'certos; os cards da Uber das 15:30 (R\$ 0,00) e 16:04 (R\$ 17,05) excluídos; taxa de 1% nas corridas '
                      'do inDrive das 07:10 e 16:17.',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Cards da 99 Conferidos pela Lista da 99 (v1.5.145)',
                  description:
                      'No "+" do Histórico, "Conferir com a lista da 99": escolha os prints do "Histórico de corridas" dela, em '
                      'qualquer ordem, mesmo com uma corrida cortada entre dois prints. O Amigão acha o card de cada corrida e '
                      'mostra o que falta ou está diferente. Você aceita todos ou um por um, e depois de salvar dá para '
                      'desfazer. Valor maior na lista é a compensação pela espera: o inicial fica riscado, seguido do ajustado. '
                      'Endereço só entra com rua e número; se a lista não mostra o número, você informa. Nos cards da 99, a '
                      'opção "Completar pelo print" saiu.',
                ),
                _whatsNewItem(
                  icon: Icons.wrong_location_rounded,
                  iconColor: Neon.amber,
                  title: 'Endereço Lido Precisa de Rua e Número (v1.5.145)',
                  description:
                      'O endereço do card agora só vale com o tipo da rua, o nome e o número, ou com o nome de um lugar (escola, '
                      'academia, shopping). O que não passa aparece como "Endereço não lido", e o nome de rua que o mapa mostra '
                      'na navegação não troca mais o endereço certo. Rua que a própria plataforma mostra sem número fica com '
                      'o aviso "sem número".',
                ),
                _whatsNewItem(
                  icon: Icons.gps_fixed_rounded,
                  iconColor: Neon.cyan,
                  title: 'Endereço pelo GPS Quando a Leitura Falha (v1.5.145)',
                  description:
                      'Quando o app da corrida abre o Waze ou o Maps, o Amigão guarda a coordenada exata e usa o endereço dela '
                      'no lugar do que não foi lido, com o aviso "pelo GPS". A lista da 99 não troca esse endereço. O número da '
                      'casa vem do mapa e pode diferir um pouco. No celular, precisa de uma permissão dada uma vez pelo computador.',
                ),
                _whatsNewItem(
                  icon: Icons.schedule_rounded,
                  iconColor: Neon.lilac,
                  title: 'Distância e Tempo pelos Endereços (v1.5.145)',
                  description:
                      'Com o embarque e o destino preenchidos, o card sem distância recebe a da rota de carro, e o sem tempo, o '
                      'do começo do deslocamento até a entrega, pelos horários do card.',
                ),
                _whatsNewItem(
                  icon: Icons.emoji_events_rounded,
                  iconColor: Neon.amber,
                  title: 'Bônus da 99 Só no Dia em que Foi Ganho (v1.5.145)',
                  description:
                      'O bônus da 99 Completa que a plataforma paga no dia seguinte não entra mais como outro ganho: conta só no '
                      'dia em que você o conquistou, com o valor que ela pagou.',
                ),
                _whatsNewItem(
                  icon: Icons.touch_app_rounded,
                  iconColor: Neon.lilac,
                  title: 'Barra do Mapa Maior e Contorno com Desfazer (v1.5.144)',
                  description:
                      'Os botões sobre o mapa (desfazer ponto, limpar contorno, centralizar e tela cheia) ficaram maiores e '
                      'mais afastados, e cabem no celular. Limpar o contorno agora tem "Desfazer", para um toque errado não '
                      'apagar o contorno (nem levá-lo assim ao outro aparelho).',
                ),
                _whatsNewItem(
                  icon: Icons.link_rounded,
                  iconColor: Neon.cyan,
                  title: 'Corrida Encadeada da 99 Não Termina Antes de Começar (v1.5.143)',
                  description:
                      'A avaliação ou o pagamento que aparece logo depois do fim de uma corrida é dela: não conclui mais a '
                      'corrida seguinte, aceita durante a viagem e que ainda não teve embarque (20/12: o "Avaliar como '
                      'anônimo" da R\$ 16,20 concluiu a R\$ 16,10 antes da busca, e o embarque real virou outro card).',
                ),
                _whatsNewItem(
                  icon: Icons.emoji_events_rounded,
                  iconColor: Neon.amber,
                  title: 'Nota do Card da Completa Acompanha o Valor (v1.5.143)',
                  description:
                      'Quando a estimativa da campanha muda (horário ou corrida corrigida), o card automático atualiza o '
                      'valor e também a nota com as corridas, o garantido e o ganho. Card que você editou fica como está.',
                ),
                _whatsNewItem(
                  icon: Icons.record_voice_over_rounded,
                  iconColor: Neon.purple,
                  title: 'Área de Risco Conferida de Novo na Corrida Aceita (v1.5.142)',
                  description:
                      'Quando o endereço chega ou é corrigido depois da tarja (corrida aceita antes da leitura, endereço '
                      'pelo topo da navegação ou editado à mão), o Amigão confere o mapa de risco de novo. Se o embarque, '
                      'uma parada ou o destino estiver numa área de risco, o card fica roxo e você ouve: "Atenção: a '
                      'corrida atual tem destino em área de risco: Rua …" (uma vez por trecho, com os avisos por voz '
                      'ligados). O roxo também não some mais quando o card é ajustado (valor da tela final, horários).',
                ),
                _whatsNewItem(
                  icon: Icons.share_location_rounded,
                  iconColor: Neon.cyan,
                  title: 'Mapas Compartilhados Chegam com o Contorno da Origem (v1.5.142)',
                  description:
                      'Quem já tinha recebido um mapa e depois aprovou ou ignorou uma rua sugerida deixava de receber o '
                      'contorno novo: o mapa dele parecia "mais novo" e o arquivo era descartado. Agora, ao restaurar o '
                      'arquivo, o contorno da origem vale (a não ser que a pessoa tenha redesenhado o dela depois), as ruas '
                      'novas entram e as que ela acrescentou ficam. Entre o seu celular e o tablet, contorno mudado num e '
                      'rua aprovada no outro também não se apagam mais. Quem recebe precisa desta versão.',
                ),
                _whatsNewItem(
                  icon: Icons.map_rounded,
                  iconColor: Neon.lilac,
                  title: 'Mapa Novo em Branco e Ruas Fáceis de Excluir (v1.5.142)',
                  description:
                      'O mapa novo nasce sem contorno e sem ruas: você marca o contorno tocando no mapa e depois pede as '
                      'ruas à IA. Na lista de ruas, o botão de excluir cabe no celular e tem "Desfazer"; toque na rua '
                      'para configurar e toque longo para ignorar.',
                ),
                _whatsNewItem(
                  icon: Icons.speed_rounded,
                  iconColor: Neon.purple,
                  title: 'Odômetro de Sessão que Vira a Meia-Noite (v1.5.141)',
                  description:
                      'O odômetro no fim de uma sessão que terminou depois da meia-noite era gravado, mas não aparecia: '
                      'ia para o dia seguinte. Agora ele fica no dia em que a sessão começou, e a primeira sessão do '
                      'dia seguinte começa desse valor (e não de zero). O que você já tinha digitado aparece sozinho.',
                ),
                _whatsNewItem(
                  icon: Icons.stairs_rounded,
                  iconColor: Neon.amber,
                  title: 'Campanha Completa 99 (v1.5.140)',
                  description:
                      'A campanha da 99 agora tem dois formatos: Multiplica (a que já existia, +% por corrida) e '
                      'Completa (valor garantido). Na Completa você informa as faixas como a 99 mostra (6, 9 e 11 '
                      'corridas com o valor garantido de cada uma); o Amigão soma o que as corridas do horário renderam '
                      'e mostra quanto a 99 completa até o garantido. A tarja da 99 avisa quantas faltam para a faixa e, '
                      'na corrida que a fecha, quanto ela garante. Quando o horário acaba, entra um card de bônus com a '
                      'diferença estimada. A finalização da Completa é a do dia inteiro.',
                ),
                _whatsNewItem(
                  icon: Icons.local_gas_station_rounded,
                  iconColor: Neon.cyan,
                  title: 'Custos do Veículo Seguem os Abastecimentos (v1.5.139)',
                  description:
                      'A cada abastecimento registrado no Início, os custos do veículo (Ajustes) ficam com o preço do '
                      'litro desse abastecimento e com o rendimento igual à média do Início, nos dois aparelhos. O preço '
                      'vale nos dois sentidos: digitado nos custos do veículo, é ele que já vem preenchido no próximo '
                      'abastecimento. Apagar um abastecimento não mexe no preço. O rendimento foi alinhado uma vez à '
                      'média dos abastecimentos já registrados.',
                ),
                _whatsNewItem(
                  icon: Icons.navigation_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Corrida em Andamento no Início, com o Waze (v1.5.138)',
                  description:
                      'Do aceite ao fim, a corrida cobre o card Hoje sozinha: R\$/h ao vivo contra o previsto, a fase (a '
                      'caminho ou em viagem), os minutos e a hora prevista do fim. Atrasou, o R\$/h cai minuto a minuto; '
                      'adiantou, sobe. Com o Waze navegando, a hora de chegada dele entra na conta (e vai do celular para '
                      'o tablet). Toque longo alterna entre a corrida e o Hoje; terminou sem corrida encadeada, volta o '
                      'Hoje. Sem corrida, o toque longo no Hoje continua abrindo a meta do turno. O acesso a notificações '
                      'fica em Ajustes → Corridas → "Hora de chegada do Waze".',
                ),
                _whatsNewItem(
                  icon: Icons.alt_route_rounded,
                  iconColor: Neon.purple,
                  title: 'Distância pela Rota e Odômetro na Sessão Certa (v1.5.137)',
                  description:
                      'Editar corrida: com o embarque e o destino preenchidos, "Calcular a distância pela rota" põe os km '
                      'da rota de carro entre eles (mapa do OpenStreetMap), como você fazia no Waze. Com a distância vazia, '
                      'o cálculo é sozinho ao sair do campo de endereço; a linha abaixo do botão mostra os endereços '
                      'achados, para conferir. Relatório: o "Fim" da última sessão grava na hora do toque, e não na hora '
                      'em que a tela foi aberta (o 145 de hoje tinha caído na sessão 2).',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.cyan,
                  title: 'Marcadores Corrigidos e Ruas Já Decididas (v1.5.136)',
                  description:
                      'Uber: a tela "Destino de <nome>" marca o início quando o toque em "Iniciar" não é lido, e o toque em '
                      '"Encerrar" ou "Coletar pagamento" encerra a corrida aceita mesmo sem início visto. inDrive: o lance '
                      'em "Oferecendo sua tarifa" que o passageiro não pegou vira "Contraproposta não veio" (oferta nova '
                      'lida ou 30 min sem a tela da corrida). 99: o "Chegue antes de" da corrida seguinte e as telas depois '
                      'do fim ("Gostou das informações no mapa", "Valor da corrida +R\$") encerram a corrida que ficou '
                      'aberta, sem trocar o destino dela pelo embarque da seguinte; o 2º fim também vale por "Ótima '
                      'corrida" e "Deixe um elogio"; e o "Buscando" com a oferta ainda na tela não a dá como dispensada. '
                      'Áreas de risco: rua já aprovada ou ignorada em qualquer mapa não volta como sugestão.',
                ),
                _whatsNewItem(
                  icon: Icons.route_rounded,
                  iconColor: Neon.purple,
                  title: 'Odômetro Parcial por Sessão (v1.5.135)',
                  description:
                      'No Relatório (Dia, Turno e Meta), o bloco "Odômetro por sessão" mostra cada sessão com "Início" e '
                      '"Fim". A primeira começa em 0. Se você só informar o fim da sessão 2, os km valem para as duas '
                      'juntas. Se a sessão começar com o odômetro em outro valor, toque em "Início": os km dela são fim − '
                      'início. O total entra no km sem passageiro, no custo e no lucro.',
                ),
                _whatsNewItem(
                  icon: Icons.schedule_rounded,
                  iconColor: Neon.cyan,
                  title: 'Mês: Horas por Dia e Valor por Hora (v1.5.134)',
                  description:
                      'No Relatório → Mês entraram dois cartões: "Horas por dia" (média de horas trabalhadas por dia '
                      'trabalhado, sem as pausas, com o total de horas do mês) e "Valor por hora" (ganho das corridas ÷ '
                      'todas as horas do mês, o mesmo cálculo do "Por hora trabalhada" do relatório do dia).',
                ),
                _whatsNewItem(
                  icon: Icons.calendar_month_rounded,
                  iconColor: Neon.lime,
                  title: 'Ganhos do Mês e Projeção; Card Sem Campo Obrigatório (v1.5.133)',
                  description:
                      'No Assistente → Relatório, o novo segmento "Mês" mostra o bruto e o líquido acumulados no mês, a '
                      'média por dia trabalhado e a projeção do mês no ritmo atual (média por dia trabalhado × dias do '
                      'mês), com o gráfico do acumulado dia a dia (projeção tracejada) e o ganho de cada dia. As setas '
                      'mostram os meses anteriores. O mês não muda se você limpar o histórico: antes de limpar, o Amigão '
                      'guarda os ganhos (mês atual e os 2 anteriores) e os manda ao outro aparelho. Excluir um card solto '
                      'continua valendo como correção. No card do histórico nenhum campo é mais obrigatório: um aviso diz '
                      'o que fica de fora (ex.: sem a distância percorrida, o card não mostra o R\$/km; sem o tempo, o '
                      'R\$/h). Distância ou tempo em branco aparecem como "—" e não contam para a cor da corrida.',
                ),
                _whatsNewItem(
                  icon: Icons.shield_rounded,
                  iconColor: Neon.purple,
                  title: 'Área de Risco que Aprende: Ruas Novas Pendentes de Aprovação (v1.5.132)',
                  description:
                      'Quando a rua da oferta não consta no seu mapa, mas o bairro corrigido pelos Correios é um bairro '
                      'do mapa e o município confere, a tarja já fica roxa (se o bairro dos Correios ainda não estava '
                      'guardado, volta roxa assim que ele chega) e a rua vira pendente de aprovação: o Amigão avisa por '
                      'notificação e as ruas esperam em Semáforo → Áreas de risco → "Ruas para aprovar", onde você aprova '
                      '(entra no mapa como roxo) ou ignora (entra no mapa marcada "ignorada", sem roxo); as duas vão aos dois '
                      'aparelhos e não voltam a ser sugeridas. Novo também em cada rua do mapa: além de excluir, dá para '
                      '"Ignorar" (fica na lista sem deixar a tarja roxa) e "Reativar" depois. Rua que já consta, bairro '
                      'fora do mapa e município diferente não são sugeridos. Já entraram como pendentes as ruas de hoje que '
                      'ficaram de fora (Wilson Silva, João de Aquino, Flor de Ouro, Antônio Vieira de Carvalho, São Joaquim '
                      'e Bastos).',
                ),
                _whatsNewItem(
                  icon: Icons.emoji_events_rounded,
                  iconColor: Neon.amber,
                  title: 'Campanha 99: Bônus Só no Selo da Tarja (v1.5.131)',
                  description:
                      'A tarja da 99 continua com o selo da campanha (quanto a oferta rende a mais se a fase for '
                      'cumprida), mas esse bônus não entra mais no R\$/km nem no R\$/h do semáforo: o acréscimo só é pago '
                      'quando a fase é cumprida.',
                ),
                _whatsNewItem(
                  icon: Icons.edit_note_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Pop-up da Corrida Não Lida Volta a Abrir e Leitura da 99 Mais Certa (v1.5.130)',
                  description:
                      'O pop-up para preencher a corrida que o Amigão não leu travava ao abrir desde a v1.5.98 (e o app '
                      'reiniciava sem aviso): agora ele aparece. Campanha 99: o bônus conta só as fases cumpridas; a fase '
                      'em andamento mostra quanto rende "se cumprir". Na 99: a lista "Escolha uma" não mistura mais o valor '
                      'de um card com os trechos de outro e ignora o card "Cancelada pelo passageiro"; se a 99 voltou a '
                      '"Buscando" antes do aceite, a oferta lida foi dispensada e o aceite vira corrida não lida (com o '
                      'pop-up); o aviso "Chegue antes de" da corrida em andamento não aceita a oferta nova; a tela de apps '
                      'recentes e a página da campanha não contam como tela da 99; e o "Finalizar corrida" visto antes do '
                      'fim gravado não cria card repetido. Com sua autorização, o aceite da oferta de R\$ 14,80 das 10:29 '
                      'de 15/12 foi desfeito.',
                ),
                _whatsNewItem(
                  icon: Icons.redeem_rounded,
                  iconColor: Neon.amber,
                  title: 'Campanha 99: Card de Bônus por Fase, Barra por Fase e Filtro de Data (v1.5.129)',
                  description:
                      'Ao cumprir uma fase da campanha da 99, o Amigão cria o card de bônus no histórico com o valor '
                      'estimado (confira o valor pago na 99 e edite, se preciso). Fase que já tem card lançado por você '
                      '(com "fase 1", "fase 2" na nota) não ganha outro. A barra mostra cada fase separada: "Fase 1 · 6 de '
                      '6". Em Corridas → Filtros entrou a Data: todas, hoje, ontem, 7 dias ou outro dia (com setas e '
                      'calendário). E editar a plataforma de um card (ex.: bônus lançado na Uber que era da 99) agora vale. '
                      'Quando o painel da 99 mostra "Valor da última corrida", esse valor passa para a corrida que acabou '
                      'de terminar (ex.: corrida interrompida e ajustada pela 99). Corrigidos, com sua autorização, 3 cards '
                      'de 15/12: R\$ 29,20 → R\$ 11,62 (Mikail), R\$ 10,80 → R\$ 8,00 e a duplicata das 12:05 removida; '
                      'total da 99 do dia: R\$ 237,64.',
                ),
                _whatsNewItem(
                  icon: Icons.check_circle_rounded,
                  iconColor: Neon.okGreen,
                  title: '99: Aceite na Oferta Certa com Várias Solicitações (v1.5.128)',
                  description:
                      'Quando a 99 mostra várias solicitações e você volta a uma oferta vista antes, o aceite ia para a '
                      'última lida. Agora o Amigão reconhece a corrida pelos endereços da tela "Corrida aceita"; e, se '
                      'mesmo assim errar, o embarque mostrado na navegação passa o aceite para a oferta certa, em vez de '
                      'trocar o endereço do card errado. Corrigido o caso de hoje às 14:24: o aceite, o início, o fim e o '
                      'valor de R\$ 8,50 foram para o card de R\$ 7,60, e o card das 14:24:37 voltou a ser a oferta de '
                      'R\$ 10,80 não aceita.',
                ),
                _whatsNewItem(
                  icon: Icons.visibility_rounded,
                  iconColor: Neon.cyan,
                  title: 'Exibição: Campo Detalhes e Botões de Mapa Sempre à Mão (v1.5.127)',
                  description:
                      'Em Exibição entrou o campo "Detalhes": deslocamento e tempo (km · min), custo operacional e '
                      'líquido. Dá para mostrar ou ocultar, como Endereços e Marcadores. Os botões de mapa (Embarque e '
                      'Destino) agora ficam sempre visíveis, mesmo com os endereços ocultos.',
                ),
                _whatsNewItem(
                  icon: Icons.visibility_rounded,
                  iconColor: Neon.cyan,
                  title: 'Exibição: Ocultar Endereços e Marcadores nos Cards (v1.5.126)',
                  description:
                      'Em Corridas, ao lado de "Filtros", o novo botão "Exibição" liga e desliga duas partes do card: '
                      '"Endereços" (embarque, destino e bairro dos Correios) e "Marcadores" (como cada '
                      'etapa foi vista: "1º marcador", "editado", "deduzido"). A escolha vale na hora e fica guardada neste '
                      'aparelho. Em tela estreita, o botão fica em "Mais opções". Também corrigi o aviso "Previsto/Real", '
                      'que podia passar da borda do card em telas estreitas.',
                ),
                _whatsNewItem(
                  icon: Icons.tune_rounded,
                  iconColor: Neon.cyan,
                  title: 'Marcadores: Novo Padrão e Fim pela Cobrança em Dinheiro (v1.5.125)',
                  description:
                      'O padrão dos marcadores passa a ser o que você já usa e funciona, com tudo o que está a mais e ainda '
                      'não foi lido, sem tirar nada. No inDrive, o início é "A viagem começou" e o fim é "Avalie seu '
                      'passageiro" ou "Comentários". No 2º fim da 99 entraram "Cobrar do passageiro" e "O passageiro '
                      'pagou", as telas da corrida em dinheiro: se a avaliação não vem, o fim é marcado por elas. Nos seus '
                      'aparelhos, só foram acrescentadas essas duas frases; o resto ficou como estava.',
                ),
                _whatsNewItem(
                  icon: Icons.flag_rounded,
                  iconColor: Neon.cyan,
                  title: 'Etapas Editadas e Deduzidas Indicadas no Card (v1.5.124)',
                  description:
                      'Quando nenhum marcador viu a etapa, o card agora diz de onde ela veio: "(editado)" quando foi '
                      'acertada à mão ou por correção autorizada, e "(deduzido)" quando o app a deduziu, por exemplo o '
                      'fim pelo início da corrida seguinte. Vale para aceite, embarque e fim.',
                ),
                _whatsNewItem(
                  icon: Icons.flag_rounded,
                  iconColor: Neon.cyan,
                  title: 'Fim com o Marcador e o Texto Reconhecido (v1.5.122–v1.5.123)',
                  description:
                      'O fim da corrida agora mostra qual marcador o detectou, como já acontecia no aceite e no embarque. '
                      'E as três etapas mostram também o texto que o marcador reconheceu, por exemplo: Fim 07:54 (1º '
                      'marcador: "Cobrar pagamento"). As corridas que já estavam no histórico ganharam essas informações '
                      'a partir do registro de diagnóstico, que guarda só os últimos dias. Na v1.5.122 o marcador do fim '
                      'era gravado, mas não chegava à tela; a v1.5.123 corrige.',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Valores da 99 de 14/12 e Recompensa sem Duplicar (v1.5.121)',
                  description:
                      'Com a sua autorização, duas corridas da 99 de hoje ficaram com o valor final da lista da 99: a '
                      'das 08:59 de R\$ 8,60 para R\$ 9,16 e a da Elaine de R\$ 15,70 para R\$ 15,90 (o valor anterior '
                      'aparece riscado). Com a Recompensa que você lançou, o total da 99 hoje fica R\$ 96,72. E a '
                      'leitura da central de ganhos da 99 agora conta o bônus lançado à mão: não cria outro card com a '
                      'mesma recompensa.',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Corridas da 99 de 14/12 Corrigidas (v1.5.120)',
                  description:
                      'Com a sua autorização, quatro corridas da 99 de hoje foram acertadas conforme o registro. A de '
                      'R\$ 14,20 das 10:06 deixou de ser aceita: o aceite das 10:23 veio da tela do próprio Amigão. A da '
                      'Elaine (07:43) ficou com o embarque na Rua dos Corretores de Imóveis, 105. A de R\$ 21,36 (09:27) '
                      'ficou com fim às 09:52, quando apareceu a cobrança em dinheiro, e com o destino da oferta (Rua José '
                      'Santino da Silva, 119) de volta. A da Deise (R\$ 23, 07:36) ficou cancelada pela passageira às '
                      '07:43. A correção vai também para o outro aparelho.',
                ),
                _whatsNewItem(
                  icon: Icons.account_balance_wallet_rounded,
                  iconColor: Neon.lime,
                  title: 'Bônus do inDrive Separado da Carteira (v1.5.119)',
                  description:
                      'O bônus da campanha do inDrive agora fica à parte da carteira. A taxa das corridas sai primeiro '
                      'do bônus e, quando ele acaba, o resto sai da carteira. Na corrida paga pelo bônus você fica com o '
                      'valor inteiro, e o card mostra "paga pelo bônus". O Início e a carteira mostram o bônus ao lado do '
                      'saldo, e a carteira ganhou o campo "Bônus" para acertar pelo valor que o inDrive mostra. O crédito '
                      'da campanha que tinha entrado como recarga passa sozinho para o bônus. No campo "Saldo", zero e '
                      'negativo agora valem (botão Positivo/Negativo, para teclado sem o sinal de menos) e, se o valor não '
                      'serve, a mensagem diz o porquê.',
                ),
                _whatsNewItem(
                  icon: Icons.delete_sweep_rounded,
                  iconColor: Neon.amber,
                  title: 'Limpar Histórico nos Dois Aparelhos (v1.5.119)',
                  description:
                      '"Limpar histórico" (Corridas → ⋯) agora apaga as corridas neste aparelho e no outro, como a '
                      'exclusão por seleção. Antes de apagar, ele oferece "Fazer backup e apagar": se o backup falhar, '
                      'nada é apagado.',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.cyan,
                  title: 'Leitura da 99: Fim, Embarque e Aceites (v1.5.119)',
                  description:
                      'Correções com base nas corridas de 14/12. O fim da corrida em dinheiro não se perde quando o '
                      '"Cobrar pagamento" aparece só por um instante. No início da corrida, o destino não substitui mais o '
                      'embarque. A tela do próprio Amigão não é mais lida como se fosse a 99 (gerava aceite falso). A tela '
                      'de cancelamento não deixa a corrida cancelada "em andamento", então o toque numa oferta logo depois '
                      'não fica guardado. E o aviso "corrida cancelada" sem autor (oferta que deixou de existir) não '
                      'cancela corrida.',
                ),
                _whatsNewItem(
                  icon: Icons.record_voice_over_rounded,
                  iconColor: Neon.cyan,
                  title: 'Avisos por Voz: Corrida com Parada (v1.5.118)',
                  description:
                      'Quando a tarja aparece numa oferta com parada, o Amigão fala "Atenção: corrida com 1 parada". Se '
                      'você aceitar, no início da corrida ele lembra: "Pergunte ao passageiro o endereço da parada". '
                      'Fala o aparelho que leu a oferta, pelo som de navegação (abaixa a música e sai no carro pelo '
                      'Bluetooth/Android Auto), uma vez só por aviso. Liga e desliga em Ajustes → Corridas → "Avisos '
                      'por voz", com "Ouvir exemplo".',
                ),
                _whatsNewItem(
                  icon: Icons.image_rounded,
                  iconColor: Neon.cyan,
                  title: 'Relatório em Imagem, Não em Texto (v1.5.117)',
                  description:
                      '"Compartilhar" e "Salvar" do Relatório agora geram o print do relatório como você vê na tela '
                      '(cartões e gráficos, inclusive o que está abaixo da dobra), com um título com o recorte '
                      '(Dia, Turno ou Meta) e o período. "Salvar" grava em Imagens/Amigão e "Compartilhar" abre o '
                      'compartilhamento do Android (WhatsApp, e-mail, Drive…).',
                ),
                _whatsNewItem(
                  icon: Icons.ios_share_rounded,
                  iconColor: Neon.cyan,
                  title: 'Compartilhar e Salvar o Relatório (v1.5.116)',
                  description:
                      'No Assistente → Relatório, no fim da tela, "Compartilhar" abre o compartilhamento do Android '
                      '(WhatsApp, e-mail, Drive…) e "Salvar" grava um arquivo de texto em Downloads/Amigão. Vale para o '
                      'recorte escolhido: Dia, Turno ou Meta (a Meta leva também o valor, o que falta e o R\$/h '
                      'necessário).',
                ),
                _whatsNewItem(
                  icon: Icons.date_range_rounded,
                  iconColor: Neon.purple,
                  title: 'Relatório por Dia, Turno ou Meta (v1.5.115)',
                  description:
                      'No Assistente → Relatório, escolha no topo: Dia (o calendário, como antes), Turno (corridas '
                      'seguidas até 4 h sem corrida, mesmo virando a meia-noite: ex.: ontem 20:05 → hoje 02:10; as '
                      'setas trocam de turno) ou Meta (só o período da meta, ex.: 10:00 → 16:00, com quanto falta, o '
                      'R\$/h necessário, quando chega no ritmo e o total do dia somando o que veio antes da meta). No '
                      'Turno e na Meta, toque em "Odômetro do turno" para informar os km rodados: a leitura fica no '
                      'fim do período, mesmo informada depois, e entra no km sem passageiro, no custo e no lucro.',
                ),
                _whatsNewItem(
                  icon: Icons.tune_rounded,
                  iconColor: Neon.cyan,
                  title: 'Ajuste Global de R\$/h até +R\$ 25 (v1.5.114)',
                  description:
                      'No Semáforo, o ajuste global do valor hora agora sobe até +R\$ 25 (antes parava em +R\$ 15). '
                      'Para menos continua até -R\$ 15.',
                ),
                _whatsNewItem(
                  icon: Icons.schedule_rounded,
                  iconColor: Neon.cyan,
                  title: 'Meta: Quando Chega no Ritmo Atual (v1.5.113)',
                  description:
                      'Com a meta atrasada, abaixo do R\$/h que precisa até o prazo aparece também a projeção pelo '
                      'ritmo de agora: "No ritmo de R\$ 60/h, chega 02:30" (ou "amanhã 03:10"). Assim dá para ver se '
                      'compensa esticar um pouco depois do prazo.',
                ),
                _whatsNewItem(
                  icon: Icons.flag_circle_rounded,
                  iconColor: Neon.cyan,
                  title: 'Meta do Turno (v1.5.112)',
                  description:
                      'Toque longo no cartão Hoje (ou Ajustes → Corridas → "Meta do turno") para definir quanto quer '
                      'ganhar, desde quando conta e o prazo (hoje ou amanhã). No Início aparece uma linha só: quanto '
                      'já entrou e, pelo seu R\$/h atual (sem pausas), a hora em que a meta chega ou quanto por hora '
                      'precisa fazer até o prazo, com uma carinha: 😄 no ritmo, 😟 falta acelerar um pouco, 😢 longe. Toque na linha para ver o ritmo, mudar ou tirar a '
                      'meta. Fora do período ela some.',
                ),
                _whatsNewItem(
                  icon: Icons.exposure_plus_1_rounded,
                  iconColor: Neon.amber,
                  title: 'Corridas que o Amigão Não Viu: Uber e inDrive (v1.5.111)',
                  description:
                      'Na Missão da Uber (abaixo da missão em andamento) e na Campanha do inDrive (abaixo do progresso), '
                      'use o − e o + para somar corridas que o app contou e o Amigão não viu, ou tirar as contadas a '
                      'mais, como na campanha da 99. O progresso no Início, as etiquetas do histórico e o crédito do '
                      'bônus do inDrive na carteira acompanham.',
                ),
                _whatsNewItem(
                  icon: Icons.flag_rounded,
                  iconColor: Neon.amber,
                  title: 'Missão da Uber com Fases (v1.5.110)',
                  description:
                      'Em Ajustes → Corridas → "Missão da Uber", cadastre a missão (dia, hora de início, duração, '
                      'viagens e bônus) e a fase seguinte ("faça mais 4 viagens: +R\$ 11"). Dá para deixar a próxima '
                      'missão já agendada. No Início aparece o progresso (ex.: 8/10) com o bônus da fase; batida a meta, '
                      'passa para a fase 2 e mostra o que já está garantido. No histórico, cada viagem que conta mostra '
                      'a sua posição na missão.',
                ),
                _whatsNewItem(
                  icon: Icons.trending_up_rounded,
                  iconColor: Neon.red,
                  title: 'Custo por km na Linha de Consumo (v1.5.109)',
                  description:
                      'No Início, abaixo da média de km/l aparece quanto custa cada km com essa média (preço do último '
                      'abastecimento ÷ média), com uma seta vermelha para cima se o custo subiu ou verde para baixo se '
                      'caiu em relação a antes do último abastecimento.',
                ),
                _whatsNewItem(
                  icon: Icons.coffee_rounded,
                  iconColor: Neon.amber,
                  title: 'Pausa Configurável e Lembrete do Odômetro (v1.5.108)',
                  description:
                      'Em Ajustes → Assistente → "Pausa no relatório", escolha a partir de quantos minutos sem corrida o '
                      'tempo conta como pausa (padrão 20 min; vale igual ou maior). No Relatório, se alguma corrida '
                      'terminou depois da última leitura do odômetro do turno, aparece um lembrete para atualizar no Chat; '
                      'ele some quando a leitura nova chega.',
                ),
                _whatsNewItem(
                  icon: Icons.donut_large_rounded,
                  iconColor: Neon.cyan,
                  title: 'Aproveitamento e Odômetro do Turno no Relatório (v1.5.107)',
                  description:
                      'O Relatório mostra o aproveitamento do tempo trabalhado, sem as pausas: quanto foi em corrida e '
                      'quanto ficou ocioso (ex.: 92% em corrida, 8% ocioso). Zere um odômetro parcial no começo do turno '
                      'e mande no Chat do Assistente "odômetro 100" quando quiser (ao meio-dia, no fim): o número já são '
                      'os km rodados, e o relatório mostra os km sem passageiro e o lucro pelo custo/km. Não se mistura com '
                      'o odômetro dos abastecimentos, e o odômetro total do carro não é usado. A carteira do inDrive volta '
                      'a aparecer no Início sempre que a opção estiver ligada.',
                ),
                _whatsNewItem(
                  icon: Icons.account_balance_wallet_rounded,
                  iconColor: Neon.lime,
                  title: 'Exibir Carteira inDrive (v1.5.105)',
                  description:
                      'Em Ajustes, no cartão de Taxa de Serviço do inDrive, o interruptor "Exibir carteira inDrive" '
                      'liga ou desliga a linha da carteira no Início. Padrão: exibir. Ela fica logo abaixo da linha de abastecimento.',
                ),
                _whatsNewItem(
                  icon: Icons.ev_station_rounded,
                  iconColor: Neon.cyan,
                  title: 'Motor do Carro, GNV e Elétrico (v1.5.103)',
                  description:
                      'Em Custos do veículo, escolha o motor (Flex, Gasolina, Etanol, Diesel ou Elétrico) e diga se o carro '
                      'tem kit GNV. Cada energia tem o seu preço e rendimento (km/l, km/m³ ou km/kWh); no elétrico, a troca '
                      'de óleo sai da conta. Marque a energia em uso agora: o custo por km e a média do Início passam a ser '
                      'dela. Na gaveta de abastecimento, toque num registro para corrigir, deslize para apagar (com Desfazer).',
                ),
                _whatsNewItem(
                  icon: Icons.local_gas_station_rounded,
                  iconColor: Neon.cyan,
                  title: 'Abastecimento e Consumo Real (v1.5.102)',
                  description:
                      'No Início, acima da carteira do inDrive, toque em "Registrar abastecimento": informe o odômetro '
                      'parcial e o valor pago. Com o preço do litro dos Custos do veículo, o Amigão calcula os litros, '
                      'o km/l daquele abastecimento e a média geral, com o gráfico em linha do km/l.',
                ),
                _whatsNewItem(
                  icon: Icons.account_balance_wallet_rounded,
                  iconColor: Neon.lime,
                  title: 'Carteira do inDrive Desconta no Aceite (v1.5.102)',
                  description:
                      'A taxa da corrida sai do saldo assim que você aceita, para já ver como fica no fim. Se a corrida '
                      'for cancelada, a taxa volta. Contrapropostas enviadas em sequência descontam só a última.',
                ),
                _whatsNewItem(
                  icon: Icons.edit_note_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Valor Ajustado em Editar Corrida (v1.5.101)',
                  description:
                      'Quando a leitura do fim escapa, lance em Editar corrida o valor que a plataforma pagou, no campo '
                      '"Valor ajustado pela plataforma". O card mostra o valor da corrida riscado e o pago ao lado, e os '
                      'ganhos passam a usar o pago. Vale para a 99 e a Uber.',
                ),
                _whatsNewItem(
                  icon: Icons.format_strikethrough_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Valor Estimado Riscado Mais Legível (v1.5.100)',
                  description:
                      'O traço sobre o valor estimado ficou mais fino: o riscado de R\$ 19,80 não parece mais R\$ 10,80.',
                ),
                _whatsNewItem(
                  icon: Icons.price_change_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Valor Ajustado pela 99 no Card (v1.5.99)',
                  description:
                      'Quando a 99 paga outro valor depois do fim ("Ganhos aumentados"), o card mostra o estimado riscado '
                      'e o valor pago ao lado, e os ganhos do dia passam a usar o pago. A taxa de deslocamento que a 99 '
                      'paga quando o passageiro cancela também passa a ser gravada no card cancelado.',
                ),
                _whatsNewItem(
                  icon: Icons.tablet_rounded,
                  iconColor: Neon.cyan,
                  title: 'Tablet Segue Lendo com o Pop-up Aberto (v1.5.98)',
                  description:
                      'Na tela dividida do tablet, o pop-up de preencher a corrida não pausa mais a leitura das ofertas '
                      'na outra metade. No celular, enquanto ele cobre a 99, a leitura continua pausada, e com o teclado '
                      'aberto o print segue à vista acima dele.',
                ),
                _whatsNewItem(
                  icon: Icons.photo_library_rounded,
                  iconColor: Neon.cyan,
                  title: 'Pop-up de Corrida em Vidro, com os Prints (v1.5.97)',
                  description:
                      'O pop-up de preencher a corrida ganhou o visual do app, em vidro. Abaixo dele (no tablet, ao lado) '
                      'aparece o último print que o Amigão capturou: oferta lida ou tela com valor, no aceite e no fim. '
                      'Deslize ou use "Anterior" e "Mais novo" para trocar, e toque no print para ampliar. O botão '
                      'flutuante ficou 10% maior que o ícone dos apps no celular.',
                ),
                _whatsNewItem(
                  icon: Icons.verified_rounded,
                  iconColor: Neon.okGreen,
                  title: '99: Cancelamento, Início e Fim Mais Certos (v1.5.97)',
                  description:
                      'O aviso "corrida cancelada" sem autor só cancela a corrida aceita há até 3 min (era de outro '
                      'pedido e cancelava a corrida em andamento). O cancelamento desfeito à mão não volta mais do '
                      'outro aparelho; a corrida de R\$ 11,90 das 08:30 de 11/12 ficou sem ele. O início passa a ser '
                      'marcado quando o botão "Iniciar corrida" (ou "Iniciar com PIN") some e a viagem começa, e não '
                      'mais na chegada. O fim ignora o "Cobrar pagamento" que pisca no aceite e também vem da tela de '
                      'avaliação.',
                ),
                _whatsNewItem(
                  icon: Icons.schedule_rounded,
                  iconColor: Neon.amber,
                  title: 'Horário da Campanha da 99 (v1.5.96)',
                  description:
                      'A campanha da 99 ganhou horário de início e fim (padrão: o dia todo). Só contam as corridas dentro '
                      'dele, e a etiqueta e o bônus na tarja aparecem só nesse horário. Fora dele, o Início avisa '
                      '"começa às…" ou "encerrada às…".',
                ),
                _whatsNewItem(
                  icon: Icons.emoji_events_rounded,
                  iconColor: Neon.amber,
                  title: 'Campanhas da 99 e do inDrive (v1.5.95)',
                  description:
                      'Ajustes → Corridas. Campanha da 99 (Multiplica 99): ligue só no dia, informe as fases (corridas e '
                      '%), o teto e a finalização mínima. O Início mostra fase, corridas, bônus e a taxa de finalização '
                      '(em vermelho abaixo da mínima); a tarja da 99 mostra quanto a oferta rende a mais, e esse bônus '
                      'entra no R\$/km e no R\$/h. Campanha do inDrive: período, número de corridas e bônus; os cards '
                      'mostram "corrida 7/9 para bônus R\$ 36" e, batida a meta, o bônus entra na carteira no dia '
                      'seguinte. Fora do dia ou do período, nada aparece.',
                ),
                _whatsNewItem(
                  icon: Icons.check_circle_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Toque Longo Desmarca a Corrida Aceita (v1.5.94)',
                  description:
                      'Numa corrida aceita, o toque longo volta a oferecer "Desmarcar corrida aceita": tira o aceite, a '
                      'chegada, o início e o fim, e a corrida sai das concluídas e dos ganhos.',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Corrida da Uber das 06:38 Corrigida (v1.5.93)',
                  description:
                      'Com a sua autorização, a corrida da Uber de R\$ 17,08 de 10/12 ficou com início às 06:45 e fim '
                      'às 06:58, conforme o registro (o início das 06:40 era o toque que abriu o chat).',
                ),
                _whatsNewItem(
                  icon: Icons.touch_app_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Toque Longo Mais Enxuto e Início Falso Desfeito (v1.5.92)',
                  description:
                      'No toque longo do card saíram o GPS do embarque e do destino e o Street View, que já estão no '
                      'próprio card. Na Uber e '
                      'no inDrive, um toque que abre outra tela (como o chat com o passageiro) escondia o botão '
                      '"Iniciar" e virava embarque falso; agora, se o botão de início volta à tela, esse início é desfeito.',
                ),
                _whatsNewItem(
                  icon: Icons.cancel_rounded,
                  iconColor: Neon.okGreen,
                  title: 'inDrive: Cancelamento Logo Após o Aceite (v1.5.91)',
                  description:
                      'O aviso "viagem cancelada" que chega logo depois de aceitar era tomado como de outro pedido da '
                      'lista e ignorado; a corrida ficava aberta e depois era dada por concluída. Agora, quando a oferta '
                      'lida é a própria corrida aceita, o aviso cancela a corrida. A de R\$ 16,50 das 15:27 de 10/12 '
                      'ficou como cancelada por você.',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Histórico de 09 e 10/12 Corrigido (v1.5.90)',
                  description:
                      'Com a sua autorização: saiu o card duplicado da corrida da Gabrielly (inDrive R\$ 25, 10/12), que '
                      'ficou com início às 13:21 e fim às 13:32, e saiu o card falso da 99 de 09/12 às 14:33 (R\$ 11,50). '
                      'Os ganhos do inDrive de 10/12 batem com os da plataforma.',
                ),
                _whatsNewItem(
                  icon: Icons.flag_rounded,
                  iconColor: Neon.okGreen,
                  title: 'inDrive: Início Não Vira Mais Fim (v1.5.89)',
                  description:
                      'No inDrive, o toque em "Iniciar viagem" às vezes chegava como "Viagem concluída" e encerrava a '
                      'corrida no embarque; depois, a mesma corrida virava um segundo card e os ganhos do dia subiam. '
                      'Agora, se a tela "Aperte o cinto" aparece logo depois, a corrida volta a ficar em andamento, '
                      'iniciada na hora do toque.',
                ),
                _whatsNewItem(
                  icon: Icons.task_alt_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Aceite, Embarque e Fim Mais Confiáveis (v1.5.88)',
                  description:
                      'Aceite à mão (toque longo no card → "Marcar como corrida aceita") agora usa a hora da leitura da '
                      'oferta, a do relógio do card. No inDrive, o toque em "Navegar" não vira mais embarque, e o '
                      '"Estou aqui" sem outra corrida aceita não encerra a corrida em andamento. Na 99, um card tocado '
                      'durante uma corrida e não usado vale por até 90 min: depois disso não trava mais o aceite da '
                      'oferta seguinte.',
                ),
                _whatsNewItem(
                  icon: Icons.account_balance_wallet_rounded,
                  iconColor: Neon.lime,
                  title: 'Carteira do inDrive (v1.5.87)',
                  description:
                      'Informe uma vez o saldo da carteira do inDrive (Ajustes → Corridas → Carteira do inDrive). A cada '
                      'corrida concluída, o Amigão desconta a taxa de serviço (a do card, como 1%, ou a padrão). Quando uma '
                      'oferta deixaria o saldo negativo, a tarja avisa no pé; um toque no aviso abre o campo da recarga. '
                      'Com a corrida aceita, a notificação traz "Informar recarga". No Início, uma linha discreta mostra o '
                      'saldo nos dias com inDrive. Saldo e recargas valem nos dois aparelhos.',
                ),
                _whatsNewItem(
                  icon: Icons.timer_rounded,
                  iconColor: Neon.lime,
                  title: 'R\$/h Descontando Pausas de 20 min (v1.5.86)',
                  description:
                      'Ficar 20 minutos ou mais sem executar corrida conta como pausa, e o R\$/h de hoje não inclui esse '
                      'tempo. Ofertas só vistas, ou aceitas e não executadas, não contam como trabalho. Se você para e volta '
                      'a rodar, o dia mostra quantas sessões teve. '
                      'O botão de embarque no histórico também não quebra mais o texto em celulares estreitos.',
                ),
                _whatsNewItem(
                  icon: Icons.filter_list_rounded,
                  iconColor: Neon.cyan,
                  title: 'Filtros das Corridas numa Fileira Só (v1.5.84)',
                  description:
                      'À direita, abas deslizantes com o logo de cada app: Todos, Uber, 99 e inDrive (um toque troca). '
                      'À esquerda, "Filtros" abre os blocos coloridos por situação (Semáforo, Corrida e Duração), cada um '
                      'com seu ícone e quantos cards tem. No celular eles sobem numa gaveta; no tablet descem num painel '
                      'de vidro, e o cabeçalho inteiro fica numa linha só. Com um filtro ligado, o botão mostra o nome dele.',
                ),
                _whatsNewItem(
                  icon: Icons.face_retouching_natural_rounded,
                  iconColor: Neon.amber,
                  title: 'Ícone Novo do Amigão (v1.5.83)',
                  description:
                      'O motorista no volante agora é o ícone do aplicativo, a abertura do app e o botão flutuante. '
                      'As notificações ganharam um volante próprio no lugar do ícone genérico.',
                ),
                _whatsNewItem(
                  icon: Icons.tune_rounded,
                  iconColor: Neon.cyan,
                  title: 'Corridas com Filtros em Gaveta (v1.5.83)',
                  description:
                      'As duas fileiras de filtros viraram um botão "Filtros": a gaveta separa Aplicativo e Situação, '
                      'mostra quantos cards cada um tem e o rodapé diz "Ver N cards". Os filtros ligados ficam acima da '
                      'lista e saem com um toque. No topo ficam o "+" e o ⋯ (backup, selecionar e limpar). O menu do '
                      'toque longo segue o padrão das gavetas, e a dica dele aparece só até você tocar em "Entendi".',
                ),
                _whatsNewItem(
                  icon: Icons.insights_rounded,
                  iconColor: Neon.lime,
                  title: 'Assistente: Chat | Relatório (v1.5.83)',
                  description:
                      'O relatório do turno ganhou o próprio segmento no Assistente: ganho do dia, R\$ por hora '
                      'trabalhada, corridas, custos e lucro, com gráficos e setas para ver outros dias. Um toque em '
                      '"Perguntar ao Assistente" leva o dia para o chat. A escolha da IA também abre em gaveta. O R\$/h '
                      'do cartão Hoje, no Início, passou a usar a mesma conta do relatório.',
                ),
                _whatsNewItem(
                  icon: Icons.sync_rounded,
                  iconColor: Neon.cyan,
                  title: 'Histórico em Tempo Real Entre os Aparelhos (v1.5.82)',
                  description:
                      'Cada card gravado, editado ou excluído num aparelho aparece no outro em segundos — só o que '
                      'mudou vai, não o histórico inteiro. Fora de alcance, as mudanças ficam guardadas e saem quando os '
                      'aparelhos se encontram (e ao ligar o serviço há uma conferência completa). O botão "Sincronizar '
                      'tudo agora" saiu: em Ajustes → Modo de trabalho fica só o status ("Em dia com o SM-T505 • último '
                      'envio às 14:32"). O bairro dos Correios também passa de um aparelho ao outro.',
                ),
                _whatsNewItem(
                  icon: Icons.traffic_rounded,
                  iconColor: Neon.lime,
                  title: 'Semáforo Mais Limpo (v1.5.81)',
                  description:
                      'Geral | Uber | 99 | inDrive em segmentos no topo. No Geral ficam à vista o ajuste de R\$/hora e o '
                      'tempo da tarja; cores, tamanho das letras, destaque das áreas de risco, popup "Sem corridas" e '
                      'o comparativo abrem em gavetas. Taxa e tempo de embarque do inDrive aparecem uma vez só, no '
                      'segmento inDrive; marcadores de corrida em gaveta em cada app. A legenda das cores fica no ⓘ. '
                      'Sem botões de salvar: tudo grava na hora. Botões − e + maiores.',
                ),
                _whatsNewItem(
                  icon: Icons.palette_rounded,
                  iconColor: Neon.amber,
                  title: 'Tema Areia Nobre (v1.5.80)',
                  description: 'Novo tema em Ajustes → Tema: fundo areia, cartões marfim, destaques em ouro velho e '
                      'azul-petróleo, roxo em tom ameixa e texto carvão. Todas as cores com bom contraste para ler '
                      'no sol; as cores do semáforo continuam as mesmas.',
                ),
                _whatsNewItem(
                  icon: Icons.space_dashboard_rounded,
                  iconColor: Neon.cyan,
                  title: 'Abas Reorganizadas: Início, Corridas, Semáforo, Assistente e Ajustes (v1.5.79)',
                  description:
                      'Início: painel do dia em cartões (tarja ligada, leitura, ganhos e R\$/h de hoje, lidas/boas/'
                      'ruins, analisar print e Assistente); cada cartão leva à tela completa. Corridas: o histórico. '
                      'Semáforo: "Parâmetros | Áreas de risco" no topo (a antiga aba Mapas entrou aqui). Ajustes: '
                      'lista agrupada com busca ("waze", "backup", "tema"…) que leva direto a qualquer ajuste ou '
                      'função; cada item abre sua página sem sumir a barra de abas, e tudo grava na hora.',
                ),
                _whatsNewItem(
                  icon: Icons.auto_awesome_rounded,
                  iconColor: Neon.purple,
                  title: 'Visual Novo: Vidro, Fonte Inter e Movimento com Mola (v1.5.78)',
                  description: 'O app ganhou um visual moderno e limpo: fonte Inter, cartões de vidro fosco com cantos '
                      'arredondados contínuos, barra de abas flutuante, toques que encolhem com mola e rolagem com '
                      'elástico. Telas de carregando, vazio e erro agora são iguais em todo o app (com "Tentar de novo"), '
                      'e a gaveta de endereços do GPS sobe da base no novo padrão. Primeira etapa da nova organização '
                      'das abas.',
                ),
                _whatsNewItem(
                  icon: Icons.explore_rounded,
                  iconColor: Neon.cyan,
                  title: 'São Paulo: Zona Depois do Bairro (v1.5.77)',
                  description:
                      'Em São Paulo, o bairro dos Correios vem com a zona, pelo CEP: "Parada Inglesa – Zona Norte, SP", '
                      '"Capão Redondo – Zona Sul, SP", "Centro" para o 01. Na tarja e no card do histórico.',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.amber,
                  title: 'Bairro dos Correios Gravado no Card (v1.5.76)',
                  description:
                      'O bairro corrigido pela base de CEP dos Correios, o mesmo do topo da tarja, também fica no card do '
                      'histórico, embaixo de cada endereço: "📮 Correios: Jardim Paraíso ⚠ bairro diferente". Em âmbar quando '
                      'a plataforma mostrou outro bairro. Vai junto para o outro aparelho na sincronização.',
                ),
                _whatsNewItem(
                  icon: Icons.markunread_mailbox_rounded,
                  iconColor: Neon.amber,
                  title: 'Bairro dos Correios no Topo da Tarja (v1.5.75)',
                  description:
                      'A tarja mostra no topo o bairro do embarque e do destino pela base de CEP dos Correios: '
                      '"📮 Emb. Jardim Paraíso ⚠ • Dest. Bananal". O ⚠ avisa que a plataforma mostrou outro bairro (ex.: a Uber '
                      'pôs "Taboão" na Av. Silvestre Pires de Freitas, que para os Correios é Jardim Paraíso). Usa o número da '
                      'casa nas avenidas que cortam vários bairros e o CEP quando ele vem no endereço. A rua consultada fica '
                      'guardada no aparelho: na próxima vez sai na hora, mesmo sem internet.',
                ),
                _whatsNewItem(
                  icon: Icons.person_search_rounded,
                  iconColor: Neon.cyan,
                  title: 'Uber: Nome do Passageiro pelo "Encontro com" (v1.5.73)',
                  description:
                      'Como antes: na Uber, o nome do passageiro vai para o card pelo "Encontro com <nome>" (ou no início '
                      'da corrida). A leitura pelo painel da viagem, testada na v1.5.72, foi retirada.',
                ),
                _whatsNewItem(
                  icon: Icons.notifications_active_rounded,
                  iconColor: Neon.lime,
                  title: 'Nº de Corridas do Passageiro na Notificação (v1.5.71)',
                  description:
                      'A caixa da nota nas notificações (oferta lida e corrida aceita) mostra também quantas corridas o '
                      'passageiro já fez: "4,91 • 438", "+999" ou "novo". Em Configurações → Notificações com mapa dá para '
                      'desligar neste aparelho ou nos dois.',
                ),
                _whatsNewItem(
                  icon: Icons.flag_rounded,
                  iconColor: Neon.amber,
                  title: 'Marcadores Ajustados: 99, inDrive e Todas as Categorias (v1.5.70)',
                  description:
                      'Combinado com o motorista em 09/12 e aplicado sozinho nos dois aparelhos (e no Padrão): na 99, o '
                      'início é pelo PIN ("Cheguei no embarque" aparece ainda na aproximação e marcava cedo) e o fim é '
                      'quando o botão "Finalizar corrida"/"Cobrar pagamento" some ao deslizar (ele aparece antes do fim e '
                      'fechava a corrida errada). Na inDrive, o fim também vale pela avaliação sem título ("Comentários" '
                      '+ "Enviar"). Início e fim passam a reconhecer as categorias conhecidas: na Uber, UberX, Priority, '
                      'Comfort, Black, Flash, Moto, Bag, Juntos, XL, Green e Elétrico (e "Coletar pagamento"); na 99, '
                      'Pop, Plus, Comfort, Black, Top, Electric, Moto e Entrega.',
                ),
                _whatsNewItem(
                  icon: Icons.person_search_rounded,
                  iconColor: Neon.lime,
                  title: 'Nome do Passageiro no Histórico (v1.5.69)',
                  description:
                      'No card do Histórico, o nome do passageiro aparece antes da nota e do nº de corridas — ex.: '
                      '"Passageiro: Karen ★ 4.9 · 438 corridas" — para achar o card mais rápido. Vale para os nomes '
                      'lidos no PIN da 99, no "Encontro com" da Uber e, agora, na tela da corrida da inDrive. O nº de '
                      'corridas do passageiro, que não chegava ao Histórico, também passa a aparecer.',
                ),
                _whatsNewItem(
                  icon: Icons.edit_note_rounded,
                  iconColor: Neon.cyan,
                  title: 'Corrida Não Lida Vira Card a Preencher (v1.5.68)',
                  description:
                      'Quando o Amigão vê o aceite de uma corrida cuja oferta não leu (encadeada na 99 ou na Uber com '
                      'passageiro a bordo, tela "Cancelar viagem" da inDrive sem valor), ou vê uma corrida começar sem '
                      'ter visto o aceite, ele cria o card vazio em vez de perder a corrida. Um pop-up pede valor, '
                      'distância percorrida e tempo total — agora ou "Depois". No fim da corrida, se ainda faltar algo, '
                      'ele volta uma vez com o tempo já calculado pelo início e pelo fim: só faltam valor e distância. '
                      '"Excluir" apaga o card se não houve viagem.',
                ),
                _whatsNewItem(
                  icon: Icons.sync_rounded,
                  iconColor: Neon.lime,
                  title: 'Sincronismo Automático ao Salvar (v1.5.68)',
                  description:
                      'Salvou um card, uma configuração, um marcador, um mapa ou excluiu cards? Em 3 segundos o outro '
                      'aparelho recebe, sem apertar "Sincronizar tudo". Corrida concluída vai para o histórico do outro '
                      'aparelho sozinha (90 s depois do fim, para a tela final completar o valor); fora de alcance, '
                      'tenta de novo a cada 2 min.',
                ),
                _whatsNewItem(
                  icon: Icons.star_rounded,
                  iconColor: Neon.amber,
                  title: 'Corridas do Passageiro na Tarja (v1.5.68)',
                  description:
                      'Semáforo → Tamanho das Letras da Tarja: liga ou desliga o nº de corridas do passageiro ao lado '
                      'da nota ("★ 4,91 • 438 corridas") e ajusta o tamanho da letra da nota, como nos outros campos. '
                      'Se não couber na linha, as corridas descem para a linha de baixo.',
                ),
                _whatsNewItem(
                  icon: Icons.notifications_active_rounded,
                  iconColor: Neon.lime,
                  title: 'Notificações com Mapa: Ligar ou Desligar (v1.5.68)',
                  description:
                      'Configurações → Notificações com Mapa: liga ou desliga as notificações da oferta lida e da '
                      'corrida aceita, com os botões do mapa do embarque e do destino. Escolha se vale só neste '
                      'aparelho ou nos dois.',
                ),
                _whatsNewItem(
                  icon: Icons.map_rounded,
                  iconColor: Neon.magenta,
                  title: 'Compartilhar e Restaurar Mapas (v1.5.68)',
                  description:
                      'Backup → "COMPARTILHAR MAPAS" gera um arquivo só com os seus mapas (WhatsApp, e-mail, Drive). '
                      'Quem recebe toca em "RESTAURAR MAPAS": os mapas são somados aos dele, sem apagar nada.',
                ),
                _whatsNewItem(
                  icon: Icons.post_add_rounded,
                  iconColor: Neon.cyan,
                  title: 'Card Manual Mais Simples (v1.5.68)',
                  description:
                      'Para criar um card à mão, só são obrigatórios o valor, a distância percorrida e o tempo total. '
                      'O trecho até o embarque e o resto ficam opcionais.',
                ),
                _whatsNewItem(
                  icon: Icons.rule_rounded,
                  iconColor: Neon.amber,
                  title: 'Marcadores: Salvar Grava Todas as Abas (v1.5.67)',
                  description:
                      'Editou os marcadores de uma plataforma e trocou de aba? O botão agora mostra quais ficaram sem '
                      'salvar, ex.: "SALVAR MARCADORES (inDrive e 99)", e grava todas de uma vez. Antes, só a aba aberta '
                      'era gravada e a outra edição se perdia. E o Semáforo aberto passa a mostrar sozinho o que chega '
                      'do outro aparelho na sincronização.',
                ),
                _whatsNewItem(
                  icon: Icons.keyboard_rounded,
                  iconColor: Neon.cyan,
                  title: 'Datas e Horas Digitadas no Card (v1.5.66)',
                  description:
                      'Ao editar ou criar um card, aceite, embarque e fim agora são digitados: dia/mês/ano, hora e '
                      'minuto, sem calendário nem relógio. Etapa vazia abre com o dia do card (hoje, num card de '
                      'hoje) e a hora de agora: é só confirmar ou ajustar. Tocar num campo seleciona o que está nele, '
                      'e a hora passa sozinha para os minutos.',
                ),
                _whatsNewItem(
                  icon: Icons.event_busy_rounded,
                  iconColor: const Color(0xFFF87171),
                  title: 'Excluir Tudo de Antes de Hoje (v1.5.66)',
                  description:
                      'Na seleção do Histórico, o novo atalho "Tudo antes de hoje" marca também as corridas aceitas, '
                      'bônus e cards manuais dos dias anteriores ("Ofertas antes de hoje" continua deixando as '
                      'corridas). Depois de excluir, o app já sincroniza: o outro aparelho apaga os mesmos cards na '
                      'hora, sem esperar o fim da próxima corrida.',
                ),
                _whatsNewItem(
                  icon: Icons.checklist_rounded,
                  iconColor: Neon.amber,
                  title: 'Histórico: Excluir Vários de Uma Vez (v1.5.65)',
                  description: 'No Histórico, toque no ícone de lista ao lado da lixeira (ou toque longo num card → '
                      '"Selecionar Vários") e marque os cards. O atalho "Ofertas antes de hoje" marca todas as '
                      'ofertas não aceitas dos dias anteriores; corridas aceitas, bônus e cards manuais ficam. '
                      'Confirme em EXCLUIR; o outro aparelho apaga os mesmos cards ao sincronizar.',
                ),
                _whatsNewItem(
                  icon: Icons.directions_car_rounded,
                  iconColor: Neon.lime,
                  title: 'Uber: Corrida Aceita sem Oferta Lida (v1.5.65)',
                  description:
                      'Quando a Uber volta de minimizada e o "Aceitar" é tocado antes de o Amigão ler a oferta, '
                      'o toque agora espera a Uber confirmar a viagem ("Encontro com…") e cria o card da corrida, '
                      'com os trechos de embarque e viagem lidos da tela. O valor vem do aumento dos ganhos do dia '
                      'quando a corrida termina. O horário do toque passou a ser o real, mesmo com a leitura ocupada.',
                ),
                _whatsNewItem(
                  icon: Icons.percent_rounded,
                  iconColor: const Color(0xFF76BC21),
                  title: 'Taxa da inDrive com Ajuste Fino (v1.5.65)',
                  description:
                      'Em Configurações, abaixo do controle deslizante da taxa da inDrive, há botões de −0,05, '
                      '−0,01, +0,01 e +0,05 e o "Voltar ao padrão" (12,81%), para acertar o valor sem depender '
                      'do arraste.',
                ),
                _whatsNewItem(
                  icon: Icons.format_size_rounded,
                  iconColor: Neon.cyan,
                  title: 'Tamanho das Letras da Tarja (v1.5.64)',
                  description:
                      'Em Semáforo → Geral, deslize para aumentar a fonte do R\$/km e da linha de baixo da tarja '
                      '(distância total, tempo e valor da corrida). O padrão continua como era; vale só no aparelho '
                      'onde você ajustar, e se o R\$/km grande não couber ao lado do R\$/h, ele desce uma linha.',
                ),
                _whatsNewItem(
                  icon: Icons.sync_rounded,
                  iconColor: Neon.cyan,
                  title: 'Sincronização: Vale a Alteração Mais Recente (v1.5.63)',
                  description:
                      'Entre tablet e celular vale a versão do card alterada por último, em qualquer aparelho — '
                      'leitura automática ou correção sua. O que só o outro aparelho tem (ex.: o fim da corrida) '
                      'é completado sem se perder. Aceite desmarcado de propósito não volta.',
                ),
                _whatsNewItem(
                  icon: Icons.brightness_auto_rounded,
                  iconColor: Neon.cyan,
                  title: 'Tema do Sistema (v1.5.61)',
                  description:
                      'Em Configurações → Aparência, o novo tema "Sistema" segue o aparelho: Claro de dia e Escuro '
                      'quando o modo escuro está ligado, trocando na hora. É o padrão em instalações novas; '
                      'quem já usava o app continua com o tema que tinha.',
                ),
                _whatsNewItem(
                  icon: Icons.directions_car_rounded,
                  iconColor: Neon.cyan,
                  title: 'Tempo Real Conta do Deslocamento ao Embarque (v1.5.60)',
                  description:
                      'Em todas as plataformas, a corrida começa a contar quando você parte para o embarque: no aceite '
                      'ou, se aceitou durante outra corrida, no fim da anterior. A duração real do card, o R\$/hora real e '
                      'as horas em corrida do relatório usam esse início, sem contar duas vezes o mesmo tempo. '
                      'O marcador "Início" agora se chama "Embarque" (passageiro a bordo) e continua valendo como estava.',
                ),
                _whatsNewItem(
                  icon: Icons.call_missed_outgoing_rounded,
                  iconColor: Neon.amber,
                  title: 'inDrive: Contraproposta Que Não Veio (v1.5.60)',
                  description:
                      'Quando a tela da corrida de fato ("Cancelar viagem") aparece, as contrapropostas aceitas antes '
                      'que o passageiro não pegou ficam marcadas "Contraproposta não veio": continuam aceitas, mas não '
                      'recebem embarque nem fim de outra corrida. E "Cancelar viagem" durante a viagem não cria card novo.',
                ),
                _whatsNewItem(
                  icon: Icons.tab_rounded,
                  iconColor: Neon.amber,
                  title: 'Marcadores na Aba de Cada Plataforma (v1.5.58)',
                  description:
                      'No Semáforo, a aba da 99 mostra só os marcadores da 99, a da Uber só os da Uber e a da inDrive '
                      'só os da inDrive. A aba Geral não tem marcadores. Salvar numa aba não mexe nas outras plataformas.',
                ),
                _whatsNewItem(
                  icon: Icons.rule_rounded,
                  iconColor: Neon.amber,
                  title: 'Marcadores de Corrida no Semáforo (v1.5.57)',
                  description:
                      'Na aba Semáforo, o card "Marcadores de Corrida" define o que marca o aceite, o início e o fim '
                      'da corrida na 99, na Uber e na inDrive. Cada etapa tem 1º e 2º teste, e qualquer um dos dois marca. '
                      'Escreva a frase que aparece na tela: "ou" vale como alternativa e "+" exige as duas '
                      '(ex.: "Aguardando passageiro + Nota do passageiro"). Depois escolha onde ela aparece '
                      '(parte superior, centro, parte inferior ou qualquer lugar) e o tipo: aparece na tela, '
                      'toque no botão ou some da tela. Os campos já vêm com as regras de hoje, e o botão '
                      '"Padrão" volta a elas.',
                ),
                _whatsNewItem(
                  icon: Icons.touch_app_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Aceite da Uber na Hora do Toque (v1.5.57)',
                  description: 'Ao tocar em "Aceitar" ou "Tenho interesse", o card já fica aceito com a hora do toque. '
                      'O aceite é desfeito se chegar outra oferta da Uber ou outro toque antes da confirmação, '
                      'ou se passarem 30 minutos sem sinal da corrida. Na 99, a corrida emendada (aceita durante outra) '
                      'ganha o início quando a anterior termina.',
                ),
                _whatsNewItem(
                  icon: Icons.people_alt_rounded,
                  iconColor: Neon.cyan,
                  title: 'Nº de Corridas do Passageiro Agora em Configurações (v1.5.57)',
                  description:
                      'O ajuste vale para todas as plataformas, por isso saiu do Semáforo e foi para a aba Configurações, '
                      'logo abaixo de Aparência.',
                ),
                _whatsNewItem(
                  icon: Icons.videocam_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Câmera de Segurança Gravando de Verdade (v1.5.56)',
                  description:
                      'O botão "Câmera de segurança" não gravava nada. Agora ele grava a câmera frontal com som, '
                      'em trechos de 10 minutos, na pasta Filmes/amigão/CameraSeguranca. Quando a pasta passa de 8 GB, '
                      'os trechos mais antigos são apagados. Enquanto grava, fica só uma notificação discreta, '
                      '"Amigão — Proteção ativa", e o Android mostra o pontinho verde de câmera em uso.',
                ),
                _whatsNewItem(
                  icon: Icons.people_alt_rounded,
                  iconColor: Neon.cyan,
                  title: 'Nº de Corridas do Passageiro no Histórico (v1.5.56)',
                  description:
                      'O card do histórico mostra ao lado da nota quantas corridas o passageiro tem, ou "passageiro novo". '
                      'Na aba Configurações você escolhe se quer ver essa informação.',
                ),
                _whatsNewItem(
                  icon: Icons.location_on_rounded,
                  iconColor: Neon.cyan,
                  title: 'Destino da Uber Sem Avisos Colados (v1.5.55)',
                  description:
                      'Nas ofertas da fila do aeroporto, o aviso "Ganhe acesso prioritário à fila" era lido como parte do '
                      'endereço de destino. Esse aviso e o "Viagem longa (mais de 45 min)" agora ficam de fora.',
                ),
                _whatsNewItem(
                  icon: Icons.verified_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Corrida da Uber Só Conta Quando a Uber Confirma (v1.5.54)',
                  description:
                      'Tocar em "Aceitar" ou "Tenho interesse" não garante a viagem: a Uber pode dá-la a outro motorista. '
                      'Agora o toque fica em espera e só vira corrida aceita quando a Uber confirma — tela "Encontro com", '
                      'navegação até o passageiro, chegada ou PIN/Iniciar. Se chegar outra oferta antes, o toque é descartado. '
                      '"Tenho interesse" (fila do aeroporto e Radar de Viagens) passa a ser reconhecido, e os ganhos do dia '
                      'resgatam uma corrida tocada cuja confirmação não foi vista. O histórico também passa a sincronizar '
                      'sozinho entre tablet e celular 90 segundos após cada corrida concluída ou cancelada.',
                ),
                _whatsNewItem(
                  icon: Icons.bubble_chart_rounded,
                  iconColor: Neon.lime,
                  title: 'Botão Flutuante do Tamanho do Ícone (v1.5.53)',
                  description:
                      'O botão redondo do Amigão agora fica 5% menor que o ícone de aplicativo do próprio aparelho. '
                      'No tablet, que usa ícones maiores, ele deixa de ficar gigante.',
                ),
                _whatsNewItem(
                  icon: Icons.cleaning_services_rounded,
                  iconColor: Neon.cyan,
                  title: 'Histórico Mais Enxuto (v1.5.52)',
                  description:
                      'Limpeza do código da tela de Histórico: sai a rotina de sincronização que já não era usada '
                      '(a sincronização fica em Configurações). Os botões de adicionar card e de backup aparecem sempre.',
                ),
                _whatsNewItem(
                  icon: Icons.warning_amber_rounded,
                  iconColor: Neon.purple,
                  title: 'Área de Risco com Contorno na Cor da Corrida e Botão Redondo (v1.5.51)',
                  description:
                      '"Local indesejado" passa a se chamar "Área de Risco". Com o destaque "Fundo Roxo", a tarja da área de risco ganha '
                      'um contorno na cor da corrida: vermelho se ela é ruim, amarelo se é de atenção e verde se é boa. '
                      'O botão flutuante do Amigão agora é redondo, com o rosto do Amigão e contorno verde-limão, e o tamanho acompanha a tela do aparelho.',
                ),
                _whatsNewItem(
                  icon: Icons.speed_rounded,
                  iconColor: Neon.lime,
                  title: 'R\$/Hora Real nas Corridas Concluídas e Botão com o Ícone (v1.5.50)',
                  description:
                      'Ao concluir uma corrida, o card do histórico mostra ao lado do R\$/hora inicial o R\$/hora real, pelo tempo '
                      'que ela levou: o dobro do tempo previsto dá metade do valor; metade do tempo, o dobro (verde se subiu, vermelho se caiu). '
                      '"Corridas realizadas" passa a se chamar "corridas concluídas" no filtro, nos relatórios e no Assistente, que entende os dois termos. '
                      'O botão flutuante do Amigão agora é o ícone do app.',
                ),
                _whatsNewItem(
                  icon: Icons.face_retouching_natural,
                  iconColor: Neon.cyan,
                  title: 'Novo Ícone e Nome Amigão em Tudo (v1.5.49)',
                  description:
                      'O ícone do app e a tela de abertura agora mostram o Amigão. Os prints e vídeos das corridas passam a ser '
                      'salvos na pasta Pictures/amigão (e Movies/amigão) em vez de CoPilot; os prints antigos continuam na pasta antiga.',
                ),
                _whatsNewItem(
                  icon: Icons.navigation_outlined,
                  iconColor: Neon.cyan,
                  title: 'Coordenada da Navegação no Tablet com Android 13+ (v1.5.48–49)',
                  description:
                      'Ao tocar em "Navegar" na Uber/99/inDrive do tablet, a coordenada exata que o app manda ao Maps vai ao '
                      'celular e abre no GPS escolhido nas Configurações. Antes isso só funcionava no tablet com Android 12: do 13 '
                      'em diante o sistema esconde a coordenada no log, e agora o Amigão a lê no registro de aberturas do sistema '
                      '(liberado uma vez pelo adb). Sem popup de endereços e sem botão flutuante.',
                ),
                _whatsNewItem(
                  icon: Icons.price_check,
                  iconColor: Neon.cyan,
                  title: '99: Valor Certo no "Negocia" e Leitura na Tela Dividida em 3 (v1.5.47)',
                  description:
                      'No card "Negocia" da 99, o Amigão pegava a contraproposta mais alta (+10% ou +15%) no lugar do valor da '
                      'corrida — agora vale o "Aceitar por R\$ X". No tablet com 3 apps na tela, o card da Uber por cima da 99 e o '
                      'histórico do próprio Amigão não viram mais "oferta da 99", e ícones lidos como "9" ou "O" na frente do tempo '
                      '("99 min", "O3 min") não fazem mais a oferta ser descartada. Os km lidos também são conferidos com o R\$/km do card.',
                ),
                _whatsNewItem(
                  icon: Icons.visibility_outlined,
                  iconColor: Neon.cyan,
                  title: 'Card da Uber Lido no Android 14+ (v1.5.45–46)',
                  description:
                      'Na Uber mais nova, o card da oferta fica escondido dos serviços de acessibilidade comuns a partir do Android 14 '
                      '(no tablet com Android 12 não acontecia). O Amigão agora se declara ferramenta de acessibilidade e volta a '
                      'enxergar o card (v1.5.46 tira os registros de depuração extras, que enchiam o log do aparelho). Valores como "R\$ 47,07" e "17.8 km", que vêm com um espaço especial, também passam a ser lidos.',
                ),
                _whatsNewItem(
                  icon: Icons.bug_report_outlined,
                  iconColor: Neon.cyan,
                  title: 'Diagnóstico da Leitura da Uber (v1.5.42–44)',
                  description:
                      'Quando uma tela da Uber com valor, km e minutos não vira tarja, o registro de diagnóstico guarda o motivo e os '
                      'textos lidos, para descobrir por que o card não foi reconhecido. Textos do card lidos no primeiro instante '
                      'não se perdem mais quando a janela da Uber está em transição (v1.5.43). Quando a Uber não mostra nenhum texto, o '
                      'diagnóstico lista todas as janelas da tela (v1.5.44).',
                ),
                _whatsNewItem(
                  icon: Icons.signpost_outlined,
                  iconColor: Neon.cyan,
                  title: 'Logradouro & Bairro & Município em Cada Rua do Mapa (v1.5.40)',
                  description:
                      'Ao ler as ruas do contorno (botão IA), cada linha vem com o bairro real dela: "Rua X & Jardim Hebron & '
                      'São Paulo". Rodando a IA de novo num mapa que você já tinha, as ruas ganham o bairro e mantêm a condição de '
                      'número e o nome exato que você configurou. O bairro também pode ser digitado ao adicionar ou editar uma rua. '
                      'Na lista, o bairro aparece entre o logradouro e o município (v1.5.41).',
                ),
                _whatsNewItem(
                  icon: Icons.theater_comedy_outlined,
                  iconColor: Neon.amber,
                  title: 'Bairros Reais e Nomes Fictícios nos Mapas (v1.5.39)',
                  description:
                      'Em cada mapa, acima das ruas, há uma linha de nomes fictícios dados pela plataforma (ex.: o Jardim Hebron '
                      'informado como Tremembé ou Jaçanã) e outra com os bairros reais, capturados pela IA junto com as ruas. '
                      'A rua do mapa sobe tarja roxa com um desses bairros na oferta, ou sem bairro; com outro bairro é só '
                      'coincidência de nome. O município continua valendo como antes.',
                ),
                _whatsNewItem(
                  icon: Icons.flag_outlined,
                  iconColor: Neon.lime,
                  title: 'Modo Destino da Uber Não Sobe Tarja (v1.5.38)',
                  description:
                      'Com o Modo Destino ligado, a tela inicial da Uber navega até o seu destino e mostra o ganho do dia no topo. '
                      'O Amigão lia isso como oferta (ex.: R\$ 32,08 a cada meio minuto). Agora só a oferta de verdade, com o botão '
                      'Aceitar, sobe tarja nesse modo.',
                ),
                _whatsNewItem(
                  icon: Icons.fact_check_outlined,
                  iconColor: Neon.lilac,
                  title:
                      'Tarja Roxa Sem Confundir Bairro, Valor ou Avenida; Lista da 99; Corrida em Dinheiro; Pedágio (v1.5.37)',
                  description:
                      'A tarja roxa não confunde mais a rua com um bairro de mesmo nome (Vila São João Batista, Chácara Santa Fé), '
                      'com o valor da corrida (R\$19,20 não é a Rua 19) nem Rua com Avenida (Rua da Paz ≠ Avenida da Paz). '
                      'Na lista "Solicitações" da 99, o Amigão lê só o card inteiro: do valor até o botão Escolher, com o embarque '
                      'e a viagem dele. A corrida da 99 em dinheiro ("Cobrar pagamento") agora finaliza sozinha, com o valor de "Seus '
                      'ganhos". Nos cards do inDrive, edite a corrida para lançar o pedágio: ele sai do líquido; o bruto não muda.',
                ),
                _whatsNewItem(
                  icon: Icons.bug_report_outlined,
                  iconColor: Neon.lime,
                  title: 'Navegação da Uber/99/inDrive Chega ao Celular e Botão Amigão Sempre à Mão (v1.5.36)',
                  description:
                      'O Android escondia do Amigão o nome dos apps de corrida, e a navegação que a Uber abriu no Maps era '
                      'descartada. Agora ela é reconhecida e vai ao GPS do celular. O botão flutuante Amigão aparece sempre que '
                      'a tela do Amigão não está à vista, inclusive depois de fechá-lo nos recentes ou de o sistema encerrá-lo '
                      'por falta de memória. Para fechar o botão, arraste-o até o canto inferior direito.',
                ),
                _whatsNewItem(
                  icon: Icons.navigation_rounded,
                  iconColor: Neon.cyan,
                  title: 'Navegação do App da Corrida Vai Exata ao Celular (v1.5.35)',
                  description:
                      'Com os apps de corrida no tablet, ao tocar em navegar na 99, Uber ou inDrive o Amigão pega a coordenada '
                      'exata que o app mandou ao Maps e abre o GPS do celular nela (na multimídia, pelo Android Auto). '
                      'Com isso saem do tablet o botão 📍 GPS e o popup de endereços no celular. Precisa liberar uma vez, '
                      'pelo PC, a leitura do registro do sistema no tablet; sem ela, o tablet segue com o botão e o popup.',
                ),
                _whatsNewItem(
                  icon: Icons.pan_tool_rounded,
                  iconColor: Neon.lime,
                  title: 'Fechar o Amigão Arrastando para o Canto (v1.5.34)',
                  description:
                      'Arraste o botão flutuante Amigão para o canto inferior direito da tela para fechá-lo. Ele só volta quando você sair do app de novo.',
                ),
                _whatsNewItem(
                  icon: Icons.photo_camera_outlined,
                  iconColor: Neon.lime,
                  title: 'Prints Só da Oferta com a Tarja, Relatório do Turno e Fechar o Amigão (v1.5.33)',
                  description:
                      'Os prints voltam a ser só do momento da oferta: o card com a tarja do Amigão por cima, nas três '
                      'plataformas. Telas de rota e navegação da 99 não geram mais print. No Assistente, a sugestão "Quanto '
                      'fiz bruto de ontem às {hora} até agora?" pergunta a hora e traz o relatório do turno que vira a noite, '
                      'por plataforma. O botão flutuante Amigão ganhou um ✕: fechado, só volta na próxima vez que você sair do app.',
                ),
                _whatsNewItem(
                  icon: Icons.devices_rounded,
                  iconColor: Neon.lime,
                  title: 'Modo de Trabalho: Um Ajuste para Celular e Tablet (v1.5.32)',
                  description:
                      'Em Configurações, escolha na lista como os aparelhos trabalham: Só este aparelho; Celular → Tablet '
                      '(sem multimídia); Tablet → Celular (com ou sem multimídia); ou Tablet + Celular + multimídia. Cada aparelho '
                      'sabe sozinho se manda os endereços, se mostra o ponteiro 📍 e onde abre o Street View. O modo vai na hora '
                      'para o outro aparelho, e no que não é o mestre as opções aparecem acinzentadas (com "Alterar aqui"). '
                      'Os botões de mapa abrem o Street View ou a Rota até o endereço — pareados, sempre no outro aparelho (tela cheia no celular, pop-up no tablet). No modo "Só este aparelho", as '
                      'opções de conexão e a sincronização ficam escondidas.',
                ),
                _whatsNewItem(
                  icon: Icons.location_searching_rounded,
                  iconColor: Neon.lilac,
                  title: 'Tarja Roxa Reconhece Endereço Quebrado em Linhas (v1.5.31)',
                  description:
                      'Quando a leitura da tela parte o endereço em duas linhas ("Rua Leovergília Rodrigues da" / "Conceição, 331"), '
                      'a rua do mapa agora é reconhecida. Também valem abreviações (R., Av., Jd.), o nome sem "Rua" na frente e uma letra trocada. '
                      'O município da regra só barra quando a oferta cita outra cidade (o inDrive nem sempre mostra a cidade).',
                ),
                _whatsNewItem(
                  icon: Icons.sync_rounded,
                  iconColor: Neon.cyan,
                  title: 'Mapas Sincronizados Aparecem na Hora (v1.5.30)',
                  description:
                      'Com a aba Mapas aberta, o que chega pelo "Sincronizar tudo" aparece em até 3 segundos (antes a tela seguia com '
                      'os mapas antigos e podia salvá-los por cima dos sincronizados). Os mapas ficam na ordem em que foram criados, '
                      'igual nos dois aparelhos.',
                ),
                _whatsNewItem(
                  icon: Icons.travel_explore_rounded,
                  iconColor: Neon.cyan,
                  title: 'Mapas: Ruas do Contorno pelo Localizador do Google (v1.5.29)',
                  description:
                      'O botão IA dos mapas passa o contorno ponto a ponto no localizador de endereços do próprio Android '
                      '(dados do Google, os mesmos nomes das ofertas da 99 e da Uber) e guarda só as ruas cujos endereços ficam dentro dele. '
                      'Não depende mais dos servidores do OpenStreetMap (que ficam só de reserva) e o Gemini não adivinha mais ruas.',
                ),
                _whatsNewItem(
                  icon: Icons.map_rounded,
                  iconColor: Neon.cyan,
                  title: 'Mapas: Ruas Reais do Contorno e Edições Sincronizadas (v1.5.28)',
                  description:
                      'O botão IA dos mapas agora lê as ruas que estão de verdade dentro do contorno, direto do OpenStreetMap, '
                      'com o município certo (antes o Gemini adivinhava pelos números das coordenadas e trazia ruas de outro bairro). '
                      'Sem conexão com o OpenStreetMap, a lista do Gemini aparece como estimativa para conferir. '
                      'No "Sincronizar tudo", o mapa editado (nome, contorno ou ruas) chega ao outro aparelho — vale a edição mais recente.',
                ),
                _whatsNewItem(
                  icon: Icons.card_giftcard_rounded,
                  iconColor: Neon.lime,
                  title: 'Recompensas da 99 de Volta no Total do Dia (v1.5.27)',
                  description:
                      'Ao abrir a Central de ganhos da 99, o "Inclui R\$ X em recompensas" volta a virar o card de recompensas do dia, '
                      'só com o que falta para fechar o total da plataforma (sem contar duas vezes o extra que já está no valor de um card). '
                      'O "quanto fiz hoje" do Assistente soma corridas, recompensas e taxas de deslocamento.',
                ),
                _whatsNewItem(
                  icon: Icons.content_copy_rounded,
                  iconColor: Neon.lime,
                  title: '99: Sem Corrida Duplicada no PIN e no Finalizar (v1.5.27)',
                  description:
                      'Um segundo PIN lido logo depois do início é a mesma corrida (não cria outro card), e um "Finalizar corrida" '
                      'visto de novo até 5 min depois do fim só acerta o horário do fim (não inventa corrida com card antigo).',
                ),
                _whatsNewItem(
                  icon: Icons.cancel_outlined,
                  iconColor: Neon.lime,
                  title: 'Cancelamento Depois do Fim da Corrida (v1.5.26)',
                  description:
                      'Quando a Uber ou a 99 registra o fim da corrida e o motorista cancela logo depois, na tela de motivo, '
                      'o cancelamento agora é gravado e a corrida sai da realizada.',
                ),
                _whatsNewItem(
                  icon: Icons.open_in_new_rounded,
                  iconColor: Neon.lime,
                  title: 'Botão Amigão Sobre Outros Apps (v1.5.26)',
                  description:
                      'Quando o Amigão sai da frente (ex.: o Waze ou o Maps cobriu a corrida), aparece um botão "Amigão" '
                      'flutuante. Um toque o traz de volta à tela. Ele some quando o app já está na frente.',
                ),
                _whatsNewItem(
                  icon: Icons.speed_rounded,
                  iconColor: Neon.lime,
                  title: 'Assistente: Odômetro Parcial no Quanto Fiz Hoje (v1.5.26)',
                  description:
                      'Os prompts salvos de "quanto fiz hoje" e "bruto hoje" perguntam a leitura atual do odômetro parcial. '
                      'A resposta mostra os km sem corrida, o custo operacional e o lucro líquido do dia.',
                ),
                _whatsNewItem(
                  icon: Icons.tablet_android_rounded,
                  iconColor: Neon.lime,
                  title: 'Celular Lê, Tablet Navega (v1.5.25)',
                  description:
                      'Nova opção para quem não tem multimídia com Android Auto: as corridas são lidas no celular e os endereços '
                      'vão ao tablet, que abre o GPS e o Street View em janela pop-up ou tela dividida. Ligue em Configurações → '
                      'Aparelho Conectado e GPS, no celular e no tablet. O modo de sempre (tablet lê, celular navega) continua o padrão.',
                ),
                _whatsNewItem(
                  icon: Icons.price_check_rounded,
                  iconColor: Neon.lime,
                  title: '99: Card Lido Mesmo com Ícone e Vírgula Trocados (v1.5.24)',
                  description:
                      'O OCR lia o ícone do relógio como um dígito ("917 min" no lugar de 17 min) e perdia a vírgula do valor '
                      '("R\$ 2100" no lugar de R\$ 21,00). O card era descartado: sem tarja e corrida com R\$ 0 (27/11 15:15). '
                      'Agora o tempo é conferido com a distância e o valor com o R\$/km do próprio card.',
                ),
                _whatsNewItem(
                  icon: Icons.check_circle_outline_rounded,
                  iconColor: Neon.lime,
                  title: 'Uber: Aceite Só pelo Botão Aceitar (v1.5.23)',
                  description:
                      'A corrida da Uber só é marcada como aceita pelo toque no próprio botão "Aceitar", na parte de baixo do '
                      'card. Fechar o card no X, tocar em outra parte dele ou a tela da Uber mudar logo depois não aceitam mais '
                      '(27/11 10:04, R\$ 9,02 recusada e marcada como aceita). Diário: UBER-CLIQUE.',
                ),
                _whatsNewItem(
                  icon: Icons.ads_click_rounded,
                  iconColor: Neon.lime,
                  title: 'Uber: Início e Fim pelo Toque no Botão Preto (v1.5.22)',
                  description:
                      'A Uber atualizada (4.607) deixou de avisar o toque em "Iniciar" e "Encerrar". Agora o app vê em qual '
                      'janela foi o toque: na da Uber, com o botão preto na tela, se o botão some o início ou o fim é '
                      'registrado. O card guardado da 99 só vale para toque dentro da janela da 99. Diário: UBER-TOQUE.',
                ),
                _whatsNewItem(
                  icon: Icons.add_location_alt_rounded,
                  iconColor: Neon.lime,
                  title: '99: Parada do Card Encadeado Preservada (v1.5.21)',
                  description:
                      'O card encadeado guardado pelo toque agora leva também o número de paradas da oferta. Assim a parada '
                      'revelada durante a rota continua indo para a vaga dela no popup, sem trocar o destino.',
                ),
                _whatsNewItem(
                  icon: Icons.touch_app_rounded,
                  iconColor: Neon.lime,
                  title: '99: Card Encadeado Tocado Fica Guardado (v1.5.20)',
                  description:
                      'Com uma corrida da 99 em andamento, tocar no card da próxima oferta guarda o valor e os endereços dela até a '
                      'próxima corrida aceita usar ("Chegue antes de", PIN ou "Finalizar corrida"), sem prazo. Tocar em outro card '
                      'troca o guardado. Antes, a confirmação chegava minutos depois e o card ficava com R\$ 0. O diário registra cada '
                      'toque visto com card da 99 na tela (99-TOQUE).',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.cyan,
                  title: '99: Fim Sem Falso Positivo; Valor pelo Histórico de Corridas (v1.5.19)',
                  description:
                      'O "Finalizar corrida" não é mais dado como deslizado enquanto a navegação continua (um texto do inDrive na '
                      'tela dividida encerrava a corrida antes e bagunçava a seguinte). Corrida em dinheiro: o valor de "Cobrar do '
                      'passageiro" entra no card. Corridas aceitas sem oferta lida (Solicitações seguidas) ficavam com R\$ 0: abra o '
                      '"Histórico de corridas" da 99 e o valor de cada uma é preenchido pelo horário. Encadeadas: o valor final vai '
                      'para a corrida que terminou, não para a seguinte.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.format_size_rounded,
                  iconColor: Neon.lime,
                  title: 'Valor Legível no Celular; R\$/km e R\$/h do inDrive com a Taxa (v1.5.18)',
                  description:
                      'No celular, os selos "Corrida aceita" e do semáforo ficam numa linha acima do valor, que não é mais '
                      'encolhido. inDrive: a tarja da aba Semáforo e a do detalhe do card, e o valor combinado na contraproposta, '
                      'calculam R\$/km, R\$/h e as ofertas mínima/ideal com o que fica com você (tarifa − taxa), como a tarja flutuante.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.smart_toy_rounded,
                  iconColor: Neon.cyan,
                  title: 'Assistente Soma a Taxa de Deslocamento (v1.5.17)',
                  description:
                      'O ganho total do dia no Assistente, no resumo salvo e no gráfico por plataforma agora inclui as taxas de '
                      'deslocamento das corridas canceladas pagas pela 99, mesmo sem nenhum card de bônus no dia.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.edit_calendar_rounded,
                  iconColor: Neon.lime,
                  title: 'Taxa de Deslocamento ao Criar/Editar Corrida da 99 (v1.5.16)',
                  description:
                      'Nova corrida manual ou edição de corrida da 99: campo "Taxa de deslocamento — corrida cancelada". Preenchido, a '
                      'corrida fica cancelada e o valor conta nos ganhos. Cards criados no mesmo minuto não se confundem mais '
                      '(antes o card manual e o automático das 09:37 viraram um só na sincronização, perdendo taxa e gorjeta).',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.no_crash_rounded,
                  iconColor: Neon.cyan,
                  title: '99: Taxa de Deslocamento no Card Cancelado; Recompensas Não Duplicam (v1.5.15)',
                  description:
                      'Cancelamento que a 99 julga justo ("Você cancelou a corrida | Taxa de Deslocamento | +R\$5,00", ou os "Detalhes" '
                      'da corrida): o valor vai para o PRÓPRIO card da corrida cancelada e entra nos ganhos do dia. Também dá para lançar '
                      'à mão ao editar o card cancelado. As "recompensas" da Central de ganhos não viram mais card de bônus: já estão no '
                      'valor de cada corrida (o do card).',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.volunteer_activism_rounded,
                  iconColor: Neon.lime,
                  title: 'Extra / Gorjeta na Corrida (v1.5.12)',
                  description:
                      'Ao editar uma corrida no Histórico (toque longo → editar) ou criar uma manual, preencha "Extra / gorjeta". '
                      'Ele é somado ao valor que fica com você, sem taxa da plataforma, e entra nos ganhos do dia e no líquido. '
                      'O card mostra o extra e o total; a gorjeta lançada em um aparelho vai para o outro na sincronização.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.pin_rounded,
                  iconColor: Neon.cyan,
                  title: '99: "Iniciar com PIN" Marca Chegada e Início (v1.5.11)',
                  description:
                      'O botão "Iniciar com PIN" da tela de espera no embarque registra a chegada; quando ele some e a 99 passa à navegação '
                      'até o destino, registra o início da corrida — mesmo sem o "Digite o PIN de…" ser lido.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.payments_rounded,
                  iconColor: Neon.lime,
                  title: '99: Corrida Nunca Fica Menor que o Card (v1.5.10)',
                  description:
                      'O valor da corrida é o do card da oferta. A tela final da 99 pode repetir esse valor, mostrar só uma parte ou somar bônus; '
                      'a "Isenção da Taxa99" é um acréscimo ao "Valor da corrida". Vale o MAIOR entre o card e valor da corrida + isenção.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.timer_outlined,
                  iconColor: Neon.lime,
                  title: '99: Aceite Também pelo "Chegue antes de" (v1.5.9)',
                  description:
                      'O aceite da 99 tem duas vias: 1ª o aviso "Corrida aceita"; se ele não for lido, o "Chegue antes de HH:MM" na parte de baixo '
                      '(só aparece com corrida aceita, até a chegada ao embarque) confirma o aceite. Marca a oferta lida há até 2 min ou, se a oferta '
                      'não foi lida, cria o card da corrida aceita — assim o início (PIN) e o fim não se perdem.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.flag_rounded,
                  iconColor: Neon.cyan,
                  title: '99: Corrida Sem Oferta Lida Conta Como Realizada (v1.5.8)',
                  description:
                      'Quando a oferta da 99 não foi lida (nem o aviso "Corrida aceita" nem o PIN), o "Finalizar corrida" deslizado não se perde mais: '
                      'encerra a corrida aceita sem início (início inferido) ou, sem nenhuma aceita, cria o card da corrida com aceite e início '
                      'inferidos no começo da navegação. O valor vem da tela final da 99 ("Valor da corrida").',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.local_gas_station_rounded,
                  iconColor: Neon.lime,
                  title: 'Custos do Veículo Sincronizam (v1.5.7)',
                  description:
                      'Custos do veículo com tudo zerado agora contam como vazios: na sincronização e na restauração eles recebem os custos preenchidos do outro aparelho e nunca os apagam.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.merge_rounded,
                  iconColor: Neon.cyan,
                  title: 'Sincronização Sem Perder Dados (v1.5.6)',
                  description:
                      'Ao sincronizar ou restaurar configurações, um valor vazio nunca apaga um preenchido (ex.: custos do veículo vazios no celular não apagam os do tablet), e locais indesejados e mapas dos dois aparelhos são somados. No celular, a aba aparece como "Config." para caber numa linha.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.account_circle_rounded,
                  iconColor: Neon.lime,
                  title: 'Backup na Sua Conta Google (v1.5.5)',
                  description:
                      'Configurações → Backup: entre com a conta Google e salve/restaure o backup GERAL (semáforo, mapas, custos, IA, prompts — sem histórico) e o do HISTÓRICO, direto na pasta do Amigão no seu Google Drive (só o app vê esses arquivos). '
                      'No Histórico, o ícone de nuvem salva o histórico na conta. Restaurar soma o histórico, nunca apaga.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.cloud_sync_rounded,
                  iconColor: Neon.cyan,
                  title: 'Sincronizar Tudo e Backups no Google Drive (v1.5.4)',
                  description:
                      'Configurações → "Sincronizar tudo agora": um toque leva histórico, semáforo, mapas e locais indesejados, custos, IA e prompts entre tablet e celular (vale a configuração mais recente; ajustes próprios de cada aparelho ficam). '
                      'Backup geral (sem histórico) em Configurações e backup do histórico no lugar do botão de sincronizar do Histórico: escolha "Salvar no Drive" e restaure pela sua conta Google em qualquer aparelho. Restaurar SOMA o histórico, nunca apaga. '
                      'No celular, "Configurações" e "ASSISTENTE IA" não quebram mais a linha.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.add_location_alt_rounded,
                  iconColor: Neon.cyan,
                  title: 'Botão GPS Completa a Corrida do Popup (v1.5.3)',
                  description:
                      'O destino lido pelo botão flutuante do tablet entra na corrida que já está no popup do celular (troca o destino ou acrescenta), pronto para mandar ao GPS. Antes cada toque criava uma corrida de R\$ 0,00 na fila. '
                      'No Histórico, a versão fica abaixo do título: ao lado dele, apertava a linha e os botões de sincronizar e limpar ficavam sobrepostos no celular.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.flag_rounded,
                  iconColor: Neon.lime,
                  title: 'Fim da Corrida da 99 pelo "Finalizar corrida" (v1.5.2)',
                  description:
                      'A 99 quase nunca mostra a avaliação entre corridas encadeadas, e as estrelas não têm texto para ler: o fim só era visto no PIN da corrida seguinte (até 40 min depois) e uma corrida ficava aberta. '
                      'Agora o fim é o momento em que o botão deslizante "Finalizar corrida" some e a 99 passa para outra tela (Buscando, próximo embarque, "Ótima corrida!"). '
                      'E a tela de "viagem em andamento" não inicia outra corrida enquanto a atual está aberta.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.tag_rounded,
                  iconColor: Neon.cyan,
                  title: 'Versão na Tela Histórico (v1.5.1)',
                  description:
                      'O número da versão instalada aparece ao lado do título HISTÓRICO, para conferir rápido nos dois aparelhos.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.bar_chart_rounded,
                  iconColor: Neon.lime,
                  title: '"Quanto Fiz Hoje" por Plataforma (v1.5.0)',
                  description:
                      'Com ou sem IA, "quanto fiz hoje" (ou "quanto ganhei ontem", "desempenho por plataforma") traz o resultado de cada plataforma — corridas, valor pago a você (inDrive já sem a taxa), recompensas, km, tempo, R\$/h, R\$/km, custo e lucro — e o total do dia, '
                      'seguido do gráfico de ganho por plataforma e do R\$/h da jornada com as pausas. Os gráficos usam sempre os números do histórico.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.wifi_tethering_error_rounded,
                  iconColor: Neon.cyan,
                  title: 'Assistente Insiste no Pico do Google (v1.4.9)',
                  description:
                      'O 2º prompt "perdia a conexão" porque o Google Gemini respondia 503 (alta demanda, passageira) e o app varria todos os modelos em 8 segundos, mostrando no fim o erro de um modelo já desligado (gemini-2.5-flash). '
                      'Agora ele espera e tenta de novo por alguns segundos, não usa modelos desligados e, se o Google seguir sobrecarregado, diz isso claramente.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.price_check_rounded,
                  iconColor: Neon.lime,
                  title: 'Tarja do inDrive com a Taxa (v1.4.8)',
                  description:
                      'A tarja do inDrive avalia R\$/km e R\$/hora pelo que fica com você (tarifa − taxa de serviço). '
                      'A Oferta mín. e o Valor ideal já embutem a taxa e saem em reais inteiros (arredondados para cima): ofertando o mínimo, sobra o seu R\$/h mínimo; ofertando o ideal, o ideal. '
                      'Ex.: semáforo 60/70 por hora numa corrida de 30 min → Oferta mín. R\$ 35 (sobram R\$ 30,52) e Valor ideal R\$ 41 (sobram R\$ 35,75).',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.percent_rounded,
                  iconColor: Neon.lime,
                  title: 'Taxa de Serviço do inDrive (v1.4.7)',
                  description:
                      'O card do inDrive mostra o repasse ao motorista (tarifa − taxa de serviço) e o Assistente soma o valor PAGO a você, como em Ganhos do inDrive (24/11: R\$ 69 de tarifas − R\$ 8,84 = R\$ 60,16). '
                      'A taxa padrão (12,81%) se ajusta em Configurações, pois varia por região; oferta com taxa própria ("Pagamento do serviço 1%") usa a dela, e em Editar Corrida dá para informar a taxa do card.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.document_scanner_rounded,
                  iconColor: Neon.lime,
                  title: 'Completar Card pelo Print (v1.4.6)',
                  description:
                      'Toque longo num card do Histórico → "Completar pelo Print": escolha 1 ou 2 prints da tela de detalhes da corrida (Uber, 99 ou inDrive; abre na pasta DCIM/Screenshots, mas dá para navegar para outra). '
                      'O app lê valor, distância, duração, endereços e horários e preenche só o que falta no card — você confere antes de salvar. '
                      'A leitura de print agora entende a duração da 99 ("8m26s") e não confunde nome do passageiro ou bairros do mapa com endereço.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.healing_rounded,
                  iconColor: Neon.lime,
                  title: 'Histórico Volta a Abrir (v1.4.5)',
                  description:
                      'A corrida encadeada da 99 criada pelo PIN sem oferta lida era gravada sem km e minutos, e esse único card deixava a tela do Histórico vazia. Agora o card é criado completo (valor a preencher) e um card com defeito é pulado, nunca esconde os outros.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.delete_forever_rounded,
                  iconColor: Neon.red,
                  title: 'Lixeira com Confirmação e Pausas no Gráfico (v1.4.4)',
                  description:
                      'A lixeira do Histórico agora pergunta antes de apagar tudo (e ficou mais longe do botão de sincronizar): um toque errado apagava o histórico de todos os dias sem aviso. Cada limpeza fica registrada no diário. '
                      'O gráfico de R\$/h do Assistente identifica as pausas (30 min ou mais sem oferta nem corrida), sombreia o horário em que você parou e calcula o R\$/h só pelo tempo trabalhado. '
                      'Histórico de 22/11 e 23/11 recuperado pelo diário do app.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.palette_rounded,
                  iconColor: Neon.purple,
                  title: 'Teste da Tarja Roxa (v1.4.3)',
                  description:
                      'O teste de tarja com local indesejado agora mostra de verdade a tarja toda roxa ou a tarja da corrida (verde, amarela ou vermelha) com contorno roxo, conforme o efeito escolhido nas configurações. Os contornos (roxo e âmbar) ficaram 3 vezes mais largos para reforçar o aviso.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.place_rounded,
                  iconColor: Neon.cyan,
                  title: 'Botão GPS: Linha do Destino (v1.4.2)',
                  description:
                      'O botão pega a última linha do quadro de navegação, abaixo da manobra: na 99 a linha com a bolinha (ex.: "Comercial Esperança, Avenida Brigadeiro Faria Lima, 3250 - Jardim Adriana"); na Uber a linha do quadradinho com a cidade e o CEP (ex.: "Rua Manoel Herculino Cunha, 210, Guarulhos - SP, 07131-270"). A bolinha lida pelo OCR como ".", "e" ou "o" não atrapalha mais.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.ads_click_rounded,
                  iconColor: Neon.lime,
                  title: 'Botão Flutuante GPS no Tablet (v1.4.1)',
                  description:
                      'Método do Send_Adress: no tablet com celular pareado aparece o botão redondo "📍 GPS". Arraste-o para cima da janela da Uber, 99 ou inDrive e toque: ele lê naquela janela a linha do destino abaixo da rota e manda o endereço ao popup do GPS do celular. '
                      'Correção automática pelo topo da navegação agora exige número do logradouro (a linha de manobra não troca mais o destino), e os envios ao celular saem em fila com nova tentativa.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.history_rounded,
                  iconColor: Neon.lime,
                  title: 'Histórico Guarda Meses (v1.4.0)',
                  description:
                      'Antes o histórico guardava só os 200 cards mais recentes, contando as ofertas apenas lidas — cerca de 2 dias. Agora corridas aceitas, recompensas e cards manuais ficam por meses (até 4.000); só as ofertas apenas lidas ficam nas 300 mais recentes. O relatório de datas passadas passa a ter dados.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.event_note_rounded,
                  iconColor: Neon.amber,
                  title: 'Recompensas e Relatório de Qualquer Data (v1.3.99)',
                  description:
                      'O assistente soma as recompensas das plataformas ao ganho do dia (antes ficavam de fora). Ao abrir a Central de ganhos da 99, "Inclui R\$ X em recompensas" vira o card de recompensas do dia sozinho. '
                      'Peça o relatório da data que quiser: "relatório de 22/11", "dia 20", "ontem", "domingo" — vale para a resposta, o gráfico e o arquivo salvo.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.link_rounded,
                  iconColor: Neon.lime,
                  title: 'Corridas Encadeadas (v1.3.98)',
                  description:
                      'A próxima corrida aceita durante a atual não "rouba" mais o início nem o fim da corrida em andamento. '
                      '99: "Agradecemos" depois de concluir encerra a corrida; PIN de outro passageiro fecha a anterior e, sem oferta lida (Solicitações seguidas), cria o card para você preencher o valor; aviso genérico de cancelamento não cancela corrida já iniciada. '
                      'Uber: os ganhos de hoje na tela inicial confirmam a corrida paga pelo valor; o fim sem início vai para a corrida que chegou ao embarque. '
                      'inDrive: oferta com "l" no lugar de "I" (OCR) casa com o aceite e o card fica com o km. Diário guarda o dia inteiro.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.smart_button_rounded,
                  iconColor: Neon.cyan,
                  title: 'Botões Marrons com Fonte Clara (v1.3.97)',
                  description:
                      'No Cappuccino, MAPA EMB. e MAPA DEST. têm fundo marrom e fonte clara, e a regra vale para todo botão de fundo marrom.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.map_rounded,
                  iconColor: Neon.cyan,
                  title: 'Mapas em Marrom no Cappuccino (v1.3.96)',
                  description:
                      'A aba Mapas também perde o roxo no tema Cappuccino: o card principal do mapa, botões, chips e o controle deslizante ficam em marrom.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.coffee_rounded,
                  iconColor: Neon.cyan,
                  title: 'Cappuccino sem Roxo (v1.3.95)',
                  description:
                      'No tema Cappuccino, o que era roxo (botões, chips, gráficos, textos de destaque) agora é marrom, com texto de bom contraste. A tarja e o selo "Local Indesejado" mantêm o roxo, porque a cor tem significado no semáforo.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.contrast_rounded,
                  iconColor: Neon.cyan,
                  title: 'Mais Contraste nos Temas Claros (v1.3.94)',
                  description:
                      'O selo "Motivo" do card, textos em lilás, verde-claro e amarelo-claro passam a usar tons escuros nos temas Claro e Cappuccino.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.traffic_rounded,
                  iconColor: Neon.amber,
                  title: 'Selo do Semáforo Legível (v1.3.93)',
                  description:
                      'Nos temas Claro e Cappuccino, o selo do fim do card (Bom, Atenção, Ruim, Local Indesejado, Embarque Longo) usa texto escuro para contrastar.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.check_circle_rounded,
                  iconColor: Neon.okGreen,
                  title: 'Selo "Corrida Aceita" Legível (v1.3.92)',
                  description:
                      'Nos temas Claro e Cappuccino, o selo "CORRIDA ACEITA" do histórico e a etapa "Aceita" usam verde-escuro para ficarem visíveis no fundo claro.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.palette_rounded,
                  iconColor: Neon.magenta,
                  title: 'Temas e Corrida do inDrive (v1.3.91)',
                  description:
                      'Configurações → Aparência: Neon (padrão), Escuro, Claro e Cappuccino (café com leite, creme e marrom). '
                      'inDrive: a tela de corrida aceita que reaparece até o embarque não cria mais outro card, e o toque em "Viagem concluída" encerra a corrida iniciada. '
                      'Sincronização: vale o card do aparelho que leu a corrida (o outro só completa o que falta), e cards excluídos não voltam do outro aparelho. '
                      'Navegação da Uber: o marcador ▪ do destino fixo (regra do Send_Adress) passa a ter prioridade.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.pin_rounded,
                  iconColor: Neon.lime,
                  title: 'Número no Popup do GPS (v1.3.90)',
                  description:
                      'No popup de endereços do celular, endereço que vier sem número ganha o campo "Nº / complemento": o que você digitar vai junto para o GPS, logo depois do nome da rua. A aba Configurações tem o próprio botão "Salvar Configurações" no final.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.view_carousel_rounded,
                  iconColor: Neon.cyan,
                  title: 'Abas Reorganizadas (v1.3.89)',
                  description:
                      'Histórico é a primeira aba. "Settings" voltou a se chamar Semáforo (parâmetros da tarja). O antigo Painel agora é Configurações, no fim, e reúne Tela Dividida, Aparelho Conectado e GPS, Sincronização e Custos do Veículo.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.sync_rounded,
                  iconColor: Neon.cyan,
                  title: 'Sincronização em Um Aparelho Corrigida (v1.3.88)',
                  description:
                      'Apertando sincronizar em um aparelho, o histórico agora vai e volta: o outro aparelho só encerra a conexão depois que a resposta chega (pelo Bluetooth ela se perdia).',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.car_rental_rounded,
                  iconColor: const Color(0xFF22C55E),
                  title: 'Carro Quitado, Financiado ou Alugado (v1.3.87)',
                  description:
                      'Em Custos do Veículo escolha a situação do carro. Financiado soma a parcela mensal; alugado usa o aluguel semanal, os km por semana e a franquia/km excedente — pneus, óleo, documentos, manutenção e depreciação ficam com a locadora. Corrigido o app que não abria no celular.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.sync_rounded,
                  iconColor: Neon.cyan,
                  title: 'Sincronizar com um Toque (v1.3.86)',
                  description:
                      'O botão de sincronizar do histórico agora funciona apertando em um aparelho só: ele envia o histórico, o outro mescla e devolve o dele. Cada corrida do histórico registra o custo operacional (e o líquido), que o Assistente passa a usar. App instalado em versão otimizada: abre bem mais rápido, direto na splash com o logo expandido.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.directions_car_rounded,
                  iconColor: const Color(0xFF22C55E),
                  title: 'Custo Operacional por Km (v1.3.84)',
                  description:
                      'Em Custos do Veículo escolha marca, modelo e ano: o valor de mercado vem da Tabela FIPE e pneus/troca de óleo são estimados pela IA (confira). Manutenção agora é mensal, depreciação com sugestões de 1% a 3%, e o custo operacional por km aparece calculado. A tarja mostra só "Custo R\$ X" = deslocamento total da corrida × custo por km.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.local_gas_station_rounded,
                  iconColor: const Color(0xFF22C55E),
                  title: 'Custo e Líquido na Tarja (v1.3.83)',
                  description:
                      'Em Configurações → Custos do Veículo informe combustível (R\$/litro e km/l), pneus, documentação anual, reserva de manutenção e depreciação. A tarja ganha a última linha "Custo R\$ X • Líquido R\$ Y" e o Assistente calcula o lucro com esses custos. Endereços do popup do GPS não são mais trocados por datas ou mensagens da tela.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.smart_toy_rounded,
                  iconColor: Neon.purple,
                  title: 'IA Sempre Avisada (v1.3.82)',
                  description:
                      'Se o motor de IA escolhido estiver sem chave, o Assistente usa o Gemini (se houver chave) e avisa. Respostas do assistente local agora dizem por que a IA não respondeu, e mesmo sem IA ele salva o resumo do dia em Downloads/Amigão e desenha o gráfico de R\$/h.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.tune_rounded,
                  iconColor: Neon.amber,
                  title: 'Prompts com Campos Variáveis (v1.3.81)',
                  description:
                      'Escreva o prompt com campos entre chaves, ex.: "lucro líquido com combustível a R\$ {litro} o litro e média de {km/l} km/l". Ao enviar (ou tocar no favorito), o app pergunta cada valor, já com o último usado. O favorito guarda o modelo.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.insert_chart_rounded,
                  iconColor: Neon.purple,
                  title: 'Gráficos da IA Mais Robustos (v1.3.80)',
                  description:
                      'O app reconhece o gráfico ou o arquivo pedido pela IA mesmo quando ela responde num formato diferente (bloco json ou sem bloco). Cada resposta da IA fica no diário para diagnóstico.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.auto_awesome_rounded,
                  iconColor: Neon.purple,
                  title: 'Assistente Livre, com Gráficos e Arquivos (v1.3.79)',
                  description:
                      'A IA recebe todas as suas corridas do dia (e dos últimos 7 dias) e responde qualquer pergunta do jeito que você pedir: relatório por plataforma, % de realizadas, comparações… Ela desenha gráficos na conversa (ex.: R\$/h por horário, com as escalas que você escolher) e salva textos em Downloads/Amigão. Lembra da conversa. No celular o app fica só em retrato.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.place_rounded,
                  iconColor: Neon.cyan,
                  title: 'Corrida Certa, Endereço Certo (v1.3.78)',
                  description:
                      'inDrive: a corrida aceita é identificada pelo embarque mostrado na tela de aceite (não mais pelo preço), e os endereços dessa tela vão para o histórico e o celular. Uber/99: o endereço no topo da navegação confirma o embarque e, depois do início, o destino. 99: o "Valor da corrida" da tela final corrige o valor.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.verified_user_rounded,
                  iconColor: const Color(0xFF22C55E),
                  title: 'Aceita ≠ Realizada (v1.3.77)',
                  description:
                      'Realizada é a corrida que a plataforma deu a você: tem início e, no fim, encerramento/pedido de avaliação. Aceita sem início (pode ter ido a outro motorista) não conta nos ganhos nem em "Realizadas". Se a avaliação vier e o início não tiver sido visto, ele é registrado como "inferido".',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.fact_check_rounded,
                  iconColor: Neon.lime,
                  title: 'Realizadas e Endereços Mais Confiáveis (v1.3.76)',
                  description:
                      'A avaliação do passageiro desfaz um cancelamento falso recente. Aviso de "cancelado" logo após uma oferta (pedido da lista, oferta encadeada) não cancela mais a corrida em andamento. inDrive aceita sem oferta lida vira card a partir da tela de aceite. Endereços: 99 lida pela posição no card, "Avenida" não perde o "A", destino do inDrive não se parte em parada, valores/promoções e "minutos do destino" fora do endereço.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.sync_alt_rounded,
                  iconColor: Neon.cyan,
                  title: 'Sincronização Completa das Etapas (v1.3.75)',
                  description:
                      'Antes só o "aceita" passava de um aparelho para o outro. Agora chegada, início, fim (realizada), cancelamento, endereços e paradas registrados num aparelho completam o card no outro ao sincronizar.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.stop_circle_rounded,
                  iconColor: const Color(0xFF22C55E),
                  title: 'Encerrar UberX Finaliza a Corrida (v1.3.74)',
                  description:
                      'Na Uber, o toque em "Encerrar UberX" (ou "Finalizar viagem") agora registra o fim de uma corrida já iniciada — mesmo que você avalie o passageiro depois, com o app offline. Na 99 e no inDrive o fim continua sendo o pedido de avaliação.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.link_rounded,
                  iconColor: const Color(0xFF38BDF8),
                  title: 'Corridas Encadeadas (v1.3.73)',
                  description:
                      'Com uma corrida aceita durante outra (Uber), o pedido de avaliação agora fecha a corrida que estava rodando — não a recém-aceita. A próxima começa e termina normalmente.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.star_rate_rounded,
                  iconColor: Neon.amber,
                  title: 'Realizada = Pedido de Avaliação (v1.3.72)',
                  description:
                      'Uma corrida só é dada como realizada quando a plataforma pede a avaliação do passageiro (inclui "Como foi sua viagem…" e "Avalie o usuário" da Uber). O pedido do PIN do passageiro (Uber/99) marca o início da viagem. Toque em Finalizar/Encerrar, "Viagem concluída", recibo ou ganhos não encerram mais a corrida. Menu do card do histórico agora rola sem cortar.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.flag_circle_rounded,
                  iconColor: const Color(0xFF38BDF8),
                  title: 'Fim de Corrida Sem Engano (v1.3.70)',
                  description:
                      'A tela de fim só encerra a corrida aceita mais recente — nunca uma antiga esquecida — e é ignorada logo após um cancelamento. Assim nenhum aceite antigo vira "realizada".',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.account_balance_wallet_rounded,
                  iconColor: const Color(0xFF22C55E),
                  title: 'Ganhos Só de Corridas Realizadas (v1.3.69)',
                  description:
                      'O Assistente e o filtro "Realizadas" contam só corridas aceitas, finalizadas e não canceladas — ofertas lidas, em andamento ou canceladas não entram mais no faturamento. Desmarcar "aceita" também apaga chegada/início/fim, e a sincronização não remarca o que você desmarcou.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.verified_rounded,
                  iconColor: Neon.lime,
                  title: 'Aceite do inDrive Sem Engano (v1.3.68)',
                  description:
                      'Contraproposta que o passageiro não aceitou não vira mais "corrida aceita": no inDrive o aceite vem só da tela "Cancelar viagem" com o contador regressivo (ou o botão "Estou aqui") — nem o toque em "Aceitar por R\$", nem avisos de texto contam. Card do histórico sem texto cortado.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.add_location_alt_rounded,
                  iconColor: const Color(0xFFF59E0B),
                  title: 'Paradas Lidas da Navegação (v1.3.66)',
                  description:
                      'Uber e 99 com parada: depois do embarque, o endereço que aparece no topo da tela de navegação (abaixo da instrução de rota) e não é o destino é registrado como a parada e preenche o botão reservado no popup do celular.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.document_scanner_rounded,
                  iconColor: Neon.cyan,
                  title: 'Corrida a Partir do Print (v1.3.65)',
                  description:
                      'Histórico → + → Importar de print: escolha o print dos detalhes da corrida (Uber, 99 ou inDrive) e o app preenche valor, data/hora, duração, distância e endereços. Na Uber e na 99 ele pede o print complementar (a outra parte da tela). Paradas da Uber/99: o popup do celular já reserva o botão de cada parada e o preenche quando a plataforma mostrar o endereço durante a corrida.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.hourglass_bottom_rounded,
                  iconColor: Neon.amber,
                  title: '"Sem Corridas" Só Online (v1.3.64)',
                  description:
                      'O popup de tempo sem corridas só conta enquanto alguma plataforma estiver online (Uber: "Você está online"/"Procurando viagens"; 99: "Buscando"). Com tudo offline o relógio fica parado e recomeça ao ficar online.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.touch_app_rounded,
                  iconColor: Neon.lime,
                  title: 'Botão Flutuante do GPS no Celular (v1.3.62)',
                  description:
                      'Depois de enviar o embarque ao GPS, um botão "GPS 2/3" fica por cima do mapa no celular: toque para voltar aos endereços de parada e destino (arraste para mudar de lugar). A mesma corrida recebida duas vezes não se repete mais na fila.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.wifi_tethering_rounded,
                  iconColor: const Color(0xFFFFDD00),
                  title: '99 Volta a Ler na Hora (v1.3.63)',
                  description:
                      'Com a 99 offline a leitura fica mais espaçada (8 s); ao tocar em Conectar, trocar de tela, chegar notificação da 99 ou aparecer "Buscando" (online) ela volta ao normal na hora — nenhuma oferta espera a pausa.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.palette_rounded,
                  iconColor: const Color(0xFF3B82F6),
                  title: 'inDrive pela Cor do Balão (v1.3.60)',
                  description:
                      'O que está no retângulo AZUL do mapa é o embarque; no VERDE-LIMÃO, a viagem. Agora essa é a primeira regra para separar tempo e distância de cada trecho, mesmo quando o OCR mistura os dois balões.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.location_on_rounded,
                  iconColor: Neon.lime,
                  title: 'Tarja do inDrive Mais Confiável (v1.3.59)',
                  description:
                      'Balões do mapa com texto grudado no fundo ("7,8 kmSẽ", "21 mine") agora são lidos: a oferta não fica mais sem tarja por causa disso.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.cancel_outlined,
                  iconColor: const Color(0xFFF87171),
                  title: 'Cancelamento do Motorista (v1.3.58)',
                  description:
                      'Quando você cancela a corrida (Uber: motivo → CANCELAR VIAGEM), o cancelamento agora é registrado no histórico e a corrida sai da fila do celular.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.alt_route_rounded,
                  iconColor: Neon.lime,
                  title: 'Endereços da Corrida no Celular (v1.3.57)',
                  description:
                      'Com "Tablet + celular pareado" ligado no tablet, a corrida aceita (Uber, 99 ou inDrive) envia os endereços ao celular, que abre um popup com um botão por endereço (1/3 embarque, 2/3 parada, 3/3 destino) para o GPS da multimídia, em qualquer ordem. Corridas aceitas durante a atual esperam na fila e entram após o último endereço; ◀ ▶ alternam entre a anterior e a vigente. Corrida cancelada sai da fila (fica no histórico).',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.send_to_mobile_rounded,
                  iconColor: const Color(0xFF38BDF8),
                  title: 'Street View no Celular (v1.3.56)',
                  description:
                      'No tablet, os botões de mapa abrem o Street View direto no celular ligado; sem celular por perto, abrem aqui. As corridas lidas do inDrive agora trazem os endereços de embarque e destino, com os botões MAPA EMB. e MAPA DEST. A 99 offline ("Conectar") passa a ser lida só a cada 15 s.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.streetview_rounded,
                  iconColor: Neon.lime,
                  title: 'Celular como Visor e Ponte de GPS (v1.3.55)',
                  description:
                      'Em Configurações, ligue "Este aparelho não tem Android Auto": os botões de mapa abrem o Street View no celular ligado e os endereços vão sozinhos ao GPS dele (embarque ao aceitar, destino ao iniciar), aparecendo na multimídia. inDrive: embarque e viagem não se invertem mais. Histórico: filtro "Realizadas", atualização automática da lista e botão de mapa corrigido.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.bluetooth_connected_rounded,
                  iconColor: const Color(0xFF38BDF8),
                  title: 'Ligação por Bluetooth (v1.3.53)',
                  description:
                      'Tablet e celular agora se falam também por Bluetooth, sem precisar de Wi-Fi. Em Configurações escolha Automático, Wi-Fi ou Bluetooth; o Automático usa o que responder. Os cards da leitura ganharam os botões MAPA EMB. e MAPA DEST., como na notificação.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.devices_rounded,
                  iconColor: Neon.lime,
                  title: 'Tablet e Celular Conectados (v1.3.52)',
                  description:
                      'Envie embarque, paradas e destino ao GPS do celular (Android Auto), abra o Street View das notificações e do histórico no outro aparelho e receba o popup "sem corridas" com o local de demanda. Configure em Configurações.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.edit_note_rounded,
                  iconColor: Neon.cyan,
                  title: 'Histórico Editável e Novos Motores de IA',
                  description:
                      'Toque longo no card para editar valores, trechos, endereços e horários. O Assistente agora aceita Gemini, GPT, Qwen ou outro motor compatível com OpenAI.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.verified_rounded,
                  iconColor: const Color(0xFF22C55E),
                  title: 'Leitura Mais Precisa (v1.3.51)',
                  description:
                      'Fim das tarjas sem oferta e dos valores irreais: o app não lê mais a própria tarja, ignora a navegação da 99, descarta R\$/hora acima de 150 e tempos impossíveis, lê os 2 trechos da 99 e não inverte mais embarque/viagem no inDrive.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.tablet_android_rounded,
                  iconColor: const Color(0xFF38BDF8),
                  title: 'Tablet em Tela Dividida',
                  description:
                      'Lê ofertas da Uber, 99 e inDrive com a tela dividida em 3, inclusive cards que ultrapassam a janela e ofertas durante corrida. A tarja fica sempre dentro do painel da plataforma.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.speed_rounded,
                  iconColor: Neon.lime,
                  title: 'Tarja Rápida no Estilo inDrive',
                  description:
                      'R\$/hora em destaque, fonte Inter, tamanho 20% menor, fecha na hora ao toque e não trava mais. Corridas "Negocia" da 99 e do inDrive mostram Oferta mínima e Valor ideal.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.timeline_rounded,
                  iconColor: const Color(0xFF4ADE80),
                  title: 'Ciclo Completo da Corrida no Histórico',
                  description:
                      'Registra aceite, chegada ao embarque, início, fim e cancelamento (por você ou pelo passageiro) com data e hora dd/mm/aa. Reservas do Descubra e valor combinado do inDrive também.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.notifications_active_rounded,
                  iconColor: Neon.cyan,
                  title: 'Notificações por Plataforma',
                  description:
                      'Corrida aceita com mapas de embarque e destino (com som) e a última oferta lida de cada plataforma (sem som).',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.add_circle_outline_rounded,
                  iconColor: Neon.amber,
                  title: 'Cards Manuais: Corrida e Bônus',
                  description:
                      'Botão + no Histórico para lançar corridas e bônus da plataforma. Toque longo marca corrida aceita ou cancelada.',
                ),
                const SizedBox(height: 10),
                _whatsNewItem(
                  icon: Icons.sync_rounded,
                  iconColor: Neon.purple,
                  title: 'Sincronização Entre Aparelhos Corrigida',
                  description: 'Bluetooth e Wi-Fi não travam mais na troca do histórico entre celular e tablet.',
                ),
              ],
            ),
          ),
        ),
        actions: [
          ElevatedButton(
            onPressed: () => Navigator.pop(ctx),
            style: ElevatedButton.styleFrom(
              backgroundColor: Neon.cyan,
              foregroundColor: Neon.onAccent,
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
            ),
            child: const Text('ENTENDI', style: TextStyle(fontWeight: FontWeight.w900)),
          ),
        ],
      ),
    );
  }

  static Widget _whatsNewItem({
    required IconData icon,
    required Color iconColor,
    required String title,
    required String description,
  }) {
    return Container(
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        color: Neon.surface,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: Neon.white10),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            padding: const EdgeInsets.all(6),
            decoration: BoxDecoration(
              color: iconColor.withValues(alpha: 0.15),
              borderRadius: BorderRadius.circular(8),
            ),
            child: Icon(icon, color: iconColor, size: 20),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: TextStyle(color: Neon.white, fontWeight: FontWeight.bold, fontSize: 13),
                ),
                const SizedBox(height: 3),
                Text(
                  description,
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5, height: 1.3),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _analyzeScreenshot() async {
    try {
      final res = await Native.analyzeScreenshot();
      if (!mounted) return;
      if (res['success'] == true) {
        await _refresh();
        final rec = OfferRecord.fromMap(res);
        _showAnalysisModal(rec);
      } else {
        final msg = res['message'] as String? ?? 'Não foi possível ler o print.';
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(msg),
            backgroundColor: Neon.amber,
            duration: const Duration(seconds: 4),
          ),
        );
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text('Erro ao analisar print: $e'),
            backgroundColor: const Color(0xFFEF4444),
          ),
        );
      }
    }
  }

  void _showAnalysisModal(OfferRecord rec) {
    showModalBottomSheet(
      context: context,
      backgroundColor: Neon.surfaceHi,
      isScrollControlled: true,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
      ),
      builder: (ctx) {
        final cfg = _settings.getForApp(rec.source);
        return SafeArea(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 20, 16, 24),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  children: [
                    Icon(Icons.check_circle, color: Neon.lime, size: 24),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Text(
                        'Print Lido com Sucesso (${rec.source})',
                        style: TextStyle(
                          color: Neon.white,
                          fontSize: 17,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ),
                    IconButton(
                      icon: Icon(Icons.close, color: Neon.white70),
                      onPressed: () => Navigator.pop(ctx),
                    ),
                  ],
                ),
                const SizedBox(height: 14),
                SemaforoTarjaWidget(
                  source: rec.source,
                  totalKm: rec.totalKm,
                  totalMin: rec.totalMin,
                  price: rec.price,
                  rating: rec.rating,
                  config: cfg,
                  feePct: rec.feePct,
                ),
                const SizedBox(height: 16),
                Container(
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    color: Neon.surface,
                    borderRadius: BorderRadius.circular(10),
                    border: Border.all(color: Neon.white10),
                  ),
                  child: Column(
                    children: [
                      _rowInfo('Valor da Corrida', 'R\$ ${rec.price.toStringAsFixed(2)}'),
                      _rowInfo('Distância Total',
                          '${rec.totalKm.toStringAsFixed(1)} km (Emb: ${rec.pickupKm.toStringAsFixed(1)}km, Viag: ${rec.tripKm.toStringAsFixed(1)}km)'),
                      _rowInfo(
                          'Tempo Estimado', '${rec.totalMin} min (Emb: ${rec.pickupMin}min, Viag: ${rec.tripMin}min)'),
                      if (rec.rating != null) _rowInfo('Nota Passageiro', '★ ${rec.rating!.toStringAsFixed(2)}'),
                      _rowInfo('Ganho / Km', rec.totalKm <= 0
                          ? '— (sem a distância percorrida)'
                          : 'R\$ ${rec.perKm.toStringAsFixed(2)}/km (${rec.kmStatus})'),
                      _rowInfo('Ganho / Hora', rec.totalMin <= 0
                          ? '— (sem o tempo total)'
                          : 'R\$ ${rec.perHour.toStringAsFixed(2)}/h (${rec.hourStatus})'),
                      if (rec.realPerHour != null)
                        _rowInfo('Ganho / Hora real',
                            'R\$ ${rec.realPerHour!.toStringAsFixed(2)}/h (${rec.actualDurationMin} min em vez de ${rec.totalMin})'),
                      if (rec.badReason != null) _rowInfo('Motivo', rec.badReason!),
                    ],
                  ),
                ),
                const SizedBox(height: 16),
                ElevatedButton(
                  onPressed: () => Navigator.pop(ctx),
                  style: ElevatedButton.styleFrom(
                    backgroundColor: Neon.cyan,
                    foregroundColor: Neon.onAccent,
                    padding: const EdgeInsets.symmetric(vertical: 12),
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                  ),
                  child: const Text('FECHAR', style: TextStyle(fontWeight: FontWeight.w800)),
                ),
              ],
            ),
          ),
        );
      },
    );
  }

  Widget _rowInfo(String label, String val) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 3),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          Text(label, style: TextStyle(color: Neon.textDim, fontSize: 12)),
          Flexible(
            child: Text(
              val,
              textAlign: TextAlign.right,
              style: TextStyle(color: Neon.white, fontSize: 12, fontWeight: FontWeight.w700),
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _pickStorageFolder() async {
    final messenger = ScaffoldMessenger.of(context);
    final res = await Native.pickStorageFolder();
    if (!mounted) return;
    if (res['success'] == true) {
      await _refresh();
      if (!mounted) return;
      messenger.showSnackBar(
        SnackBar(
          content: Text('Pasta personalizada configurada: ${res['path']}'),
          backgroundColor: const Color(0xFF15803D),
        ),
      );
    } else if (res['message'] != null && res['message'] != 'Operação cancelada.') {
      messenger.showSnackBar(
        SnackBar(content: Text('${res['message']}'), backgroundColor: Neon.red),
      );
    }
  }

  Future<void> _resetStorageFolder() async {
    final messenger = ScaffoldMessenger.of(context);
    await Native.resetStorageFolder();
    if (!mounted) return;
    await _refresh();
    if (!mounted) return;
    messenger.showSnackBar(
      SnackBar(
        content: Text('Pasta de prints restaurada para o padrão da Galeria.'),
        backgroundColor: Neon.cyan,
      ),
    );
  }

  List<OfferRecord> get _today {
    final now = DateTime.now();
    final start = DateTime(now.year, now.month, now.day).millisecondsSinceEpoch;
    return _history.where((o) => o.time >= start).toList();
  }

  Widget _captureCard() => NeonCard(
        color: Neon.lime,
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // 1. Opção de Salvar Prints das Ofertas
            Row(
              children: [
                Icon(Icons.photo_library, color: Neon.lime, size: 26),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Salvar Prints das Ofertas',
                        style: TextStyle(fontWeight: FontWeight.w800, fontSize: 15),
                      ),
                      Text(
                        'Captura a foto da oferta e organiza nas pastas Uber, 99 e inDrive',
                        style: TextStyle(color: Neon.textDim, fontSize: 12),
                      ),
                    ],
                  ),
                ),
                Switch(
                  value: _settings.saveScreenshots,
                  activeTrackColor: Neon.lime,
                  onChanged: _setSaveScreenshots,
                ),
              ],
            ),

            Divider(color: Neon.white12, height: 20),

            // 2. Opção de Gravar Vídeo do Interior (Câmera Frontal)
            Row(
              children: [
                const Icon(Icons.videocam_rounded, color: Color(0xFF38BDF8), size: 26),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Gravar Vídeo do Interior (Câmera Frontal)',
                        style: TextStyle(fontWeight: FontWeight.w800, fontSize: 15),
                      ),
                      Text(
                        'Câmera frontal discreta para segurança e proteção do motorista (cabine)',
                        style: TextStyle(color: Neon.textDim, fontSize: 12),
                      ),
                    ],
                  ),
                ),
                Switch(
                  value: _settings.securityCamera,
                  activeTrackColor: const Color(0xFF38BDF8),
                  onChanged: _cameraBusy ? null : _setSecurityCamera,
                ),
              ],
            ),
            if (_settings.securityCamera) _cameraStatusLine(),

            if (_settings.saveScreenshots) ...[
              Divider(color: Neon.white12, height: 20),
              Text(
                'Local de Armazenamento dos Prints:',
                style: TextStyle(color: Neon.textDim, fontSize: 11.5, fontWeight: FontWeight.bold),
              ),
              const SizedBox(height: 6),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                decoration: BoxDecoration(
                  color: Neon.surface,
                  borderRadius: BorderRadius.circular(10),
                  border: Border.all(
                    color: _settings.customStorageDirPath != null ? Neon.lime.withValues(alpha: 0.5) : Neon.white12,
                  ),
                ),
                child: Row(
                  children: [
                    Icon(
                      _settings.customStorageDirPath != null ? Icons.folder_special : Icons.folder,
                      color: _settings.customStorageDirPath != null ? Neon.lime : Neon.cyan,
                      size: 22,
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            _settings.customStorageDirPath != null
                                ? 'Pasta Personalizada:'
                                : 'Galeria Padrão do Android:',
                            style: TextStyle(
                              color: _settings.customStorageDirPath != null ? Neon.lime : Neon.cyan,
                              fontSize: 11,
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                          Text(
                            _settings.customStorageDirPath ?? 'Pictures/amigão/ (Pastas: Uber, 99, inDrive)',
                            style: TextStyle(color: Neon.white, fontSize: 13, fontWeight: FontWeight.w600),
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(
                    child: ElevatedButton.icon(
                      onPressed: _pickStorageFolder,
                      icon: Icon(Icons.folder_open, size: 18, color: Neon.onAccent),
                      label: Text(
                        'ESCOLHER LUGAR PARA SALVAR',
                        style: TextStyle(color: Neon.onAccent, fontWeight: FontWeight.w800, fontSize: 12),
                      ),
                      style: ElevatedButton.styleFrom(
                        backgroundColor: Neon.lime,
                        padding: const EdgeInsets.symmetric(vertical: 10),
                        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                      ),
                    ),
                  ),
                  if (_settings.customStorageDirPath != null) ...[
                    const SizedBox(width: 8),
                    OutlinedButton(
                      onPressed: _resetStorageFolder,
                      style: OutlinedButton.styleFrom(
                        foregroundColor: Neon.textDim,
                        side: BorderSide(color: Neon.white24),
                        padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 12),
                        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                      ),
                      child: const Text('PADRÃO', style: TextStyle(fontSize: 12, fontWeight: FontWeight.bold)),
                    ),
                  ],
                ],
              ),
              const SizedBox(height: 10),
              Container(
                width: double.infinity,
                padding: const EdgeInsets.all(10),
                decoration: BoxDecoration(
                  color: Neon.surface,
                  borderRadius: BorderRadius.circular(8),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      '• Organização inteligente de arquivos:',
                      style: TextStyle(color: Neon.white, fontSize: 11.5, fontWeight: FontWeight.bold),
                    ),
                    SizedBox(height: 4),
                    Text(
                      '• Prints das corridas: separados automaticamente por app (Uber, 99, inDrive).\n• Vídeos de segurança: gravados pela câmera frontal na pasta Movies/amigão/.',
                      style: TextStyle(color: Neon.textDim, fontSize: 11),
                    ),
                  ],
                ),
              ),
            ],
          ],
        ),
      );

  Widget _backupCard() => NeonCard(
        color: Neon.purple,
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Icon(Icons.cloud_sync, color: Neon.purple, size: 26),
                SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Backup e Restauração de Dados',
                        style: TextStyle(fontWeight: FontWeight.w800, fontSize: 15),
                      ),
                      Text(
                        'Backup geral (sem histórico): semáforo, mapas, custos, IA e prompts. Salve no Google Drive pela sua conta Google e restaure em qualquer aparelho. O backup do histórico fica na tela Histórico.',
                        style: TextStyle(color: Neon.textDim, fontSize: 12),
                      ),
                    ],
                  ),
                ),
              ],
            ),
            const SizedBox(height: 12),
            // Conta Google: backups na pasta oculta do Amigão no seu Drive (restaura em qualquer aparelho)
            Row(
              children: [
                Icon(Icons.account_circle, color: _googleEmail != null ? Neon.lime : Neon.textDim, size: 20),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    _googleEmail != null ? 'Conta Google: $_googleEmail' : 'Conta Google não conectada',
                    style: TextStyle(color: Neon.white70, fontSize: 12),
                    overflow: TextOverflow.ellipsis,
                  ),
                ),
                TextButton(
                  onPressed: _driveBusy != null ? null : _googleConnect,
                  child: Text(_googleEmail != null ? 'SAIR' : 'ENTRAR',
                      style: TextStyle(color: Neon.cyan, fontWeight: FontWeight.bold)),
                ),
              ],
            ),
            const SizedBox(height: 6),
            Row(children: [
              Expanded(child: _driveButton('SALVAR GERAL', Icons.cloud_upload_rounded, 'geral', restore: false)),
              const SizedBox(width: 8),
              Expanded(child: _driveButton('RESTAURAR GERAL', Icons.cloud_download_rounded, 'geral', restore: true)),
            ]),
            const SizedBox(height: 8),
            Row(children: [
              Expanded(
                  child: _driveButton('SALVAR HISTÓRICO', Icons.cloud_upload_rounded, 'historico', restore: false)),
              const SizedBox(width: 8),
              Expanded(
                  child: _driveButton('RESTAURAR HISTÓRICO', Icons.cloud_download_rounded, 'historico', restore: true)),
            ]),
            const SizedBox(height: 10),
            // Mapas em arquivo: compartilhar com outro motorista, que restaura somando aos dele
            Text('Mapas em arquivo (para compartilhar com outro motorista):',
                style: TextStyle(color: Neon.textDim, fontSize: 11)),
            const SizedBox(height: 6),
            Row(children: [
              Expanded(
                child: ElevatedButton.icon(
                  onPressed: _shareMaps,
                  icon: Icon(Icons.share_rounded, size: 17, color: Neon.white),
                  label: Text('COMPARTILHAR MAPAS',
                      style: TextStyle(color: Neon.white, fontWeight: FontWeight.bold, fontSize: 11.5)),
                  style: ElevatedButton.styleFrom(
                    backgroundColor: const Color(0xFF0E7490),
                    padding: const EdgeInsets.symmetric(vertical: 10),
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: OutlinedButton.icon(
                  onPressed: _restoreBackup,
                  icon: Icon(Icons.map_rounded, size: 17, color: Neon.cyan),
                  label: Text('RESTAURAR MAPAS',
                      style: TextStyle(color: Neon.cyan, fontWeight: FontWeight.bold, fontSize: 11.5)),
                  style: OutlinedButton.styleFrom(
                    side: BorderSide(color: Neon.cyan),
                    padding: const EdgeInsets.symmetric(vertical: 10),
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                  ),
                ),
              ),
            ]),
            const SizedBox(height: 10),
            Text('Ou em arquivo (menu de compartilhar):', style: TextStyle(color: Neon.textDim, fontSize: 11)),
            const SizedBox(height: 6),
            Row(
              children: [
                Expanded(
                  child: ElevatedButton.icon(
                    onPressed: _exportBackup,
                    icon: Icon(Icons.backup_rounded, size: 17, color: Neon.white),
                    label: Text(
                      'BACKUP GERAL',
                      style: TextStyle(color: Neon.white, fontWeight: FontWeight.bold, fontSize: 11.5),
                    ),
                    style: ElevatedButton.styleFrom(
                      backgroundColor: Neon.purpleDeep,
                      padding: const EdgeInsets.symmetric(vertical: 10),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: OutlinedButton.icon(
                    onPressed: _restoreBackup,
                    icon: Icon(Icons.restore_page_rounded, size: 17, color: Neon.purple),
                    label: Text(
                      'RESTAURAR BACKUP',
                      style: TextStyle(color: Neon.purple, fontWeight: FontWeight.bold, fontSize: 11.5),
                    ),
                    style: OutlinedButton.styleFrom(
                      side: BorderSide(color: Neon.purple),
                      padding: const EdgeInsets.symmetric(vertical: 10),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                    ),
                  ),
                ),
              ],
            ),
          ],
        ),
      );

  @override
  Widget build(BuildContext context) {
    if (widget.view != HomeView.inicio) {
      // Subpáginas Captura e Backup da aba Ajustes (o título fica na subpágina)
      if (!_loaded) return const LoadingState();
      return widget.view == HomeView.captura ? _captureCard() : _backupCard();
    }
    final today = _today;
    final goodCount = today.where((o) => o.overallStatus == 'GOOD').length;
    final badCount = today.where((o) => o.overallStatus == 'BAD').length;
    final report = DayReport.build(_allHistory);
    final hours = report.workHours;
    String brl(double v) => 'R\$ ${v.toStringAsFixed(2).replaceAll('.', ',')}';
    // Mesmo cálculo do Relatório: corridas concluídas ÷ horas trabalhadas (sem pausas)
    final perHour = hours > 0.05 ? '${brl(report.revenue / hours)}/h' : null;
    final done = report.completed.length;

    return RefreshIndicator(
      color: Neon.cyan,
      backgroundColor: Neon.surface,
      onRefresh: _refresh,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
        children: [
          _Header(
            versionText: _versionDisplay,
            onHelp: () => _whatsNew(context),
          ),
          const SizedBox(height: 18),

          // Grade (Bento): cada cartão é um resumo que leva ao fluxo completo
          BentoRow(children: [
            BentoTile(
              icon: Icons.picture_in_picture_alt_rounded,
              color: Neon.cyan,
              title: 'Tarja na tela',
              value: _settings.overlayEnabled ? 'Ligada' : 'Desligada',
              subtitle: r'$/Km e $/Hora sobre Uber, 99 e inDrive',
              trailing: Switch(value: _settings.overlayEnabled, onChanged: _setOverlay),
            ),
            BentoTile(
              icon: _accessibilityOn ? Icons.check_circle_rounded : Icons.error_outline_rounded,
              color: _accessibilityOn ? Neon.lime : Neon.red,
              title: 'Leitura',
              value: _accessibilityOn ? 'Ativa' : 'Desligada',
              subtitle: _accessibilityOn ? 'Lendo ofertas em segundo plano' : 'Toque para ativar em Acessibilidade',
              onTap: Native.openAccessibilitySettings,
              tint: _loaded && !_accessibilityOn,
            ),
          ]),
          const SizedBox(height: 12),
          // Corrida em andamento cobre o "Hoje" sozinha; o toque longo alterna os dois (sem corrida: meta do turno)
          AnimatedSwitcher(
            duration: Motion.medium,
            switchInCurve: Motion.ease,
            switchOutCurve: Motion.ease,
            layoutBuilder: (current, previous) => Stack(
              alignment: Alignment.topCenter,
              children: [...previous, if (current != null) current],
            ),
            child: _live != null && !_showToday
                ? LiveRideCard(
                    key: ValueKey('live-${_live!.ride.time}'),
                    live: _live!,
                    onTap: widget.onNavigate == null ? null : () => widget.onNavigate!(1),
                    onLongPress: _onTodayLongPress,
                    showHint: !_liveHintSeen,
                    navAccess: _navAccess,
                    onEnableNav: _enableNavEta,
                  )
                : BentoTile(
                    key: const ValueKey('hoje'),
                    icon: Icons.payments_rounded,
                    color: Neon.lime,
                    title: 'Hoje',
                    value: brl(report.totalEarnings),
                    subtitle: [
                      '$done ${done == 1 ? 'corrida concluída' : 'corridas concluídas'}',
                      // Só aparece quando houve pausa de 20+ min: cada sessão tem o próprio R\$/h no Relatório
                      if (report.sessions.length > 1) '${report.sessions.length} sessões',
                      if (perHour != null) perHour,
                      if (_live != null) 'corrida em andamento: toque longo',
                    ].join('  •  '),
                    onTap: widget.onNavigate == null ? null : () => widget.onNavigate!(1),
                    onLongPress: _onTodayLongPress,
                    child: Row(children: [
                      Expanded(child: BentoStat(value: '${today.length}', label: 'Lidas', color: Neon.cyan)),
                      Expanded(child: BentoStat(value: '$goodCount', label: 'Boas', color: Neon.okGreen)),
                      Expanded(child: BentoStat(value: '$badCount', label: 'Ruins', color: Neon.red)),
                    ]),
                  ),
          ),
          if (goalStatus(_allHistory, _settings) case final g?) ...[
            const SizedBox(height: 8),
            _goalLine(g),
          ],
          if (_fuel != null) ...[
            const SizedBox(height: 8),
            _fuelLine(_fuel!),
          ],
          if (_showWallet) ...[
            const SizedBox(height: 8),
            _walletLine(_wallet!),
          ],
          if (_campaign?.active == true) ...[
            const SizedBox(height: 8),
            _campaignLine(_campaign!),
          ],
          if (_idCampaign?.active == true && _idCampaign?.config != null) ...[
            const SizedBox(height: 8),
            _idCampaignLine(_idCampaign!),
          ],
          if (_uberMission?.current != null) ...[
            const SizedBox(height: 8),
            _uberMissionLine(_uberMission!.current!),
          ],
          const SizedBox(height: 12),
          BentoRow(children: [
            // Desativado por ora (12/12): troque para true para voltar a mostrar "Analisar print" no Início
            if (_galleryPrintEnabled)
              BentoTile(
                icon: Icons.add_photo_alternate_rounded,
                color: Neon.purple,
                title: 'Analisar print',
                subtitle: 'Ler uma oferta de um print da galeria',
                onTap: _analyzeScreenshot,
                minHeight: 96,
              ),
            BentoTile(
              icon: Icons.auto_awesome_rounded,
              color: Neon.magenta,
              title: 'Assistente',
              subtitle: 'Relatório do turno e perguntas',
              onTap: widget.onNavigate == null ? null : () => widget.onNavigate!(3),
              minHeight: 96,
            ),
          ]),
          const SizedBox(height: 22),

          // Última oferta lida
          Row(
            children: [
              Expanded(child: SectionTitle(icon: Icons.radar_rounded, color: Neon.cyan, title: 'Última corrida lida')),
              if (_history.isNotEmpty)
                Text(_history.first.source,
                    style: AppText.caption.copyWith(color: Neon.cyan, fontWeight: FontWeight.w700)),
            ],
          ),
          const SizedBox(height: 10),

          if (_history.isEmpty)
            NeonCard(
              color: Neon.surfaceHi,
              child: EmptyState(
                compact: true,
                icon: Icons.radar_rounded,
                title: 'Nenhuma oferta lida ainda',
                message:
                    'Ative o serviço de Acessibilidade e abra o app de corridas (Uber, 99 ou inDrive) para ver a tarja.',
                actionLabel: 'Simular leitura de corrida',
                actionIcon: Icons.play_arrow_rounded,
                onAction: () => Native.testOverlay(),
              ),
            )
          else ...[
            SemaforoTarjaWidget(
              source: _history.first.source,
              totalKm: _history.first.totalKm,
              totalMin: _history.first.totalMin,
              price: _history.first.price,
              rating: _history.first.rating,
              config: _settings.getForApp(_history.first.source),
              isBlacklisted: _history.first.overallStatus == 'PURPLE',
              matchedBlacklist: _history.first.matchedBlacklist,
              feePct: _history.first.feePct,
            ),
            const SizedBox(height: 12),
            OfferTile(
              offer: _history.first,
              big: false,
              onLongPress: () => _showItemOptionsHome(_history.first),
            ),
          ],
        ],
      ),
    );
  }
}

class _Header extends StatelessWidget {
  const _Header({this.versionText, this.onHelp});

  final String? versionText;
  final VoidCallback? onHelp;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Container(
          width: 44,
          height: 44,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            border: Border.all(color: Neon.cyan, width: 2),
            boxShadow: Neon.glow(Neon.cyan),
          ),
          child: Icon(Icons.navigation, color: Neon.cyan),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Wrap(
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                runSpacing: 4,
                children: [
                  Text('Amigão', style: AppText.largeTitle),
                  if (versionText != null && versionText!.isNotEmpty)
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                      decoration: ShapeDecoration(
                        color: Neon.cyan.withValues(alpha: Neon.isLight ? 0.10 : 0.18),
                        shape: const StadiumBorder(),
                      ),
                      child: Text(
                        versionText!,
                        style:
                            TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: Neon.cyan, letterSpacing: -0.1),
                      ),
                    ),
                ],
              ),
              Text('Semáforo inteligente para motoristas', style: TextStyle(color: Neon.textDim, fontSize: 12)),
            ],
          ),
        ),
        if (onHelp != null)
          IconButton(
            onPressed: onHelp,
            tooltip: 'Novidades da Versão',
            icon: Container(
              padding: const EdgeInsets.all(6),
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: Neon.surfaceHi,
                border: Border.all(color: Neon.cyan.withValues(alpha: 0.5), width: 1.5),
                boxShadow: Neon.glow(Neon.cyan),
              ),
              child: Icon(Icons.help_outline_rounded, color: Neon.cyan, size: 20),
            ),
          ),
      ],
    );
  }
}

/// Cartão detalhado de uma oferta no histórico
/// Taxa do inDrive no detalhe do card: o que saiu do motorista e o que o bônus pagou.
String _inDriveFeeText(OfferRecord o) {
  String brl(double v) => 'R\$ ${v.toStringAsFixed(2).replaceAll('.', ',')}';
  if (o.feeBonus <= 0.005) return '−${brl(o.feeValue)}';
  if (o.feeOwn <= 0.005) return '${brl(o.feeValue)} paga pelo bônus';
  return '−${brl(o.feeOwn)}; ${brl(o.feeBonus)} paga pelo bônus';
}

class OfferTile extends StatelessWidget {
  const OfferTile({
    super.key,
    required this.offer,
    this.big = false,
    this.onLongPress,
    this.campaignTag,
    this.showAddresses = true,
    this.showMarkers = true,
    this.showDetails = true,
  });

  final OfferRecord offer;
  final bool big;
  final VoidCallback? onLongPress;

  /// Exibição do card (Corridas → Exibição): endereços (com bairro dos Correios; os botões de mapa ficam sempre), marcadores e detalhes
  /// (como cada etapa foi vista: "1º marcador", "editado"...).
  final bool showAddresses;
  final bool showMarkers;
  final bool showDetails;

  /// Campanha do inDrive: "corrida 7/9 para bônus R$ 36" (só nas corridas que contam).
  final String? campaignTag;

  static String _formatTime(int epochMs) {
    if (epochMs <= 0) return '';
    final dt = DateTime.fromMillisecondsSinceEpoch(epochMs);
    final h = dt.hour.toString().padLeft(2, '0');
    final m = dt.minute.toString().padLeft(2, '0');
    final now = DateTime.now();
    final isToday = dt.year == now.year && dt.month == now.month && dt.day == now.day;
    if (isToday) {
      return '$h:$m';
    } else {
      final d = dt.day.toString().padLeft(2, '0');
      final mo = dt.month.toString().padLeft(2, '0');
      return '$d/$mo $h:$m';
    }
  }

  /// "○ Rua X, 123" com "sem número" ou "pelo GPS" no fim; a leitura que não passou na regra ("Endereço não lido") fica em destaque.
  Widget _addressLine(String mark, String text, String? note) {
    final unread = text == OfferRecord.addressUnread;
    return Row(children: [
      Flexible(
        child: Text('$mark $text',
            style: TextStyle(color: unread ? Neon.amber : Neon.textDim, fontSize: 11), maxLines: 1, overflow: TextOverflow.ellipsis),
      ),
      if (note != null)
        Text('  $note',
            style: TextStyle(color: note == 'sem número' ? Neon.amber : Neon.cyan, fontSize: 11, fontWeight: FontWeight.w600)),
    ]);
  }

  /// Botão de mapa do card: o modo de trabalho deste aparelho decide onde abre o Street View/Rota (aqui ou no
  /// outro aparelho). O ícone ao lado envia sempre ao outro aparelho.
  /// "📮 Correios: Jardim Paraíso ⚠" sob o endereço (âmbar quando a plataforma mostrou outro bairro).
  Widget _correiosLine(String bairro, bool differs) => Padding(
        padding: const EdgeInsets.only(left: 12, bottom: 1),
        child: Text(
          '📮 Correios: $bairro${differs ? '  ⚠ bairro diferente' : ''}',
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: TextStyle(
            color: differs ? Neon.amber : Neon.textDim,
            fontSize: 11,
            fontWeight: differs ? FontWeight.w700 : FontWeight.w500,
          ),
        ),
      );

  /// "MAPA EMB." → "Embarque", "MAPA DEST." → "Destino".
  static String _mapLabel(String l) => switch (l) {
        'MAPA EMB.' => 'Embarque',
        'MAPA DEST.' => 'Destino',
        _ => l,
      };

  Widget _mapButton(BuildContext context, String label, String address, Color color) {
    final messenger = ScaffoldMessenger.of(context);
    Future<void> toPeer() async {
      messenger
          .showSnackBar(const SnackBar(content: Text('Enviando ao outro aparelho…'), duration: Duration(seconds: 6)));
      final r = await Native.linkSend('map', address);
      messenger.hideCurrentSnackBar();
      messenger.showSnackBar(
          SnackBar(content: Text(r.message), backgroundColor: r.success ? const Color(0xFF15803D) : Neon.red));
    }

    Future<void> open() async {
      final r = await Native.openMap(address);
      if (r.message.isNotEmpty) {
        messenger.showSnackBar(
            SnackBar(content: Text(r.message), backgroundColor: r.success ? const Color(0xFF15803D) : Neon.red));
      }
    }

    return Row(
      children: [
        Expanded(
          child: SizedBox(
            height: 38,
            // Cappuccino: fundo marrom cheio com fonte clara; nos outros temas, botão de vidro no tom da cor
            child: Neon.theme == AppTheme.cappuccino
                ? FilledButton.icon(
                    onPressed: open,
                    icon: Icon(Icons.map_rounded, size: 15, color: Neon.creamText),
                    // FittedBox: o rótulo encolhe em vez de quebrar ("Embar-que") em coluna estreita
                    label: FittedBox(
                      fit: BoxFit.scaleDown,
                      child: Text(label,
                          maxLines: 1,
                          style: TextStyle(color: Neon.creamText, fontSize: 11, fontWeight: FontWeight.w800)),
                    ),
                    style: FilledButton.styleFrom(
                      backgroundColor: color,
                      padding: const EdgeInsets.symmetric(horizontal: 6),
                      shape: Radii.shape(Radii.sm),
                    ),
                  )
                : FilledButton.icon(
                    onPressed: open,
                    icon: Icon(Icons.map_rounded, size: 16, color: color),
                    label: FittedBox(
                      fit: BoxFit.scaleDown,
                      child: Text(_mapLabel(label),
                          maxLines: 1, style: TextStyle(color: color, fontSize: 12.5, fontWeight: FontWeight.w600)),
                    ),
                    style: FilledButton.styleFrom(
                      minimumSize: const Size(0, 38),
                      backgroundColor: color.withValues(alpha: Neon.isLight ? 0.10 : 0.16),
                      padding: const EdgeInsets.symmetric(horizontal: 6),
                      shape: Radii.shape(Radii.sm),
                    ),
                  ),
          ),
        ),
        const SizedBox(width: 6),
        SizedBox(
          width: 38,
          height: 38,
          child: IconButton(
            tooltip: 'Abrir no outro aparelho',
            padding: EdgeInsets.zero,
            style: IconButton.styleFrom(
              backgroundColor: color.withValues(alpha: Neon.isLight ? 0.10 : 0.16),
              shape: Radii.shape(Radii.sm),
            ),
            icon: Icon(Icons.send_to_mobile_rounded, size: 18, color: color),
            onPressed: toPeer,
          ),
        ),
      ],
    );
  }

  /// Data e hora completas: dd/MM/yy HH:mm:ss (ex: 10/11/26 14:03:21)
  static String _formatDateTime(int epochMs) {
    if (epochMs <= 0) return '';
    final dt = DateTime.fromMillisecondsSinceEpoch(epochMs);
    String two(int v) => v.toString().padLeft(2, '0');
    return '${two(dt.day)}/${two(dt.month)}/${two(dt.year % 100)} '
        '${two(dt.hour)}:${two(dt.minute)}:${two(dt.second)}';
  }

  /// Origem da etapa na linha do card; com "Marcadores" oculto em Exibição, nenhuma.
  String? _via(String? via) => showMarkers ? via : null;

  static String _viaLabel(String? via) {
    switch (via) {
      case 'clique':
        return ' (toque)';
      case 'tela':
        return ' (tela)';
      case 'manual':
        return ' (manual)';
      default:
        // 'marcador 1º' ou 'marcador 1º: "Cobrar pagamento"': teste dos Marcadores de Corrida (Semáforo) que marcou a
        // etapa e o texto que ele reconheceu
        final m = via == null ? null : RegExp(r'^marcador (\d+º)(?::\s*(.*))?$').firstMatch(via);
        if (m != null) {
          return m.group(2) == null ? ' (${m.group(1)} marcador)' : ' (${m.group(1)} marcador: ${m.group(2)})';
        }
        if (via == 'fim da anterior') return ' (fim da anterior)';
        // Acertado à mão (edição ou correção autorizada) e deduzido pelo app (ex.: fim pelo início da seguinte)
        if (via == 'editado') return ' (editado)';
        if (via != null && via.startsWith('inferido')) return ' (deduzido)';
        return '';
    }
  }

  /// Linha do ciclo de vida da corrida: Aceite → Deslocamento → Chegada → Embarque → Fim, com data e hora.
  Widget _lifecycleRow(IconData icon, String label, int epochMs, String? via, Color color) {
    return Padding(
      padding: const EdgeInsets.only(top: 3),
      child: Row(
        children: [
          Icon(icon, size: 13, color: color),
          const SizedBox(width: 5),
          Flexible(
            child: Text(
              '$label: ${_formatDateTime(epochMs)}${_viaLabel(via)}',
              style: TextStyle(color: color, fontSize: 11, fontWeight: FontWeight.w700),
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
            ),
          ),
        ],
      ),
    );
  }

  Widget _acceptedBadge() => Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
        decoration: ShapeDecoration(
          color: const Color(0xFF34C759).withValues(alpha: Neon.isLight ? 0.14 : 0.20),
          shape: const StadiumBorder(),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.check_circle_rounded, size: 14, color: Neon.okGreen),
            const SizedBox(width: 5),
            Text('Corrida aceita',
                style: TextStyle(color: Neon.okGreen, fontWeight: FontWeight.w700, fontSize: 12, letterSpacing: -0.1)),
          ],
        ),
      );

  Widget _statusBadge(Color statusColor, String statusLabel) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
        decoration: ShapeDecoration(
          color: statusColor.withValues(alpha: Neon.isLight ? 0.13 : 0.20),
          shape: const StadiumBorder(),
        ),
        child: Row(mainAxisSize: MainAxisSize.min, children: [
          Container(width: 7, height: 7, decoration: BoxDecoration(color: statusColor, shape: BoxShape.circle)),
          const SizedBox(width: 6),
          Text(
            statusLabel.isEmpty ? statusLabel : statusLabel[0] + statusLabel.substring(1).toLowerCase(),
            style: TextStyle(
                color: Neon.semaforoText(offer.overallStatus),
                fontWeight: FontWeight.w700,
                fontSize: 12,
                letterSpacing: -0.1),
          ),
        ]),
      );

  @override
  Widget build(BuildContext context) {
    final statusColor = Neon.forSemaforo(offer.overallStatus);
    final statusLabel = Neon.labelForSemaforo(offer.overallStatus);
    final timeStr = _formatTime(offer.time);
    // Nº de corridas do passageiro (ajuste do Semáforo; some quando desligado ou não lido no card)
    final tripsLabel = Native.showPassengerTrips.value ? offer.passengerTripsLabel : null;
    // Nome do passageiro antes da nota: ajuda a achar o card no Histórico
    final passenger = passengerShort(offer.passengerName);
    // R$/hora pelo tempo real, só quando muda o valor mostrado
    final realPerHour =
        (offer.realPerHour != null && offer.realPerHour!.round() != offer.perHour.round()) ? offer.realPerHour : null;
    // Celular: os selos dividiam a linha com o valor e o FittedBox encolhia o valor (27/11)
    final stackBadges = MediaQuery.sizeOf(context).width < 600;

    return GestureDetector(
      onLongPress: onLongPress,
      behavior: HitTestBehavior.opaque,
      child: NeonCard(
        color: offer.accepted ? const Color(0xFF22C55E) : statusColor,
        glowing: big || offer.accepted,
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            if (stackBadges) ...[
              // Wrap: em tela estreita (ou fonte grande) o segundo selo desce em vez de cortar
              Wrap(spacing: 6, runSpacing: 6, children: [
                if (offer.accepted) _acceptedBadge(),
                _statusBadge(statusColor, statusLabel),
              ]),
              const SizedBox(height: 8),
            ],
            Row(
              children: [
                Expanded(
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Flexible(
                        child: FittedBox(
                          fit: BoxFit.scaleDown,
                          alignment: Alignment.centerLeft,
                          child: Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              if (offer.adjustedFrom != null) ...[
                                Text(
                                  'R\$ ${offer.adjustedFrom!.toStringAsFixed(2).replaceAll('.', ',')}',
                                  semanticsLabel:
                                      'estimado R\$ ${offer.adjustedFrom!.toStringAsFixed(2).replaceAll('.', ',')}, pago',
                                  style: TextStyle(
                                    color: Neon.textDim,
                                    fontSize: big ? 17 : 14,
                                    fontWeight: FontWeight.w700,
                                    decoration: TextDecoration.lineThrough,
                                    decorationColor: Neon.textDim,
                                  ),
                                ),
                                const SizedBox(width: 6),
                              ],
                              Text(
                                'R\$ ${offer.price.toStringAsFixed(2).replaceAll('.', ',')}',
                                style: TextStyle(fontSize: big ? 28 : 20, fontWeight: FontWeight.w900),
                              ),
                              const SizedBox(width: 8),
                              Text(
                                '(${offer.source})',
                                style: TextStyle(color: Neon.textDim, fontSize: 12, fontWeight: FontWeight.bold),
                              ),
                              if (timeStr.isNotEmpty) ...[
                                const SizedBox(width: 6),
                                Container(
                                  padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                                  decoration: BoxDecoration(
                                    color: Neon.white.withValues(alpha: 0.08),
                                    borderRadius: BorderRadius.circular(5),
                                    border: Border.all(color: Neon.white12),
                                  ),
                                  child: Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      Icon(Icons.access_time_filled, size: 11, color: Neon.textDim),
                                      const SizedBox(width: 3),
                                      Text(
                                        timeStr,
                                        style:
                                            TextStyle(color: Neon.white70, fontSize: 11, fontWeight: FontWeight.bold),
                                      ),
                                    ],
                                  ),
                                ),
                              ],
                            ],
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
                if (!stackBadges) ...[
                  const SizedBox(width: 8),
                  if (offer.accepted) ...[_acceptedBadge(), const SizedBox(width: 6)],
                  _statusBadge(statusColor, statusLabel),
                ],
              ],
            ),
            const SizedBox(height: 10),
            Wrap(
              spacing: 6,
              runSpacing: 6,
              children: [
                // Distância ou tempo em branco no card: sem R\$/km ou R\$/h ("—"), não um valor inventado
                _metricBadge(
                  label: '\$/Km',
                  value: offer.totalKm <= 0 ? 'R\$ —' : 'R\$ ${offer.perKm.toStringAsFixed(2)}',
                  color: offer.totalKm <= 0 ? Neon.textDim : Neon.forSemaforo(offer.kmStatus),
                ),
                _metricBadge(
                  label: '\$/Hora',
                  value: offer.totalMin <= 0 ? 'R\$ —/h' : 'R\$ ${offer.perHour.toStringAsFixed(0)}/h',
                  color: offer.totalMin <= 0 ? Neon.textDim : Neon.forSemaforo(offer.hourStatus),
                  extra: realPerHour == null ? null : '→ R\$ ${realPerHour.toStringAsFixed(0)}/h real',
                  extraColor:
                      realPerHour != null && realPerHour > offer.perHour ? Neon.okGreen : const Color(0xFFF87171),
                ),
                if (offer.rating != null || tripsLabel != null || passenger != null)
                  _metricBadge(
                    label: passenger != null ? 'Passageiro' : 'Nota',
                    lead: passenger,
                    value: offer.rating != null ? '★ ${offer.rating!.toStringAsFixed(1)}' : '★ —',
                    color: Neon.forSemaforo(offer.ratingStatus),
                    // Ajuste do Semáforo "Nº de corridas do passageiro no histórico"
                    extra: tripsLabel == null ? null : '· $tripsLabel',
                    extraColor: Neon.textDim,
                  ),
              ],
            ),
            if (showDetails) ...[
              const SizedBox(height: 8),
              Text(
                '${offer.totalKm.toStringAsFixed(1)} km · ${offer.totalMin} min'
                '${offer.pickupKm > 0 ? ' (Busca: ${offer.pickupKm.toStringAsFixed(1)}km, Viagem: ${offer.tripKm.toStringAsFixed(1)}km)' : ''}',
                style: TextStyle(color: Neon.textDim, fontSize: 12),
              ),
            ],
            if (offer.feePct > 0 && offer.price > 0) ...[
              const SizedBox(height: 2),
              Text(
                'Repasse ao motorista R\$ ${offer.netPrice.toStringAsFixed(2).replaceAll('.', ',')}'
                ' (taxa ${offer.feePct.toStringAsFixed(offer.feePct % 1 == 0 ? 0 : 2).replaceAll('.', ',')}%'
                '${offer.feeFromOffer ? ' do card' : ' padrão'}: ${_inDriveFeeText(offer)})',
                style: TextStyle(
                  color: offer.feeFromOffer ? Neon.lime : Neon.cyan,
                  fontSize: 11.5,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ],
            if (offer.cancelFee > 0) ...[
              const SizedBox(height: 2),
              Text(
                'Taxa de deslocamento +R\$ ${offer.cancelFee.toStringAsFixed(2).replaceAll('.', ',')} (paga no cancelamento, conta nos ganhos)',
                style: TextStyle(color: Neon.lime, fontSize: 11.5, fontWeight: FontWeight.w700),
              ),
            ],
            if (offer.tip > 0) ...[
              const SizedBox(height: 2),
              Text(
                'Extra/gorjeta +R\$ ${offer.tip.toStringAsFixed(2).replaceAll('.', ',')} (sem taxa)'
                ' · Total ao motorista R\$ ${offer.netPrice.toStringAsFixed(2).replaceAll('.', ',')}',
                style: TextStyle(color: Neon.lime, fontSize: 11.5, fontWeight: FontWeight.w700),
              ),
            ],
            if (offer.toll > 0) ...[
              const SizedBox(height: 2),
              Text(
                'Pedágio −R\$ ${offer.toll.toStringAsFixed(2).replaceAll('.', ',')} (pago por você, sai do líquido)'
                '${offer.operatingCost == null || offer.operatingCost! <= 0 ? ' · Líquido R\$ ${(offer.netPrice - offer.toll).toStringAsFixed(2).replaceAll('.', ',')}' : ''}',
                style: TextStyle(color: Neon.amber, fontSize: 11.5, fontWeight: FontWeight.w700),
              ),
            ],
            if (showDetails && offer.operatingCost != null && offer.operatingCost! > 0) ...[
              const SizedBox(height: 2),
              Text(
                'Custo operacional R\$ ${offer.operatingCost!.toStringAsFixed(2).replaceAll('.', ',')}'
                ' · Líquido R\$ ${(offer.netPrice - offer.operatingCost! - offer.toll).toStringAsFixed(2).replaceAll('.', ',')}'
                '${offer.costPerKm != null ? ' (R\$ ${offer.costPerKm!.toStringAsFixed(3).replaceAll('.', ',')}/km)' : ''}',
                style: TextStyle(
                  color: offer.netPrice - offer.operatingCost! - offer.toll < 0 ? Neon.red : const Color(0xFF22C55E),
                  fontSize: 11.5,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ],
            if (offer.manual) ...[
              const SizedBox(height: 4),
              Row(
                children: [
                  Icon(Icons.edit_note_rounded, size: 14, color: Neon.magenta),
                  const SizedBox(width: 4),
                  Text('Manual', style: TextStyle(color: Neon.magenta, fontSize: 10.5, fontWeight: FontWeight.w800)),
                  if (offer.note != null && offer.note!.isNotEmpty) ...[
                    const SizedBox(width: 6),
                    Expanded(
                      child: Text('· ${offer.note!}',
                          style: TextStyle(color: Neon.textDim, fontSize: 11), overflow: TextOverflow.ellipsis),
                    ),
                  ],
                ],
              ),
            ],
            if (showAddresses && (offer.addressLabel(pickup: true) ?? offer.addressLabel(pickup: false)) != null) ...[
              const SizedBox(height: 4),
              if (offer.addressLabel(pickup: true) case final text?) ...[
                _addressLine('○', text, offer.addressNote(pickup: true)),
                if (offer.pickupBairroCorreios != null && text != OfferRecord.addressUnread)
                  _correiosLine(offer.pickupBairroCorreios!, offer.pickupBairroDiffers),
              ],
              if (offer.addressLabel(pickup: false) case final text?) ...[
                _addressLine('●', text, offer.addressNote(pickup: false)),
                if (offer.dropoffBairroCorreios != null && text != OfferRecord.addressUnread)
                  _correiosLine(offer.dropoffBairroCorreios!, offer.dropoffBairroDiffers),
              ],
            ],
            if ((offer.pickupAddress ?? '').isNotEmpty || (offer.dropoffAddress ?? '').isNotEmpty) ...[
              SizedBox(height: showAddresses ? 6 : 4),
              // Mesmos botões da notificação: MAPA EMB. e MAPA DEST. (abre o mapa/Street View do endereço).
              // Sempre visíveis, mesmo com os endereços ocultos.
              Row(
                children: [
                  if ((offer.pickupAddress ?? '').isNotEmpty)
                    Expanded(child: _mapButton(context, 'MAPA EMB.', offer.pickupAddress!, Neon.cyan)),
                  if ((offer.pickupAddress ?? '').isNotEmpty && (offer.dropoffAddress ?? '').isNotEmpty)
                    const SizedBox(width: 8),
                  if ((offer.dropoffAddress ?? '').isNotEmpty)
                    Expanded(child: _mapButton(context, 'MAPA DEST.', offer.dropoffAddress!, Neon.magenta)),
                ],
              ),
            ],
            if (offer.reservation) ...[
              const SizedBox(height: 4),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                decoration: BoxDecoration(
                  color: Neon.amber.withValues(alpha: 0.15),
                  borderRadius: BorderRadius.circular(6),
                  border: Border.all(color: Neon.amber.withValues(alpha: 0.5)),
                ),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(Icons.event_rounded, size: 12, color: Neon.amber),
                    SizedBox(width: 4),
                    Text('Reserva', style: TextStyle(color: Neon.amber, fontSize: 10.5, fontWeight: FontWeight.w800)),
                  ],
                ),
              ),
            ],
            if (offer.offerPrice != null && (offer.offerPrice! - offer.price).abs() >= 0.01) ...[
              const SizedBox(height: 3),
              Text(
                'Valor combinado R\$ ${offer.price.toStringAsFixed(2).replaceAll('.', ',')} '
                '(oferta inicial R\$ ${offer.offerPrice!.toStringAsFixed(2).replaceAll('.', ',')})',
                style: TextStyle(color: Neon.lime, fontSize: 11, fontWeight: FontWeight.w700),
              ),
            ],
            if (offer.acceptedAt != null ||
                offer.arrivedAt != null ||
                offer.tripStartedAt != null ||
                offer.tripEndedAt != null ||
                offer.canceledAt != null) ...[
              const SizedBox(height: 4),
              if (offer.acceptedAt != null)
                _lifecycleRow(
                    Icons.check_circle_rounded, 'Aceita', offer.acceptedAt!, _via(offer.acceptedVia), Neon.okGreen),
              // Aceita durante outra corrida: o deslocamento ao embarque começou no fim da anterior
              if (offer.travelStartAt != null &&
                  offer.acceptedAt != null &&
                  offer.travelStartAt! - offer.acceptedAt! >= 60000)
                _lifecycleRow(Icons.directions_car_rounded, 'Deslocamento', offer.travelStartAt!,
                    _via('fim da anterior'), Neon.cyan),
              if (offer.bidNotTakenAt != null)
                _lifecycleRow(Icons.call_missed_outgoing_rounded, 'Contraproposta não veio', offer.bidNotTakenAt!, null,
                    Neon.textDim),
              if (offer.arrivedAt != null)
                _lifecycleRow(Icons.place_rounded, 'Chegada', offer.arrivedAt!, _via(offer.arrivedVia), Neon.amber),
              if (offer.tripStartedAt != null)
                _lifecycleRow(
                    Icons.hail_rounded, 'Embarque', offer.tripStartedAt!, _via(offer.tripStartedVia), Neon.cyan),
              if (offer.tripEndedAt != null)
                _lifecycleRow(Icons.flag_rounded, 'Fim', offer.tripEndedAt!, _via(offer.tripEndedVia), Neon.white70),
              if (campaignTag != null)
                Padding(
                  padding: const EdgeInsets.only(top: 2),
                  child: Row(children: [
                    Icon(Icons.emoji_events_rounded, size: 14, color: Neon.amber),
                    const SizedBox(width: 6),
                    Expanded(
                      child: Text(campaignTag!,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(color: Neon.amber, fontSize: 11, fontWeight: FontWeight.w700)),
                    ),
                  ]),
                ),
              if (offer.canceledAt != null)
                _lifecycleRow(
                  Icons.cancel_rounded,
                  offer.canceledBy == 'passageiro'
                      ? 'Cancelada pelo passageiro'
                      : offer.canceledBy == 'motorista'
                          ? 'Cancelada por você'
                          : 'Cancelada',
                  offer.canceledAt!,
                  offer.canceledBy == 'manual' ? 'manual' : null,
                  const Color(0xFFF87171),
                ),
            ],
            if (offer.actualDurationMin != null) ...[
              const SizedBox(height: 6),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                decoration: BoxDecoration(
                  color: (offer.durationArrow == 'UP'
                          ? const Color(0xFF22C55E)
                          : (offer.durationArrow == 'DOWN' ? const Color(0xFFEF4444) : Neon.white24))
                      .withValues(alpha: 0.15),
                  borderRadius: BorderRadius.circular(6),
                  border: Border.all(
                    color: offer.durationArrow == 'UP'
                        ? const Color(0xFF22C55E)
                        : (offer.durationArrow == 'DOWN' ? const Color(0xFFEF4444) : Neon.white30),
                    width: 1,
                  ),
                ),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(
                      offer.durationArrow == 'UP'
                          ? Icons.arrow_upward_rounded
                          : (offer.durationArrow == 'DOWN'
                              ? Icons.arrow_downward_rounded
                              : Icons.compare_arrows_rounded),
                      size: 15,
                      color: offer.durationArrow == 'UP'
                          ? Neon.okGreen
                          : (offer.durationArrow == 'DOWN' ? const Color(0xFFF87171) : Neon.white70),
                    ),
                    const SizedBox(width: 5),
                    Flexible(
                      child: Text(
                        'Previsto: ${offer.totalMin} min · Real: ${offer.actualDurationMin} min'
                        '${offer.durationDiffMin != null && offer.durationDiffMin != 0 ? " (${offer.durationDiffMin! > 0 ? "+${offer.durationDiffMin}" : "${offer.durationDiffMin}"} min)" : ""}',
                        style: TextStyle(
                          color: offer.durationArrow == 'UP'
                              ? Neon.okGreen
                              : (offer.durationArrow == 'DOWN' ? const Color(0xFFF87171) : Neon.white70),
                          fontSize: 11.5,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ] else if (offer.tripStartedAt != null && offer.tripEndedAt == null && !offer.isCanceled) ...[
              const SizedBox(height: 6),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                decoration: BoxDecoration(
                  color: Neon.cyan.withValues(alpha: 0.15),
                  borderRadius: BorderRadius.circular(6),
                  border: Border.all(color: Neon.cyan.withValues(alpha: 0.4)),
                ),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(Icons.navigation_rounded, size: 14, color: Neon.cyan),
                    const SizedBox(width: 5),
                    Flexible(
                      child: Text(
                        'Corrida em andamento (iniciada em ${_formatDateTime(offer.tripStartedAt!)})',
                        style: TextStyle(color: Neon.cyan, fontSize: 11, fontWeight: FontWeight.bold),
                        softWrap: true,
                      ),
                    ),
                  ],
                ),
              ),
            ],
            if (offer.overallStatus == 'PURPLE' || offer.overallStatus == 'BAD' || offer.badReason != null) ...[
              const SizedBox(height: 8),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3.5),
                decoration: BoxDecoration(
                  color: (offer.overallStatus == 'PURPLE' ? const Color(0xFF9333EA) : const Color(0xFFEF4444))
                      .withValues(alpha: 0.15),
                  borderRadius: BorderRadius.circular(6),
                  border: Border.all(
                    color: (offer.overallStatus == 'PURPLE' ? const Color(0xFF9333EA) : const Color(0xFFEF4444))
                        .withValues(alpha: 0.5),
                  ),
                ),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(
                      offer.overallStatus == 'PURPLE' ? Icons.block : Icons.warning_amber_rounded,
                      size: 13,
                      color: Neon.isLight
                          ? (offer.overallStatus == 'PURPLE' ? const Color(0xFF6B21A8) : const Color(0xFF991B1B))
                          : (offer.overallStatus == 'PURPLE' ? const Color(0xFFD8B4FE) : const Color(0xFFFCA5A5)),
                    ),
                    const SizedBox(width: 5),
                    Flexible(
                      child: Text(
                        offer.overallStatus == 'PURPLE'
                            ? (offer.badReason ?? 'Área de Risco')
                            : 'Motivo: ${offer.badReason ?? (offer.kmStatus == 'BAD' && offer.hourStatus == 'BAD' ? 'R\$/Hora e R\$/Km' : (offer.kmStatus == 'BAD' ? 'R\$/Km' : 'R\$/Hora'))}',
                        style: TextStyle(
                          color: Neon.isLight
                              ? (offer.overallStatus == 'PURPLE' ? const Color(0xFF581C87) : const Color(0xFF7F1D1D))
                              : (offer.overallStatus == 'PURPLE' ? const Color(0xFFE9D5FF) : const Color(0xFFFEE2E2)),
                          fontSize: 11,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }

  Widget _metricBadge(
      {required String label,
      required String value,
      required Color color,
      String? lead,
      String? extra,
      Color? extraColor}) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4.5),
      decoration: ShapeDecoration(
        color: color.withValues(alpha: Neon.isLight ? 0.10 : 0.16),
        shape: Radii.shape(Radii.sm - 2),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text('$label ', style: TextStyle(color: Neon.textDim, fontSize: 11.5, fontWeight: FontWeight.w500)),
          if (lead != null) ...[
            Text(lead, style: TextStyle(color: Neon.white, fontWeight: FontWeight.w800, fontSize: 11.5)),
            const SizedBox(width: 5),
          ],
          Text(value, style: TextStyle(color: color, fontWeight: FontWeight.w800, fontSize: 11.5)),
          if (extra != null) ...[
            const SizedBox(width: 5),
            Text(extra, style: TextStyle(color: extraColor ?? color, fontWeight: FontWeight.w800, fontSize: 11.5)),
          ],
        ],
      ),
    );
  }
}
