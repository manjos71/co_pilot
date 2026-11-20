import 'package:flutter/material.dart';

/// Temas do app (escolha em Configurações → Aparência).
enum AppTheme { neon, escuro, claro, cappuccino }

extension AppThemeInfo on AppTheme {
  String get label => switch (this) {
        AppTheme.neon => 'Neon',
        AppTheme.escuro => 'Escuro',
        AppTheme.claro => 'Claro',
        AppTheme.cappuccino => 'Cappuccino',
      };
  String get hint => switch (this) {
        AppTheme.neon => 'Padrão: preto com ciano, magenta e verde-limão',
        AppTheme.escuro => 'Grafite discreto, sem brilho',
        AppTheme.claro => 'Fundo branco para o dia',
        AppTheme.cappuccino => 'Café com leite: creme, marrom e tons pastel',
      };
  static AppTheme parse(String? v) =>
      AppTheme.values.firstWhere((t) => t.name == v, orElse: () => AppTheme.neon);
}

class Palette {
  const Palette({
    required this.light,
    required this.bg,
    required this.surface,
    required this.surfaceHi,
    required this.cyan,
    required this.magenta,
    required this.lime,
    required this.amber,
    required this.red,
    required this.text,
    required this.textDim,
    required this.onAccent,
    this.glows = false,
  });
  final bool light;
  final Color bg, surface, surfaceHi, cyan, magenta, lime, amber, red, text, textDim, onAccent;
  final bool glows;

  static const neon = Palette(
    light: false,
    bg: Color(0xFF07070D),
    surface: Color(0xFF10101C),
    surfaceHi: Color(0xFF181829),
    cyan: Color(0xFF00F0FF),
    magenta: Color(0xFFFF2BD6),
    lime: Color(0xFFB6FF3B),
    amber: Color(0xFFFFC53D),
    red: Color(0xFFFF3B5C),
    text: Color(0xFFEAEAF5),
    textDim: Color(0xFF8A8AA3),
    onAccent: Color(0xFF000000),
    glows: true,
  );
  static const escuro = Palette(
    light: false,
    bg: Color(0xFF121212),
    surface: Color(0xFF1E1E1E),
    surfaceHi: Color(0xFF2B2B2B),
    cyan: Color(0xFF64B5F6),
    magenta: Color(0xFFB39DDB),
    lime: Color(0xFF81C784),
    amber: Color(0xFFFFB74D),
    red: Color(0xFFE57373),
    text: Color(0xFFE6E6E6),
    textDim: Color(0xFF9E9E9E),
    onAccent: Color(0xFF000000),
  );
  static const claro = Palette(
    light: true,
    bg: Color(0xFFF4F6F9),
    surface: Color(0xFFFFFFFF),
    surfaceHi: Color(0xFFE6EAF0),
    cyan: Color(0xFF0277BD),
    magenta: Color(0xFF8E24AA),
    lime: Color(0xFF2E7D32),
    amber: Color(0xFFB26A00),
    red: Color(0xFFC62828),
    text: Color(0xFF1C1F24),
    textDim: Color(0xFF5F6670),
    onAccent: Color(0xFFFFFFFF),
  );
  static const cappuccino = Palette(
    light: true,
    bg: Color(0xFFF3EBE1),
    surface: Color(0xFFFBF6EF),
    surfaceHi: Color(0xFFE8DCCB),
    cyan: Color(0xFF8B5E3C),
    magenta: Color(0xFF6D4C41),
    lime: Color(0xFF5F8A4A),
    amber: Color(0xFFB7832F),
    red: Color(0xFFB5523B),
    text: Color(0xFF3E2C23),
    textDim: Color(0xFF8A7566),
    onAccent: Color(0xFFFFFFFF),
  );

  static Palette of(AppTheme t) => switch (t) {
        AppTheme.neon => neon,
        AppTheme.escuro => escuro,
        AppTheme.claro => claro,
        AppTheme.cappuccino => cappuccino,
      };
}

/// Cores do tema ATUAL (o nome "Neon" ficou do tema original, hoje o padrão).
class Neon {
  static AppTheme theme = AppTheme.neon;
  static Palette _p = Palette.neon;
  static final ValueNotifier<AppTheme> notifier = ValueNotifier(AppTheme.neon);

  static void apply(AppTheme t) {
    theme = t;
    _p = Palette.of(t);
    notifier.value = t;
  }

