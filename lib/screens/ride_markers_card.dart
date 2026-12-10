import 'dart:convert';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';

/// Marcadores de corrida da plataforma da aba do Semáforo (99, Uber ou inDrive): o que marca o ACEITE,
/// o EMBARQUE do passageiro e o FIM de cada corrida. Na aba Geral o card não aparece.
/// Cada etapa tem um 1º e um 2º teste — qualquer um marca (o 1º é o principal; o 2º vale quando o 1º não é lido).
/// Teste = expressão ("ou" = um ou outro; "+" = os dois na tela) + local da tela + tipo.
/// O JSON é o mesmo de `RideMarkers` (Kotlin): {"99": {"aceite": [{expr, zone, kind}, …], …}, …}.
/// Salvar troca só a plataforma da aba; as outras ficam como estão (plataforma ausente = padrão no Kotlin).
class RideMarkersCard extends StatefulWidget {
  const RideMarkersCard({super.key, required this.platform, required this.json, required this.onSave});

  /// Plataforma da aba do Semáforo ('99', 'Uber' ou 'inDrive'); outra (ex.: 'Geral') esconde o card.
  final String platform;

  /// Configuração salva (null = regras padrão).
  final String? json;
  final Future<void> Function(String json) onSave;

  @override
  State<RideMarkersCard> createState() => _RideMarkersCardState();
}

class _MarkerTest {
  _MarkerTest(String expr, this.zone, this.kind) : expr = TextEditingController(text: expr);
  final TextEditingController expr;
  String zone;
  String kind;

  Map<String, dynamic> toJson() => {'expr': expr.text.trim(), 'zone': zone, 'kind': kind};

  void setFrom(Map<String, dynamic> m) {
    expr.text = (m['expr'] as String?) ?? '';
    zone = _zones.containsKey(m['zone']) ? m['zone'] as String : 'qualquer';
    kind = _kinds.containsKey(m['kind']) ? m['kind'] as String : 'tela';
  }
}

const _platforms = ['99', 'Uber', 'inDrive'];
const _stages = [
  ('aceite', 'Aceite', Icons.check_circle_rounded),
  ('inicio', 'Embarque', Icons.hail_rounded),
  ('fim', 'Fim', Icons.flag_circle_rounded),
];
const _zones = {
  'qualquer': 'Qualquer lugar',
  'superior': 'Parte superior',
  'centro': 'Centro',
  'inferior': 'Parte inferior',
};
const _kinds = {
  'tela': 'Aparece na tela',
  'toque': 'Toque no botão',
  'some': 'Some da tela',
};

Map<String, dynamic> _decode(String? json) {
  if (json == null || json.trim().isEmpty) return {};
  try {
    final v = jsonDecode(json);
    return v is Map ? Map<String, dynamic>.from(v) : {};
  } catch (_) {
    return {};
  }
}

class _RideMarkersCardState extends State<RideMarkersCard> with AutomaticKeepAliveClientMixin {
  /// Padrão vindo do Kotlin (as regras de hoje escritas como marcadores).
  Map<String, dynamic> _defaults = const {};
  final Map<String, Map<String, List<_MarkerTest>>> _cfg = {
    for (final p in _platforms)
      p: {
        for (final s in _stages) s.$1: [_MarkerTest('', 'qualquer', 'tela'), _MarkerTest('', 'qualquer', 'tela')],
      },
  };

  /// Plataformas com edição ainda não salva: não são recarregadas quando a configuração muda por fora
  /// (outro aparelho, outra aba) e seguem na memória ao trocar de aba.
  final Set<String> _dirty = {};
  bool _loaded = false;
  bool _saving = false;

  String get _platform => widget.platform;

  /// Mantém o card vivo ao rolar a tela enquanto houver edição não salva.
  @override
  bool get wantKeepAlive => _dirty.isNotEmpty;

  @override
  void initState() {
    super.initState();
    _init();
  }

  Future<void> _init() async {
    try {
      _defaults = _decode(await Native.rideMarkerDefaults());
    } catch (_) {
      _defaults = const {};
    }
    _fill(widget.json);
    if (mounted) setState(() => _loaded = true);
  }

  @override
  void didUpdateWidget(covariant RideMarkersCard old) {
    super.didUpdateWidget(old);
    // Configuração que mudou por fora (outro aparelho, salvamento): recarrega o que não está em edição
    if (widget.json != old.json && _loaded) setState(() => _fill(widget.json));
  }

