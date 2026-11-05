import 'dart:io';
import 'package:google_generative_ai/google_generative_ai.dart';
import '../bridge.dart';

class GeminiAssistantService {
  GeminiAssistantService._();
  static final GeminiAssistantService instance = GeminiAssistantService._();

  GenerativeModel? _model;
  String? _currentApiKey;
  String _currentModelName = 'gemini-1.5-flash';

  void init({required String apiKey, String modelName = 'gemini-1.5-flash'}) {
    if (apiKey.isEmpty) {
      _model = null;
      _currentApiKey = null;
      return;
    }
    if (_model != null && _currentApiKey == apiKey && _currentModelName == modelName) {
      return;
    }
    _currentApiKey = apiKey;
    _currentModelName = modelName.isNotEmpty ? modelName : 'gemini-1.5-flash';

    _model = GenerativeModel(
      model: _currentModelName,
      apiKey: apiKey,
      systemInstruction: Content.system(
        'Você é o CoPilot AI, um copiloto e assistente financeiro/estratégico de altíssimo nível para motoristas de aplicativo (Uber, 99 e inDrive) no Brasil. '
        'Seu objetivo é ajudar o motorista a maximizar o faturamento, proteger sua segurança, atingir suas metas diárias, analisar a viabilidade de corridas e tirar dúvidas operacionais. '
        'Você recebe o contexto completo do dia do motorista (faturamento atual, total de corridas, km rodados, tempo, valor por hora, metas e semáforo de configuração). '
        'Sempre responda de forma direta, motivadora, prática, com formatação limpa em tópicos, destacando valores em negrito (R\$, km, min, R\$/h). '
        'Quando analisar imagens de corridas ou prints, extraia preço, distância, tempo, categoria e emita um parecer claro: se vale a pena aceitar ou recusar e o porquê.',
      ),
    );
  }

  bool get isConfigured => _model != null && (_currentApiKey?.isNotEmpty ?? false);

  Future<String> ask({
    required String prompt,
    required List<OfferRecord> history,
    required AppSettings settings,
    String? imagePath,
    Map<String, dynamic>? attachmentAnalysis,
  }) async {
    if (!isConfigured) {
      throw StateError('Gemini API Key não configurada');
    }

    final now = DateTime.now();
    final startOfDayMs = DateTime(now.year, now.month, now.day).millisecondsSinceEpoch;
    final todayOffers = history.where((o) => o.time >= startOfDayMs).toList();
    final acceptedOffers = todayOffers.where((o) => o.accepted).toList();
    final targetList = acceptedOffers.isNotEmpty ? acceptedOffers : todayOffers;

    final count = targetList.length;
    final totalFaturado = targetList.fold<double>(0.0, (acc, o) => acc + o.price);
    final totalMin = targetList.fold<int>(0, (acc, o) => acc + o.totalMin);
    final totalKm = targetList.fold<double>(0.0, (acc, o) => acc + o.totalKm);
    final valorHora = totalMin > 0 ? (totalFaturado / (totalMin / 60.0)) : 0.0;
    final valorKm = totalKm > 0 ? (totalFaturado / totalKm) : 0.0;

    final contextSummary = StringBuffer()
      ..writeln('[DADOS EM TEMPO REAL DO MOTORISTA HOJE - ${now.day}/${now.month}/${now.year} ${now.hour}:${now.minute.toString().padLeft(2, '0')}]')
      ..writeln('• Corridas ${acceptedOffers.isNotEmpty ? "Aceitas" : "Registradas"}: $count')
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

    final response = await _model!.generateContent([Content.multi(parts)]);
    final reply = response.text?.trim() ?? '';
    if (reply.isEmpty) {
      return 'Não consegui obter uma resposta do Gemini no momento. Tente novamente.';
    }
    return reply;
  }
}
