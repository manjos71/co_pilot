import 'dart:convert';
import 'dart:io';
import 'package:google_generative_ai/google_generative_ai.dart';
import 'package:http/http.dart' as http;
import '../bridge.dart';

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
    if (_provider.id != 'gemini') {
      _compatKey = cfg.keys[_provider.id]?.trim();
      _compatModel = cfg.modelFor(_provider);
      _compatBaseUrl = cfg.baseUrlFor(_provider);
    }
  }

  String get activeLabel => _provider.id == 'gemini'
      ? 'Google Gemini ($_currentModelName)'
      : '${_provider.label} ($_compatModel)';

  static const String _systemPrompt =
      'Você é o Amigão AI, um copiloto e assistente financeiro/estratégico de altíssimo nível para motoristas de aplicativo (Uber, 99 e inDrive) no Brasil. '
      'Seu objetivo é ajudar o motorista a maximizar o faturamento, proteger sua segurança, atingir suas metas diárias, analisar a viabilidade de corridas e responder a quaisquer dúvidas operacionais, gerais ou matemáticas. '
      'Você recebe o contexto completo do dia do motorista (faturamento atual, total de corridas, km rodados, tempo, valor por hora, metas e semáforo de configuração). '
      'Sempre responda de forma direta, inteligente, motivadora e prática, com formatação limpa em tópicos, destacando valores em negrito (R\$, km, min, R\$/h). '
      'Quando analisar imagens de corridas ou prints, extraia preço, distância, tempo, categoria e emita um parecer claro: se vale a pena aceitar ou recusar e o porquê.';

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
    'gemini-2.5-flash',
  ];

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
      systemInstruction: Content.system(
        'Você é o CoPilot AI (motor Gemini), um copiloto e assistente financeiro/estratégico de altíssimo nível para motoristas de aplicativo (Uber, 99 e inDrive) no Brasil. '
        'Seu objetivo é ajudar o motorista a maximizar o faturamento, proteger sua segurança, atingir suas metas diárias, analisar a viabilidade de corridas e responder a quaisquer dúvidas operacionais, gerais ou matemáticas. '
        'Você recebe o contexto completo do dia do motorista (faturamento atual, total de corridas, km rodados, tempo, valor por hora, metas e semáforo de configuração). '
        'Sempre responda de forma direta, inteligente, motivadora e prática, com formatação limpa em tópicos, destacando valores em negrito (R\$, km, min, R\$/h). '
        'Se o usuário fizer uma pergunta geral, responda com maestria. '
        'Quando analisar imagens de corridas ou prints, extraia preço, distância, tempo, categoria e emita um parecer claro: se vale a pena aceitar ou recusar e o porquê.',
      ),
    );
  }

  Future<String> ask({
    required String prompt,
    required List<OfferRecord> history,
    required AppSettings settings,
    String? imagePath,
    Map<String, dynamic>? attachmentAnalysis,
  }) async {
    if (!isConfigured) {
      throw StateError('Chave da API do motor de IA não configurada.');
    }

    final now = DateTime.now();
    final startOfDayMs = DateTime(now.year, now.month, now.day).millisecondsSinceEpoch;
    final todayOffers = history.where((o) => o.time >= startOfDayMs).toList();
    // Ganhos: SÓ corridas realizadas (aceitas, finalizadas, sem cancelamento). Ofertas lidas nunca entram.
    final acceptedOffers = todayOffers.where((o) => o.isCompleted).toList();
    final targetList = acceptedOffers;

    final count = targetList.length;
    final totalFaturado = targetList.fold<double>(0.0, (acc, o) => acc + o.price);
    final totalMin = targetList.fold<int>(0, (acc, o) => acc + o.totalMin);
    final totalKm = targetList.fold<double>(0.0, (acc, o) => acc + o.totalKm);
    final valorHora = totalMin > 0 ? (totalFaturado / (totalMin / 60.0)) : 0.0;
    final valorKm = totalKm > 0 ? (totalFaturado / totalKm) : 0.0;

    final contextSummary = StringBuffer()
      ..writeln('[DADOS EM TEMPO REAL DO MOTORISTA HOJE - ${now.day}/${now.month}/${now.year} ${now.hour}:${now.minute.toString().padLeft(2, '0')}]')
      ..writeln('• Corridas REALIZADAS (aceitas e finalizadas, sem canceladas): $count')
      ..writeln('• Corridas em andamento (iniciadas, ainda sem fim): ${todayOffers.where((o) => o.isInProgress).length}')
      ..writeln('• Aceitas que NÃO começaram (podem ter ido a outro motorista — não são ganhos): ${todayOffers.where((o) => o.accepted && o.tripStartedAt == null && o.tripEndedAt == null && !o.isCanceled && !o.isBonus).length}')
      ..writeln('• Ofertas apenas lidas (NÃO são ganhos): ${todayOffers.where((o) => !o.accepted && !o.isBonus).length}')
      ..writeln('• Faturamento Total: R\$ ${totalFaturado.toStringAsFixed(2)}')
      ..writeln('• Horas trabalhadas em corrida: ${(totalMin / 60.0).toStringAsFixed(1)}h ($totalMin min)')
      ..writeln('• Km total percorrido: ${totalKm.toStringAsFixed(1)} km')
      ..writeln('• Valor por Hora Real: R\$ ${valorHora.toStringAsFixed(2)}/h')
      ..writeln('• Média por Km Real: R\$ ${valorKm.toStringAsFixed(2)}/km')
      ..writeln('• Parâmetros Mínimos do Semáforo: Bom >= R\$ ${settings.global.horaBom.toStringAsFixed(0)}/h e R\$ ${settings.global.kmBom.toStringAsFixed(2)}/km')
      ..writeln('• Plataformas Ativas: Uber=${settings.uberEnabled}, 99=${settings.app99Enabled}, inDrive=${settings.inDriveEnabled}');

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

    // Monta a ordem de modelos a tentar: o preferido primeiro, depois os candidatos
    final modelsToTry = <String>[
      _currentModelName,
      ...candidateModels.where((m) => m != _currentModelName),
    ];

    Object? lastError;
    for (final modelName in modelsToTry) {
      try {
        final model = _createModel(modelName);
        final response = await model.generateContent([Content.multi(parts)]);
        final reply = response.text?.trim() ?? '';
        if (reply.isNotEmpty) {
          // Atualiza modelo funcional para as próximas requisições
          _currentModelName = modelName;
          return '✨ **[Google Gemini ($modelName)]**\n\n$reply';
        }
      } catch (e) {
        lastError = e;
        print('[Gemini] Modelo $modelName falhou: $e. Tentando próximo da cascata...');
        final errStr = e.toString().toLowerCase();
        // Se for erro de modelo inexistente, descontinuado, 404, sobrecarga (503) ou cota temporária (429), tenta o próximo candidato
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
          // Erro fatal (ex: chave de API incorreta, rede inacessível)
          rethrow;
        }
      }
    }

    if (lastError != null) {
      throw lastError;
    }
    return 'Não consegui obter uma resposta do Gemini no momento. Tente novamente.';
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
