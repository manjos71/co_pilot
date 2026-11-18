import 'dart:convert';

import 'package:http/http.dart' as http;

import 'gemini_service.dart';

/// Busca de valores do veículo na internet:
/// - Valor de mercado: Tabela FIPE (API pública parallelum, sem chave).
/// - Jogo de pneus e troca de óleo: não há tabela pública — estimativa da IA configurada (o motorista confere).
class VehicleLookup {
  static const _base = 'https://parallelum.com.br/fipe/api/v1/carros';

  static Future<List<Map<String, String>>> _list(String url) async {
    final r = await http.get(Uri.parse(url)).timeout(const Duration(seconds: 20));
    if (r.statusCode != 200) throw StateError('FIPE respondeu ${r.statusCode}');
    final j = jsonDecode(utf8.decode(r.bodyBytes));
    final list = j is Map ? (j['modelos'] as List? ?? []) : (j as List);
    return list.map((e) => {'codigo': e['codigo'].toString(), 'nome': e['nome'].toString()}).toList();
  }

  static Future<List<Map<String, String>>> brands() => _list('$_base/marcas');
  static Future<List<Map<String, String>>> models(String brand) => _list('$_base/marcas/$brand/modelos');
  static Future<List<Map<String, String>>> years(String brand, String model) =>
      _list('$_base/marcas/$brand/modelos/$model/anos');

  /// Valor FIPE (R$) do ano escolhido, e o mês de referência.
  static Future<({double value, String reference})> fipeValue(String brand, String model, String year) async {
    final r = await http.get(Uri.parse('$_base/marcas/$brand/modelos/$model/anos/$year')).timeout(const Duration(seconds: 20));
    if (r.statusCode != 200) throw StateError('FIPE respondeu ${r.statusCode}');
    final j = jsonDecode(utf8.decode(r.bodyBytes)) as Map;
    final raw = (j['Valor'] ?? '').toString(); // "R$ 61.234,00"
    final v = double.tryParse(raw.replaceAll(RegExp(r'[^\d,]'), '').replaceAll(',', '.')) ?? 0;
    return (value: v, reference: (j['MesReferencia'] ?? '').toString().trim());
  }

  /// Estimativa da IA para pneus e óleo do modelo (Brasil, preço de varejo atual).
  static Future<({double tireSet, double tireLifeKm, double oilChange, double oilIntervalKm})> estimateParts(
      String vehicle) async {
    final reply = await GeminiAssistantService.instance.completeText(
        'Para o veículo "$vehicle" no Brasil, estime preços médios de varejo atuais. Responda SOMENTE um JSON, sem texto: '
        '{"jogoPneus": valor em reais do jogo de 4 pneus na medida original, "duracaoPneusKm": km típicos de duração, '
        '"trocaOleo": valor em reais da troca de óleo com filtro, "intervaloOleoKm": intervalo recomendado em km}');
    final start = reply.indexOf('{'), end = reply.lastIndexOf('}');
    if (start < 0 || end <= start) throw StateError('A IA não retornou os valores');
    final j = jsonDecode(reply.substring(start, end + 1)) as Map;
    double d(String k) => (j[k] as num?)?.toDouble() ?? double.tryParse('${j[k]}'.replaceAll(',', '.')) ?? 0;
    return (tireSet: d('jogoPneus'), tireLifeKm: d('duracaoPneusKm'), oilChange: d('trocaOleo'), oilIntervalKm: d('intervaloOleoKm'));
  }
}
