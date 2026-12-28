import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:tracefile/main.dart';
import 'package:tracefile/ui/reports.dart';
import 'package:tracefile/services/backend.dart';
import 'package:flutter/services.dart';
import 'package:tracefile/store.dart';
import 'package:tracefile/core/dossier/models.dart';
import 'package:tracefile/services/muse_bridge.dart';

class BriefApi extends Backend {
  @override
  Future<dynamic> rpc(String name, [Json params = const {}]) async =>
      {'role': 'approved', 'worker': 'worker@example.org'};
}

void main() {
  testWidgets('create, reopen and display literal multiline details', (tester) async {
    tester.view.physicalSize = const Size(400, 1100);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    final messenger = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    final vault = <String, String>{};
    messenger.setMockMethodCallHandler(Device.channel, (MethodCall call) async {
      final data = call.arguments as Map;
      if (call.method == 'load') return vault[data['id']];
      if (call.method == 'save') vault[data['id']] = data['data'];
      return null;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(Device.channel, null));
    final s = Store(backend: BriefApi())
      ..role = 'approved'
      ..worker = 'worker@example.org';
    await tester.pumpWidget(Tracefile(s));
    await tester.pumpAndSettle();
    await tester.tap(find.text('New investigation'));
    await tester.pumpAndSettle();
    const details = '  Compare company filings\n<script>test</script>  ';
    final fields = find.byType(TextField);
    await tester.enterText(fields.at(0), 'Atlas Ltd');
    await tester.enterText(fields.at(2), 'Japan');
    await tester.enterText(fields.at(3), details);
    await tester.pumpAndSettle();
    expect(find.textContaining('/ 2000'), findsOneWidget);
    await tester.ensureVisible(find.byType(CheckboxListTile));
    await tester.tap(find.byType(CheckboxListTile));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Save brief'));
    await tester.tap(find.text('Save brief'));
    await tester.pumpAndSettle();
    expect(s.selected?.extraDetails, details);
    expect(find.text(details), findsOneWidget);
    await s.loadCases();
    expect(s.selected!.extraDetails, details);
    await tester.pumpWidget(MaterialApp(home: Detail(s, s.selected!)));
    await tester.pumpAndSettle();
    expect(find.text(details), findsOneWidget);
    await tester.tap(find.text('Report'));
    await tester.pumpAndSettle();
    expect(find.text(details), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('preview, dossier and queue on compact phone', (tester) async {
    tester.view.physicalSize = const Size(360, 740);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    final s = Store()..role = 'setup';
    await tester.pumpWidget(Tracefile(s));
    await tester.pumpAndSettle();
    expect(find.text('Connect your workspace'), findsOneWidget);
    expect(find.text('Admin'), findsNothing);
    final i = Investigation(
      taskId: 'INV-DEMO',
      targetName: 'Juniper Atlas Ltd',
      knownDomain: 'juniper.example',
      country: 'Example only',
      objective: purposes.first,
    );
    final data = File('assets/example.json').readAsStringSync();
    s.cases = [
      MuseResponseParser.merge(
        MuseBridge.sent(i, 'mail'),
        data,
        now: DateTime.utc(2026, 12, 28),
      ),
    ];
    s.role = 'sample';
    s.open(i.taskId);
    await tester.pumpAndSettle();
    expect(find.text('Prepare next round'), findsNothing);
    expect(find.textContaining('Fictional sample'), findsOneWidget);
    await tester.tap(find.text('Files'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Juniper Atlas Ltd'));
    await tester.pumpAndSettle();
    expect(find.text('Dossier'), findsOneWidget);
    expect(find.text('Share'), findsNothing);
    await tester.tap(find.text('JSON'));
    await tester.pumpAndSettle();
    expect(find.textContaining('"task_id"'), findsOneWidget);
    await tester.pageBack();
    await tester.pumpAndSettle();
    await tester.tap(find.text('Queue'));
    await tester.pumpAndSettle();
    expect(find.textContaining('URLs seen'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
  testWidgets(
    'members cannot see admin, a pending account cannot start a job',
    (tester) async {
      final s = Store()..role = 'pending';
      await tester.pumpWidget(Tracefile(s));
      await tester.pumpAndSettle();
      expect(find.text('Waitlist pending'), findsOneWidget);
      expect(find.text('Investigations'), findsNothing);
      s.role = 'approved';
      s.changeTab(0);
      await tester.pumpAndSettle();
      expect(find.text('New investigation'), findsOneWidget);
      expect(find.text('Admin'), findsNothing);
      await tester.tap(find.text('New investigation'));
      await tester.pumpAndSettle();
      expect(find.text('Registered company name'), findsOneWidget);
      await tester.binding.handlePopRoute();
      await tester.pumpAndSettle();
      s.role = 'admin';
      s.changeTab(0);
      await tester.pumpAndSettle();
      expect(find.text('Admin'), findsOneWidget);
      expect(tester.takeException(), isNull);
    },
  );
  testWidgets('locked state screens keep the password form closed', (tester) async {
    final s = Store();
    const screens = {
      'access_error': 'Workspace status unavailable',
      'check_failed': 'Workspace check interrupted',
      'vault_error': 'Saved files unavailable',
      'verify_age': 'Confirm your age',
    };
    for (final item in screens.entries) {
      s.role = item.key;
      await tester.pumpWidget(Tracefile(s));
      s.changeTab(0);
      await tester.pumpAndSettle();
      expect(find.text(item.value), findsOneWidget);
      expect(find.text('Password'), findsNothing);
      expect(find.text('Admin'), findsNothing);
      expect(find.text('Invalid category, status or tag.'), findsNothing);
      expect(tester.takeException(), isNull);
    }
  });
}
