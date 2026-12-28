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
2. Create a company brief. Optional multiline extra details are sent verbatim to Muse as untrusted context. Do not enter confidential or personal information. Leave the field empty for the original ten-field job. Use Open Mail or Copy task email for manual delivery. Both reserve the round and enter waiting status. Send the draft yourself. Reopening the same task does not consume another round. The hosted send button requires the optional edge function.
3. Check the reply for scope. Choose a JSON file or paste the reply at the matching task. The parser checks the ID, depth, enums, dates and URLs. Duplicate source visits in later rounds are ignored. A page may substantiate multiple distinct claims in one round.
4. Inspect the conclusions and evidence, start a new round or close the task. Each send consumes one depth and one round. Both limits are three. Queue entries show local progress, not remote browser telemetry.
5. Files → Rescore JSON accepts a previously exported Tracefile dossier up to 500 KB and saves a closed copy with the original task ID. It never replaces an existing file or contacts Muse. Existing encrypted dossiers from older builds are rescored in memory when opened, including offline, and exports use the refreshed values. Files supports search, date and status filters, source inspection and Markdown or JSON export. An explicit Android share or export produces an unencrypted copy. Remove copies you no longer need.

## Access and storage

The Android Keystore protects an AES-GCM key. Atomic, app-private snapshots contain separate JSON and Markdown entries for each task. Accounts are separated by project and user ID. Session credentials also use encrypted app storage. A previously approved signed-in device can read its cached files offline on startup. Sign out removes the offline session. Clearing storage or uninstalling can make all local reports unrecoverable. Use a trusted, locked device. Remote revocation cannot erase a disconnected device's existing files.

The database is authoritative for waitlist actions and hosted requests. The app never embeds a service key, SMTP password or model key. Direct table access is denied. Apply `supabase/migrations/202612280001_tracefile.sql` as the project owner. For optional hosted delivery deploy `supabase/functions/trace-worker`. Its gateway configuration allows the handler to verify the supplied user token through the authenticated PostgREST function before any provider call. Use server secrets RESEND_API_KEY and TRACE_FROM with an authorized sender. The verified account is the reply-to address. Provider acceptance is not proof of inbox delivery.

For optional AI selection set GEMINI_MODEL to an available structured-output Gemini model and set GEMINI_API_KEY on the server. Cloud selection requires explicit opt-in. The phone transmits at most six eligible findings. Gemini can prioritize up to four indexes. The phone retains the remaining topics and sends no extra details to the summary service. No conversational model may invent evidence or change scores.

## Scoring assumptions

Scores describe evidence quality. Check the original documents for current status. Registries and court filings start at 55, other government publications at 50, company sites at 45, news at 40, petitions at 30, reviews at 20 and forum or other records at 10. Old other labels stay in JSON. Recognized official hosts and selected docket mirrors receive an inferred classification in the report. Unknown origins stay unclassified. A filed statement remains attributable to its author.

High, medium and low matches adjust scores by +10, −12 and −30. Low matches, excluded jurisdictions and possible legacy entities are capped at 24. A medium match stays below 50 without high-match corroboration and below 80 with it. A different corporate suffix for the same target triggers review against the requested form or a high-match primary record. A stronger, at least equally well matched conflict deducts 30 and overrides the numeric status. Use conflicts_with for explicit contradictions within a category. Distinct current legal names conflict automatically. Records from the past two years gain 5. Evidence older than five years loses 10 with an exception for founding and registration records.

Independent high-match confirmations add 15 each up to 30. Registrable domains use the bundled Public Suffix List. Court copies and company sites each count as one family. Ownership and headquarters fragments add at most 5 per domain up to 10 within the same 30-point budget and cannot promote a claim across a conclusion threshold. This conservative heuristic can miss paraphrases and cannot identify every syndicated source or common owner. Review provenance manually.

Objective and context prioritize topics. Off-topic facts lose 8 points. Context never supplies evidence or an extra source. The local summary selects up to six distinct supported findings, conserving separate address roles and showing record dates. No registered office is inferred from an agent or headquarters.

## Upgrading the worker

Use the updated assets/muse.md in Muse's persistent instructions and deploy the matching trace-worker function. Optional extra_details is validated on the phone and server. The server reconstructs the bounded public search plan and rejects modified queries. Changes to planning.dart must be reflected in index.ts and both test suites. Source types are validated by the on-device reply parser. Supabase stores no dossiers or facts and needs no schema migration for this release.

## Build

Flutter 3.38.9, Java 17, Android 36, minimum Android 8.0. Run `flutter pub get`, `flutter analyze`, `flutter test` and `flutter build apk --release`. The workflow runs on main and tracefile-muse. Download Tracefile-release-apk under Actions. Without signing secrets the CI job generates an ephemeral key. Configure TRACEFILE_KEYSTORE_B64, TRACEFILE_STORE_PASSWORD, TRACEFILE_ALIAS and TRACEFILE_KEY_PASSWORD for repeatable signing. Local release builds without signing configuration use the developer debug key. Android requires the same certificate for an in-place upgrade. Back up your reports before changing installations. Uninstalling destroys the private vault. Optional repository variables TRACEFILE_SUPABASE_URL and TRACEFILE_PUBLISHABLE_KEY preconfigure the public endpoint.

The SQL permission tests run in an isolated PostgreSQL-compatible database using @electric-sql/pglite 0.3.14 and Node. Run `node supabase/tests/access.mjs` with that dependency available. Run `deno test --allow-env supabase/functions/trace-worker/index_test.ts` to test the edge request guards. These checks use local data and mock provider calls. The workflow runs both before assembling the release. No test sends email.

The domain suffix data in assets/public_suffix_list.dat comes from the Public Suffix List at https://publicsuffix.org/list/public_suffix_list.dat, distributed under MPL 2.0.
