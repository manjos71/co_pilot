import 'dart:convert';
import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../theme.dart';

enum ChartKind { line, bar }

class ChartPoint {
  const ChartPoint(this.x, this.y, {this.label});
  final double x; // linha: minutos desde 00:00; barras: índice da categoria
  final double y;
  final String? label;
}

/// Faixa sombreada no eixo x (minutos desde 00:00): ex. pausa do motorista.
class ChartBand {
  const ChartBand(this.startMin, this.endMin, this.label);
  final double startMin;
  final double endMin;
  final String label;
}

class ChartSeries {
  ChartSeries(this.name, this.points, {this.dashed = false, this.colorIndex, this.labelLastOnly = false});
  final String name;
  final List<ChartPoint> points;

  /// Linha tracejada (ex.: projeção do mês).
  final bool dashed;

  /// Cor da paleta (null = a da posição da série).
  final int? colorIndex;

  /// Escreve o valor só no último ponto (séries que acompanham outra, para não embolar os números).
  final bool labelLastOnly;
}

/// Especificação de gráfico. Vem do app (ex.: R$/h da jornada) ou da IA, num bloco ```grafico {json}```:
/// {"titulo":"…","tipo":"linha"|"barras","x":{"rotulo":"Horário","inicio":"05:30","fim":"15:30","passoMin":30},
///  "y":{"rotulo":"R$/h","passo":5,"min":0},"categorias":["Uber","99"],
///  "series":[{"nome":"…","pontos":[["06:15",42.3],["07:10",48]]}],"pausas":[["10:06","12:30"]]}
class ChartSpec {
  ChartSpec({
    required this.title,
    required this.kind,
    required this.xLabel,
    required this.yLabel,
    required this.series,
    this.xStartMin = 0,
    this.xEndMin = 0,
    this.xStepMin = 30,
    this.yStep = 5,
    this.yMin,
    this.categories = const [],
    this.bands = const [],
    this.xTickLabels = const [],
    this.valueDecimals = 0,
  });

  final String title;
  final ChartKind kind;
  final String xLabel;
  final String yLabel;
  final double xStartMin;
  final double xEndMin;
  final double xStepMin;
  final double yStep;
  final double? yMin;
  final List<String> categories;
  final List<ChartSeries> series;
  /// Pausas (ou outros intervalos) sombreadas no gráfico de linha.
  final List<ChartBand> bands;

  /// Linha sem horário no eixo x (ex.: abastecimentos): rótulo de cada marca, na ordem (x = 0, 1, 2…).
  final List<String> xTickLabels;

  /// Casas decimais do valor escrito sobre cada ponto da linha.
  final int valueDecimals;

  static double? _minutes(dynamic v) {
    if (v is num) return v.toDouble();
    if (v is String) {
      final m = RegExp(r'^(\d{1,2})[:h](\d{2})').firstMatch(v.trim());
      if (m != null) return int.parse(m.group(1)!) * 60.0 + int.parse(m.group(2)!);
      return double.tryParse(v.replaceAll(',', '.'));
    }
    return null;
  }

  static double? _num(dynamic v) => v is num ? v.toDouble() : (v is String ? double.tryParse(v.replaceAll(',', '.')) : null);

  /// Lê o JSON que a IA mandou. Retorna null se não der para desenhar.
  static ChartSpec? fromJson(String raw) {
    try {
      final j = jsonDecode(raw) as Map<String, dynamic>;
      final isBar = (j['tipo'] ?? '').toString().toLowerCase().startsWith('barra');
      final x = (j['x'] as Map?)?.cast<String, dynamic>() ?? {};
      final y = (j['y'] as Map?)?.cast<String, dynamic>() ?? {};
      final cats = ((j['categorias'] as List?) ?? []).map((e) => e.toString()).toList();
      final series = <ChartSeries>[];
      for (final s in (j['series'] as List? ?? [])) {
        final m = (s as Map).cast<String, dynamic>();
        final pts = <ChartPoint>[];
        for (final p in (m['pontos'] as List? ?? [])) {
          if (p is! List || p.length < 2) continue;
          final yv = _num(p[1]);
          if (yv == null) continue;
          if (isBar) {
            final label = p[0].toString();
            var idx = cats.indexOf(label);
            if (idx < 0) {
              cats.add(label);
              idx = cats.length - 1;
            }
            pts.add(ChartPoint(idx.toDouble(), yv, label: label));
          } else {
            final xv = _minutes(p[0]);
            if (xv != null) pts.add(ChartPoint(xv, yv));
          }
        }
        if (pts.isNotEmpty) series.add(ChartSeries((m['nome'] ?? '').toString(), pts));
      }
      if (series.isEmpty) return null;
      final bands = <ChartBand>[];
      for (final b in (j['pausas'] as List? ?? [])) {
        if (b is! List || b.length < 2) continue;
        final a = _minutes(b[0]), z = _minutes(b[1]);
        if (a != null && z != null && z > a) bands.add(ChartBand(a, z, b.length > 2 ? b[2].toString() : 'pausa'));
      }
      final allX = series.expand((s) => s.points).map((p) => p.x);
      final step = _num(x['passoMin']) ?? 30;
      double start = _minutes(x['inicio']) ?? allX.reduce(math.min);
      double end = _minutes(x['fim']) ?? allX.reduce(math.max);
      start = (start / step).floorToDouble() * step;
      end = math.max(start + step, (end / step).ceilToDouble() * step);
      return ChartSpec(
        title: (j['titulo'] ?? '').toString(),
        kind: isBar ? ChartKind.bar : ChartKind.line,
        xLabel: (x['rotulo'] ?? '').toString(),
        yLabel: (y['rotulo'] ?? '').toString(),
        xStartMin: start,
        xEndMin: end,
        xStepMin: step,
        yStep: _num(y['passo']) ?? 5,
        yMin: _num(y['min']),
        categories: cats,
        series: series,
        bands: bands,
      );
    } catch (_) {
      return null;
    }
  }
}

