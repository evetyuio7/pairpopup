import 'package:flutter/material.dart';
import '../store.dart';
import '../services/backend.dart';
import '../core/dossier/models.dart';
import 'common.dart';

class Gate extends StatefulWidget {
  final Store s;
  const Gate(this.s, {super.key});
  @override
  State<Gate> createState() => _GateState();
}

class _GateState extends State<Gate> {
  final a = TextEditingController(), b = TextEditingController();
  bool register = false, agreed = false, setup = false;
  DateTime? dob;
  @override
  void dispose() {
    a.dispose();
    b.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.s;
    if (s.role == 'boot')
      return const Center(child: CircularProgressIndicator());
    if (s.role == 'checking') {
      return const Center(child: Text('Checking workspace access…'));
    }
    final ownerCheck = s.role == 'verify_age';
    final first = s.role == 'setup' || setup;
    return feed([
      const SizedBox(height: 24),
      Row(
        children: [mark(), const SizedBox(width: 12), title('Tracefile', 25)],
      ),
      const SizedBox(height: 36),
      if (first) ...[
        over('Corporate research'),
        small,
        title('Connect your workspace', 31),
        small,
        note(
          'Use the Supabase project running Tracefile’s access rules. Only a public project key belongs here.',
        ),
        gap,
        box([
          field(
            a,
            'Supabase project URL',
            hint: 'https://project.supabase.co',
            type: TextInputType.url,
          ),
          gap,
          field(b, 'Publishable key', password: true),
          gap,
          act(
            'Connect',
            Icons.link,
            () => s.run(() async {
              await s.api.setup(a.text, b.text);
              a.clear();
              b.clear();
              if (mounted) setState(() => setup = false);
              s.role = 'login';
            }),
            prominent: true,
          ),
        ]),
        gap,
        box([
          over('Interactive preview', violet),
          small,
          title('Explore a sample dossier'),
          small,
          note(
            'Fictional records, scores and sources. No account or network access needed.',
          ),
          gap,
          act('View sample', Icons.play_circle_outline, () => s.run(s.demo)),
        ], accent: violet),
        if (setup)
          TextButton(
            onPressed: () => setState(() {
              a.clear();
              b.clear();
              setup = false;
            }),
            child: const Text('Back to sign in'),
          ),
      ] else if (s.role == 'login') ...[
        over('Secure workspace'),
        small,
        note('Verified email and age 18+ required for workspace access.'),
        small,
        title(register ? 'Create account' : 'Welcome back', 32),
        gap,
        field(a, 'Email', type: TextInputType.emailAddress),
        gap,
        field(b, 'Password', password: true, hint: '8 characters or more'),
        gap,
        act(register ? 'Sign up' : 'Sign in', Icons.arrow_forward, () async {
          final ok = await s.run(() => s.signIn(a.text, b.text, register));
          if (ok && mounted && register) {
            setState(() {
              register = false;
              b.clear();
            });
          }
        }, prominent: true),
        TextButton(
          onPressed: () => setState(() {
            register = !register;
            b.clear();
          }),
          child: Text(
            register ? 'Have an account? Sign in' : 'New here? Sign up',
          ),
        ),
        if (!register)
          TextButton(
            onPressed: () => s.run(() async {
              await s.api.resend(a.text);
              s.notice = 'If confirmation is pending, check your inbox.';
            }),
            child: const Text('Resend verification email'),
          ),
        note(s.api.base),
        TextButton(
          onPressed: () => setState(() {
            a.clear();
            b.clear();
            setup = true;
          }),
          child: const Text('Change workspace'),
        ),
      ] else if (s.role == 'apply' || ownerCheck) ...[
        over(ownerCheck ? 'Signed in · Workspace locked' : 'Waitlist'),
        small,
        title(ownerCheck ? 'Confirm your age' : 'Request access', 30),
        small,
        note(
          ownerCheck
              ? 'You must be at least 18 to administer this workspace. The server checks your birth date and records just the confirmation.'
              : 'Applications are for adults only. Your verified email, date of birth, name and reason will be stored for administrator review.',
        ),
        gap,
        box([
          note('Verified email'),
          Text(s.api.email),
          gap,
          if (!ownerCheck) ...[
            field(a, 'Full name', limit: 100),
            gap,
            field(b, 'Reason for access', lines: 3, limit: 600),
            gap,
          ],
          act(
            dob == null ? 'Date of birth' : dateOnly(dob!),
            Icons.calendar_today_outlined,
            () async {
              final now = DateTime.now();
              final v = await showDatePicker(
                context: context,
                initialDate: dob,
                initialEntryMode: DatePickerEntryMode.input,
                firstDate: DateTime(1900),
                lastDate: now,
              );
              if (v != null && mounted) setState(() => dob = v);
            },
          ),
          if (dob != null && !isAdult(dob!, DateTime.now()))
            note('You must be at least 18.', red),
          CheckboxListTile(
            contentPadding: EdgeInsets.zero,
            value: agreed,
            onChanged: (v) => setState(() => agreed = v ?? false),
            title: const Text('I confirm I am 18 or older.'),
          ),
          act(
            ownerCheck ? 'Confirm eligibility' : 'Join waitlist',
            Icons.send_outlined,
            agreed && dob != null && isAdult(dob!, DateTime.now())
                ? () => s.run(() => s.apply(a.text, b.text, dob, agreed))
                : null,
            prominent: true,
          ),
        ]),
        TextButton(
          onPressed: () => s.run(s.leave),
          child: const Text('Sign out'),
        ),
      ] else ...[
        box([
          over(s.api.email.isEmpty ? 'Access status' : 'Workspace locked'),
          if (s.api.email.isNotEmpty) ...[small, Text(s.api.email)],
          gap,
          title(
            const {
                  'check_failed': 'Workspace check interrupted',
                  'access_error': 'Workspace status unavailable',
                  'vault_error': 'Saved files unavailable',
                  'pending': 'Waitlist pending',
                  'rejected': 'Application declined',
                  'unverified': 'Verify your email',
                  'unconfigured': 'Setup incomplete',
                }[s.role] ??
                'Unable to open workspace',
          ),
          small,
          note(
            const {
                  'check_failed':
                      'Tracefile could not finish checking your permissions. Refresh to check again without retyping your password.',
                  'access_error':
                      'Tracefile could not read the account status returned by the server. Your password is not the issue. Refresh to check again.',
                  'vault_error':
                      'Tracefile could not read the saved dossiers on this device. Your files have not been changed. Keep the app installed and do not clear its data.',
                  'pending':
                      'Your application is awaiting review. Refresh to check your access.',
                  'rejected':
                      'The workspace administrator declined this application.',
                  'unverified': 'Follow the link in your confirmation email.',
                  'unconfigured':
                      'The database needs its private workspace configuration.',
                }[s.role] ??
                'Check your connection and retry.',
          ),
          gap,
          act(
            s.role == 'vault_error' ? 'Retry reading files' : 'Refresh status',
            Icons.refresh,
            () => s.run(s.role == 'error' ? s.init : () => s.refresh()),
            prominent: true,
          ),
          TextButton(
            onPressed: () => s.run(s.leave),
            child: const Text('Sign out'),
          ),
        ]),
      ],
      gap,
      note(scope),
      small,
      TextButton.icon(
        onPressed: () => showGuide(context, s),
        icon: const Icon(Icons.menu_book_outlined),
        label: const Text('Muse instructions'),
      ),
    ]);
  }
}
