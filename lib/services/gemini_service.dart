import 'dart:convert';
import 'dart:io';
import 'package:google_generative_ai/google_generative_ai.dart';
import 'package:http/http.dart' as http;
import '../bridge.dart';
import 'day_report.dart';
import 'vehicle_cost.dart';

/// Motor de IA do Assistente. Gemini usa o SDK do Google; os demais usam a API compatível com OpenAI
/// (POST {baseUrl}/chat/completions).
class AiProvider {
  const AiProvider(this.id, this.label, this.baseUrl, this.defaultModel);
  final String id;
  final String label;
  final String baseUrl;
  final String defaultModel;

  static const gemini = AiProvider('gemini', 'Google Gemini', '', 'gemini-flash-lite-latest');
  static const openai = AiProvider('openai', 'GPT (OpenAI)', 'https://api.openai.com/v1', 'gpt-4.1-mini');
  static const qwen = AiProvider('qwen', 'Qwen (Alibaba)', 'https://dashscope-intl.aliyuncs.com/compatible-mode/v1', 'qwen-plus');
  static const custom = AiProvider('custom', 'Outro compatível OpenAI', '', '');
  static const all = [gemini, openai, qwen, custom];
  static AiProvider byId(String? id) => all.firstWhere((p) => p.id == id, orElse: () => gemini);
}

/// Configuração salva em AppSettings.aiConfigJson:
/// {"provider":"qwen","keys":{"openai":"…","qwen":"…","custom":"…"},"models":{"openai":"…"},"customBaseUrl":"…"}
class AiConfig {
  AiConfig({this.provider = 'gemini', Map<String, String>? keys, Map<String, String>? models, this.customBaseUrl = ''})
      : keys = keys ?? {},
        models = models ?? {};

  String provider;
  final Map<String, String> keys;
  final Map<String, String> models;
  String customBaseUrl;

  factory AiConfig.fromSettings(AppSettings s) {
    try {
      if (s.aiConfigJson != null && s.aiConfigJson!.isNotEmpty) {
        final m = jsonDecode(s.aiConfigJson!) as Map<String, dynamic>;
        return AiConfig(
          provider: (m['provider'] as String?) ?? 'gemini',
          keys: ((m['keys'] as Map?) ?? {}).map((k, v) => MapEntry(k.toString(), v.toString())),
          models: ((m['models'] as Map?) ?? {}).map((k, v) => MapEntry(k.toString(), v.toString())),
          customBaseUrl: (m['customBaseUrl'] as String?) ?? '',
        );
      }
    } catch (_) {}
    return AiConfig();
  }

  String toJson() => jsonEncode({'provider': provider, 'keys': keys, 'models': models, 'customBaseUrl': customBaseUrl});

  String modelFor(AiProvider p) => (models[p.id]?.trim().isNotEmpty ?? false) ? models[p.id]!.trim() : p.defaultModel;
  String baseUrlFor(AiProvider p) => p.id == 'custom' ? customBaseUrl.trim() : p.baseUrl;
}

class GeminiAssistantService {
  GeminiAssistantService._();
  static final GeminiAssistantService instance = GeminiAssistantService._();

  String? _currentApiKey;
  String _currentModelName = 'gemini-flash-lite-latest';

  // Provedor ativo e parâmetros dos motores compatíveis com OpenAI
  AiProvider _provider = AiProvider.gemini;
  String? _compatKey;
  String _compatModel = '';
  String _compatBaseUrl = '';

  AiProvider get provider => _provider;

