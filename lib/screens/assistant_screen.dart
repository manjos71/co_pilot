import 'dart:math';
import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';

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
  });

  final bool isUser;
  final String text;
  final DateTime time;
  final String? savedPrompt;
}

class _AssistantScreenState extends State<AssistantScreen> {
  final TextEditingController _inputController = TextEditingController();
  final ScrollController _scrollController = ScrollController();

  List<OfferRecord> _history = const [];
  List<String> _savedPrompts = const [];
  final List<_ChatMessage> _messages = [];
  bool _loading = false;

  final List<String> _defaultSuggestions = [
    'Qual é o meu valor hora de hoje até o momento com base no meu histórico?',
    'Com base no meu histórico de hoje até o momento quando devo atingir a meta de R\$400,00?',
    'Qual o total faturado até o momento em todas as plataformas?',
    'Quantas corridas eu aceitei hoje e qual a plataforma mais rentável?',
    'Resumo completo do meu dia de trabalho com métricas de desempenho',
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
          text:
              '👋 Olá, motorista! Sou o seu **Assistente Inteligente CoPilot**.\n\n'
              'Estou conectado ao seu histórico de corridas e às suas metas em tempo real. '
              'Você pode escolher uma das sugestões abaixo, salvar suas próprias perguntas favoritas ou fazer qualquer consulta livre!',
          time: DateTime.now(),
        ),
      );
    }
  }

  Future<void> _loadData() async {
    try {
      final h = await Native.getHistory();
      final prompts = await Native.getSavedPrompts();
      if (mounted) {
        setState(() {
          _history = h.where((o) => o.price >= 4.0).toList();
          _savedPrompts = prompts;
        });
      }
    } catch (_) {}
  }

  Future<void> _savePrompt(String prompt) async {
    final p = prompt.trim();
    if (p.isEmpty) return;
    final ok = await Native.savePrompt(p);
    if (!mounted) return;
    if (ok) {
      await _loadData();
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text('Prompt salvo com sucesso: "$p"'),
          backgroundColor: const Color(0xFF15803D),
          duration: const Duration(seconds: 2),
        ),
      );
    } else {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Este prompt já está na sua lista de salvos.'),
          backgroundColor: Neon.amber,
          duration: const Duration(seconds: 2),
        ),
      );
    }
  }

  Future<void> _deletePrompt(String prompt) async {
    await Native.deleteSavedPrompt(prompt);
    await _loadData();
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(
        content: Text('Prompt removido dos salvos.'),
        backgroundColor: Neon.surfaceHi,
        duration: const Duration(seconds: 2),
      ),
    );
  }

  void _handleSend([String? presetText]) {
    final query = presetText ?? _inputController.text.trim();
    if (query.isEmpty) return;

    if (presetText == null) {
      _inputController.clear();
    }

    setState(() {
      _messages.add(_ChatMessage(isUser: true, text: query, time: DateTime.now(), savedPrompt: query));
      _loading = true;
    });

    _scrollToBottom();

    // Processa a inteligência de negócios com base no histórico real:
    Future.delayed(const Duration(milliseconds: 300), () {
      final answer = _generateIntelligentAnswer(query);
      if (mounted) {
        setState(() {
          _messages.add(_ChatMessage(isUser: false, text: answer, time: DateTime.now()));
          _loading = false;
        });
        _scrollToBottom();
      }
    });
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

  String _generateIntelligentAnswer(String query) {
    final now = DateTime.now();
    final startOfDayMs = DateTime(now.year, now.month, now.day).millisecondsSinceEpoch;

    final todayOffers = _history.where((o) => o.time >= startOfDayMs).toList();
    final acceptedOffers = todayOffers.where((o) => o.accepted).toList();

    final usingAccepted = acceptedOffers.isNotEmpty;
    final targetList = usingAccepted ? acceptedOffers : todayOffers;

    final count = targetList.length;
    final totalFaturado = targetList.fold<double>(0.0, (acc, o) => acc + o.price);
    final totalMin = targetList.fold<int>(0, (acc, o) => acc + o.totalMin);
    final totalKm = targetList.fold<double>(0.0, (acc, o) => acc + o.totalKm);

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
          ? 'calculado com base nas suas **$count corridas ACEITAS** de hoje'
          : 'estimado com base nas **$count ofertas lidas** de hoje (nenhuma marcada como aceita ainda)';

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
      final horaStr = '${previsaoHorario.hour.toString().padLeft(2, '0')}:${previsaoHorario.minute.toString().padLeft(2, '0')}';

      final pct = (totalFaturado / meta * 100).clamp(0.0, 100.0);

      return '🎯 **Previsão para Meta de R\$ ${meta.toStringAsFixed(2)}:**\n\n'
          '🕒 **Previsão estimada de conclusão:** por volta das **$horaStr**\n\n'
          '📈 **Progresso:** ${pct.toStringAsFixed(1)}%\n'
          '• **Já faturado:** R\$ ${totalFaturado.toStringAsFixed(2)}\n'
          '• **Faltam:** R\$ ${falta.toStringAsFixed(2)}\n'
          '• **Tempo de volante restante estimado:** ${minRestantes ~/ 60}h ${minRestantes % 60}min\n'
          '• **Ritmo atual:** R\$ ${valorHora.toStringAsFixed(2)}/h (${count} corridas contabilizadas)';
    }

    // 3. Pergunta sobre FATURAMENTO TOTAL / TODAS AS PLATAFORMAS
    if (qLower.contains('faturado') || qLower.contains('ganho') || qLower.contains('todas as plataformas') || qLower.contains('total')) {
      if (count == 0) {
        return '💰 **Faturamento Hoje:**\n\n'
            'Nenhuma corrida registrada hoje até o momento.';
      }

      final buffer = StringBuffer();
      buffer.writeln('💰 **Total Faturado Hoje (Todas as Plataformas):**\n');
      buffer.writeln('💵 **TOTAL GERAL: R\$ ${totalFaturado.toStringAsFixed(2)}**');
      buffer.writeln('• Corridas: $count | Distância: ${totalKm.toStringAsFixed(1)} km | Tempo: $totalMin min\n');
      buffer.writeln('📱 **Detalhamento por Plataforma:**');

      platforms.forEach((plat, list) {
        final platFat = list.fold<double>(0.0, (acc, o) => acc + o.price);
        final platKm = list.fold<double>(0.0, (acc, o) => acc + o.totalKm);
        final platMin = list.fold<int>(0, (acc, o) => acc + o.totalMin);
        final platHora = platMin > 0 ? (platFat / (platMin / 60.0)) : 0.0;
        final platNome = plat == 'uber' ? 'Uber' : (plat == '99' ? '99' : 'inDrive');
        buffer.writeln('• **$platNome:** R\$ ${platFat.toStringAsFixed(2)} (${list.length} corridas · R\$ ${platHora.toStringAsFixed(0)}/h · R\$ ${(platFat / max(0.1, platKm)).toStringAsFixed(2)}/km)');
      });

      if (!usingAccepted) {
        buffer.writeln('\n*(Valores baseados em todas as ofertas lidas hoje. Marque as corridas aceitas no Histórico para filtro 100% exato!)*');
      }

      return buffer.toString();
    }

    // 4. Pergunta sobre CORRIDAS ACEITAS e PLATAFORMA MAIS RENTÁVEL
    if (qLower.contains('aceit') || qLower.contains('rentável') || qLower.contains('melhor aplicativo') || qLower.contains('plataforma')) {
      final buffer = StringBuffer();
      buffer.writeln('🚗 **Corridas & Plataformas de Hoje:**\n');
      buffer.writeln('• **Total de ofertas registradas hoje:** ${todayOffers.length}');
      buffer.writeln('• **Corridas marcadas como ACEITAS:** ${acceptedOffers.length}');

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
    if (qLower.contains('resumo') || qLower.contains('dia') || qLower.contains('desempenho') || qLower.contains('relat')) {
      final buffer = StringBuffer();
      buffer.writeln('📋 **Relatório de Desempenho do Turno:**\n');
      buffer.writeln('• **Ofertas Lidas Hoje:** ${todayOffers.length}');
      buffer.writeln('• **Corridas Aceitas:** ${acceptedOffers.length}');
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
        buffer.writeln('⚠️ **Avaliação do Turno:** Regular. Considere selecionar corridas com maior valor por hora ou quilômetro.');
      }

      return buffer.toString();
    }

    // Resposta padrão inteligente contextualizada
    return '🤖 **Análise Inteligente CoPilot:**\n\n'
        'Com base no seu histórico de hoje, você tem **$count corrida(s)** registradas somando **R\$ ${totalFaturado.toStringAsFixed(2)}** rodados em **${totalKm.toStringAsFixed(1)} km**.\n\n'
        '• Seu valor/hora atual está em **R\$ ${valorHora.toStringAsFixed(2)}/h**.\n'
        '• Seu valor/km atual está em **R\$ ${valorKm.toStringAsFixed(2)}/km**.\n\n'
        'Dica: Experimente tocar em uma das sugestões rápidas acima para ver projeções de metas ou comparativos por plataforma!';
  }

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        // Cabeçalho da Tab Assistente
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
          child: Row(
            children: [
              Container(
                padding: const EdgeInsets.all(8),
                decoration: BoxDecoration(
                  color: const Color(0xFFA855F7).withValues(alpha: 0.15),
                  shape: BoxShape.circle,
                  border: Border.all(color: const Color(0xFFA855F7)),
                ),
                child: const Icon(Icons.auto_awesome, color: Color(0xFFA855F7), size: 20),
              ),
              const SizedBox(width: 12),
              const Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'ASSISTENTE IA',
                      style: TextStyle(
                        color: Color(0xFFA855F7),
                        fontSize: 18,
                        fontWeight: FontWeight.w900,
                        letterSpacing: 3,
                      ),
                    ),
                    Text(
                      'Inteligência financeira e análise do seu turno',
                      style: TextStyle(color: Neon.textDim, fontSize: 11.5),
                    ),
                  ],
                ),
              ),
              IconButton(
                icon: const Icon(Icons.refresh, color: Neon.textDim, size: 22),
                tooltip: 'Atualizar dados do histórico',
                onPressed: _loadData,
              ),
            ],
          ),
        ),

        // Lista de Prompts Salvos / Favoritos (se houver)
        if (_savedPrompts.isNotEmpty) ...[
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
            alignment: Alignment.centerLeft,
            child: SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: Row(
                children: [
                  const Icon(Icons.bookmark_added, size: 14, color: Neon.lime),
                  const SizedBox(width: 6),
                  const Text(
                    'Prompts Salvos: ',
                    style: TextStyle(color: Neon.lime, fontSize: 11.5, fontWeight: FontWeight.bold),
                  ),
                  const SizedBox(width: 4),
                  ..._savedPrompts.map((p) => Padding(
                        padding: const EdgeInsets.only(right: 6),
                        child: InputChip(
                          label: Text(p, style: const TextStyle(fontSize: 11, color: Colors.white)),
                          backgroundColor: Neon.surfaceHi,
                          side: const BorderSide(color: Color(0xFF15803D)),
                          onPressed: () => _handleSend(p),
                          deleteIcon: const Icon(Icons.close, size: 12, color: Neon.textDim),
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
                    avatar: const Icon(Icons.lightbulb_outline, size: 14, color: Neon.cyan),
                    label: Text(s, style: const TextStyle(fontSize: 11.5, color: Colors.white70)),
                    backgroundColor: Neon.surface,
                    side: const BorderSide(color: Colors.white12),
                    onPressed: () => _handleSend(s),
                  ),
                );
              }).toList(),
            ),
          ),
        ),

        const Divider(color: Colors.white10, height: 1),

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
          const Padding(
            padding: EdgeInsets.symmetric(vertical: 4),
            child: Center(
              child: SizedBox(
                width: 18,
                height: 18,
                child: CircularProgressIndicator(strokeWidth: 2, color: Color(0xFFA855F7)),
              ),
            ),
          ),
        ],

        // Barra Inferior de Entrada de Pergunta
        Container(
          padding: const EdgeInsets.fromLTRB(12, 8, 12, 10),
          decoration: const BoxDecoration(
            color: Neon.surface,
            border: Border(top: BorderSide(color: Colors.white12)),
          ),
          child: Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _inputController,
                  style: const TextStyle(color: Colors.white, fontSize: 13.5),
                  decoration: InputDecoration(
                    hintText: 'Pergunte sobre seus ganhos, metas ou histórico...',
                    hintStyle: const TextStyle(color: Neon.textDim, fontSize: 12),
                    filled: true,
                    fillColor: Neon.surfaceHi,
                    contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(24),
                      borderSide: const BorderSide(color: Colors.white12),
                    ),
                    focusedBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(24),
                      borderSide: const BorderSide(color: Color(0xFFA855F7), width: 1.5),
                    ),
                  ),
                  onSubmitted: (_) => _handleSend(),
                ),
              ),
              const SizedBox(width: 8),
              IconButton.filled(
                icon: const Icon(Icons.send_rounded, size: 18, color: Colors.black),
                style: IconButton.styleFrom(backgroundColor: const Color(0xFFA855F7)),
                onPressed: () => _handleSend(),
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
                color: const Color(0xFFA855F7).withValues(alpha: 0.2),
                shape: BoxShape.circle,
                border: Border.all(color: const Color(0xFFA855F7)),
              ),
              child: const Icon(Icons.auto_awesome, color: Color(0xFFA855F7), size: 14),
            ),
            const SizedBox(width: 8),
          ],
          Flexible(
            child: Container(
              padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(
                color: isUser ? const Color(0xFF1E293B) : Neon.surfaceHi,
                borderRadius: BorderRadius.circular(14),
                border: Border.all(
                  color: isUser ? const Color(0xFFA855F7).withValues(alpha: 0.5) : Colors.white12,
                ),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    msg.text,
                    style: TextStyle(
                      color: isUser ? Colors.white : const Color(0xFFE2E8F0),
                      fontSize: 13,
                      height: 1.4,
                    ),
                  ),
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
                color: Colors.white.withValues(alpha: 0.1),
                shape: BoxShape.circle,
              ),
              child: const Icon(Icons.person, color: Colors.white70, size: 14),
            ),
          ],
        ],
      ),
    );
  }
}
