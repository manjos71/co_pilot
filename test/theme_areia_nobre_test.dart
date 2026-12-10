import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/theme.dart';

/// Contraste WCAG entre duas cores.
double _contrast(Color a, Color b) {
  double lum(Color c) {
    double lin(double v) => v <= 0.03928 ? v / 12.92 : math.pow((v + 0.055) / 1.055, 2.4).toDouble();
    return 0.2126 * lin(c.r) + 0.7152 * lin(c.g) + 0.0722 * lin(c.b);
  }

  final la = lum(a), lb = lum(b);
  return (math.max(la, lb) + 0.05) / (math.min(la, lb) + 0.05);
}

void main() {
  test('Areia Nobre aparece na lista de temas com nome e descrição', () {
    expect(AppTheme.values, contains(AppTheme.areiaNobre));
    expect(AppTheme.areiaNobre.label, 'Areia Nobre');
    expect(AppThemeInfo.parse('areiaNobre'), AppTheme.areiaNobre);
  });

  test('Areia Nobre: cores legíveis (>= 4,5:1) nos cartões e texto branco legível sobre os destaques', () {
    const p = Palette.areiaNobre;
    for (final c in [p.cyan, p.magenta, p.lime, p.amber, p.red, p.text, p.textDim]) {
      expect(_contrast(c, p.surface), greaterThanOrEqualTo(4.5), reason: '$c sobre o cartão');
    }
    for (final c in [p.cyan, p.magenta, p.lime, p.amber, p.red]) {
      expect(_contrast(Colors.white, c), greaterThanOrEqualTo(4.5), reason: 'branco sobre $c');
    }
  });

  test('Areia Nobre troca o roxo por ameixa e usa o verde do tema no interruptor', () {
    Neon.apply(AppTheme.areiaNobre);
    expect(Neon.isLight, isTrue);
    expect(Neon.warm, isTrue);
    expect(Neon.purple, isNot(const Color(0xFFA855F7)));
    Neon.apply(AppTheme.escuro);
    expect(Neon.warm, isFalse);
  });
}
