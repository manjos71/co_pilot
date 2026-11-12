import 'dart:convert';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../theme.dart';

/// Painel de endereços (embarque, paradas, destino) com envio ao GPS do outro aparelho
/// (celular na multimídia / Android Auto) ou abertura local. Os endereços ficam salvos.
class GpsAddressesSheet extends StatefulWidget {
  const GpsAddressesSheet({super.key, required this.settings});

  final AppSettings settings;

  static Future<void> show(BuildContext context, AppSettings settings) {
    return showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: Neon.surface,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(18))),
      builder: (_) => GpsAddressesSheet(settings: settings),
    );
  }

  @override
  State<GpsAddressesSheet> createState() => _GpsAddressesSheetState();
}

class _GpsAddressesSheetState extends State<GpsAddressesSheet> {
  late AppSettings _s;
  final _pickup = TextEditingController();
  final _dropoff = TextEditingController();
  final List<TextEditingController> _stops = [];
  String? _busy; // endereço sendo enviado

  @override
  void initState() {
    super.initState();
    _s = widget.settings;
    try {
      final m = jsonDecode(_s.gpsAddressesJson ?? '{}') as Map<String, dynamic>;
      _pickup.text = (m['pickup'] as String?) ?? '';
      _dropoff.text = (m['dropoff'] as String?) ?? '';
      for (final s in (m['stops'] as List<dynamic>?) ?? const []) {
        _stops.add(TextEditingController(text: s.toString()));
      }
    } catch (_) {}
  }

  @override
  void dispose() {
    for (final c in [_pickup, _dropoff, ..._stops]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _save() async {
    final json = jsonEncode({
      'pickup': _pickup.text.trim(),
      'dropoff': _dropoff.text.trim(),
      'stops': _stops.map((c) => c.text.trim()).where((t) => t.isNotEmpty).toList(),
    });
    _s = _s.copyWith(gpsAddressesJson: json);
    await Native.saveSettings(_s);
  }

  Future<void> _send(String address, {required bool toPeer}) async {
    final a = address.trim();
    if (a.isEmpty) return;
    await _save();
    setState(() => _busy = a);
    String msg;
    bool ok;
    if (toPeer) {
      final r = await Native.linkSend('navigate', a);
      ok = r.success;
      msg = r.message;
    } else {
      ok = await Native.openLocal('navigate', a);
      msg = ok ? 'GPS aberto neste aparelho' : 'Não foi possível abrir o GPS';
    }
    if (!mounted) return;
    setState(() => _busy = null);
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(msg), backgroundColor: ok ? const Color(0xFF15803D) : Neon.red),
    );
  }

  Widget _row(String label, IconData icon, Color color, TextEditingController c, {VoidCallback? onRemove}) {
    final sending = _busy != null && _busy == c.text.trim();
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Row(
        children: [
          Icon(icon, color: color, size: 20),
          const SizedBox(width: 8),
          Expanded(
            child: TextField(
              controller: c,
              style: const TextStyle(color: Colors.white, fontSize: 14),
              decoration: InputDecoration(
                labelText: label,
                isDense: true,
                filled: true,
                fillColor: Neon.surfaceHi,
                labelStyle: const TextStyle(color: Neon.textDim, fontSize: 12),
                border: OutlineInputBorder(borderRadius: BorderRadius.circular(10), borderSide: BorderSide.none),
                suffixIcon: onRemove != null
                    ? IconButton(icon: const Icon(Icons.close_rounded, size: 18, color: Neon.textDim), onPressed: onRemove)
                    : null,
              ),
              onChanged: (_) => _save(),
            ),
          ),
          const SizedBox(width: 6),
          if (sending)
            const SizedBox(width: 40, height: 40, child: Padding(padding: EdgeInsets.all(10), child: CircularProgressIndicator(strokeWidth: 2)))
          else ...[
            IconButton(
              tooltip: 'Enviar ao GPS do celular (Android Auto)',
              icon: const Icon(Icons.send_to_mobile_rounded, color: Neon.lime),
              onPressed: () => _send(c.text, toPeer: true),
            ),
            IconButton(
              tooltip: 'Abrir GPS neste aparelho',
              icon: const Icon(Icons.navigation_rounded, color: Neon.cyan),
              onPressed: () => _send(c.text, toPeer: false),
            ),
          ],
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final gpsName = _s.gpsApp == 'waze' ? 'Waze' : 'Google Maps';
    return Padding(
      padding: EdgeInsets.fromLTRB(16, 14, 8, MediaQuery.of(context).viewInsets.bottom + 16),
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                const Icon(Icons.alt_route_rounded, color: Neon.lime),
                const SizedBox(width: 8),
                const Expanded(
                  child: Text('Endereços para o GPS',
                      style: TextStyle(color: Colors.white, fontSize: 16, fontWeight: FontWeight.w900)),
                ),
                IconButton(icon: const Icon(Icons.close_rounded, color: Neon.textDim), onPressed: () => Navigator.pop(context)),
              ],
            ),
            Text('➤ envia ao $gpsName do celular ligado (multimídia / Android Auto)  •  ⬈ abre aqui',
                style: const TextStyle(color: Neon.textDim, fontSize: 11.5)),
            const SizedBox(height: 12),
            _row('Embarque', Icons.trip_origin_rounded, Neon.cyan, _pickup),
            for (var i = 0; i < _stops.length; i++)
              _row('Parada ${i + 1}', Icons.more_vert_rounded, Neon.amber, _stops[i], onRemove: () {
                setState(() => _stops.removeAt(i).dispose());
                _save();
              }),
            _row('Destino', Icons.flag_rounded, Neon.magenta, _dropoff),
            TextButton.icon(
              onPressed: () => setState(() => _stops.add(TextEditingController())),
              icon: const Icon(Icons.add_location_alt_rounded),
              label: const Text('Adicionar parada'),
            ),
          ],
        ),
      ),
    );
  }
}
