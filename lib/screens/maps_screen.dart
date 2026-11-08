import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:http/http.dart' as http;
import 'package:latlong2/latlong.dart';

import '../bridge.dart';
import '../services/gemini_service.dart';
import '../theme.dart';

/// Regra de endereço indesejado baseada em:
/// - Logradouro (rua, avenida, travessa, bairro)
/// - & Município (opcional, restringe à cidade)
/// - Condição delimitadora de números: < ou > que número (ou todos os números)
class AddressRule {
  AddressRule({
    required this.street,
    this.city,
    this.operator,
    this.number,
    this.matchType = 'contains',
  });

  String street;
  String? city;
  String? operator; // '<', '>', '<=', '>=' ou null para todos os números
  int? number;
  String matchType; // 'contains' (padrão) ou 'exact' (nome exato da via)

  String get displayDescription {
    final sb = StringBuffer(street.trim());
    if (city != null && city!.trim().isNotEmpty) {
      sb.write(' & ${city!.trim()}');
    }
    if (operator != null && number != null) {
      sb.write(' (nº $operator $number)');
    }
    if (matchType == 'exact') {
      sb.write(' [Exato]');
    }
    return sb.toString();
  }

  String toStorageString() {
    final sb = StringBuffer(street.trim());
    if (city != null && city!.trim().isNotEmpty) {
      sb.write(' & ${city!.trim()}');
    }
    if (operator != null && number != null) {
      sb.write(' [$operator $number]');
    }
    if (matchType == 'exact') {
      sb.write(' [=]');
    }
    return sb.toString();
  }

  factory AddressRule.parse(String entry) {
    final trimmed = entry.trim();
    final isExact = RegExp(r'\[\s*(=|exact|igual)\s*\]', caseSensitive: false).hasMatch(trimmed);
    final reg = RegExp(
      r'^(.*?)(?:\s*&\s*([^\[]+?))?(?:\s*\[\s*([<>]|<=|>=)\s*(\d+)\s*\])?(?:\s*\[.*\])*$',
      caseSensitive: false,
    );
    final m = reg.firstMatch(trimmed);
    if (m == null) return AddressRule(street: trimmed, matchType: isExact ? 'exact' : 'contains');

    final street = m.group(1)?.trim() ?? trimmed;
    final city = m.group(2)?.trim();
    final op = m.group(3)?.trim();
    final numVal = int.tryParse(m.group(4) ?? '');

    return AddressRule(
      street: street,
      city: (city != null && city.isNotEmpty) ? city : null,
      operator: (op != null && numVal != null) ? op : null,
      number: numVal,
      matchType: isExact ? 'exact' : 'contains',
    );
  }

  Map<String, dynamic> toMap() => {
        'street': street,
        'city': city,
        'operator': operator,
        'number': number,
        'matchType': matchType,
      };

  factory AddressRule.fromMap(Map<dynamic, dynamic> m) {
    return AddressRule(
      street: (m['street'] as String?) ?? '',
      city: m['city'] as String?,
      operator: m['operator'] as String?,
      number: (m['number'] as num?)?.toInt(),
      matchType: (m['matchType'] as String?) ?? 'contains',
    );
  }

  bool matches(String text) {
    final normText = _normalize(text);
    final normStreet = _normalize(street);
    if (normStreet.length < 2) {
      return false;
    }

    if (matchType == 'exact') {
      final exactReg = RegExp(
        r'(?:\b|^)' + RegExp.escape(normStreet) + r'(?:\s*,|\s+\d+|\s+n[ºo°]?\s*|\s*-|\s*\(|\s*$)',
        caseSensitive: false,
      );
      if (!exactReg.hasMatch(normText)) return false;
    } else {
      final wordReg = RegExp(
        r'(?:\b|^)' + RegExp.escape(normStreet) + r'(?:\b|$)',
        caseSensitive: false,
      );
      if (!wordReg.hasMatch(normText)) return false;
    }

    if (city != null && city!.trim().isNotEmpty) {
      final normCity = _normalize(city!);
      if (normCity.length >= 3 && !normText.contains(normCity)) {
        return false;
      }
    }
    if (operator == null || number == null) {
      return true;
    }
    final numVal = _extractNumber(normText, normStreet);
    if (numVal == null) {
      return true;
    }
    switch (operator) {
      case '<':
        return numVal < number!;
      case '<=':
        return numVal <= number!;
      case '>':
        return numVal > number!;
      case '>=':
        return numVal >= number!;
      default:
        return true;
    }
  }

  static int? _extractNumber(String normText, String normStreet) {
    final idx = normText.indexOf(normStreet);
    if (idx == -1) return null;
    final after = normText.substring(idx + normStreet.length);
    final m = RegExp(r'(?:,\s*|\s+n[ºo°]?\s*|\s+)(\d{1,5})').firstMatch(after);
    if (m != null) {
      return int.tryParse(m.group(1) ?? '');
    }
    return null;
  }

  static String _normalize(String input) {
    return input
        .toLowerCase()
        .replaceAll(RegExp(r'[áàãâä]'), 'a')
        .replaceAll(RegExp(r'[éèêë]'), 'e')
        .replaceAll(RegExp(r'[íìîï]'), 'i')
        .replaceAll(RegExp(r'[óòõôö]'), 'o')
        .replaceAll(RegExp(r'[úùûü]'), 'u')
        .replaceAll(RegExp(r'[ç]'), 'c')
        .trim();
  }
}

/// Modelo de dados para um mapa delimitado com contorno poligonal e regras de endereços
class ZoneMap {
  ZoneMap({
    required this.id,
    required this.name,
    this.enabled = true,
    List<AddressRule>? rules,
    List<LatLng>? polygonPoints,
  })  : rules = rules ?? [],
        polygonPoints = polygonPoints ?? [];

  final String id;
  String name;
  bool enabled;
  final List<AddressRule> rules;
  final List<LatLng> polygonPoints;

  List<String> get addresses => rules.map((r) => r.toStorageString()).toList();

  Map<String, dynamic> toMap() => {
        'id': id,
        'name': name,
        'enabled': enabled,
        'rules': rules.map((r) => r.toMap()).toList(),
        'addresses': addresses,
        'polygonPoints': polygonPoints
            .map((p) => {'lat': p.latitude, 'lng': p.longitude})
            .toList(),
      };

  factory ZoneMap.fromMap(Map<dynamic, dynamic> m) {
    final rawPoints = m['polygonPoints'] as List<dynamic>? ?? [];
    final points = <LatLng>[];
    for (final p in rawPoints) {
      if (p is Map) {
        final lat = (p['lat'] as num?)?.toDouble();
        final lng = (p['lng'] as num?)?.toDouble();
        if (lat != null && lng != null) {
          points.add(LatLng(lat, lng));
        }
      }
    }

    final parsedRules = <AddressRule>[];
    if (m['rules'] is List) {
      for (final r in (m['rules'] as List<dynamic>)) {
        if (r is Map) {
          parsedRules.add(AddressRule.fromMap(r));
        }
      }
    } else if (m['addresses'] is List) {
      for (final a in (m['addresses'] as List<dynamic>)) {
        parsedRules.add(AddressRule.parse(a.toString()));
      }
    }

    return ZoneMap(
      id: (m['id'] as String?) ?? 'map_${DateTime.now().millisecondsSinceEpoch}',
      name: (m['name'] as String?) ?? 'Mapa',
      enabled: (m['enabled'] as bool?) ?? true,
      rules: parsedRules,
      polygonPoints: points,
    );
  }
}

/// Base offline de ruas e bairros conhecidos da região para gerar endereços automaticamente
class _RegionalStreet {
  const _RegionalStreet(this.name, this.lat, this.lng);
  final String name;
  final double lat;
  final double lng;
}

