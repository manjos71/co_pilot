import 'dart:ui' show FontFeature, ImageFilter, PlatformDispatcher;

import 'package:flutter/material.dart';
import 'package:flutter/physics.dart';
import 'package:flutter/services.dart';

/// Temas do app (escolha em Configurações → Aparência).
enum AppTheme { sistema, neon, escuro, claro, cappuccino, areiaNobre }

extension AppThemeInfo on AppTheme {
  String get label => switch (this) {
        AppTheme.sistema => 'Sistema',
        AppTheme.neon => 'Neon',
        AppTheme.escuro => 'Escuro',
        AppTheme.claro => 'Claro',
        AppTheme.cappuccino => 'Cappuccino',
        AppTheme.areiaNobre => 'Areia Nobre',
      };
  String get hint => switch (this) {
        AppTheme.sistema =>
          'Segue o aparelho: Claro de dia, Escuro no modo escuro',
        AppTheme.neon => 'Preto com ciano, magenta e verde-limão',
        AppTheme.escuro => 'Preto profundo com vidro grafite (estilo Apple)',
        AppTheme.claro =>
          'Cinza claro com cartões de vidro branco (estilo Apple)',
        AppTheme.cappuccino => 'Café com leite: creme, marrom e tons pastel',
        AppTheme.areiaNobre => 'Areia e marfim com ouro velho e azul-petróleo',
      };
  static AppTheme parse(String? v) => AppTheme.values
      .firstWhere((t) => t.name == v, orElse: () => AppTheme.sistema);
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
  final Color bg,
      surface,
      surfaceHi,
      cyan,
      magenta,
      lime,
      amber,
      red,
      text,
      textDim,
      onAccent;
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

  /// Escuro: preto profundo com superfícies grafite em camadas (iOS dark, cores de sistema).
  static const escuro = Palette(
    light: false,
    bg: Color(0xFF000000),
    surface: Color(0xFF1C1C1E),
    surfaceHi: Color(0xFF2C2C2E),
    cyan: Color(0xFF0A84FF), // azul do sistema
    magenta: Color(0xFFBF5AF2), // roxo do sistema
    lime: Color(0xFF30D158), // verde do sistema
    amber: Color(0xFFFF9F0A), // laranja do sistema
    red: Color(0xFFFF453A),
    text: Color(0xFFF5F5F7),
    textDim: Color(0xFF98989F),
    onAccent: Color(0xFFFFFFFF),
  );

  /// Claro: cinza agrupado do iOS com cartões brancos translúcidos.
  static const claro = Palette(
    light: true,
    bg: Color(0xFFF2F2F7),
    surface: Color(0xFFFFFFFF),
    surfaceHi: Color(0xFFE9E9EE),
    cyan: Color(0xFF007AFF),
    magenta: Color(0xFFAF52DE),
    lime: Color(
        0xFF248A3D), // verde do sistema escurecido para texto em fundo claro
    amber: Color(0xFFC93400),
    red: Color(0xFFD70015),
    text: Color(0xFF1D1D1F),
    textDim: Color(0xFF6E6E73),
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

  /// Areia Nobre: fundo areia, cartões marfim, ouro velho e azul-petróleo, texto carvão quente.
  /// Todas as cores de destaque com contraste >= 4,5:1 no fundo e nos cartões (e texto branco sobre elas).
  static const areiaNobre = Palette(
    light: true,
    bg: Color(0xFFEEE6D8),
    surface: Color(0xFFFBF8F2),
    surfaceHi: Color(0xFFE5DCCB),
    cyan: Color(0xFF7F5F26), // ouro velho
    magenta: Color(0xFF2F5D62), // azul-petróleo
    lime: Color(0xFF466C33), // verde-oliva
    amber: Color(0xFF8F5D10),
    red: Color(0xFFA3302A),
    text: Color(0xFF2A2520),
    textDim: Color(0xFF6B6256),
    onAccent: Color(0xFFFFFFFF),
  );

  static Palette of(AppTheme t) => switch (t) {
        AppTheme.sistema =>
          PlatformDispatcher.instance.platformBrightness == Brightness.dark
              ? escuro
              : claro,
        AppTheme.neon => neon,
        AppTheme.escuro => escuro,
        AppTheme.claro => claro,
        AppTheme.cappuccino => cappuccino,
        AppTheme.areiaNobre => areiaNobre,
      };
}

/// Cores do tema ATUAL (o nome "Neon" ficou do tema original, hoje o padrão).
class Neon {
  static AppTheme theme = AppTheme.sistema;
  static Palette _p = Palette.neon;
  static final ValueNotifier<AppTheme> notifier =
      ValueNotifier(AppTheme.sistema);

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
  static Color get okGreen =>
      _p.light ? const Color(0xFF166534) : const Color(0xFF4ADE80);

