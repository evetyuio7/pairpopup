import 'dart:math';
import 'models.dart';

import 'planning.dart';
import 'evidence.dart';

class CredibilityScorer {
  static Set<String> _suffixes = {};
  static void loadSuffixes(String data) {
    _suffixes = data
        .split('\n')
        .map((s) => s.trim())
        .where((s) => s.isNotEmpty && !s.startsWith('//'))
        .toSet();
  }

  static String domain(String url) {
    final h = Uri.parse(url).host.split('.');
    var n = 1;
    for (var i = 0; i < h.length; i++) {
      final tail = h.skip(i).join('.');
      if (_suffixes.contains('!$tail')) {
        n = h.length - i - 1;
        break;
      }
      if (_suffixes.contains(tail)) {
        n = h.length - i;
        break;
      }
      if (i > 0 && _suffixes.contains('*.$tail')) {
        n = h.length - i + 1;
        break;
      }
    }
    return h.skip(max(0, h.length - n - 1)).join('.');
  }

  static Fact score(
    Fact fact,
    List<Fact> allFacts, {
    DateTime? asOf,
    Investigation? investigation,
  }) {
    final context = investigation == null
        ? null
        : EvidenceContext(investigation, [...allFacts, fact]);
    final rows = _prepare([...allFacts, fact], context);
    return _score(rows.last, rows, (asOf ?? DateTime.now()).toUtc());
  }

  static List<_Evidence> _prepare(List<Fact> facts, EvidenceContext? context) {
    final rows = facts.map((f) => _Evidence(f, context)).toList();
    final families = <String, String>{};
    for (final row in rows) {
      final type = evidenceType(row.fact);
      if (type == 'court_filing' || type == 'company_site') {
        families[row.host] = type;
      }
    }
    for (final row in rows) {
      row.publisher = families[row.host] ?? row.host;
      row.contradicted = rows.any((other) =>
          other.note.isEmpty && other.match >= row.match &&
          other.fact.entityMatchConfidence != 'low' &&
          other.weight > row.weight && row.disagrees(other));
    }
    return rows;
  }

  static void refresh(Investigation i, {DateTime? asOf}) {
    final today = (asOf ?? DateTime.now()).toUtc();
    final context = EvidenceContext(i, i.facts);
    final rows = _prepare(i.facts, context);
    i.facts = [for (final row in rows) _score(row, rows, today)];
    i.summary = extractSummary(i.ranked, context: context);
    i.summaryKind = localSummary;
  }

  static Fact _score(_Evidence row, List<_Evidence> rows, DateTime today) {
    final fact = row.fact;
    final confirmed = <String>{}, partial = <String>{};
    final conflict = row.contradicted;
    for (final other in rows) {
      if (other.note.isNotEmpty || other.contradicted || row.disagrees(other)) {
        continue;
      }
      final same = row.key == other.key;
      if (other.publisher == row.publisher ||
          other.fact.entityMatchConfidence != 'high') continue;
      if (same) {
        confirmed.add(other.publisher);
      } else if (row.fragment != null && row.fragment == other.fragment) {
        partial.add(other.publisher);
      }
    }
    partial.removeAll(confirmed);
    // Agreement on a subset of a compound statement is only supporting
    // context. It cannot independently promote the whole claim to a conclusion.
    final bonus = min(30, confirmed.length * 15);
    var total = row.weight + row.match + bonus;
    final dt = fact.dateFoundOnPage;
    if (dt != null) {
      final date = DateTime.utc(dt.year, dt.month, dt.day);
      DateTime yearsAgo(int years) {
        final year = today.year - years;
        final last = DateTime.utc(year, today.month + 1, 0).day;
        return DateTime.utc(year, today.month, min(today.day, last));
      }
      if (!date.isAfter(today) && !date.isBefore(yearsAgo(2))) total += 5;
      if (date.isBefore(yearsAgo(5)) && fact.category != 'registration' &&
          !RegExp(r'\b(founded|founding|incorporated|established)\b').hasMatch(row.text)) {
        total -= 10;
      }
    }
    if (row.offTopic) total -= 8;
    if (partial.isNotEmpty && bonus < 30) {
      total = min(total < 50 ? 49 : (total < 80 ? 79 : 100),
          total + min(30 - bonus, min(2, partial.length) * 5));
    }
    if (conflict) total -= 30;
    if (row.note.isNotEmpty || fact.entityMatchConfidence == 'low') {
      total = min(24, total);
    } else if (fact.entityMatchConfidence == 'medium') {
      total = min(confirmed.isEmpty ? 49 : 79, total);
    }
    total = total.clamp(0, 100);
    return fact.scored(
      total,
      conflict ? 'contradicted' : total >= 80 ? 'verified'
          : total >= 50 ? 'probable' : total >= 25 ? 'lead' : 'low_credibility',
      note: row.note,
    );
  }
}

