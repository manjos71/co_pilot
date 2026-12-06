import 'dart:async';
import 'package:flutter/material.dart';

import '../bridge.dart';
import '../main.dart' show setAppTheme;
import '../theme.dart';
import 'gps_addresses_sheet.dart';
import 'vehicle_cost_card.dart';

/// Semáforo (parâmetros da tarja) ou Configurações (tela dividida, conexão, sincronização, custos do veículo —
/// embutidas no fim da aba Configurações).
enum SettingsSection { semaforo, configuracoes }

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
  bool _isSyncingNow = false;
  String _versionDisplay = '';
  String? _localIp;
  late final TextEditingController _peerIpController;

  @override
  void initState() {
    super.initState();
    _peerIpController = TextEditingController();
    _load();
    _roleWatch = Timer.periodic(const Duration(seconds: 3), (_) => _refreshRoleSettings());
  }

  Timer? _roleWatch;

  /// O modo de trabalho trocado no outro aparelho chega por baixo da tela: atualiza só esses campos (sem perder
  /// o que estiver sendo editado no Semáforo).
  Future<void> _refreshRoleSettings() async {
    if (!widget.active || !_loaded) return;
    try {
      final f = await Native.getSettings();
      if (f.workMode == _s.workMode && f.mapMode == _s.mapMode && f.gpsApp == _s.gpsApp) return;
      if (!mounted) return;
      setState(() => _s = _s.copyWith(workMode: f.workMode, mapMode: f.mapMode, gpsApp: f.gpsApp));
      _baseline = {..._baseline, 'workMode': f.workMode, 'mapMode': f.mapMode, 'gpsApp': f.gpsApp};
    } catch (_) {}
  }

  @override
  void dispose() {
    _roleWatch?.cancel();
    _peerIpController.dispose();
    super.dispose();
  }

  Future<void> _triggerSync() async {
    setState(() => _isSyncingNow = true);
    try {
      final res = await Native.syncHistory(
        method: _s.syncMethod,
        peerIp: _peerIpController.text.trim().isNotEmpty ? _peerIpController.text.trim() : null,
      );
      final ok = (res['success'] as bool?) ?? false;
      final msg = (res['message'] as String?) ?? (ok ? 'Sincronizado!' : 'Falha na sincronização.');
      // As configurações podem ter vindo do outro aparelho: recarrega a tela
      if (ok) {
        final fresh = await Native.getSettings();
        if (mounted) setState(() => _s = fresh);
      }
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
          SnackBar(content: Text('Erro ao sincronizar: $e'), backgroundColor: Neon.red),
        );
      }
    } finally {
      if (mounted) setState(() => _isSyncingNow = false);
    }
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
      final ver = await Native.getAppVersion();
      final ip = await Native.getLocalIp();
      if (mounted) {
        setState(() {
          _s = s;
          _versionDisplay = (ver['versionDisplay'] ?? '') as String;
          _localIp = ip;
          if (s.peerSyncIp != null) {
            _peerIpController.text = s.peerSyncIp!;
          }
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
    if (!_loaded) return Center(child: CircularProgressIndicator(color: Neon.cyan));

    if (widget.section == SettingsSection.configuracoes) return _buildConfigSection();

    final currentCfg = _currentConfig();

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
      children: [
        // --- Título / Cabeçalho ---
        Row(
          children: [
            Icon(Icons.tune_rounded, color: Neon.amber, size: 28),
            const SizedBox(width: 10),
            Expanded(
              child: Text(
                'SEMÁFORO DE CORRIDAS',
                style: TextStyle(
                  color: Neon.white,
                  fontSize: 18,
                  fontWeight: FontWeight.w900,
                  letterSpacing: 1.5,
                ),
                overflow: TextOverflow.ellipsis,
              ),
            ),
            if (_isSaving) ...[
              const SizedBox(width: 8),
              SizedBox(
                width: 20,
                height: 20,
                child: CircularProgressIndicator(strokeWidth: 2, color: Neon.cyan),
              ),
            ],
          ],
        ),
        const SizedBox(height: 6),
        Text(
          'Defina os parâmetros para leitura da corrida. A tarja indicará se a corrida compensa com base nas cores do semáforo configurado.',
          style: TextStyle(color: Neon.textDim, fontSize: 13),
        ),
        const SizedBox(height: 16),

        // --- Legenda do Semáforo ---
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
          decoration: BoxDecoration(
            color: Neon.surfaceHi,
            borderRadius: BorderRadius.circular(12),
            border: Border.all(color: Neon.white.withValues(alpha: 0.1)),
          ),
          child: SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                _StatusLegend(color: Color(0xFFEF4444), label: 'Ruim (Recusar)'),
                SizedBox(width: 10),
                _StatusLegend(color: Color(0xFFF59E0B), label: 'Atenção (Avaliar)'),
                SizedBox(width: 10),
                _StatusLegend(color: Color(0xFF22C55E), label: 'Bom (Aceitar)'),
                SizedBox(width: 10),
                _StatusLegend(color: Neon.lilac, label: 'Área de Risco'),
                SizedBox(width: 10),
                _StatusLegend(color: Color(0xFFD97706), label: 'Embarque Longo'),
              ],
            ),
          ),
        ),
        const SizedBox(height: 18),

        // --- Seletor de Aplicativo (Abas) ---
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          child: Row(
            children: [
              _appChip('Geral', Icons.tune),
              const SizedBox(width: 8),
              _appChip('Uber', Icons.directions_car),
              const SizedBox(width: 8),
              _appChip('99', Icons.local_taxi),
              const SizedBox(width: 8),
              _appChip('inDrive', Icons.speed),
            ],
          ),
        ),
        const SizedBox(height: 16),

        // --- Card Principal de Configuração do Semáforo ---
        NeonCard(
          color: Neon.cyan,
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                      'Parâmetros: $_selectedApp',
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        color: Neon.white,
                        fontSize: 16,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ),
                  if (_selectedApp != 'Geral') ...[
                    Text(
                      _isAppEnabled(_selectedApp) ? 'Ativo' : 'Desativado',
                      style: TextStyle(
                        color: _isAppEnabled(_selectedApp) ? Neon.lime : Neon.textDim,
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                    Switch(
                      value: _isAppEnabled(_selectedApp),
                      activeTrackColor: Neon.lime,
                      onChanged: (on) {
                        setState(() {
                          _setAppEnabled(_selectedApp, on);
                        });
                        _saveCurrent();
                      },
                    ),
                  ],
                ],
              ),
              Divider(color: Neon.white12, height: 20),
              if (_selectedApp == 'Geral') ...[
                // Seletor Deslizante Geral de R$/Hora com divisão de 1 em vez de 5
                Container(
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(
                    color: Neon.white.withValues(alpha: 0.04),
                    borderRadius: BorderRadius.circular(12),
                    border: Border.all(color: Neon.cyan.withValues(alpha: 0.35)),
                  ),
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
                          value: _s.hourDelta.clamp(-15.0, 15.0),
                          min: -15.0,
                          max: 15.0,
                          divisions: 30, // Divisão de 1 em vez de 5!
                          label: _s.hourDelta == 0
                              ? '0'
                              : (_s.hourDelta > 0 ? '+${_s.hourDelta.round()}' : '${_s.hourDelta.round()}'),
                          onChanged: (val) {
                            final delta = val.roundToDouble();
                            final updated = _s.copyWith(hourDelta: delta);
                            setState(() => _s = updated);
                            Native.saveSettings(updated);
                          },
                        ),
                      ),
                      Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          Text('-R\$ 15',
                              style: TextStyle(color: Neon.textDim, fontSize: 9.5, fontWeight: FontWeight.bold)),
                          Flexible(
                            child: Text(
                              'Padrão (0)',
                              textAlign: TextAlign.center,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(color: Neon.white70, fontSize: 9.5, fontWeight: FontWeight.bold),
                            ),
                          ),
                          Text('+R\$ 15',
                              style: TextStyle(color: Neon.textDim, fontSize: 9.5, fontWeight: FontWeight.bold)),
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 14),

                // Seletor Único de Tempo de Tarja (Centralizado na aba Geral para todas plataformas)
                Container(
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(
                    color: Neon.white.withValues(alpha: 0.04),
                    borderRadius: BorderRadius.circular(12),
                    border: Border.all(color: Neon.white12),
                  ),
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
                          onChanged: (val) {
                            final updated = _s.copyWith(overlayDurationSeconds: val.round());
                            setState(() => _s = updated);
                            Native.saveSettings(updated);
                          },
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
                          Text('15s',
                              style: TextStyle(color: Neon.textDim, fontSize: 9.5, fontWeight: FontWeight.bold)),
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 14),

                // Popup "sem corridas há X min"
                _buildIdlePopupCard(),
                const SizedBox(height: 14),

                // Configurações de Cores da Tarja (Overlay Preferences)
                _buildOverlayColorPreferences(),
                const SizedBox(height: 14),

                // Destaque para Áreas de Risco (Fundo Roxo vs Contorno Roxo)
                _buildUnwantedLocationEffectSelector(),
                const SizedBox(height: 14),

                // Limite de Tempo até Embarque no inDrive (Fundo Marrom vs Contorno Marrom)
                _buildInDrivePickupTimeCard(),
                const SizedBox(height: 14),

                // Taxa de serviço do inDrive (repasse ao motorista no card e no Assistente)
                _buildInDriveFeeCard(),
                const SizedBox(height: 14),

                // Resumo Comparativo das Plataformas
                _buildPlatformComparison(),
                const SizedBox(height: 16),
                SizedBox(
                  width: double.infinity,
                  child: ElevatedButton.icon(
                    onPressed: () async {
                      await _saveCurrent();
                      if (!context.mounted) return;
                      ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(
                          content: Text('Configurações Gerais salvas com sucesso!'),
                          backgroundColor: Color(0xFF15803D),
                          duration: Duration(seconds: 2),
                        ),
                      );
                    },
                    icon: Icon(Icons.check_circle_outline, color: Neon.onAccent, size: 20),
                    label: Text(
                      'SALVAR CONFIGURAÇÃO GERAL',
                      style: TextStyle(color: Neon.onAccent, fontWeight: FontWeight.w900, fontSize: 13),
                    ),
                    style: ElevatedButton.styleFrom(
                      backgroundColor: Neon.cyan,
                      padding: const EdgeInsets.symmetric(vertical: 14),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                    ),
                  ),
                ),
              ] else ...[
                // Aba da Plataforma específica: Parâmetros base individualizados
                Container(
                  margin: const EdgeInsets.only(bottom: 14),
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    color: Neon.white.withValues(alpha: 0.04),
                    borderRadius: BorderRadius.circular(12),
                    border: Border.all(color: Neon.white12),
                  ),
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

                if (_selectedApp == 'inDrive') ...[
                  const SizedBox(height: 12),
                  _buildInDrivePickupTimeCard(),
                  const SizedBox(height: 12),
                  _buildInDriveFeeCard(),
                ],

                const SizedBox(height: 16),
                SizedBox(
                  width: double.infinity,
                  child: ElevatedButton.icon(
                    onPressed: () async {
                      await _saveCurrent();
                      if (!context.mounted) return;
                      ScaffoldMessenger.of(context).showSnackBar(
                        SnackBar(
                          content: Text('Configurações de $_selectedApp salvas com sucesso!'),
                          backgroundColor: const Color(0xFF15803D),
                          duration: const Duration(seconds: 2),
                        ),
                      );
                    },
                    icon: Icon(Icons.check_circle_outline, color: Neon.onAccent, size: 20),
                    label: Text(
                      'SALVAR CONFIGURAÇÃO ($_selectedApp)',
                      style: TextStyle(color: Neon.onAccent, fontWeight: FontWeight.w900, fontSize: 13),
                    ),
                    style: ElevatedButton.styleFrom(
                      backgroundColor: Neon.lime,
                      padding: const EdgeInsets.symmetric(vertical: 14),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: 24),

        if (_versionDisplay.isNotEmpty) ...[
          const SizedBox(height: 24),
          Center(
            child: Text(
              'Amigão • $_versionDisplay',
              style: TextStyle(
                color: Neon.textDim,
                fontSize: 12,
                fontWeight: FontWeight.w600,
                letterSpacing: 0.8,
              ),
            ),
          ),
          const SizedBox(height: 12),
        ],
      ],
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
    _saveCurrent();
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
      decoration: BoxDecoration(
        color: Neon.white.withValues(alpha: 0.04),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: Neon.white12),
      ),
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
          height: 40,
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
                  width: 32,
                  height: 40,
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
                  width: 32,
                  height: 40,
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
      decoration: BoxDecoration(
        color: Neon.white.withValues(alpha: 0.03),
        borderRadius: BorderRadius.circular(8),
        border: Border.all(color: Neon.white10),
      ),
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

  Widget _buildOverlayColorPreferences() {
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Neon.white.withValues(alpha: 0.04),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: Neon.white12),
      ),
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
                        setState(() => _s = updated);
                        Native.saveSettings(updated);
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
                        setState(() => _s = updated);
                        Native.saveSettings(updated);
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
                        setState(() => _s = updated);
                        Native.saveSettings(updated);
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
                        setState(() => _s = updated);
                        Native.saveSettings(updated);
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
                        setState(() => _s = updated);
                        Native.saveSettings(updated);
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
                        setState(() => _s = updated);
                        Native.saveSettings(updated);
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
                        setState(() => _s = updated);
                        Native.saveSettings(updated);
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
                        setState(() => _s = updated);
                        Native.saveSettings(updated);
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
                        setState(() => _s = updated);
                        Native.saveSettings(updated);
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
      decoration: BoxDecoration(
        color: Neon.white.withValues(alpha: 0.04),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: Neon.purple.withValues(alpha: 0.35)),
      ),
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
                    setState(() => _s = updated);
                    Native.saveSettings(updated);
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
                    setState(() => _s = updated);
                    Native.saveSettings(updated);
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
      decoration: BoxDecoration(
        color: Neon.white.withValues(alpha: 0.04),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: Neon.lime.withValues(alpha: 0.35)),
      ),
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
            onChanged: (v) {
              final updated = _s.copyWith(inDriveFeePct: (v * 100).round() / 100);
              setState(() => _s = updated);
              Native.saveSettings(updated);
            },
          ),
          Text('Padrão 12,81% (R\$ 8,84 de taxa em R\$ 69 de tarifas, 24/11)',
              style: TextStyle(color: Neon.textDim, fontSize: 10.5)),
        ],
      ),
    );
  }

  Widget _buildInDrivePickupTimeCard() {
    final isBorder = _s.inDrivePickupExcessEffect == 'brown_border';
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Neon.white.withValues(alpha: 0.04),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: const Color(0xFFF59E0B).withValues(alpha: 0.35)),
      ),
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
                setState(() => _s = updated);
                Native.saveSettings(updated);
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
                    setState(() => _s = updated);
                    Native.saveSettings(updated);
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
                    setState(() => _s = updated);
                    Native.saveSettings(updated);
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
      decoration: BoxDecoration(
        color: Neon.white.withValues(alpha: 0.04),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: on ? Neon.cyan.withValues(alpha: 0.6) : Neon.white12),
      ),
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
                  setState(() => _s = updated);
                  Native.saveSettings(updated);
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
          // Modo Tablet / Tela Dividida (leitura de cards que ultrapassam a janela da plataforma)
          _buildTabletSplitModeCard(),
          const SizedBox(height: 14),
          // Aparelho conectado (tablet ↔ celular), GPS padrão e endereços para o GPS
          _buildLinkGpsCard(),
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
                Text(t == AppTheme.neon ? '${t.label} (padrão)' : t.label,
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

  void _updateSettings(AppSettings updated) {
    setState(() => _s = updated);
    _saveMerged(updated);
  }

  Widget _cardBox({required Color accent, required List<Widget> children}) => Container(
        padding: const EdgeInsets.all(14),
        decoration: BoxDecoration(
          color: Neon.white.withValues(alpha: 0.04),
          borderRadius: BorderRadius.circular(12),
          border: Border.all(color: accent.withValues(alpha: 0.5)),
        ),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: children),
      );

  Widget _cardTitle(IconData icon, Color color, String title) => Row(
        children: [
          Icon(icon, color: color, size: 20),
          const SizedBox(width: 8),
          Expanded(
            child: Text(title, style: TextStyle(color: Neon.white, fontSize: 13.5, fontWeight: FontWeight.w800)),
          ),
        ],
      );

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

  Widget _buildSyncCard() {
    final isBt = _s.syncMethod == 'bluetooth';
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Neon.white.withValues(alpha: 0.04),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: Neon.cyan.withValues(alpha: 0.35)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.sync_rounded, color: Neon.cyan, size: 20),
              SizedBox(width: 8),
              Expanded(
                child: Text(
                  'Sincronização entre Aparelhos',
                  style: TextStyle(color: Neon.white, fontSize: 13.5, fontWeight: FontWeight.w800),
                  overflow: TextOverflow.ellipsis,
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Text(
            'Um toque sincroniza tudo entre o celular e o tablet: histórico (sem duplicar), semáforo, mapas e áreas de risco, custos, IA e prompts salvos. Nas configurações vale a mais recente; ajustes próprios de cada aparelho (tela dividida, tarja, pasta dos prints, câmera, conexão) ficam como estão.',
            style: TextStyle(color: Neon.textDim, fontSize: 12),
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: InkWell(
                  onTap: () {
                    final updated = _s.copyWith(syncMethod: 'bluetooth');
                    setState(() => _s = updated);
                    Native.saveSettings(updated);
                  },
                  borderRadius: BorderRadius.circular(10),
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
                    decoration: BoxDecoration(
                      color: isBt ? Neon.cyan.withValues(alpha: 0.22) : Neon.surfaceHi,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(
                        color: isBt ? Neon.cyan : Neon.white12,
                        width: isBt ? 2 : 1,
                      ),
                    ),
                    child: Column(
                      children: [
                        Icon(Icons.bluetooth, color: isBt ? Neon.cyan : Neon.textDim, size: 22),
                        const SizedBox(height: 6),
                        Text(
                          'Bluetooth',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            color: isBt ? Neon.white : Neon.textDim,
                            fontWeight: FontWeight.w800,
                            fontSize: 12,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '(Offline / Pareado)',
                          style: TextStyle(color: Neon.textDim, fontSize: 9.5),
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
                    final updated = _s.copyWith(syncMethod: 'wifi');
                    setState(() => _s = updated);
                    Native.saveSettings(updated);
                  },
                  borderRadius: BorderRadius.circular(10),
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
                    decoration: BoxDecoration(
                      color: !isBt ? const Color(0xFF22C55E).withValues(alpha: 0.22) : Neon.surfaceHi,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(
                        color: !isBt ? const Color(0xFF22C55E) : Neon.white12,
                        width: !isBt ? 2 : 1,
                      ),
                    ),
                    child: Column(
                      children: [
                        Icon(Icons.wifi, color: !isBt ? const Color(0xFF22C55E) : Neon.textDim, size: 22),
                        const SizedBox(height: 6),
                        Text(
                          'Wi-Fi Local',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            color: !isBt ? Neon.white : Neon.textDim,
                            fontWeight: FontWeight.w800,
                            fontSize: 12,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '(Roteador Celular)',
                          style: TextStyle(color: Neon.textDim, fontSize: 9.5),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ],
          ),
          if (!isBt) ...[
            const SizedBox(height: 10),
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
              decoration: BoxDecoration(
                color: Neon.white.withValues(alpha: 0.03),
                borderRadius: BorderRadius.circular(8),
                border: Border.all(color: Neon.white10),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Icon(Icons.info_outline, size: 14, color: Neon.textDim),
                      const SizedBox(width: 6),
                      Text(
                        _localIp != null ? 'IP deste aparelho: $_localIp' : 'Conecte ao Wi-Fi ou Roteador',
                        style: TextStyle(color: Neon.cyan, fontSize: 11.5, fontWeight: FontWeight.w700),
                      ),
                    ],
                  ),
                  const SizedBox(height: 6),
                  TextField(
                    controller: _peerIpController,
                    style: TextStyle(color: Neon.white, fontSize: 12.5),
                    keyboardType: TextInputType.datetime,
                    decoration: InputDecoration(
                      isDense: true,
                      contentPadding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                      hintText: 'IP do outro aparelho (ex: 192.168.15.103)',
                      hintStyle: TextStyle(color: Neon.textDim, fontSize: 11.5),
                      filled: true,
                      fillColor: Neon.inputFill,
                      border: OutlineInputBorder(
                          borderRadius: BorderRadius.circular(6), borderSide: BorderSide(color: Neon.white24)),
                      enabledBorder: OutlineInputBorder(
                          borderRadius: BorderRadius.circular(6), borderSide: BorderSide(color: Neon.white24)),
                      focusedBorder: OutlineInputBorder(
                          borderRadius: BorderRadius.circular(6), borderSide: BorderSide(color: Neon.cyan)),
                    ),
                    onChanged: (val) {
                      final updated = _s.copyWith(peerSyncIp: val.trim().isEmpty ? null : val.trim());
                      _s = updated;
                      Native.saveSettings(updated);
                    },
                  ),
                ],
              ),
            ),
          ],
          const SizedBox(height: 12),
          SizedBox(
            width: double.infinity,
            child: OutlinedButton.icon(
              onPressed: _isSyncingNow ? null : _triggerSync,
              icon: _isSyncingNow
                  ? SizedBox(
                      width: 16,
                      height: 16,
                      child: CircularProgressIndicator(strokeWidth: 2, color: Neon.cyan),
                    )
                  : Icon(isBt ? Icons.bluetooth_searching : Icons.wifi_find, size: 18),
              label: Text(_isSyncingNow ? 'SINCRONIZANDO...' : 'SINCRONIZAR TUDO AGORA'),
              style: OutlinedButton.styleFrom(
                foregroundColor: isBt ? Neon.cyan : const Color(0xFF22C55E),
                side: BorderSide(color: isBt ? Neon.cyan : const Color(0xFF22C55E)),
                padding: const EdgeInsets.symmetric(vertical: 12),
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
              ),
            ),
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

  Widget _appChip(String name, IconData icon) {
    final selected = _selectedApp == name;
    return ChoiceChip(
      avatar: Icon(icon, size: 18, color: selected ? Neon.onAccent : Neon.textDim),
      label: Text(name),
      selected: selected,
      onSelected: (_) => setState(() => _selectedApp = name),
      selectedColor: Neon.cyan,
      backgroundColor: Neon.surfaceHi,
      labelStyle: TextStyle(
        color: selected ? Neon.onAccent : Neon.white,
        fontWeight: FontWeight.bold,
      ),
      side: BorderSide(color: selected ? Neon.cyan : Neon.white12),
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

class _StatusLegend extends StatelessWidget {
  const _StatusLegend({required this.color, required this.label});

  final Color color;
  final String label;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: 8,
          height: 8,
          decoration: BoxDecoration(shape: BoxShape.circle, color: color),
        ),
        const SizedBox(width: 5),
        Text(
          label,
          style: TextStyle(color: color, fontSize: 10.5, fontWeight: FontWeight.bold),
        ),
      ],
    );
  }
}
