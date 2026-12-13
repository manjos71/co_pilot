import 'dart:convert';
import 'dart:io';
import 'dart:math';
import 'package:flutter/material.dart';

import '../bridge.dart';
import '../services/day_report.dart';
import '../services/gemini_service.dart';
import '../services/vehicle_cost.dart';
import '../theme.dart';
import '../widgets/app_sheet.dart';
import '../widgets/chart_view.dart';
import 'shift_report_view.dart';

class AssistantScreen extends StatefulWidget {
  const AssistantScreen({super.key, required this.active});

  final bool active;

  @override
  State<AssistantScreen> createState() => _AssistantScreenState();
}

class _ChatMessage {
  _ChatMessage({
    required this.isUser,
    required this.text,
    required this.time,
    this.savedPrompt,
    this.attachmentPath,
    this.charts = const [],
    this.notes = const [],
  });

  final bool isUser;
  final String text;
  final DateTime time;
  final String? savedPrompt;
  final String? attachmentPath;
  final List<ChartSpec> charts; // gráficos pedidos pela IA (bloco ```grafico```)
  final List<String> notes; // resultado das ações (ex.: arquivo salvo)
}

class _AssistantScreenState extends State<AssistantScreen> {
  final TextEditingController _inputController = TextEditingController();
  final ScrollController _scrollController = ScrollController();

  List<OfferRecord> _history = const [];
  List<String> _savedPrompts = const [];
  AppSettings _settings = const AppSettings();
  final List<_ChatMessage> _messages = [];
  bool _loading = false;
  bool _histLoaded = false; // primeira leitura do histórico (o Relatório mostra "carregando" até lá)
  int _segment = 0; // 0 = Chat, 1 = Relatório

  String? _attachedFilePath;
  Map<String, dynamic>? _attachedAnalysis;
  bool _isListening = false;

  final List<String> _defaultSuggestions = [
    'Qual é o meu valor hora de hoje até o momento com base no meu histórico?',
    'Com base no meu histórico de hoje até o momento quando devo atingir a meta de R\$400,00?',
    'Qual o total faturado até o momento em todas as plataformas?',
    'Quantas corridas eu aceitei hoje e qual a plataforma mais rentável?',
    'Resumo completo do meu dia de trabalho com métricas de desempenho',
    'Quanto fiz bruto de ontem às {hora} até agora? Relatório por plataforma',
  ];

  @override
  void initState() {
    super.initState();
    _loadData();
    _addInitialGreeting();
  }

