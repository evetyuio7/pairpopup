import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'store.dart';
import 'ui/common.dart';
import 'ui/gate.dart';
import 'ui/home.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  SystemChrome.setSystemUIOverlayStyle(
    SystemUiOverlayStyle.light.copyWith(
      systemNavigationBarColor: Colors.black,
      statusBarColor: Colors.transparent,
    ),
  );
  final store = Store();
  runApp(Tracefile(store));
  store.run(store.init);
}

class Tracefile extends StatelessWidget {
  final Store store;
  const Tracefile(this.store, {super.key});
  @override
  Widget build(BuildContext context) {
    final border = OutlineInputBorder(
      borderRadius: BorderRadius.circular(15),
      borderSide: const BorderSide(color: line),
    );
    final theme = ThemeData(
      useMaterial3: true,
      brightness: Brightness.dark,
      scaffoldBackgroundColor: Colors.black,
      colorScheme: const ColorScheme.dark(
        primary: mint,
        onPrimary: Color(0xff00241c),
        secondary: violet,
        surface: ink,
        onSurface: Color(0xffedf3f6),
        error: red,
      ),
      appBarTheme: const AppBarTheme(
        backgroundColor: Colors.black,
        surfaceTintColor: Colors.transparent,
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: const Color(0xff080b0e),
        surfaceTintColor: Colors.transparent,
        indicatorColor: mint.withValues(alpha: .14),
        height: 72,
        labelTextStyle: const WidgetStatePropertyAll(TextStyle(fontSize: 11)),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: const Color(0xff080b0e),
        border: border,
        enabledBorder: border,
        focusedBorder: border.copyWith(
          borderSide: const BorderSide(color: mint),
        ),
        labelStyle: const TextStyle(color: muted),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          minimumSize: const Size(40, 50),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(15),
          ),
          textStyle: const TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(
          foregroundColor: const Color(0xffdce8e8),
          side: const BorderSide(color: line),
          minimumSize: const Size(40, 46),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(15),
          ),
        ),
      ),
    );
    return MaterialApp(
      title: 'Tracefile',
      debugShowCheckedModeBanner: false,
      theme: theme,
      home: ListenableBuilder(
        listenable: store,
        builder: (context, _) {
          final s = store, inside = s.live || s.offline || s.sample;
          return Scaffold(
            body: SafeArea(
              child: Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 760),
                  child: Column(
                    children: [
                      if (s.busy) const LinearProgressIndicator(minHeight: 2),
                      if (s.error.isNotEmpty || s.notice.isNotEmpty)
                        Row(
                          children: [
                            Expanded(
                              child: Padding(
                                padding: const EdgeInsets.all(12),
                                child: note(
                                  s.error.isEmpty ? s.notice : s.error,
                                  s.error.isEmpty ? mint : red,
                                ),
                              ),
                            ),
                            IconButton(
                              onPressed: () => s.run(() async {}),
                              icon: const Icon(Icons.close, size: 18),
                            ),
                          ],
                        ),
                      Expanded(
                        child: AbsorbPointer(
                          absorbing: s.busy,
                          child: inside
                              ? Home(s)
                              : Gate(s, key: ValueKey(s.role)),
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
            bottomNavigationBar: inside
                ? NavigationBar(
                    selectedIndex: s.tab,
                    onDestinationSelected: s.busy ? null : s.changeTab,
                    destinations: [
                      const NavigationDestination(
                        icon: Icon(Icons.radar),
                        label: 'Investigations',
                      ),
                      const NavigationDestination(
                        icon: Icon(Icons.folder_outlined),
                        label: 'Files',
                      ),
                      const NavigationDestination(
                        icon: Icon(Icons.view_timeline_outlined),
                        label: 'Queue',
                      ),
                      if (s.admin)
                        const NavigationDestination(
                          icon: Icon(Icons.admin_panel_settings_outlined),
                          label: 'Admin',
                        ),
                    ],
                  )
                : null,
          );
        },
      ),
    );
  }
}