  /// Lilás de destaque legível: claro nos temas escuros, roxo-escuro nos claros.
  static Color get lilac => switch (theme) {
        AppTheme.cappuccino => const Color(0xFF5D4037),
        AppTheme.areiaNobre => const Color(0xFF583C56),
        _ => _p.light ? const Color(0xFF6B21A8) : const Color(0xFFC084FC),
      };

  /// Roxo de destaque (botões, chips, gráficos). No Cappuccino vira marrom, com contraste para texto branco/escuro.
  /// Na Areia Nobre vira ameixa (roxo sóbrio que combina com a areia).
  static Color get purple => switch (theme) {
        AppTheme.cappuccino => const Color(0xFF7A5238),
        AppTheme.areiaNobre => const Color(0xFF6E4B6B),
        _ => const Color(0xFFA855F7),
      };
  static Color get purpleMid => switch (theme) {
        AppTheme.cappuccino => const Color(0xFF7A5238),
        AppTheme.areiaNobre => const Color(0xFF6E4B6B),
        _ => const Color(0xFF9333EA),
      };
  static Color get purpleDeep => switch (theme) {
        AppTheme.cappuccino => const Color(0xFF6D4C41),
        AppTheme.areiaNobre => const Color(0xFF583C56),
        _ => const Color(0xFF7C3AED),
      };

  /// Temas quentes (Cappuccino, Areia Nobre): interruptor no verde do tema, não no verde do iOS.
  static bool get warm =>
      theme == AppTheme.cappuccino || theme == AppTheme.areiaNobre;

  /// Fonte sobre fundo marrom do Cappuccino (creme).
  static const Color creamText = Color(0xFFFBF6EF);

  /// Fundo de campo de texto.
  static Color get inputFill => _p.light ? _p.surfaceHi : Colors.black26;

  /// Equivalentes de Colors.white / white70 / white12…: branco nos temas escuros, cor do texto nos claros.
  static Color get white => _p.light ? _p.text : Colors.white;
  static Color _w(int a) =>
      _p.light ? _p.text.withAlpha(a) : Color.fromARGB(a, 255, 255, 255);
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
        return const Color(0xFF9333EA); // Roxo (Área de Risco)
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
        return 'ÁREA DE RISCO';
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

  static List<BoxShadow> glow(Color c,
          {double blur = 18, double alpha = 0.35}) =>
      [
        BoxShadow(
          color: c.withValues(alpha: _p.glows ? alpha : alpha * 0.4),
          blurRadius: _p.glows ? blur : blur * 0.5,
          spreadRadius: 0,
        ),
      ];
}

// ============================================================================================================
// Sistema de design "Vidro" (Apple HIG / Liquid Glass): raios concêntricos em superelipse, vidro translúcido com
// borda especular de 1 px, sombras difusas, física de mola e Inter com tracking justo.
// ============================================================================================================

/// Raios (superelipse). Concêntricos: o raio de dentro = raio de fora − espaçamento ([Radii.inner]).
class Radii {
  static const double xs = 8;
  static const double sm = 12;
  static const double md = 16;
  static const double lg = 22;
  static const double xl = 28;

  /// Raio interno concêntrico: R(externo) = R(interno) + padding.
  static double inner(double outer, double padding) =>
      (outer - padding).clamp(4.0, outer);

  static RoundedSuperellipseBorder shape(double r,
          {BorderSide side = BorderSide.none}) =>
      RoundedSuperellipseBorder(
          borderRadius: BorderRadius.circular(r), side: side);
}

/// Movimento: mola calibrada (stiffness 380, damping 30, massa 0,8) e durações curtas.
class Motion {
  static const spring =
      SpringDescription(mass: 0.8, stiffness: 380, damping: 30);
  static const fast = Duration(milliseconds: 180);
  static const medium = Duration(milliseconds: 320);

  /// Curva equivalente à mola acima — com leve quique: só para posição e escala (AnimatedPositioned, AnimatedScale).
  static const Curve curve = _SpringCurve();