const localSummary = 'On-device evidence summary';
const cloudSummary = 'Gemini · evidence summary';

class _Evidence {
  final Fact fact;
  final String text, key, host, note;
  late final String publisher;
  late final bool contradicted;
  final String? fragment;
  final Set<String> conflicts;
  final int weight, match;
  final bool offTopic;

  _Evidence(this.fact, EvidenceContext? context)
      : text = normalized(fact.claim),
        key = assertionKey(fact),
        fragment = supportFragment(fact, context),
        host = CredibilityScorer.domain(fact.sourceUrl),
        weight = weights[evidenceType(fact)]!,
        match = const {'high': 10, 'medium': -12, 'low': -30}[fact.entityMatchConfidence]!,
        conflicts = fact.conflictsWith.map(normalized).toSet(),
        note = context?.review(fact) ?? '',
        offTopic = context?.priority(subjects(fact)) == 100;

  bool disagrees(_Evidence other) =>
      key != other.key && other.fact.category == fact.category &&
      (fact.category == 'legal_name' || conflicts.contains(other.text) ||
          other.conflicts.contains(text));
}

/// Keep the original sourced text so every selection is auditable. A higher
/// priority topic gets first choice, then the best evidence within that topic.
List<String> extractSummary(List<Fact> ranked, {EvidenceContext? context}) {
  final rows = ranked.where((f) => f.conclusion && f.reviewNote.isEmpty)
      .map((f) => (fact: f, topics: subjects(f))).toList();
  final covered = <String>{}, seen = <String>{};
  final result = <String>[];
  int order(Set<String> topics) => context?.priority(topics) ?? 0;
  rows.sort((a, b) {
    final priority = order(a.topics).compareTo(order(b.topics));
    if (priority != 0) return priority;
    final score = b.fact.credibilityScore.compareTo(a.fact.credibilityScore);
    if (score != 0) return score;
    final date = (b.fact.dateFoundOnPage?.millisecondsSinceEpoch ?? 0)
        .compareTo(a.fact.dateFoundOnPage?.millisecondsSinceEpoch ?? 0);
    return date != 0 ? date : a.fact.claim.compareTo(b.fact.claim);
  });
  for (final row in rows) {
    if (result.length == 6) break;
    if (row.topics.difference(covered).isEmpty ||
        !seen.add(normalized(row.fact.claim))) continue;
    result.add(row.fact.claim);
    covered.addAll(row.topics);
  }
  return result;
}

List<Fact> conclusionsFor(Investigation i) {
  final byClaim = <String, Fact>{};
  for (final f in i.ranked) {
    if (f.conclusion && f.reviewNote.isEmpty) {
      byClaim.putIfAbsent(f.claim, () => f);
    }
  }
  return [
    for (final claim in i.summary.toSet())
      if (byClaim.containsKey(claim)) byClaim[claim]!,
  ];
}

String summaryCaption(Fact f) {
  final date = f.dateFoundOnPage;
  return [
    subjects(f).join(' · '),
    f.status,
    evidenceType(f).replaceAll('_', ' '),
    date == null ? 'record undated' : 'record dated ' + dateOnly(date),
  ].join(' · ');
}

