import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:math';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'core/dossier/models.dart';
import 'core/dossier/scoring.dart';
import 'services/backend.dart';
import 'services/muse_bridge.dart';

class Store extends ChangeNotifier {
  Store({Backend? backend}) : api = backend ?? Backend();
  final Backend api;
  String role = 'boot',
      worker = '',
      error = '',
      notice = '',
      active = '',
      guide = '';
  List<Investigation> cases = [];
  List<Json> applicants = [];
  int tab = 0;
  bool busy = false, ai = false;
  bool get admin => role == 'admin';
  bool get live => role == 'approved' || admin;
  bool get offline => role == 'offline';
  bool get sample => role == 'sample';
  Investigation? get selected =>
      cases.where((i) => i.taskId == active).firstOrNull;
  String get owner => api.owner;

  Future<bool> run(Future<void> Function() fn) async {
    if (busy) return false;
    busy = true;
    error = '';
    notice = '';
    notifyListeners();
    try {
      await fn();
      return true;
    } catch (e) {
      if (e is ApiError &&
          (e.status == 401 || e.status == 403) &&
          api.id.isNotEmpty &&
          (live || offline || role == 'verify_age')) {
        try {
          await leave();
        } catch (_) {
          clearAccess();
        }
      }
      error = friendly(e);
      if (role == 'boot') role = 'error';
      return false;
    } finally {
      busy = false;
      notifyListeners();
    }
  }

  void changeTab(int n) {
    tab = n;
    error = '';
    notice = '';
    notifyListeners();
    if (n == 3 && admin) run(fetchApplicants);
  }

  void open(String id) {
    active = id;
    changeTab(0);
  }

  Future<void> init() async {
    role = 'boot';
    CredibilityScorer.loadSuffixes(
      await rootBundle.loadString('assets/public_suffix_list.dat'),
    );
    guide = await rootBundle.loadString('assets/muse.md');
    await api.boot();
    if (!api.configured) {
      role = 'setup';
      return;
    }
    role = 'login';
    if (api.id.isNotEmpty) await refresh(allowOffline: true);
  }

  Future<void> signIn(String email, String pass, bool register) async {
    if (!await api.login(email, pass, register)) {
      notice = 'Check your email for the confirmation link, then sign in.';
      return;
    }
    await refresh();
  }

  Future<void> refresh({bool allowOffline = false}) async {
    if (api.id.isEmpty) {
      role = api.configured ? 'login' : 'setup';
      return;
    }
    final who = owner;
    Json info;
    try {
      info = object(await api.rpc('access'));
    } catch (e) {
      if ((e is IOException || e is TimeoutException) &&
          allowOffline &&
          (await Device.read('offline/$who'))['enabled'] == true) {
        await loadCases();
        role = 'offline';
        tab = 1;
        return;
      }
      if (e is ApiError && e.status == 401) {
        await leave();
      }
      rethrow;
    }
    final next = pick(info['role'], [
      'admin',
      'approved',
      'verify_age',
      'pending',
      'rejected',
      'unverified',
      'unconfigured',
      'apply',
    ]);
    if (next == 'admin' || next == 'approved') {
      worker = str(info['worker'], 200);
      await loadCases();
      await Device.save('offline/$who', {'enabled': true});
      ai = (await Device.read('settings/$who'))['ai'] == true;
    } else {
      clearAccess();
      await Device.save('offline/$who', null);
    }
    role = next;
    tab = 0;
  }

  Future<void> loadCases() async {
    final data = await Device.read('files/$owner');
    cases =
        data.entries
            .where((e) => e.key.endsWith('.json'))
            .map((e) => Investigation.fromJson(object(jsonDecode(e.value))))
            .toList()
          ..sort((a, b) => b.updatedAt.compareTo(a.updatedAt));
    active = cases.firstOrNull?.taskId ?? '';
  }

  Future<void> leave() async {
    final signOut = !sample && api.id.isNotEmpty;
    clearAccess();
    if (signOut) {
      try {
        await Device.save('offline/$owner', null);
      } finally {
        await api.logout();
      }
    }
  }

  void clearAccess() {
    cases = [];
    active = '';
    worker = '';
    applicants = [];
    ai = false;
    tab = 0;
    role = api.configured ? 'login' : 'setup';
  }

  Future<void> verifyLive() async {
    require(live, 'Confirm access before making changes.');
    final info = object(await api.rpc('access'));
    if (info['role'] != role || info['worker'] != worker) {
      clearAccess();
      await Device.save('offline/$owner', null);
      throw const FormatException('Access changed. Please sign in again.');
    }
  }

  Future<void> demo() async {
    final i = Investigation(
      taskId: 'INV-DEMO',
      targetName: 'Juniper Atlas Ltd',
      knownDomain: 'juniper.example',
      country: 'Example only',
      objective: purposes.first,
    );
    cases = [
      MuseResponseParser.merge(
        MuseBridge.sent(i, 'Sample'),
        await rootBundle.loadString('assets/example.json'),
      ),
    ];
    active = i.taskId;
    role = 'sample';
    tab = 0;
  }

