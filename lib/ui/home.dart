import 'package:flutter/material.dart';
import '../core/dossier/models.dart';
import '../services/backend.dart';
import '../services/muse_bridge.dart';
import '../store.dart';
import 'common.dart';
import 'reports.dart';

class Home extends StatelessWidget {
  final Store s;
  const Home(this.s, {super.key});
  @override
  Widget build(BuildContext context) {
    final name = ['Investigations', 'Files', 'Queue', 'Admin'][s.tab];
    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(18, 13, 8, 16),
          child: Row(
            children: [
              mark(),
              const SizedBox(width: 11),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [over('Tracefile'), title(name, 22)],
                ),
              ),
              if (s.live && s.tab == 0)
                IconButton.filled(
                  tooltip: 'New investigation',
                  onPressed: () => start(context, s),
                  icon: const Icon(Icons.add),
                ),
              IconButton(
                tooltip: 'Workspace',
                onPressed: () => settings(context, s),
                icon: const Icon(Icons.tune),
              ),
            ],
          ),
        ),
        if (s.sample || s.offline)
          Padding(
            padding: const EdgeInsets.fromLTRB(18, 0, 18, 10),
            child: Row(
              children: [
                Expanded(
                  child: note(
                    s.sample
                        ? 'Fictional sample · read only'
                        : 'Offline · saved files only',
                    violet,
                  ),
                ),
                TextButton(
                  onPressed: () =>
                      s.run(s.sample ? s.leave : () => s.refresh()),
                  child: Text(s.sample ? 'Exit preview' : 'Reconnect'),
                ),
              ],
            ),
          ),
        Expanded(
          child: switch (s.tab) {
            1 => Library(s),
            2 => queue(s),
            3 => adminPage(context, s),
            _ => investigations(context, s),
          },
        ),
      ],
    );
  }

  Widget investigations(BuildContext context, Store s) {
    final i = s.selected;
    if (i == null)
      return feed([
        box([
          const Icon(Icons.travel_explore, size: 50, color: mint),
          gap,
          title('Start with a business', 25),
          small,
          note(
            'Create a research brief, request public sources from Muse, then import the reply for a scored report.',
          ),
          gap,
          if (s.live)
            act(
              'New investigation',
              Icons.add,
              () => start(context, s),
              prominent: true,
            ),
        ], accent: mint),
        gap,
        note(scope),
        gap,
        act(
          'Read worker guide',
          Icons.menu_book_outlined,
          () => showGuide(context, s),
        ),
      ]);
    final waiting = i.waiting;
    return feed([
      if (s.cases.length > 1) ...[
        SizedBox(
          height: 46,
          child: ListView(
            scrollDirection: Axis.horizontal,
            children: [
              for (final c in s.cases)
                Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: ChoiceChip(
                    selected: c.taskId == i.taskId,
                    showCheckmark: false,
                    label: Text(c.targetName),
                    onSelected: (_) => s.open(c.taskId),
                  ),
                ),
            ],
          ),
        ),
        gap,
      ],
      Align(
        alignment: Alignment.centerRight,
        child: Container(
          constraints: const BoxConstraints(maxWidth: 480),
          child: box([
            over('Research brief', violet),
            small,
            title(i.targetName, 24),
            small,
            note(i.objective, Colors.white),
            ...userContext(i),
            small,
            note(
              [
                i.country,
                if (i.knownDomain.isNotEmpty) i.knownDomain,
              ].join('  ·  '),
            ),
          ], accent: violet),
        ),
      ),
      gap,
      box([
        Row(
          children: [
            const Icon(Icons.hub_outlined, color: mint, size: 20),
            const SizedBox(width: 9),
            title('Muse', 17),
            const Spacer(),
            Flexible(flex: 3, child: pill(i.status)),
          ],
        ),
        gap,
        stages(i),
        gap,
        note(
          'Round ${i.rounds}/${i.maxRounds}    ·    Depth ${i.depth}/${i.maxDepth}    ·    ${i.seenUrls.length} URLs',
        ),
        if (i.delivery.isNotEmpty) ...[small, note(i.delivery, mint)],
        if (waiting) ...[
          small,
          note(
            'Awaiting a reply for depth ${i.depth}. Import the matching response to continue.',
          ),
        ],
        small,
        SelectableText(
          i.taskId,
          style: const TextStyle(fontSize: 12, color: muted),
        ),
        if (s.live && i.canSend) ...[
          gap,
          act(
            i.rounds == 0 ? 'Prepare task' : 'Prepare next round',
            Icons.outgoing_mail,
            () => sendOptions(context, s),
            prominent: true,
          ),
        ],
        if (s.live && waiting) ...[
          gap,
          note(
            'Paste JSON or choose a reply file. The task ID and depth are checked before saving.',
          ),
          gap,
          act(
            'Import Muse reply',
            Icons.file_download_outlined,
            () => importReply(context, s),
            prominent: true,
          ),
          TextButton(
            onPressed: () => sendOptions(context, s),
            child: const Text('Reopen this task email'),
          ),
        ],
        if (s.live &&
            (waiting || i.canSend || i.status == 'ready_for_summary')) ...[
          TextButton(
            onPressed: () async {
              final ok = await modal(
                context,
                'Close investigation?',
                waiting
                    ? 'Mark this request blocked. Late replies will not be imported.'
                    : 'The report stays in Files. New rounds will be disabled.',
                [waiting ? 'Mark blocked' : 'Finish'],
              );
              if (ok != null) s.run(() => s.finish(waiting));
            },
            child: Text(waiting ? 'Mark blocked' : 'Finish investigation'),
          ),
        ],
      ], accent: mint),
      gap,
      if (i.summaryKind.isNotEmpty) ...[
        box([
          over('Executive summary'),
          small,
          note(i.summaryKind),
          gap,
          ...conclusions(i),
          gap,
          act(
            'Open dossier',
            Icons.description_outlined,
            () => showDetails(context, s, i),
          ),
        ]),
        gap,
      ],
      note(scope),
      small,
      TextButton(
        onPressed: () => showGuide(context, s),
        child: const Text('Muse instructions'),
      ),
    ]);
  }

  Widget stages(Investigation i) {
    final stage = i.status == 'completed'
        ? 4
        : i.waiting
        ? 2
        : i.status == 'ready_for_summary'
        ? 3
        : 1;
    return Row(
      children: [
        for (int n = 0; n < 4; n++)
          Expanded(
            child: Padding(
              padding: const EdgeInsets.only(right: 6),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    height: 4,
                    decoration: BoxDecoration(
                      color: i.status == 'blocked'
                          ? red
                          : n < stage
                          ? mint
                          : line,
                      borderRadius: BorderRadius.circular(5),
                    ),
                  ),
                  small,
                  note(
                    ['Brief', 'Muse', 'Scored', 'Closed'][n],
                    n < stage ? Colors.white : muted,
                  ),
                ],
              ),
            ),
          ),
      ],
    );
  }

  Widget queue(Store s) {
    final active = s.cases
        .where((c) => !['completed', 'blocked'].contains(c.status))
        .toList();
    return feed([
      over('${active.length} active'),
      gap,
      if (active.isEmpty)
        box([
          title('Nothing queued'),
          small,
          note('Tasks appear here from the first draft through review.'),
        ]),
      for (final i in active) ...[
        box([
          Row(
            children: [
              Expanded(child: title(i.targetName, 19)),
              const Icon(Icons.chevron_right, color: muted),
            ],
          ),
          small,
          badge(i),
          gap,
          stages(i),
          gap,
          note(
            'Depth ${i.depth}/${i.maxDepth}  ·  Round ${i.rounds}/${i.maxRounds}  ·  ${i.seenUrls.length} URLs seen',
          ),
          small,
          note(i.delivery.isEmpty ? 'Not sent' : i.delivery),
          if (i.waiting && s.worker.isNotEmpty) note('To ${s.worker}'),
          small,
          note('${i.taskId}  ·  ${dateOnly(i.updatedAt.toLocal())}'),
        ], tap: () => s.open(i.taskId)),
        gap,
      ],
      note(
        'Status changes when you prepare a job, send via the provider or import a reply. Mail app delivery cannot be tracked automatically.',
      ),
    ]);
  }

  Widget adminPage(BuildContext context, Store s) {
    if (!s.admin) return const SizedBox.shrink();
    return feed([
      Row(
        children: [
          Expanded(child: title('Access requests')),
          IconButton(
            onPressed: () => s.run(s.fetchApplicants),
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      gap,
      if (s.applicants.isEmpty) box([note('No pending applications.')]),
      for (final p in s.applicants) ...[
        box([
          title(p['full_name'], 18),
          small,
          Text(p['email']),
          small,
          note('Born ${p['dob']} · Age attested'),
          gap,
          Text(p['reason']),
          gap,
          actions([
            for (final decision in ['approved', 'rejected'])
              act(
                decision == 'approved' ? 'Approve' : 'Reject',
                decision == 'approved' ? Icons.check : Icons.close,
                () async {
                  final v = await modal(
                    context,
                    'Confirm decision',
                    'Mark ${p['email']} as $decision?',
                    ['Confirm'],
                  );
                  if (v != null) s.run(() => s.decide(p['user_id'], decision));
                },
                prominent: decision == 'approved',
              ),
          ]),
        ]),
        gap,
      ],
    ]);
  }
}

Future<void> settings(BuildContext context, Store s) async {
  final v = await showModalBottomSheet<String>(
    context: context,
    showDragHandle: true,
    useSafeArea: true,
    isScrollControlled: true,
    builder: (c) => SingleChildScrollView(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(18, 0, 18, 30),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            title('Workspace'),
            small,
            note(s.sample ? 'Fictional preview' : s.api.email),
            gap,
            note(scope),
            gap,
            if (s.live) ...[
              note('Muse delivery · ${s.worker}'),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: const Text('Gemini summary selection'),
                subtitle: note(
                  'Optional. Send eligible claims to your configured function and Gemini. The device keeps a finding for each selected topic.',
                ),
                value: s.ai,
                onChanged: (_) => Navigator.pop(c, 'ai'),
              ),
            ],
            ListTile(
              leading: const Icon(Icons.menu_book_outlined),
              title: const Text('Muse instructions'),
              onTap: () => Navigator.pop(c, 'guide'),
            ),
            if (!s.sample)
              ListTile(
                leading: const Icon(Icons.refresh),
                title: const Text('Refresh access'),
                onTap: () => Navigator.pop(c, 'refresh'),
              ),
            ListTile(
              leading: const Icon(Icons.logout),
              title: Text(s.sample ? 'Exit preview' : 'Sign out'),
              onTap: () => Navigator.pop(c, 'leave'),
            ),
          ],
        ),
      ),
    ),
  );
  if (!context.mounted) return;
  if (v == 'guide') showGuide(context, s);
  if (v == 'ai') s.run(() => s.setAi(!s.ai));
  if (v == 'refresh') s.run(() => s.refresh());
  if (v == 'leave') s.run(s.leave);
}