  /// Para cor, sombra e decoração (não pode passar de 100%: sombra com desfoque negativo quebra).
  static const Curve ease = Curves.easeOutCubic;
}

class _SpringCurve extends Curve {
  const _SpringCurve();
  @override
  double transformInternal(double t) {
    final sim = SpringSimulation(Motion.spring, 0, 1, 0);
    // a mola chega a ~1 em ~0,45 s; normaliza t ∈ [0,1] para esse tempo
    return sim.x(t * 0.45).clamp(-0.2, 1.2);
  }
}

/// Vidro: superfícies translúcidas, borda especular e sombras difusas, conforme o tema.
class Glass {
  /// Preenchimento do vidro (translúcido sobre o fundo ambiente).
  static Color fill([double strength = 1]) => Neon.isLight
      ? Colors.white.withValues(alpha: 0.72 * strength)
      : Neon.surface.withValues(alpha: 0.78 * strength);

  /// Borda especular: luz de cima, mais forte no topo.
  static Color get edge => Neon.isLight
      ? Colors.white.withValues(alpha: 0.9)
      : Colors.white.withValues(alpha: 0.10);

  /// Linha fina (divisores, contornos discretos).
  static Color get hairline => Neon.isLight
      ? Colors.black.withValues(alpha: 0.07)
      : Colors.white.withValues(alpha: 0.08);

  /// Sombras suaves e difusas (luz ambiente), nunca pesadas.
  static List<BoxShadow> shadow([double depth = 1]) => Neon.isLight
      ? [
          BoxShadow(
              color: Colors.black.withValues(alpha: 0.05 * depth),
              blurRadius: 24 * depth,
              offset: Offset(0, 8 * depth)),
          BoxShadow(
              color: Colors.black.withValues(alpha: 0.04),
              blurRadius: 2,
              offset: const Offset(0, 1)),
        ]
      : [
          BoxShadow(
              color: Colors.black.withValues(alpha: 0.35 * depth),
              blurRadius: 28 * depth,
              offset: Offset(0, 10 * depth)),
        ];

  /// Reflexo interno no topo (o "inset 0 1px" do vidro).
  static Gradient sheen(Color base) => LinearGradient(
        begin: Alignment.topCenter,
        end: Alignment.bottomCenter,
        colors: [
          Color.alphaBlend(
              Colors.white.withValues(alpha: Neon.isLight ? 0.55 : 0.06), base),
          base,
        ],
        stops: const [0, 0.55],
      );

  /// Superfície aninhada dentro de um cartão (raio concêntrico: 22 − 6 = 16), com linha fina.
  static ShapeDecoration inset({double radius = Radii.md}) => ShapeDecoration(
        color: Neon.isLight
            ? Colors.black.withValues(alpha: 0.03)
            : Colors.white.withValues(alpha: 0.045),
        shape: Radii.shape(radius, side: BorderSide(color: hairline)),
      );

  /// Decoração de cartão de vidro (superelipse). [tint]: cor de destaque discreta na borda.
  static ShapeDecoration card(
          {double radius = Radii.lg,
          Color? tint,
          double depth = 1,
          double strength = 1}) =>
      ShapeDecoration(
        gradient: sheen(fill(strength)),
        shape: Radii.shape(radius,
            side: BorderSide(
                color:
                    tint?.withValues(alpha: Neon.isLight ? 0.35 : 0.40) ?? edge,
                width: tint != null ? 1.2 : 1)),
        shadows: shadow(depth),
      );
}

/// Fundo ambiente com duas luzes difusas (topo-esquerda e base-direita).
class AmbientBackground extends StatelessWidget {
  const AmbientBackground({super.key, required this.child});
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final a = Neon.cyan.withValues(alpha: Neon.isLight ? 0.10 : 0.14);
    final b = Neon.magenta.withValues(alpha: Neon.isLight ? 0.07 : 0.10);
    return DecoratedBox(
      decoration: BoxDecoration(color: Neon.bg),
      child: DecoratedBox(
        decoration: BoxDecoration(
          gradient: RadialGradient(
              center: const Alignment(-1.0, -1.1),
              radius: 1.2,
              colors: [a, a.withValues(alpha: 0)]),
        ),
        child: DecoratedBox(
          decoration: BoxDecoration(
            gradient: RadialGradient(
                center: const Alignment(1.1, 1.0),
                radius: 1.1,
                colors: [b, b.withValues(alpha: 0)]),
          ),
          child: child,
        ),
      ),
    );
  }
}

