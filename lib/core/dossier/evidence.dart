import 'models.dart';
import 'planning.dart';

// Infer only from recognizable public document origins, never from the prose
// of a claim or the user's brief. Retain the worker's label in the JSON.
String evidenceType(Fact f) {
  if (f.sourceType != 'other') return f.sourceType;
  final uri = Uri.parse(f.sourceUrl);
  final h = uri.host, p = uri.path.toLowerCase();
  bool under(String suffix) => h == suffix || h.endsWith('.$suffix');
  if (under('uscourts.gov') ||
      (under('courtlistener.com') &&
          (h == 'storage.courtlistener.com' ||
           RegExp(r'^/(docket|opinion|recap)/').hasMatch(p))) ||
      (under('justia.com') && p.startsWith('/cases/')) ||
      (under('archive.org') && p.contains('/gov.uscourts.')) ||
      (under('govinfo.gov') && p.contains('/uscourts-')) ||
      (under('supremecourt.gov') && p.contains('/docket'))) {
    return 'court_filing';
  }
  if (RegExp(r'\.(gov|gov\.uk|gov\.au|gc\.ca|go\.jp)$').hasMatch(h)) {
    return 'government';
  }
  return f.sourceType;
}

String canonical(String s) => normalized(s)
    .replaceAll(RegExp(r'[,\.]'), '')
    .replaceAll(RegExp(r'\blimited liability company\b'), 'llc')
    .replaceAll(RegExp(r'\bincorporated\b'), 'inc')
    .replaceAll(RegExp(r'\bcorporation\b'), 'corp')
    .replaceAll(RegExp(r'\blimited\b'), 'ltd')
    .replaceAll(RegExp(r'\s+'), ' ')
    .trim();

final _form = RegExp(r'\b(llc|inc|corp|ltd|plc|llp|lp|gmbh|ag|pty)\b');
final _historic = RegExp(
  r'\b(legacy|predecessor|defunct|dissolved|inactive|formerly known as|former legal name|former entity|historical record|prior entity|no longer registered)\b',
);
final _ownership = RegExp(r'\b(owned by|subsidiary of|parent company|parent entity|ownership)\b');
final _registration = RegExp(
  r'\b(incorporated|incorporation|limited liability company|organized (?:in|under)|registered in|registration|formed in|[a-z]+ llc under the laws)\b',
);
final _hq = RegExp(r'\b(headquarters|headquartered|principal (?:place of business|office|executive offices?)|hq)\b');

Set<String> subjects(Fact f) {
  final t = normalized(f.claim);
  final topics = <String>{
    if (f.category == 'legal_name') 'legal name',
    if (_ownership.hasMatch(t)) 'ownership',
    if (RegExp(r'\bregistered agent\b|\bagent for service\b').hasMatch(t))
      'registered agent',
    if (RegExp(r'\bregistered (office|address)\b').hasMatch(t))
      'registered office',
    if (_hq.hasMatch(t)) 'principal office / headquarters',
    if (f.category == 'registration' || _registration.hasMatch(t))
      'registration',
    if (const {'complaint', 'petition', 'review'}.contains(f.category))
      f.category,
  };
  return topics.isEmpty ? {f.category} : topics;
}

const _objectives = [
  ['registered office', 'registered agent', 'principal office / headquarters', 'legal name', 'registration', 'ownership', 'address'],
  ['legal name', 'registration', 'registered office', 'ownership'],
  ['complaint', 'petition', 'review'],
  ['review', 'complaint', 'petition'],
  ['ownership', 'legal name', 'registration', 'registered office'],
];
const _topicFocus = [
  ['registered office', 'registered agent'],
  ['ownership'],
  ['legal name'],
  ['complaint'],
  ['principal office / headquarters'],
  ['registration'],
  ['petition'],
  ['review'],
];

