import 'dart:async';
import 'package:flutter/material.dart';

import '../bridge.dart';
import '../main.dart' show setAppTheme;
import '../theme.dart';
import '../widgets/app_sheet.dart';
import '../widgets/grouped_list.dart';
import '../widgets/ui_states.dart';
import 'gps_addresses_sheet.dart';
import 'ride_markers_card.dart';
import 'overlay_format_card.dart';
import 'vehicle_cost_card.dart';

/// Semáforo (parâmetros da tarja) ou Configurações (tela dividida, conexão, sincronização, custos do veículo —
/// embutidas no fim da aba Configurações).
/// [semaforo] é a aba Semáforo; [configuracoes] junta todos os ajustes (legado); as demais são as subpáginas
/// da aba Ajustes.
enum SettingsSection { semaforo, configuracoes, aparelhos, notificacoes, historico, veiculo, aparencia }

/// Há mudança do histórico daqui que o outro aparelho ainda não confirmou?
bool syncPending(Map<String, dynamic> st) {
  final pushAt = (st['pushAt'] as num?)?.toInt() ?? 0;
  final localAt = (st['localAt'] as num?)?.toInt() ?? 0;
  return localAt > pushAt;
}

/// Linha de status da sincronização em tempo real (Ajustes → Modo de trabalho).
String syncStatusText(Map<String, dynamic> st, DateTime now) {
  final pushAt = (st['pushAt'] as num?)?.toInt() ?? 0;
  if (pushAt <= 0) return 'Aguardando o primeiro contato com o outro aparelho';
  final at = DateTime.fromMillisecondsSinceEpoch(pushAt);
  String two(int v) => v.toString().padLeft(2, '0');
  final hm = '${two(at.hour)}:${two(at.minute)}';
  final sameDay = at.year == now.year && at.month == now.month && at.day == now.day;
  final when = sameDay ? 'às $hm' : 'em ${two(at.day)}/${two(at.month)} às $hm';
  final device = (st['device'] as String?)?.trim() ?? '';
  final via = (st['via'] as String?)?.trim() ?? '';
  final with_ = device.isEmpty ? '' : ' com o $device${via.isEmpty ? '' : ' ($via)'}';
  if (syncPending(st)) return 'Mudanças daqui aguardando o outro aparelho • último envio $when';
  return 'Em dia$with_ • último envio $when';
}

/// Notificações com mapa: liga/desliga [on] neste aparelho ([tablet] diz qual é) e, com [both], também no outro.
AppSettings mapNotifApply(AppSettings s, {required bool tablet, required bool on, required bool both}) => s.copyWith(
      mapNotifTablet: tablet || both ? on : s.mapNotifTablet,
      mapNotifPhone: !tablet || both ? on : s.mapNotifPhone,
      mapNotifBoth: both,
    );

/// Nº de corridas do passageiro nas notificações: liga/desliga [on] neste aparelho e, com [both], também no outro.
AppSettings notifTripsApply(AppSettings s, {required bool tablet, required bool on, required bool both}) => s.copyWith(
      notifTripsTablet: tablet || both ? on : s.notifTripsTablet,
      notifTripsPhone: !tablet || both ? on : s.notifTripsPhone,
      notifTripsBoth: both,
    );

class SettingsScreen extends StatefulWidget {
  const SettingsScreen({super.key, this.section = SettingsSection.semaforo, this.active = true});

  final SettingsSection section;
  final bool active;

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  AppSettings _s = const AppSettings();
  bool _loaded = false;
  String _selectedApp = 'Geral'; // 'Geral', 'Uber', '99', 'inDrive'
  bool _isSaving = false;

  /// Status do histórico em tempo real (atualiza junto com as configurações, a cada 3 s).
  Map<String, dynamic> _pushStatus = const {};

  @override
  void initState() {
    super.initState();
    _load();
    _roleWatch = Timer.periodic(const Duration(seconds: 3), (_) => _refreshRoleSettings());
  }

  Timer? _roleWatch;

  /// Configurações que chegam por baixo da tela (sincronização com o outro aparelho, outra aba) aparecem sozinhas:
  /// cada campo que mudou lá fora é atualizado aqui, a menos que esteja sendo editado nesta tela (09/12: os
  /// marcadores sincronizados do celular não apareciam no tablet com a tela aberta).
  Future<void> _refreshRoleSettings() async {
    if (!widget.active || !_loaded || _isSaving) return;
    try {
      if (widget.section == SettingsSection.aparelhos || widget.section == SettingsSection.configuracoes) {
        final push = await Native.historyPushStatus();
        if (mounted && '$push' != '$_pushStatus') setState(() => _pushStatus = push);
      }
      final fresh = (await Native.getSettings()).toMap();
      if (!mounted || _isSaving) return;
      final mine = _s.toMap();
      final outside = [
        for (final k in fresh.keys)
          if ('${_baseline[k]}' != '${fresh[k]}') k
      ];
      if (outside.isEmpty) return;
      final next = Map<String, dynamic>.from(mine);
      for (final k in outside) {
        if ('${mine[k]}' == '${_baseline[k]}') next[k] = fresh[k]; // não editado aqui: vale o de fora
      }
      _baseline = {..._baseline, for (final k in outside) k: fresh[k]};
      setState(() => _s = AppSettings.fromMap(next));
    } catch (_) {}
  }

  @override
  void dispose() {
    _roleWatch?.cancel();
    super.dispose();
  }

  @override
  void didUpdateWidget(covariant SettingsScreen old) {
    super.didUpdateWidget(old);
    // Aba voltou a ficar visível: relê (a outra aba pode ter mudado configurações)
    if (widget.active && !old.active) _load();
    if (!widget.active && old.active) _unlockRoles = false;
  }

  /// Últimas configurações lidas/gravadas por esta tela: base para gravar só o que ELA mudou.
  Map<String, dynamic> _baseline = const {};

  /// Grava só os campos que esta tela mudou desde [_baseline], por cima das configurações atuais — as abas
  /// Semáforo e Configurações editam o mesmo objeto e uma não pode apagar a mudança da outra.
  Future<AppSettings> _saveMerged(AppSettings mine) async {
    final changed = mine.toMap();
    final fresh = (await Native.getSettings()).toMap();
    changed.forEach((k, v) {
      if ('${_baseline[k]}' != '$v') fresh[k] = v;
    });
    final merged = AppSettings.fromMap(fresh);
    await Native.saveSettings(merged);
    _baseline = merged.toMap();
    return merged;
  }

  Future<void> _load() async {
    try {
      final s = await Native.getSettings();
      _baseline = s.toMap();
      final push = await Native.historyPushStatus();
      if (mounted) {
        setState(() {
          _s = s;
          _pushStatus = push;
        });
      }
    } catch (_) {}
    if (mounted) setState(() => _loaded = true);
  }