  /// Ativa o motor escolhido nas configurações do Assistente.
  void configure(AppSettings s) {
    final cfg = AiConfig.fromSettings(s);
    _provider = AiProvider.byId(cfg.provider);
    if (s.geminiApiKey != null && s.geminiApiKey!.isNotEmpty) {
      init(apiKey: s.geminiApiKey!, modelName: s.geminiModel);
    }
    // Chave do Gemini também pode estar no config novo
    final cfgGemini = cfg.keys['gemini']?.trim();
    if ((_currentApiKey == null || _currentApiKey!.isEmpty) && cfgGemini != null && cfgGemini.isNotEmpty) {
      init(apiKey: cfgGemini, modelName: s.geminiModel);
    }
    fallbackNote = null;
    if (_provider.id != 'gemini') {
      _compatKey = cfg.keys[_provider.id]?.trim();
      _compatModel = cfg.modelFor(_provider);
      _compatBaseUrl = cfg.baseUrlFor(_provider);
      // Motor escolhido sem chave, mas há chave do Gemini: usa o Gemini (antes caía no assistente local sem avisar)
      final compatOk = _compatKey != null && _compatKey!.isNotEmpty && _compatBaseUrl.isNotEmpty && _compatModel.isNotEmpty;
      if (!compatOk && _currentApiKey != null && _currentApiKey!.isNotEmpty) {
        fallbackNote = '${_provider.label} sem chave — usando Google Gemini';
        _provider = AiProvider.gemini;
      }
    }
  }

  /// Aviso quando o motor escolhido não pôde ser usado e outro entrou no lugar.
  String? fallbackNote;

  /// Por que a IA não está disponível (para avisar o motorista), ou null se está.
  String? get notConfiguredReason {
    if (isConfigured) return null;
    if (_provider.id == 'gemini') return 'falta a chave do Google Gemini';
    return 'falta a chave do motor ${_provider.label}';
  }

  String get activeLabel => _provider.id == 'gemini'
      ? 'Google Gemini ($_currentModelName)'
      : '${_provider.label} ($_compatModel)';

  static const String _systemPrompt =
      'Você é o Amigão AI, assistente de um motorista de aplicativo (Uber, 99 e inDrive) no Brasil. '
      'Responda com liberdade a QUALQUER pergunta ou pedido — sobre o trabalho dele ou sobre qualquer outro assunto — '
      'no formato que ele pedir (texto, tabela, lista, relatório, gráfico, arquivo). '
      'Para perguntas sobre o trabalho dele, use os dados que acompanham a mensagem e calcule o que for preciso '
      '(somas, médias, porcentagens, comparações, rankings, horários); não invente números e diga quando faltar dado. '
      'Corrida REALIZADA = aceita, com início e fim, sem cancelamento; só ela é ganho. '
      '\n\nO app executa duas ações quando você incluir os blocos abaixo na resposta (use sempre que o motorista pedir '
      'ou quando ajudar; nunca diga que não consegue salvar arquivos ou desenhar gráficos):\n'
      '1) GRÁFICO — um bloco ```grafico seguido de JSON e fechado com ```. Formato: '
      '{"titulo":"...","tipo":"linha" ou "barras","x":{"rotulo":"Horário","inicio":"HH:MM","fim":"HH:MM","passoMin":30},'
      '"y":{"rotulo":"R\$/h","passo":5,"min":0},"categorias":["..."],"series":[{"nome":"...","pontos":[["HH:MM",valor]]}],"pausas":[["HH:MM","HH:MM"]]}. '
      'Em "linha" o x é horário "HH:MM"; em "barras" o primeiro item de cada ponto é a categoria. '
      'Respeite exatamente as escalas que o motorista pedir (passoMin, passo). Para R\$/h ao longo da jornada use a SERIE_RH (já sem as pausas) e '
      'coloque cada pausa do dia (linha "Pausas" dos dados) em "pausas": o app sombreia o intervalo em que o motorista parou. '
      'Ao comentar o gráfico, diga quando ele parou e quanto tempo; não trate a pausa como queda de rendimento.\n'
      '2) SALVAR TEXTO — um bloco ```salvar seguido de JSON {"arquivo":"nome.txt","conteudo":"texto completo"} e fechado com ```. '
      'O app grava em Downloads/Amigão e confirma ao motorista.\n'
      'Exemplo de gráfico (R\$/h por horário, x de 30 em 30 min, y de R\$ 5 em R\$ 5):\n'
      '```grafico\n{"titulo":"R\$/h na jornada","tipo":"linha","x":{"rotulo":"Horário","inicio":"05:30","fim":"15:30","passoMin":30},'
      '"y":{"rotulo":"R\$/h","passo":5,"min":0},"series":[{"nome":"R\$/h","pontos":[["06:15",23.47],["06:52",21.30]]}]}\n```\n'
      'Não use LaTeX nem fórmulas entre cifrões: escreva contas em texto simples (ex.: 46 km ÷ 7,2 km/l = 6,4 litros). '
      'Quando perguntarem quanto fez/ganhou/faturou no dia (ex.: "quanto fiz hoje"), responda com o resultado POR PLATAFORMA '
      '(Uber, 99, inDrive): corridas realizadas, valor pago ao motorista (no inDrive: tarifas − taxa), recompensas, km, '
      'tempo em corrida, R\$/h e R\$/km; depois o total do dia, jornada, pausas, R\$/h trabalhado e lucro líquido. '
      'O app anexa sozinho os gráficos de ganho por plataforma e de R\$/h — não precisa mandar bloco de gráfico para isso. '
      'Trate o motorista com respeito e de forma natural, sem apelidos. '
      'Fora dos blocos, escreva a resposta normalmente. Nunca responda que não pode gerar gráficos ou salvar arquivos: inclua o bloco.';