List<String> summaryCautions(Investigation i) {
  final claims = conclusionsFor(i);
  final office = claims.where((f) => subjects(f).contains('registered office'));
  final plan = ResearchPlan(i.extraDetails);
  return [
    if (i.facts.any((f) => f.reviewNote.startsWith('Possible legacy')))
      'A possible legacy or different entity appears in the evidence. Its details are excluded from these conclusions.',
    if (i.objective == purposes.first || plan.topics.contains(topicRules.values.first))
      if (office.isEmpty)
        'Current registered office unconfirmed. Agent and headquarters addresses serve different purposes.'
      else
        'The registered office is reported as of the source date. Check the latest filing for changes.',
    if (claims.any((f) => f.dateFoundOnPage != null))
      'Dated records describe what was reported at the time. Current status may have changed.',
  ];
}
class DossierExporter {
  static String escape(String s) =>
      s.replaceAllMapped(RegExp(r'[\\|*\[\]<>_#~]'), (m) => '\\' + m[0]!);
  // Escape before adding Markdown structure. Quote each line separately so
  // even headings, fences and links supplied by the user stay literal.
  static String userContext(String value) => value
      .split(RegExp(r'\r\n?|\n'))
      .map((line) => '> ' + line
          .replaceAllMapped(RegExp(r'[\\|*\[\]_#~!()+{}^$\x60.-]'), (m) => '\\' + m[0]!)
          .replaceAll('&', '&amp;')
          .replaceAll('<', '&lt;')
          .replaceAll('>', '&gt;'))
      .join('  \n');

  static String link(String u) =>
      '<' + u.replaceAll('|', '%7C').replaceAll('>', '%3E') + '>';
  static String toMarkdown(Investigation i) {
    final b = StringBuffer('# ${escape(i.targetName)}\n\n')
      ..writeln(
        '${i.taskId} · v${i.version} · ${i.status} · ${i.updatedAt.toUtc().toIso8601String()}',
      )
      ..writeln(
        '\n${escape(i.country)} · ${i.knownDomain.isEmpty ? "No domain" : i.knownDomain} · ${i.objective}',
      )
      ..writeln(
        '\nDepth ${i.depth}/${i.maxDepth} · Rounds ${i.rounds}/${i.maxRounds}\n',
      );
    b.writeln('## Executive summary\n');
    final conclusions = conclusionsFor(i);
    for (final f in conclusions) {
      b.writeln('- **${summaryCaption(f)}** · ${escape(f.claim)} ${link(f.sourceUrl)}');
    }
    if (conclusions.isEmpty) {
      b.writeln('No claims meet the conclusion threshold.');
    }
    for (final caution in summaryCautions(i)) {
      b.writeln('\n$caution');
    }
    if (i.extraDetails.isNotEmpty) {
      b.writeln('\n## User-provided extra details\n');
      b.writeln('Search context only. These statements have no evidentiary weight.\n');
      b.writeln(userContext(i.extraDetails));
    }
    b.writeln(
      '\nScores follow a source rubric. Verify the underlying records independently. Reviews and complaints are attributed claims.\n\n## Credibility\n\n|Score|Status|Claim|Type|Match|Date|Source|Review|\n|---:|---|---|---|---|---|---|---|',
    );
    for (final f in i.ranked) {
      b.writeln(
        '|${f.credibilityScore}|${f.status}|${escape(f.claim)}|${evidenceType(f)}${evidenceType(f) == f.sourceType ? "" : " (inferred)"}|${f.entityMatchConfidence}|${f.dateFoundOnPage == null ? "—" : dateOnly(f.dateFoundOnPage!)}|${link(f.sourceUrl)}|${escape(f.reviewNote)}|',
      );
    }
    b.writeln('\n## Open leads\n');
    final leads = i.leads.where((l) => l.status == 'pending');
    if (leads.isEmpty) b.writeln('None.');
    for (final l in leads) {
      b.writeln('- ${l.tag} · ${escape(l.reason)} ${link(l.url)}');
    }
    b.writeln('\n## Blocked or skipped URLs\n');
    if (i.blockedUrls.isEmpty) b.writeln('None.');
    for (final l in i.blockedUrls) {
      b.writeln('- ${escape(l.reason)} ${link(l.url)}');
    }
    return b.toString();
  }
}