Future<void> start(BuildContext context, Store s) async {
  final data = await showModalBottomSheet<List<String>>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    showDragHandle: true,
    builder: (_) => const Brief(),
  );
  if (data != null)
    await s.run(() => s.draft(data[0], data[1], data[2], data[3], extraDetails: data[4]));
}

class Brief extends StatefulWidget {
  const Brief({super.key});
  @override
  State<Brief> createState() => _BriefState();
}

class _BriefState extends State<Brief> {
  final fields = List.generate(4, (_) => TextEditingController());
  String objective = purposes.first, warning = '';
  bool agree = false;
  @override
  void dispose() {
    for (final t in fields) {
      t.dispose();
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext c) => SingleChildScrollView(
    padding: EdgeInsets.fromLTRB(
      20,
      0,
      20,
      24 + MediaQuery.viewInsetsOf(c).bottom,
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        title('New investigation', 24),
        small,
        note(scope),
        gap,
        field(fields[0], 'Registered company name', limit: 120),
        gap,
        field(
          fields[1],
          'Domain (optional)',
          type: TextInputType.url,
          hint: 'company.example',
        ),
        gap,
        field(fields[2], 'Country', limit: 80),
        gap,
        DropdownButtonFormField<String>(
          initialValue: objective,
          decoration: const InputDecoration(labelText: 'Objective'),
          isExpanded: true,
          items: [
            for (final v in purposes)
              DropdownMenuItem(
                value: v,
                child: Text(v, overflow: TextOverflow.ellipsis),
              ),
          ],
          onChanged: (v) => objective = v!,
        ),
        gap,
        TextField(
          controller: fields[3],
          keyboardType: TextInputType.multiline,
          minLines: 3,
          maxLines: 6,
          maxLength: detailsLimit,
          autocorrect: false,
          onChanged: (_) => setState(() {}),
          decoration: InputDecoration(
            labelText: 'Extra details (optional)',
            hintText: 'Anything else you want checked?',
            alignLabelWithHint: true,
            counterText: '${fields[3].text.length} / $detailsLimit',
          ),
        ),
        note('Shared with Muse as search context only. Leave out personal or confidential information.'),
        CheckboxListTile(
          contentPadding: EdgeInsets.zero,
          title: const Text('This request covers a public business only.'),
          value: agree,
          onChanged: (v) => setState(() => agree = v ?? false),
        ),
        if (warning.isNotEmpty) note(warning, red),
        gap,
        act(
          'Save brief',
          Icons.check,
          agree
              ? () {
                  try {
                    str(fields.first.text, 120);
                    str(fields[2].text, 80);
                    checkedDetails(fields[3].text);
                    domainInput(fields[1].text);
                    Navigator.pop(c, [
                      ...fields.take(3).map((t) => t.text.trim()),
                      objective,
                      fields[3].text,
                    ]);
                  } catch (e) {
                    setState(() => warning = friendly(e));
                  }
                }
              : null,
          prominent: true,
        ),
      ],
    ),
  );
}

