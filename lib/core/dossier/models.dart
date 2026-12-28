typedef Json = Map<String, dynamic>;
const categories = {
  'address',
  'legal_name',
  'registration',
  'complaint',
  'petition',
  'review',
  'other',
};
const weights = {
  'official_registry': 55,
  'court_filing': 55,
  'government': 50,
  'company_site': 45,
  'news': 40,
  'petition': 30,
  'review': 20,
  'forum': 10,
  'other': 10,
};
const tags = {
  'verify_address',
  'check_registry',
  'check_complaint',
  'check_parent_company',
};
const outcomes = [
  'verified',
  'probable',
  'lead',
  'low_credibility',
  'contradicted',
];
const phases = [
  'draft',
  'waiting_for_muse',
  'ready_for_summary',
  'completed',
  'blocked',
];
const purposes = [
  'Registered office and company filings',
  'Legal name and registration',
  'Public complaints and petitions',
  'Published business reviews',
  'Parent company and public filings',
];
const scope =
    'Public business records only. Use corporate offices, filings, petitions and reviews. Exclude people, homes, private contact details and restricted sources.';
void require(bool valid, String message) {
  if (!valid) throw FormatException(message);
}

Json object(dynamic v) {
  require(v is Json, 'Expected a JSON object.');
  return v as Json;
}

void keys(Json m, List<String> fields, [List<String> extra = const []]) {
  require(
    fields.every(m.containsKey) &&
        m.keys.every((k) => fields.contains(k) || extra.contains(k)),
    'Unexpected or missing fields. Check the Muse guide.',
  );
}

String str(dynamic s, [int max = 1000]) {
  require(
    s is String &&
        s.trim().isNotEmpty &&
        s.length <= max &&
        !RegExp(r'[\x00-\x1F\x7F\u202A-\u202E\u2066-\u2069]').hasMatch(s),
    'Expected nonempty text up to $max characters.',
  );
  return (s as String).trim();
}

String pick(dynamic v, Iterable<String> options) {
  require(
    v is String && options.contains(v),
    'Invalid category, status or tag.',
  );
  return v as String;
}

int numIn(dynamic v, int a, int b) {
  require(v is int && v >= a && v <= b, 'Expected an integer from $a to $b.');
  return v as int;
}

List<T> array<T>(dynamic v, T Function(dynamic) parse, [int max = 1000]) {
  require(
    v is List && v.length <= max,
    'Expected a list of at most $max entries.',
  );
  return (v as List).map<T>(parse).toList();
}

String dateOnly(DateTime d) => d.toIso8601String().substring(0, 10);
DateTime? parseDate(dynamic v) {
  if (v == null) return null;
  final s = str(v, 10);
  final d = DateTime.tryParse(s);
  require(
    d != null && dateOnly(d) == s,
    'Use a real date in YYYY-MM-DD format or null.',
  );
  return d;
}

String publicUrl(dynamic v) {
  final s = str(v, 2048), u = Uri.tryParse(s);
  require(
    u != null &&
        (u.scheme == 'https' || u.scheme == 'http') &&
        u.hasAuthority &&
        u.userInfo.isEmpty &&
        !s.contains('\\') &&
        !s.contains(' ') &&
        (!u.hasPort || u.port == (u.scheme == 'https' ? 443 : 80)),
    'Public HTTP or HTTPS sources only.',
  );
  final h = u!.host;
  require(
    h.length <= 253 &&
        RegExp(
          r'^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$',
        ).hasMatch(h) &&
        !RegExp(
          r'\.(local|internal|localhost|onion|lan|home|ts\.net|arpa)$',
        ).hasMatch(h),
    'Private hosts and IP addresses are excluded.',
  );
  return u.toString();
}

String domainInput(String s) {
  if (s.trim().isEmpty) return '';
  final h = s
      .trim()
      .toLowerCase()
      .replaceFirst(RegExp('^https?://'), '')
      .replaceFirst(RegExp(r'/$'), '');
  require(
    !h.contains(RegExp('[/?#:@]')),
    'Enter a company domain without a path.',
  );
  return Uri.parse(publicUrl('https://$h')).host;
}

String urlKey(String url) {
  final u = Uri.parse(publicUrl(url)),
      h = u.host.replaceFirst(RegExp(r'^www\.'), ''),
      p = u.normalizePath().path.replaceFirst(RegExp(r'/+$'), '');
  final args =
      u.query
          .split('&')
          .where(
            (s) =>
                s.isNotEmpty &&
                !RegExp(
                  r'^(utm_[^=]*|fbclid|gclid|msclkid)=',
                  caseSensitive: false,
                ).hasMatch(s),
          )
          .toList()
        ..sort();
  return '$h$p' + (args.isEmpty ? '' : '?' + args.join('&'));
}

