import 'package:flutter/material.dart';
import '../core/dossier/models.dart';
import '../core/dossier/evidence.dart';
import '../core/dossier/scoring.dart';
import '../services/backend.dart';
import '../services/muse_bridge.dart';
import '../store.dart';
import 'common.dart';

List<Widget> userContext(Investigation i) => [
  if (i.extraDetails.isNotEmpty) ...[
    gap,
    over('User-provided extra details', violet),
    small,
    SelectableText(i.extraDetails),
    small,
    note('Search context only. Unverified.'),
  ],
];

List<Widget> conclusions(Investigation i) => [
  if (conclusionsFor(i).isEmpty) note('No claims meet the conclusion threshold.'),
  for (final fact in conclusionsFor(i)) ...[
    Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Padding(
          padding: EdgeInsets.only(top: 4),
          child: Icon(Icons.circle, size: 7, color: mint),
        ),
        const SizedBox(width: 10),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SelectableText(fact.claim),
              note(summaryCaption(fact)),
            ],
          ),
        ),
      ],
    ),
    small,
  ],
  for (final line in summaryCautions(i)) ...[note(line, amber), small],
  note(
    'Scores reflect the recorded evidence. Reviews and allegations remain attributed claims.',
  ),
];

class Library extends StatefulWidget {
  final Store s;
  const Library(this.s, {super.key});
  @override
  State<Library> createState() => _LibraryState();
}

class _LibraryState extends State<Library> {
  String q = '', status = 'all';
  DateTime? date;
  @override
  Widget build(BuildContext context) {
    final s = widget.s;
    final rows = s.cases
        .where(
          (i) =>
              (status == 'all' || status == i.status) &&
              (date == null ||
                  dateOnly(i.updatedAt.toLocal()) == dateOnly(date!)) &&
              [
                i.targetName,
                i.knownDomain,
                i.country,
                i.taskId,
                label(i.status),
                dateOnly(i.updatedAt.toLocal()),
                i.objective,
                i.extraDetails,
                ...i.facts.expand(
                  (f) => [f.claim, f.sourceUrl, f.category, f.sourceType],
                ),
                ...i.leads.expand((l) => [l.reason, l.url]),
                ...i.blockedUrls.expand((u) => [u.url, u.reason]),
              ].join(' ').toLowerCase().contains(q.toLowerCase().trim()),
        )
        .toList();
    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 6),
          child: TextField(
            onChanged: (v) => setState(() => q = v),
            decoration: const InputDecoration(
              hintText: 'Search companies, claims or dates',
              prefixIcon: Icon(Icons.search),
            ),
          ),
        ),
        SizedBox(
          height: 54,
          child: ListView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 18),
            children: [
              ActionChip(
                avatar: Icon(
                  date == null ? Icons.today : Icons.close,
                  size: 17,
                ),
                label: Text(date == null ? 'Date' : dateOnly(date!)),
                onPressed: () async {
                  if (date != null) {
                    setState(() => date = null);
                    return;
                  }
                  final d = await showDatePicker(
                    context: context,
                    firstDate: DateTime(2000),
                    lastDate: DateTime.now(),
                    initialDate: DateTime.now(),
                  );
                  if (mounted) setState(() => date = d);
                },
              ),
              if (s.live)
                Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: ActionChip(
                    avatar: const Icon(Icons.file_open_outlined, size: 17),
                    label: const Text('Rescore JSON'),
                    onPressed: () async {
                      final answer = await modal(context, 'Rescore a saved dossier?',
                        'Choose your own exported Tracefile JSON containing public business evidence only. Saves a closed copy without contacting Muse. Existing files stay intact.',
                        ['Choose file']);
                      if (answer != null) {
                        await s.run(() async {
                          final raw = await Device.action('import');
                          if (raw != null) await s.rescoreExport(raw);
                        });
                      }
                    },
                  ),
                ),
              for (final k in ['all', ...phases])
                Padding(
                  padding: const EdgeInsets.only(left: 7),
                  child: ChoiceChip(
                    showCheckmark: false,
                    label: Text(label(k)),
                    selected: status == k,
                    onSelected: (_) => setState(() => status = k),
                  ),
                ),
            ],
          ),
        ),
        Expanded(
          child: rows.isEmpty
              ? Center(child: note('No matching files.'))
              : ListView.separated(
                  padding: const EdgeInsets.fromLTRB(18, 10, 18, 30),
                  itemCount: rows.length,
                  separatorBuilder: (_, index) => gap,
                  itemBuilder: (context, index) {
                    final i = rows[index];
                    return box([
                      Row(
                        children: [
                          const Icon(Icons.folder_outlined, color: mint),
                          const SizedBox(width: 10),
                          Expanded(child: title(i.targetName, 19)),
                          const Icon(Icons.chevron_right, color: muted),
                        ],
                      ),
                      gap,
                      badge(i),
                      gap,
                      Row(
                        children: [
                          Expanded(child: note('Best score   ${i.top} / 100')),
                          note(dateOnly(i.updatedAt.toLocal())),
                        ],
                      ),
                      small,
                      LinearProgressIndicator(
                        value: i.top / 100,
                        color: mint,
                        backgroundColor: line,
                        borderRadius: BorderRadius.circular(5),
                      ),
                      gap,
                      actions([
                        pill('.json'),
                        pill('.md'),
                        Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Icon(
                              s.sample
                                  ? Icons.visibility_outlined
                                  : Icons.offline_pin_outlined,
                              size: 16,
                              color: mint,
                            ),
                            const SizedBox(width: 5),
                            note(s.sample ? 'Preview' : 'Offline ready', mint),
                          ],
                        ),
                      ]),
                    ], tap: () => showDetails(context, s, i));
                  },
                ),
        ),
      ],
    );
  }
}

