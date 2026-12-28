import 'dart:convert';
import '../core/dossier/models.dart';
import '../core/dossier/scoring.dart';
import '../core/dossier/planning.dart';

const pretty = JsonEncoder.withIndent('  ');

// Escapes decode back to exactly the original text. This also protects
// messages copied from plain text into an HTML mail composer.
String safeJson(Json data) => pretty.convert(data)
    .replaceAll('&', r'\u0026')
    .replaceAll('<', r'\u003c')
    .replaceAll('>', r'\u003e')
    .replaceAll('\u2028', r'\u2028')
    .replaceAll('\u2029', r'\u2029');

class MuseBridge {
  static String subject(Investigation i) => '[INVESTIGATE #${i.taskId}]';
  static Json job(Investigation i) {
    require(
      i.canSend || i.waiting,
      'This investigation reached its limit or was closed.',
    );
    final seen = i.seenUrls.map(urlKey).toSet();
    final urls = <String>[
      if (i.knownDomain.isNotEmpty) 'https://${i.knownDomain}/',
      ...i.leads.where((l) => l.status == 'pending').map((l) => l.url),
    ].where((s) => seen.add(urlKey(s))).take(15).toList();
    return {
      'task_id': i.taskId,
      'depth': i.depth + (i.waiting ? 0 : 1),
      'max_depth': i.maxDepth,
      'target_name': i.targetName,
      'known_domain': i.knownDomain,
      'country': i.country,
      'objective': i.objective,
      'urls_to_check': urls,
      if (i.extraDetails.isNotEmpty) 'extra_details': i.extraDetails,
      'search_queries': ResearchPlan(i.extraDetails).queries(i),
      'seen_urls': i.seenUrls,
    };
  }

  static Investigation sent(Investigation current, String via) {
    require(current.canSend, 'This task is already waiting or at its limit.');
    final i = current.copy();
    i.rounds++;
    i.depth++;
    i.status = 'waiting_for_muse';
    i.delivery = via;
    i.touch();
    return i;
  }
}

class MuseResponseParser {
  static Investigation merge(
    Investigation current,
    String payload, {
    DateTime? now,
  }) {
    require(
      current.waiting &&
          current.depth <= current.maxDepth &&
          current.rounds <= current.maxRounds,
      'This task is not waiting for a reply.',
    );
    require(utf8.encode(payload).length <= 512000, 'The reply exceeds 500 KB.');
    final Json m;
    try {
      m = object(jsonDecode(payload));
    } on FormatException {
      throw const FormatException(
        'Expected a single JSON object. Remove any message text or code fences around the reply.',
      );
    }
    keys(m, [
      'task_id',
      'depth',
      'facts',
      'checked_urls',
      'new_leads',
      'blocked_or_captcha',
    ]);
    require(
      m['task_id'] == current.taskId &&
          numIn(m['depth'], 1, current.maxDepth) == current.depth,
      'Wrong investigation or depth. No changes saved.',
    );
    final facts = array(
      m['facts'],
      (v) => Fact.fromJson(object(v), worker: true),
      60,
    );
    final leads = array(
      m['new_leads'],
      (v) => Lead.fromJson(object(v), worker: true),
      30,
    );
    final blocked = array(
      m['blocked_or_captcha'],
      (v) => BlockedUrl.fromJson(object(v)),
      30,
    );
    final checked = array(m['checked_urls'], publicUrl, 60);
    final i = current.copy();
    final before = i.seenUrls.map(urlKey).toSet();
    final seen = {...before}, dead = <String>{}, unique = <String>{};
    final today = (now ?? DateTime.now()).toUtc();
    void record(String url) {
      if (seen.add(urlKey(url))) i.seenUrls.add(url);
    }

    for (final b in blocked) {
      final k = urlKey(b.url);
      if (!before.contains(k) && dead.add(k)) {
        i.blockedUrls.add(b);
        record(b.url);
      }
    }
    for (final f in facts) {
      final k = urlKey(f.sourceUrl);
      require(!dead.contains(k), 'A blocked URL cannot be used as evidence.');
      final dt = f.dateFoundOnPage;
      require(
        dt == null || !DateTime.utc(dt.year, dt.month, dt.day).isAfter(today),
        'Future source date.',
      );
      if (!before.contains(k) &&
          unique.add('$k|${f.category}|${normalized(f.claim)}')) {
        i.facts.add(f);
        record(f.sourceUrl);
      }
    }
    checked.forEach(record);
    i.leads = i.leads.map((l) {
      final k = urlKey(l.url);
      return dead.contains(k)
          ? l.mark('dead_end')
          : seen.contains(k)
          ? l.mark('checked')
          : l;
    }).toList();
    final known = {...seen, ...i.leads.map((l) => urlKey(l.url))};
    for (final l in leads) {
      if (!known.add(urlKey(l.url))) continue;
      if (i.depth >= i.maxDepth || i.rounds >= i.maxRounds) {
        i.blockedUrls.add(BlockedUrl(l.url, 'Depth or round limit'));
      } else {
        i.leads.add(l);
      }
    }
    CredibilityScorer.refresh(i, asOf: today);
    i.status = 'ready_for_summary';
    i.delivery = 'Reply imported';
    i.touch();
    return i;
  }
}
