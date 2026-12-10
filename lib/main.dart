import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'screens/splash_screen.dart';
import 'screens/assistant_screen.dart';
import 'screens/history_screen.dart';
import 'screens/home_screen.dart';
import 'screens/ajustes_screen.dart';
import 'screens/semaforo_hub.dart';
import 'bridge.dart';
import 'theme.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  Neon.apply(AppThemeInfo.parse(await Native.getAppTheme()));
  _applySystemBars();
  runApp(const AmigaoApp());
}

void _applySystemBars() {
  final light = Neon.isLight;
  SystemChrome.setSystemUIOverlayStyle(SystemUiOverlayStyle(
    statusBarColor: Colors.transparent,
    statusBarIconBrightness: light ? Brightness.dark : Brightness.light,
    systemNavigationBarColor: Neon.surface,
    systemNavigationBarIconBrightness: light ? Brightness.dark : Brightness.light,
  ));
}

/// Troca o tema na hora: grava, refaz o tema do MaterialApp e reconstrói todas as telas (as cores vêm de [Neon]).
Future<void> setAppTheme(BuildContext context, AppTheme t) async {
  Neon.apply(t);
  _applySystemBars();
  await Native.setAppTheme(t.name);
  if (!context.mounted) return;
  void rebuild(Element e) {
    e.markNeedsBuild();
    e.visitChildren(rebuild);
  }
  final root = context.findRootAncestorStateOfType<NavigatorState>()?.context ?? context;
  (root as Element).visitChildren(rebuild);
}

typedef SmartDriverApp = AmigaoApp;

class AmigaoApp extends StatefulWidget {
  const AmigaoApp({super.key});

  @override
  State<AmigaoApp> createState() => _AmigaoAppState();
}

class _AmigaoAppState extends State<AmigaoApp> with WidgetsBindingObserver {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  /// Tema "Sistema": o aparelho trocou entre claro e escuro → troca as cores na hora.
  @override
  void didChangePlatformBrightness() {
    if (Neon.theme != AppTheme.sistema) return;
    Neon.apply(AppTheme.sistema); // refaz a paleta pelo brilho atual
    _applySystemBars();
    void rebuild(Element e) {
      e.markNeedsBuild();
      e.visitChildren(rebuild);
    }
    (context as Element).visitChildren(rebuild);
  }

  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<AppTheme>(
      valueListenable: Neon.notifier,
      builder: (context, _, __) => MaterialApp(
        title: 'Amigão',
        debugShowCheckedModeBanner: false,
        theme: buildTheme(),
        scrollBehavior: const SpringScrollBehavior(),
        home: const SplashScreen(),
      ),
    );
  }
}

class Shell extends StatefulWidget {
  const Shell({super.key, this.initialIndex = 0});

  /// Aba inicial (prévias visuais nos testes).
  final int initialIndex;

  @override
  State<Shell> createState() => _ShellState();
}

class _ShellState extends State<Shell> {
  late int _index = widget.initialIndex;

  /// Toque na aba Ajustes já aberta: volta da subpágina para a lista.
  final _ajustesReselect = ValueNotifier<int>(0);

  @override
  void dispose() {
    _ajustesReselect.dispose();
    super.dispose();
  }

  void _go(int i) {
    if (i == _index) {
      if (i == 4) _ajustesReselect.value++;
      return;
    }
    HapticFeedback.selectionClick();
    setState(() => _index = i);
  }