  static bool get isLight => _p.light;
  static Color get bg => _p.bg;
  static Color get surface => _p.surface;
  static Color get surfaceHi => _p.surfaceHi;
  static Color get cyan => _p.cyan;
  static Color get magenta => _p.magenta;
  static Color get lime => _p.lime;
  static Color get amber => _p.amber;
  static Color get red => _p.red;
  static Color get text => _p.text;
  static Color get textDim => _p.textDim;

  /// Texto/ícone sobre botão ou selo na cor de destaque (preto no Neon, branco nos temas claros).
  static Color get onAccent => _p.onAccent;

  /// Verde de "aceita/ok" legível: verde-claro nos temas escuros, verde-escuro nos claros.
  static Color get okGreen => _p.light ? const Color(0xFF166534) : const Color(0xFF4ADE80);

  /// Lilás de destaque legível: claro nos temas escuros, roxo-escuro nos claros.
  static Color get lilac => theme == AppTheme.cappuccino
      ? const Color(0xFF5D4037)
      : (_p.light ? const Color(0xFF6B21A8) : const Color(0xFFC084FC));

  /// Roxo de destaque (botões, chips, gráficos). No Cappuccino vira marrom, com contraste para texto branco/escuro.
  static Color get purple => theme == AppTheme.cappuccino ? const Color(0xFF7A5238) : const Color(0xFFA855F7);
  static Color get purpleMid => theme == AppTheme.cappuccino ? const Color(0xFF7A5238) : const Color(0xFF9333EA);
  static Color get purpleDeep => theme == AppTheme.cappuccino ? const Color(0xFF6D4C41) : const Color(0xFF7C3AED);

  /// Fonte sobre fundo marrom do Cappuccino (creme).
  static const Color creamText = Color(0xFFFBF6EF);

  /// Fundo de campo de texto.
  static Color get inputFill => _p.light ? _p.surfaceHi : Colors.black26;

  /// Equivalentes de Colors.white / white70 / white12…: branco nos temas escuros, cor do texto nos claros.
  static Color get white => _p.light ? _p.text : Colors.white;
  static Color _w(int a) => _p.light ? _p.text.withAlpha(a) : Color.fromARGB(a, 255, 255, 255);
  static Color get white10 => _w(0x1A);
  static Color get white12 => _w(0x1F);
  static Color get white24 => _w(0x3D);
  static Color get white30 => _w(0x4D);
  static Color get white38 => _w(0x62);
  static Color get white60 => _w(0x99);
  static Color get white70 => _w(0xB3);

  static Color forVerdict(String verdict) {
    switch (verdict) {
      case 'ACCEPT':
        return lime;
      case 'MAYBE':
        return amber;
      default:
        return red;
    }
  }

  static String labelForVerdict(String verdict) {
    switch (verdict) {
      case 'ACCEPT':
        return 'ACEITAR';
      case 'MAYBE':
        return 'AVALIAR';
      default:
        return 'RECUSAR';
    }
  }

  static Color forSemaforo(String status) {
    switch (status.toUpperCase()) {
      case 'PURPLE':
        return const Color(0xFF9333EA); // Roxo (Local Indesejado)
      case 'BROWN':
        return const Color(0xFFD97706); // Marrom / Âmbar (Embarque Longo)
      case 'GOOD':
        return const Color(0xFF22C55E); // Verde
      case 'REGULAR':
        return const Color(0xFFF59E0B); // Amarelo
      case 'BAD':
      default:
        return const Color(0xFFEF4444); // Vermelho
    }
  }

  static Color tarjaBg(String status) {
    switch (status.toUpperCase()) {
      case 'PURPLE':
        return const Color(0xFF7C3AED); // Roxo vibrante da tarja
      case 'BROWN':
        return const Color(0xFF78350F); // Marrom intenso da tarja
      case 'GOOD':
        return const Color(0xFF15803D);
      case 'REGULAR':
        return const Color(0xFFFFCC00);
      case 'BAD':
      default:
        return const Color(0xFF991B1B);
    }
  }

  /// Cor do TEXTO do selo do semáforo: nos temas claros escurece a cor para contrastar com o fundo claro.
  static Color semaforoText(String status) {
    final c = forSemaforo(status);
    if (!_p.light) return c;
    final h = HSLColor.fromColor(c);
    return h.withLightness((h.lightness * 0.55).clamp(0.0, 0.3)).toColor();
  }

  static String labelForSemaforo(String status) {
    switch (status.toUpperCase()) {
      case 'PURPLE':
        return 'LOCAL INDESEJADO';
      case 'BROWN':
        return 'EMBARQUE LONGO';
      case 'GOOD':
        return 'BOM';
      case 'REGULAR':
        return 'ATENÇÃO';
      case 'BAD':
      default:
        return 'RUIM';
    }
  }