Future<void> sendOptions(BuildContext context, Store s) async {
  final i = s.selected!;
  final choice = await showModalBottomSheet<String>(
    context: context,
    showDragHandle: true,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (c) => SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(20, 0, 20, 36),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          title('Task email'),
          gap,
          SelectableText(s.worker),
          small,
          SelectableText(
            MuseBridge.subject(i),
            style: const TextStyle(
              fontFamily: 'monospace',
              fontSize: 12,
              color: mint,
            ),
          ),
          small,
          note('${i.targetName} · ${i.objective}'),
          small,
          note(
            'Shares the brief, source leads and all seen URLs with Muse. Copy and Open Mail start a waiting round. Send the message manually. Reopening the same draft costs no round.',
          ),
          gap,
          ExpansionTile(
            tilePadding: EdgeInsets.zero,
            title: const Text('Review outgoing JSON'),
            children: [
              SelectableText(
                safeJson(MuseBridge.job(i)),
                style: const TextStyle(fontFamily: 'monospace', fontSize: 12),
              ),
              gap,
            ],
          ),
          gap,
          if (!i.waiting) ...[
            act(
              'Send via configured service',
              Icons.send_outlined,
              () => Navigator.pop(c, 'api'),
              prominent: true,
            ),
            small,
          ],
          act('Open Mail', Icons.mail_outline, () => Navigator.pop(c, 'mail')),
          small,
          act('Copy task email', Icons.copy, () => Navigator.pop(c, 'copy')),
        ],
      ),
    ),
  );
  if (choice != null) await s.run(() => s.dispatch(choice));
}