List<Color> get _palette => [const Color(0xFFC1F11D), const Color(0xFF38BDF8), const Color(0xFFF59E0B), Neon.purple, const Color(0xFFEF4444)];

/// Gráfico desenhado na conversa do Assistente. Rola na horizontal quando há muitos intervalos no eixo x.
class ChartView extends StatelessWidget {
  const ChartView({super.key, required this.spec});
  final ChartSpec spec;

  @override
  Widget build(BuildContext context) {
    final ticks = spec.kind == ChartKind.bar
        ? spec.categories.length
        : ((spec.xEndMin - spec.xStartMin) / spec.xStepMin).round();
    return LayoutBuilder(builder: (ctx, c) {
      final width = math.max(c.maxWidth, 56.0 + ticks * 38.0);
      return Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (spec.title.isNotEmpty)
            Padding(
              padding: const EdgeInsets.only(bottom: 6),
              child: Text(spec.title, style: TextStyle(color: Neon.white, fontWeight: FontWeight.w800, fontSize: 13)),
            ),
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: SizedBox(width: width, height: 240, child: CustomPaint(painter: _ChartPainter(spec))),
          ),
          if (spec.series.length > 1 || spec.series.first.name.isNotEmpty)
            Wrap(spacing: 12, children: [
              for (var i = 0; i < spec.series.length; i++)
                Row(mainAxisSize: MainAxisSize.min, children: [
                  Container(width: 10, height: 10, color: _palette[(spec.series[i].colorIndex ?? i) % _palette.length]),
                  const SizedBox(width: 4),
                  Flexible(child: Text(spec.series[i].name, style: TextStyle(color: Neon.white70, fontSize: 11))),
                ]),
            ]),
        ],
      );
    });
  }
}

class _ChartPainter extends CustomPainter {
  _ChartPainter(this.spec);
  final ChartSpec spec;

  String _hhmm(double m) {
    final t = m.round();
    return '${(t ~/ 60 % 24).toString().padLeft(2, '0')}:${(t % 60).toString().padLeft(2, '0')}';
  }

  void _text(Canvas c, String s, Offset at, {double size = 10, Color? color, bool center = false, bool right = false}) {
    final tp = TextPainter(
      text: TextSpan(text: s, style: TextStyle(color: color ?? Neon.white60, fontSize: size)),
      textDirection: TextDirection.ltr,
    )..layout();
    var o = at;
    if (center) o = Offset(at.dx - tp.width / 2, at.dy);
    if (right) o = Offset(at.dx - tp.width, at.dy - tp.height / 2);
    tp.paint(c, o);
  }