const List<_RegionalStreet> _kRegionalStreetsDatabase = [
  // Bairros e Ruas da Imagem do Usuário (Guarulhos / Jardim Célia / Afonsos / Valéria)
  _RegionalStreet('Jardim Célia', -23.4470, -46.5200),
  _RegionalStreet('Jardim dos Afonsos', -23.4450, -46.5160),
  _RegionalStreet('Jardim Valéria', -23.4395, -46.5240),
  _RegionalStreet('Rua Paloma', -23.4400, -46.5255),
  _RegionalStreet('Rua Fênix', -23.4410, -46.5248),
  _RegionalStreet('Rua Flor de Oliveira', -23.4440, -46.5230),
  _RegionalStreet('Rua Salgado', -23.4495, -46.5220),
  _RegionalStreet('Rua Gravataí', -23.4510, -46.5140),
  _RegionalStreet('Rua Jurema', -23.4485, -46.5120),
  _RegionalStreet('Avenida Brigadeiro Faria Lima', -23.4530, -46.5185),
  _RegionalStreet('Estrada dos Morros', -23.4525, -46.5230),
  _RegionalStreet('Rua Elisa', -23.4465, -46.5100),
  _RegionalStreet('Rua Imbituba', -23.4440, -46.5105),
  _RegionalStreet('Rua Armazém', -23.4420, -46.5095),
  _RegionalStreet('Rua João Gomes', -23.4385, -46.5140),
  _RegionalStreet('Rua Jaú', -23.4535, -46.5090),
  _RegionalStreet('Rua Rio de Janeiro', -23.4540, -46.5280),
  _RegionalStreet('Rua V', -23.4535, -46.5165),
  _RegionalStreet('Jardim Diogo', -23.4480, -46.5285),
  _RegionalStreet('Vila Bremen', -23.4520, -46.5270),
  _RegionalStreet('Parque Flamengo', -23.4370, -46.5110),
  _RegionalStreet('Vila São João Batista', -23.4430, -46.5080),
  _RegionalStreet('Cocaia', -23.4550, -46.5150),
  _RegionalStreet('Bom Clima', -23.4580, -46.5250),
  _RegionalStreet('Picanço', -23.4600, -46.5350),
  _RegionalStreet('Avenida Timóteo Penteado', -23.4620, -46.5400),
  _RegionalStreet('Avenida Tiradentes', -23.4650, -46.5300),
  _RegionalStreet('Avenida Salgado Filho', -23.4590, -46.5280),
  _RegionalStreet('Rua Cachoeira', -23.4560, -46.5310),
  _RegionalStreet('Avenida Otávio Braga de Mesquita', -23.4520, -46.5050),
  _RegionalStreet('Avenida Papa João Paulo I', -23.4450, -46.4950),
  _RegionalStreet('Avenida Paulo Faccini', -23.4670, -46.5290),
  _RegionalStreet('Avenida Monteiro Lobato', -23.4640, -46.5180),
  _RegionalStreet('Rodovia Presidente Dutra', -23.4750, -46.5200),

  // Região Parque Continental IV / Parque Flamengo / Morros (Mapa 2)
  _RegionalStreet('Rua Angatuba', -23.4190, -46.5255),
  _RegionalStreet('Rua Conceição do Rio Verde', -23.4200, -46.5250),
  _RegionalStreet('Rua Lancelote do Rio Verde', -23.4195, -46.5235),
  _RegionalStreet('Rua Campos dos Goytacazes', -23.4165, -46.5230),
  _RegionalStreet('Rua Campos dos Lírios', -23.4170, -46.5225),
  _RegionalStreet('Rua Manoel Isidro Nogueira', -23.4210, -46.5265),
  _RegionalStreet('Rua Professor Eldemar Alves de Oliveira', -23.4215, -46.5250),
  _RegionalStreet('Rua Nain Hassan Rachid', -23.4225, -46.5260),
  _RegionalStreet('Rua Benedicto Caetano da Cruz', -23.4230, -46.5255),
  _RegionalStreet('Rua Barbosa', -23.4160, -46.5240),
  _RegionalStreet('Rua Alberto Zacarias', -23.4180, -46.5260),
  _RegionalStreet('Rua Roberto Correa Vianna', -23.4205, -46.5215),
  _RegionalStreet('Rua Vilas Boas', -23.4195, -46.5205),
  _RegionalStreet('Rua Boa Vista', -23.4205, -46.5260),
  _RegionalStreet('Rua Castro', -23.4185, -46.5220),
  _RegionalStreet('Rua Cacilda Abreu', -23.4175, -46.5235),
  _RegionalStreet('Rua Orlando Segala', -23.4215, -46.5210),
  _RegionalStreet('Rua Caetano Piccardi', -23.4200, -46.5220),
  _RegionalStreet('Rua Doutor Ricardo Ferreira dos Santos', -23.4216, -46.5258),
  _RegionalStreet('Rua Geremias Joaquim Pereira', -23.4175, -46.5250),
];

/// Tela de Mapas e Zonas Indesejadas (Tab "Mapas" na barra inferior)
class MapsScreen extends StatefulWidget {
  const MapsScreen({super.key, this.active = false});

  final bool active;

  @override
  State<MapsScreen> createState() => _MapsScreenState();
}

class _MapsScreenState extends State<MapsScreen> {
  AppSettings _settings = const AppSettings();
  List<ZoneMap> _maps = [];
  int _selectedMapIndex = 0;
  bool _loaded = false;
  bool _isDrawingMode = true;
  bool _isAiScanning = false;
  bool _isFullscreen = false;
  int? _draggingPointIndex;

  final MapController _mapController = MapController();
  final TextEditingController _testAddressController = TextEditingController();
  String? _testResult;