Future<void> importReply(BuildContext context, Store s) async {
  final data = await Navigator.push<String>(
    context,
    MaterialPageRoute(builder: (_) => ImportPage(s.selected!)),
  );
  if (data != null) await s.run(() => s.importReply(data));
}

class ImportPage extends StatefulWidget {
  final Investigation task;
  const ImportPage(this.task, {super.key});
  @override
  State<ImportPage> createState() => _ImportState();
}

class _ImportState extends State<ImportPage> {
  final text = TextEditingController();
  String error = '';
  bool confirmed = false;
  @override
  void dispose() {
    text.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Import reply')),
    body: feed([
      over('${widget.task.taskId}   /   depth ${widget.task.depth}'),
      gap,
      act('Choose JSON file', Icons.file_open_outlined, () async {
        try {
          final data = await Device.action('import');
          if (data != null && mounted) {
            text.text = data;
            setState(() {
              confirmed = false;
              error = '';
            });
          }
        } catch (e) {
          if (mounted) setState(() => error = friendly(e));
        }
      }),
      gap,
      TextField(
        controller: text,
        maxLines: 11,
        autocorrect: false,
        enableSuggestions: false,
        style: const TextStyle(fontSize: 13, fontFamily: 'monospace'),
        onChanged: (_) {
          if (confirmed || error.isNotEmpty)
            setState(() {
              confirmed = false;
              error = '';
            });
        },
        decoration: const InputDecoration(
          hintText: 'Paste the full JSON reply here',
        ),
      ),
      CheckboxListTile(
        contentPadding: EdgeInsets.zero,
        title: const Text(
          'I reviewed these public corporate sources and excluded private or residential details.',
        ),
        value: confirmed,
        onChanged: (v) => setState(() => confirmed = v ?? false),
      ),
      if (error.isNotEmpty) note(error, red),
      act(
        'Validate and score',
        Icons.fact_check_outlined,
        confirmed
            ? () {
                try {
                  MuseResponseParser.merge(widget.task, text.text);
                  Navigator.pop(context, text.text);
                } catch (e) {
                  setState(() => error = friendly(e));
                }
              }
            : null,
        prominent: true,
      ),
    ]),
  );
}
