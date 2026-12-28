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

// Only these roles can come from the server. Never accept UI-only states
// such as "offline" or "sample" from a remote response.
const _serverRoles = <String>{
  'admin', 'approved', 'verify_age', 'pending',
  'rejected', 'unverified', 'unconfigured', 'apply',
};

class _WorkspaceIssue implements Exception {
  final String screen;
  const _WorkspaceIssue(this.screen);
}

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
    } on _WorkspaceIssue catch (issue) {
      // Gate shows a persistent, specific error instead of a password prompt.
      clearAccess();
      role = issue.screen;
      return false;
    } catch (e) {
      if (role == 'checking') role = 'check_failed';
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
    if (api.id.isNotEmpty) {
      role = 'checking';
      await refresh(allowOffline: true);
    }
  }

  Future<void> signIn(String email, String pass, bool register) async {
    if (!await api.login(email, pass, register)) {
      notice = 'Check your email for the confirmation link, then sign in.';
      return;
    }
    // The password step succeeded. Discard the login form now, even if the
    // separate workspace check takes a while or the network drops.
    clearAccess();
    role = 'checking';
    notifyListeners();
    await refresh();
  }

  Future<Json> _accessInfo() async {
    try {
      final info = object(await api.rpc('access'));
      final status = info['role'];
      if (status is! String || !_serverRoles.contains(status)) {
        throw const FormatException('Unknown workspace role.');
      }
      if (status == 'admin' || status == 'approved') {
        str(info['worker'], 200);
      }
      return info;
    } on FormatException {
      // Do not fall back to cached permissions on an invalid online reply.
      clearAccess();
      role = 'access_error';
      await Device.save('offline/$owner', null);
      throw const _WorkspaceIssue('access_error');
    }
  }

  Future<void> refresh({bool allowOffline = false}) async {
    if (api.id.isEmpty) {
      role = api.configured ? 'login' : 'setup';
      return;
    }
    final who = owner;
    Json info;
    try {
      info = await _accessInfo();
    } catch (e) {
      if ((e is IOException || e is TimeoutException) &&
          allowOffline &&
          (await Device.read('offline/$who'))['enabled'] == true) {
        await loadCases();
        role = 'offline';
        tab = 1;
        return;
      }
      if (e is ApiError && (e.status == 401 || e.status == 403)) {
        await leave();
      }
      rethrow;
    }
    final next = info['role'] as String;
    if (next == 'admin' || next == 'approved') {
      worker = str(info['worker'], 200);
      await loadCases();
      try {
        ai = (await Device.read('settings/$who'))['ai'] == true;
        await Device.save('offline/$who', {'enabled': true});
      } on FormatException {
        throw const _WorkspaceIssue('vault_error');
      } on PlatformException {
        throw const _WorkspaceIssue('vault_error');
      }
    } else {
      clearAccess();
      await Device.save('offline/$who', null);
    }
    role = next;
    tab = 0;
  }

  Investigation _readDossier(String raw) {
    final i = Investigation.fromJson(object(jsonDecode(raw)));
    // Upgrade in memory so even offline exports reflect the new rubric.
    // The next normal save persists the new JSON/Markdown pair atomically.
    if (i.facts.isNotEmpty && i.summaryKind != localSummary &&
        i.summaryKind != cloudSummary) {
      CredibilityScorer.refresh(i);
    }
    return i;
  }

  Future<void> rescoreExport(String raw) async {
    await verifyLive();
    require(utf8.encode(raw).length <= 512000, 'The file exceeds 500 KB.');
    final Investigation i;
    try {
      i = Investigation.fromJson(object(jsonDecode(raw)));
    } on TypeError {
      throw const FormatException('Choose a saved Tracefile dossier JSON file.');
    }
    require(RegExp(r'^INV-[A-Z0-9]{3,32}$').hasMatch(i.taskId) &&
        i.facts.isNotEmpty && i.depth <= i.maxDepth && i.rounds <= i.maxRounds,
        'Choose a Tracefile dossier containing evidence.');
    require(!cases.any((c) => c.taskId == i.taskId),
        'This investigation is already in Files.');
    final now = DateTime.now().toUtc();
    for (final f in i.facts) {
      final date = f.dateFoundOnPage;
      require(date == null ||
          !DateTime.utc(date.year, date.month, date.day).isAfter(now),
          'Future source date.');
    }
    // Imported data cannot resume a job, overwrite a task or select a provider.
    i.status = 'completed';
    i.delivery = 'Rescored from a saved dossier';
    CredibilityScorer.refresh(i, asOf: now);
    await save(i);
    notice = 'Dossier rescored and saved in Files.';
  }

  Future<void> loadCases() async {
    try {
      final data = await Device.read('files/$owner');
      // Decode the entire snapshot before exposing it. Never overwrite a file
      // just because this version cannot interpret its fields.
      final loaded = data.entries
          .where((e) => e.key.endsWith('.json'))
          .map((e) => _readDossier(e.value))
          .toList()
        ..sort((a, b) => b.updatedAt.compareTo(a.updatedAt));
      cases = loaded;
      active = cases.firstOrNull?.taskId ?? '';
    } on FormatException {
      throw const _WorkspaceIssue('vault_error');
    } on TypeError {
      throw const _WorkspaceIssue('vault_error');
    } on PlatformException {
      throw const _WorkspaceIssue('vault_error');
    }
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
    final info = await _accessInfo();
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
      files['${c.taskId}.json'] = safeJson(c.toJson());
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
    String objective, {
    String extraDetails = '',
  }) async {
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
        extraDetails: extraDetails,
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
    final text = safeJson(job), subject = MuseBridge.subject(i);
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
        // The model can prioritize eligible findings, never drop a topic,
        // add a claim, or receive the private brief or excluded records.
        final claims = i.summary;
        final reply = await api.worker({'action': 'summary', 'claims': claims});
        final ids = array(
          reply['indexes'],
          (n) => numIn(n, 0, claims.length - 1),
          4,
        );
        require(ids.isNotEmpty, 'Empty selection');
        final updated = i.copy()
          ..summary = {...ids.map((n) => claims[n]), ...claims}.toList()
          ..summaryKind = cloudSummary;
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
    final raw = (await Device.read('files/$owner'))['${i.taskId}.json'];
    require(raw is String, 'File is no longer available.');
    final stored = _readDossier(raw);
    final text = md ? DossierExporter.toMarkdown(stored) : safeJson(stored.toJson());
    await Device.action(share ? 'share' : 'export', {
      'name': name,
      'text': text,
    });
  }
}