class Fact {
  final String claim,
      category,
      sourceUrl,
      sourceType,
      entityMatchConfidence,
      status;
  final DateTime? dateFoundOnPage;
  final int credibilityScore;
  final List<String> conflictsWith;
  // Local annotation only. Never accept a worker's assessment of relevance.
  final String reviewNote;
  const Fact({
    required this.claim,
    required this.category,
    required this.sourceUrl,
    required this.sourceType,
    required this.entityMatchConfidence,
    this.dateFoundOnPage,
    this.credibilityScore = 0,
    this.status = 'lead',
    this.conflictsWith = const [],
    this.reviewNote = '',
  });
  factory Fact.fromJson(Json m, {bool worker = false}) {
    keys(
      m,
      [
        'claim',
        'category',
        'source_url',
        'source_type',
        'date_found_on_page',
        'entity_match_confidence',
      ],
      [
        'conflicts_with',
        if (!worker) ...['credibility_score', 'status', 'review_note'],
      ],
    );
    return Fact(
      claim: str(m['claim'], 700),
      category: pick(m['category'], categories),
      sourceUrl: publicUrl(m['source_url']),
      sourceType: pick(m['source_type'], weights.keys),
      dateFoundOnPage: parseDate(m['date_found_on_page']),
      entityMatchConfidence: pick(m['entity_match_confidence'], [
        'high',
        'medium',
        'low',
      ]),
      credibilityScore: numIn(m['credibility_score'] ?? 0, 0, 100),
      status: pick(m['status'] ?? 'lead', outcomes),
      reviewNote: m.containsKey('review_note') ? str(m['review_note'], 150) : '',
      conflictsWith: m.containsKey('conflicts_with')
          ? array(m['conflicts_with'], (s) => str(s, 700), 8)
          : [],
    );
  }
  Json toJson() => {
    'claim': claim,
    'category': category,
    'source_url': sourceUrl,
    'source_type': sourceType,
    'date_found_on_page': dateFoundOnPage == null
        ? null
        : dateOnly(dateFoundOnPage!),
    'entity_match_confidence': entityMatchConfidence,
    'credibility_score': credibilityScore,
    'status': status,
    'conflicts_with': conflictsWith,
    if (reviewNote.isNotEmpty) 'review_note': reviewNote,
  };
  Fact scored(int score, String result, {String note = ''}) => Fact(
    reviewNote: note,
    claim: claim,
    category: category,
    sourceUrl: sourceUrl,
    sourceType: sourceType,
    entityMatchConfidence: entityMatchConfidence,
    dateFoundOnPage: dateFoundOnPage,
    credibilityScore: score,
    status: result,
    conflictsWith: conflictsWith,
  );
  bool get conclusion => status == 'verified' || status == 'probable';
}

class Lead {
  final String url, reason, tag, status;
  const Lead(this.url, this.reason, this.tag, [this.status = 'pending']);
  factory Lead.fromJson(Json m, {bool worker = false}) {
    keys(m, ['url', 'reason', 'tag'], ['status']);
    return Lead(
      publicUrl(m['url']),
      str(m['reason'], 400),
      pick(m['tag'], tags),
      pick(
        m.containsKey('status') ? m['status'] : 'pending',
        worker ? ['pending'] : ['pending', 'checked', 'dead_end'],
      ),
    );
  }
  Lead mark(String value) => Lead(url, reason, tag, value);
  Json toJson() => {'url': url, 'reason': reason, 'tag': tag, 'status': status};
}

class BlockedUrl {
  final String url, reason;
  const BlockedUrl(this.url, this.reason);
  factory BlockedUrl.fromJson(Json m) {
    keys(m, ['url', 'reason']);
    return BlockedUrl(publicUrl(m['url']), str(m['reason'], 300));
  }
  Json toJson() => {'url': url, 'reason': reason};
}

const detailsLimit = 2000;

// Keep the exact submitted value. Multiline input permits tabs and CR/LF,
// but not hidden direction overrides, other controls or broken UTF-16.
String checkedDetails(dynamic value) {
  require(
    value is String &&
        value.length <= detailsLimit &&
        !RegExp(
          r'[\x00-\x08\x0B\x0C\x0E-\x1F\x7F-\x9F\u202A-\u202E\u2066-\u2069\uD800-\uDFFF]',
          unicode: true,
        ).hasMatch(value),
    'Use up to 2,000 characters without hidden control characters.',
  );
  return value as String;
}