  /// Chamada a um motor compatível com OpenAI (GPT, Qwen, DeepSeek, Groq, OpenRouter…).
  Future<String> _compatComplete(String prompt, {String? imagePath, bool withSystem = true}) async {
    if (_compatBaseUrl.isEmpty) throw StateError('URL base do motor ${_provider.label} não configurada.');
    final content = <Map<String, dynamic>>[
      {'type': 'text', 'text': prompt},
    ];
    if (imagePath != null && File(imagePath).existsSync()) {
      final bytes = await File(imagePath).readAsBytes();
      final mime = imagePath.toLowerCase().endsWith('.png') ? 'image/png' : 'image/jpeg';
      content.add({
        'type': 'image_url',
        'image_url': {'url': 'data:$mime;base64,${base64Encode(bytes)}'},
      });
    }
    final body = jsonEncode({
      'model': _compatModel,
      'messages': [
        if (withSystem) {'role': 'system', 'content': _systemPrompt},
        {'role': 'user', 'content': content.length == 1 ? prompt : content},
      ],
    });
    final base = _compatBaseUrl.endsWith('/') ? _compatBaseUrl.substring(0, _compatBaseUrl.length - 1) : _compatBaseUrl;
    final resp = await http
        .post(Uri.parse('$base/chat/completions'),
            headers: {'Content-Type': 'application/json', 'Authorization': 'Bearer $_compatKey'}, body: body)
        .timeout(const Duration(seconds: 90));
    if (resp.statusCode != 200) {
      throw StateError('${_provider.label} respondeu ${resp.statusCode}: ${utf8.decode(resp.bodyBytes).substring(0, 300.clamp(0, utf8.decode(resp.bodyBytes).length))}');
    }
    final data = jsonDecode(utf8.decode(resp.bodyBytes)) as Map<String, dynamic>;
    final choices = data['choices'] as List<dynamic>?;
    dynamic msg;
    if (choices != null && choices.isNotEmpty) {
      final first = choices.first as Map<String, dynamic>;
      final message = first['message'] as Map<String, dynamic>?;
      msg = message?['content'];
    }
    final text = msg is String ? msg.trim() : '';
    if (text.isEmpty) throw StateError('${_provider.label} não retornou texto.');
    return text;
  }
  
  // Lista de modelos suportados por ordem de prioridade (testados e validados na API v1beta)
  static const List<String> candidateModels = [
    'gemini-flash-lite-latest',
    'gemini-3.5-flash-lite',
    'gemini-3.1-flash-lite',
    'gemini-3-flash-preview',
    'gemini-flash-latest',
  ];

  /// Modelos que o Google já desligou (não entram na cascata, mesmo se estiverem salvos nas configurações).
  static const Set<String> retiredModels = {
    'gemini-2.5-flash', 'gemini-2.5-pro', 'gemini-2.0-flash', 'gemini-1.5-flash', 'gemini-1.5-flash-latest', 'gemini-1.5-pro',
  };

  static bool _busy(String e) =>
      e.contains('503') || e.contains('unavailable') || e.contains('high demand') || e.contains('overloaded') ||
      e.contains('429') || e.contains('too many requests') || e.contains('resource_exhausted');
  static bool _gone(String e) =>
      e.contains('not found') || e.contains('404') || e.contains('not supported') || e.contains('no longer available') ||
      e.contains('update your code');