/// Vidro de verdade (desfoque do que está atrás): só em camadas únicas — barra de abas, folhas, diálogos.
class FrostedGlass extends StatelessWidget {
  const FrostedGlass(
      {super.key,
      required this.child,
      this.radius = Radii.xl,
      this.blur = 24,
      this.padding});
  final Widget child;
  final double radius;
  final double blur;
  final EdgeInsetsGeometry? padding;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: ShapeDecoration(
          shape: Radii.shape(radius), shadows: Glass.shadow(1.2)),
      child: ClipRSuperellipse(
        borderRadius: BorderRadius.circular(radius),
        child: BackdropFilter(
          filter: ImageFilter.blur(sigmaX: blur, sigmaY: blur),
          child: DecoratedBox(
            decoration: ShapeDecoration(
              gradient: Glass.sheen(Glass.fill(0.85)),
              shape: Radii.shape(radius, side: BorderSide(color: Glass.edge)),
            ),
            child: padding == null
                ? child
                : Padding(padding: padding!, child: child),
          ),
        ),
      ),
    );
  }
}

/// Resposta tátil: encolhe para 97% com mola ao tocar (whileTap scale 0.97) e volta ao soltar.
class Pressable extends StatefulWidget {
  const Pressable(
      {super.key,
      required this.child,
      this.onTap,
      this.onLongPress,
      this.scale = 0.97});
  final Widget child;
  final VoidCallback? onTap;
  final VoidCallback? onLongPress;
  final double scale;

  @override
  State<Pressable> createState() => _PressableState();
}

class _PressableState extends State<Pressable>
    with SingleTickerProviderStateMixin {
  late final AnimationController _c =
      AnimationController.unbounded(vsync: this, value: 1);

  void _to(double target) => _c.animateWith(
      SpringSimulation(Motion.spring, _c.value, target, _c.velocity));

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final enabled = widget.onTap != null || widget.onLongPress != null;
    return Listener(
      onPointerDown: enabled ? (_) => _to(widget.scale) : null,
      onPointerUp: enabled ? (_) => _to(1) : null,
      onPointerCancel: enabled ? (_) => _to(1) : null,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: widget.onTap == null
            ? null
            : () {
                HapticFeedback.selectionClick();
                widget.onTap!();
              },
        onLongPress: widget.onLongPress == null
            ? null
            : () {
                HapticFeedback.mediumImpact();
                widget.onLongPress!();
              },
        child: AnimatedBuilder(
          animation: _c,
          builder: (context, child) =>
              Transform.scale(scale: _c.value, child: child),
          child: widget.child,
        ),
      ),
    );
  }
}

/// Rolagem com elástico (iOS) em todo o app.
class SpringScrollBehavior extends MaterialScrollBehavior {
  const SpringScrollBehavior();
  @override
  ScrollPhysics getScrollPhysics(BuildContext context) =>
      const BouncingScrollPhysics(parent: AlwaysScrollableScrollPhysics());

  @override
  Widget buildOverscrollIndicator(
          BuildContext context, Widget child, ScrollableDetails details) =>
      child;
}

TextTheme _interText(TextTheme base) {
  TextStyle? t(TextStyle? s, {double? tracking, FontWeight? weight}) =>
      s?.copyWith(
        fontFamily: 'Inter',
        letterSpacing: tracking,
        fontWeight: weight ?? s.fontWeight,
        color: Neon.text,
        fontFeatures: const [FontFeature.tabularFigures()],
      );
  return base.copyWith(
    displayLarge: t(base.displayLarge, tracking: -1.2, weight: FontWeight.w700),
    displayMedium:
        t(base.displayMedium, tracking: -1.0, weight: FontWeight.w700),
    displaySmall: t(base.displaySmall, tracking: -0.8, weight: FontWeight.w700),
    headlineLarge:
        t(base.headlineLarge, tracking: -0.7, weight: FontWeight.w700),
    headlineMedium:
        t(base.headlineMedium, tracking: -0.6, weight: FontWeight.w700),
    headlineSmall:
        t(base.headlineSmall, tracking: -0.5, weight: FontWeight.w700),
    titleLarge: t(base.titleLarge, tracking: -0.4, weight: FontWeight.w600),
    titleMedium: t(base.titleMedium, tracking: -0.2, weight: FontWeight.w600),
    titleSmall: t(base.titleSmall, tracking: -0.1, weight: FontWeight.w600),
    bodyLarge: t(base.bodyLarge, tracking: -0.2),
    bodyMedium: t(base.bodyMedium, tracking: -0.1),
    bodySmall: t(base.bodySmall, tracking: 0),
    labelLarge: t(base.labelLarge, tracking: -0.1, weight: FontWeight.w600),
    labelMedium: t(base.labelMedium, tracking: 0, weight: FontWeight.w600),
    labelSmall: t(base.labelSmall, tracking: 0.1, weight: FontWeight.w600),
  );
}