  @override
  Widget build(BuildContext context) {
    // 4 hubs + Ajustes (CLAUDE.md): Início, Corridas, Semáforo (Parâmetros | Áreas de risco), Assistente, Ajustes
    final pages = <Widget>[
      HomeScreen(active: _index == 0, onNavigate: _go),
      HistoryScreen(active: _index == 1),
      SemaforoHub(active: _index == 2),
      AssistantScreen(active: _index == 3),
      AjustesScreen(active: _index == 4, onNavigate: _go, reselect: _ajustesReselect),
    ];
    const tabs = <_Tab>[
      _Tab(Icons.space_dashboard_outlined, Icons.space_dashboard_rounded, 'Início'),
      _Tab(Icons.receipt_long_outlined, Icons.receipt_long_rounded, 'Corridas'),
      _Tab(Icons.traffic_outlined, Icons.traffic_rounded, 'Semáforo'),
      _Tab(Icons.auto_awesome_outlined, Icons.auto_awesome, 'Assistente'),
      _Tab(Icons.settings_outlined, Icons.settings_rounded, 'Ajustes'),
    ];
    return Scaffold(
      backgroundColor: Colors.transparent,
      body: AmbientBackground(
        child: SafeArea(
          bottom: false,
          child: Column(children: [
            Expanded(child: IndexedStack(index: _index, children: pages)),
            _GlassTabBar(
              tabs: tabs,
              index: _index,
              onSelect: _go,
            ),
          ]),
        ),
      ),
    );
  }
}

class _Tab {
  const _Tab(this.icon, this.selectedIcon, this.label);
  final IconData icon;
  final IconData selectedIcon;
  final String label;
}

/// Barra de abas flutuante de vidro (desfoque real, uma camada só) com o indicador deslizando com mola.
class _GlassTabBar extends StatelessWidget {
  const _GlassTabBar({required this.tabs, required this.index, required this.onSelect});
  final List<_Tab> tabs;
  final int index;
  final ValueChanged<int> onSelect;

  @override
  Widget build(BuildContext context) {
    final bottom = MediaQuery.of(context).padding.bottom;
    final narrow = MediaQuery.of(context).size.width < 500;
    return Padding(
      padding: EdgeInsets.fromLTRB(12, 6, 12, 10 + bottom),
      child: Center(
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 640),
          child: FrostedGlass(
            radius: 26,
            padding: const EdgeInsets.all(5),
            child: SizedBox(
              height: narrow ? 56 : 58,
              child: LayoutBuilder(builder: (context, c) {
                final w = c.maxWidth / tabs.length;
                return Stack(children: [
                  // Indicador: pílula concêntrica (raio 26 − 5 de espaçamento)
                  AnimatedPositioned(
                    duration: Motion.medium,
                    curve: Motion.curve,
                    left: w * index,
                    top: 0,
                    bottom: 0,
                    width: w,
                    child: DecoratedBox(
                      decoration: ShapeDecoration(
                        color: Neon.cyan.withValues(alpha: Neon.isLight ? 0.12 : 0.20),
                        shape: Radii.shape(Radii.inner(26, 5)),
                      ),
                    ),
                  ),
                  Row(children: [
                    for (var i = 0; i < tabs.length; i++)
                      Expanded(
                        child: Pressable(
                          scale: 0.92,
                          onTap: () => onSelect(i),
                          child: _TabItem(tab: tabs[i], selected: i == index, narrow: narrow),
                        ),
                      ),
                  ]),
                ]);
              }),
            ),
          ),
        ),
      ),
    );
  }
}

class _TabItem extends StatelessWidget {
  const _TabItem({required this.tab, required this.selected, required this.narrow});
  final _Tab tab;
  final bool selected;
  final bool narrow;

  @override
  Widget build(BuildContext context) {
    final color = selected ? Neon.cyan : Neon.textDim;
    return Column(
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        AnimatedScale(
          scale: selected ? 1.08 : 1,
          duration: Motion.medium,
          curve: Motion.curve,
          child: Icon(selected ? tab.selectedIcon : tab.icon, color: color, size: 23),
        ),
        const SizedBox(height: 3),
        AnimatedDefaultTextStyle(
          duration: Motion.fast,
          style: TextStyle(
            fontFamily: 'Inter',
            fontSize: narrow ? 10.5 : 11.5,
            fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
            letterSpacing: -0.1,
            color: color,
          ),
          child: Text(tab.label, maxLines: 1, overflow: TextOverflow.clip),
        ),
      ],
    );
  }
}