  void init({required String apiKey, String modelName = 'gemini-flash-lite-latest'}) {
    if (apiKey.isEmpty) {
      _currentApiKey = null;
      return;
    }
    _currentApiKey = apiKey.trim();
    _currentModelName = modelName.trim().isNotEmpty ? modelName.trim() : 'gemini-flash-lite-latest';
  }

  bool get isConfigured => _provider.id == 'gemini'
      ? (_currentApiKey != null && _currentApiKey!.isNotEmpty)
      : (_compatKey != null && _compatKey!.isNotEmpty && _compatBaseUrl.isNotEmpty && _compatModel.isNotEmpty);

  GenerativeModel _createModel(String model) {
    return GenerativeModel(
      model: model,
      apiKey: _currentApiKey!,
      systemInstruction: Content.system(_systemPrompt      ),
    );
  }

  /// Relatório do dia PEDIDO na pergunta ("ontem", "22/11", "dia 20"…); sem data, o de hoje. Com outra data, o de hoje
  /// vai junto em resumo para a IA poder comparar.
  static String _reportFor(String prompt, List<OfferRecord> history) {
    final now = DateTime.now();
    final asked = DayReport.dateFromQuestion(prompt, now);
    final today = DayReport.build(history, now: now);
    if (asked == null || (asked.year == now.year && asked.month == now.month && asked.day == now.day)) {
      return today.toAiContext(history: history);
    }
    final r = DayReport.build(history, day: asked, now: now);
    final d = '${asked.day.toString().padLeft(2, '0')}/${asked.month.toString().padLeft(2, '0')}/${asked.year}';
    return '[A PERGUNTA É SOBRE O DIA $d — use estes dados; "hoje" no texto abaixo se refere a $d]\n'
        '${r.toAiContext(history: history)}\n[HOJE, para comparação] realizadas ${today.completed.length}; '
        'faturamento ${DayReport.brl(today.revenue)}; ganho total ${DayReport.brl(today.totalEarnings)}';
  }