class EvidenceContext {
  final ResearchPlan plan;
  final List<String> priorities;
  final String target;
  String? form;
  EvidenceContext(Investigation i, List<Fact> facts)
      : plan = ResearchPlan(i.extraDetails),
        priorities = [],
        target = canonical(i.targetName).replaceFirst(
          RegExp(r' (llc|inc|corp|ltd|plc|llp|lp|gmbh|ag|pty)$'), '',
        ) {
    for (final term in plan.topics) {
      priorities.addAll(_topicFocus[topicRules.values.toList().indexOf(term)]);
    }
    final objective = purposes.indexOf(i.objective);
    if (objective >= 0) priorities.addAll(_objectives[objective]);

    // An explicit target suffix wins. Otherwise anchor the legal form only
    // on a high-match primary source about the actual target.
    form = _targetForm(canonical(i.targetName));
    if (form != null) return;
    final anchors = facts.where((f) =>
        f.entityMatchConfidence == 'high' &&
        weights[evidenceType(f)]! >= 45 &&
        !_historic.hasMatch(normalized(f.claim)) &&
        _targetForm(canonical(f.claim)) != null).toList()
      ..sort((a, b) {
        if ((a.category == 'legal_name') != (b.category == 'legal_name')) {
          return a.category == 'legal_name' ? -1 : 1;
        }
        final date = (b.dateFoundOnPage?.millisecondsSinceEpoch ?? 0)
            .compareTo(a.dateFoundOnPage?.millisecondsSinceEpoch ?? 0);
        if (date != 0) return date;
        final authority = weights[evidenceType(b)]!.compareTo(weights[evidenceType(a)]!);
        return authority != 0 ? authority : a.claim.compareTo(b.claim);
      });
    if (anchors.isNotEmpty) form = _targetForm(canonical(anchors.first.claim));
  }

  String? _targetForm(String claim) {
    final match = RegExp('(?:^| )' + RegExp.escape(target) + ' ' + _form.pattern)
        .firstMatch(claim);
    return match?[1];
  }

  String review(Fact f) {
    final claim = canonical(f.claim);
    final other = _targetForm(claim);
    if (_historic.hasMatch(normalized(f.claim)) ||
        (form != null && other != null && form != other)) {
      return 'Possible legacy or different entity';
    }
    if (f.category == 'legal_name' && !(' $claim ').contains(' $target ')) {
      return 'Legal name differs from the requested company';
    }
    if (plan.excludes(claim)) return 'Outside the requested jurisdiction focus';
    return '';
  }

  int priority(Set<String> topics) {
    final index = priorities.indexWhere(topics.contains);
    return index < 0 ? 100 : index;
  }
}

// Conservative equivalence. Keep qualifiers, numbers, negation, subject,
// owner and address role. Never compare just a shared company or city.
String assertionKey(Fact f) {
  var t = f.category == 'legal_name'
      ? canonical(f.claim)
      : normalized(f.claim).replaceFirst(RegExp(r'[.]$'), '');
  if (_ownership.hasMatch(t)) {
    t = t.replaceAll(RegExp(r', (?=llc\b|inc\b|corp\b|ltd\b)'), ' ')
        .replaceAll(RegExp(r'\b(?:is |became )?a wholly owned subsidiary of\b'), 'is wholly owned by')
        .replaceAll(RegExp(r'\bhas been wholly owned by\b'), 'is wholly owned by');
  }
  if (_hq.hasMatch(t) && RegExp(r'\b\d+\s+\w+').hasMatch(t)) {
    t = t.replaceAll(_hq, 'headquarters')
        .replaceAll(RegExp(r'\s+(?:is|was stated as|are|is located|was listed as)?\s*at\s+'), ' at ')
        .replaceAll(RegExp(r'\bavenue\b'), 'ave')
        .replaceAll(RegExp(r'\bstreet\b'), 'st')
        .replaceAll(RegExp(r'\broad\b'), 'rd');
  }
  return f.category + '|' + t;
}

// Partial support requires the target and a matching named owner or street.
// Never treat the year, legal form, ownership share or jurisdiction as proven
// by fragment overlap.
String? supportFragment(Fact f, EvidenceContext? context) {
  if (context == null || f.entityMatchConfidence != 'high' ||
      const {'complaint', 'review', 'petition'}.contains(f.category)) return null;
  final t = canonical(f.claim);
  if (!(' $t ').contains(' ' + context.target + ' ') ||
      RegExp(r'\b(not|never|no|former|previously|alleged|denied|may|might|proposed|sold)\b')
          .hasMatch(t)) return null;
  final owner = RegExp(
    r'\b(?:owned by|subsidiary of) ([a-z0-9 &-]{1,80}?\b(?:llc|inc|ltd|corp|gmbh|plc))\b',
  ).firstMatch(t);
  if (owner != null) return 'owner|' + owner[1]!;
  if (_hq.hasMatch(t) && !t.contains('agent') && !t.contains('registered office')) {
    final address = RegExp(
      r'\b(\d+\s+[a-z0-9 -]{1,50}?\s+(?:street|avenue|drive|road|boulevard|lane|ave|st|rd|dr|blvd)\s+[a-z -]{2,45}?)\s+(?:[a-z]{2}|[a-z]+)\s+(\d{5})\b',
    ).firstMatch(t);
    if (address != null) return 'hq|' + address[1]! + '|' + address[2]!;
  }
  return null;
}
