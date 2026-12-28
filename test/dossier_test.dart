import 'dart:io';
import 'dart:convert';
import 'package:flutter_test/flutter_test.dart';
import 'package:tracefile/core/dossier/models.dart';
import 'package:tracefile/core/dossier/scoring.dart';
import 'package:tracefile/services/backend.dart';
import 'package:tracefile/services/muse_bridge.dart';

Investigation demo({int depth = 3, int rounds = 3}) => Investigation(
  taskId: 'INV-DEMO',
  targetName: 'Juniper Atlas Ltd',
  country: 'Japan',
  objective: purposes.first,
  knownDomain: 'juniper.example',
  maxDepth: depth,
  maxRounds: rounds,
);
Fact fact(
  String url, {
  String source = 'official_registry',
  String claim = 'Atlas',
  String match = 'high',
  String category = 'legal_name',
  DateTime? date,
}) => Fact(
  claim: claim,
  category: category,
  sourceUrl: 'https://$url',
  sourceType: source,
  entityMatchConfidence: match,
  dateFoundOnPage: date,
);
void main() {
  setUpAll(
    () => CredibilityScorer.loadSuffixes(
      File('assets/public_suffix_list.dat').readAsStringSync(),
    ),
  );
  final now = DateTime.utc(2026, 12, 28);
  final sample = File('assets/example.json').readAsStringSync();
  test('each source weight and entity modifier', () {
    for (final type in weights.keys) {
      final f = fact('a.co.uk', source: type);
      expect(CredibilityScorer.score(f, [f]).credibilityScore, weights[type]! + 10);
      final medium = fact('a.co.uk', source: type, match: 'medium');
      expect(CredibilityScorer.score(medium, [medium]).credibilityScore,
          (weights[type]! - 12).clamp(0, 49));
    }
    expect(
      CredibilityScorer.score(
        fact('f.org', source: 'forum', match: 'low'),
        [],
      ).credibilityScore,
      0,
    );
  });
  test('subdomains are one contributor, corroboration capped at 30', () {
    final f = fact('a.b.co.uk', date: now);
    final a = fact('news.b.co.uk');
    expect(CredibilityScorer.score(f, [f, a], asOf: now).credibilityScore, 70);
    final all = [f, a, fact('new.org'), fact('new.net'), fact('new.jp')];
    expect(CredibilityScorer.score(f, all, asOf: now).credibilityScore, 100);
    expect(CredibilityScorer.score(f, all, asOf: now).status, 'verified');
  });
  test('calendar boundaries, registration and founding exception', () {
    int calc(
      DateTime dt, [
      String category = 'other',
      String claim = 'Office',
    ]) => CredibilityScorer.score(
      fact('a.biz', category: category, date: dt, claim: claim),
      [],
      asOf: now,
    ).credibilityScore;
    expect(calc(DateTime(2024, 12, 28)), 70);
    expect(calc(DateTime(2021, 12, 28)), 65);
    expect(calc(DateTime(2021, 12, 27)), 55);
    expect(calc(DateTime(1988), 'registration'), 65);
    expect(calc(DateTime(1988), 'other', 'Founded in Japan'), 65);
  });
  test(
    'stronger name conflict overrides numeric band, different reviews do not',
    () {
      final f = fact('a.com', source: 'company_site');
      final higher = fact('registry.org', claim: 'Atlas New');
      final result = CredibilityScorer.score(f, [higher, f]);
      expect(result.credibilityScore, 25);
      expect(result.status, 'contradicted');
      final review = fact('r.com', category: 'review', source: 'review');
      expect(
        CredibilityScorer.score(review, [
          fact('a.com', category: 'review', claim: 'Another review'),
        ]).status,
        'lead',
      );
    },
  );
  test('url canonicalization and unsafe scheme', () {
    expect(
      urlKey('http://www.site.com/docs/?b=2&utm_source=foo&a=1#x'),
      urlKey('https://site.com/docs?a=1&b=2'),
    );
    for (final s in [
      'file:///data',
      'https://127.0.0.1',
      'http://localhost/',
      'https://100.64.1.1/',
      'https://user@a.com',
      'javascript:alert(1)',
    ]) {
      expect(() => publicUrl(s), throwsFormatException);
    }
  });
  test('wire contract and status versions', () {
    final i = demo();
    expect(MuseBridge.subject(i), '[INVESTIGATE #INV-DEMO]');
    final spec = MuseBridge.job(i);
    expect(spec.length, 10);
    expect(spec['depth'], 1);
    final next = MuseBridge.sent(i, 'mail');
    expect(next.version, 2);
    expect(next.waiting, isTrue);
    expect(MuseBridge.job(next), spec);
    expect(() => MuseBridge.sent(next, 'mail'), throwsFormatException);
  });
  test('import is strict, atomic and replay resistant', () {
    final i = MuseBridge.sent(demo(), 'mail');
    for (final payload in [
      sample.replaceFirst('INV-DEMO', 'INV-001'),
      sample.replaceFirst('"depth":1', '"depth":2'),
      sample.replaceFirst('"claim":', '"credibility_score":99,"claim":'),
      sample.replaceFirst('2026-01-09', '2026-02-30'),
      sample.replaceFirst('official_registry', 'rumor'),
      sample.replaceFirst('https://', 'file://'),
      '{}',
      'invalid',
    ]) {
      expect(
        () => MuseResponseParser.merge(i, payload, now: now),
        throwsFormatException,
      );
    }
    expect(i.facts, isEmpty);
    final out = MuseResponseParser.merge(i, sample, now: now);
    expect(out.facts.length, 5);
    expect(out.seenUrls.length, 5);
    expect(out.status, 'ready_for_summary');
    expect(out.version, 3);
    expect(out.top, 85);
    expect(out.blockedUrls.length, 1);
    expect(out.summary, ['Juniper Atlas Ltd', 'Registered in 2014']);
    expect(out.copy().toJson(), out.toJson());
    expect(() => MuseResponseParser.merge(out, sample), throwsFormatException);
    final markdown = DossierExporter.toMarkdown(out);
    expect(
      markdown.split('## Credibility').first,
      isNot(contains('forum post')),
    );
    expect(markdown, contains('Sign-in required.'));
  });
  test(
    'strip previous URLs while preserving distinct claims from the same new page',
    () {
      final first = MuseResponseParser.merge(
        MuseBridge.sent(demo(), 'mail'),
        sample,
        now: now,
      );
      final next = MuseBridge.sent(first, 'mail');
      expect(MuseBridge.job(next)['seen_urls'], first.seenUrls);
      final data = object(jsonDecode(sample))..['depth'] = 2;
      final merged = MuseResponseParser.merge(next, jsonEncode(data), now: now);
      expect(merged.facts.length, 5);
      expect(merged.leads.length, 1);
      expect(merged.blockedUrls.length, 1);
    },
  );
  test('depth and round limits independently stop dispatch and leads', () {
    for (final i in [demo(depth: 1), demo(rounds: 1)]) {
      final out = MuseResponseParser.merge(
        MuseBridge.sent(i, 'mail'),
        sample,
        now: now,
      );
      expect(out.leads, isEmpty);
      expect(out.canSend, isFalse);
      expect(() => MuseBridge.job(out), throwsFormatException);
    }
  });
  test('18th birthday is inclusive, future dates rejected', () {
    expect(isAdult(DateTime(2008, 12, 28), now), isTrue);
    expect(isAdult(DateTime(2008, 12, 29), now), isFalse);
    expect(isAdult(DateTime(2027), now), isFalse);
  });

  test('leap-day recency is calculated by calendar year', () {
    final f = fact('sample.example', date: DateTime.utc(2022, 2, 28));
    expect(
      CredibilityScorer.score(f, [
        f,
      ], asOf: DateTime.utc(2024, 2, 29)).credibilityScore,
      70,
    );
  });
  test('export omits stale conclusions that no longer qualify', () {
    final i = demo();
    i.facts.add(
      fact('source.example', source: 'forum').scored(10, 'contradicted'),
    );
    i.summary = ['Atlas', 'Unknown'];
    final out = DossierExporter.toMarkdown(i);
    final section = out
        .split('## Executive summary')
        .last
        .split('## Credibility')
        .first;
    expect(section, contains('No claims meet'));
    expect(section, isNot(contains('Atlas')));
  });
  test('worker instruction example remains valid', () {
    final json = File('assets/muse.md')
        .readAsStringSync()
        .split('Example reply for a fictional company')
        .last
        .trim();
    final i = MuseResponseParser.merge(
      MuseBridge.sent(demo(), 'mail'),
      json,
      now: now,
    );
    expect(i.facts.single.credibilityScore, 70);
  });
}