ThemeData buildTheme() {
  final light = Neon.isLight;
  final base = light
      ? ThemeData.light(useMaterial3: true)
      : ThemeData.dark(useMaterial3: true);
  final scheme =
      (light ? const ColorScheme.light() : const ColorScheme.dark()).copyWith(
    primary: Neon.cyan,
    onPrimary: Neon.onAccent,
    secondary: Neon.magenta,
    surface: Neon.surface,
    surfaceContainerHighest: Neon.surfaceHi,
    surfaceContainerHigh: Neon.surfaceHi,
    surfaceContainer: Neon.surface,
    surfaceTint: Colors.transparent,
    error: Neon.red,
    onSurface: Neon.text,
    onSurfaceVariant: Neon.textDim,
    outline: Glass.hairline,
    outlineVariant: Glass.hairline,
  );
  final cream =
      Neon.theme == AppTheme.cappuccino ? Neon.creamText : Neon.onAccent;
  const buttonText = TextStyle(
      fontFamily: 'Inter',
      fontWeight: FontWeight.w600,
      fontSize: 15,
      letterSpacing: -0.2);
  final textTheme = _interText(base.textTheme);
  return base.copyWith(
    scaffoldBackgroundColor: Neon.bg,
    colorScheme: scheme,
    textTheme: textTheme,
    primaryTextTheme: _interText(base.primaryTextTheme),
    dividerColor: Glass.hairline,
    dividerTheme:
        DividerThemeData(color: Glass.hairline, thickness: 0.6, space: 1),
    splashFactory: NoSplash.splashFactory,
    highlightColor: Neon.white.withValues(alpha: 0.04),
    hoverColor: Colors.transparent,
    visualDensity: VisualDensity.standard,
    pageTransitionsTheme: const PageTransitionsTheme(builders: {
      TargetPlatform.android: CupertinoPageTransitionsBuilder(),
      TargetPlatform.iOS: CupertinoPageTransitionsBuilder(),
    }),
    appBarTheme: AppBarTheme(
      backgroundColor: Colors.transparent,
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      scrolledUnderElevation: 0,
      foregroundColor: Neon.text,
      titleTextStyle: TextStyle(
          fontFamily: 'Inter',
          fontSize: 17,
          fontWeight: FontWeight.w600,
          letterSpacing: -0.3,
          color: Neon.text),
    ),
    cardTheme: CardThemeData(
      color: Glass.fill(),
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      margin: EdgeInsets.zero,
      shape: Radii.shape(Radii.lg, side: BorderSide(color: Glass.edge)),
    ),
    listTileTheme: ListTileThemeData(
      shape: Radii.shape(Radii.md),
      iconColor: Neon.cyan,
      titleTextStyle: TextStyle(
          fontFamily: 'Inter',
          fontSize: 15,
          fontWeight: FontWeight.w600,
          letterSpacing: -0.2,
          color: Neon.text),
      subtitleTextStyle: TextStyle(
          fontFamily: 'Inter',
          fontSize: 13,
          letterSpacing: -0.1,
          color: Neon.textDim),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        foregroundColor: cream,
        shape: Radii.shape(Radii.md),
        minimumSize: const Size(64, 46),
        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 12),
        textStyle: buttonText,
        elevation: 0,
      ),
    ),
    elevatedButtonTheme: ElevatedButtonThemeData(
      style: ElevatedButton.styleFrom(
        foregroundColor:
            Neon.theme == AppTheme.cappuccino ? Neon.creamText : null,
        shape: Radii.shape(Radii.md),
        minimumSize: const Size(64, 46),
        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 12),
        textStyle: buttonText,
        elevation: 0,
        shadowColor: Colors.transparent,
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        shape: Radii.shape(Radii.md),
        minimumSize: const Size(64, 44),
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 11),
        side: BorderSide(
            color: Glass.hairline.withValues(alpha: light ? 0.14 : 0.16)),
        backgroundColor: Glass.fill(0.6),
        textStyle: buttonText,
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(
          shape: const StadiumBorder(), textStyle: buttonText),
    ),
    iconButtonTheme: IconButtonThemeData(
        style: IconButton.styleFrom(shape: Radii.shape(Radii.sm))),
    chipTheme: ChipThemeData(
      shape: const StadiumBorder(),
      side: BorderSide(color: Glass.hairline),
      backgroundColor: Glass.fill(0.7),
      selectedColor: Neon.cyan.withValues(alpha: light ? 0.14 : 0.24),
      checkmarkColor: Neon.cyan,
      labelStyle: TextStyle(
          fontFamily: 'Inter',
          fontSize: 13,
          fontWeight: FontWeight.w600,
          letterSpacing: -0.1,
          color: Neon.text),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: light
          ? Colors.black.withValues(alpha: 0.04)
          : Colors.white.withValues(alpha: 0.06),
      contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
      border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(Radii.md),
          borderSide: BorderSide.none),
      enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(Radii.md),
          borderSide: BorderSide(color: Glass.hairline)),
      focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(Radii.md),
          borderSide: BorderSide(color: Neon.cyan, width: 1.6)),
      errorBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(Radii.md),
          borderSide: BorderSide(color: Neon.red)),
      labelStyle: TextStyle(
          fontFamily: 'Inter', color: Neon.textDim, letterSpacing: -0.1),
      hintStyle: TextStyle(
          fontFamily: 'Inter',
          color: Neon.textDim.withValues(alpha: 0.8),
          letterSpacing: -0.1),
    ),
    dialogTheme: DialogThemeData(
      backgroundColor:
          light ? const Color(0xFFF9F9FB) : const Color(0xFF1E1E21),
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      shape: Radii.shape(Radii.xl, side: BorderSide(color: Glass.edge)),
      titleTextStyle: TextStyle(
          fontFamily: 'Inter',
          fontSize: 19,
          fontWeight: FontWeight.w700,
          letterSpacing: -0.4,
          color: Neon.text),
      contentTextStyle: TextStyle(
          fontFamily: 'Inter',
          fontSize: 14.5,
          height: 1.4,
          letterSpacing: -0.1,
          color: Neon.text),
    ),
    bottomSheetTheme: BottomSheetThemeData(
      backgroundColor:
          light ? const Color(0xFFF9F9FB) : const Color(0xFF1E1E21),
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      showDragHandle: true,
      dragHandleColor: Neon.white.withValues(alpha: 0.25),
      dragHandleSize: const Size(36, 5),
      shape: const RoundedSuperellipseBorder(
          borderRadius: BorderRadius.vertical(top: Radius.circular(Radii.xl))),
    ),
    popupMenuTheme: PopupMenuThemeData(
      color: light ? const Color(0xFFF9F9FB) : const Color(0xFF242427),
      surfaceTintColor: Colors.transparent,
      elevation: 8,
      shape: Radii.shape(Radii.md, side: BorderSide(color: Glass.edge)),
    ),
    snackBarTheme: SnackBarThemeData(
      behavior: SnackBarBehavior.floating,
      backgroundColor:
          light ? const Color(0xFF1D1D1F) : const Color(0xFF2C2C2E),
      contentTextStyle: const TextStyle(
          fontFamily: 'Inter',
          color: Colors.white,
          fontWeight: FontWeight.w500,
          letterSpacing: -0.1),
      shape: Radii.shape(Radii.md),
      elevation: 0,
      insetPadding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
    ),
    tooltipTheme: TooltipThemeData(
      decoration: ShapeDecoration(
          color: light ? const Color(0xF21D1D1F) : const Color(0xF22C2C2E),
          shape: Radii.shape(Radii.sm)),
      textStyle: const TextStyle(
          fontFamily: 'Inter', color: Colors.white, fontSize: 12.5),
    ),
    progressIndicatorTheme: ProgressIndicatorThemeData(
        color: Neon.cyan,
        linearTrackColor: Glass.hairline,
        circularTrackColor: Colors.transparent),
    navigationBarTheme: NavigationBarThemeData(
      backgroundColor: Colors.transparent,
      indicatorColor: Neon.cyan.withValues(alpha: 0.14),
      labelTextStyle: WidgetStateProperty.resolveWith(
        (s) => TextStyle(
          fontFamily: 'Inter',
          fontSize: 11,
          fontWeight: s.contains(WidgetState.selected)
              ? FontWeight.w700
              : FontWeight.w500,
          color: s.contains(WidgetState.selected) ? Neon.cyan : Neon.textDim,
        ),
      ),
      iconTheme: WidgetStateProperty.resolveWith(
        (s) => IconThemeData(
            color: s.contains(WidgetState.selected) ? Neon.cyan : Neon.textDim),
      ),
    ),
    sliderTheme: base.sliderTheme.copyWith(
      trackHeight: 4,
      activeTrackColor: Neon.cyan,
      inactiveTrackColor: light
          ? Colors.black.withValues(alpha: 0.08)
          : Colors.white.withValues(alpha: 0.12),
      thumbColor: Colors.white,
      overlayColor: Neon.cyan.withValues(alpha: 0.10),
      thumbShape: const RoundSliderThumbShape(
          enabledThumbRadius: 11, elevation: 3, pressedElevation: 5),
    ),
    // Interruptor no estilo iOS: trilho verde, botão branco, sem contorno
    switchTheme: SwitchThemeData(
      thumbColor: const WidgetStatePropertyAll(Colors.white),
      trackColor: WidgetStateProperty.resolveWith(
        (s) => s.contains(WidgetState.selected)
            ? (Neon.warm ? Neon.lime : const Color(0xFF34C759))
            : (light ? const Color(0xFFE9E9EA) : const Color(0xFF39393D)),
      ),
      trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
      thumbIcon: const WidgetStatePropertyAll(null),
    ),
    checkboxTheme: CheckboxThemeData(
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(6)),
      side: BorderSide(color: Neon.textDim, width: 1.4),
    ),
    segmentedButtonTheme: SegmentedButtonThemeData(
      style: SegmentedButton.styleFrom(
        shape: Radii.shape(Radii.sm),
        side: BorderSide(color: Glass.hairline),
        backgroundColor: Glass.fill(0.6),
        foregroundColor: Neon.textDim,
        selectedBackgroundColor:
            Neon.cyan.withValues(alpha: light ? 0.14 : 0.24),
        selectedForegroundColor: Neon.cyan,
        textStyle: buttonText.copyWith(fontSize: 13),
      ),
    ),
  );
}

