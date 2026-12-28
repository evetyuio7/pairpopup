import 'dart:convert';
import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:tracefile/store.dart';
import 'package:tracefile/core/dossier/scoring.dart';
import 'package:tracefile/services/backend.dart';
import 'package:tracefile/core/dossier/models.dart';

class TestApi extends Backend {
  TestApi() {
    base = 'https://workspace.supabase.co';
    key = 'sb_publishable_test_only_not_a_key';
    session = {
      'user': {'id': 'member', 'email': 'member@example.org'},
    };
  }
  Object? access = 'approved';
  int loginCalls = 0;
  @override
  Future<bool> login(String mail, String pass, bool register) async {
    loginCalls++;
    return true;
  }
  bool disconnected = false;
  bool providerAvailable = true;
  final jobs = <Json>[];
  final rpcCalls = <String>[];
  @override
  Future<dynamic> rpc(String name, [Json params = const {}]) async {
    if (disconnected) throw const SocketException('offline');
    rpcCalls.add(name);
    if (name == 'access')
      return {'role': access, 'worker': 'worker@example.org'};
    throw StateError('Unexpected RPC');
  }

  @override
  Future<Json> worker(Json body) async {
    if (!providerAvailable) throw ApiError(503, 'Offline provider');
    jobs.add(body);
    if (body['action'] == 'summary')
      return {
        'indexes': [0],
      };
    return {'accepted': true};
  }
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  final files = <String, String>{};
  final operations = <MethodCall>[];
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  final sample = File('assets/example.json').readAsStringSync();
  late TestApi api;
  late Store s;
  setUp(() async {
    files.clear();
    operations.clear();
    messenger.setMockMethodCallHandler(Device.channel, (call) async {
      operations.add(call);
      final data = call.arguments as Map;
      if (call.method == 'load') return files[data['id']];
      if (call.method == 'save') {
        final key = data['id'] as String;
        if (data['data'] == null) {
          files.remove(key);
        } else {
          files[key] = data['data'];
        }
      }
      return null;
    });
    api = TestApi();
    s = Store(backend: api);
    await s.refresh();
  });
  tearDown(() => messenger.setMockMethodCallHandler(Device.channel, null));
  Future<void> draft() =>
      s.draft('Juniper Atlas Ltd', 'juniper.example', 'Japan', purposes.first);
  test(
    'email, response, offline reopening, export, account isolation and sign out',
    () async {
      await draft();
      final id = s.selected!.taskId;
      await s.dispatch('mail');
      final mail = operations.firstWhere((c) => c.method == 'mail').arguments;
      expect(mail['subject'], '[INVESTIGATE #$id]');
      expect(mail['to'], 'worker@example.org');
      expect(jsonDecode(mail['text'])['depth'], 1);
      await s.dispatch('mail');
      expect(s.selected!.rounds, 1);
      await s.importReply(sample.replaceFirst('INV-DEMO', id));
      expect(s.selected!.status, 'ready_for_summary');
      final snapshot = jsonDecode(files['files/${s.owner}']!);
      expect(snapshot.keys, unorderedEquals(['$id.json', '$id.md']));
      expect(snapshot['$id.md'], contains('Registered in 2014'));
      await s.finish(false);
      api.disconnected = true;
      final cached = Store(backend: api);
      await cached.refresh(allowOffline: true);
      expect(cached.offline, isTrue);
      expect(cached.selected!.status, 'completed');
      await cached.exportFile(cached.selected!, true, false);
      expect(operations.last.method, 'export');
      expect(operations.last.arguments['name'], '$id.md');
      await cached.exportFile(cached.selected!, false, true);
      expect(operations.last.method, 'share');
      expect(jsonDecode(operations.last.arguments['text'])['task_id'], id);
      await expectLater(cached.dispatch('mail'), throwsFormatException);
      api.session['user']['id'] = 'another';
      final other = Store(backend: api);
      await expectLater(
        other.refresh(allowOffline: true),
        throwsA(isA<SocketException>()),
      );
      expect(other.cases, isEmpty);
      api.disconnected = false;
      await other.refresh();
      expect(other.cases, isEmpty);
    },
  );
  test(
    'provider failure keeps draft, successful dispatch and extractive summary',
    () async {
      await draft();
      api.providerAvailable = false;
      expect(await s.run(() => s.dispatch('api')), isFalse);
      expect(s.selected!.rounds, 0);
      api.providerAvailable = true;
      await s.dispatch('api');
      expect(api.jobs.single['job']['task_id'], s.active);
      await s.setAi(true);
      await s.importReply(sample.replaceFirst('INV-DEMO', s.active));
      expect(api.jobs.last['claims'], [
        'Juniper Atlas Ltd',
        'Registered in 2014',
      ]);
      expect(s.selected!.summaryKind, cloudSummary);
      expect(s.selected!.summary, ['Juniper Atlas Ltd', 'Registered in 2014']);
      await s.dispatch('api');
      expect(api.jobs.last['job']['seen_urls'], s.selected!.seenUrls);
      api.providerAvailable = false;
      await s.importReply(
        sample
            .replaceFirst('INV-DEMO', s.active)
            .replaceFirst('"depth":1', '"depth":2'),
      );
      expect(s.selected!.summaryKind, localSummary);
      expect(s.selected!.summary.length, 2);
    },
  );
  test('revoked session loses offline permission before sending', () async {
    await draft();
    final owner = s.owner;
    api.access = 'rejected';
    expect(await s.run(() => s.dispatch('mail')), isFalse);
    expect(s.live, isFalse);
    expect(s.cases, isEmpty);
    expect(files.containsKey('offline/$owner'), isFalse);
    expect(operations.any((m) => m.method == 'mail'), isFalse);
  });
  test('age verification cannot be skipped on the owner flow', () async {
    api.access = 'verify_age';
    await s.refresh();
    expect(s.admin, isFalse);
    await expectLater(
      s.apply('', '', DateTime.now(), true),
      throwsFormatException,
    );
    await expectLater(
      s.apply('', '', DateTime(1980), false),
      throwsFormatException,
    );
    await expectLater(s.fetchApplicants(), throwsFormatException);
    expect(api.rpcCalls.every((n) => n == 'access'), isTrue);
  });
  test('client will not persist privileged credentials', () {
    expect(
      () => api.validate(api.base, 'sb_secret_this_is_invalid'),
      throwsFormatException,
    );
    String token(String role) =>
        'stub.${base64Url.encode(utf8.encode(jsonEncode({'role': role})))}.stub';
    expect(
      () => api.validate(api.base, token('service_role')),
      throwsFormatException,
    );
    expect(() => api.validate(api.base, token('anon')), returnsNormally);
    expect(
      () => api.validate('http://example.org', api.key),
      throwsFormatException,
    );
  });
  test('unknown statuses never reuse an old account or offline grant', () async {
    for (final status in [null, 1, 'none', 'admin ', 'offline', 'sample']) {
      api.access = status;
      files['offline/${s.owner}'] = '{"enabled":true}';
      expect(await s.run(() => s.refresh(allowOffline: true)), isFalse);
      expect(s.role, 'access_error');
      expect(s.error, isEmpty);
      expect(s.live || s.offline || s.sample, isFalse);
      expect(files.containsKey('offline/${s.owner}'), isFalse);
    }
  });

