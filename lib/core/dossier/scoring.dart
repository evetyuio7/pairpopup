import 'dart:math';
import 'models.dart';

String normalized(String text) =>
    text.toLowerCase().trim().replaceAll(RegExp(r'\s+'), ' ');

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

  static Fact score(Fact fact, List<Fact> allFacts, {DateTime? asOf}) {
    final today = (asOf ?? DateTime.now()).toUtc();
    final key = normalized(fact.claim);
    final own = domain(fact.sourceUrl), others = <String>{};
    final base = weights[fact.sourceType]!;
    bool conflict = false;
    for (final f in allFacts) {
      if (f.category != fact.category) continue;
      final h = domain(f.sourceUrl);
      final k = normalized(f.claim);
      if (k == key) {
        if (h != own) others.add(h);
        continue;
      }
      if (weights[f.sourceType]! > base &&
          f.entityMatchConfidence != 'low' &&
          (fact.category == 'legal_name' ||
              fact.conflictsWith.map(normalized).contains(k) ||
              f.conflictsWith.map(normalized).contains(key)))
        conflict = true;
    }
    var total =
        base +
        min(2, others.length) * 15 +
        {'high': 10, 'medium': 0, 'low': -20}[fact.entityMatchConfidence]!;
    final dt = fact.dateFoundOnPage;
    if (dt != null) {
      final date = DateTime.utc(dt.year, dt.month, dt.day);
      DateTime yearsAgo(int years) {
        final year = today.year - years;
        final last = DateTime.utc(year, today.month + 1, 0).day;
        return DateTime.utc(year, today.month, min(today.day, last));
      }

      if (!date.isAfter(today) && !date.isBefore(yearsAgo(2))) total += 5;
      if (date.isBefore(yearsAgo(5)) &&
          fact.category != 'registration' &&
          !RegExp(
            r'\b(founded|founding|incorporated|established)\b',
          ).hasMatch(key))
        total -= 10;
    }
    total = (total - (conflict ? 30 : 0)).clamp(0, 100);
    return fact.scored(
      total,
      conflict
          ? 'contradicted'
          : total >= 80
          ? 'verified'
          : total >= 50
          ? 'probable'
          : total >= 25
          ? 'lead'
          : 'low_credibility',
    );
  }
}

/// Offline extractive TextRank. Only previously scored conclusions enter the graph.
List<String> extractSummary(List<Fact> ranked) {
  final seen = <String>{};
  final rows = ranked
      .where((f) => f.conclusion && seen.add(normalized(f.claim)))
      .take(50)
      .toList();
  if (rows.isEmpty) return [];
  final words = rows
      .map(
        (f) => normalized(f.claim)
            .split(RegExp(r'[^\p{L}\p{N}]+', unicode: true))
            .where((w) => w.length > 2)
            .toSet(),
      )
      .toList();
  final edges = List.generate(
    rows.length,
    (i) => List.generate(
      rows.length,
      (j) => i == j
          ? 0.0
          : words[i].intersection(words[j]).length /
                max(1, words[i].union(words[j]).length),
    ),
  );
  final sums = edges.map((e) => e.reduce((a, b) => a + b)).toList();
  var rank = rows.map((f) => f.credibilityScore / 100).toList();
  for (int step = 0; step < 15; step++) {
    rank = List.generate(rows.length, (i) {
      var v = 0.20 * rows[i].credibilityScore / 100;
      for (int j = 0; j < rows.length; j++) {
        if (sums[j] > 0) v += 0.8 * rank[j] * edges[j][i] / sums[j];
      }
      return v;
    });
  }
  final indices = List.generate(rows.length, (i) => i)
    ..sort(
      (a, b) => rank[b].compareTo(rank[a]) != 0
          ? rank[b].compareTo(rank[a])
          : a.compareTo(b),
    );
  return indices.take(4).map((i) => rows[i].claim).toList();
}

class DossierExporter {
  static String escape(String s) =>
      s.replaceAllMapped(RegExp(r'[\\|*\[\]<>_#~]'), (m) => '\\' + m[0]!);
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
        '\nDepth ${i.depth}/${i.maxDepth} · Rounds ${i.rounds}/${i.maxRounds}\n\n## Executive summary\n',
      );
    final eligible = i.ranked.where((f) => f.conclusion).toList();
    final conclusions = i.summary
        .where((s) => eligible.any((f) => f.claim == s))
        .toSet();
    for (final s in conclusions) {
      final f = eligible.firstWhere((f) => f.claim == s);
      b.writeln('- **${f.status}** · ${escape(s)} ${link(f.sourceUrl)}');
    }
    if (conclusions.isEmpty)
      b.writeln('No claims meet the conclusion threshold.');
    b.writeln(
      '\nScores follow a source rubric. Verify the underlying records independently. Reviews and complaints are attributed claims.\n\n## Credibility\n\n|Score|Status|Claim|Type|Match|Date|Source|\n|---:|---|---|---|---|---|---|',
    );
    for (final f in i.ranked) {
      b.writeln(
        '|${f.credibilityScore}|${f.status}|${escape(f.claim)}|${f.sourceType}|${f.entityMatchConfidence}|${f.dateFoundOnPage == null ? "—" : dateOnly(f.dateFoundOnPage!)}|${link(f.sourceUrl)}|',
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
