# Tracefile

An Android workspace for studying public corporate filings and source quality. Private people, residential addresses, restricted sources and technical reconnaissance are outside its scope. The user chooses each round. No unattended browsing or background inbox access runs on the phone.

## First launch

The release supports a read-only fictional preview. A configured Supabase workspace is required for real data. An operator must deploy the database migration and provision one row in the private configuration table using a privileged SQL session. The row contains the verified administrator email and the fixed Muse destination. Real addresses stay out of Git. Use a dedicated project with email confirmations enabled. A deployment with no configuration grants nobody admin access. Keep the private schema out of exposed API schemas. For the first deployment, run the SQL file in the dashboard SQL editor, then run the following privately after replacing both example addresses. The optional private deployment script supplied to the workspace owner combines these operations.

```sql
insert into tracefile_private.config(singleton, admin_email, worker_email)
values(true, 'owner@example.org', 'worker@example.org')
on conflict (singleton) do nothing;
```

Version 1.1 requires the 1.1 SQL bootstrap. Reapply it when upgrading from 1.0. It preserves existing configuration and applications. It adds live session checks and an owner declaration. For external signups, configure a verified email sender in Supabase Auth. Keep email confirmation enabled. Sign up with a password you choose on the device. No shared credentials are created.

On the device, enter the project HTTPS URL and its publishable key, then sign up, verify email and sign in. The verified owner email must complete the server-side 18+ declaration before it receives administrator access. The server stores the confirmation time for the owner. Other users submit an adult waitlist application. The database checks age and attestation and guards review functions. Self-attestation is not identity verification. Evaluate privacy, consent and retention requirements before collecting real dates of birth.

## Workflow

1. Open the workspace settings and copy the Muse instructions to the worker's persistent configuration. The exact contract is also in `assets/muse.md`.
2. Create a company brief. Use Open Mail or Copy task email for manual delivery. Both reserve the round and enter waiting status. Send the draft yourself. Reopening the same task does not consume another round. The hosted send button requires the optional edge function.
3. Check the reply for scope. Choose a JSON file or paste the reply at the matching task. The parser checks the ID, depth, enums, dates and URLs. Duplicate source visits in later rounds are ignored. A page may substantiate multiple distinct claims in one round.
4. Inspect the conclusions and evidence, start a new round or close the task. Each send consumes one depth and one round. Both limits are three. Queue entries show local progress, not remote browser telemetry.
5. Files supports search, date and status filters, source inspection and Markdown or JSON export. An explicit Android share or export produces an unencrypted copy. Remove copies you no longer need.

## Access and storage

The Android Keystore protects an AES-GCM key. Atomic, app-private snapshots contain separate JSON and Markdown entries for each task. Accounts are separated by project and user ID. Session credentials also use encrypted app storage. A previously approved signed-in device can read its cached files offline on startup. Sign out removes the offline session. Clearing storage or uninstalling can make all local reports unrecoverable. Use a trusted, locked device. Remote revocation cannot erase a disconnected device's existing files.

The database is authoritative for waitlist actions and hosted requests. The app never embeds a service key, SMTP password or model key. Direct table access is denied. Apply `supabase/migrations/202612280001_tracefile.sql` as the project owner. For optional hosted delivery deploy `supabase/functions/trace-worker`. Its gateway configuration allows the handler to verify the supplied user token through the authenticated PostgREST function before any provider call. Use server secrets RESEND_API_KEY and TRACE_FROM with an authorized sender. The verified account is the reply-to address. Provider acceptance is not proof of inbox delivery.

For optional AI selection set GEMINI_MODEL to an available structured-output Gemini model and set GEMINI_API_KEY on the server. Cloud selection requires explicit opt-in. The phone transmits at most 40 eligible claims and accepts only indexes into those claims. Without this option, TextRank selects local sentences. No conversational model may invent evidence or change scores.

## Scoring assumptions

Verification is a rubric label, not proof. Review classification and domain independence by hand. Text matching ignores case and extra spaces within a category. Independent domains use the bundled Public Suffix List. Separate domains under common ownership can still appear independent. Distinct current legal names conflict. For multi-valued categories, the worker identifies specific conflicting claims in conflicts_with. A stronger non-low-match source overrides the weaker claim. No penalty applies solely because a second legitimate office exists.

## Build

Flutter 3.38.9, Java 17, Android 36, minimum Android 8.0. Run `flutter pub get`, `flutter analyze`, `flutter test` and `flutter build apk --release`. The workflow runs on main and tracefile-muse. Download Tracefile-release-apk under Actions. Without signing secrets the CI job generates an ephemeral key. Configure TRACEFILE_KEYSTORE_B64, TRACEFILE_STORE_PASSWORD, TRACEFILE_ALIAS and TRACEFILE_KEY_PASSWORD for repeatable signing. Local release builds without signing configuration use the developer debug key. Android requires the same certificate for an in-place upgrade. Back up your reports before changing installations. Uninstalling destroys the private vault. Optional repository variables TRACEFILE_SUPABASE_URL and TRACEFILE_PUBLISHABLE_KEY preconfigure the public endpoint.

The SQL permission tests run in an isolated PostgreSQL-compatible database using @electric-sql/pglite 0.3.14 and Node. Run `node supabase/tests/access.mjs` with that dependency available. Run `deno test --allow-env supabase/functions/trace-worker/index_test.ts` to test the edge request guards. These checks use local data and mock provider calls. The workflow runs both before assembling the release. No test sends email.

The domain suffix data in assets/public_suffix_list.dat comes from the Public Suffix List at https://publicsuffix.org/list/public_suffix_list.dat, distributed under MPL 2.0.