/// Cartão de vidro (nome antigo mantido: todas as telas usam). [color]: tom de destaque discreto na borda;
/// [glowing]: destaque (corrida aceita, oferta atual) com a borda na cor e sombra um pouco mais funda.
class NeonCard extends StatelessWidget {
  const NeonCard({
    super.key,
    required this.child,
    this.color,
    this.padding = const EdgeInsets.all(16),
    this.glowing = false,
    this.radius = Radii.lg,
  });

  final Widget child;
  final Color? color;
  final EdgeInsetsGeometry padding;
  final bool glowing;
  final double radius;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: padding,
      decoration: Glass.card(
          radius: radius,
          tint: glowing ? (color ?? Neon.cyan) : null,
          depth: glowing ? 1.3 : 1),
      child: child,
    );
  }
}

/// Título de seção no estilo iOS: ícone num quadradinho de cor (squircle) + título.
class SectionTitle extends StatelessWidget {
  const SectionTitle(
      {super.key,
      required this.icon,
      required this.color,
      required this.title,
      this.trailing});
  final IconData icon;
  final Color color;
  final String title;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    return Row(children: [
      Container(
        width: 30,
        height: 30,
        decoration: ShapeDecoration(
            color: color.withValues(alpha: Neon.isLight ? 0.14 : 0.20),
            shape: Radii.shape(9)),
        child: Icon(icon, color: color, size: 18),
      ),
      const SizedBox(width: 10),
      Expanded(
        child: Text(
          _sentence(title),
          style: TextStyle(
              fontFamily: 'Inter',
              color: Neon.text,
              fontSize: 15,
              fontWeight: FontWeight.w700,
              letterSpacing: -0.3),
        ),
      ),
      if (trailing != null) trailing!,
    ]);
  }

  /// "NOTIFICAÇÕES COM MAPA" → "Notificações com mapa" (títulos em caixa alta viram frase, como no iOS).
  static String _sentence(String s) {
    final letters = s.replaceAll(RegExp(r'[^A-Za-zÀ-ÿ]'), '');
    if (letters.isEmpty || letters != letters.toUpperCase()) return s;
    final lower = s.toLowerCase();
    final i = lower.indexOf(RegExp(r'[a-zà-ÿ]'));
    if (i < 0) return s;
    return lower.substring(0, i) +
        lower[i].toUpperCase() +
        lower.substring(i + 1);
  }
}