  @override
  void dispose() {
    for (final st in _cfg.values) {
      for (final tests in st.values) {
        for (final t in tests) {
          t.expr.dispose();
        }
      }
    }
    super.dispose();
  }

  /// Preenche com a configuração salva; plataforma/etapa ausente fica com o padrão (igual ao Kotlin).
  void _fill(String? json) {
    final saved = _decode(json);
    for (final p in _platforms) {
      if (_dirty.contains(p)) continue;
      for (final s in _stages) {
        final list = ((saved[p] as Map?)?[s.$1] as List?) ?? ((_defaults[p] as Map?)?[s.$1] as List?) ?? const [];
        _setTests(_cfg[p]![s.$1]!, list);
      }
    }
  }

  void _setTests(List<_MarkerTest> tests, List list) {
    for (var i = 0; i < tests.length; i++) {
      tests[i].setFrom(i < list.length ? Map<String, dynamic>.from(list[i] as Map) : const {});
    }
  }

  void _markDirty() {
    if (_dirty.add(_platform)) {
      setState(() {});
      updateKeepAlive();
    }
  }

  void _restorePlatform() {
    setState(() {
      for (final s in _stages) {
        _setTests(_cfg[_platform]![s.$1]!, ((_defaults[_platform] as Map?)?[s.$1] as List?) ?? const []);
      }
    });
    _markDirty();
  }