  Future<void> apply(
    String name,
    String reason,
    DateTime? dob,
    bool attested,
  ) async {
    require(
      dob != null && isAdult(dob, DateTime.now()) && attested,
      'Applicants must be 18 or older and confirm their age.',
    );
    if (role == 'verify_age') {
      await api.rpc('verify_age', {
        'dob': dateOnly(dob!),
        'attested': attested,
      });
      await refresh();
      return;
    }
    require(role == 'apply', 'Review your access status first.');
    require(
      name.trim().length >= 2 && reason.trim().length >= 5,
      'Enter your full name and reason for applying.',
    );
    await api.rpc('apply', {
      'full_name': str(name, 100),
      'reason': str(reason, 600),
      'dob': dateOnly(dob!),
      'attested': attested,
    });
    await refresh();
  }

  Future<void> fetchApplicants() async {
    require(admin, 'Admin only.');
    applicants = [];
    await verifyLive();
    applicants = array(await api.rpc('applicants'), object);
  }

  Future<void> decide(String id, String value) async {
    require(admin, 'Admin only.');
    await verifyLive();
    await api.rpc('decide', {'applicant': id, 'decision': value});
    await fetchApplicants();
  }

  Future<void> setAi(bool value) async {
    require(live, 'Sign in first.');
    await Device.save('settings/$owner', {'ai': value});
    ai = value;
  }

  Future<void> save(Investigation i) async {
    require(live, 'A verified session is required.');
    final next = [i, ...cases.where((v) => v.taskId != i.taskId)];
    final files = <String, dynamic>{};
    for (final c in next) {
      files['${c.taskId}.json'] = pretty.convert(c.toJson());
      files['${c.taskId}.md'] = DossierExporter.toMarkdown(c);
    }
    await Device.save('files/$owner', files);
    cases = next;
    active = i.taskId;
  }

  Future<void> draft(
    String name,
    String domain,
    String country,
    String objective,
  ) async {
    await verifyLive();
    final target = str(name, 120), region = str(country, 80);
    require(
      RegExp(r"^[\p{L}\p{N} &().,'’+-]+$", unicode: true).hasMatch(target) &&
          RegExp(r"^[\p{L} .,'’-]+$", unicode: true).hasMatch(region),
      'Use a registered business name and country only.',
    );
    final random = Random.secure();
    final id = List.generate(
      8,
      (_) => random.nextInt(256).toRadixString(16).padLeft(2, '0'),
    ).join().toUpperCase();
    await save(
      Investigation(
        taskId: 'INV-$id',
        targetName: target,
        knownDomain: domainInput(domain),
        country: region,
        objective: pick(objective, purposes),
      ),
    );
    tab = 0;
  }

  Future<void> dispatch(String mode) async {
    final i = selected!;
    require(
      live && (i.canSend || i.waiting),
      'This investigation cannot start another round.',
    );
    await verifyLive();
    final job = MuseBridge.job(i);
    final text = pretty.convert(job), subject = MuseBridge.subject(i);
    if (mode == 'api') {
      require(i.canSend, 'Already sent.');
      final reply = await api.worker({'action': 'send', 'job': job});
      require(
        reply['accepted'] == true,
        'The email provider did not confirm dispatch.',
      );
    } else if (mode == 'mail') {
      await Device.action('mail', {
        'to': worker,
        'subject': subject,
        'text': text,
      });
    } else {
      await Clipboard.setData(
        ClipboardData(text: 'To: $worker\nSubject: $subject\n\n$text'),
      );
    }
    final description = {
      'api': 'Email accepted by provider',
      'copy': 'Copied · send manually',
      'mail': 'Mail opened · confirm send in mail',
    }[mode]!;
    if (!i.waiting) {
      await save(MuseBridge.sent(i, description));
    }
    notice = description;
  }

  Future<void> importReply(String raw) async {
    require(live, 'A verified session is required.');
    await verifyLive();
    final i = MuseResponseParser.merge(selected!, raw);
    await save(i);
    notifyListeners();
    if (ai && i.summary.isNotEmpty) {
      try {
        final claims = i.ranked
            .where((f) => f.conclusion)
            .map((f) => f.claim)
            .toSet()
            .take(40)
            .toList();
        final reply = await api.worker({'action': 'summary', 'claims': claims});
        final ids = array(
          reply['indexes'],
          (n) => numIn(n, 0, claims.length - 1),
          4,
        );
        require(ids.isNotEmpty, 'Empty selection');
        final updated = i.copy()
          ..summary = ids.toSet().map((n) => claims[n]).toList()
          ..summaryKind = 'Gemini · extractive';
        updated.touch();
        await save(updated);
      } catch (_) {
        notice = 'Cloud selection unavailable. Saved the on-device summary.';
      }
    }
  }

  Future<void> finish(bool blocked) async {
    await verifyLive();
    final i = selected!.copy();
    i.status = blocked ? 'blocked' : 'completed';
    i.delivery = '';
    i.touch();
    await save(i);
  }

  Future<void> exportFile(Investigation i, bool md, bool share) async {
    require(live || offline, 'Sign in to export.');
    final name = i.taskId + (md ? '.md' : '.json');
    final text = (await Device.read('files/$owner'))[name];
    require(text is String, 'File is no longer available.');
    await Device.action(share ? 'share' : 'export', {
      'name': name,
      'text': text,
    });
  }
}