class Investigation {
  final String taskId, targetName, knownDomain, country, objective, extraDetails;
  final int maxDepth, maxRounds;
  int depth, rounds, version;
  String status, delivery, summaryKind;
  DateTime updatedAt;
  List<String> seenUrls, summary;
  List<Fact> facts;
  List<Lead> leads;
  List<BlockedUrl> blockedUrls;
  Investigation({
    required this.taskId,
    required this.targetName,
    required this.knownDomain,
    required this.country,
    required this.objective,
    String extraDetails = '',
    this.status = 'draft',
    this.depth = 0,
    this.rounds = 0,
    this.maxDepth = 3,
    this.maxRounds = 3,
    this.version = 1,
    this.delivery = '',
    this.summaryKind = '',
    DateTime? updatedAt,
    List<String>? seenUrls,
    List<String>? summary,
    List<Fact>? facts,
    List<Lead>? leads,
    List<BlockedUrl>? blockedUrls,
  }) : extraDetails = checkedDetails(extraDetails),
       updatedAt = updatedAt ?? DateTime.now().toUtc(),
       seenUrls = seenUrls ?? [],
       summary = summary ?? [],
       facts = facts ?? [],
       leads = leads ?? [],
       blockedUrls = blockedUrls ?? [];
  factory Investigation.fromJson(Json m) => Investigation(
    taskId: str(m['task_id'], 50),
    targetName: str(m['target_name'], 120),
    knownDomain: domainInput(m['known_domain'] as String),
    country: str(m['country'], 80),
    objective: pick(m['objective'], purposes),
    extraDetails: m.containsKey('extra_details') ? checkedDetails(m['extra_details']) : '',
    status: pick(m['status'], phases),
    depth: numIn(m['depth'], 0, 3),
    rounds: numIn(m['rounds'], 0, 3),
    maxDepth: numIn(m['max_depth'], 1, 3),
    maxRounds: numIn(m['max_rounds'], 1, 3),
    seenUrls: array(m['seen_urls'], publicUrl),
    facts: array(m['facts'], (v) => Fact.fromJson(object(v))),
    leads: array(m['leads'], (v) => Lead.fromJson(object(v))),
    blockedUrls: array(
      m['blocked_urls'],
      (v) => BlockedUrl.fromJson(object(v)),
    ),
    updatedAt: DateTime.parse(m['updated_at']),
    version: numIn(m['version'], 1, 1000000),
    delivery: m['delivery'] as String,
    summaryKind: m['summary_kind'] as String,
    summary: array(m['summary'], (s) => str(s, 700)),
  );
  Json toJson() => {
    'task_id': taskId,
    'target_name': targetName,
    'known_domain': knownDomain,
    'country': country,
    'objective': objective,
    if (extraDetails.isNotEmpty) 'extra_details': extraDetails,
    'status': status,
    'depth': depth,
    'rounds': rounds,
    'max_depth': maxDepth,
    'max_rounds': maxRounds,
    'version': version,
    'updated_at': updatedAt.toUtc().toIso8601String(),
    'seen_urls': seenUrls,
    'facts': facts.map((f) => f.toJson()).toList(),
    'leads': leads.map((l) => l.toJson()).toList(),
    'blocked_urls': blockedUrls.map((b) => b.toJson()).toList(),
    'delivery': delivery,
    'summary': summary,
    'summary_kind': summaryKind,
  };
  void touch() {
    version++;
    updatedAt = DateTime.now().toUtc();
  }

  Investigation copy() => Investigation.fromJson(toJson());
  bool get canSend =>
      ['draft', 'ready_for_summary'].contains(status) &&
      rounds < maxRounds &&
      depth < maxDepth;
  bool get waiting => status == 'waiting_for_muse';
  int get top =>
      facts.fold(0, (a, b) => a > b.credibilityScore ? a : b.credibilityScore);
  List<Fact> get ranked =>
      facts.toList()
        ..sort((a, b) {
          final score = b.credibilityScore.compareTo(a.credibilityScore);
          if (score != 0) return score;
          final claim = a.claim.compareTo(b.claim);
          return claim != 0 ? claim : a.sourceUrl.compareTo(b.sourceUrl);
        });
}