/// Chip em pílula de vidro: selecionado ganha o tom da cor (fundo suave + borda fina), com transição de mola.
class GlassChip extends StatelessWidget {
  const GlassChip({
    super.key,
    required this.label,
    this.icon,
    this.color,
    this.selected = false,
    this.onTap,
    this.count,
    this.trailing,
  });

  final String label;
  final IconData? icon;
  final Color? color;
  final bool selected;
  final VoidCallback? onTap;
  final int? count;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    final c = color ?? Neon.cyan;
    final fg = selected
        ? (Neon.isLight ? c : Color.lerp(c, Colors.white, 0.25)!)
        : Neon.textDim;
    return Opacity(
      opacity: onTap == null ? 0.45 : 1,
      child: Pressable(
        onTap: onTap,
        scale: 0.95,
        // Pílula de ~32 px com área de toque de 44 px (regra de alvos mínimos)
        child: ConstrainedBox(
          constraints: const BoxConstraints(minHeight: 44),
          child: Align(
            widthFactor: 1,
            heightFactor: 1,
            child: AnimatedContainer(
              duration: Motion.medium,
              curve: Motion.ease,
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
              decoration: ShapeDecoration(
                color: selected
                    ? c.withValues(alpha: Neon.isLight ? 0.13 : 0.22)
                    : Glass.fill(0.75),
                shape: StadiumBorder(
                  side: BorderSide(
                      color:
                          selected ? c.withValues(alpha: 0.55) : Glass.hairline,
                      width: selected ? 1.2 : 1),
                ),
                shadows: selected ? null : Glass.shadow(0.35),
              ),
              child: Row(mainAxisSize: MainAxisSize.min, children: [
                if (icon != null) ...[
                  Icon(icon, size: 15, color: selected ? fg : Neon.textDim),
                  const SizedBox(width: 5),
                ],
                Text(
                  label,
                  style: TextStyle(
                    fontFamily: 'Inter',
                    color: selected ? Neon.text : Neon.textDim,
                    fontSize: 13,
                    fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                    letterSpacing: -0.1,
                  ),
                ),
                if (count != null) ...[
                  const SizedBox(width: 6),
                  AnimatedContainer(
                    duration: Motion.medium,
                    curve: Motion.ease,
                    padding: const EdgeInsets.symmetric(
                        horizontal: 6, vertical: 1.5),
                    decoration: ShapeDecoration(
                      color: selected ? c : Neon.white.withValues(alpha: 0.08),
                      shape: const StadiumBorder(),
                    ),
                    child: Text(
                      '$count',
                      style: TextStyle(
                        fontFamily: 'Inter',
                        color: selected
                            ? (c.computeLuminance() > 0.45
                                ? Colors.black
                                : Colors.white)
                            : Neon.textDim,
                        fontSize: 11,
                        fontWeight: FontWeight.w700,
                        fontFeatures: const [FontFeature.tabularFigures()],
                      ),
                    ),
                  ),
                ],
                if (trailing != null) ...[const SizedBox(width: 6), trailing!],
              ]),
            ),
          ),
        ),
      ),
    );
  }
}