  @override
  void didUpdateWidget(covariant AssistantScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.active && !oldWidget.active) {
      _loadData();
    }
  }

  void _addInitialGreeting() {
    if (_messages.isEmpty) {
      _messages.add(
        _ChatMessage(
          isUser: false,
          text: '👋 Olá, motorista! Sou o **Amigão**, seu assistente inteligente e estratégico.\n\n'
              'Estou conectado ao seu histórico de corridas e às suas metas em tempo real. '
              'Você pode digitar, falar pelo microfone ou anexar prints de corridas!',
          time: DateTime.now(),
        ),
      );
    }
  }

  /// Alerta destrutivo curto (o único pop-up centralizado permitido pelo CLAUDE.md).
  Future<void> _confirmClearChat() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Limpar a conversa?'),
        content: const Text('As mensagens desta conversa com o Assistente serão apagadas.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancelar')),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, true),
            style: FilledButton.styleFrom(backgroundColor: Neon.red, foregroundColor: Colors.white),
            child: const Text('Limpar'),
          ),
        ],
      ),
    );
    if (ok == true) _clearChat();
  }

  /// Menu ⋯ do cabeçalho: motor de IA, atualizar e limpar (ações secundárias fora da tela).
  Future<void> _showMenu() async {
    final ai = GeminiAssistantService.instance;
    final v = await showActionSheet<String>(
      context,
      title: 'Assistente',
      subtitle: ai.isConfigured ? 'Motor ativo: ${ai.activeLabel}' : 'Sem chave de IA: usando o cálculo local',
      actions: [
        SheetAction(
          value: 'ai',
          label: 'Motor de IA',
          subtitle: 'Gemini, GPT, Qwen ou outro compatível',
          icon: Icons.vpn_key_rounded,
          color: Neon.purple,
        ),
        const SheetAction(
          value: 'reload',
          label: 'Atualizar dados do histórico',
          icon: Icons.refresh_rounded,
        ),
        const SheetAction(
          value: 'clear',
          label: 'Limpar conversa',
          icon: Icons.delete_sweep_rounded,
          destructive: true,
        ),
      ],
    );
    if (!mounted || v == null) return;
    switch (v) {
      case 'ai':
        _showAiProviderDialog();
      case 'reload':
        await _loadData();
        if (mounted) {
          ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Dados do histórico atualizados.')));
        }
      case 'clear':
        _confirmClearChat();
    }
  }

  /// Escolha do motor de IA: Gemini (diálogo próprio) ou GPT / Qwen / outro compatível OpenAI.
  void _showAiProviderDialog() {
    final cfg = AiConfig.fromSettings(_settings);
    var selected = AiProvider.byId(cfg.provider);
    final keyCtrl = TextEditingController();
    final modelCtrl = TextEditingController();
    final baseCtrl = TextEditingController(text: cfg.customBaseUrl);
    void loadFields() {
      keyCtrl.text = cfg.keys[selected.id] ?? '';
      modelCtrl.text = cfg.modelFor(selected);
    }

    loadFields();
    showAppSheet<void>(
      context,
      title: 'Motor de IA do Assistente',
      subtitle: 'Sem chave, o Assistente usa o cálculo local',
      icon: Icons.vpn_key_rounded,
      iconColor: Neon.purple,
      builder: (ctx) => StatefulBuilder(
        builder: (context, setDlg) => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                for (final p in AiProvider.all)
                  ChoiceChip(
                    label: Text(p.label),
                    selected: selected.id == p.id,
                    onSelected: (_) => setDlg(() {
                      cfg.keys[selected.id] = keyCtrl.text.trim();
                      cfg.models[selected.id] = modelCtrl.text.trim();
                      selected = p;
                      loadFields();
                    }),
                  ),
              ],
            ),
            const SizedBox(height: 14),
            if (selected.id == 'gemini')
              Text('O Gemini tem configuração própria (chave e modelo).', style: AppText.caption)
            else ...[
              TextField(
                controller: keyCtrl,
                obscureText: true,
                decoration: const InputDecoration(labelText: 'Chave da API (API key)'),
              ),
              const SizedBox(height: 10),
              TextField(
                controller: modelCtrl,
                decoration: InputDecoration(
                  labelText: 'Modelo',
                  hintText: selected.defaultModel.isEmpty ? 'ex: deepseek-chat' : selected.defaultModel,
                ),
              ),
              if (selected.id == 'custom') ...[
                const SizedBox(height: 10),
                TextField(
                  controller: baseCtrl,
                  decoration: const InputDecoration(
                    labelText: 'URL base (compatível OpenAI)',
                    hintText: 'ex: https://api.deepseek.com/v1',
                  ),
                ),
              ],
              const SizedBox(height: 8),
              Text(
                selected.id == 'qwen'
                    ? 'Chave do Alibaba Cloud Model Studio (DashScope internacional).'
                    : selected.id == 'openai'
                        ? 'Chave da OpenAI (platform.openai.com).'
                        : 'DeepSeek, Groq, OpenRouter ou servidor próprio com endpoint /chat/completions.',
                style: AppText.caption,
              ),
            ],
            const SizedBox(height: 18),
            FilledButton(
              onPressed: () async {
                if (selected.id == 'gemini') {
                  Navigator.pop(ctx);
                  // Uma gaveta por vez: abre a do Gemini depois que esta fechar
                  WidgetsBinding.instance.addPostFrameCallback((_) {
                    if (mounted) _showGeminiConfigDialog();
                  });
                  return;
                }
                cfg.provider = selected.id;
                cfg.keys[selected.id] = keyCtrl.text.trim();
                cfg.models[selected.id] = modelCtrl.text.trim();
                cfg.customBaseUrl = baseCtrl.text.trim();
                final updated = _settings.copyWith(aiConfigJson: cfg.toJson());
                await Native.saveSettings(updated);
                GeminiAssistantService.instance.configure(updated);
                if (!mounted) return;
                setState(() => _settings = updated);
                if (ctx.mounted) Navigator.pop(ctx);
                final ok = GeminiAssistantService.instance.isConfigured;
                ScaffoldMessenger.of(this.context).showSnackBar(SnackBar(
                  content: Text(ok
                      ? 'Motor ativado: ${GeminiAssistantService.instance.activeLabel}'
                      : 'Informe a chave${selected.id == 'custom' ? ', o modelo e a URL base' : ''}.'),
                  backgroundColor: ok ? Neon.purple : Neon.red,
                ));
              },
              child: Text(selected.id == 'gemini' ? 'Configurar Gemini' : 'Salvar'),
            ),
          ],
        ),
      ),
    );
  }

  void _showGeminiConfigDialog() {
    final keyController = TextEditingController(text: _settings.geminiApiKey ?? '');
    final activeModels = [
      'gemini-flash-lite-latest',
      'gemini-3.5-flash-lite',
      'gemini-3.1-flash-lite',
      'gemini-3-flash-preview',
      'gemini-flash-latest',
    ];
    final legacyModels = [
      'gemini-2.5-flash',
      'gemini-2.5-pro',
      'gemini-2.0-flash',
      'gemini-1.5-flash-latest',
      'gemini-1.5-flash',
      'gemini-1.5-pro',
      'gemini-pro',
    ];
    final allKnown = [...activeModels, ...legacyModels];

    String selectedModel =
        allKnown.contains(_settings.geminiModel) ? _settings.geminiModel : 'gemini-flash-lite-latest';
    // Se o usuário tinha um modelo descontinuado selecionado, migra suavemente para o novo recomendado
    if (legacyModels.contains(selectedModel)) {
      selectedModel = 'gemini-flash-lite-latest';
    }

    final keyController2 = keyController;
    showAppSheet<void>(
      context,
      title: 'Google Gemini',
      subtitle: 'Chave gratuita em aistudio.google.com',
      icon: Icons.auto_awesome_rounded,
      iconColor: Neon.purple,
      builder: (ctx) => StatefulBuilder(
        builder: (context, setDlgState) => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              'Com a chave do Google Gemini, o Assistente responde com IA e entende prints. Sem a chave, '
              'continua funcionando com o cálculo local.',
              style: AppText.caption,
            ),
            const SizedBox(height: 14),
            TextField(
              controller: keyController2,
              obscureText: true,
              decoration: const InputDecoration(labelText: 'Chave Gemini API (AIzaSy…)', hintText: 'Cole a chave aqui'),
            ),
            const SizedBox(height: 12),
            DropdownButtonFormField<String>(
              initialValue: selectedModel,
              decoration: const InputDecoration(labelText: 'Modelo'),
              items: const [
                DropdownMenuItem(value: 'gemini-flash-lite-latest', child: Text('Gemini Flash-Lite (recomendado)')),
                DropdownMenuItem(value: 'gemini-3.5-flash-lite', child: Text('Gemini 3.5 Flash-Lite (alta precisão)')),
                DropdownMenuItem(value: 'gemini-3.1-flash-lite', child: Text('Gemini 3.1 Flash-Lite')),
                DropdownMenuItem(value: 'gemini-3-flash-preview', child: Text('Gemini 3.0 Flash Preview')),
                DropdownMenuItem(value: 'gemini-flash-latest', child: Text('Gemini Flash Latest')),
              ],
              onChanged: (val) {
                if (val != null) setDlgState(() => selectedModel = val);
              },
            ),
            const SizedBox(height: 18),
            FilledButton(
              onPressed: () async {
                final key = keyController2.text.trim();
                final cfg = AiConfig.fromSettings(_settings)..provider = 'gemini';
                final updated = _settings.copyWith(
                  geminiApiKey: key,
                  geminiModel: selectedModel,
                  aiConfigJson: cfg.toJson(),
                );
                await Native.saveSettings(updated);
                GeminiAssistantService.instance.init(apiKey: key, modelName: selectedModel);
                GeminiAssistantService.instance.configure(updated);
                if (!mounted) return;
                setState(() => _settings = updated);
                if (ctx.mounted) Navigator.pop(ctx);
                ScaffoldMessenger.of(this.context).showSnackBar(
                  SnackBar(
                    content: Text(
                        key.isNotEmpty ? 'Motor Google Gemini ativado.' : 'Chave removida. Usando o cálculo local.'),
                    backgroundColor: key.isNotEmpty ? Neon.purple : Neon.surfaceHi,
                  ),
                );
              },
              child: const Text('Salvar'),
            ),
          ],
        ),
      ),
    );
  }

  void _clearChat() {
    setState(() {
      _messages.clear();
      _attachedFilePath = null;
      _attachedAnalysis = null;
      _addInitialGreeting();
    });
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text('Conversa reiniciada com sucesso.'),
        backgroundColor: Neon.surfaceHi,
        duration: Duration(seconds: 2),
      ),
    );
  }

  Future<void> _handlePickAttachment() async {
    try {
      final res = await Native.pickAttachment();
      if (!mounted) return;
      if (res['success'] == true) {
        setState(() {
          _attachedFilePath = res['filePath'] as String?;
          _attachedAnalysis = res;
        });
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(
              res['hasOffer'] == true
                  ? 'Print lido: ${res['source']} R\$ ${(res['price'] as num?)?.toStringAsFixed(2)}! Envie sua pergunta ou toque em enviar.'
                  : 'Imagem anexada com sucesso!',
            ),
            backgroundColor: const Color(0xFF15803D),
            duration: const Duration(seconds: 3),
          ),
        );
      } else {
        final msg = res['message'] as String? ?? 'Nenhum print selecionado.';
        if (msg != 'Operação cancelada.' && msg != 'Nenhum anexo selecionado.') {
          ScaffoldMessenger.of(context).showSnackBar(
            SnackBar(
              content: Text(msg),
              backgroundColor: Neon.surfaceHi,
            ),
          );
        }
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text('Erro ao anexar print: $e'),
            backgroundColor: const Color(0xFFEF4444),
          ),
        );
      }
    }
  }

  Future<void> _handleVoiceInput() async {
    setState(() => _isListening = true);
    try {
      final res = await Native.startSpeechInput();
      if (!mounted) return;
      if (res['success'] == true) {
        final text = (res['text'] as String? ?? '').trim();
        if (text.isNotEmpty) {
          final current = _inputController.text.trim();
          final newText = current.isEmpty ? text : '$current $text';
          setState(() {
            _inputController.text = newText;
            _inputController.selection = TextSelection.fromPosition(
              TextPosition(offset: newText.length),
            );
          });
        }
      } else {
        final msg = res['message'] as String? ?? '';
        if (msg.isNotEmpty &&
            msg != 'Gravação cancelada.' &&
            msg != 'Operação cancelada.' &&
            msg != 'Nenhuma fala detectada.') {
          ScaffoldMessenger.of(context).showSnackBar(
            SnackBar(content: Text(msg), backgroundColor: Neon.surfaceHi),
          );
        }
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text('Erro no microfone: $e'), backgroundColor: const Color(0xFFEF4444)),
        );
      }
    } finally {
      if (mounted) setState(() => _isListening = false);
    }
  }

  Future<void> _loadData() async {
    try {
      final h = await Native.getHistory();
      final prompts = await Native.getSavedPrompts();
      final s = await Native.getSettings();
      // Odômetro total e custo/km: o relatório e a IA contam os km rodados de verdade
      DayReport.odometer = await Native.odometerLog();
      DayReport.perKmSetting = VehicleCostConfig.fromJson(s.costConfigJson).perKm;
      DayReport.pauseMinutes = s.pauseMinutes;
      // Motor de IA escolhido (Gemini, GPT, Qwen ou outro compatível OpenAI)
      GeminiAssistantService.instance.configure(s);
      if (mounted) {
        setState(() {
          _histLoaded = true;
          _history = h.where((o) => o.price >= 4.0).toList();
          _savedPrompts = prompts;
          _settings = s;
        });
      }
    } catch (_) {
      if (mounted) setState(() => _histLoaded = true);
    }
  }

  Future<void> _savePrompt(String prompt) async {
    final p = prompt.trim();
    if (p.isEmpty) return;
    final ok = await Native.savePrompt(p);
    if (!mounted) return;
    if (ok) {
      await _loadData();
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text('Prompt salvo com sucesso: "$p"'),
          backgroundColor: const Color(0xFF15803D),
          duration: const Duration(seconds: 2),
        ),
      );
    } else {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text('Este prompt já está na sua lista de salvos.'),
          backgroundColor: Neon.amber,
          duration: Duration(seconds: 2),
        ),
      );
    }
  }

  Future<void> _deletePrompt(String prompt) async {
    await Native.deleteSavedPrompt(prompt);
    await _loadData();
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text('Prompt removido dos salvos.'),
        backgroundColor: Neon.surfaceHi,
        duration: Duration(seconds: 2),
      ),
    );
  }

  static final _varRe = RegExp(r'\{([^{}\n]{1,40})\}');
  static const _odometroVar = 'odometro';

  /// "Quanto fiz hoje" / "bruto hoje" salvos pedem a leitura do odômetro parcial antes de responder.
  static bool _isTodayEarningsPrompt(String q) {
    final l = q.toLowerCase();
    return l.contains('hoje') && (l.contains('quanto fiz') || l.contains('bruto'));
  }

  /// Anota a leitura do odômetro do turno (zerado no começo do turno). Devolve a resposta local se a mensagem era só
  /// a leitura; com pergunta junto, devolve null e a mensagem segue para a IA (que já recebe a leitura no relatório).
  Future<String?> _registerOdometer(String text) async {
    final km = DayReport.odometerShiftFrom(text);
    if (km == null || km <= 0) return null;
    final today = DayReport.build(_history).odoLast;
    try {
      DayReport.odometer = await Native.addOdometer(km);
    } catch (e) {
      return '⚠️ Não consegui anotar o odômetro: $e';
    }
    final rest = text.replaceFirst(DayReport.odoShiftRe, '').replaceAll(RegExp(r'[\s.,;!]+'), ' ').trim();
    final onlyReading = !text.contains('?') && rest.split(' ').where((w) => w.length > 2).length <= 2;
    if (!onlyReading) return null;
    String n(double v) => v.toStringAsFixed(v % 1 == 0 ? 0 : 1).replaceAll('.', ',');
    final b = StringBuffer('📍 Odômetro do turno: **${n(km)} km** às ${DayReport.hhmm(DateTime.now())}.');
    if (today != null && km < today.km) {
      b.write(' É menor que a leitura das ${DayReport.hhmm(today.at)} (${n(today.km)} km): entendi que você zerou para '
          'um novo turno, e os km do turno anterior continuam contando no dia.');
    }
    final r = DayReport.build(_history);
    if (r.odoKm != null) {
      b.write('\n\nHoje: ${r.odometerText}.');
      if (r.odoCost != null) b.write('\n**Lucro pelo odômetro: ${DayReport.brl(r.totalEarnings - r.odoCost! - r.tolls)}**');
    }
    return b.toString();
  }

  static double? _odometerFrom(String q) {
    final m = RegExp(r'od[ôo]metro parcial\D{0,3}?(\d+(?:[.,]\d+)?)', caseSensitive: false).firstMatch(q);
    return m == null ? null : double.tryParse(m.group(1)!.replaceAll(',', '.'));
  }

  /// Prompt com campos variáveis ("combustível a R$ {litro} o litro"): pergunta cada valor (preenchido com o último
  /// usado) e devolve o texto preenchido; null se o motorista cancelar. Sem campos, devolve o próprio texto.
  Future<String?> _fillTemplate(String template) async {
    final names = <String>[];
    for (final m in _varRe.allMatches(template)) {
      final n = m.group(1)!.trim();
      if (n.isNotEmpty && !names.contains(n)) names.add(n);
    }
    if (names.isEmpty) return template;
    final last = await Native.getPromptVars();
    final ctrls = {for (final n in names) n: TextEditingController(text: n == _odometroVar ? '' : last[n] ?? '')};
    if (!mounted) return null;
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        backgroundColor: Neon.surface,
        title: const Text('Preencha os valores', style: TextStyle(fontSize: 16)),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              for (var i = 0; i < names.length; i++)
                Padding(
                  padding: const EdgeInsets.only(bottom: 10),
                  child: TextField(
                    controller: ctrls[names[i]],
                    autofocus: i == 0,
                    keyboardType: TextInputType.text,
                    textInputAction: i == names.length - 1 ? TextInputAction.done : TextInputAction.next,
                    onSubmitted: (_) {
                      if (i == names.length - 1) Navigator.pop(ctx, true);
                    },
                    decoration: InputDecoration(
                      labelText: names[i] == _odometroVar ? 'Odômetro parcial atual (km)' : names[i],
                      isDense: true,
                      border: const OutlineInputBorder(),
                    ),
                  ),
                ),
            ],
          ),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancelar')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Enviar')),
        ],
      ),
    );
    if (ok != true) return null;
    final values = {for (final n in names) n: ctrls[n]!.text.trim()};
    await Native.savePromptVars({...last, ...values}..remove(_odometroVar));
    return template.replaceAllMapped(_varRe, (m) {
      final v = values[m.group(1)!.trim()];
      return (v == null || v.isEmpty) ? m.group(0)! : v;
    });
  }

  Future<void> _handleSend([String? presetText, bool saved = false]) async {
    final query = presetText ?? _inputController.text.trim();
    final hasAttachment = _attachedFilePath != null;
    if (query.isEmpty && !hasAttachment) return;

    // Campos variáveis: o favorito guarda o MODELO ({litro}); a mensagem enviada leva os valores
    final template = saved && _isTodayEarningsPrompt(query) && !query.contains('{')
        ? '$query, odômetro parcial {$_odometroVar} km'
        : query;
    final filled = query.isEmpty ? query : await _fillTemplate(template);
    if (filled == null) return;

    final promptText = filled.isNotEmpty ? filled : (hasAttachment ? 'Analise esta corrida anexada' : '');

    final currentAttachPath = _attachedFilePath;
    final currentAttachAnalysis = _attachedAnalysis;

    if (presetText == null) {
      _inputController.clear();
      setState(() {
        _attachedFilePath = null;
        _attachedAnalysis = null;
      });
    }

    setState(() {
      _messages.add(
        _ChatMessage(
          isUser: true,
          text: promptText,
          time: DateTime.now(),
          savedPrompt: query.isNotEmpty ? query : null,
          attachmentPath: currentAttachPath,
        ),
      );
      _loading = true;
    });

    _scrollToBottom();

    // "odômetro 120": anota a leitura do odômetro parcial do turno; se era só isso, responde aqui mesmo
    if (currentAttachPath == null) {
      final odoReply = await _registerOdometer(promptText);
      if (odoReply != null) {
        if (mounted) {
          setState(() {
            _messages.add(_ChatMessage(isUser: false, text: odoReply, time: DateTime.now()));
            _loading = false;
          });
          _scrollToBottom();
        }
        return;
      }
    }

    // Processa a inteligência: se Gemini configurado usa o modelo generativo com visão multimodal; senão fallback local:
    if (GeminiAssistantService.instance.isConfigured) {
      try {
        // Conversa anterior (sem a pergunta atual): a IA entende "salva isso", "agora em barras", etc.
        final convo = _messages
            .take(_messages.length - 1)
            .map((m) => MapEntry(m.isUser ? 'Motorista' : 'Assistente', m.text))
            .toList();
        final answer = await GeminiAssistantService.instance.ask(
          prompt: promptText,
          history: _history,
          settings: _settings,
          imagePath: currentAttachPath,
          attachmentAnalysis: currentAttachAnalysis,
          conversation: convo,
        );
        final done = await _runActions(answer);
        if (DayReport.isEarningsQuestion(promptText)) {
          // Gráficos sempre com os números do histórico (a IA às vezes não manda o bloco ou erra os valores)
          final r = DayReport.forQuestion(_history, promptText);
          final mine = _earningsCharts(r);
          final bar = mine.where((c) => c.kind == ChartKind.bar);
          if (!done.charts.any((c) => c.kind == ChartKind.bar)) done.charts.insertAll(0, bar);
          if (!done.charts.any((c) => c.kind == ChartKind.line))
            done.charts.addAll(mine.where((c) => c.kind == ChartKind.line));
        }
        final fb = GeminiAssistantService.instance.fallbackNote;
        if (fb != null) done.notes.insert(0, 'ℹ️ $fb');
        if (mounted) {
          setState(() {
            _messages.add(_ChatMessage(
                isUser: false, text: done.text, time: DateTime.now(), charts: done.charts, notes: done.notes));
            _loading = false;
          });
          _scrollToBottom();
        }
        return;
      } catch (e) {
        // Se falhar chamada de rede à API, alerta o motorista e exibe o fallback
        debugPrint('Falha Gemini API: $e');
        Native.diagLog('ASSISTENTE', 'erro da IA (${GeminiAssistantService.instance.activeLabel}): $e');
        if (mounted) {
          ScaffoldMessenger.of(context).showSnackBar(
            SnackBar(
              content: Text('⚠️ Erro ao consultar Gemini API: $e. Usando assistente local.'),
              backgroundColor: const Color(0xFFEF4444),
              duration: const Duration(seconds: 4),
            ),
          );
        }
      }
    }

    // Fallback Local (sem IA): avisa o motivo e ainda executa os dois pedidos que não dependem de IA —
    // salvar o resumo do dia e o gráfico de R$/h (com as escalas pedidas)
    final reason = GeminiAssistantService.instance.notConfiguredReason ?? 'a IA não respondeu';
    Native.diagLog('ASSISTENTE', 'resposta pelo assistente local ($reason): "$promptText"');
    final local = await _localActions(promptText);
    final answer =
        '⚠️ Assistente local — $reason (Assistente → engrenagem).\n\n${local.text ?? _generateIntelligentAnswer(
              promptText,
              attachmentAnalysis: currentAttachAnalysis,
            )}';
    if (mounted) {
      setState(() {
        _messages.add(
            _ChatMessage(isUser: false, text: answer, time: DateTime.now(), charts: local.charts, notes: local.notes));
        _loading = false;
      });
      _scrollToBottom();
    }
  }

  /// Executa as ações que a IA pediu na resposta e as tira do texto exibido:
  /// ```grafico {json}``` → desenha; ```salvar {"arquivo","conteudo"}``` → grava em Downloads/Amigão.
  Future<({String text, List<ChartSpec> charts, List<String> notes})> _runActions(String answer) async {
    // Resposta crua no diário: se a IA não seguir o formato, dá para ver o que ela mandou
    Native.diagLog('ASSISTENTE', answer.length > 1500 ? '${answer.substring(0, 1500)}…' : answer);
    final charts = <ChartSpec>[];
    final notes = <String>[];
    var text = answer;

    Future<bool> handle(String body) async {
      final b = body.trim();
      final looksChart = RegExp(r'"(series|pontos)"').hasMatch(b);
      final looksSave = RegExp(r'"(conteudo|conteúdo|arquivo)"').hasMatch(b);
      if (looksSave && !looksChart) {
        String? name;
        String? content;
        try {
          final j = jsonDecode(b) as Map<String, dynamic>;
          name = j['arquivo']?.toString();
          content = (j['conteudo'] ?? j['conteúdo'])?.toString();
        } catch (_) {
          // JSON com quebras de linha cruas dentro da string: extrai na mão
          name = RegExp(r'"arquivo"\s*:\s*"([^"]+)"').firstMatch(b)?.group(1);
          final c = RegExp(r'"conte[uú]do"\s*:\s*"([\s\S]*)"\s*\}\s*$').firstMatch(b)?.group(1);
          content = c?.replaceAll(r'\n', '\n').replaceAll(r'\"', '"');
        }
        if (content == null || content.trim().isEmpty) {
          notes.add('⚠️ A IA pediu para salvar, mas não mandou o conteúdo.');
          return true;
        }
        final fileName =
            (name == null || name.trim().isEmpty) ? 'amigao-${DateTime.now().millisecondsSinceEpoch}.txt' : name.trim();
        final path = await Native.saveTextFile(fileName, content);
        notes.add(path != null ? '📄 Salvo em $path' : '⚠️ Não foi possível salvar "$fileName".');
        return true;
      }
      if (looksChart) {
        final spec = ChartSpec.fromJson(b);
        if (spec != null) {
          charts.add(spec);
        } else {
          notes.add('⚠️ A IA mandou um gráfico que não pôde ser desenhado.');
        }
        return true;
      }
      return false;
    }

    // 1) Blocos cercados por ``` (qualquer rótulo: grafico, salvar, json, nenhum)
    final fence = RegExp(r'```[ \t]*([\wçãáéíóú-]*)[ \t]*\n?([\s\S]*?)```', caseSensitive: false);
    for (final m in fence.allMatches(answer).toList()) {
      if (await handle(m.group(2)!)) text = text.replaceFirst(m.group(0)!, '');
    }
    // 2) JSON solto no texto (sem cercas)
    if (charts.isEmpty && notes.isEmpty) {
      final start = text.indexOf('{');
      final end = text.lastIndexOf('}');
      if (start >= 0 && end > start) {
        final raw = text.substring(start, end + 1);
        if (await handle(raw)) text = text.replaceFirst(raw, '');
      }
    }
    text = text.replaceAll(RegExp(r'\n{3,}'), '\n\n').trim();
    return (text: text, charts: charts, notes: notes);
  }

  /// Gráficos do "quanto fiz hoje": barras por plataforma e, se houver corridas, o R$/h da jornada (pausas sombreadas).
  List<ChartSpec> _earningsCharts(DayReport r) => [
        if (r.completed.isNotEmpty || r.extrasTotal > 0) r.platformChart(),
        if (r.perHourSeries.isNotEmpty) r.perHourChart(),
      ];

  /// Sem IA: salvar o resumo do dia e/ou o gráfico de R$/h, lendo as escalas pedidas ("de 30 em 30 min", "R$ 5").
  Future<({String? text, List<ChartSpec> charts, List<String> notes})> _localActions(String q) async {
    final l = q.toLowerCase();
    // Relatório do período ("de ontem às 18h até agora") ou do dia citado ("ontem", "22/11", "dia 20"…); sem data, hoje
    final report = DayReport.forQuestion(_history, q);
    final charts = <ChartSpec>[];
    final notes = <String>[];
    String? text;
    // "Quanto fiz hoje": resultado por plataforma + gráficos (barras por plataforma e R$/h com as pausas)
    if (DayReport.isEarningsQuestion(q)) {
      text = report.platformSummary();
      charts.addAll(_earningsCharts(report));
    }
    if (charts.isEmpty && (l.contains('gráfico') || l.contains('grafico'))) {
      final minStep = int.tryParse(RegExp(r'(\d{1,3})\s*(?:em\s*\d{1,3}\s*)?min').firstMatch(l)?.group(1) ?? '') ?? 30;
      final ySt =
          double.tryParse((RegExp(r'r\$\s*(\d+(?:[.,]\d+)?)').firstMatch(l)?.group(1) ?? '').replaceAll(',', '.')) ?? 5;
      if (report.perHourSeries.isEmpty) {
        notes.add('Sem corridas concluídas no dia para o gráfico.');
      } else {
        charts.add(report.perHourChart(stepMin: minStep, stepY: ySt));
      }
      final ps = report.pauses;
      text = 'Gráfico de R\$/h da jornada (x de $minStep em $minStep min, y de R\$ ${ySt.toStringAsFixed(0)}).'
          '${ps.isEmpty ? '' : '\nPausas (sombreadas): ${ps.map((p) => '${DayReport.hhmm(p.start)}–${DayReport.hhmm(p.end)} (${p.label})').join(', ')}. '
              'O R\$/h conta só o tempo trabalhado.'}';
    }
    if (l.contains('salv') || l.contains('export') || l.contains('arquivo') || l.contains('download')) {
      final d = report.day;
      final name = 'resumo-${d.year}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}.txt';
      final path = await Native.saveTextFile(name, report.toPlainText());
      notes.add(path != null ? '📄 Salvo em $path' : '⚠️ Não foi possível salvar o resumo.');
      text ??= report.toPlainText();
    }
    return (text: text, charts: charts, notes: notes);
  }

  /// Texto com **negrito** (markdown simples das respostas da IA).
  Widget _richText(String text, Color color) {
    final spans = <TextSpan>[];
    final re = RegExp(r'\*\*(.+?)\*\*');
    var last = 0;
    for (final m in re.allMatches(text)) {
      if (m.start > last) spans.add(TextSpan(text: text.substring(last, m.start)));
      spans.add(TextSpan(text: m.group(1), style: TextStyle(fontWeight: FontWeight.w800, color: Neon.white)));
      last = m.end;
    }
    if (last < text.length) spans.add(TextSpan(text: text.substring(last)));
    return SelectableText.rich(TextSpan(style: TextStyle(color: color, fontSize: 13, height: 1.4), children: spans));
  }

  void _scrollToBottom() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scrollController.hasClients) {
        _scrollController.animateTo(
          _scrollController.position.maxScrollExtent,
          duration: const Duration(milliseconds: 250),
          curve: Curves.easeOut,
        );
      }
    });
  }

  String _generateIntelligentAnswer(String query, {Map<String, dynamic>? attachmentAnalysis}) {
    // 0. Se o usuário enviou um anexo de corrida ou print:
    if (attachmentAnalysis != null) {
      if (attachmentAnalysis['hasOffer'] == true) {
        final src = attachmentAnalysis['source'] ?? 'App';
        final price = (attachmentAnalysis['price'] as num?)?.toDouble() ?? 0.0;
        final totalKm = (attachmentAnalysis['totalKm'] as num?)?.toDouble() ?? 0.0;
        final totalMin = (attachmentAnalysis['totalMin'] as num?)?.toInt() ?? 0;
        final perKm = (attachmentAnalysis['perKm'] as num?)?.toDouble() ?? 0.0;
        final perHour = (attachmentAnalysis['perHour'] as num?)?.toDouble() ?? 0.0;
        final score = (attachmentAnalysis['score'] as num?)?.toInt() ?? 0;
        final verdict = attachmentAnalysis['verdict'] ?? 'MAYBE';

        final verdictBadge = verdict == 'ACCEPT'
            ? '🟢 **RECOMENDAÇÃO: ACEITAR (EXCELENTE)**'
            : (verdict == 'REJECT'
                ? '🔴 **RECOMENDAÇÃO: RECUSAR (DESVANTAJOSA)**'
                : '🟡 **RECOMENDAÇÃO: REGULAR (AVALIAR)**');

        final buffer = StringBuffer();
        buffer.writeln('📷 **Análise do Print Anexado:**\n');
        buffer.writeln(verdictBadge);
        buffer.writeln('• **Plataforma:** $src');
        buffer.writeln('• **Valor da Corrida:** R\$ ${price.toStringAsFixed(2)}');
        buffer.writeln('• **Distância Total:** ${totalKm.toStringAsFixed(1)} km');
        buffer.writeln('• **Tempo Estimado:** ${totalMin ~/ 60}h ${totalMin % 60}min ($totalMin min)');
        buffer.writeln('• **Ganho por Km:** R\$ ${perKm.toStringAsFixed(2)}/km');
        buffer.writeln('• **Ganho por Hora:** R\$ ${perHour.toStringAsFixed(2)}/h');
        buffer.writeln('• **Pontuação Amigão:** $score/100\n');

        if (verdict == 'ACCEPT') {
          buffer.writeln(
              '🔥 **Conclusão:** Vale muito a pena! Esta corrida atinge ou supera seus parâmetros mínimos configurados.');
        } else if (verdict == 'REJECT') {
          buffer.writeln(
              '⚠️ **Conclusão:** Não compensa! O ganho por hora ou por km ficou abaixo da sua régua de corte.');
        } else {
          buffer.writeln(
              '💡 **Conclusão:** Rentabilidade intermediária. Considere se o local de destino é seguro e favorável.');
        }

        return buffer.toString();
      } else {
        final ocrText = (attachmentAnalysis['ocrText'] as String? ?? '').trim();
        if (ocrText.isNotEmpty) {
          return '📷 **Texto Extraído do Print Anexado:**\n\n'
              '"$ocrText"\n\n'
              '💡 Não detectei uma oferta padronizada de corrida neste print, mas todo o texto acima foi lido com sucesso!';
        }
      }
    }

    final now = DateTime.now();
    final startOfDayMs = DateTime(now.year, now.month, now.day).millisecondsSinceEpoch;

    final todayOffers = _history.where((o) => o.time >= startOfDayMs).toList();
    // Ganhos: SÓ corridas concluídas (aceitas, finalizadas, sem cancelamento). Ofertas lidas nunca entram.
    final acceptedOffers = todayOffers.where((o) => o.isCompleted).toList();

    final usingAccepted = acceptedOffers.isNotEmpty;
    final targetList = acceptedOffers;

    final count = targetList.length;
    final totalFaturado = targetList.fold<double>(0.0, (acc, o) => acc + o.price);
    final totalMin = targetList.fold<int>(0, (acc, o) => acc + o.totalMin);
    final totalKm = targetList.fold<double>(0.0, (acc, o) => acc + o.totalKm);

    // Recompensas e taxas de deslocamento também são ganho do dia (como no relatório)
    final bonusHoje = todayOffers.where((o) => o.isBonus).fold<double>(0.0, (a, o) => a + o.price);
    final taxasHoje = todayOffers.where((o) => o.isCanceled && !o.isBonus).fold<double>(0.0, (a, o) => a + o.cancelFee);
    final totalGeral = totalFaturado + bonusHoje + taxasHoje;

    final valorHora = totalMin > 0 ? (totalFaturado / (totalMin / 60.0)) : 0.0;
    final valorKm = totalKm > 0 ? (totalFaturado / totalKm) : 0.0;

    // Métricas por plataforma
    final platforms = <String, List<OfferRecord>>{};
    for (final o in targetList) {
      final key = o.source.toLowerCase().trim();
      platforms.putIfAbsent(key, () => []).add(o);
    }

    final qLower = query.toLowerCase();

    // 1. Pergunta sobre VALOR HORA
    if (qLower.contains('valor hora') || qLower.contains('hora') || qLower.contains('\$/h')) {
      if (count == 0) {
        return '🔍 **Valor Hora de Hoje:**\n\n'
            'Ainda não há corridas registradas hoje no histórico. Assim que você receber ou aceitar ofertas, seu valor hora será calculado em tempo real!';
      }

      final statusStr = usingAccepted
          ? 'calculado com base nas suas **$count corridas CONCLUÍDAS** de hoje'
          : 'sem base ainda: **nenhuma corrida concluída** (aceita e finalizada) hoje — ofertas só lidas não contam';

      return '⏱️ **Seu Valor Hora Atual de Hoje:**\n\n'
          '💰 **R\$ ${valorHora.toStringAsFixed(2)} / hora**\n\n'
          '📊 **Detalhamento:**\n'
          '• **Faturamento total:** R\$ ${totalFaturado.toStringAsFixed(2)}\n'
          '• **Tempo total em corrida:** ${totalMin ~/ 60}h ${totalMin % 60}min ($totalMin min)\n'
          '• **Média por quilômetro:** R\$ ${valorKm.toStringAsFixed(2)}/km ($totalKm km rodados)\n'
          '• *Dados $statusStr.*';
    }

    // 2. Pergunta sobre META (ex: R$ 400 ou valor customizado na pergunta)
    if (qLower.contains('meta') || qLower.contains('atingir') || qLower.contains('quando')) {
      // Tenta achar valor numérico de meta na pergunta (ex: 400, 300, 500)
      double meta = 400.0;
      final match = RegExp(r'(\d+(?:[.,]\d+)?)').firstMatch(qLower);
      if (match != null) {
        final parsed = double.tryParse(match.group(1)!.replaceAll(',', '.'));
        if (parsed != null && parsed >= 50.0) {
          meta = parsed;
        }
      }

      if (totalFaturado >= meta) {
        return '🎉 **PARABÉNS! META ATINGIDA!**\n\n'
            'Você já superou sua meta de **R\$ ${meta.toStringAsFixed(2)}** hoje!\n\n'
            '• **Total faturado:** R\$ ${totalFaturado.toStringAsFixed(2)}\n'
            '• **Excedente:** + R\$ ${(totalFaturado - meta).toStringAsFixed(2)}\n'
            '• **Média atual:** R\$ ${valorHora.toStringAsFixed(2)}/h';
      }

      final falta = meta - totalFaturado;

      if (valorHora <= 0.0) {
        return '🎯 **Previsão de Meta de R\$ ${meta.toStringAsFixed(2)}:**\n\n'
            '• **Faturado hoje:** R\$ ${totalFaturado.toStringAsFixed(2)}\n'
            '• **Restante para meta:** R\$ ${falta.toStringAsFixed(2)}\n\n'
            'Ainda precisamos registrar corridas ativas para calcular sua velocidade de ganho por hora (R\$/h) e estimar o horário exato de término.';
      }

      final horasRestantes = falta / valorHora;
      final minRestantes = (horasRestantes * 60).round();
      final previsaoHorario = now.add(Duration(minutes: minRestantes));
      final horaStr =
          '${previsaoHorario.hour.toString().padLeft(2, '0')}:${previsaoHorario.minute.toString().padLeft(2, '0')}';

      final pct = (totalFaturado / meta * 100).clamp(0.0, 100.0);

      return '🎯 **Previsão para Meta de R\$ ${meta.toStringAsFixed(2)}:**\n\n'
          '🕒 **Previsão estimada de conclusão:** por volta das **$horaStr**\n\n'
          '📈 **Progresso:** ${pct.toStringAsFixed(1)}%\n'
          '• **Já faturado:** R\$ ${totalFaturado.toStringAsFixed(2)}\n'
          '• **Faltam:** R\$ ${falta.toStringAsFixed(2)}\n'
          '• **Tempo de volante restante estimado:** ${minRestantes ~/ 60}h ${minRestantes % 60}min\n'
          '• **Ritmo atual:** R\$ ${valorHora.toStringAsFixed(2)}/h ($count corridas contabilizadas)';
    }

    // 3. Pergunta sobre FATURAMENTO TOTAL / QUANTO FIZ HOJE / GANHOS
    final isEarningsQuery = qLower.contains('quanto fiz') ||
        qLower.contains('quanto ganhei') ||
        qLower.contains('quanto lucrei') ||
        qLower.contains('quanto faturei') ||
        qLower.contains('meu faturamento') ||
        qLower.contains('faturado') ||
        qLower.contains('ganho') ||
        qLower.contains('todas as plataformas') ||
        qLower.contains('total') ||
        (qLower.contains('quanto') && (qLower.contains('valor') || qLower.contains('hoje')));

    if (isEarningsQuery) {
      if (count == 0) {
        return '💰 **Faturamento Hoje:**\n\n'
            'Nenhuma corrida registrada hoje até o momento.';
      }

      final buffer = StringBuffer();
      buffer.writeln('💰 **Total Faturado Hoje:**\n');
      buffer.writeln('💵 **TOTAL GERAL: R\$ ${totalGeral.toStringAsFixed(2)}**');
      if (bonusHoje > 0 || taxasHoje > 0) {
        buffer.writeln('• Corridas: R\$ ${totalFaturado.toStringAsFixed(2)}'
            '${bonusHoje > 0 ? ' · Recompensas: R\$ ${bonusHoje.toStringAsFixed(2)}' : ''}'
            '${taxasHoje > 0 ? ' · Taxas de deslocamento: R\$ ${taxasHoje.toStringAsFixed(2)}' : ''}');
      }
      final statusDesc = usingAccepted
          ? '$count corrida(s) ACEITA(S)'
          : 'nenhuma corrida concluída (aceita e finalizada) hoje — ofertas só lidas não contam como ganho';
      buffer
          .writeln('• Base: $statusDesc · ${totalKm.toStringAsFixed(1)} km · ${totalMin ~/ 60}h ${totalMin % 60}min\n');
      final odoKm = _odometerFrom(query);
      if (odoKm != null && odoKm > 0) {
        final vazioKm = odoKm - totalKm;
        buffer.writeln(
            '🛣️ **Odômetro parcial:** ${odoKm.toStringAsFixed(1)} km · sem corrida ${vazioKm.toStringAsFixed(1)} km (${(vazioKm / odoKm * 100).toStringAsFixed(0)}%)');
        final cost = VehicleCostConfig.fromJson(_settings.costConfigJson);
        if (cost.perKm > 0) {
          final custo = odoKm * cost.perKm;
          buffer.writeln(
              '💸 **Custo operacional:** R\$ ${custo.toStringAsFixed(2)} (${odoKm.toStringAsFixed(1)} km × R\$ ${cost.perKm.toStringAsFixed(3)}/km)');
          buffer.writeln('✅ **Lucro líquido hoje:** R\$ ${(totalGeral - custo).toStringAsFixed(2)}');
        } else {
          buffer.writeln('_Configure os custos do veículo para ver o lucro líquido._');
        }
        buffer.writeln();
      }

      if (usingAccepted) {
        buffer.writeln('📋 **Extrato das Corridas Aceitas:**');
        final sortedList = List<OfferRecord>.from(acceptedOffers)..sort((a, b) => b.time.compareTo(a.time));

        final overlaps = <String>[];
        for (int i = 0; i < sortedList.length - 1; i++) {
          final diffMs = (sortedList[i].time - sortedList[i + 1].time).abs();
          if (diffMs < 3 * 60 * 1000) {
            final dt1 = DateTime.fromMillisecondsSinceEpoch(sortedList[i].time);
            final timeStr = '${dt1.hour.toString().padLeft(2, '0')}:${dt1.minute.toString().padLeft(2, '0')}';
            overlaps.add(timeStr);
          }
        }

        for (final o in sortedList) {
          final dt = DateTime.fromMillisecondsSinceEpoch(o.time);
          final timeStr = '${dt.hour.toString().padLeft(2, '0')}:${dt.minute.toString().padLeft(2, '0')}';
          final platNome = o.source.toLowerCase().trim() == 'uber'
              ? 'Uber'
              : (o.source.toLowerCase().trim() == '99' ? '99' : 'inDrive');
          buffer.writeln(
              '• $timeStr · **$platNome** · R\$ ${o.price.toStringAsFixed(2)} (${o.totalKm.toStringAsFixed(1)} km · ${o.totalMin} min)');
        }

        if (overlaps.isNotEmpty) {
          buffer.writeln('\n⚠️ **Atenção a sobreposição de horários:**');
          buffer.writeln(
              'Identifiquei corridas aceitas com intervalo menor que 3 min (em torno de ${overlaps.toSet().join(', ')}).');
          buffer.writeln(
              'Se foram testes, basta desmarcá-las com toque longo na aba **Histórico** para que o total reflita exatamente o painel da Uber/99!');
        }
      }

      buffer.writeln('\n📱 **Detalhamento por Plataforma:**');
      platforms.forEach((plat, list) {
        final platFat = list.fold<double>(0.0, (acc, o) => acc + o.price);
        final platKm = list.fold<double>(0.0, (acc, o) => acc + o.totalKm);
        final platMin = list.fold<int>(0, (acc, o) => acc + o.totalMin);
        final platHora = platMin > 0 ? (platFat / (platMin / 60.0)) : 0.0;
        final platNome = plat == 'uber' ? 'Uber' : (plat == '99' ? '99' : 'inDrive');
        buffer.writeln(
            '• **$platNome:** R\$ ${platFat.toStringAsFixed(2)} (${list.length} corridas · R\$ ${platHora.toStringAsFixed(0)}/h · R\$ ${(platFat / max(0.1, platKm)).toStringAsFixed(2)}/km)');
      });

      if (!usingAccepted) {
        buffer.writeln(
            '\n*(Valores baseados em todas as ofertas lidas hoje. Marque as corridas aceitas no Histórico para filtro 100% exato!)*');
      }

      return buffer.toString();
    }

    // 4. Pergunta sobre CORRIDAS ACEITAS/CONCLUÍDAS e PLATAFORMA MAIS RENTÁVEL
    if (qLower.contains('aceit') ||
        qLower.contains('conclu') ||
        qLower.contains('realiz') ||
        qLower.contains('finaliz') ||
        qLower.contains('quantas corridas') ||
        qLower.contains('rentável') ||
        qLower.contains('melhor aplicativo') ||
        qLower.contains('plataforma')) {
      final buffer = StringBuffer();
      buffer.writeln('🚗 **Corridas & Plataformas de Hoje:**\n');
      buffer.writeln('• **Total de ofertas registradas hoje:** ${todayOffers.length}');
      buffer.writeln('• **Corridas CONCLUÍDAS (aceitas e finalizadas):** ${acceptedOffers.length}');

      if (platforms.isNotEmpty) {
        String bestPlat = '';
        double bestRate = -1.0;

        buffer.writeln('\n📊 **Comparativo de Rentabilidade:**');
        platforms.forEach((plat, list) {
          final pFat = list.fold<double>(0.0, (acc, o) => acc + o.price);
          final pMin = list.fold<int>(0, (acc, o) => acc + o.totalMin);
          final pRate = pMin > 0 ? (pFat / (pMin / 60.0)) : 0.0;
          final platNome = plat == 'uber' ? 'Uber' : (plat == '99' ? '99' : 'inDrive');
          buffer.writeln('• **$platNome:** ${list.length} corrida(s) · Média R\$ ${pRate.toStringAsFixed(2)}/h');
          if (pRate > bestRate) {
            bestRate = pRate;
            bestPlat = platNome;
          }
        });

        if (bestPlat.isNotEmpty) {
          buffer.writeln('\n⭐ **Plataforma mais rentável hoje:** **$bestPlat** (R\$ ${bestRate.toStringAsFixed(2)}/h)');
        }
      }

      return buffer.toString();
    }

    // 5. RESUMO COMPLETO / DIÁRIO
    if (qLower.contains('resumo') ||
        qLower.contains('dia') ||
        qLower.contains('desempenho') ||
        qLower.contains('relat')) {
      final buffer = StringBuffer();
      buffer.writeln('📋 **Relatório de Desempenho do Turno:**\n');
      buffer.writeln('• **Ofertas Lidas Hoje:** ${todayOffers.length}');
      buffer.writeln('• **Corridas Concluídas:** ${acceptedOffers.length}');
      buffer.writeln('• **Faturamento Contabilizado:** R\$ ${totalFaturado.toStringAsFixed(2)}');
      buffer.writeln('• **Tempo Total:** ${totalMin ~/ 60}h ${totalMin % 60}min');
      buffer.writeln('• **Quilometragem Total:** ${totalKm.toStringAsFixed(1)} km');
      buffer.writeln('• **Ganho Médio por Hora:** R\$ ${valorHora.toStringAsFixed(2)}/h');
      buffer.writeln('• **Ganho Médio por Km:** R\$ ${valorKm.toStringAsFixed(2)}/km\n');

      if (valorHora >= 50.0) {
        buffer.writeln('🔥 **Avaliação do Turno:** Excelente! Ritmo de ganho acima da média.');
      } else if (valorHora >= 38.0) {
        buffer.writeln('✅ **Avaliação do Turno:** Bom! Média dentro da faixa de rentabilidade.');
      } else {
        buffer.writeln(
            '⚠️ **Avaliação do Turno:** Regular. Considere selecionar corridas com maior valor por hora ou quilômetro.');
      }

      return buffer.toString();
    }

    // Resposta padrão inteligente contextualizada
    final statusLabel =
        usingAccepted ? 'corrida(s) CONCLUÍDAS' : 'corrida(s) concluídas (nenhuma ainda — ofertas só lidas não contam)';
    return '🤖 **Análise Inteligente Amigão:**\n\n'
        'Com base no seu histórico de hoje, você tem **$count $statusLabel** somando **R\$ ${totalFaturado.toStringAsFixed(2)}** rodados em **${totalKm.toStringAsFixed(1)} km**.\n\n'
        '• Seu valor/hora atual está em **R\$ ${valorHora.toStringAsFixed(2)}/h**.\n'
        '• Seu valor/km atual está em **R\$ ${valorKm.toStringAsFixed(2)}/km**.\n\n'
        'Dica: Experimente perguntar *"quanto fiz hoje e extrato"* para ver cada corrida detalhada!';
  }

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        // Cabeçalho: título, menu ⋯ (motor de IA, atualizar, limpar) e os segmentos Chat | Relatório
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 16, 8, 8),
          child: Row(
            children: [
              Expanded(
                child: LargeTitle(
                  'Assistente',
                  subtitle: GeminiAssistantService.instance.isConfigured
                      ? 'IA: ${GeminiAssistantService.instance.activeLabel}'
                      : 'Cálculo local (sem chave de IA)',
                ),
              ),
              IconButton(
                tooltip: 'Mais opções',
                constraints: const BoxConstraints(minWidth: 44, minHeight: 44),
                icon: Icon(Icons.more_horiz_rounded, color: Neon.textDim),
                onPressed: _showMenu,
              ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
          child: SizedBox(
            width: double.infinity,
            child: SegmentedButton<int>(
              showSelectedIcon: false,
              segments: const [
                ButtonSegment(value: 0, icon: Icon(Icons.chat_bubble_outline_rounded, size: 18), label: Text('Chat')),
                ButtonSegment(value: 1, icon: Icon(Icons.insights_rounded, size: 18), label: Text('Relatório')),
              ],
              selected: {_segment},
              onSelectionChanged: (v) {
                FocusScope.of(context).unfocus();
                setState(() => _segment = v.first);
              },
              style: const ButtonStyle(minimumSize: WidgetStatePropertyAll(Size(0, 44))),
            ),
          ),
        ),
        if (_segment == 1)
          Expanded(
            child: ShiftReportView(
              history: _history,
              loaded: _histLoaded,
              onAsk: (q) {
                setState(() => _segment = 0);
                _handleSend(q);
              },
            ),
          )
        else
          Expanded(
            child: Column(
              children: [
                // Lista de Prompts Salvos / Favoritos (se houver)
                if (_savedPrompts.isNotEmpty) ...[
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
                    alignment: Alignment.centerLeft,
                    child: SingleChildScrollView(
                      scrollDirection: Axis.horizontal,
                      child: Row(
                        children: [
                          Icon(Icons.bookmark_added, size: 14, color: Neon.lime),
                          const SizedBox(width: 6),
                          Text(
                            'Prompts Salvos: ',
                            style: TextStyle(color: Neon.lime, fontSize: 11.5, fontWeight: FontWeight.bold),
                          ),
                          const SizedBox(width: 4),
                          ..._savedPrompts.map((p) => Padding(
                                padding: const EdgeInsets.only(right: 6),
                                child: InputChip(
                                  label: Text(p, style: TextStyle(fontSize: 11, color: Neon.white)),
                                  backgroundColor: Neon.surfaceHi,
                                  side: const BorderSide(color: Color(0xFF15803D)),
                                  onPressed: () => _handleSend(p, true),
                                  deleteIcon: Icon(Icons.close, size: 12, color: Neon.textDim),
                                  onDeleted: () => _deletePrompt(p),
                                ),
                              )),
                        ],
                      ),
                    ),
                  ),
                ],

                // Sugestões Rápidas de Perguntas
                Container(
                  padding: const EdgeInsets.fromLTRB(16, 4, 16, 6),
                  alignment: Alignment.centerLeft,
                  child: SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    child: Row(
                      children: _defaultSuggestions.map((s) {
                        return Padding(
                          padding: const EdgeInsets.only(right: 8),
                          child: ActionChip(
                            avatar: Icon(Icons.lightbulb_outline, size: 14, color: Neon.cyan),
                            label: Text(s, style: TextStyle(fontSize: 11.5, color: Neon.white70)),
                            backgroundColor: Neon.surface,
                            side: BorderSide(color: Neon.white12),
                            onPressed: () => _handleSend(s),
                          ),
                        );
                      }).toList(),
                    ),
                  ),
                ),

                Divider(color: Neon.white10, height: 1),

                // Área de Mensagens / Conversa
                Expanded(
                  child: ListView.builder(
                    controller: _scrollController,
                    padding: const EdgeInsets.fromLTRB(16, 12, 16, 12),
                    itemCount: _messages.length,
                    itemBuilder: (ctx, i) {
                      final msg = _messages[i];
                      return _buildMessageTile(msg);
                    },
                  ),
                ),

                if (_loading) ...[
                  Padding(
                    padding: EdgeInsets.symmetric(vertical: 4),
                    child: Center(
                      child: SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(strokeWidth: 2, color: Neon.purple),
                      ),
                    ),
                  ),
                ],

                // Barra de Anexo Selecionado (se houver)
                if (_attachedFilePath != null)
                  Container(
                    margin: const EdgeInsets.fromLTRB(16, 0, 16, 8),
                    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                    decoration: BoxDecoration(
                      color: Neon.surfaceHi,
                      borderRadius: BorderRadius.circular(12),
                      border: Border.all(color: Neon.purple.withValues(alpha: 0.5)),
                    ),
                    child: Row(
                      children: [
                        ClipRRect(
                          borderRadius: BorderRadius.circular(8),
                          child: Image.file(
                            File(_attachedFilePath!),
                            width: 44,
                            height: 44,
                            fit: BoxFit.cover,
                          ),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'Print Selecionado',
                                style: TextStyle(color: Neon.white, fontWeight: FontWeight.bold, fontSize: 12),
                              ),
                              Text(
                                _attachedAnalysis?['hasOffer'] == true
                                    ? '${_attachedAnalysis!['source']} · R\$ ${(_attachedAnalysis!['price'] as num?)?.toStringAsFixed(2)}'
                                    : 'Pronto para consulta com a IA',
                                style: TextStyle(color: Neon.purple, fontSize: 11),
                              ),
                            ],
                          ),
                        ),
                        IconButton(
                          icon: Icon(Icons.close, color: Neon.textDim, size: 18),
                          tooltip: 'Remover anexo',
                          onPressed: () => setState(() {
                            _attachedFilePath = null;
                            _attachedAnalysis = null;
                          }),
                        ),
                      ],
                    ),
                  ),

                // Barra Inferior de Entrada de Pergunta com Anexo e Microfone
                // Barra de digitação flutuante de vidro (como a do Gemini/iMessage), sem faixa sólida
                Padding(
                  padding: const EdgeInsets.fromLTRB(12, 4, 12, 6),
                  child: FrostedGlass(
                    radius: 26,
                    padding: const EdgeInsets.fromLTRB(4, 4, 6, 4),
                    child: Row(
                      children: [
                        // 1. Botão de Anexo (Clip / Galeria)
                        IconButton(
                          icon: Icon(Icons.attach_file_rounded, color: Neon.purple, size: 24),
                          tooltip: 'Anexar print de corrida da galeria',
                          onPressed: _handlePickAttachment,
                        ),
                        const SizedBox(width: 2),

                        // 2. Campo de Texto (Escrita)
                        Expanded(
                          child: TextField(
                            controller: _inputController,
                            style: TextStyle(color: Neon.white, fontSize: 13.5),
                            decoration: InputDecoration(
                              hintText: _attachedFilePath != null
                                  ? 'Digite sua dúvida sobre o print...'
                                  : 'Pergunte ou use o microfone para falar...',
                              hintStyle: TextStyle(color: Neon.textDim, fontSize: 12.5),
                              filled: false,
                              contentPadding: const EdgeInsets.symmetric(horizontal: 6, vertical: 12),
                              border: InputBorder.none,
                              enabledBorder: InputBorder.none,
                              focusedBorder: InputBorder.none,
                            ),
                            onSubmitted: (_) => _handleSend(),
                          ),
                        ),
                        const SizedBox(width: 4),

                        // 3. Botão de Microfone / Gravação de Voz
                        IconButton(
                          icon: Icon(
                            _isListening ? Icons.mic : Icons.mic_none_rounded,
                            color: _isListening ? const Color(0xFFEF4444) : Neon.cyan,
                            size: 24,
                          ),
                          tooltip: 'Falar pergunta (Microfone)',
                          onPressed: _handleVoiceInput,
                        ),
                        const SizedBox(width: 2),

                        // 4. Botão de Enviar
                        Container(
                          decoration: BoxDecoration(color: Neon.cyan, shape: BoxShape.circle),
                          child: IconButton(
                            icon: const Icon(Icons.arrow_upward_rounded, size: 20, color: Colors.white),
                            tooltip: 'Enviar prompt',
                            onPressed: () => _handleSend(),
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),
      ],
    );
  }

  Widget _buildMessageTile(_ChatMessage msg) {
    final isUser = msg.isUser;
    final isSaved = msg.savedPrompt != null && _savedPrompts.contains(msg.savedPrompt);

    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisAlignment: isUser ? MainAxisAlignment.end : MainAxisAlignment.start,
        children: [
          if (!isUser) ...[
            Container(
              padding: const EdgeInsets.all(6),
              decoration: BoxDecoration(
                color: Neon.purple.withValues(alpha: 0.2),
                shape: BoxShape.circle,
                border: Border.all(color: Neon.purple),
              ),
              child: Icon(Icons.auto_awesome, color: Neon.purple, size: 14),
            ),
            const SizedBox(width: 8),
          ],
          Flexible(
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
              // Balões no estilo de mensagens: o seu na cor de destaque, o do Amigão em vidro
              decoration: isUser
                  ? ShapeDecoration(color: Neon.cyan, shape: Radii.shape(Radii.lg))
                  : Glass.card(radius: Radii.lg, depth: 0.6),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  if (msg.attachmentPath != null) ...[
                    ClipRRect(
                      borderRadius: BorderRadius.circular(10),
                      child: Container(
                        constraints: const BoxConstraints(maxHeight: 200, maxWidth: 260),
                        color: Colors.black45,
                        child: Image.file(
                          File(msg.attachmentPath!),
                          fit: BoxFit.cover,
                          errorBuilder: (_, __, ___) => Padding(
                            padding: EdgeInsets.all(8),
                            child: Row(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                Icon(Icons.broken_image, color: Neon.textDim, size: 18),
                                SizedBox(width: 6),
                                Text('Print anexado', style: TextStyle(color: Neon.textDim, fontSize: 11)),
                              ],
                            ),
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(height: 8),
                  ],
                  if (msg.text.isNotEmpty) _richText(msg.text, isUser ? Colors.white : Neon.text),
                  for (final c in msg.charts) ...[
                    const SizedBox(height: 10),
                    ChartView(spec: c),
                  ],
                  for (final n in msg.notes) ...[
                    const SizedBox(height: 8),
                    Text(n, style: TextStyle(color: Neon.lime, fontSize: 12, fontWeight: FontWeight.w700)),
                  ],
                  if (isUser && msg.savedPrompt != null) ...[
                    const SizedBox(height: 6),
                    Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        InkWell(
                          onTap: isSaved ? null : () => _savePrompt(msg.savedPrompt!),
                          child: Padding(
                            padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 2),
                            child: Row(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                Icon(
                                  isSaved ? Icons.bookmark : Icons.bookmark_border,
                                  size: 13,
                                  color: isSaved ? Neon.lime : Neon.textDim,
                                ),
                                const SizedBox(width: 4),
                                Text(
                                  isSaved ? 'Prompt Salvo' : 'Salvar como prompt favorito',
                                  style: TextStyle(
                                    fontSize: 10.5,
                                    color: isSaved ? Neon.lime : Neon.textDim,
                                    fontWeight: FontWeight.bold,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                      ],
                    ),
                  ],
                ],
              ),
            ),
          ),
          if (isUser) ...[
            const SizedBox(width: 8),
            Container(
              padding: const EdgeInsets.all(6),
              decoration: BoxDecoration(
                color: Neon.white.withValues(alpha: 0.1),
                shape: BoxShape.circle,
              ),
              child: Icon(Icons.person, color: Neon.white70, size: 14),
            ),
          ],
        ],
      ),
    );
  }
}
