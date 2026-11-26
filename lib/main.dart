import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'screens/splash_screen.dart';
import 'screens/assistant_screen.dart';
import 'screens/history_screen.dart';
import 'screens/home_screen.dart';
import 'screens/maps_screen.dart';
import 'screens/settings_screen.dart';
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

typedef CoPilotApp = AmigaoApp;
typedef SmartDriverApp = AmigaoApp;

class AmigaoApp extends StatelessWidget {
  const AmigaoApp({super.key});

  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<AppTheme>(
      valueListenable: Neon.notifier,
      builder: (context, _, __) => MaterialApp(
        title: 'Amigão',
        debugShowCheckedModeBanner: false,
        theme: buildTheme(),
        home: const SplashScreen(),
      ),
    );
  }
}

class Shell extends StatefulWidget {
  const Shell({super.key});

  @override
  State<Shell> createState() => _ShellState();
}

class _ShellState extends State<Shell> {
  int _index = 0;

  @override
  Widget build(BuildContext context) {
    // Ordem: Histórico, Semáforo, Mapas, Assistente, Configurações (antigo Painel, com os ajustes do app)
    final pages = <Widget>[
      HistoryScreen(active: _index == 0),
      SettingsScreen(active: _index == 1),
      MapsScreen(active: _index == 2),
      AssistantScreen(active: _index == 3),
      HomeScreen(active: _index == 4),
    ];
    return Scaffold(
      body: SafeArea(child: IndexedStack(index: _index, children: pages)),
      // Rótulos numa linha só: no celular "Configurações" quebrava em "Configuraç/ões"
      bottomNavigationBar: NavigationBarTheme(
        data: NavigationBarTheme.of(context).copyWith(
          labelTextStyle: WidgetStateProperty.resolveWith((states) => TextStyle(
                fontSize: MediaQuery.of(context).size.width < 500 ? 10.5 : 12,
                fontWeight: states.contains(WidgetState.selected) ? FontWeight.w700 : FontWeight.w500,
                letterSpacing: 0,
              )),
        ),
        child: NavigationBar(
        selectedIndex: _index,
        onDestinationSelected: (i) => setState(() => _index = i),
        destinations: [
          NavigationDestination(icon: Icon(Icons.history), label: 'Histórico'),
          NavigationDestination(
            icon: Icon(Icons.traffic_outlined),
            selectedIcon: Icon(Icons.traffic),
            label: 'Semáforo',
          ),
          NavigationDestination(
            icon: Icon(Icons.map_outlined),
            selectedIcon: Icon(Icons.map),
            label: 'Mapas',
          ),
          NavigationDestination(
            icon: Icon(Icons.auto_awesome_outlined),
            selectedIcon: Icon(Icons.auto_awesome),
            label: 'Assistente',
          ),
          NavigationDestination(
            icon: Icon(Icons.settings_outlined),
            selectedIcon: Icon(Icons.settings),
            // Celular: "Configurações" não cabe em 1/5 da largura nem com letra menor
            label: MediaQuery.of(context).size.width < 420 ? 'Config.' : 'Configurações',
          ),
        ],
      ),
      ),
    );
  }
}