/// Tipografia (Inter, tracking justo, números tabulares).
class AppText {
  static TextStyle get largeTitle => TextStyle(
      fontFamily: 'Inter',
      fontSize: 30,
      fontWeight: FontWeight.w800,
      letterSpacing: -0.9,
      height: 1.1,
      color: Neon.text);
  static TextStyle get title => TextStyle(
      fontFamily: 'Inter',
      fontSize: 20,
      fontWeight: FontWeight.w700,
      letterSpacing: -0.5,
      color: Neon.text);
  static TextStyle get headline => TextStyle(
      fontFamily: 'Inter',
      fontSize: 16,
      fontWeight: FontWeight.w700,
      letterSpacing: -0.3,
      color: Neon.text);
  static TextStyle get body => TextStyle(
      fontFamily: 'Inter',
      fontSize: 14.5,
      fontWeight: FontWeight.w400,
      letterSpacing: -0.15,
      color: Neon.text);
  static TextStyle get caption => TextStyle(
      fontFamily: 'Inter',
      fontSize: 12.5,
      fontWeight: FontWeight.w500,
      letterSpacing: -0.05,
      color: Neon.textDim);
}

/// Título grande da tela (iOS "Large Title") com legenda opcional.
class LargeTitle extends StatelessWidget {
  const LargeTitle(this.title, {super.key, this.subtitle, this.subtitleColor});
  final String title;
  final String? subtitle;
  final Color? subtitleColor;

  @override
  Widget build(BuildContext context) {
    final narrow = MediaQuery.of(context).size.width < 420;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        FittedBox(
          fit: BoxFit.scaleDown,
          alignment: Alignment.centerLeft,
          child: Text(title,
              maxLines: 1,
              style: AppText.largeTitle.copyWith(fontSize: narrow ? 27 : 30)),
        ),
        if (subtitle != null && subtitle!.isNotEmpty) ...[
          const SizedBox(height: 2),
          Text(subtitle!,
              style: AppText.caption
                  .copyWith(color: subtitleColor ?? Neon.textDim)),
        ],
      ],
    );
  }
}