  test('a successful login and a failed access lookup are separate', () async {
    s.clearAccess();
    api.disconnected = true;
    expect(await s.run(() => s.signIn(api.email, 'test-only', false)), isFalse);
    expect(s.role, 'check_failed');
    expect(s.live || s.offline, isFalse);
    api.disconnected = false;
    api.access = 'pending';
    expect(await s.run(() => s.refresh()), isTrue);
    expect(s.role, 'pending');
    expect(api.loginCalls, 1);
  });

  test('malformed status after login never becomes a dossier error', () async {
    s.clearAccess();
    api.access = 'unsupported';
    expect(await s.run(() => s.signIn(api.email, 'test-only', false)), isFalse);
    expect(s.role, 'access_error');
    expect(s.error, isEmpty);
    api.access = 'verify_age';
    expect(await s.run(() => s.refresh()), isTrue);
    expect(s.role, 'verify_age');
    expect(s.live || s.offline || s.admin, isFalse);
    expect(api.loginCalls, 1);
  });

  test('a damaged dossier is identified and not overwritten', () async {
    await draft();
    final file = 'files/${s.owner}';
    final all = object(jsonDecode(files[file]!));
    final name = '${s.active}.json';
    final report = object(jsonDecode(all[name]))..['status'] = 'invalid';
    all[name] = jsonEncode(report);
    final original = jsonEncode(all);
    files[file] = original;
    expect(await s.run(() => s.refresh()), isFalse);
    expect(s.role, 'vault_error');
    expect(s.live || s.offline, isFalse);
    expect(s.cases, isEmpty);
    expect(files[file], original);
    expect(s.error, isEmpty);
  });

  test('exact multiline context survives mail, user vault, cloud and export', () async {
    const text = '  Look at the parent company\n<script>alert(1)</script>\r\n  ';
    await s.draft('Juniper Atlas Ltd', 'juniper.example', 'Japan', purposes.first,
        extraDetails: text);
    await s.dispatch('mail');
    final mail = operations.firstWhere((c) => c.method == 'mail').arguments;
    expect(mail['text'], isNot(contains('<script>')));
    expect(jsonDecode(mail['text'])['extra_details'], text);
    await s.setAi(true);
    await s.importReply(sample.replaceFirst('INV-DEMO', s.active));
    expect(jsonEncode(api.jobs.last), isNot(contains('alert(1)')));
    await s.loadCases();
    expect(s.selected!.extraDetails, text);
    await s.exportFile(s.selected!, false, true);
    final raw = operations.last.arguments['text'];
    expect(jsonDecode(raw)['extra_details'], text);
    expect(raw, isNot(contains('<script>')));
    await s.exportFile(s.selected!, true, true);
    expect(operations.last.arguments['text'], contains('&lt;script&gt;'));
    await s.dispatch('api');
    expect(api.jobs.last['job']['extra_details'], text);
  });

  test('old summaries are upgraded offline and external copies cannot dispatch', () async {
    await draft();
    await s.dispatch('mail');
    await s.importReply(sample.replaceFirst('INV-DEMO', s.active));
    final name = '${s.active}.json';
    final key = 'files/${s.owner}';
    final old = s.selected!.toJson()
      ..['summary_kind'] = 'On-device TextRank'
      ..['summary'] = ['obsolete'];
    expect(old.containsKey('extra_details'), isFalse);
    old['facts'][0]['credibility_score'] = 0;
    files[key] = jsonEncode({name: jsonEncode(old), '${s.active}.md': 'obsolete'});
    await s.loadCases();
    expect(s.selected!.summary, contains('Juniper Atlas Ltd'));
    await s.exportFile(s.selected!, true, false);
    expect(operations.last.arguments['text'], isNot(contains('obsolete')));
    await expectLater(s.rescoreExport(jsonEncode(old)), throwsFormatException);
    old['task_id'] = 'INV-ARCHIVE';
    old['summary_kind'] = cloudSummary;
    await s.rescoreExport(jsonEncode(old));
    expect(s.selected!.summary, isNot(contains('obsolete')));
    expect(s.selected!.canSend, isFalse);
    expect(s.cases.length, 2);
    expect(api.jobs, isEmpty);
  });
}