  Future<void> _saveCurrent({String message = 'Semáforo salvo com sucesso!'}) async {
    setState(() => _isSaving = true);
    try {
      final merged = await _saveMerged(_s);
      if (mounted) setState(() => _s = merged);
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(message),
            backgroundColor: Color(0xFF15803D),
            duration: Duration(seconds: 2),
          ),
        );
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text('Erro ao salvar: $e'), backgroundColor: Neon.red),
        );
      }
    } finally {
      if (mounted) setState(() => _isSaving = false);
    }
  }

  SemaforoConfig _currentConfig() {
    if (_selectedApp == 'Geral') {
      return _s.global;
    }
    return _s.getForApp(_selectedApp);
  }

  @override
  Widget build(BuildContext context) {
    if (!_loaded) return const LoadingState();

    if (widget.section != SettingsSection.semaforo) return _buildSubsection(widget.section);

    final currentCfg = _currentConfig();
    final app = _selectedApp;

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
      children: [
        Row(
          children: [
            const Expanded(child: LargeTitle('Semáforo', subtitle: 'Regras da tarja • tudo grava na hora')),
            IconButton(
              tooltip: 'Como ler as cores',
              constraints: const BoxConstraints(minWidth: 44, minHeight: 44),
              icon: Icon(Icons.info_outline_rounded, color: Neon.textDim),
              onPressed: _showLegend,
            ),
          ],
        ),
        const SizedBox(height: 14),
        // Plataforma (segmentos no topo): Geral vale para todas; cada app tem os próprios limites
        SizedBox(
          width: double.infinity,
          child: SegmentedButton<String>(
            showSelectedIcon: false,
            segments: [
              for (final a in const ['Geral', 'Uber', '99', 'inDrive'])
                ButtonSegment(
                  value: a,
                  label: Text(a, maxLines: 1, overflow: TextOverflow.visible, softWrap: false),
                ),
            ],
            selected: {app},
            onSelectionChanged: (v) => setState(() => _selectedApp = v.first),
            style: const ButtonStyle(
              minimumSize: WidgetStatePropertyAll(Size(0, 44)),
              padding: WidgetStatePropertyAll(EdgeInsets.symmetric(horizontal: 2)),
            ),
          ),
        ),
        const SizedBox(height: 16),
        ...(app == 'Geral' ? _geralSection() : _appSection(currentCfg)),
      ],
    );
  }

  /// Segmento Geral: os dois ajustes principais à vista; o resto da tarja em linhas que abrem gavetas.
  List<Widget> _geralSection() {
    final scaled = [_s.overlayKmScale, _s.overlayDetailScale, _s.overlayRatingScale].any((v) => v > 1.0);
    return [
      _hourDeltaCard(),
      const SizedBox(height: 14),
      _overlayDurationCard(),
      const SizedBox(height: 22),
      GroupedCard(
        label: 'Tarja e alertas',
        children: [
          ListRow(
            icon: Icons.palette_outlined,
            color: Neon.cyan,
            title: 'Cores da tarja',
            subtitle: 'O que aciona cada cor de fundo',
            onTap: () => _sheet('Cores da tarja', Icons.palette_outlined, Neon.cyan, _buildOverlayColorPreferences),
          ),
          ListRow(
            icon: Icons.format_size_rounded,
            color: Neon.cyan,
            title: 'Tamanho das letras',
            subtitle: scaled ? 'Aumentado neste aparelho' : 'Padrão',
            onTap: () => _sheet('Tamanho das letras', Icons.format_size_rounded, Neon.cyan, _buildOverlayFontCard),
          ),
          if (kCustomOverlayEnabled)
            ListRow(
              icon: Icons.view_quilt_rounded,
              color: Neon.cyan,
              title: 'Formato da tarja',
              subtitle: _s.overlayStyle,
              onTap: () => _sheet(
                'Formato da tarja',
                Icons.view_quilt_rounded,
                Neon.cyan,
                () => OverlayFormatCard(
                  style: _s.overlayStyle,
                  fields: _s.overlayFields,
                  onChanged: (style, fields) =>
                      _updateSettings(_s.copyWith(overlayStyle: style, overlayFields: fields)),
                ),
              ),
            ),
          ListRow(
            icon: Icons.block_rounded,
            color: Neon.purple,
            title: 'Destaque de áreas de risco',
            subtitle: _s.unwantedLocationEffect == 'purple_border' ? 'Contorno roxo' : 'Fundo roxo',
            onTap: () => _sheet(
                'Destaque de áreas de risco', Icons.block_rounded, Neon.purple, _buildUnwantedLocationEffectSelector),
          ),
          ListRow(
            icon: Icons.hourglass_bottom_rounded,
            color: Neon.amber,
            title: 'Popup "Sem corridas"',
            subtitle: _s.idlePopupEnabled ? 'Depois de ${_s.idlePopupMinutes} min sem oferta' : 'Desligado',
            onTap: () =>
                _sheet('Popup "Sem corridas"', Icons.hourglass_bottom_rounded, Neon.amber, _buildIdlePopupCard),
          ),
          ListRow(
            icon: Icons.compare_arrows_rounded,
            color: Neon.lime,
            title: 'Comparar plataformas',
            subtitle: 'Limites de km e hora de Uber, 99 e inDrive',
            onTap: () =>
                _sheet('Comparar plataformas', Icons.compare_arrows_rounded, Neon.lime, _buildPlatformComparison),
          ),
        ],
      ),
    ];
  }

  /// Segmento de uma plataforma: liga/desliga a leitura, os três limites e o que é só dela.
  List<Widget> _appSection(SemaforoConfig currentCfg) {
    final app = _selectedApp;
    final on = _isAppEnabled(app);
    return [
      Container(
        padding: const EdgeInsets.fromLTRB(16, 8, 10, 8),
        decoration: Glass.card(),
        child: Row(
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('Ler ofertas da $app', style: AppText.headline),
                  Text(on ? 'Ativo: a tarja aparece nas ofertas' : 'Desativado: a tarja não aparece',
                      style: AppText.caption.copyWith(color: on ? Neon.lime : Neon.textDim)),
                ],
              ),
            ),
            Switch(
              value: on,
              onChanged: (v) {
                setState(() => _setAppEnabled(app, v));
                _updateSettings(_s);
              },
            ),
          ],
        ),
      ),
      const SizedBox(height: 12),
      AnimatedOpacity(
        opacity: on ? 1 : 0.45,
        duration: Motion.fast,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Container(
              padding: const EdgeInsets.all(12),
              decoration: Glass.inset(),
              child: Row(
                children: [
                  Icon(Icons.link, color: Neon.lime, size: 18),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      'Ajuste Geral Atual: ${_s.hourDelta == 0 ? "0 (Sem alteração)" : (_s.hourDelta > 0 ? "+R\$ ${_s.hourDelta.round()}" : "-R\$ ${_s.hourDelta.abs().round()}")}',
                      style: TextStyle(color: Neon.white, fontSize: 12.5, fontWeight: FontWeight.w700),
                    ),
                  ),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                    decoration: BoxDecoration(
                      color: Neon.lime.withValues(alpha: 0.15),
                      borderRadius: BorderRadius.circular(6),
                      border: Border.all(color: Neon.lime.withValues(alpha: 0.4)),
                    ),
                    child: Text(
                      'Sincronizado',
                      style: TextStyle(color: Neon.lime, fontSize: 10.5, fontWeight: FontWeight.w800),
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 14),
            // 1. Ganhos / Km
            _buildParameterCard(
              title: 'Ganhos / Km ($_selectedApp)',
              icon: Icons.speed,
              prefix: 'R\$ ',
              ruimValue: currentCfg.kmRuim,
              bomValue: currentCfg.kmBom,
              step: 0.05,
              min: 0.50,
              max: 5.00,
              decimals: 2,
              onRuimChanged: (v) => _updateCurrentPlatformConfig(currentCfg.copyWith(kmRuim: v)),
              onBomChanged: (v) => _updateCurrentPlatformConfig(currentCfg.copyWith(kmBom: v)),
            ),

            // 2. Ganhos / Hora Efetivos (reflete o Ajuste Geral do seletor em tempo real)
            _buildParameterCard(
              title: _s.hourDelta == 0
                  ? 'Ganhos / Hora ($_selectedApp)'
                  : 'Ganhos / Hora ($_selectedApp) [Ajuste: ${_s.hourDelta > 0 ? "+R\$ ${_s.hourDelta.round()}" : "-R\$ ${_s.hourDelta.abs().round()}"}]',
              icon: Icons.hourglass_top,
              prefix: 'R\$ ',
              ruimValue: currentCfg.horaRuim,
              bomValue: currentCfg.horaBom,
              step: 1.0,
              min: 15.0,
              max: 150.0,
              decimals: 0,
              onRuimChanged: (v) => _updateCurrentPlatformConfig(currentCfg.copyWith(horaRuim: v)),
              onBomChanged: (v) => _updateCurrentPlatformConfig(currentCfg.copyWith(horaBom: v)),
            ),

            // 3. Nota Mínima
            _buildParameterCard(
              title: 'Nota Mínima do Passageiro ($_selectedApp)',
              icon: Icons.star,
              prefix: '★ ',
              ruimValue: currentCfg.notaRuim,
              bomValue: currentCfg.notaBom,
              step: 0.01,
              min: 4.00,
              max: 5.00,
              decimals: 2,
              onRuimChanged: (v) => _updateCurrentPlatformConfig(currentCfg.copyWith(notaRuim: v)),
              onBomChanged: (v) => _updateCurrentPlatformConfig(currentCfg.copyWith(notaBom: v)),
            ),
            const SizedBox(height: 10),
            _buildActiveThresholdsCard(currentCfg),
            // Só do inDrive: tempo até o embarque e taxa de serviço (uma vez, só aqui)
            if (app == 'inDrive') ...[
              const SizedBox(height: 14),
              _buildInDrivePickupTimeCard(),
              const SizedBox(height: 14),
              _buildInDriveFeeCard(),
            ],
          ],
        ),
      ),
      const SizedBox(height: 22),
      GroupedCard(
        label: 'Leitura da $app',
        children: [
          ListRow(
            icon: Icons.flag_rounded,
            color: Neon.cyan,
            title: 'Marcadores de corrida',
            subtitle: 'O que marca aceite, início e fim na $app',
            onTap: () => _sheet(
              'Marcadores de corrida',
              Icons.flag_rounded,
              Neon.cyan,
              () => RideMarkersCard(
                platform: app,
                json: _s.rideMarkersJson,
                onSave: (json) async {
                  setState(() => _s = _s.copyWith(rideMarkersJson: json));
                  await _saveCurrent(message: 'Marcadores da $app salvos: valem a partir da próxima leitura.');
                },
              ),
            ),
          ),
        ],
      ),
    ];
  }

  Widget _hourDeltaCard() => Container(
        padding: const EdgeInsets.all(14),
        decoration: Glass.inset(),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Expanded(
                  child: Row(
                    children: [
                      Icon(Icons.tune, color: Neon.cyan, size: 20),
                      SizedBox(width: 8),
                      Flexible(
                        child: Text(
                          'Ajuste Geral de \$/Hora',
                          style: TextStyle(color: Neon.white, fontSize: 13.5, fontWeight: FontWeight.w800),
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                  decoration: BoxDecoration(
                    color: _s.hourDelta == 0
                        ? Neon.white12
                        : (_s.hourDelta > 0 ? const Color(0xFF15803D) : const Color(0xFF991B1B)),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Text(
                    _s.hourDelta == 0
                        ? 'Padrão (0)'
                        : (_s.hourDelta > 0
                            ? '+R\$ ${_s.hourDelta.toStringAsFixed(0)}'
                            : '-R\$ ${_s.hourDelta.abs().toStringAsFixed(0)}'),
                    style: TextStyle(color: Neon.white, fontSize: 12.5, fontWeight: FontWeight.w900),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 6),
            Text(
              'Aumenta ou diminui os valores hora de todas as plataformas simultaneamente em escala de R\$ 1,00.',
              style: TextStyle(color: Neon.textDim, fontSize: 12),
            ),
            const SizedBox(height: 12),
            SliderTheme(
              data: SliderTheme.of(context).copyWith(
                activeTrackColor: Neon.cyan,
                inactiveTrackColor: Neon.white12,
                thumbColor: Neon.cyan,
                overlayColor: Neon.cyan.withValues(alpha: 0.2),
                valueIndicatorColor: Neon.cyan,
                valueIndicatorTextStyle: TextStyle(color: Neon.onAccent, fontWeight: FontWeight.bold),
              ),
              child: Slider(
                value: _s.hourDelta.clamp(-15.0, 25.0),
                min: -15.0,
                max: 25.0, // para mais vai até +R$ 25 (para menos, -R$ 15)
                divisions: 40, // de R$ 1 em R$ 1
                label: _s.hourDelta == 0
                    ? '0'
                    : (_s.hourDelta > 0 ? '+${_s.hourDelta.round()}' : '${_s.hourDelta.round()}'),
                onChanged: (val) => setState(() => _s = _s.copyWith(hourDelta: val.roundToDouble())),
                onChangeEnd: (val) => _updateSettings(_s.copyWith(hourDelta: val.roundToDouble())),
              ),
            ),
            // O zero fica a 15/40 da régua (de -15 a +25): o "Padrão (0)" acompanha
            Stack(children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text('-R\$ 15', style: TextStyle(color: Neon.textDim, fontSize: 9.5, fontWeight: FontWeight.bold)),
                  Text('+R\$ 25', style: TextStyle(color: Neon.textDim, fontSize: 9.5, fontWeight: FontWeight.bold)),
                ],
              ),
              Align(
                alignment: const FractionalOffset(15 / 40, 0),
                child: Text(
                  'Padrão (0)',
                  style: TextStyle(color: Neon.white70, fontSize: 9.5, fontWeight: FontWeight.bold),
                ),
              ),
            ]),
          ],
        ),
      );

  Widget _overlayDurationCard() => Container(
        padding: const EdgeInsets.all(14),
        decoration: Glass.inset(),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Expanded(
                  child: Row(
                    children: [
                      Icon(Icons.timer_outlined, color: Neon.lime, size: 20),
                      SizedBox(width: 8),
                      Flexible(
                        child: Text(
                          'Tempo da Tarja Flutuante',
                          style: TextStyle(color: Neon.white, fontSize: 13.5, fontWeight: FontWeight.w800),
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
                  decoration: BoxDecoration(
                    color: Neon.lime.withValues(alpha: 0.15),
                    borderRadius: BorderRadius.circular(8),
                    border: Border.all(color: Neon.lime.withValues(alpha: 0.6)),
                  ),
                  child: Text(
                    '${_s.overlayDurationSeconds}s',
                    style: TextStyle(color: Neon.lime, fontSize: 13, fontWeight: FontWeight.w900),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 6),
            Text(
              'Tempo único de exibição da tarja sobre as ofertas da Uber, 99 e inDrive (toque fecha imediatamente).',
              style: TextStyle(color: Neon.textDim, fontSize: 12),
            ),
            const SizedBox(height: 10),
            SliderTheme(
              data: SliderTheme.of(context).copyWith(
                activeTrackColor: Neon.lime,
                inactiveTrackColor: Neon.white12,
                thumbColor: Neon.lime,
                overlayColor: Neon.lime.withValues(alpha: 0.2),
              ),
              child: Slider(
                value: _s.overlayDurationSeconds.toDouble().clamp(2.0, 15.0),
                min: 2.0,
                max: 15.0,
                divisions: 13,
                label: '${_s.overlayDurationSeconds}s',
                onChanged: (val) => setState(() => _s = _s.copyWith(overlayDurationSeconds: val.round())),
                onChangeEnd: (val) => _updateSettings(_s.copyWith(overlayDurationSeconds: val.round())),
              ),
            ),
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text('2s', style: TextStyle(color: Neon.textDim, fontSize: 9.5, fontWeight: FontWeight.bold)),
                Flexible(
                  child: Text(
                    '5s (Padrão)',
                    textAlign: TextAlign.center,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(color: Neon.white70, fontSize: 9.5, fontWeight: FontWeight.bold),
                  ),
                ),
                Text('15s', style: TextStyle(color: Neon.textDim, fontSize: 9.5, fontWeight: FontWeight.bold)),
              ],
            ),
          ],
        ),
      );

  /// Revisão do estado: as gavetas abertas pelo Semáforo se redesenham a cada mudança desta tela.
  final _rev = ValueNotifier<int>(0);

  @override
  void setState(VoidCallback fn) {
    super.setState(fn);
    _rev.value++;
  }

  /// Gaveta com um ajuste secundário; o conteúdo acompanha as mudanças (grava na hora, como na tela).
  void _sheet(String title, IconData icon, Color color, Widget Function() build) {
    showAppSheet<void>(
      context,
      title: title,
      icon: icon,
      iconColor: color,
      padding: const EdgeInsets.fromLTRB(16, 0, 16, 20),
      builder: (_) => ValueListenableBuilder<int>(valueListenable: _rev, builder: (_, __, ___) => build()),
    );
  }

  /// "Como ler as cores": a legenda do semáforo, que antes ocupava espaço fixo no topo.
  void _showLegend() {
    Widget item(Color c, String label, String text) => Padding(
          padding: const EdgeInsets.only(bottom: 14),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                margin: const EdgeInsets.only(top: 3),
                width: 14,
                height: 14,
                decoration: BoxDecoration(shape: BoxShape.circle, color: c),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(label, style: AppText.body.copyWith(fontWeight: FontWeight.w700, color: c)),
                    Text(text, style: AppText.caption),
                  ],
                ),
              ),
            ],
          ),
        );
    showAppSheet<void>(
      context,
      title: 'Como ler as cores',
      subtitle: 'A tarja compara a oferta com os limites de cada plataforma',
      icon: Icons.traffic_rounded,
      iconColor: Neon.lime,
      builder: (_) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          item(const Color(0xFFEF4444), 'Ruim (Recusar)', 'Abaixo do limite "Ruim" de km, hora ou nota.'),
          item(const Color(0xFFF59E0B), 'Atenção (Avaliar)', 'Entre o "Ruim" e o "Bom": vale olhar os detalhes.'),
          item(const Color(0xFF22C55E), 'Bom (Aceitar)', 'Acima do limite "Bom".'),
          item(Neon.lilac, 'Área de Risco', 'Embarque ou destino dentro de um contorno de Áreas de risco.'),
          item(const Color(0xFFD97706), 'Embarque Longo', 'inDrive: tempo até o embarque acima do limite.'),
        ],
      ),
    );
  }

  void _updateCurrentPlatformConfig(SemaforoConfig updatedEffective) {
    // Como os seletores exibem os valores efetivos (já somados com hourDelta),
    // convertemos de volta para a base da plataforma: base = efetivo - hourDelta
    final baseRuim = (updatedEffective.horaRuim - _s.hourDelta).clamp(5.0, 300.0);
    final baseBom = (updatedEffective.horaBom - _s.hourDelta).clamp(10.0, 350.0);

    final newBase = updatedEffective.copyWith(
      horaRuim: baseRuim,
      horaBom: baseBom,
    );

    setState(() {
      switch (_selectedApp) {
        case 'Uber':
          _s = _s.copyWith(uber: newBase);
          break;
        case '99':
          _s = _s.copyWith(app99: newBase);
          break;
        case 'inDrive':
          _s = _s.copyWith(inDrive: newBase);
          break;
        default:
          _s = _s.copyWith(global: newBase);
          break;
      }
    });
    _updateSettings(_s);
  }

  Widget _buildPlatformComparison() {
    final uberBase = _s.uber ?? _s.global;
    final app99Base = _s.app99 ?? _s.global;
    final indriveBase = _s.inDrive ?? _s.global;

    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: Neon.surface,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: Neon.white12),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'Comparativo das Plataformas (com Ajuste Geral):',
            style: TextStyle(color: Neon.textDim, fontSize: 11.5, fontWeight: FontWeight.bold),
          ),
          const SizedBox(height: 8),
          _platformRow('Uber', Neon.white, uberBase),
          Divider(color: Neon.white10, height: 12),
          _platformRow('99', const Color(0xFFFFC800), app99Base),
          Divider(color: Neon.white10, height: 12),
          _platformRow('inDrive', const Color(0xFF76BC21), indriveBase),
        ],
      ),
    );
  }

  Widget _platformRow(String name, Color color, SemaforoConfig base) {
    final effRuim = (base.horaRuim + _s.hourDelta).clamp(5.0, 300.0).round();
    final effBom = (base.horaBom + _s.hourDelta).clamp(10.0, 350.0).round();
    return Row(
      children: [
        SizedBox(
          width: 48,
          child: Text(
            name,
            style: TextStyle(color: color, fontSize: 11.5, fontWeight: FontWeight.w800),
          ),
        ),
        Expanded(
          child: Text(
            'Km: ${base.kmRuim.toStringAsFixed(1)}-${base.kmBom.toStringAsFixed(1)}',
            style: TextStyle(color: Neon.white70, fontSize: 10.5),
            overflow: TextOverflow.ellipsis,
          ),
        ),
        const SizedBox(width: 4),
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 2),
          decoration: BoxDecoration(
            color: Neon.white.withValues(alpha: 0.05),
            borderRadius: BorderRadius.circular(6),
          ),
          child: Text(
            'Hora: $effRuim-$effBom',
            style: TextStyle(color: Neon.cyan, fontSize: 10.5, fontWeight: FontWeight.w800),
          ),
        ),
      ],
    );
  }

  Widget _buildParameterCard({
    required String title,
    required IconData icon,
    required String prefix,
    required double ruimValue,
    required double bomValue,
    required double step,
    required double min,
    required double max,
    required int decimals,
    required ValueChanged<double> onRuimChanged,
    required ValueChanged<double> onBomChanged,
  }) {
    return Container(
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(12),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(icon, size: 16, color: Neon.cyan),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  title,
                  style: TextStyle(color: Neon.white, fontWeight: FontWeight.w700, fontSize: 13.5),
                  overflow: TextOverflow.ellipsis,
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: _buildStepperBox(
                  label: 'Ruim (Abaixo)',
                  labelColor: const Color(0xFFEF4444),
                  value: ruimValue,
                  prefix: prefix,
                  step: step,
                  min: min,
                  max: bomValue,
                  decimals: decimals,
                  onChanged: onRuimChanged,
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: _buildStepperBox(
                  label: 'Bom (Acima)',
                  labelColor: const Color(0xFF22C55E),
                  value: bomValue,
                  prefix: prefix,
                  step: step,
                  min: ruimValue,
                  max: max,
                  decimals: decimals,
                  onChanged: onBomChanged,
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildStepperBox({
    required String label,
    required Color labelColor,
    required double value,
    required String prefix,
    required double step,
    required double min,
    required double max,
    required int decimals,
    required ValueChanged<double> onChanged,
  }) {
    final formatted = value.toStringAsFixed(decimals);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        FittedBox(
          fit: BoxFit.scaleDown,
          child: Text(
            label,
            style: TextStyle(color: labelColor, fontSize: 11, fontWeight: FontWeight.bold),
          ),
        ),
        const SizedBox(height: 4),
        Container(
          height: 44,
          decoration: BoxDecoration(
            color: Neon.surfaceHi,
            borderRadius: BorderRadius.circular(8),
            border: Border.all(color: Neon.white24),
          ),
          child: Row(
            children: [
              InkWell(
                onTap: () {
                  final next = (value - step).clamp(min, max);
                  onChanged(double.parse(next.toStringAsFixed(decimals)));
                },
                child: SizedBox(
                  width: 44,
                  height: 44,
                  child: Icon(Icons.remove, size: 16, color: Neon.white70),
                ),
              ),
              Expanded(
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  child: Text(
                    '$prefix$formatted',
                    textAlign: TextAlign.center,
                    style: TextStyle(
                      color: Neon.white,
                      fontSize: 13,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                ),
              ),
              InkWell(
                onTap: () {
                  final next = (value + step).clamp(min, max);
                  onChanged(double.parse(next.toStringAsFixed(decimals)));
                },
                child: SizedBox(
                  width: 44,
                  height: 44,
                  child: Icon(Icons.add, size: 16, color: Neon.white70),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildActiveThresholdsCard(SemaforoConfig cfg) {
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: Neon.surface,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: Neon.white12),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'Parâmetros Ativos em Execução:',
            style: TextStyle(color: Neon.textDim, fontSize: 11.5, fontWeight: FontWeight.bold),
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                child: _miniThresholdPill(
                  title: 'Ganhos / Km',
                  ruim: '< R\$ ${cfg.kmRuim.toStringAsFixed(2)}',
                  bom: '>= R\$ ${cfg.kmBom.toStringAsFixed(2)}',
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: _miniThresholdPill(
                  title: 'Ganhos / Hora',
                  ruim: '< R\$ ${(cfg.horaRuim + _s.hourDelta).toStringAsFixed(0)}',
                  bom: '>= R\$ ${(cfg.horaBom + _s.hourDelta).toStringAsFixed(0)}',
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: _miniThresholdPill(
                  title: 'Nota Mínima',
                  ruim: '< ★ ${cfg.notaRuim.toStringAsFixed(2)}',
                  bom: '>= ★ ${cfg.notaBom.toStringAsFixed(2)}',
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _miniThresholdPill({
    required String title,
    required String ruim,
    required String bom,
  }) {
    return Container(
      padding: const EdgeInsets.symmetric(vertical: 8, horizontal: 6),
      decoration: Glass.inset(),
      child: Column(
        children: [
          FittedBox(
            fit: BoxFit.scaleDown,
            child: Text(
              title,
              style: TextStyle(color: Neon.textDim, fontSize: 10, fontWeight: FontWeight.bold),
            ),
          ),
          const SizedBox(height: 4),
          FittedBox(
            fit: BoxFit.scaleDown,
            child: Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                Text(ruim, style: const TextStyle(color: Color(0xFFEF4444), fontSize: 11, fontWeight: FontWeight.w800)),
                Text(' / ', style: TextStyle(color: Neon.white24, fontSize: 11)),
                Text(bom, style: const TextStyle(color: Color(0xFF22C55E), fontSize: 11, fontWeight: FontWeight.w800)),
              ],
            ),
          ),
        ],
      ),
    );
  }

  /// Tarja: deslizar para aumentar a fonte do R\$/km e da linha "km • tempo • valor". Padrão = como hoje (100%).
  Widget _buildOverlayFontCard() {
    String pct(double v) => '${(v * 100).round()}%';
    Widget slider(String label, double value, ValueChanged<double> onChanged, ValueChanged<double> onEnd) => Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(children: [
              Expanded(
                  child: Text(label, style: TextStyle(color: Neon.white, fontSize: 13, fontWeight: FontWeight.w700))),
              Text(value <= 1.0 ? 'Padrão' : pct(value),
                  style: TextStyle(color: Neon.cyan, fontSize: 12.5, fontWeight: FontWeight.w800)),
            ]),
            Slider(
              value: value,
              min: 1.0,
              max: 1.8,
              divisions: 8,
              activeColor: Neon.cyan,
              label: pct(value),
              onChanged: onChanged,
              onChangeEnd: onEnd,
            ),
          ],
        );
    final km = _s.overlayKmScale, det = _s.overlayDetailScale, rat = _s.overlayRatingScale;
    final bigger = km > 1.0 || det > 1.0 || rat > 1.0;
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(children: [
            Icon(Icons.format_size_rounded, color: Neon.cyan, size: 20),
            const SizedBox(width: 8),
            Expanded(
              child: Text('Tamanho das Letras da Tarja',
                  style: TextStyle(color: Neon.white, fontSize: 14, fontWeight: FontWeight.w800)),
            ),
            if (bigger)
              TextButton(
                onPressed: () =>
                    _updateSettings(_s.copyWith(overlayKmScale: 1.0, overlayDetailScale: 1.0, overlayRatingScale: 1.0)),
                child: Text('Padrão', style: TextStyle(color: Neon.textDim, fontSize: 12)),
              ),
          ]),
          const SizedBox(height: 4),
          Text('Deslize para aumentar. Vale só neste aparelho.', style: TextStyle(color: Neon.textDim, fontSize: 12)),
          const SizedBox(height: 8),
          slider('R\$/km', km, (v) => setState(() => _s = _s.copyWith(overlayKmScale: v)),
              (v) => _updateSettings(_s.copyWith(overlayKmScale: v))),
          slider('Distância • tempo • valor', det, (v) => setState(() => _s = _s.copyWith(overlayDetailScale: v)),
              (v) => _updateSettings(_s.copyWith(overlayDetailScale: v))),
          slider(
              _s.overlayShowTrips ? 'Nota e corridas do passageiro' : 'Nota do passageiro',
              rat,
              (v) => setState(() => _s = _s.copyWith(overlayRatingScale: v)),
              (v) => _updateSettings(_s.copyWith(overlayRatingScale: v))),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            dense: true,
            value: _s.overlayShowTrips,
            activeThumbColor: Neon.cyan,
            onChanged: (v) => _updateSettings(_s.copyWith(overlayShowTrips: v)),
            title: Text('Mostrar o nº de corridas do passageiro ao lado da nota',
                style: TextStyle(color: Neon.white, fontSize: 13, fontWeight: FontWeight.w700)),
            subtitle: Text('Ex.: ★ 4,91 • 438 corridas. Vale nos dois aparelhos.',
                style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
          ),
          const SizedBox(height: 4),
          // Prévia (tarja verde, como uma corrida boa)
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
            decoration: BoxDecoration(color: const Color(0xFF15803D), borderRadius: BorderRadius.circular(16)),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(_s.overlayShowTrips ? '★ 4,91  •  438 corridas' : '★ 4,91',
                    maxLines: 2,
                    style: TextStyle(color: const Color(0xFFBBF7D0), fontSize: 14 * rat, fontWeight: FontWeight.w800)),
                const SizedBox(height: 2),
                Wrap(
                  crossAxisAlignment: WrapCrossAlignment.end,
                  spacing: 0,
                  runSpacing: 2,
                  children: [
                    const Text('R\$', style: TextStyle(color: Colors.white, fontSize: 20, fontWeight: FontWeight.w800)),
                    const Text('46',
                        style: TextStyle(color: Colors.white, fontSize: 46, fontWeight: FontWeight.w900, height: 1)),
                    const Padding(
                      padding: EdgeInsets.only(right: 12),
                      child: Text('/h',
                          style: TextStyle(color: Color(0xD9FFFFFF), fontSize: 18, fontWeight: FontWeight.w800)),
                    ),
                    Text('R\$ 2,60/km',
                        style: TextStyle(color: Colors.white, fontSize: 19 * km, fontWeight: FontWeight.w600)),
                  ],
                ),
                const SizedBox(height: 2),
                Text('8,5 km  •  29 min  •  R\$ 22,06',
                    maxLines: det > 1.0 ? 2 : 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(color: const Color(0xD9FFFFFF), fontSize: 15 * det, fontWeight: FontWeight.w500)),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildOverlayColorPreferences() {
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.palette_outlined, color: Neon.cyan, size: 20),
              SizedBox(width: 8),
              Expanded(
                child: Text(
                  'Preferências de Cores da Tarja',
                  style: TextStyle(color: Neon.white, fontSize: 14, fontWeight: FontWeight.w800),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Text(
            'Selecione os parâmetros que acionam cada cor de fundo na tarja:',
            style: TextStyle(color: Neon.textDim, fontSize: 12),
          ),
          const SizedBox(height: 12),

          // Seção Tarja Vermelha
          Container(
            padding: const EdgeInsets.all(10),
            decoration: BoxDecoration(
              color: const Color(0xFFEF4444).withValues(alpha: 0.08),
              borderRadius: BorderRadius.circular(10),
              border: Border.all(color: const Color(0xFFEF4444).withValues(alpha: 0.3)),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Row(
                  children: [
                    Icon(Icons.cancel, color: Color(0xFFEF4444), size: 16),
                    SizedBox(width: 6),
                    Expanded(
                      child: Text(
                        'Tarja Vermelha (Ruim / Rejeitar):',
                        style: TextStyle(color: Color(0xFFEF4444), fontSize: 12.5, fontWeight: FontWeight.w800),
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 4),
                Text(
                  'Fica vermelha se qualquer um destes parâmetros estiver abaixo do limite mínimo:',
                  style: TextStyle(color: Neon.textDim, fontSize: 11),
                ),
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  children: [
                    _triggerChip(
                      label: 'R\$/Km',
                      isSelected: _s.redTriggers.contains('km'),
                      color: const Color(0xFFEF4444),
                      onChanged: (sel) {
                        final list = List<String>.from(_s.redTriggers);
                        if (sel) {
                          if (!list.contains('km')) list.add('km');
                        } else {
                          if (list.length > 1) list.remove('km');
                        }
                        final updated = _s.copyWith(redTriggers: list);
                        _updateSettings(updated);
                      },
                    ),
                    _triggerChip(
                      label: 'R\$/Hora',
                      isSelected: _s.redTriggers.contains('hour'),
                      color: const Color(0xFFEF4444),
                      onChanged: (sel) {
                        final list = List<String>.from(_s.redTriggers);
                        if (sel) {
                          if (!list.contains('hour')) list.add('hour');
                        } else {
                          if (list.length > 1) list.remove('hour');
                        }
                        final updated = _s.copyWith(redTriggers: list);
                        _updateSettings(updated);
                      },
                    ),
                    _triggerChip(
                      label: 'Nota do Passageiro',
                      isSelected: _s.redTriggers.contains('rating'),
                      color: const Color(0xFFEF4444),
                      onChanged: (sel) {
                        final list = List<String>.from(_s.redTriggers);
                        if (sel) {
                          if (!list.contains('rating')) list.add('rating');
                        } else {
                          list.remove('rating');
                        }
                        final updated = _s.copyWith(redTriggers: list);
                        _updateSettings(updated);
                      },
                    ),
                  ],
                ),
              ],
            ),
          ),
          const SizedBox(height: 10),

          // Seção Tarja Amarela
          Container(
            padding: const EdgeInsets.all(10),
            decoration: BoxDecoration(
              color: const Color(0xFFF59E0B).withValues(alpha: 0.08),
              borderRadius: BorderRadius.circular(10),
              border: Border.all(color: const Color(0xFFF59E0B).withValues(alpha: 0.3)),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Row(
                  children: [
                    Icon(Icons.warning_amber_rounded, color: Color(0xFFF59E0B), size: 16),
                    SizedBox(width: 6),
                    Expanded(
                      child: Text(
                        'Tarja Amarela (Atenção / Avaliar):',
                        style: TextStyle(color: Color(0xFFF59E0B), fontSize: 12.5, fontWeight: FontWeight.w800),
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 4),
                Text(
                  'Critérios que mantêm a corrida em status regular caso não seja Vermelha:',
                  style: TextStyle(color: Neon.textDim, fontSize: 11),
                ),
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  children: [
                    _triggerChip(
                      label: 'R\$/Km',
                      isSelected: _s.yellowTriggers.contains('km'),
                      color: const Color(0xFFF59E0B),
                      onChanged: (sel) {
                        final list = List<String>.from(_s.yellowTriggers);
                        if (sel) {
                          if (!list.contains('km')) list.add('km');
                        } else {
                          if (list.length > 1) list.remove('km');
                        }
                        final updated = _s.copyWith(yellowTriggers: list);
                        _updateSettings(updated);
                      },
                    ),
                    _triggerChip(
                      label: 'R\$/Hora',
                      isSelected: _s.yellowTriggers.contains('hour'),
                      color: const Color(0xFFF59E0B),
                      onChanged: (sel) {
                        final list = List<String>.from(_s.yellowTriggers);
                        if (sel) {
                          if (!list.contains('hour')) list.add('hour');
                        } else {
                          if (list.length > 1) list.remove('hour');
                        }
                        final updated = _s.copyWith(yellowTriggers: list);
                        _updateSettings(updated);
                      },
                    ),
                    _triggerChip(
                      label: 'Nota do Passageiro',
                      isSelected: _s.yellowTriggers.contains('rating'),
                      color: const Color(0xFFF59E0B),
                      onChanged: (sel) {
                        final list = List<String>.from(_s.yellowTriggers);
                        if (sel) {
                          if (!list.contains('rating')) list.add('rating');
                        } else {
                          list.remove('rating');
                        }
                        final updated = _s.copyWith(yellowTriggers: list);
                        _updateSettings(updated);
                      },
                    ),
                  ],
                ),
              ],
            ),
          ),
          const SizedBox(height: 10),

          // Seção Tarja Verde
          Container(
            padding: const EdgeInsets.all(10),
            decoration: BoxDecoration(
              color: const Color(0xFF22C55E).withValues(alpha: 0.08),
              borderRadius: BorderRadius.circular(10),
              border: Border.all(color: const Color(0xFF22C55E).withValues(alpha: 0.3)),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Row(
                  children: [
                    Icon(Icons.check_circle, color: Color(0xFF22C55E), size: 16),
                    SizedBox(width: 6),
                    Expanded(
                      child: Text(
                        'Tarja Verde (Bom / Aceitar):',
                        style: TextStyle(color: Color(0xFF22C55E), fontSize: 12.5, fontWeight: FontWeight.w800),
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 4),
                Text(
                  'Fica verde quando todos os parâmetros selecionados atingirem o nível Bom:',
                  style: TextStyle(color: Neon.textDim, fontSize: 11),
                ),
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  children: [
                    _triggerChip(
                      label: 'R\$/Km',
                      isSelected: _s.greenTriggers.contains('km'),
                      color: const Color(0xFF22C55E),
                      onChanged: (sel) {
                        final list = List<String>.from(_s.greenTriggers);
                        if (sel) {
                          if (!list.contains('km')) list.add('km');
                        } else {
                          if (list.length > 1) list.remove('km');
                        }
                        final updated = _s.copyWith(greenTriggers: list);
                        _updateSettings(updated);
                      },
                    ),
                    _triggerChip(
                      label: 'R\$/Hora',
                      isSelected: _s.greenTriggers.contains('hour'),
                      color: const Color(0xFF22C55E),
                      onChanged: (sel) {
                        final list = List<String>.from(_s.greenTriggers);
                        if (sel) {
                          if (!list.contains('hour')) list.add('hour');
                        } else {
                          if (list.length > 1) list.remove('hour');
                        }
                        final updated = _s.copyWith(greenTriggers: list);
                        _updateSettings(updated);
                      },
                    ),
                    _triggerChip(
                      label: 'Nota do Passageiro',
                      isSelected: _s.greenTriggers.contains('rating'),
                      color: const Color(0xFF22C55E),
                      onChanged: (sel) {
                        final list = List<String>.from(_s.greenTriggers);
                        if (sel) {
                          if (!list.contains('rating')) list.add('rating');
                        } else {
                          list.remove('rating');
                        }
                        final updated = _s.copyWith(greenTriggers: list);
                        _updateSettings(updated);
                      },
                    ),
                  ],
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildUnwantedLocationEffectSelector() {
    final isBorder = _s.unwantedLocationEffect == 'purple_border';
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.block_rounded, color: Neon.purple, size: 20),
              SizedBox(width: 8),
              Expanded(
                child: Text(
                  'Destaque para Áreas de Risco',
                  style: TextStyle(color: Neon.white, fontSize: 14, fontWeight: FontWeight.w800),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Text(
            'Como exibir a tarja quando o destino ou busca estiver numa área de risco:',
            style: TextStyle(color: Neon.textDim, fontSize: 12),
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: InkWell(
                  onTap: () {
                    final updated = _s.copyWith(unwantedLocationEffect: 'purple_bg');
                    _updateSettings(updated);
                  },
                  borderRadius: BorderRadius.circular(10),
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
                    decoration: BoxDecoration(
                      color: !isBorder ? Neon.purpleDeep.withValues(alpha: 0.3) : Neon.surfaceHi,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(
                        color: !isBorder ? Neon.lilac : Neon.white12,
                        width: !isBorder ? 2 : 1,
                      ),
                    ),
                    child: Column(
                      children: [
                        Icon(Icons.format_paint, color: !isBorder ? Neon.lilac : Neon.textDim, size: 22),
                        const SizedBox(height: 6),
                        Text(
                          'Fundo Roxo',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            color: !isBorder ? Neon.white : Neon.textDim,
                            fontWeight: FontWeight.w800,
                            fontSize: 12,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '(Padrão · contorno na cor da corrida)',
                          textAlign: TextAlign.center,
                          style: TextStyle(color: Neon.textDim, fontSize: 10),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: InkWell(
                  onTap: () {
                    final updated = _s.copyWith(unwantedLocationEffect: 'purple_border');
                    _updateSettings(updated);
                  },
                  borderRadius: BorderRadius.circular(10),
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
                    decoration: BoxDecoration(
                      color: isBorder ? Neon.purpleDeep.withValues(alpha: 0.2) : Neon.surfaceHi,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(
                        color: isBorder ? Neon.lilac : Neon.white12,
                        width: isBorder ? 2 : 1,
                      ),
                    ),
                    child: Column(
                      children: [
                        Icon(Icons.crop_square_rounded, color: isBorder ? Neon.lilac : Neon.textDim, size: 22),
                        const SizedBox(height: 6),
                        Text(
                          'Contorno Roxo',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            color: isBorder ? Neon.white : Neon.textDim,
                            fontWeight: FontWeight.w800,
                            fontSize: 12,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '(Borda grossa 4dp)',
                          style: TextStyle(color: Neon.textDim, fontSize: 10),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  /// Taxa de serviço padrão do inDrive (varia por região). A oferta que mostra a própria taxa
  /// ("Pagamento do serviço 1%") usa a dela.
  Widget _buildInDriveFeeCard() {
    String pct(double v) => '${v.toStringAsFixed(2).replaceAll('.', ',')}%';
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.percent_rounded, color: Neon.lime, size: 20),
              const SizedBox(width: 8),
              Expanded(
                child: Text('Taxa de Serviço do inDrive',
                    style: TextStyle(color: Neon.white, fontWeight: FontWeight.bold, fontSize: 14)),
              ),
              Text(pct(_s.inDriveFeePct),
                  style: TextStyle(color: Neon.lime, fontSize: 14, fontWeight: FontWeight.w900)),
            ],
          ),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            dense: true,
            value: _s.showInDriveWallet,
            activeThumbColor: Neon.lime,
            onChanged: (v) => _updateSettings(_s.copyWith(showInDriveWallet: v)),
            title: Text('Exibir carteira inDrive',
                style: TextStyle(color: Neon.white, fontSize: 13, fontWeight: FontWeight.w700)),
            subtitle: Text('Mostra o saldo da carteira no Início, abaixo do abastecimento. Padrão: exibir.',
                style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
          ),
          const SizedBox(height: 6),
          Text(
            'Comissão + impostos que o inDrive desconta da tarifa (veja em Ganhos: "Comissão do serviço e impostos" ÷ '
            '"Apenas tarifas"). Varia por região. O card mostra o repasse ao motorista e o Assistente soma o valor pago a você. '
            'Ofertas com taxa própria (ex.: "Pagamento do serviço 1%") usam a da oferta.',
            style: TextStyle(color: Neon.textDim, fontSize: 12),
          ),
          Slider(
            value: _s.inDriveFeePct.clamp(0.0, 25.0),
            min: 0,
            max: 25,
            divisions: 2500,
            activeColor: Neon.lime,
            label: pct(_s.inDriveFeePct),
            onChanged: _setInDriveFee,
          ),
          // Ajuste fino: o deslizante não para no centésimo certo (09/12: esbarrão levou 12,81% a 13,74%)
          Row(
            children: [
              _inDriveFeeStep('−0,05', -0.05),
              _inDriveFeeStep('−0,01', -0.01),
              _inDriveFeeStep('+0,01', 0.01),
              _inDriveFeeStep('+0,05', 0.05),
            ],
          ),
          const SizedBox(height: 4),
          Row(
            children: [
              Expanded(
                child: Text('Padrão 12,81% (R\$ 8,84 de taxa em R\$ 69 de tarifas, 24/11)',
                    style: TextStyle(color: Neon.textDim, fontSize: 10.5)),
              ),
              TextButton(
                onPressed: (_s.inDriveFeePct - _inDriveFeeDefault).abs() < 0.001
                    ? null
                    : () => _setInDriveFee(_inDriveFeeDefault),
                style: TextButton.styleFrom(
                  foregroundColor: Neon.lime,
                  padding: const EdgeInsets.symmetric(horizontal: 8),
                  minimumSize: const Size(0, 32),
                  tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                ),
                child: const Text('Voltar ao padrão', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
              ),
            ],
          ),
        ],
      ),
    );
  }

  static const double _inDriveFeeDefault = 12.81;

  /// Grava a taxa do inDrive com 2 casas (0 a 25%): deslizante, botões de ajuste fino e "Voltar ao padrão".
  void _setInDriveFee(double v) {
    final updated = _s.copyWith(inDriveFeePct: (v.clamp(0.0, 25.0) * 100).round() / 100);
    setState(() => _s = updated);
    // Grava só a taxa por cima do que está salvo (a tela pode estar desatualizada em outros campos)
    _saveMerged(updated);
  }

  /// Botão de ajuste fino da taxa do inDrive (± 1 ou 5 centésimos).
  Widget _inDriveFeeStep(String label, double delta) {
    return Expanded(
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 3),
        child: OutlinedButton(
          onPressed: () => _setInDriveFee(_s.inDriveFeePct + delta),
          style: OutlinedButton.styleFrom(
            foregroundColor: Neon.lime,
            side: BorderSide(color: Neon.lime.withValues(alpha: 0.5)),
            padding: const EdgeInsets.symmetric(vertical: 8),
            minimumSize: const Size(0, 38),
            tapTargetSize: MaterialTapTargetSize.shrinkWrap,
          ),
          child: Text(label, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800)),
        ),
      ),
    );
  }

  Widget _buildInDrivePickupTimeCard() {
    final isBorder = _s.inDrivePickupExcessEffect == 'brown_border';
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Expanded(
                child: Row(
                  children: [
                    Icon(Icons.timer_outlined, color: Color(0xFFF59E0B), size: 20),
                    SizedBox(width: 8),
                    Flexible(
                      child: Text(
                        'Tempo até o Embarque (inDrive)',
                        style: TextStyle(color: Neon.white, fontSize: 13.5, fontWeight: FontWeight.w800),
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
                decoration: BoxDecoration(
                  color: const Color(0xFF78350F),
                  borderRadius: BorderRadius.circular(8),
                  border: Border.all(color: const Color(0xFFF59E0B)),
                ),
                child: Text(
                  '${_s.inDriveMaxPickupMin} min',
                  style: TextStyle(
                      color: (Neon.isLight ? const Color(0xFF92400E) : const Color(0xFFFDE68A)),
                      fontSize: 13,
                      fontWeight: FontWeight.w900),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Text(
            'Limite de deslocamento até o passageiro. Ao exceder, a tarja alerta conforme configurado:',
            style: TextStyle(color: Neon.textDim, fontSize: 12),
          ),
          const SizedBox(height: 10),
          SliderTheme(
            data: SliderTheme.of(context).copyWith(
              activeTrackColor: const Color(0xFFF59E0B),
              inactiveTrackColor: Neon.white12,
              thumbColor: const Color(0xFFF59E0B),
              overlayColor: const Color(0xFFF59E0B).withValues(alpha: 0.2),
            ),
            child: Slider(
              value: _s.inDriveMaxPickupMin.toDouble().clamp(3.0, 20.0),
              min: 3.0,
              max: 20.0,
              divisions: 17,
              label: '${_s.inDriveMaxPickupMin} min',
              onChanged: (val) {
                final updated = _s.copyWith(inDriveMaxPickupMin: val.round());
                _updateSettings(updated);
              },
            ),
          ),
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Text('3 min', style: TextStyle(color: Neon.textDim, fontSize: 9.5, fontWeight: FontWeight.bold)),
              Flexible(
                child: Text(
                  '10 min (Padrão)',
                  textAlign: TextAlign.center,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(color: Neon.white70, fontSize: 9.5, fontWeight: FontWeight.bold),
                ),
              ),
              Text('20 min', style: TextStyle(color: Neon.textDim, fontSize: 9.5, fontWeight: FontWeight.bold)),
            ],
          ),
          const SizedBox(height: 14),
          Text(
            'Efeito ao Exceder o Tempo de Embarque:',
            style: TextStyle(color: Neon.white, fontSize: 12, fontWeight: FontWeight.w700),
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                child: InkWell(
                  onTap: () {
                    final updated = _s.copyWith(inDrivePickupExcessEffect: 'brown_bg');
                    _updateSettings(updated);
                  },
                  borderRadius: BorderRadius.circular(10),
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
                    decoration: BoxDecoration(
                      color: !isBorder ? const Color(0xFF78350F).withValues(alpha: 0.6) : Neon.surfaceHi,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(
                        color: !isBorder ? const Color(0xFFF59E0B) : Neon.white12,
                        width: !isBorder ? 2 : 1,
                      ),
                    ),
                    child: Column(
                      children: [
                        Icon(Icons.format_paint, color: !isBorder ? const Color(0xFFF59E0B) : Neon.textDim, size: 22),
                        const SizedBox(height: 6),
                        Text(
                          'Fundo Marrom',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            color: !isBorder ? Neon.white : Neon.textDim,
                            fontWeight: FontWeight.w800,
                            fontSize: 12,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '(Padrão · contorno na cor da corrida)',
                          textAlign: TextAlign.center,
                          style: TextStyle(color: Neon.textDim, fontSize: 10),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: InkWell(
                  onTap: () {
                    final updated = _s.copyWith(inDrivePickupExcessEffect: 'brown_border');
                    _updateSettings(updated);
                  },
                  borderRadius: BorderRadius.circular(10),
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
                    decoration: BoxDecoration(
                      color: isBorder ? const Color(0xFF78350F).withValues(alpha: 0.3) : Neon.surfaceHi,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(
                        color: isBorder ? const Color(0xFFF59E0B) : Neon.white12,
                        width: isBorder ? 2 : 1,
                      ),
                    ),
                    child: Column(
                      children: [
                        Icon(Icons.crop_square_rounded,
                            color: isBorder ? const Color(0xFFF59E0B) : Neon.textDim, size: 22),
                        const SizedBox(height: 6),
                        Text(
                          'Contorno Marrom',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            color: isBorder ? Neon.white : Neon.textDim,
                            fontWeight: FontWeight.w800,
                            fontSize: 12,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '(Borda grossa 4dp)',
                          style: TextStyle(color: Neon.textDim, fontSize: 10),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildTabletSplitModeCard() {
    final on = _s.tabletSplitMode;
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.tablet_android, color: Neon.cyan, size: 20),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  'Tablet em Tela Dividida',
                  style: TextStyle(color: Neon.white, fontSize: 13.5, fontWeight: FontWeight.w800),
                  overflow: TextOverflow.ellipsis,
                ),
              ),
              Switch(
                value: on,
                activeTrackColor: Neon.cyan,
                onChanged: (v) {
                  final updated = _s.copyWith(tabletSplitMode: v);
                  _updateSettings(updated);
                },
              ),
            ],
          ),
          const SizedBox(height: 4),
          Text(
            'Ative se você usa o app da plataforma em tela dividida (ex: tablet com navegação ao lado). '
            'Permite ler cards de oferta que ultrapassam o espaço da janela da plataforma, '
            'como ofertas que chegam durante uma corrida em andamento.',
            style: TextStyle(color: Neon.textDim, fontSize: 12),
          ),
        ],
      ),
    );
  }

  /// Subpáginas da aba Ajustes (tudo grava na hora; não há botão Salvar).
  Widget _buildSubsection(SettingsSection section) {
    const gap = SizedBox(height: 14);
    final children = switch (section) {
      SettingsSection.aparelhos => [
          _buildLinkGpsCard(),
          gap,
          _buildTabletSplitModeCard(),
          if (_s.workMode != 'solo') ...[gap, _buildSyncCard()],
        ],
      SettingsSection.notificacoes => [_buildMapNotifCard()],
      SettingsSection.historico => [_buildPassengerTripsCard()],
      SettingsSection.veiculo => [
          VehicleCostCard(
            json: _s.costConfigJson,
            onChanged: (j) => _updateSettings(_s.copyWith(costConfigJson: j)),
          ),
        ],
      SettingsSection.aparencia => [_buildThemeCard()],
      _ => [_buildConfigSection()],
    };
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: children);
  }

  /// Aba Configurações: tela dividida, conexão entre aparelhos, sincronização e custos do veículo.
  Widget _buildConfigSection() => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(children: [
            Icon(Icons.settings_rounded, color: Neon.cyan, size: 22),
            SizedBox(width: 8),
            Text('CONFIGURAÇÕES',
                style: TextStyle(color: Neon.white, fontSize: 16, fontWeight: FontWeight.w900, letterSpacing: 1.3)),
          ]),
          const SizedBox(height: 12),
          // Aparência: tema do app (vale na hora, não precisa salvar)
          _buildThemeCard(),
          const SizedBox(height: 14),
          // Histórico: nº de corridas do passageiro ao lado da nota (vale para todas as plataformas)
          _buildPassengerTripsCard(),
          const SizedBox(height: 14),
          // Modo Tablet / Tela Dividida (leitura de cards que ultrapassam a janela da plataforma)
          _buildTabletSplitModeCard(),
          const SizedBox(height: 14),
          // Aparelho conectado (tablet ↔ celular), GPS padrão e endereços para o GPS
          _buildLinkGpsCard(),
          const SizedBox(height: 14),
          // Notificações da oferta lida e da corrida aceita, com os mapas do embarque e do destino
          _buildMapNotifCard(),
          // Sincronização entre Aparelhos (Bluetooth / Wi-Fi Local): só com dois aparelhos
          if (_s.workMode != 'solo') ...[
            const SizedBox(height: 14),
            _buildSyncCard(),
          ],
          const SizedBox(height: 14),
          // Custos do veículo → "Custo R$ X" na tarja, no histórico e no Assistente
          VehicleCostCard(
            json: _s.costConfigJson,
            onChanged: (j) => _updateSettings(_s.copyWith(costConfigJson: j)),
          ),
          const SizedBox(height: 16),
          // Botão próprio da aba Configurações (o do Semáforo fica no fim da aba Semáforo)
          SizedBox(
            width: double.infinity,
            child: ElevatedButton.icon(
              onPressed: _isSaving ? null : () => _saveCurrent(message: 'Configurações salvas com sucesso!'),
              icon: const Icon(Icons.save_rounded),
              label:
                  const Text('SALVAR CONFIGURAÇÕES', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: 1)),
              style: ElevatedButton.styleFrom(
                backgroundColor: Neon.cyan,
                foregroundColor: Neon.onAccent,
                padding: const EdgeInsets.symmetric(vertical: 14),
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
              ),
            ),
          ),
        ],
      );

  Widget _buildThemeCard() => _cardBox(
        accent: Neon.magenta,
        children: [
          _cardTitle(Icons.palette_outlined, Neon.magenta, 'APARÊNCIA'),
          const SizedBox(height: 10),
          for (final t in AppTheme.values) _themeOption(t),
        ],
      );

  Widget _themeOption(AppTheme t) {
    final p = Palette.of(t);
    final selected = Neon.theme == t;
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: InkWell(
        borderRadius: BorderRadius.circular(12),
        onTap: selected ? null : () => setAppTheme(context, t),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
          decoration: BoxDecoration(
            color: p.bg,
            borderRadius: BorderRadius.circular(12),
            border: Border.all(color: selected ? Neon.cyan : Neon.white24, width: selected ? 2 : 1),
          ),
          child: Row(children: [
            for (final c in [p.surface, p.cyan, p.magenta, p.lime])
              Container(
                width: 18,
                height: 18,
                margin: const EdgeInsets.only(right: 4),
                decoration: BoxDecoration(
                  color: c,
                  shape: BoxShape.circle,
                  border: Border.all(color: p.text.withValues(alpha: 0.25)),
                ),
              ),
            const SizedBox(width: 8),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(t == AppTheme.sistema ? '${t.label} (padrão)' : t.label,
                    style: TextStyle(color: p.text, fontWeight: FontWeight.w800, fontSize: 14)),
                Text(t.hint, style: TextStyle(color: p.textDim, fontSize: 11.5)),
              ]),
            ),
            if (selected) Icon(Icons.check_circle, color: p.cyan, size: 22),
          ]),
        ),
      ),
    );
  }

  /// Nº de corridas do passageiro no histórico: ajuste único, vale para 99, Uber e inDrive.
  Widget _buildPassengerTripsCard() {
    final on = _s.showPassengerTrips;
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.people_alt_rounded, color: Neon.cyan, size: 20),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  'Nº de Corridas do Passageiro no Histórico',
                  style: TextStyle(color: Neon.white, fontSize: 13.5, fontWeight: FontWeight.w800),
                ),
              ),
              Switch(
                value: on,
                activeTrackColor: Neon.cyan,
                onChanged: (v) {
                  setState(() => _s = _s.copyWith(showPassengerTrips: v));
                  _saveCurrent(
                    message: v
                        ? 'O histórico vai mostrar o nº de corridas do passageiro.'
                        : 'O histórico não vai mais mostrar o nº de corridas do passageiro.',
                  );
                },
              ),
            ],
          ),
          const SizedBox(height: 4),
          Text(
            'Mostra ao lado da nota quantas corridas o passageiro já fez (ex.: ★ 4,9 · +999 corridas), '
            'quando o card da oferta informa. Vale para todas as plataformas.',
            style: TextStyle(color: Neon.textDim, fontSize: 12),
          ),
        ],
      ),
    );
  }

  void _updateSettings(AppSettings updated) {
    setState(() => _s = updated);
    _saveMerged(updated);
  }

  Widget _cardBox({required Color accent, required List<Widget> children}) => Container(
        padding: const EdgeInsets.all(16),
        decoration: Glass.card(),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: children),
      );

  Widget _cardTitle(IconData icon, Color color, String title) => SectionTitle(icon: icon, color: color, title: title);

  /// Modos de trabalho (DeviceRole.kt): título e o que acontece NESTE aparelho (tablet ou celular).
  static const _modes = <(String, IconData, String, String, String)>[
    (
      'solo',
      Icons.smartphone_rounded,
      'Só este aparelho',
      'Sem pareamento: o GPS e o Street View/Rota abrem neste tablet.',
      'Sem pareamento: o GPS e o Street View/Rota abrem neste celular.',
    ),
    (
      'phone_to_tablet',
      Icons.phonelink_rounded,
      'Celular → Tablet (sem multimídia)',
      'Corrida do tablet: o app da corrida abre o GPS aqui. Corrida do celular: os endereços chegam no popup daqui.',
      'Corrida aceita aqui: os endereços vão ao popup do tablet (GPS lá). O ponteiro 📍 fica aqui.',
    ),
    (
      'tablet_to_phone',
      Icons.tablet_android_rounded,
      'Tablet → Celular (com ou sem multimídia)',
      'Os apps de corrida ficam aqui. Ao tocar em navegar no app da corrida, a coordenada exata vai ao GPS do '
          'celular (na multimídia, se houver).',
      'Os apps de corrida ficam no tablet: a navegação que você abre lá chega aqui no GPS, com a coordenada exata.',
    ),
    (
      'both_multimedia',
      Icons.directions_car_rounded,
      'Tablet + Celular + multimídia',
      'Corrida do tablet: ao tocar em navegar, a coordenada exata vai ao GPS do celular (multimídia). '
          'Corrida do celular: o app da corrida manda o GPS direto à multimídia.',
      'Corrida do celular: o app da corrida manda o GPS direto à multimídia. '
          'Corrida do tablet: a navegação aberta lá chega aqui no GPS.',
    ),
  ];

  static String? _masterOf(String mode) => switch (mode) {
        'tablet_to_phone' => 'tablet',
        'phone_to_tablet' || 'both_multimedia' => 'phone',
        _ => null,
      };

  /// No aparelho que não é o mestre, "Alterar aqui" libera a edição até a aba sair da tela.
  bool _unlockRoles = false;

  Widget _modePicker(bool tablet) {
    final cur = _modes.firstWhere((m) => m.$1 == _s.workMode, orElse: () => _modes[2]);
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      DropdownButtonFormField<String>(
        key: ValueKey(cur.$1),
        initialValue: cur.$1,
        isExpanded: true,
        dropdownColor: Neon.surfaceHi,
        decoration: InputDecoration(
          isDense: true,
          contentPadding: const EdgeInsets.symmetric(horizontal: 10, vertical: 10),
          border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
          enabledBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(12),
            borderSide: BorderSide(color: Neon.lime),
          ),
        ),
        items: [
          for (final m in _modes)
            DropdownMenuItem(
              value: m.$1,
              child: Row(children: [
                Icon(m.$2, color: Neon.lime, size: 20),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(m.$3,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(color: Neon.white, fontSize: 13, fontWeight: FontWeight.w800)),
                ),
              ]),
            ),
        ],
        onChanged: (v) {
          if (v != null && v != _s.workMode) _updateSettings(_s.copyWith(workMode: v));
        },
      ),
      const SizedBox(height: 6),
      Text(tablet ? cur.$4 : cur.$5, style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
      if (cur.$1 != 'solo') ...[
        const SizedBox(height: 4),
        Text(
          'Botão de mapa apertado neste ${tablet ? 'tablet' : 'celular'} abre o Street View/Rota no ${tablet ? 'celular' : 'tablet'} '
          '(em tela cheia no celular e em janela pop-up no tablet).',
          style: TextStyle(color: Neon.white70, fontSize: 11.5, fontWeight: FontWeight.w700),
        ),
      ],
    ]);
  }

  Widget _buildLinkGpsCard() {
    final tablet = MediaQuery.of(context).size.shortestSide >= 600;
    final master = _masterOf(_s.workMode);
    final locked = master != null && master != (tablet ? 'tablet' : 'phone') && !_unlockRoles;
    final paired = _s.workMode != 'solo';
    Widget lock(Widget w) => Opacity(opacity: locked ? 0.45 : 1, child: IgnorePointer(ignoring: locked, child: w));
    final shared = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Botões de mapa abrem', style: TextStyle(color: Neon.white70, fontSize: 12, fontWeight: FontWeight.w700)),
        const SizedBox(height: 4),
        Wrap(spacing: 8, children: [
          ChoiceChip(
            label: const Text('Street View'),
            selected: _s.mapMode != 'route',
            onSelected: (_) => _updateSettings(_s.copyWith(mapMode: 'streetview')),
          ),
          ChoiceChip(
            label: const Text('Rota até o endereço'),
            tooltip: 'Trajeto traçado no Google Maps, sem iniciar a navegação',
            selected: _s.mapMode == 'route',
            onSelected: (_) => _updateSettings(_s.copyWith(mapMode: 'route')),
          ),
        ]),
        const SizedBox(height: 10),
        Text('GPS padrão', style: TextStyle(color: Neon.white70, fontSize: 12, fontWeight: FontWeight.w700)),
        const SizedBox(height: 4),
        Wrap(spacing: 8, children: [
          ChoiceChip(
            label: const Text('Google Maps'),
            selected: _s.gpsApp == 'gmaps',
            onSelected: (_) => _updateSettings(_s.copyWith(gpsApp: 'gmaps')),
          ),
          ChoiceChip(
            label: const Text('Waze'),
            selected: _s.gpsApp == 'waze',
            onSelected: (_) => _updateSettings(_s.copyWith(gpsApp: 'waze')),
          ),
        ]),
      ],
    );
    return _cardBox(
      accent: Neon.lime,
      children: [
        _cardTitle(Icons.devices_rounded, Neon.lime, 'Modo de Trabalho (Celular e Tablet)'),
        const SizedBox(height: 4),
        Text(
          'Escolha como celular e tablet trabalham juntos. O modo vale para os dois aparelhos: cada um faz a sua parte sozinho.',
          style: TextStyle(color: Neon.textDim, fontSize: 12),
        ),
        const SizedBox(height: 10),
        if (master != null && master != (tablet ? 'tablet' : 'phone'))
          Container(
            margin: const EdgeInsets.only(bottom: 10),
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
            decoration: BoxDecoration(
              color: Neon.amber.withValues(alpha: 0.10),
              borderRadius: BorderRadius.circular(10),
              border: Border.all(color: Neon.amber.withValues(alpha: 0.6)),
            ),
            child: Row(children: [
              Icon(_unlockRoles ? Icons.lock_open_rounded : Icons.lock_rounded, color: Neon.amber, size: 18),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  _unlockRoles
                      ? 'Editando aqui: a mudança vai para o ${master == 'tablet' ? 'tablet' : 'celular'}.'
                      : 'Definido no ${master == 'tablet' ? 'TABLET' : 'CELULAR'} (mestre deste modo).',
                  style: TextStyle(color: Neon.white, fontSize: 12, fontWeight: FontWeight.w700),
                ),
              ),
              if (!_unlockRoles)
                TextButton(
                  onPressed: () => setState(() => _unlockRoles = true),
                  child: const Text('Alterar aqui'),
                ),
            ]),
          ),
        lock(_modePicker(tablet)),
        if (paired) ...[
          const SizedBox(height: 10),
          Text('Conexão entre os aparelhos',
              style: TextStyle(color: Neon.white70, fontSize: 12, fontWeight: FontWeight.w700)),
          const SizedBox(height: 4),
          Wrap(spacing: 8, children: [
            ChoiceChip(
              label: const Text('Automático'),
              selected: _s.linkTransport == 'auto',
              onSelected: (_) => _updateSettings(_s.copyWith(linkTransport: 'auto')),
            ),
            ChoiceChip(
              label: const Text('Wi-Fi'),
              selected: _s.linkTransport == 'wifi',
              onSelected: (_) => _updateSettings(_s.copyWith(linkTransport: 'wifi')),
            ),
            ChoiceChip(
              label: const Text('Bluetooth'),
              selected: _s.linkTransport == 'bluetooth',
              onSelected: (_) => _updateSettings(_s.copyWith(linkTransport: 'bluetooth')),
            ),
          ]),
          const SizedBox(height: 8),
          Row(children: [
            Expanded(
              child: OutlinedButton.icon(
                icon: const Icon(Icons.wifi_tethering_rounded, size: 18),
                label: const Text('Testar conexão'),
                onPressed: () async {
                  final messenger = ScaffoldMessenger.of(context);
                  messenger.showSnackBar(const SnackBar(content: Text('Procurando o outro aparelho na rede…')));
                  final r = await Native.linkTest();
                  messenger.hideCurrentSnackBar();
                  messenger.showSnackBar(SnackBar(
                    content: Text(r.message),
                    backgroundColor: r.success ? const Color(0xFF15803D) : Neon.red,
                  ));
                },
              ),
            ),
          ]),
        ],
        const SizedBox(height: 10),
        lock(shared),
        if (tablet) ...[
          const SizedBox(height: 10),
          Text(paired ? 'GPS abre neste tablet em' : 'GPS e Street View/Rota abrem neste tablet em',
              style: TextStyle(color: Neon.white70, fontSize: 12, fontWeight: FontWeight.w700)),
          const SizedBox(height: 4),
          Wrap(spacing: 8, children: [
            ChoiceChip(
              label: const Text('Janela pop-up'),
              selected: _s.gpsWindow == 'popup',
              onSelected: (_) => _updateSettings(_s.copyWith(gpsWindow: 'popup')),
            ),
            ChoiceChip(
              label: const Text('Tela dividida'),
              selected: _s.gpsWindow == 'split',
              onSelected: (_) => _updateSettings(_s.copyWith(gpsWindow: 'split')),
            ),
            ChoiceChip(
              label: const Text('Tela cheia'),
              selected: _s.gpsWindow == 'full',
              onSelected: (_) => _updateSettings(_s.copyWith(gpsWindow: 'full')),
            ),
          ]),
        ],
        const SizedBox(height: 10),
        Row(children: [
          Expanded(
            child: FilledButton.icon(
              icon: const Icon(Icons.alt_route_rounded, size: 18),
              label: const Text('Endereços p/ GPS'),
              onPressed: () async {
                await GpsAddressesSheet.show(context, _s);
                final fresh = await Native.getSettings();
                if (mounted) setState(() => _s = fresh);
              },
            ),
          ),
        ]),
      ],
    );
  }

  /// Notificações com mapa (oferta lida e corrida aceita) e o nº de corridas do passageiro nelas:
  /// cada um liga/desliga neste aparelho ou nos dois.
  Widget _buildMapNotifCard() {
    final tablet = MediaQuery.of(context).size.shortestSide >= 600;
    final solo = _s.workMode == 'solo';
    final here = tablet ? _s.mapNotifTablet : _s.mapNotifPhone;
    final other = tablet ? _s.mapNotifPhone : _s.mapNotifTablet;
    final both = !solo && _s.mapNotifBoth;
    final tripsHere = tablet ? _s.notifTripsTablet : _s.notifTripsPhone;
    final tripsOther = tablet ? _s.notifTripsPhone : _s.notifTripsTablet;
    final tripsBoth = !solo && _s.notifTripsBoth;
    return _cardBox(
      accent: Neon.lime,
      children: [
        Row(children: [
          Expanded(child: _cardTitle(Icons.map_outlined, Neon.lime, 'NOTIFICAÇÕES COM MAPA')),
          Switch(
            value: here,
            activeTrackColor: Neon.lime,
            onChanged: (v) => _updateSettings(mapNotifApply(_s, tablet: tablet, on: v, both: both)),
          ),
        ]),
        Text(
          'Notificação da oferta lida e da corrida aceita, com os botões do mapa do embarque e do destino.',
          style: TextStyle(color: Neon.textDim, fontSize: 12),
        ),
        if (!solo)
          ..._perDeviceScope(
            tablet: tablet,
            here: here,
            other: other,
            both: both,
            onlyHere: () => _updateSettings(_s.copyWith(mapNotifBoth: false)),
            onBoth: () => _updateSettings(mapNotifApply(_s, tablet: tablet, on: here, both: true)),
            onWord: 'ligadas',
            offWord: 'desligadas',
          ),
        const Divider(height: 22),
        Row(children: [
          Expanded(
            child: Text('Nº de corridas do passageiro',
                style: TextStyle(color: Neon.white, fontSize: 13.5, fontWeight: FontWeight.w700)),
          ),
          Switch(
            value: tripsHere,
            activeTrackColor: Neon.lime,
            onChanged: (v) => _updateSettings(notifTripsApply(_s, tablet: tablet, on: v, both: tripsBoth)),
          ),
        ]),
        Text(
          'Aparece na caixa da nota da notificação: "4,91 • 438" ("+999" para quem passou de 999, "novo" para '
          'passageiro sem corridas).',
          style: TextStyle(color: Neon.textDim, fontSize: 12),
        ),
        if (!solo)
          ..._perDeviceScope(
            tablet: tablet,
            here: tripsHere,
            other: tripsOther,
            both: tripsBoth,
            onlyHere: () => _updateSettings(_s.copyWith(notifTripsBoth: false)),
            onBoth: () => _updateSettings(notifTripsApply(_s, tablet: tablet, on: tripsHere, both: true)),
            onWord: 'mostra',
            offWord: 'não mostra',
          ),
      ],
    );
  }

  /// "Ligar ou desligar vale: Neste aparelho | Nos dois aparelhos" e a situação dos dois aparelhos.
  List<Widget> _perDeviceScope({
    required bool tablet,
    required bool here,
    required bool other,
    required bool both,
    required VoidCallback onlyHere,
    required VoidCallback onBoth,
    required String onWord,
    required String offWord,
  }) {
    final hereName = tablet ? 'Tablet' : 'Celular';
    final otherName = tablet ? 'Celular' : 'Tablet';
    String state(bool on) => on ? onWord : offWord;
    return [
      const SizedBox(height: 10),
      Text('Ligar ou desligar vale', style: TextStyle(color: Neon.white70, fontSize: 12, fontWeight: FontWeight.w700)),
      const SizedBox(height: 4),
      Wrap(spacing: 8, children: [
        ChoiceChip(
          label: const Text('Neste aparelho'),
          selected: !both,
          onSelected: (_) => onlyHere(),
        ),
        ChoiceChip(
          label: const Text('Nos dois aparelhos'),
          tooltip: 'O outro aparelho passa a ficar igual a este',
          selected: both,
          onSelected: (_) => onBoth(),
        ),
      ]),
      const SizedBox(height: 6),
      Text('Agora: $hereName ${state(here)} • $otherName ${state(other)}',
          style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
    ];
  }

  Widget _buildIdlePopupCard() {
    return _cardBox(
      accent: Neon.amber,
      children: [
        Row(children: [
          Expanded(child: _cardTitle(Icons.hourglass_bottom_rounded, Neon.amber, 'Popup "Sem Corridas"')),
          Switch(
            value: _s.idlePopupEnabled,
            activeTrackColor: Neon.amber,
            onChanged: (v) => _updateSettings(_s.copyWith(idlePopupEnabled: v)),
          ),
        ]),
        Text(
          'Depois de ${_s.idlePopupMinutes} min sem corridas, abre um popup para informar o local de maior demanda '
          'e enviar ao GPS do celular.',
          style: TextStyle(color: Neon.textDim, fontSize: 12),
        ),
        if (_s.idlePopupEnabled) ...[
          Slider(
            value: _s.idlePopupMinutes.toDouble().clamp(1, 60),
            min: 1,
            max: 60,
            divisions: 59,
            label: '${_s.idlePopupMinutes} min',
            activeColor: Neon.amber,
            onChanged: (v) => setState(() => _s = _s.copyWith(idlePopupMinutes: v.round())),
            onChangeEnd: (v) => _updateSettings(_s.copyWith(idlePopupMinutes: v.round())),
          ),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            value: _s.idlePopupRepeat,
            activeTrackColor: Neon.amber,
            onChanged: (v) => _updateSettings(_s.copyWith(idlePopupRepeat: v)),
            title: Text('Reabrir se continuar sem corridas', style: TextStyle(color: Neon.white, fontSize: 13)),
            subtitle: Text('Se fechar o popup, um novo aparece a cada ${_s.idlePopupMinutes} min',
                style: TextStyle(color: Neon.textDim, fontSize: 11.5)),
          ),
        ],
      ],
    );
  }

  /// Sincronização em tempo real (sem botão): o que muda num aparelho vai ao outro em segundos.
  Widget _buildSyncCard() {
    final pending = syncPending(_pushStatus);
    final color = pending ? Neon.amber : Neon.lime;
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionTitle(icon: Icons.sync_rounded, color: Neon.cyan, title: 'Sincronização em tempo real'),
          const SizedBox(height: 8),
          Text(
            'Cada card gravado, editado ou excluído aqui aparece no outro aparelho em segundos, pela conexão '
            'escolhida acima. Configurações, mapas, custos e prompts também vão sozinhos. Fora de alcance, as '
            'mudanças ficam guardadas e saem quando os aparelhos se encontram — não precisa sincronizar à mão.',
            style: AppText.caption,
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Container(
                width: 10,
                height: 10,
                decoration: BoxDecoration(shape: BoxShape.circle, color: color),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Text(
                  syncStatusText(_pushStatus, DateTime.now()),
                  style: AppText.body.copyWith(fontWeight: FontWeight.w600, color: color),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _triggerChip({
    required String label,
    required bool isSelected,
    required Color color,
    required ValueChanged<bool> onChanged,
  }) {
    return FilterChip(
      label: Text(label),
      selected: isSelected,
      onSelected: onChanged,
      selectedColor: color.withValues(alpha: 0.25),
      backgroundColor: Neon.surfaceHi,
      labelStyle: TextStyle(
        color: isSelected ? Neon.white : Neon.textDim,
        fontSize: 12,
        fontWeight: isSelected ? FontWeight.w800 : FontWeight.w600,
      ),
      side: BorderSide(color: isSelected ? color : Neon.white12, width: isSelected ? 1.5 : 1.0),
      checkmarkColor: color,
    );
  }

  bool _isAppEnabled(String app) {
    switch (app) {
      case 'Uber':
        return _s.uberEnabled;
      case '99':
        return _s.app99Enabled;
      case 'inDrive':
        return _s.inDriveEnabled;
      default:
        return true;
    }
  }

  void _setAppEnabled(String app, bool on) {
    switch (app) {
      case 'Uber':
        _s = _s.copyWith(uberEnabled: on);
        break;
      case '99':
        _s = _s.copyWith(app99Enabled: on);
        break;
      case 'inDrive':
        _s = _s.copyWith(inDriveEnabled: on);
        break;
    }
  }
}