  Future<String> ask({
    required String prompt,
    required List<OfferRecord> history,
    required AppSettings settings,
    String? imagePath,
    Map<String, dynamic>? attachmentAnalysis,
    List<MapEntry<String, String>> conversation = const [],
  }) async {
    if (!isConfigured) {
      throw StateError('Chave da API do motor de IA não configurada.');
    }

    // Dados brutos do dia (corridas, situação, horários, por plataforma, série R$/h) e dos últimos 7 dias:
    // a IA calcula o que a pergunta pedir — sem respostas pré-montadas.
    final contextSummary = StringBuffer()
      ..writeln(_reportFor(prompt, history))
      ..writeln('[CUSTOS DO VEÍCULO] ${VehicleCostConfig.fromJson(settings.costConfigJson).describe()}')
      ..writeln('[CONFIGURAÇÃO] Semáforo bom: >= R\$ ${settings.global.horaBom.toStringAsFixed(0)}/h e R\$ ${settings.global.kmBom.toStringAsFixed(2)}/km; '
          'plataformas ativas: Uber=${settings.uberEnabled}, 99=${settings.app99Enabled}, inDrive=${settings.inDriveEnabled}');
    if (conversation.isNotEmpty) {
      contextSummary.writeln('\n[CONVERSA ANTERIOR]');
      for (final m in conversation.skip(conversation.length > 8 ? conversation.length - 8 : 0)) {
        final t = m.value.length > 1200 ? '${m.value.substring(0, 1200)}…' : m.value;
        contextSummary.writeln('${m.key}: $t');
      }
    }

    if (attachmentAnalysis != null) {
      contextSummary.writeln('\n[ANÁLISE DE OCR DO ANEXO ENVIADO]:');
      attachmentAnalysis.forEach((k, v) {
        if (v != null) contextSummary.writeln('  $k: $v');
      });
    }

    final promptWithContext = '${contextSummary.toString()}\n\n[PERGUNTA DO MOTORISTA]:\n$prompt';

    // Motores compatíveis com OpenAI (GPT, Qwen, outros)
    if (_provider.id != 'gemini') {
      final reply = await _compatComplete(promptWithContext, imagePath: imagePath);
      return '✨ **[$activeLabel]**\n\n$reply';
    }

    final parts = <Part>[];
    if (imagePath != null && File(imagePath).existsSync()) {
      try {
        final bytes = await File(imagePath).readAsBytes();
        final ext = imagePath.split('.').last.toLowerCase();
        final mimeType = ext == 'png' ? 'image/png' : 'image/jpeg';
        parts.add(DataPart(mimeType, bytes));
      } catch (e) {
        // ignora se falhar leitura da imagem
      }
    }
    parts.add(TextPart(promptWithContext));

    // Monta a ordem de modelos a tentar: o preferido primeiro, depois os candidatos (sem os desligados)
    final modelsToTry = <String>[
      if (!retiredModels.contains(_currentModelName)) _currentModelName,
      ...candidateModels.where((m) => m != _currentModelName),
    ];

    // Pico de demanda do Google (503) ou cota por minuto (429) é passageiro: espera e tenta de novo, em vez de
    // varrer todos os modelos em poucos segundos (24/11: 2º prompt falhava sempre por "high demand").
    Object? busyError;
    Object? fatalError;
    const waits = [0, 3, 6]; // segundos antes de cada rodada
    for (final wait in waits) {
      if (wait > 0) await Future.delayed(Duration(seconds: wait));
      var anyBusy = false;
      for (final modelName in modelsToTry) {
        try {
          final model = _createModel(modelName);
          final response = await model.generateContent([Content.multi(parts)]);
          final reply = response.text?.trim() ?? '';
          if (reply.isNotEmpty) {
            _currentModelName = modelName; // próximo pedido começa pelo que respondeu
            return '✨ **[Google Gemini ($modelName)]**\n\n$reply';
          }
        } catch (e) {
          final errStr = e.toString().toLowerCase();
          Native.diagLog('ASSISTENTE', 'modelo $modelName falhou: ${_busy(errStr) ? 'sobrecarga/limite do Google (503/429)' : e.toString().split('\n').first}');
          if (_busy(errStr)) {
            busyError ??= e;
            anyBusy = true;
            continue;
          }
          if (_gone(errStr)) continue; // modelo desligado: tenta o próximo
          fatalError = e; // chave errada, sem rede…: não adianta insistir
          break;
        }
      }
      if (fatalError != null || !anyBusy) break;
    }

    if (fatalError != null) throw fatalError;
    if (busyError != null) {
      throw StateError('Os servidores do Google Gemini estão sobrecarregados agora (erro 503/429). '
          'Tentei de novo por alguns segundos sem sucesso — espere um pouco e pergunte outra vez.');
    }
    return 'Não consegui obter uma resposta do Gemini no momento. Tente novamente.';
  }

  /// Pergunta simples ao motor configurado, sem o contexto do Assistente (ex.: estimativas de preço).
  Future<String> completeText(String prompt) async {
    if (!isConfigured) throw StateError('IA não configurada');
    if (_provider.id != 'gemini') return _compatComplete(prompt, withSystem: false);
    Object? lastError;
    for (final m in [if (!retiredModels.contains(_currentModelName)) _currentModelName, ...candidateModels.where((x) => x != _currentModelName)]) {
      try {
        final model = GenerativeModel(model: m, apiKey: _currentApiKey!);
        final r = await model.generateContent([Content.text(prompt)]);
        final t = r.text?.trim() ?? '';
        if (t.isNotEmpty) {
          _currentModelName = m;
          return t;
        }
      } catch (e) {
        lastError = e;
      }
    }
    throw lastError ?? StateError('Sem resposta da IA');
  }