void showDetails(BuildContext context, Store s, Investigation i) {
  Navigator.push(context, MaterialPageRoute(builder: (_) => Detail(s, i)));
}

class Detail extends StatefulWidget {
  final Store store;
  final Investigation i;
  const Detail(this.store, this.i, {super.key});
  @override
  State<Detail> createState() => _DetailState();
}

class _DetailState extends State<Detail> {
  int mode = 0;
  Future<void> action(Future<void> Function() f) async {
    try {
      await f();
    } catch (e) {
      if (mounted)
        ScaffoldMessenger.of(
          context,
        ).showSnackBar(SnackBar(content: Text(friendly(e))));
    }
  }

  @override
  Widget build(BuildContext context) {
    final i = widget.i, s = widget.store;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Dossier'),
        actions: [
          if (!s.sample && !s.offline)
            IconButton(
              tooltip: 'Open investigation',
              icon: const Icon(Icons.radar),
              onPressed: () {
                Navigator.pop(context);
                s.open(i.taskId);
              },
            ),
        ],
      ),
      body: feed([
        over('${i.taskId}   /   v${i.version}'),
        small,
        title(i.targetName, 28),
        small,
        note(
          [
            i.country,
            if (i.knownDomain.isNotEmpty) i.knownDomain,
            dateOnly(i.updatedAt.toLocal()),
          ].join('  ·  '),
        ),
        small,
        note(i.objective),
        if (mode != 2) ...userContext(i),
        gap,
        badge(i),
        gap,
        SegmentedButton<int>(
          showSelectedIcon: false,
          segments: const [
            ButtonSegment(value: 0, label: Text('Evidence')),
            ButtonSegment(value: 1, label: Text('Report')),
            ButtonSegment(value: 2, label: Text('JSON')),
          ],
          selected: {mode},
          onSelectionChanged: (v) => setState(() => mode = v.first),
        ),
        if (!s.sample) ...[
          small,
          actions([
            act(
              mode == 2 ? 'Save JSON' : 'Save Markdown',
              Icons.file_download_outlined,
              () => action(() => s.exportFile(i, mode != 2, false)),
            ),
            act(
              'Share',
              Icons.ios_share_outlined,
              () => action(() => s.exportFile(i, mode != 2, true)),
            ),
          ]),
          note('Exported copies are unencrypted.'),
        ],
        gap,
        if (mode == 2)
          box([
            SelectableText(
              safeJson(i.toJson()),
              style: const TextStyle(
                fontFamily: 'monospace',
                fontSize: 12,
                height: 1.48,
              ),
            ),
          ])
        else ...[
          if (mode == 0) ...[
            box([
              title('Credibility', 18),
              gap,
              for (final k in outcomes) ...[
                Row(
                  children: [
                    Expanded(child: note(label(k), colorByStatus[k]!)),
                    Text(i.facts.where((f) => f.status == k).length.toString()),
                  ],
                ),
                small,
                LinearProgressIndicator(
                  value: i.facts.isEmpty
                      ? 0
                      : i.facts.where((f) => f.status == k).length /
                            i.facts.length,
                  minHeight: 7,
                  borderRadius: BorderRadius.circular(5),
                  backgroundColor: line,
                  color: colorByStatus[k],
                ),
                gap,
              ],
              note(
                'Verified 80–100 · Probable 50–79 · Lead 25–49 · Low 0–24. A stronger conflict overrides the band.',
              ),
            ], accent: mint),
            gap,
          ],
          box([
            title('Executive summary'),
            small,
            note(i.summaryKind),
            gap,
            ...conclusions(i),
          ]),
          gap,
          if (mode == 1) ...[
            over('Markdown report'),
            small,
            note(
              'Depth ${i.depth}/${i.maxDepth} · Round ${i.rounds}/${i.maxRounds}',
            ),
            small,
            ExpansionTile(
              title: const Text('Markdown source'),
              children: [SelectableText(DossierExporter.toMarkdown(i))],
            ),
            gap,
          ],
          title('Evidence by score', 18),
          gap,
          for (final f in i.ranked) ...[
            box([
              actions([
                pill(
                  '${f.credibilityScore}  ·  ${label(f.status)}',
                  colorByStatus[f.status],
                ),
                note(label(f.category)),
              ]),
              gap,
              SelectableText(
                f.claim,
                style: const TextStyle(
                  fontWeight: FontWeight.w600,
                  fontSize: 16,
                ),
              ),
              small,
              actions([
                pill(label(evidenceType(f)) +
                    (evidenceType(f) == f.sourceType ? '' : ' (inferred)'), violet),
                pill('${f.entityMatchConfidence} match'),
              ]),
              if (f.dateFoundOnPage != null) note(dateOnly(f.dateFoundOnPage!)),
              if (f.reviewNote.isNotEmpty) note(f.reviewNote, amber),
              source(f.sourceUrl),
              if (f.conflictsWith.isNotEmpty) ...[
                small,
                note('Conflicting statements', red),
                for (final other in f.conflictsWith) note(other),
              ],
            ]),
            small,
          ],
          gap,
          title('Open leads', 18),
          small,
          if (!i.leads.any((l) => l.status == 'pending'))
            note('No open leads.'),
          for (final l in i.leads.where((l) => l.status == 'pending')) ...[
            box([
              over(label(l.tag), violet),
              small,
              Text(l.reason),
              source(l.url),
            ]),
            small,
          ],
          gap,
          title('Blocked or skipped', 18),
          small,
          if (i.blockedUrls.isEmpty) note('No blocked URLs.'),
          for (final b in i.blockedUrls) ...[
            box([
              Text(b.reason),
              SelectableText(b.url, style: const TextStyle(color: muted)),
            ]),
            small,
          ],
        ],
      ]),
    );
  }

  Widget source(String url) => widget.store.sample
      ? note(url)
      : TextButton.icon(
          style: TextButton.styleFrom(
            alignment: Alignment.centerLeft,
            padding: EdgeInsets.zero,
          ),
          icon: const Icon(Icons.open_in_new, size: 16),
          label: Text(url, maxLines: 2, overflow: TextOverflow.ellipsis),
          onPressed: () async {
            final ok = await modal(context, 'Open external source?', url, [
              'Open browser',
            ]);
            if (ok != null)
              action(() async {
                await Device.action('open', {'url': publicUrl(url)});
              });
          },
        );
}
