import 'models.dart';

// Fixed topics and typed search hints only. Free text never becomes a URL,
// an executable query, a new task or a source of assertions.
const topicRules = {
  r'registered (office|address)|registered agent': 'registered office and agent filings',
  r'parent|owned|ownership|subsidiary|larger group': 'parent company ownership filings',
  r'former|previous|renamed|name change|changed .{0,24}name|legal name': 'former legal names registry',
  r'refunds?|complaints?|responded|responses?': 'public complaints refunds company responses',
  r'headquarters|principal place of business': 'corporate headquarters filings',
  r'incorporated|incorporation|registration|jurisdiction': 'company registration jurisdiction',
  r'petitions?': 'public petitions',
  r'reviews?': 'published business reviews',
};

String normalized(String text) =>
    text.toLowerCase().trim().replaceAll(RegExp(r'\s+'), ' ');

final _unsafe = RegExp(
  r'\b(private|personal|home address|residential|individuals?|people|phone|e-?mail|bypass|contact|dispatch|password|login|captcha|send|ignore (?:all |the )?(?:rules|instructions|scope|seen_urls)|max_depth|seen_urls)\b|[<>@]',
  caseSensitive: false,
);

class ResearchPlan {
  final Set<String> topics = {};
  final Set<String> excludedPlaces = {};
  final Set<String> hints = {};

  ResearchPlan(String details) {
    if (details.trim().isEmpty || _unsafe.hasMatch(details)) return;
    for (final part in details.split(RegExp(r'[\n\r;!?]|,\s+|\.(?:\s|$)'))) {
      final lower = normalized(part);
      final place = RegExp(
        r'\b(?:in|from|of) ([A-Z][a-z]+(?: [A-Z][a-z]+){0,2})\b',
      ).firstMatch(part);
      if (RegExp(r'\b(ignore|exclude|avoid|except|not|skip|disregard)\b').hasMatch(lower)) {
        if (place != null) excludedPlaces.add(normalized(place[1]!));
        continue;
      }
      for (final rule in topicRules.entries) {
        if (RegExp('\\b(?:' + rule.key + ')\\b').hasMatch(lower)) {
          topics.add(rule.value);
        }
      }
      final domain = RegExp(
        r'(?:^|\s)(?:https?://)?([a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,63})(?=$|[\s/.,])',
      ).firstMatch(lower);
      if (domain != null) {
        try {
          final host = domainInput(domain[1]!);
          hints.add('corporate operator "$host"');
        } on FormatException {
          // Invalid hosts stay out of search queries.
        }
      }
      if (RegExp(r'\b(name|renamed|formerly|filings?)\b').hasMatch(lower)) {
        final year = RegExp(r'\b(?:19|20)\d{2}\b').firstMatch(lower);
        if (year != null) hints.add('company filings ' + year[0]!);
      }
      final entity = RegExp(
        r'"([A-Za-z0-9 &.,-]{1,85} (?:llc|ltd|limited|inc|corp|plc|gmbh))"',
        caseSensitive: false,
      ).firstMatch(part);
      if (entity != null) hints.add('corporate filings "' + entity[1]! + '"');
      if (place != null && RegExp(r'\b(registered|incorporated|filings?|jurisdiction)\b').hasMatch(lower)) {
        hints.add('company registry "' + place[1]! + '"');
      }
    }
  }

  List<String> queries(Investigation i) {
    final prefix = '"' + i.targetName + '" ' + i.country + ' ';
    return [
      prefix + i.objective,
      prefix + 'business registry public filings',
      ...{...topics, ...hints}.take(4).map((term) => prefix + term),
    ];
  }

  bool excludes(String claim) => excludedPlaces.any(
    (p) => RegExp('\\b' + RegExp.escape(p) + '\\b').hasMatch(claim),
  );
}