  // Centro inicial padrão: Região de Guarulhos / Jardim Célia (da imagem do usuário)
  static const LatLng _defaultCenter = LatLng(-23.4475, -46.5205);

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant MapsScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.active && !oldWidget.active) {
      _load();
    }
  }

  @override
  void dispose() {
    _testAddressController.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final s = await Native.getSettings();
      _settings = s;

      final rawCustom = s.toMap()['zoneMapsJson'] as String?;
      List<ZoneMap> loadedMaps = [];
      if (rawCustom != null && rawCustom.isNotEmpty) {
        try {
          final list = jsonDecode(rawCustom) as List<dynamic>;
          loadedMaps = list.map((e) => ZoneMap.fromMap(e as Map<dynamic, dynamic>)).toList();
        } catch (_) {}
      }

      // Se não há mapas configurados, inicializa o Mapa 1 com o contorno da foto do usuário
      if (loadedMaps.isEmpty) {
        loadedMaps = [
          ZoneMap(
            id: 'map_1',
            name: 'Mapa 1',
            enabled: true,
            rules: [
              AddressRule(street: 'Jardim Célia'),
              AddressRule(street: 'Jardim dos Afonsos'),
              AddressRule(street: 'Jardim Valéria'),
              AddressRule(street: 'Rua Paloma'),
              AddressRule(street: 'Rua Fênix'),
              AddressRule(street: 'Rua Flor de Oliveira', city: 'Guarulhos', operator: '<', number: 500),
              AddressRule(street: 'Rua Salgado'),
              AddressRule(street: 'Rua Gravataí'),
              AddressRule(street: 'Rua Jurema'),
              AddressRule(street: 'Avenida Brigadeiro Faria Lima'),
              AddressRule(street: 'Estrada dos Morros'),
            ],
            polygonPoints: [
              const LatLng(-23.4402, -46.5262), // R. Paloma / Fênix
              const LatLng(-23.4418, -46.5235), // R. Flor de Oliveira
              const LatLng(-23.4490, -46.5255), // Sul do Jardim Célia
              const LatLng(-23.4532, -46.5215), // Estrada dos Morros
              const LatLng(-23.4540, -46.5180), // Av. Brig Faria Lima
              const LatLng(-23.4500, -46.5110), // R. Jurema / Leste
              const LatLng(-23.4455, -46.5135), // Jardim dos Afonsos
              const LatLng(-23.4415, -46.5175), // Norte Afonsos
              const LatLng(-23.4385, -46.5225), // Jardim Valéria Norte
            ],
          ),
        ];
      }

      // Garante que a blacklist salva contenha APENAS as regras dos mapas habilitados,
      // limpando resíduos antigos ou nomes de abas (como "Morros") que possam ter ficado em memória.
      final activeAddresses = <String>{};
      for (final m in loadedMaps) {
        if (m.enabled) {
          activeAddresses.addAll(m.addresses);
        }
      }
      final cleanBlacklist = activeAddresses.toList();
      if (s.blacklistedAddresses.length != cleanBlacklist.length ||
          !s.blacklistedAddresses.toSet().containsAll(cleanBlacklist)) {
        final updatedSettings = s.copyWith(blacklistedAddresses: cleanBlacklist);
        await Native.saveSettings(updatedSettings);
        _settings = updatedSettings;
      }

      if (mounted) {
        setState(() {
          _maps = loadedMaps;
          if (_selectedMapIndex >= _maps.length) {
            _selectedMapIndex = 0;
          }
          _loaded = true;
        });
      }
    } catch (_) {
      if (mounted) setState(() => _loaded = true);
    }
  }

  Future<void> _saveMaps() async {
    final activeAddresses = <String>{};
    for (final m in _maps) {
      if (m.enabled) {
        // Apenas os endereços das regras entram na blacklist.
        // O nome da tab (ex: "Morros") é apenas um rótulo e NÃO deve entrar na blacklist.
        activeAddresses.addAll(m.addresses);
      }
    }

    final zoneMapsJson = jsonEncode(_maps.map((m) => m.toMap()).toList());

    final updatedSettings = _settings.copyWith(
      blacklistedAddresses: activeAddresses.toList(),
      zoneMapsJson: zoneMapsJson,
    );

    await Native.saveSettings(updatedSettings);
    setState(() => _settings = updatedSettings);
  }

  void _addNewMap() {
    final nextNumber = _maps.length + 1;

    // Centro baseado no mapa anterior ou padrão
    final baseCenter = _maps.isNotEmpty && _maps[_selectedMapIndex].polygonPoints.isNotEmpty
        ? _calculateCentroid(_maps[_selectedMapIndex].polygonPoints)
        : _defaultCenter;

    // Deslocamento leve para diferenciar visualmente cada novo mapa criado
    final offsetStep = ((_maps.length) % 4) * 0.0035;
    final cLat = baseCenter.latitude + (nextNumber.isEven ? offsetStep : -offsetStep);
    final cLng = baseCenter.longitude + (nextNumber.isEven ? -offsetStep : offsetStep);

    // Contorno inicial de 6 pontos movíveis (estilo Google Earth)
    final initialPoints = [
      LatLng(cLat + 0.0045, cLng - 0.0035),
      LatLng(cLat + 0.0055, cLng + 0.0015),
      LatLng(cLat + 0.0020, cLng + 0.0045),
      LatLng(cLat - 0.0035, cLng + 0.0035),
      LatLng(cLat - 0.0050, cLng - 0.0015),
      LatLng(cLat - 0.0020, cLng - 0.0040),
    ];

    final newMap = ZoneMap(
      id: 'map_${DateTime.now().millisecondsSinceEpoch}',
      name: 'Mapa $nextNumber',
      enabled: true,
      rules: [],
      polygonPoints: initialPoints,
    );

    // Popula imediatamente as regras de endereços dentro do contorno!
    _populateAddressesForPoints(newMap);

    setState(() {
      _maps.add(newMap);
      _selectedMapIndex = _maps.length - 1;
    });
    _saveMaps();

    // Move a câmera para o novo contorno
    _mapController.move(LatLng(cLat, cLng), 15.0);

    // Consulta vias reais do contorno em segundo plano
    _fetchStreetsForPolygon(initialPoints).then((rules) {
      if (mounted && rules.isNotEmpty) {
        setState(() {
          newMap.rules.clear();
          newMap.rules.addAll(rules);
        });
        _saveMaps();
      }
    });

    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text('"${newMap.name}" criado! Arraste os pontos para ajustar o contorno e toque em IA para ler as ruas.'),
        backgroundColor: const Color(0xFF15803D),
        duration: const Duration(seconds: 4),
      ),
    );
  }

  void _populateAddressesForPoints(ZoneMap map) {
    if (map.polygonPoints.length < 3) return;

    for (final s in _kRegionalStreetsDatabase) {
      if (_isPointInPolygon(LatLng(s.lat, s.lng), map.polygonPoints)) {
        if (!map.rules.any((r) => r.street.toLowerCase() == s.name.toLowerCase())) {
          map.rules.add(AddressRule(street: s.name, city: 'Guarulhos'));
        }
      }
    }
  }

  void _deleteCurrentMap() {
    if (_maps.length <= 1) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Você deve manter pelo menos um mapa.'),
          backgroundColor: Neon.amber,
        ),
      );
      return;
    }

    final removedName = _maps[_selectedMapIndex].name;
    setState(() {
      _maps.removeAt(_selectedMapIndex);
      if (_selectedMapIndex >= _maps.length) {
        _selectedMapIndex = _maps.length - 1;
      }
    });
    _saveMaps();

    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text('"$removedName" foi removido.'),
        backgroundColor: Neon.red,
        duration: const Duration(seconds: 2),
      ),
    );
  }

  void _renameCurrentMap() {
    final current = _maps[_selectedMapIndex];
    final controller = TextEditingController(text: current.name);

    showDialog(
      context: context,
      builder: (ctx) => AlertDialog(
        backgroundColor: Neon.surfaceHi,
        title: const Text('Renomear Mapa', style: TextStyle(color: Colors.white, fontWeight: FontWeight.bold)),
        content: TextField(
          controller: controller,
          style: const TextStyle(color: Colors.white),
          decoration: const InputDecoration(
            hintText: 'Ex: Região Noturna, Jardim Célia...',
            hintStyle: TextStyle(color: Colors.white30),
            filled: true,
            fillColor: Neon.surface,
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx),
            child: const Text('CANCELAR', style: TextStyle(color: Neon.textDim)),
          ),
          ElevatedButton(
            onPressed: () {
              final newName = controller.text.trim();
              if (newName.isNotEmpty) {
                setState(() => current.name = newName);
                _saveMaps();
              }
              Navigator.pop(ctx);
            },
            style: ElevatedButton.styleFrom(backgroundColor: const Color(0xFF7C3AED)),
            child: const Text('SALVAR', style: TextStyle(color: Colors.white, fontWeight: FontWeight.bold)),
          ),
        ],
      ),
    );
  }

  LatLng _calculateCentroid(List<LatLng> points) {
    if (points.isEmpty) return _defaultCenter;
    double latSum = 0;
    double lngSum = 0;
    for (final p in points) {
      latSum += p.latitude;
      lngSum += p.longitude;
    }
    return LatLng(latSum / points.length, lngSum / points.length);
  }

  bool _isPointInPolygon(LatLng point, List<LatLng> polygon) {
    if (polygon.length < 3) return false;
    bool inside = false;
    int j = polygon.length - 1;
    for (int i = 0; i < polygon.length; i++) {
      final xi = polygon[i].latitude;
      final yi = polygon[i].longitude;
      final xj = polygon[j].latitude;
      final yj = polygon[j].longitude;

      final intersect = ((yi > point.longitude) != (yj > point.longitude)) &&
          (point.latitude < (xj - xi) * (point.longitude - yi) / (yj - yi) + xi);
      if (intersect) inside = !inside;
      j = i;
    }
    return inside;
  }

  Future<List<AddressRule>> _fetchStreetsForPolygon(List<LatLng> points) async {
    if (points.length < 3) return [];

    final discovered = <String, String>{}; // street -> city

    // 1. Tenta consulta exata via Overpass API (OpenStreetMap) usando o polígono do motorista
    try {
      final polyStr = points.map((p) => '${p.latitude.toStringAsFixed(6)} ${p.longitude.toStringAsFixed(6)}').join(' ');
      final query = '[out:json][timeout:10];(way["highway"]["name"](poly:"$polyStr"););out tags;';
      final endpoints = [
        'https://overpass-api.de/api/interpreter',
        'https://overpass.kumi.systems/api/interpreter',
      ];
      for (final ep in endpoints) {
        try {
          final resp = await http.post(
            Uri.parse(ep),
            body: {'data': query},
            headers: {'User-Agent': 'CoPilotApp/1.0'},
          ).timeout(const Duration(seconds: 8));

          if (resp.statusCode == 200) {
            final data = jsonDecode(resp.body) as Map<String, dynamic>;
            final elements = data['elements'] as List<dynamic>? ?? [];
            for (final el in elements) {
              if (el is Map) {
                final tags = el['tags'] as Map<String, dynamic>? ?? {};
                final name = (tags['name'] as String?)?.trim();
                if (name != null && name.length >= 3) {
                  discovered[name] = 'Guarulhos';
                }
              }
            }
            if (discovered.isNotEmpty) break;
          }
        } catch (_) {}
      }
    } catch (_) {}

    // 2. Se a consulta poligonal falhou ou retornou vazia, tenta bounding box no Overpass
    if (discovered.isEmpty) {
      try {
        double minLat = points.first.latitude;
        double maxLat = points.first.latitude;
        double minLng = points.first.longitude;
        double maxLng = points.first.longitude;
        for (final p in points) {
          if (p.latitude < minLat) minLat = p.latitude;
          if (p.latitude > maxLat) maxLat = p.latitude;
          if (p.longitude < minLng) minLng = p.longitude;
          if (p.longitude > maxLng) maxLng = p.longitude;
        }

        final bboxQuery = '[out:json][timeout:8];(way["highway"]["name"]($minLat,$minLng,$maxLat,$maxLng););out tags;';
        final resp = await http.post(
          Uri.parse('https://overpass-api.de/api/interpreter'),
          body: {'data': bboxQuery},
          headers: {'User-Agent': 'CoPilotApp/1.0'},
        ).timeout(const Duration(seconds: 7));

        if (resp.statusCode == 200) {
          final data = jsonDecode(resp.body) as Map<String, dynamic>;
          final elements = data['elements'] as List<dynamic>? ?? [];
          for (final el in elements) {
            if (el is Map) {
              final tags = el['tags'] as Map<String, dynamic>? ?? {};
              final name = (tags['name'] as String?)?.trim();
              if (name != null && name.length >= 3) {
                discovered[name] = 'Guarulhos';
              }
            }
          }
        }
      } catch (_) {}
    }

    // 3. Fallback inteligente com a base regional calibrada para os pontos reais do polígono
    if (discovered.isEmpty) {
      for (final s in _kRegionalStreetsDatabase) {
        if (_isPointInPolygon(LatLng(s.lat, s.lng), points)) {
          discovered[s.name] = 'Guarulhos';
        }
      }
    }

    return discovered.entries.map((e) => AddressRule(street: e.key, city: e.value)).toList();
  }

  Future<void> _runInternalAiScan(ZoneMap currentMap) async {
    // Se não tiver pelo menos 3 pontos, cria um contorno inicial ao redor do centro
    if (currentMap.polygonPoints.length < 3) {
      const center = _defaultCenter;
      currentMap.polygonPoints.addAll([
        LatLng(center.latitude + 0.0045, center.longitude - 0.0035),
        LatLng(center.latitude + 0.0055, center.longitude + 0.0015),
        LatLng(center.latitude + 0.0020, center.longitude + 0.0045),
        LatLng(center.latitude - 0.0035, center.longitude + 0.0035),
        LatLng(center.latitude - 0.0050, center.longitude - 0.0015),
        LatLng(center.latitude - 0.0020, center.longitude - 0.0040),
      ]);
    }

    setState(() => _isAiScanning = true);

    try {
      List<AddressRule> fetchedRules = [];

      // 1. PRIORIDADE MÁXIMA: Usa o Google Gemini para extrair ruas reais do contorno!
      if (GeminiAssistantService.instance.isConfigured) {
        try {
          final geminiResults = await GeminiAssistantService.instance.extractStreetsInPolygon(
            zoneName: currentMap.name,
            polygonPoints: currentMap.polygonPoints,
            cityHint: 'Guarulhos',
          );
          if (geminiResults.isNotEmpty) {
            fetchedRules = geminiResults.map((r) => AddressRule(
              street: r['street'] ?? '',
              city: r['city'] ?? 'Guarulhos',
            )).where((r) => r.street.isNotEmpty).toList();
          }
        } catch (geminiError) {
          debugPrint('Falha Gemini na extração de ruas, usando OpenStreetMap: $geminiError');
        }
      }

      // 2. Se Gemini não configurado ou falhou, usa Overpass / OpenStreetMap:
      if (fetchedRules.isEmpty) {
        fetchedRules = await _fetchStreetsForPolygon(currentMap.polygonPoints);
      }

      if (fetchedRules.isNotEmpty) {
        // Remove quaisquer ruas que pertençam a regiões externas e atualiza com as vias reais do contorno!
        currentMap.rules.clear();
        currentMap.rules.addAll(fetchedRules);
      } else {
        _populateAddressesForPoints(currentMap);
      }

      setState(() => _isAiScanning = false);
      await _saveMaps();

      if (mounted) {
        final sourceName = (GeminiAssistantService.instance.isConfigured && fetchedRules.isNotEmpty)
            ? 'Google Gemini'
            : 'IA Geo';
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text('✨ $sourceName identificou ${currentMap.rules.length} ruas e vias dentro do contorno!'),
            backgroundColor: const Color(0xFF15803D),
            duration: const Duration(seconds: 4),
          ),
        );
      }
    } catch (e) {
      if (mounted) {
        setState(() => _isAiScanning = false);
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text('Erro na leitura da IA: $e'),
            backgroundColor: Neon.red,
          ),
        );
      }
    }
  }

  void _testAddressLocally(String input) {
    final query = input.trim();
    if (query.isEmpty) return;

    final currentMap = _maps[_selectedMapIndex];

    // Se o usuário digitou coordenadas exatas (ex: "-23.447, -46.520")
    if (query.contains(',')) {
      final parts = query.split(',');
      if (parts.length == 2) {
        final lat = double.tryParse(parts[0].trim());
        final lng = double.tryParse(parts[1].trim());
        if (lat != null && lng != null) {
          final isInside = _isPointInPolygon(LatLng(lat, lng), currentMap.polygonPoints);
          setState(() {
            _testResult = isInside
                ? '🟣 DENTRO DO CONTORNO! Ponto ($lat, $lng) contido no polígono. Tarja subirá ROXA.'
                : '🟢 FORA DO CONTORNO! Ponto ($lat, $lng) fora do polígono.';
          });
          return;
        }
      }
    }

    // Busca nas regras do mapa (logradouro & município & condição < ou >)
    AddressRule? matchingRule;
    bool isBlocked = false;

    for (final rule in currentMap.rules) {
      final normQuery = AddressRule._normalize(query);
      final normStreet = AddressRule._normalize(rule.street);
      if (normStreet.length >= 3 && normQuery.contains(normStreet)) {
        matchingRule = rule;
        isBlocked = rule.matches(query);
        break;
      }
    }

    setState(() {
      if (matchingRule != null) {
        if (isBlocked) {
          _testResult = '🟣 LOCAL INDESEJADO! Identificado como "${matchingRule.displayDescription}". A tarja subirá ROXA.';
        } else {
          _testResult = '🟢 LIBERADO! O número da oferta não atende à condição "${matchingRule.operator} ${matchingRule.number}". Semáforo normal.';
        }
      } else {
        _testResult = '🟢 FORA DA LISTA. Endereço liberado para o semáforo normal.';
      }
    });
  }

  void _openRuleConfigDialog([AddressRule? existingRule]) {
    final isNew = existingRule == null;
    final streetCtrl = TextEditingController(text: existingRule?.street ?? '');
    final cityCtrl = TextEditingController(text: existingRule?.city ?? 'Guarulhos');
    String selectedOp = existingRule?.operator ?? 'all'; // 'all', '<', '>', '<=', '>='
    String selectedMatchType = existingRule?.matchType ?? 'contains'; // 'contains' ou 'exact'
    final numberCtrl = TextEditingController(text: existingRule?.number?.toString() ?? '');

    showDialog(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (context, setDlgState) => AlertDialog(
          backgroundColor: Neon.surfaceHi,
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
          title: Text(
            isNew ? 'Adicionar Rua / Logradouro' : 'Configurar Logradouro',
            style: const TextStyle(color: Colors.white, fontWeight: FontWeight.bold, fontSize: 16),
          ),
          content: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'Nome do Logradouro (Rua, Av, Bairro):',
                  style: TextStyle(color: Neon.textDim, fontSize: 12, fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                TextField(
                  controller: streetCtrl,
                  style: const TextStyle(color: Colors.white, fontSize: 14),
                  decoration: InputDecoration(
                    hintText: 'Ex: Rua Flor de Oliveira ou Av Timóteo Penteado',
                    hintStyle: const TextStyle(color: Colors.white30, fontSize: 12),
                    filled: true,
                    fillColor: Neon.surface,
                    isDense: true,
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
                  ),
                ),
                const SizedBox(height: 12),

                const Text(
                  '& Município (Opcional - restringe à cidade):',
                  style: TextStyle(color: Neon.textDim, fontSize: 12, fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                TextField(
                  controller: cityCtrl,
                  style: const TextStyle(color: Colors.white, fontSize: 14),
                  decoration: InputDecoration(
                    hintText: 'Ex: Guarulhos ou São Paulo (deixe vazio para qualquer cidade)',
                    hintStyle: const TextStyle(color: Colors.white30, fontSize: 12),
                    filled: true,
                    fillColor: Neon.surface,
                    isDense: true,
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
                  ),
                ),
                const SizedBox(height: 14),

                const Text(
                  'Tipo de Correspondência do Nome:',
                  style: TextStyle(color: Neon.textDim, fontSize: 12, fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                Row(
                  children: [
                    Expanded(
                      child: InkWell(
                        onTap: () => setDlgState(() => selectedMatchType = 'contains'),
                        borderRadius: BorderRadius.circular(8),
                        child: Container(
                          padding: const EdgeInsets.symmetric(vertical: 8, horizontal: 10),
                          decoration: BoxDecoration(
                            color: selectedMatchType == 'contains' ? const Color(0xFF7C3AED).withValues(alpha: 0.25) : Neon.surface,
                            borderRadius: BorderRadius.circular(8),
                            border: Border.all(
                              color: selectedMatchType == 'contains' ? const Color(0xFFC084FC) : Colors.white12,
                              width: 1.5,
                            ),
                          ),
                          child: const Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text('Contém (Padrão)', style: TextStyle(color: Colors.white, fontSize: 12.5, fontWeight: FontWeight.bold)),
                              SizedBox(height: 2),
                              Text('Palavra inteira na via', style: TextStyle(color: Neon.textDim, fontSize: 11)),
                            ],
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: InkWell(
                        onTap: () => setDlgState(() => selectedMatchType = 'exact'),
                        borderRadius: BorderRadius.circular(8),
                        child: Container(
                          padding: const EdgeInsets.symmetric(vertical: 8, horizontal: 10),
                          decoration: BoxDecoration(
                            color: selectedMatchType == 'exact' ? const Color(0xFF7C3AED).withValues(alpha: 0.25) : Neon.surface,
                            borderRadius: BorderRadius.circular(8),
                            border: Border.all(
                              color: selectedMatchType == 'exact' ? const Color(0xFFC084FC) : Colors.white12,
                              width: 1.5,
                            ),
                          ),
                          child: const Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text('Igual (Exato)', style: TextStyle(color: Colors.white, fontSize: 12.5, fontWeight: FontWeight.bold)),
                              SizedBox(height: 2),
                              Text('Nome exato do logradouro', style: TextStyle(color: Neon.textDim, fontSize: 11)),
                            ],
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 16),

                const Text(
                  'Delimitação de Números do Logradouro:',
                  style: TextStyle(color: Neon.textDim, fontSize: 12, fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 8),

                // Opção 1: Todos os números
                _buildRuleOptionTile(
                  title: 'Todos os números do logradouro',
                  subtitle: 'Qualquer número nesta rua sobe com tarja roxa',
                  value: 'all',
                  selectedValue: selectedOp,
                  color: const Color(0xFFC084FC),
                  onSelected: (v) => setDlgState(() => selectedOp = v),
                ),

                // Opção 2: Menor que (<)
                _buildRuleOptionTile(
                  title: 'Menor que (<) um número',
                  subtitle: 'Bloqueia apenas trechos com números menores que o valor',
                  value: '<',
                  selectedValue: selectedOp,
                  color: Neon.cyan,
                  onSelected: (v) => setDlgState(() => selectedOp = v),
                ),

                // Opção 3: Maior que (>)
                _buildRuleOptionTile(
                  title: 'Maior que (>) um número',
                  subtitle: 'Bloqueia apenas trechos com números maiores que o valor',
                  value: '>',
                  selectedValue: selectedOp,
                  color: Neon.amber,
                  onSelected: (v) => setDlgState(() => selectedOp = v),
                ),

                // Opção 4: Menor ou igual (<=)
                _buildRuleOptionTile(
                  title: 'Menor ou igual (<=) a um número',
                  subtitle: 'Bloqueia até e incluindo o número limite',
                  value: '<=',
                  selectedValue: selectedOp,
                  color: const Color(0xFF60A5FA),
                  onSelected: (v) => setDlgState(() => selectedOp = v),
                ),

                // Opção 5: Maior ou igual (>=)
                _buildRuleOptionTile(
                  title: 'Maior ou igual (>=) a um número',
                  subtitle: 'Bloqueia a partir do número limite em diante',
                  value: '>=',
                  selectedValue: selectedOp,
                  color: const Color(0xFFF97316),
                  onSelected: (v) => setDlgState(() => selectedOp = v),
                ),

                if (selectedOp != 'all') ...[
                  const SizedBox(height: 10),
                  TextField(
                    controller: numberCtrl,
                    keyboardType: TextInputType.number,
                    style: const TextStyle(color: Colors.white, fontSize: 14),
                    decoration: InputDecoration(
                      labelText: 'Número limite (ex: 500 para $selectedOp 500)',
                      labelStyle: const TextStyle(color: Neon.textDim, fontSize: 12),
                      hintText: 'Ex: 500',
                      hintStyle: const TextStyle(color: Colors.white30, fontSize: 12),
                      filled: true,
                      fillColor: Neon.surface,
                      isDense: true,
                      border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
                    ),
                  ),
                ],
              ],
            ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(ctx),
              child: const Text('CANCELAR', style: TextStyle(color: Neon.textDim)),
            ),
            ElevatedButton(
              onPressed: () {
                final streetText = streetCtrl.text.trim();
                if (streetText.isEmpty) return;

                final cityText = cityCtrl.text.trim();
                final numVal = int.tryParse(numberCtrl.text.trim());
                final opVal = selectedOp == 'all' ? null : selectedOp;

                final currentMap = _maps[_selectedMapIndex];
                setState(() {
                  if (isNew) {
                    currentMap.rules.add(
                      AddressRule(
                        street: streetText,
                        city: cityText.isNotEmpty ? cityText : null,
                        operator: (opVal != null && numVal != null) ? opVal : null,
                        number: (opVal != null) ? numVal : null,
                        matchType: selectedMatchType,
                      ),
                    );
                  } else {
                    existingRule.street = streetText;
                    existingRule.city = cityText.isNotEmpty ? cityText : null;
                    existingRule.operator = (opVal != null && numVal != null) ? opVal : null;
                    existingRule.number = (opVal != null) ? numVal : null;
                    existingRule.matchType = selectedMatchType;
                  }
                });
                _saveMaps();
                Navigator.pop(ctx);
              },
              style: ElevatedButton.styleFrom(backgroundColor: const Color(0xFF7C3AED)),
              child: const Text('SALVAR LOGRADOURO', style: TextStyle(color: Colors.white, fontWeight: FontWeight.bold)),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildRuleOptionTile({
    required String title,
    required String subtitle,
    required String value,
    required String selectedValue,
    required Color color,
    required ValueChanged<String> onSelected,
  }) {
    final isSelected = value == selectedValue;
    return InkWell(
      onTap: () => onSelected(value),
      borderRadius: BorderRadius.circular(10),
      child: Container(
        margin: const EdgeInsets.only(bottom: 8),
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
        decoration: BoxDecoration(
          color: isSelected ? color.withValues(alpha: 0.15) : Neon.surface,
          borderRadius: BorderRadius.circular(10),
          border: Border.all(color: isSelected ? color : Colors.white12),
        ),
        child: Row(
          children: [
            Icon(
              isSelected ? Icons.radio_button_checked : Icons.radio_button_off,
              color: isSelected ? color : Colors.white38,
              size: 20,
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: TextStyle(
                      color: isSelected ? Colors.white : Colors.white70,
                      fontWeight: isSelected ? FontWeight.bold : FontWeight.normal,
                      fontSize: 13,
                    ),
                  ),
                  if (subtitle.isNotEmpty)
                    Text(
                      subtitle,
                      style: TextStyle(color: isSelected ? color : Neon.textDim, fontSize: 11),
                    ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    if (!_loaded) return const Center(child: CircularProgressIndicator(color: Neon.cyan));

    final currentMap = _maps[_selectedMapIndex];
    final mapCenter = currentMap.polygonPoints.isNotEmpty
        ? _calculateCentroid(currentMap.polygonPoints)
        : _defaultCenter;

    // Se estiver em modo TELA CHEIA, ocupa toda a tela com o mapa e botão para minimizar
    if (_isFullscreen) {
      return PopScope(
        canPop: false,
        onPopInvokedWithResult: (didPop, result) {
          if (!didPop) {
            setState(() => _isFullscreen = false);
          }
        },
        child: Scaffold(
          backgroundColor: Colors.black,
          body: Stack(
            children: [
              _buildMapWidget(currentMap, mapCenter, isFullscreen: true),

              // Botão Flutuante Superior: Voltar para Janela Normal
              Positioned(
                top: 24,
                left: 16,
                child: SafeArea(
                  child: ElevatedButton.icon(
                    onPressed: () => setState(() => _isFullscreen = false),
                    icon: const Icon(Icons.fullscreen_exit, color: Colors.white, size: 20),
                    label: const Text(
                      'VOLTAR À JANELA',
                      style: TextStyle(color: Colors.white, fontWeight: FontWeight.w900, fontSize: 13),
                    ),
                    style: ElevatedButton.styleFrom(
                      backgroundColor: Colors.black.withValues(alpha: 0.85),
                      side: const BorderSide(color: Color(0xFFC084FC), width: 1.5),
                      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
                    ),
                  ),
                ),
              ),

              // Indicador do Mapa Ativo em Tela Cheia
              Positioned(
                top: 24,
                right: 16,
                child: SafeArea(
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                    decoration: BoxDecoration(
                      color: Colors.black.withValues(alpha: 0.85),
                      borderRadius: BorderRadius.circular(20),
                      border: Border.all(color: const Color(0xFF15803D)),
                    ),
                    child: Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        const Icon(Icons.layers, color: Color(0xFF86EFAC), size: 16),
                        const SizedBox(width: 6),
                        Text(
                          currentMap.name,
                          style: const TextStyle(color: Colors.white, fontWeight: FontWeight.bold, fontSize: 12),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
      );
    }

    // Modo Janela Normal (com abas de mapas, mapa de visualização e lista de endereços editáveis abaixo)
    return Scaffold(
      backgroundColor: Neon.bg,
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
        children: [
          // --- Cabeçalho ---
          Row(
            children: [
              Container(
                padding: const EdgeInsets.all(8),
                decoration: BoxDecoration(
                  color: const Color(0xFF7C3AED).withValues(alpha: 0.2),
                  shape: BoxShape.circle,
                  border: Border.all(color: const Color(0xFFC084FC)),
                ),
                child: const Icon(Icons.map, color: Color(0xFFC084FC), size: 24),
              ),
              const SizedBox(width: 12),
              const Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'MAPAS E CONTORNOS',
                      style: TextStyle(
                        color: Colors.white,
                        fontSize: 18,
                        fontWeight: FontWeight.w900,
                        letterSpacing: 2,
                      ),
                    ),
                    Text(
                      'Delimite regiões no mapa com IA (Tarja Roxa)',
                      style: TextStyle(color: Neon.textDim, fontSize: 12),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 16),

          // --- Abas de Mapas (Mapa 1, Mapa 2, ..., + Novo Mapa) ---
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(
              children: [
                for (int i = 0; i < _maps.length; i++) ...[
                  _mapTabChip(
                    map: _maps[i],
                    isSelected: i == _selectedMapIndex,
                    onTap: () {
                      setState(() {
                        _selectedMapIndex = i;
                        _testResult = null;
                      });
                      final nextCentroid = _maps[i].polygonPoints.isNotEmpty
                          ? _calculateCentroid(_maps[i].polygonPoints)
                          : _defaultCenter;
                      _mapController.move(nextCentroid, 15.0);
                    },
                  ),
                  const SizedBox(width: 8),
                ],
                ActionChip(
                  avatar: const Icon(Icons.add, size: 16, color: Neon.cyan),
                  label: const Text('Novo Mapa', style: TextStyle(color: Neon.cyan, fontWeight: FontWeight.bold, fontSize: 12)),
                  backgroundColor: Neon.surfaceHi,
                  side: const BorderSide(color: Neon.cyan),
                  onPressed: _addNewMap,
                ),
              ],
            ),
          ),
          const SizedBox(height: 16),

          // --- Card Principal do Mapa Selecionado ---
          NeonCard(
            color: const Color(0xFF9333EA),
            padding: const EdgeInsets.all(14),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                // Barra de Status e Nome do Mapa
                Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              Text(
                                currentMap.name,
                                style: const TextStyle(
                                  color: Colors.white,
                                  fontSize: 17,
                                  fontWeight: FontWeight.w900,
                                ),
                              ),
                              IconButton(
                                icon: const Icon(Icons.edit, size: 16, color: Color(0xFFC084FC)),
                                tooltip: 'Renomear',
                                onPressed: _renameCurrentMap,
                              ),
                            ],
                          ),
                          Text(
                            currentMap.enabled
                                ? 'Status: ATIVO (Monitorando corridas)'
                                : 'Status: DESATIVADO (Pausado)',
                            style: TextStyle(
                              color: currentMap.enabled ? Neon.lime : Neon.textDim,
                              fontSize: 12,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                        ],
                      ),
                    ),
                    Switch(
                      value: currentMap.enabled,
                      activeTrackColor: const Color(0xFF7C3AED),
                      onChanged: (on) {
                        setState(() => currentMap.enabled = on);
                        _saveMaps();
                      },
                    ),
                  ],
                ),
                const Divider(color: Colors.white12, height: 20),

                // --- MAPA INTERATIVO COM CONTORNO ESTILO GOOGLE EARTH ---
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    const Expanded(
                      child: Row(
                        children: [
                          Icon(Icons.touch_app, color: Color(0xFFC084FC), size: 18),
                          SizedBox(width: 6),
                          Expanded(
                            child: Text(
                              'Contorno Delimitado (Estilo Google Earth)',
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(color: Colors.white, fontSize: 13, fontWeight: FontWeight.w800),
                            ),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(width: 8),
                    ElevatedButton.icon(
                      onPressed: () => setState(() => _isFullscreen = true),
                      icon: const Icon(Icons.fullscreen, color: Colors.white, size: 16),
                      label: const Text('TELA CHEIA', style: TextStyle(color: Colors.white, fontSize: 11, fontWeight: FontWeight.w900)),
                      style: ElevatedButton.styleFrom(
                        backgroundColor: const Color(0xFF7C3AED),
                        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 6),
                const Text(
                  'Arraste qualquer ponto numerado para mover o contorno (estilo Google Earth). Toque no mapa para adicionar novos pontos.',
                  style: TextStyle(color: Neon.textDim, fontSize: 12),
                ),
                const SizedBox(height: 10),

                // Widget do Mapa com Fundo Real e Georreferenciado
                _buildMapWidget(currentMap, mapCenter, isFullscreen: false),
                const SizedBox(height: 14),

                // --- BOTÃO DE AÇÃO DA IA INTERNA ---
                SizedBox(
                  width: double.infinity,
                  child: ElevatedButton.icon(
                    onPressed: _isAiScanning ? null : () => _runInternalAiScan(currentMap),
                    icon: _isAiScanning
                        ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(color: Colors.white, strokeWidth: 2))
                        : const Icon(Icons.auto_awesome, color: Colors.white, size: 18),
                    label: Text(
                      _isAiScanning
                          ? 'A IA ESTÁ MAPEANDO RUAS E BAIRROS...'
                          : 'IA: LER RUAS E BAIRROS DENTRO DO CONTORNO',
                      style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w900, fontSize: 12),
                    ),
                    style: ElevatedButton.styleFrom(
                      backgroundColor: const Color(0xFF15803D),
                      padding: const EdgeInsets.symmetric(vertical: 12),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                    ),
                  ),
                ),
                const SizedBox(height: 20),

                // --- Seção: Linhas de Endereços e Logradouros Compreendidos ---
                Row(
                  children: [
                    const Icon(Icons.location_on, color: Color(0xFFC084FC), size: 20),
                    const SizedBox(width: 8),
                    const Expanded(
                      child: Text(
                        'Logradouros e Endereços Cadastrados',
                        style: TextStyle(color: Colors.white, fontSize: 14.5, fontWeight: FontWeight.w800),
                      ),
                    ),
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                      decoration: BoxDecoration(
                        color: const Color(0xFF7C3AED).withValues(alpha: 0.2),
                        borderRadius: BorderRadius.circular(6),
                        border: Border.all(color: const Color(0xFFC084FC)),
                      ),
                      child: Text(
                        '${currentMap.rules.length} linhas',
                        style: const TextStyle(color: Color(0xFFC084FC), fontSize: 11, fontWeight: FontWeight.bold),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 6),
                const Text(
                  'Você pode incluir endereços mesmo sem criar contorno no mapa! Cada regra combina o nome do logradouro, & município (opcional) e condição de número (< ou > que). Ofertas identificadas sobem com Tarja Roxa.',
                  style: TextStyle(color: Neon.textDim, fontSize: 12),
                ),
                const SizedBox(height: 12),

                // Botão para Adicionar Nova Linha de Endereço
                SizedBox(
                  width: double.infinity,
                  child: OutlinedButton.icon(
                    onPressed: () => _openRuleConfigDialog(),
                    icon: const Icon(Icons.add_road, color: Color(0xFFC084FC), size: 18),
                    label: const Text(
                      'ADICIONAR NOVO LOGRADOURO (& MUNICÍPIO)',
                      style: TextStyle(color: Color(0xFFC084FC), fontWeight: FontWeight.bold, fontSize: 12),
                    ),
                    style: OutlinedButton.styleFrom(
                      side: const BorderSide(color: Color(0xFFC084FC)),
                      padding: const EdgeInsets.symmetric(vertical: 11),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                    ),
                  ),
                ),
                const SizedBox(height: 14),

                // Linhas dos Locais Cadastrados
                if (currentMap.rules.isEmpty)
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(16),
                    decoration: BoxDecoration(
                      color: Neon.surface,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(color: Colors.white10),
                    ),
                    child: const Text(
                      'Nenhum logradouro cadastrado nesta aba ainda. Você pode adicionar manualmente acima ou usar o botão da IA.',
                      textAlign: TextAlign.center,
                      style: TextStyle(color: Neon.textDim, fontSize: 12),
                    ),
                  )
                else
                  Column(
                    children: currentMap.rules.map((rule) {
                      final hasCondition = rule.operator != null && rule.number != null;
                      return LayoutBuilder(
                        builder: (context, constraints) {
                          final isCompact = constraints.maxWidth < 460;
                          if (isCompact) {
                            // Modo Retrato / Estreito: Títulos e badges ocupam largura total, botões de ação abaixo!
                            return Container(
                              margin: const EdgeInsets.only(bottom: 8),
                              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                              decoration: BoxDecoration(
                                color: Neon.surface,
                                borderRadius: BorderRadius.circular(10),
                                border: Border.all(
                                  color: hasCondition ? Neon.cyan.withValues(alpha: 0.5) : Colors.white12,
                                ),
                              ),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Row(
                                    crossAxisAlignment: CrossAxisAlignment.start,
                                    children: [
                                      Container(
                                        padding: const EdgeInsets.all(6),
                                        decoration: BoxDecoration(
                                          color: hasCondition
                                              ? Neon.cyan.withValues(alpha: 0.2)
                                              : const Color(0xFF7C3AED).withValues(alpha: 0.25),
                                          shape: BoxShape.circle,
                                        ),
                                        child: Icon(
                                          hasCondition ? Icons.filter_alt_outlined : Icons.block,
                                          size: 16,
                                          color: hasCondition ? Neon.cyan : const Color(0xFFC084FC),
                                        ),
                                      ),
                                      const SizedBox(width: 10),
                                      Expanded(
                                        child: Column(
                                          crossAxisAlignment: CrossAxisAlignment.start,
                                          children: [
                                            Wrap(
                                              crossAxisAlignment: WrapCrossAlignment.center,
                                              spacing: 6,
                                              runSpacing: 4,
                                              children: [
                                                Text(
                                                  rule.street,
                                                  style: const TextStyle(color: Colors.white, fontSize: 14, fontWeight: FontWeight.w700),
                                                ),
                                                if (rule.city != null && rule.city!.isNotEmpty)
                                                  Container(
                                                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1.5),
                                                    decoration: BoxDecoration(
                                                      color: const Color(0xFF15803D).withValues(alpha: 0.25),
                                                      borderRadius: BorderRadius.circular(4),
                                                      border: Border.all(color: const Color(0xFF86EFAC)),
                                                    ),
                                                    child: Text(
                                                      '& ${rule.city}',
                                                      style: const TextStyle(color: Color(0xFF86EFAC), fontSize: 10.5, fontWeight: FontWeight.bold),
                                                    ),
                                                  ),
                                                if (rule.matchType == 'exact')
                                                  Container(
                                                    padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1.5),
                                                    decoration: BoxDecoration(
                                                      color: const Color(0xFF7C3AED).withValues(alpha: 0.25),
                                                      borderRadius: BorderRadius.circular(4),
                                                      border: Border.all(color: const Color(0xFFC084FC)),
                                                    ),
                                                    child: const Text(
                                                      'Exato',
                                                      style: TextStyle(color: Color(0xFFC084FC), fontSize: 10.5, fontWeight: FontWeight.bold),
                                                    ),
                                                  ),
                                              ],
                                            ),
                                            const SizedBox(height: 3),
                                            if (!hasCondition)
                                              const Text(
                                                'Bloqueado em toda a rua (todos os números)',
                                                style: TextStyle(color: Neon.textDim, fontSize: 11),
                                              )
                                            else
                                              Text(
                                                'Bloqueado se nº ${rule.operator} ${rule.number}',
                                                style: const TextStyle(color: Neon.cyan, fontSize: 11, fontWeight: FontWeight.bold),
                                              ),
                                          ],
                                        ),
                                      ),
                                    ],
                                  ),
                                  const SizedBox(height: 6),
                                  const Divider(color: Colors.white10, height: 1),
                                  Row(
                                    mainAxisAlignment: MainAxisAlignment.end,
                                    children: [
                                      TextButton.icon(
                                        onPressed: () => _openRuleConfigDialog(rule),
                                        icon: const Icon(Icons.tune, size: 16, color: Color(0xFFC084FC)),
                                        label: const Text('CONFIGURAR', style: TextStyle(color: Color(0xFFC084FC), fontSize: 11.5, fontWeight: FontWeight.bold)),
                                      ),
                                      const SizedBox(width: 4),
                                      TextButton.icon(
                                        onPressed: () {
                                          setState(() => currentMap.rules.remove(rule));
                                          _saveMaps();
                                        },
                                        icon: const Icon(Icons.delete_outline, size: 16, color: Neon.red),
                                        label: const Text('EXCLUIR', style: TextStyle(color: Neon.red, fontSize: 11.5, fontWeight: FontWeight.bold)),
                                      ),
                                    ],
                                  ),
                                ],
                              ),
                            );
                          }

                          // Modo Paisagem / Tela Larga (>= 460): layout horizontal como na Imagem 1
                          return Container(
                            margin: const EdgeInsets.only(bottom: 8),
                            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                            decoration: BoxDecoration(
                              color: Neon.surface,
                              borderRadius: BorderRadius.circular(10),
                              border: Border.all(
                                color: hasCondition ? Neon.cyan.withValues(alpha: 0.5) : Colors.white12,
                              ),
                            ),
                            child: Row(
                              children: [
                                Container(
                                  padding: const EdgeInsets.all(6),
                                  decoration: BoxDecoration(
                                    color: hasCondition
                                        ? Neon.cyan.withValues(alpha: 0.2)
                                        : const Color(0xFF7C3AED).withValues(alpha: 0.25),
                                    shape: BoxShape.circle,
                                  ),
                                  child: Icon(
                                    hasCondition ? Icons.filter_alt_outlined : Icons.block,
                                    size: 16,
                                    color: hasCondition ? Neon.cyan : const Color(0xFFC084FC),
                                  ),
                                ),
                                const SizedBox(width: 10),
                                Expanded(
                                  child: Column(
                                    crossAxisAlignment: CrossAxisAlignment.start,
                                    children: [
                                      Wrap(
                                        crossAxisAlignment: WrapCrossAlignment.center,
                                        spacing: 6,
                                        runSpacing: 4,
                                        children: [
                                          Text(
                                            rule.street,
                                            style: const TextStyle(color: Colors.white, fontSize: 13.5, fontWeight: FontWeight.w700),
                                          ),
                                          if (rule.city != null && rule.city!.isNotEmpty)
                                            Container(
                                              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1.5),
                                              decoration: BoxDecoration(
                                                color: const Color(0xFF15803D).withValues(alpha: 0.25),
                                                borderRadius: BorderRadius.circular(4),
                                                border: Border.all(color: const Color(0xFF86EFAC)),
                                              ),
                                              child: Text(
                                                '& ${rule.city}',
                                                style: const TextStyle(color: Color(0xFF86EFAC), fontSize: 10.5, fontWeight: FontWeight.bold),
                                              ),
                                            ),
                                          if (rule.matchType == 'exact')
                                            Container(
                                              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1.5),
                                              decoration: BoxDecoration(
                                                color: const Color(0xFF7C3AED).withValues(alpha: 0.25),
                                                borderRadius: BorderRadius.circular(4),
                                                border: Border.all(color: const Color(0xFFC084FC)),
                                              ),
                                              child: const Text(
                                                'Exato',
                                                style: TextStyle(color: Color(0xFFC084FC), fontSize: 10.5, fontWeight: FontWeight.bold),
                                              ),
                                            ),
                                        ],
                                      ),
                                      const SizedBox(height: 2),
                                      if (!hasCondition)
                                        const Text(
                                          'Bloqueado em toda a rua (todos os números)',
                                          style: TextStyle(color: Neon.textDim, fontSize: 11),
                                        )
                                      else
                                        Text(
                                          'Bloqueado se nº ${rule.operator} ${rule.number}',
                                          style: const TextStyle(color: Neon.cyan, fontSize: 11, fontWeight: FontWeight.bold),
                                        ),
                                    ],
                                  ),
                                ),
                                IconButton(
                                  icon: const Icon(Icons.tune, size: 18, color: Color(0xFFC084FC)),
                                  tooltip: 'Configurar logradouro e números',
                                  onPressed: () => _openRuleConfigDialog(rule),
                                ),
                                IconButton(
                                  icon: const Icon(Icons.delete_outline, size: 18, color: Neon.red),
                                  tooltip: 'Remover logradouro',
                                  onPressed: () {
                                    setState(() => currentMap.rules.remove(rule));
                                    _saveMaps();
                                  },
                                ),
                              ],
                            ),
                          );
                        },
                      );
                    }).toList(),
                  ),
                const SizedBox(height: 18),

                // --- SIMULADOR DE TESTE DE ENDEREÇO ---
                Container(
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    color: Neon.surface,
                    borderRadius: BorderRadius.circular(10),
                    border: Border.all(color: Colors.white12),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      const Text(
                        'Simulador de Leitura do Card (com números):',
                        style: TextStyle(color: Colors.white, fontSize: 12.5, fontWeight: FontWeight.bold),
                      ),
                      const SizedBox(height: 6),
                      Row(
                        children: [
                          Expanded(
                            child: TextField(
                              controller: _testAddressController,
                              style: const TextStyle(color: Colors.white, fontSize: 12),
                              onSubmitted: _testAddressLocally,
                              decoration: InputDecoration(
                                hintText: 'Ex: Rua Flor de Oliveira, 150 ou 450...',
                                hintStyle: const TextStyle(color: Colors.white30, fontSize: 11),
                                filled: true,
                                fillColor: Neon.surfaceHi,
                                isDense: true,
                                contentPadding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                                border: OutlineInputBorder(
                                  borderRadius: BorderRadius.circular(8),
                                  borderSide: BorderSide.none,
                                ),
                              ),
                            ),
                          ),
                          const SizedBox(width: 8),
                          ElevatedButton(
                            onPressed: () => _testAddressLocally(_testAddressController.text),
                            style: ElevatedButton.styleFrom(
                              backgroundColor: const Color(0xFF7C3AED),
                              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                            ),
                            child: const Text('TESTAR', style: TextStyle(color: Colors.white, fontSize: 11, fontWeight: FontWeight.bold)),
                          ),
                        ],
                      ),
                      if (_testResult != null) ...[
                        const SizedBox(height: 8),
                        Text(
                          _testResult!,
                          style: TextStyle(
                            color: _testResult!.startsWith('🟣') ? const Color(0xFFC084FC) : const Color(0xFF86EFAC),
                            fontSize: 12,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
                const SizedBox(height: 14),

                // Botão de Excluir este Mapa (se houver mais de 1)
                if (_maps.length > 1)
                  Align(
                    alignment: Alignment.centerRight,
                    child: TextButton.icon(
                      onPressed: _deleteCurrentMap,
                      icon: const Icon(Icons.delete_outline, size: 16, color: Neon.red),
                      label: const Text('Excluir este mapa', style: TextStyle(color: Neon.red, fontSize: 12)),
                    ),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildMapWidget(ZoneMap currentMap, LatLng mapCenter, {required bool isFullscreen}) {
    return Container(
      height: isFullscreen ? null : 340,
      decoration: BoxDecoration(
        borderRadius: isFullscreen ? BorderRadius.zero : BorderRadius.circular(12),
        border: isFullscreen ? null : Border.all(color: const Color(0xFF15803D), width: 2),
      ),
      clipBehavior: Clip.antiAlias,
      child: Stack(
        children: [
          // 1. Imagem de Alta Resolução das Ruas no Fundo (Garantia de visualização off-line das vias)
          Positioned.fill(
            child: Image.asset(
              'assets/images/map_sample.jpg',
              fit: BoxFit.cover,
            ),
          ),

          // 2. FlutterMap com camadas interativas e georreferenciamento
          FlutterMap(
            mapController: _mapController,
            options: MapOptions(
              initialCenter: mapCenter,
              initialZoom: 15.0,
              minZoom: 4,
              maxZoom: 19,
              backgroundColor: Colors.transparent,
              interactionOptions: InteractionOptions(
                flags: _draggingPointIndex != null
                    ? InteractiveFlag.none
                    : (_isDrawingMode
                        ? (InteractiveFlag.pinchZoom | InteractiveFlag.doubleTapZoom)
                        : InteractiveFlag.all),
              ),
              onTap: (tapPosition, point) {
                if (_isDrawingMode && _draggingPointIndex == null) {
                  setState(() {
                    currentMap.polygonPoints.add(point);
                  });
                  _saveMaps();
                } else if (!isFullscreen && _draggingPointIndex == null) {
                  // Ao clicar no mapa fora do modo desenhar, expande para tela cheia!
                  setState(() => _isFullscreen = true);
                }
              },
            ),
            children: [
              OverlayImageLayer(
                overlayImages: [
                  OverlayImage(
                    bounds: LatLngBounds(
                      const LatLng(-23.4580, -46.5290),
                      const LatLng(-23.4360, -46.5090),
                    ),
                    imageProvider: const AssetImage('assets/images/map_sample.jpg'),
                    opacity: 0.90,
                  ),
                ],
              ),
              TileLayer(
                urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
                userAgentPackageName: 'ai.gcodeflow.copilot',
              ),
              if (currentMap.polygonPoints.length >= 3)
                PolygonLayer(
                  polygons: [
                    Polygon(
                      points: currentMap.polygonPoints,
                      color: const Color(0xFF15803D).withValues(alpha: 0.35),
                      borderColor: const Color(0xFF15803D),
                      borderStrokeWidth: 3.5,
                    ),
                  ],
                ),
              if (_isDrawingMode && currentMap.polygonPoints.length >= 2)
                PolylineLayer(
                  polylines: [
                    Polyline(
                      points: [...currentMap.polygonPoints, currentMap.polygonPoints.first],
                      color: const Color(0xFF22C55E),
                      strokeWidth: 3.0,
                    ),
                  ],
                ),
              MarkerLayer(
                markers: [
                  for (int i = 0; i < currentMap.polygonPoints.length; i++)
                    Marker(
                      point: currentMap.polygonPoints[i],
                      width: 44,
                      height: 44,
                      child: GestureDetector(
                        behavior: HitTestBehavior.opaque,
                        onPanStart: (details) {
                          setState(() {
                            _draggingPointIndex = i;
                          });
                        },
                        onPanUpdate: (details) {
                          final camera = _mapController.camera;
                          final currentScreen = camera.latLngToScreenOffset(currentMap.polygonPoints[i]);
                          final newScreen = currentScreen + details.delta;
                          final newLatLng = camera.screenOffsetToLatLng(newScreen);
                          setState(() {
                            currentMap.polygonPoints[i] = newLatLng;
                          });
                        },
                        onPanEnd: (details) {
                          setState(() {
                            _draggingPointIndex = null;
                          });
                          _saveMaps();
                        },
                        onPanCancel: () {
                          setState(() {
                            _draggingPointIndex = null;
                          });
                        },
                        onLongPress: () {
                          if (currentMap.polygonPoints.length > 3) {
                            showDialog(
                              context: context,
                              builder: (ctx) => AlertDialog(
                                backgroundColor: Neon.surfaceHi,
                                title: Text('Remover Ponto ${i + 1}?', style: const TextStyle(color: Colors.white, fontWeight: FontWeight.bold)),
                                content: const Text('Deseja excluir este ponto do contorno?', style: TextStyle(color: Neon.textDim)),
                                actions: [
                                  TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('CANCELAR', style: TextStyle(color: Neon.textDim))),
                                  ElevatedButton(
                                    onPressed: () {
                                      Navigator.pop(ctx);
                                      setState(() {
                                        currentMap.polygonPoints.removeAt(i);
                                      });
                                      _saveMaps();
                                    },
                                    style: ElevatedButton.styleFrom(backgroundColor: Neon.red),
                                    child: const Text('REMOVER', style: TextStyle(color: Colors.white, fontWeight: FontWeight.bold)),
                                  ),
                                ],
                              ),
                            );
                          }
                        },
                        child: Center(
                          child: AnimatedContainer(
                            duration: const Duration(milliseconds: 150),
                            width: _draggingPointIndex == i ? 36 : 28,
                            height: _draggingPointIndex == i ? 36 : 28,
                            decoration: BoxDecoration(
                              color: _draggingPointIndex == i
                                  ? Neon.cyan
                                  : (i == 0 ? Colors.amber : const Color(0xFF22C55E)),
                              shape: BoxShape.circle,
                              border: Border.all(
                                color: Colors.white,
                                width: _draggingPointIndex == i ? 3 : 2,
                              ),
                              boxShadow: [
                                BoxShadow(
                                  color: _draggingPointIndex == i ? Neon.cyan.withValues(alpha: 0.9) : Colors.black54,
                                  blurRadius: _draggingPointIndex == i ? 10 : 4,
                                  spreadRadius: _draggingPointIndex == i ? 2 : 0,
                                ),
                              ],
                            ),
                            child: Center(
                              child: Text(
                                '${i + 1}',
                                style: const TextStyle(
                                  color: Colors.black,
                                  fontSize: 11,
                                  fontWeight: FontWeight.w900,
                                ),
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),
                ],
              ),
            ],
          ),

          // Barra Flutuante de Ferramentas sobre o Mapa
          Positioned(
            top: 10,
            right: 10,
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 4),
              decoration: BoxDecoration(
                color: Colors.black.withValues(alpha: 0.8),
                borderRadius: BorderRadius.circular(10),
                border: Border.all(color: Colors.white24),
              ),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  // Alternador de Modo Desenhar
                  InkWell(
                    onTap: () => setState(() => _isDrawingMode = !_isDrawingMode),
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
                      decoration: BoxDecoration(
                        color: _isDrawingMode ? const Color(0xFF15803D) : Colors.transparent,
                        borderRadius: BorderRadius.circular(6),
                      ),
                      child: Row(
                        children: [
                          Icon(_isDrawingMode ? Icons.edit : Icons.pan_tool, color: Colors.white, size: 16),
                          const SizedBox(width: 4),
                          Text(
                            _isDrawingMode ? 'Desenhar: ON' : 'Mover',
                            style: const TextStyle(color: Colors.white, fontSize: 11, fontWeight: FontWeight.bold),
                          ),
                        ],
                      ),
                    ),
                  ),
                  const SizedBox(width: 6),

                  // Desfazer Último Ponto
                  if (currentMap.polygonPoints.isNotEmpty) ...[
                    IconButton(
                      icon: const Icon(Icons.undo, color: Colors.white70, size: 18),
                      tooltip: 'Desfazer último ponto',
                      padding: EdgeInsets.zero,
                      constraints: const BoxConstraints(minWidth: 30, minHeight: 30),
                      onPressed: () {
                        setState(() => currentMap.polygonPoints.removeLast());
                        _saveMaps();
                      },
                    ),
                    IconButton(
                      icon: const Icon(Icons.delete_outline, color: Neon.red, size: 18),
                      tooltip: 'Limpar contorno',
                      padding: EdgeInsets.zero,
                      constraints: const BoxConstraints(minWidth: 30, minHeight: 30),
                      onPressed: () {
                        setState(() => currentMap.polygonPoints.clear());
                        _saveMaps();
                      },
                    ),
                  ],

                  // Centralizar
                  IconButton(
                    icon: const Icon(Icons.my_location, color: Neon.cyan, size: 18),
                    tooltip: 'Centralizar contorno',
                    padding: EdgeInsets.zero,
                    constraints: const BoxConstraints(minWidth: 30, minHeight: 30),
                    onPressed: () {
                      _mapController.move(mapCenter, 15.0);
                    },
                  ),

                  // Alternar Tela Cheia
                  IconButton(
                    icon: Icon(
                      isFullscreen ? Icons.fullscreen_exit : Icons.fullscreen,
                      color: const Color(0xFFC084FC),
                      size: 20,
                    ),
                    tooltip: isFullscreen ? 'Voltar à janela' : 'Tela cheia',
                    padding: EdgeInsets.zero,
                    constraints: const BoxConstraints(minWidth: 30, minHeight: 30),
                    onPressed: () {
                      setState(() => _isFullscreen = !isFullscreen);
                    },
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _mapTabChip({
    required ZoneMap map,
    required bool isSelected,
    required VoidCallback onTap,
  }) {
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(20),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
        decoration: BoxDecoration(
          color: isSelected ? const Color(0xFF7C3AED) : Neon.surfaceHi,
          borderRadius: BorderRadius.circular(20),
          border: Border.all(
            color: isSelected ? const Color(0xFFC084FC) : (map.enabled ? Neon.lime.withValues(alpha: 0.3) : Colors.white12),
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 8,
              height: 8,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: map.enabled ? Neon.lime : Neon.textDim,
              ),
            ),
            const SizedBox(width: 8),
            Text(
              map.name,
              style: TextStyle(
                color: isSelected ? Colors.white : Colors.white70,
                fontWeight: isSelected ? FontWeight.w900 : FontWeight.w600,
                fontSize: 13,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