  static List<BoxShadow> glow(Color c, {double blur = 18, double alpha = 0.35}) => [
        BoxShadow(
          color: c.withValues(alpha: _p.glows ? alpha : alpha * 0.4),
          blurRadius: _p.glows ? blur : blur * 0.5,
          spreadRadius: 0,
        ),
      ];
}

ThemeData buildTheme() {
  final light = Neon.isLight;
  final base = light ? ThemeData.light(useMaterial3: true) : ThemeData.dark(useMaterial3: true);
  final scheme = light
      ? ColorScheme.light(
          primary: Neon.cyan,
          onPrimary: Neon.onAccent,
          secondary: Neon.magenta,
          surface: Neon.surface,
          error: Neon.red,
          onSurface: Neon.text,
        )
      : ColorScheme.dark(
          primary: Neon.cyan,
          onPrimary: Neon.onAccent,
          secondary: Neon.magenta,
          surface: Neon.surface,
          error: Neon.red,
          onSurface: Neon.text,
        );
  return base.copyWith(
    scaffoldBackgroundColor: Neon.bg,
    colorScheme: scheme,
    dividerColor: Neon.white12,
    // Cappuccino: botão de fundo marrom sempre com fonte clara (sem isso o Material usa o marrom do tema no texto)
    elevatedButtonTheme: Neon.theme == AppTheme.cappuccino
        ? ElevatedButtonThemeData(style: ElevatedButton.styleFrom(foregroundColor: Neon.creamText))
        : null,
    filledButtonTheme: Neon.theme == AppTheme.cappuccino
        ? FilledButtonThemeData(style: FilledButton.styleFrom(foregroundColor: Neon.creamText))
        : null,
    dialogTheme: DialogThemeData(backgroundColor: Neon.surface),
    bottomSheetTheme: BottomSheetThemeData(backgroundColor: Neon.surface),
    snackBarTheme: SnackBarThemeData(
      backgroundColor: light ? Neon.text : Neon.surfaceHi,
      contentTextStyle: TextStyle(color: light ? Neon.surface : Neon.text),
    ),
    textTheme: base.textTheme.apply(bodyColor: Neon.text, displayColor: Neon.text),
    navigationBarTheme: NavigationBarThemeData(
      backgroundColor: Neon.surface,
      indicatorColor: Neon.cyan.withValues(alpha: 0.16),
      labelTextStyle: WidgetStateProperty.resolveWith(
        (s) => TextStyle(
          fontSize: 12,
          fontWeight: FontWeight.w600,
          color: s.contains(WidgetState.selected) ? Neon.cyan : Neon.textDim,
        ),
      ),
      iconTheme: WidgetStateProperty.resolveWith(
        (s) => IconThemeData(color: s.contains(WidgetState.selected) ? Neon.cyan : Neon.textDim),
      ),
    ),
    sliderTheme: base.sliderTheme.copyWith(
      activeTrackColor: Neon.cyan,
      inactiveTrackColor: Neon.surfaceHi,
      thumbColor: Neon.cyan,
      overlayColor: Neon.cyan.withValues(alpha: 0.15),
    ),
    switchTheme: SwitchThemeData(
      thumbColor: WidgetStateProperty.resolveWith(
        (s) => s.contains(WidgetState.selected) ? Neon.cyan : Neon.textDim,
      ),
      trackColor: WidgetStateProperty.resolveWith(
        (s) => s.contains(WidgetState.selected) ? Neon.cyan.withValues(alpha: 0.3) : Neon.surfaceHi,
      ),
    ),
  );
}

/// Cartão com borda neon e brilho suave.
class NeonCard extends StatelessWidget {
  const NeonCard({
    super.key,
    required this.child,
    this.color,
    this.padding = const EdgeInsets.all(16),
    this.glowing = false,
  });

  final Widget child;
  final Color? color;
  final EdgeInsetsGeometry padding;
  final bool glowing;

  @override
  Widget build(BuildContext context) {
    final color = this.color ?? Neon.cyan;
    return Container(
      padding: padding,
      decoration: BoxDecoration(
        color: Neon.surface,
        borderRadius: BorderRadius.circular(18),
        border: Border.all(color: color.withValues(alpha: glowing ? 0.9 : 0.35), width: 1.2),
        boxShadow: glowing ? Neon.glow(color) : null,
      ),
      child: child,
    );
  }
}