  Future<void> _save() async {
    // Salva a plataforma desta aba E as outras editadas e não salvas (09/12: editou a inDrive, trocou para a aba
    // da 99 e salvou ali — só a 99 era gravada e a mudança da inDrive se perdia)
    final toSave = {..._dirty, _platform};
    setState(() => _saving = true);
    try {
      // Parte do que está salvo agora (pode ter chegado do outro aparelho) e troca só as plataformas editadas
      String? current = widget.json;
      try {
        current = (await Native.getSettings()).rideMarkersJson ?? widget.json;
      } catch (_) {}
      final out = _decode(current);
      for (final p in toSave) {
        out[p] = {for (final s in _stages) s.$1: _cfg[p]![s.$1]!.map((t) => t.toJson()).toList()};
      }
      await widget.onSave(jsonEncode(out));
      if (mounted) {
        setState(() => _dirty.removeAll(toSave));
        updateKeepAlive();
      }
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    super.build(context);
    if (!_platforms.contains(_platform)) return const SizedBox.shrink();
    final dirty = _dirty.contains(_platform);
    final anyDirty = _dirty.isNotEmpty;
    return Padding(
      padding: const EdgeInsets.only(top: 16),
      child: NeonCard(
        color: Neon.amber,
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(children: [
              Icon(Icons.rule_rounded, color: Neon.amber, size: 24),
              const SizedBox(width: 10),
              Expanded(
                child: Text(
                  'Marcadores de Corrida: $_platform',
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 15),
                ),
              ),
            ]),
            const SizedBox(height: 6),
            Text(
              'O que marca o aceite, o embarque do passageiro e o fim de cada corrida da $_platform. Qualquer teste marca: '
              'o 1º é o principal e o 2º vale quando o 1º não for lido.\n'
              '• "ou" = um ou outro (ex.: Tenho interesse ou Aceitar)\n'
              '• "+" = os dois na tela (ex.: Aguardando passageiro + Nota do passageiro)\n'
              '• Atalhos: Nota do passageiro, Avaliação do passageiro, PIN do passageiro\n'
              '• Local: a parte da tela do app onde o texto aparece (superior, centro ou inferior).',
              style: TextStyle(color: Neon.textDim, fontSize: 11.5, height: 1.35),
            ),
            if (!_loaded)
              const Padding(
                padding: EdgeInsets.all(16),
                child: Center(child: CircularProgressIndicator(strokeWidth: 2)),
              )
            else
              for (final s in _stages) _stageBlock(s.$1, s.$2, s.$3),
            const SizedBox(height: 8),
            // Um embaixo do outro: lado a lado não cabe em celular estreito (320 dp)
            TextButton.icon(
              onPressed: _loaded ? _restorePlatform : null,
              icon: Icon(Icons.restore_rounded, size: 18, color: Neon.textDim),
              label: Text('Voltar ao padrão da $_platform', style: TextStyle(color: Neon.textDim, fontSize: 12)),
            ),
            const SizedBox(height: 4),
            SizedBox(
              width: double.infinity,
              child: ElevatedButton.icon(
                onPressed: (!_loaded || _saving) ? null : _save,
                icon: Icon(anyDirty ? Icons.save_rounded : Icons.check_rounded, color: Neon.onAccent, size: 18),
                label: Text(
                  // Edição não salva em outra aba aparece aqui (e é salva junto)
                  anyDirty
                      ? 'SALVAR MARCADORES${(_dirty.length > 1 || !dirty) ? ' (${_dirty.join(' e ')})' : ''}'
                      : 'MARCADORES SALVOS',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: Neon.onAccent, fontWeight: FontWeight.w900, fontSize: 13),
                ),
                style: ElevatedButton.styleFrom(
                  backgroundColor: anyDirty ? Neon.lime : Neon.amber.withValues(alpha: 0.6),
                  padding: const EdgeInsets.symmetric(vertical: 12),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }

  Color _stageColor(String stage) => switch (stage) {
        'aceite' => Neon.okGreen,
        'inicio' => Neon.cyan,
        _ => Neon.magenta,
      };

  Widget _stageBlock(String key, String label, IconData icon) {
    final color = _stageColor(key);
    final tests = _cfg[_platform]![key]!;
    return Container(
      margin: const EdgeInsets.only(top: 12),
      padding: const EdgeInsets.fromLTRB(10, 8, 10, 10),
      decoration: Glass.inset(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(children: [
            Icon(icon, color: color, size: 18),
            const SizedBox(width: 6),
            Text(label, style: TextStyle(color: color, fontWeight: FontWeight.w800, fontSize: 13)),
          ]),
          for (var i = 0; i < tests.length; i++) _testEditor(key, i, tests[i], color),
        ],
      ),
    );
  }

  Widget _testEditor(String stage, int i, _MarkerTest t, Color color) {
    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          TextField(
            key: ValueKey('e$_platform$stage$i'),
            controller: t.expr,
            onChanged: (_) => _markDirty(),
            style: TextStyle(color: Neon.white, fontSize: 13, fontWeight: FontWeight.w600),
            decoration: InputDecoration(
              isDense: true,
              labelText: '${i + 1}º teste',
              labelStyle: TextStyle(color: color, fontSize: 12),
              hintText: i == 0 ? 'Expressão principal' : 'Expressão reserva (vazio = desligado)',
              hintStyle: TextStyle(color: Neon.white38, fontSize: 12),
              filled: true,
              fillColor: Neon.inputFill,
              contentPadding: const EdgeInsets.symmetric(horizontal: 10, vertical: 10),
              border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
              enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(10),
                borderSide: BorderSide(color: Neon.white12),
              ),
            ),
          ),
          const SizedBox(height: 6),
          Row(children: [
            Expanded(
              child: _dropdown(
                key: 'z$_platform$stage$i${t.zone}',
                value: t.zone,
                options: _zones,
                icon: Icons.crop_portrait_rounded,
                onChanged: (v) {
                  setState(() => t.zone = v);
                  _markDirty();
                },
              ),
            ),
            const SizedBox(width: 8),
            Expanded(
              child: _dropdown(
                key: 'k$_platform$stage$i${t.kind}',
                value: t.kind,
                options: _kinds,
                icon: Icons.touch_app_rounded,
                onChanged: (v) {
                  setState(() => t.kind = v);
                  _markDirty();
                },
              ),
            ),
          ]),
        ],
      ),
    );
  }

  Widget _dropdown({
    required String key,
    required String value,
    required Map<String, String> options,
    required IconData icon,
    required ValueChanged<String> onChanged,
  }) {
    return DropdownButtonFormField<String>(
      key: ValueKey(key),
      initialValue: value,
      isExpanded: true,
      dropdownColor: Neon.surfaceHi,
      decoration: InputDecoration(
        isDense: true,
        prefixIcon: Icon(icon, size: 16, color: Neon.textDim),
        prefixIconConstraints: const BoxConstraints(minWidth: 30),
        contentPadding: const EdgeInsets.symmetric(horizontal: 6, vertical: 8),
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(10),
          borderSide: BorderSide(color: Neon.white12),
        ),
      ),
      items: [
        for (final e in options.entries)
          DropdownMenuItem(
            value: e.key,
            child: Text(e.value, overflow: TextOverflow.ellipsis, style: TextStyle(color: Neon.white, fontSize: 12)),
          ),
      ],
      onChanged: (v) {
        if (v != null) onChanged(v);
      },
    );
  }
}