  /// Extrai a lista de logradouros, ruas e avenidas contidos dentro de um contorno geográfico (polígono).
  Future<List<Map<String, String>>> extractStreetsInPolygon({
    required String zoneName,
    required List<dynamic> polygonPoints, // List<LatLng> ou List<{lat, lng}>
    String? cityHint,
  }) async {
    if (!isConfigured) {
      throw StateError('Chave da API do Gemini não configurada.');
    }

    final pointsDesc = polygonPoints.map((p) {
      if (p is Map) {
        return '(${p['lat']}, ${p['lng']})';
      }
      return '(${p.latitude}, ${p.longitude})';
    }).join(' -> ');

    final prompt = '''
Você é um especialista em cartografia, OpenStreetMap e geografia urbana no Brasil.
O motorista de aplicativo desenhou uma área no mapa (Zona de Risco / Área de Exclusão) chamada "$zoneName"${cityHint != null ? " na região de $cityHint" : ""}.

As coordenadas do polígono fechado traçado pelo motorista são:
$pointsDesc

SUA TAREFA:
Identifique e liste TODOS os nomes reais de vias, ruas, avenidas, vielas, travessas e praças que estão localizadas ESTRITAMENTE DENTRO ou no perímetro deste polígono.

FORMATO DE RESPOSTA OBRIGATÓRIO:
Retorne EXCLUSIVAMENTE um array JSON válido contendo objetos com as chaves "street" (nome oficial da via com prefixo: Rua, Av, Travessa, Viela, etc.) e "city" (município correspondente, ex: "Guarulhos" ou "São Paulo").
Não inclua nenhuma palavra antes ou depois do JSON. Não inclua markdown além do bloco json.

Exemplo de formato esperado:
[
  {"street": "Rua Campos dos Lírios", "city": "Guarulhos"},
  {"street": "Viela Lourdes", "city": "Guarulhos"}
]
''';

    if (_provider.id != 'gemini') {
      final reply = await _compatComplete(prompt, withSystem: false);
      var cleanJson = reply;
      if (cleanJson.contains('```json')) {
        cleanJson = cleanJson.split('```json').last.split('```').first.trim();
      } else if (cleanJson.contains('```')) {
        cleanJson = cleanJson.split('```')[1].trim();
      }
      final decoded = jsonDecode(cleanJson);
      if (decoded is! List) return [];
      return decoded
          .whereType<Map>()
          .map((m) => {
                'street': m['street']?.toString().trim() ?? '',
                'city': m['city']?.toString().trim() ?? (cityHint ?? 'Guarulhos'),
              })
          .where((m) => m['street']!.isNotEmpty)
          .toList();
    }

    final modelsToTry = <String>[
      _currentModelName,
      ...candidateModels.where((m) => m != _currentModelName),
    ];

    Object? lastError;
    for (final modelName in modelsToTry) {
      try {
        final model = _createModel(modelName);
        final response = await model.generateContent([Content.text(prompt)]);
        final reply = response.text?.trim() ?? '';
        if (reply.isNotEmpty) {
          // Extrai o bloco JSON
          String cleanJson = reply;
          if (cleanJson.contains('```json')) {
            cleanJson = cleanJson.split('```json').last.split('```').first.trim();
          } else if (cleanJson.contains('```')) {
            cleanJson = cleanJson.split('```')[1].trim();
          }
          final decoded = jsonDecode(cleanJson);
          if (decoded is List) {
            final result = <Map<String, String>>[];
            for (final item in decoded) {
              if (item is Map) {
                final street = item['street']?.toString().trim() ?? '';
                final city = item['city']?.toString().trim() ?? (cityHint ?? 'Guarulhos');
                if (street.isNotEmpty) {
                  result.add({'street': street, 'city': city});
                }
              }
            }
            if (result.isNotEmpty) {
              _currentModelName = modelName;
              return result;
            }
          }
        }
      } catch (e) {
        lastError = e;
        print('[Gemini Polygon] Modelo $modelName falhou: $e. Tentando próximo da cascata...');
        final errStr = e.toString().toLowerCase();
        if (errStr.contains('not found') ||
            errStr.contains('404') ||
            errStr.contains('not supported') ||
            errStr.contains('no longer available') ||
            errStr.contains('update your code') ||
            errStr.contains('503') ||
            errStr.contains('service unavailable') ||
            errStr.contains('429') ||
            errStr.contains('too many requests') ||
            errStr.contains('resource_exhausted')) {
          continue;
        } else {
          rethrow;
        }
      }
    }

    if (lastError != null) throw lastError;
    return [];
  }
}
