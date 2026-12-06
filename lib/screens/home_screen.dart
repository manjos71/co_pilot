import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';
import 'settings_screen.dart';
import '../widgets/semaforo_tarja.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, required this.active});

  final bool active;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  bool _accessibilityOn = false;
  AppSettings _settings = const AppSettings();
  List<OfferRecord> _history = const [];
  String _versionDisplay = '';
  Timer? _timer;
  String? _googleEmail; // conta Google conectada (backup no Drive)
  String? _driveBusy; // ação do Drive em andamento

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
        Native.getHistory(),
        Native.getAppVersion(),
      ]);
      if (!mounted) return;
      final verInfo = results[3] as Map<String, dynamic>;
      setState(() {
        _accessibilityOn = results[0] as bool;
        _settings = results[1] as AppSettings;
        _history = (results[2] as List<OfferRecord>).where((o) => o.price >= 4.0).toList();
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

  Future<void> _setSaveVideos(bool on) async {
    final next = _settings.copyWith(saveVideos: on);
    setState(() => _settings = next);
    await Native.saveSettings(next);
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
          title: Text(kind == 'historico' ? 'Restaurar histórico da conta Google?' : 'Restaurar backup geral da conta Google?'),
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
      _snack(kind == 'historico'
          ? '✓ Histórico restaurado: ${r['historyCount'] ?? 0} corrida(s) nova(s) somadas.'
          : '✓ Backup geral restaurado (${r['mapsCount'] ?? 0} mapa(s), ${r['promptsCount'] ?? 0} prompt(s) novo(s)).', true);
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
            content: Text('✓ Backup geral (sem histórico) gerado. Escolha "Salvar no Drive" para guardar na sua conta Google.'),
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
        dateStr = '${dt.day.toString().padLeft(2, '0')}/${dt.month.toString().padLeft(2, '0')}/${dt.year} ${dt.hour.toString().padLeft(2, '0')}:${dt.minute.toString().padLeft(2, '0')}';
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
                'Deseja restaurar as configurações e dados deste backup?',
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
                    Text('• Data do Backup: $dateStr', style: TextStyle(color: Neon.white, fontSize: 12.5, fontWeight: FontWeight.w600)),
                    const SizedBox(height: 4),
                    Text('• Mapas e Zonas Cadastradas: $mapsCount', style: TextStyle(color: Neon.cyan, fontSize: 12)),
                    const SizedBox(height: 4),
                    Text('• Corridas no Histórico: ${historyList.length}', style: TextStyle(color: Neon.lime, fontSize: 12)),
                    const SizedBox(height: 4),
                    Text('• Prompts da IA Salvos: ${promptsList.length}', style: TextStyle(color: Neon.purple, fontSize: 12)),
                  ],
                ),
              ),
              const SizedBox(height: 12),
              Text(
                'O histórico do backup é SOMADO ao atual (nada é apagado). As configurações do backup substituem as atuais, menos os ajustes próprios deste aparelho.',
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
          const SnackBar(
            content: Text('✓ Backup restaurado com sucesso! Configurações, mapas e histórico atualizados.'),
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

  Future<void> _showItemOptionsHome(OfferRecord item) async {
    final action = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: Neon.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(16)),
      ),
      builder: (ctx) => SafeArea(
        child: Padding(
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
              ListTile(
                leading: Icon(
                  item.accepted ? Icons.check_circle : Icons.check_circle_outline,
                  color: const Color(0xFF22C55E),
                  size: 24,
                ),
                title: Text(
                  item.accepted ? 'Desmarcar Corrida Aceita' : 'Marcar como Corrida Aceita',
                  style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 14),
                ),
                subtitle: Text(
                  item.accepted ? 'Remover status de aceita' : 'Registrar que esta corrida foi concluída',
                  style: TextStyle(color: Neon.textDim, fontSize: 12),
                ),
                onTap: () => Navigator.pop(ctx, 'toggle'),
              ),
              Divider(color: Neon.white12),
              ListTile(
                leading: Icon(Icons.delete_outline, color: Neon.red, size: 24),
                title: Text(
                  'Excluir Corrida do Histórico',
                  style: TextStyle(color: Neon.red, fontWeight: FontWeight.bold, fontSize: 14),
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
    );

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

  void _showWhatsNewDialog(BuildContext context) {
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
                  title: 'Tarja Roxa Sem Confundir Bairro, Valor ou Avenida; Lista da 99; Corrida em Dinheiro; Pedágio (v1.5.37)',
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
                  description: 'O número da versão instalada aparece ao lado do título HISTÓRICO, para conferir rápido nos dois aparelhos.',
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
                  description:
                      'Bluetooth e Wi-Fi não travam mais na troca do histórico entre celular e tablet.',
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
                      _rowInfo('Distância Total', '${rec.totalKm.toStringAsFixed(1)} km (Emb: ${rec.pickupKm.toStringAsFixed(1)}km, Viag: ${rec.tripKm.toStringAsFixed(1)}km)'),
                      _rowInfo('Tempo Estimado', '${rec.totalMin} min (Emb: ${rec.pickupMin}min, Viag: ${rec.tripMin}min)'),
                      if (rec.rating != null)
                        _rowInfo('Nota Passageiro', '★ ${rec.rating!.toStringAsFixed(2)}'),
                      _rowInfo('Ganho / Km', 'R\$ ${rec.perKm.toStringAsFixed(2)}/km (${rec.kmStatus})'),
                      _rowInfo('Ganho / Hora', 'R\$ ${rec.perHour.toStringAsFixed(2)}/h (${rec.hourStatus})'),
                      if (rec.realPerHour != null)
                        _rowInfo('Ganho / Hora real',
                            'R\$ ${rec.realPerHour!.toStringAsFixed(2)}/h (${rec.actualDurationMin} min em vez de ${rec.totalMin})'),
                      if (rec.badReason != null)
                        _rowInfo('Motivo', rec.badReason!),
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

  @override
  Widget build(BuildContext context) {
    final today = _today;
    final goodCount = today.where((o) => o.overallStatus == 'GOOD').length;
    final badCount = today.where((o) => o.overallStatus == 'BAD').length;

    return RefreshIndicator(
      color: Neon.cyan,
      backgroundColor: Neon.surface,
      onRefresh: _refresh,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
        children: [
          _Header(
            versionText: _versionDisplay,
            onHelp: () => _showWhatsNewDialog(context),
          ),
          const SizedBox(height: 18),

          // Status do Serviço de Acessibilidade
          _StatusCard(on: _accessibilityOn, onOpen: Native.openAccessibilitySettings),
          const SizedBox(height: 14),

          // Card do amigão / Tarja Flutuante
          NeonCard(
            color: Neon.cyan,
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
            child: Row(
              children: [
                Icon(Icons.picture_in_picture_alt, color: Neon.cyan, size: 26),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Amigão (Tarja na Tela)',
                        style: TextStyle(fontWeight: FontWeight.w800, fontSize: 15),
                      ),
                      Text(
                        'Mostra \$/Km e \$/Hora sobre Uber, 99 e inDrive',
                        style: TextStyle(color: Neon.textDim, fontSize: 12),
                      ),
                    ],
                  ),
                ),
                Switch(value: _settings.overlayEnabled, onChanged: _setOverlay),
              ],
            ),
          ),
          const SizedBox(height: 14),

          // Card de Leitura de Prints via OCR
          _OcrScanCard(onAnalyze: _analyzeScreenshot),
          const SizedBox(height: 14),

          // Card de Armazenamento: Salvar Prints e Gravação de Vídeo do Interior
          NeonCard(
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
                      value: _settings.saveVideos,
                      activeTrackColor: const Color(0xFF38BDF8),
                      onChanged: _setSaveVideos,
                    ),
                  ],
                ),

                if (_settings.saveScreenshots || _settings.saveVideos) ...[
                  Divider(color: Neon.white12, height: 20),
                  Text(
                    'Local de Armazenamento (Prints e Vídeos):',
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
                                _settings.customStorageDirPath != null ? 'Pasta Personalizada:' : 'Galeria Padrão do Android:',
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
          ),
          const SizedBox(height: 14),

          // Card de Backup e Restauração (Local / Nuvem)
          NeonCard(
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
                      child: Text(_googleEmail != null ? 'SAIR' : 'ENTRAR', style: TextStyle(color: Neon.cyan, fontWeight: FontWeight.bold)),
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
                  Expanded(child: _driveButton('SALVAR HISTÓRICO', Icons.cloud_upload_rounded, 'historico', restore: false)),
                  const SizedBox(width: 8),
                  Expanded(child: _driveButton('RESTAURAR HISTÓRICO', Icons.cloud_download_rounded, 'historico', restore: true)),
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
          ),
          const SizedBox(height: 14),

          // Estatísticas do dia com cores do semáforo
          Row(
            children: [
              Expanded(
                child: _Stat(
                  label: 'Lidas hoje',
                  value: '${today.length}',
                  color: Neon.cyan,
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: _Stat(
                  label: 'Boas (Verde)',
                  value: '$goodCount',
                  color: const Color(0xFF22C55E),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: _Stat(
                  label: 'Ruins (Vermelho)',
                  value: '$badCount',
                  color: const Color(0xFFEF4444),
                ),
              ),
            ],
          ),
          const SizedBox(height: 18),

          // Última Oferta Lida
          Row(
            children: [
              Text(
                'ÚLTIMA CORRIDA LIDA',
                style: TextStyle(
                  color: Neon.textDim,
                  fontSize: 12,
                  letterSpacing: 2,
                  fontWeight: FontWeight.w800,
                ),
              ),
              const Spacer(),
              if (_history.isNotEmpty)
                Text(
                  _history.first.source,
                  style: TextStyle(color: Neon.cyan, fontSize: 12, fontWeight: FontWeight.bold),
                ),
            ],
          ),
          const SizedBox(height: 8),

          if (_history.isEmpty)
            NeonCard(
              color: Neon.surfaceHi,
              child: Column(
                children: [
                  Icon(Icons.radar, color: Neon.textDim, size: 36),
                  const SizedBox(height: 8),
                  Text(
                    'Nenhuma oferta lida ainda.',
                    style: TextStyle(color: Neon.white, fontWeight: FontWeight.bold),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    'Ative o serviço de Acessibilidade e abra o app de corridas (Uber, 99 ou inDrive) para ver a tarja.',
                    textAlign: TextAlign.center,
                    style: TextStyle(color: Neon.textDim, fontSize: 12),
                  ),
                  const SizedBox(height: 12),
                  OutlinedButton.icon(
                    onPressed: () => Native.testOverlay(),
                    icon: const Icon(Icons.play_arrow, size: 18),
                    label: const Text('Simular leitura de corrida'),
                    style: OutlinedButton.styleFrom(
                      foregroundColor: Neon.cyan,
                      side: BorderSide(color: Neon.cyan),
                    ),
                  ),
                ],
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
          const SizedBox(height: 24),
          // Tela dividida, conexão entre aparelhos, sincronização e custos do veículo
          SettingsScreen(section: SettingsSection.configuracoes, active: widget.active),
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
                  Text(
                    'AMIGÃO',
                    style: TextStyle(
                      fontSize: 22,
                      fontWeight: FontWeight.w900,
                      letterSpacing: 3,
                      color: Neon.cyan,
                      shadows: [Shadow(color: Neon.cyan, blurRadius: 12)],
                    ),
                  ),
                  if (versionText != null && versionText!.isNotEmpty)
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                      decoration: BoxDecoration(
                        color: Neon.cyan.withValues(alpha: 0.15),
                        borderRadius: BorderRadius.circular(6),
                        border: Border.all(color: Neon.cyan.withValues(alpha: 0.4), width: 1),
                      ),
                      child: Text(
                        versionText!,
                        style: TextStyle(
                          fontSize: 10.5,
                          fontWeight: FontWeight.w800,
                          color: Neon.cyan,
                          letterSpacing: 0.5,
                        ),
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

class _StatusCard extends StatelessWidget {
  const _StatusCard({required this.on, required this.onOpen});

  final bool on;
  final VoidCallback onOpen;

  @override
  Widget build(BuildContext context) {
    final color = on ? Neon.lime : Neon.red;
    return NeonCard(
      color: color,
      glowing: true,
      child: Row(
        children: [
          Icon(on ? Icons.check_circle : Icons.error_outline, color: color, size: 30),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  on ? 'Leitura ativa (Semáforo ON)' : 'Leitura desligada',
                  style: TextStyle(color: color, fontWeight: FontWeight.w800, fontSize: 15),
                ),
                const SizedBox(height: 2),
                Text(
                  on
                      ? 'Lendo ofertas em segundo plano sobre os apps.'
                      : 'Ative o Amigão em Acessibilidade para ler as corridas.',
                  style: TextStyle(color: Neon.textDim, fontSize: 12),
                ),
              ],
            ),
          ),
          if (!on)
            TextButton(
              onPressed: onOpen,
              style: TextButton.styleFrom(foregroundColor: Neon.lime),
              child: const Text('ATIVAR'),
            ),
        ],
      ),
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat({required this.label, required this.value, required this.color});

  final String label;
  final String value;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return NeonCard(
      color: color,
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
      child: Column(
        children: [
          Text(
            value,
            style: TextStyle(
              color: color,
              fontSize: 22,
              fontWeight: FontWeight.w900,
              shadows: [Shadow(color: color, blurRadius: 8)],
            ),
          ),
          const SizedBox(height: 4),
          Text(
            label,
            textAlign: TextAlign.center,
            style: TextStyle(color: Neon.textDim, fontSize: 11),
          ),
        ],
      ),
    );
  }
}

/// Cartão detalhado de uma oferta no histórico
class OfferTile extends StatelessWidget {
  const OfferTile({
    super.key,
    required this.offer,
    this.big = false,
    this.onLongPress,
  });

  final OfferRecord offer;
  final bool big;
  final VoidCallback? onLongPress;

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

  /// Botão de mapa do card: o modo de trabalho deste aparelho decide onde abre o Street View/Rota (aqui ou no
  /// outro aparelho). O ícone ao lado envia sempre ao outro aparelho.
  Widget _mapButton(BuildContext context, String label, String address, Color color) {
    final messenger = ScaffoldMessenger.of(context);
    Future<void> toPeer() async {
      messenger.showSnackBar(const SnackBar(content: Text('Enviando ao outro aparelho…'), duration: Duration(seconds: 6)));
      final r = await Native.linkSend('map', address);
      messenger.hideCurrentSnackBar();
      messenger.showSnackBar(SnackBar(content: Text(r.message), backgroundColor: r.success ? const Color(0xFF15803D) : Neon.red));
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
            height: 34,
            // Cappuccino: fundo marrom cheio com fonte clara; nos outros temas, o botão vazado de sempre
            child: Neon.theme == AppTheme.cappuccino
                ? FilledButton.icon(
                    onPressed: open,
                    icon: Icon(Icons.map_rounded, size: 15, color: Neon.creamText),
                    label: Text(label, style: TextStyle(color: Neon.creamText, fontSize: 11, fontWeight: FontWeight.w800)),
                    style: FilledButton.styleFrom(
                      backgroundColor: color,
                      padding: const EdgeInsets.symmetric(horizontal: 6),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                    ),
                  )
                : OutlinedButton.icon(
                    onPressed: open,
                    icon: Icon(Icons.map_rounded, size: 15, color: color),
                    label: Text(label, style: TextStyle(color: color, fontSize: 11, fontWeight: FontWeight.w800)),
                    style: OutlinedButton.styleFrom(
                      padding: const EdgeInsets.symmetric(horizontal: 6),
                      side: BorderSide(color: color.withValues(alpha: 0.6)),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                    ),
                  ),
          ),
        ),
        SizedBox(
          width: 34,
          height: 34,
          child: IconButton(
            tooltip: 'Abrir no outro aparelho',
            padding: EdgeInsets.zero,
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

  static String _viaLabel(String? via) {
    switch (via) {
      case 'clique':
        return ' (toque)';
      case 'tela':
        return ' (tela)';
      case 'manual':
        return ' (manual)';
      default:
        return '';
    }
  }

  /// Linha do ciclo de vida da corrida: Aceite → Início → Fim, com data e hora.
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
              overflow: TextOverflow.ellipsis,
            ),
          ),
        ],
      ),
    );
  }

  Widget _acceptedBadge() => Container(
    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
    decoration: BoxDecoration(
      color: const Color(0xFF15803D).withValues(alpha: Neon.isLight ? 0.14 : 0.3),
      borderRadius: BorderRadius.circular(20),
      border: Border.all(color: Neon.isLight ? const Color(0xFF166534) : const Color(0xFF22C55E), width: 1.5),
      boxShadow: [
        BoxShadow(
          color: const Color(0xFF22C55E).withValues(alpha: 0.25),
          blurRadius: 6,
          spreadRadius: 1,
        ),
      ],
    ),
    child: Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Icon(Icons.check_circle_rounded, size: 13, color: Neon.okGreen),
        SizedBox(width: 4),
        Text(
          'CORRIDA ACEITA',
          style: TextStyle(
            color: Neon.okGreen,
            fontWeight: FontWeight.w900,
            fontSize: 11,
            letterSpacing: 0.5,
          ),
        ),
      ],
    ),
  );

  Widget _statusBadge(Color statusColor, String statusLabel) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
    decoration: BoxDecoration(
      color: statusColor.withValues(alpha: 0.15),
      borderRadius: BorderRadius.circular(20),
      border: Border.all(color: statusColor),
    ),
    child: Text(
      statusLabel,
      style: TextStyle(color: Neon.semaforoText(offer.overallStatus), fontWeight: FontWeight.w900, fontSize: 12),
    ),
  );

  @override
  Widget build(BuildContext context) {
    final statusColor = Neon.forSemaforo(offer.overallStatus);
    final statusLabel = Neon.labelForSemaforo(offer.overallStatus);
    final timeStr = _formatTime(offer.time);
    // R$/hora pelo tempo real, só quando muda o valor mostrado
    final realPerHour = (offer.realPerHour != null && offer.realPerHour!.round() != offer.perHour.round()) ? offer.realPerHour : null;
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
              Row(children: [
                if (offer.accepted) ...[_acceptedBadge(), const SizedBox(width: 6)],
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
                                        style: TextStyle(color: Neon.white70, fontSize: 11, fontWeight: FontWeight.bold),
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
              _metricBadge(
                label: '\$/Km',
                value: 'R\$ ${offer.perKm.toStringAsFixed(2)}',
                color: Neon.forSemaforo(offer.kmStatus),
              ),
              _metricBadge(
                label: '\$/Hora',
                value: 'R\$ ${offer.perHour.toStringAsFixed(0)}/h',
                color: Neon.forSemaforo(offer.hourStatus),
                extra: realPerHour == null ? null : '→ R\$ ${realPerHour.toStringAsFixed(0)}/h real',
                extraColor: realPerHour != null && realPerHour > offer.perHour ? Neon.okGreen : const Color(0xFFF87171),
              ),
              if (offer.rating != null)
                _metricBadge(
                  label: 'Nota',
                  value: '★ ${offer.rating!.toStringAsFixed(1)}',
                  color: Neon.forSemaforo(offer.ratingStatus),
                ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            '${offer.totalKm.toStringAsFixed(1)} km · ${offer.totalMin} min'
            '${offer.pickupKm > 0 ? ' (Busca: ${offer.pickupKm.toStringAsFixed(1)}km, Viagem: ${offer.tripKm.toStringAsFixed(1)}km)' : ''}',
            style: TextStyle(color: Neon.textDim, fontSize: 12),
          ),
          if (offer.feePct > 0 && offer.price > 0) ...[
            const SizedBox(height: 2),
            Text(
              'Repasse ao motorista R\$ ${offer.netPrice.toStringAsFixed(2).replaceAll('.', ',')}'
              ' (taxa ${offer.feePct.toStringAsFixed(offer.feePct % 1 == 0 ? 0 : 2).replaceAll('.', ',')}%'
              '${offer.feeFromOffer ? ' do card' : ' padrão'}: −R\$ ${offer.feeValue.toStringAsFixed(2).replaceAll('.', ',')})',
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
          if (offer.operatingCost != null && offer.operatingCost! > 0) ...[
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
          if ((offer.pickupAddress ?? '').isNotEmpty || (offer.dropoffAddress ?? '').isNotEmpty) ...[
            const SizedBox(height: 4),
            if ((offer.pickupAddress ?? '').isNotEmpty)
              Text('○ ${offer.pickupAddress}',
                  style: TextStyle(color: Neon.textDim, fontSize: 11), maxLines: 1, overflow: TextOverflow.ellipsis),
            if ((offer.dropoffAddress ?? '').isNotEmpty)
              Text('● ${offer.dropoffAddress}',
                  style: TextStyle(color: Neon.textDim, fontSize: 11), maxLines: 1, overflow: TextOverflow.ellipsis),
            const SizedBox(height: 6),
            // Mesmos botões da notificação: MAPA EMB. e MAPA DEST. (abre o mapa/Street View do endereço)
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
          if (offer.acceptedAt != null || offer.arrivedAt != null || offer.tripStartedAt != null || offer.tripEndedAt != null || offer.canceledAt != null) ...[
            const SizedBox(height: 4),
            if (offer.acceptedAt != null)
              _lifecycleRow(Icons.check_circle_rounded, 'Aceita', offer.acceptedAt!, offer.acceptedVia, Neon.okGreen),
            if (offer.arrivedAt != null)
              _lifecycleRow(Icons.place_rounded, 'Chegada', offer.arrivedAt!, offer.arrivedVia, Neon.amber),
            if (offer.tripStartedAt != null)
              _lifecycleRow(Icons.play_circle_fill_rounded, 'Início', offer.tripStartedAt!, offer.tripStartedVia, Neon.cyan),
            if (offer.tripEndedAt != null)
              _lifecycleRow(Icons.flag_rounded, 'Fim', offer.tripEndedAt!, null, Neon.white70),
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
                  Text(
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

  Widget _metricBadge({required String label, required String value, required Color color, String? extra, Color? extraColor}) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 3.5),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.12),
        borderRadius: BorderRadius.circular(6),
        border: Border.all(color: color.withValues(alpha: 0.5)),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text('$label: ', style: TextStyle(color: Neon.textDim, fontSize: 11)),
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

class _OcrScanCard extends StatelessWidget {
  const _OcrScanCard({required this.onAnalyze});
  final VoidCallback onAnalyze;

  @override
  Widget build(BuildContext context) {
    return NeonCard(
      color: Neon.lime,
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      child: Row(
        children: [
          Container(
            width: 42,
            height: 42,
            decoration: BoxDecoration(
              color: Neon.lime.withValues(alpha: 0.15),
              borderRadius: BorderRadius.circular(10),
              border: Border.all(color: Neon.lime.withValues(alpha: 0.4)),
            ),
            child: Icon(Icons.add_photo_alternate, color: Neon.lime, size: 22),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Analisar Print da Galeria',
                  style: TextStyle(fontWeight: FontWeight.w800, fontSize: 14, color: Neon.white),
                ),
                SizedBox(height: 2),
                Text(
                  'Leitura automática de prints da Uber, 99 e inDrive',
                  style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                ),
              ],
            ),
          ),
          const SizedBox(width: 8),
          ElevatedButton(
            onPressed: onAnalyze,
            style: ElevatedButton.styleFrom(
              backgroundColor: Neon.lime,
              foregroundColor: Neon.onAccent,
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
            ),
            child: const Text(
              'LER',
              style: TextStyle(fontWeight: FontWeight.w900, fontSize: 13),
            ),
          ),
        ],
      ),
    );
  }
}