  @override
  void paint(Canvas canvas, Size size) {
    const left = 48.0, right = 12.0, top = 14.0, bottom = 36.0;
    final w = size.width - left - right, h = size.height - top - bottom;
    final ys = spec.series.expand((s) => s.points).map((p) => p.y).toList();
    final step = spec.yStep <= 0 ? 5.0 : spec.yStep;
    final yMin = spec.yMin ?? math.min(0.0, (ys.reduce(math.min) / step).floorToDouble() * step);
    var yMax = (ys.reduce(math.max) / step).ceilToDouble() * step;
    if (yMax <= yMin) yMax = yMin + step;
    final ySteps = ((yMax - yMin) / step).round();
    final yLabelEvery = math.max(1, (ySteps / 12).ceil());
    double py(double v) => top + h - (v - yMin) / (yMax - yMin) * h;

    final grid = Paint()..color = Neon.white12..strokeWidth = 1;
    final axis = Paint()..color = Neon.white38..strokeWidth = 1.2;
    for (var i = 0; i <= ySteps; i++) {
      final v = yMin + i * step;
      final y = py(v);
      canvas.drawLine(Offset(left, y), Offset(left + w, y), grid);
      if (i % yLabelEvery == 0) _text(canvas, v.toStringAsFixed(v % 1 == 0 ? 0 : 1), Offset(left - 4, y), right: true);
    }
    canvas.drawLine(Offset(left, top), Offset(left, top + h), axis);
    canvas.drawLine(Offset(left, top + h), Offset(left + w, top + h), axis);
    _text(canvas, spec.yLabel, const Offset(2, 0), size: 10, color: Neon.white70);
    _text(canvas, spec.xLabel, Offset(left + w / 2, size.height - 12), size: 10, color: Neon.white70, center: true);

    if (spec.kind == ChartKind.bar) {
      final n = math.max(1, spec.categories.length);
      final slot = w / n;
      final sCount = spec.series.length;
      for (var ci = 0; ci < n; ci++) {
        _text(canvas, spec.categories[ci], Offset(left + slot * (ci + 0.5), top + h + 4), center: true);
        for (var si = 0; si < sCount; si++) {
          final p = spec.series[si].points.where((p) => p.x.round() == ci).toList();
          if (p.isEmpty) continue;
          final bw = slot * 0.7 / sCount;
          final x0 = left + slot * ci + slot * 0.15 + bw * si;
          final rect = Rect.fromLTRB(x0, py(p.first.y), x0 + bw, py(math.max(yMin, 0)));
          canvas.drawRect(rect, Paint()..color = _palette[si % _palette.length]);
          _text(canvas, p.first.y.toStringAsFixed(p.first.y % 1 == 0 ? 0 : 2), Offset(x0 + bw / 2, rect.top - 13), center: true, color: Neon.white);
        }
      }
      return;
    }

    final span = math.max(1.0, spec.xEndMin - spec.xStartMin);
    double px(double m) => left + (m - spec.xStartMin) / span * w;
    // Pausas: faixas sombreadas com o rótulo e a duração (antes da grade, para ficar por baixo das linhas)
    for (final b in spec.bands) {
      final x0 = px(math.max(b.startMin, spec.xStartMin)), x1 = px(math.min(b.endMin, spec.xEndMin));
      if (x1 <= x0) continue;
      canvas.drawRect(Rect.fromLTRB(x0, top, x1, top + h), Paint()..color = const Color(0x33F59E0B));
      final mins = (b.endMin - b.startMin).round();
      final dur = mins >= 60 ? '${mins ~/ 60}h${(mins % 60).toString().padLeft(2, '0')}' : '${mins}min';
      if (x1 - x0 > 24) {
        _text(canvas, b.label, Offset((x0 + x1) / 2, top + 2), center: true, color: const Color(0xFFF59E0B), size: 10);
        _text(canvas, dur, Offset((x0 + x1) / 2, top + 14), center: true, color: const Color(0xFFF59E0B), size: 9.5);
      }
    }
    final xTicks = (span / spec.xStepMin).round();
    final xLabelEvery = math.max(1, (xTicks / (w / 38)).ceil());
    for (var i = 0; i <= xTicks; i++) {
      final m = spec.xStartMin + i * spec.xStepMin;
      final x = px(m);
      canvas.drawLine(Offset(x, top), Offset(x, top + h), grid);
      final xl = spec.xTickLabels.isEmpty ? _hhmm(m) : (i < spec.xTickLabels.length ? spec.xTickLabels[i] : '');
      if (i % xLabelEvery == 0) _text(canvas, xl, Offset(x, top + h + 4), center: true);
    }
    for (var si = 0; si < spec.series.length; si++) {
      final series = spec.series[si];
      final color = _palette[(series.colorIndex ?? si) % _palette.length];
      final pts = [...series.points]..sort((a, b) => a.x.compareTo(b.x));
      final line = Paint()
        ..color = color
        ..strokeWidth = 2.4
        ..style = PaintingStyle.stroke;
      final path = Path();
      for (var i = 0; i < pts.length; i++) {
        final o = Offset(px(pts[i].x), py(pts[i].y));
        i == 0 ? path.moveTo(o.dx, o.dy) : path.lineTo(o.dx, o.dy);
      }
      if (series.dashed) {
        for (final m in path.computeMetrics()) {
          for (var d = 0.0; d < m.length; d += 12) {
            canvas.drawPath(m.extractPath(d, math.min(d + 7, m.length)), line);
          }
        }
      } else {
        canvas.drawPath(path, line);
      }
      for (final p in pts) {
        final o = Offset(px(p.x), py(p.y));
        if (series.labelLastOnly && !identical(p, pts.last)) {
          canvas.drawCircle(o, 2.5, Paint()..color = color);
          continue;
        }
        canvas.drawCircle(o, 3.5, Paint()..color = color);
        _text(canvas, p.y.toStringAsFixed(spec.valueDecimals).replaceAll('.', spec.valueDecimals > 0 ? ',' : '.'),
            Offset(o.dx, o.dy - 15), center: true, color: Neon.white, size: 9.5);
      }
    }
  }

  @override
  bool shouldRepaint(covariant _ChartPainter old) => true; // cores mudam com o tema
}
