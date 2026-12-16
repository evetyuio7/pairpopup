# Luma • Android AI router

Luma runs a language model on your phone, routes to a trusted private model server or simulates two accounts without spending money. It is a single-user Android workspace. The package is **dev.luma.router**. This project lives entirely in the **Luma** directory on **luma-router**. The only addition outside it is the branch-specific build workflow.

[Builds and APK downloads](https://github.com/evetyuio7/pairpopup/actions/workflows/luma-router.yml?query=branch%3Aluma-router) · [Project source](https://github.com/evetyuio7/pairpopup/tree/luma-router/Luma)

## Install on a phone

1. Open the latest successful **Luma Router APK** run while signed in to GitHub.
2. Under **Artifacts**, download **Luma-APK**. Extract the archive and open **Luma.apk** on a 64-bit Android device. Use your device's permitted installation process. The archive also contains the SHA-256 checksum and signing certificate.
3. This is a debug build. Unless the repository has a stable Luma-only debug signer configured, builds can have different signatures. Android may reject an in-place update. Do not uninstall an existing installation without first saving your chats. Uninstalling removes local data and keys. Text exports are for reading, with no restore feature.
4. **Luma-source** contains a separately zipped Android Studio project, including its wrapper. No account, signing key, API key, chat or model weight is distributed with the app.

## Try switching for free

1. Open Chat, finish or skip onboarding and tap **Try the simulator**. Confirm to reset simulator counters, select simulator-only mode and initialise two profiles if needed. Existing real connections stay separate.
2. Send **The project name is Violet**. The simulator deliberately identifies itself. Account 1 uses Prism with a two-request allowance, labelled Pro, and a 50% switch point. After one request the Dashboard shows 1/2.
3. Send **Continue**. Account 2 takes over. Tap its answer label to inspect the original choice, switch reason, estimated context and editable handoff.
4. Run the simulator setup again from Accounts. In Routing select **429** or **partial** for the next response. A simulated cooldown lasts one minute. Partial interrupts the first stream. Inspect the saved fragment and the packet that reaches the backup. **offline** simulates a transient error with increasing backoff.
5. Turn off **Simulator only** under Routing to return to actual models. Queued simulator prompts stay in their own pool. Start a separate chat for private work to keep earlier test conversation out of the context.

## Use on-device inference

1. Go to Providers → On device. Use **Get Qwen3** to open the public [Qwen3-0.6B model file](https://huggingface.co/litert-community/Qwen3-0.6B/blob/main/Qwen3-0.6B.litertlm) in a browser or choose another compatible, trusted LiteRT-LM file you have permission to use. Review the model licence and hosting terms. The starter download is about 614 MB. Leave extra room for a private copy and model cache.
2. Tap **Import model** and select the .litertlm file. The original Qwen3-0.6B.litertlm filename triggers a SHA-256 check against the revision inspected for this build. Changed or incomplete downloads fail that check. Other models require your own source verification. No model weights are bundled or uploaded.
3. Open Accounts, create a profile and connect **On device**. Choose a local cap and window. Tap **Test connection** to load the model. Initialisation can take time. On-device answers use the CPU and are limited to 768 output tokens. A small model has real limitations, especially for long documents and reasoning.
4. Choose the main model under Routing. Each account has independent local accounting. The model library is shared between profiles on this device. A model's speed, quality, context, vision support and cost are editable hints. Enable vision only for compatible multimodal files. The starter model accepts text.
5. In Chat, use the task chip for explicit task selection, the model chip for a one-message choice, or the menu to fork, pin facts, export or hand off. Use a short key and value per line such as **Project: Violet**. The consistency warning catches simple conflicts only.

## Private server and credentials

The custom adapter is for **self-hosted inference only**. It supports a trusted private IPv4 or loopback HTTPS address with a valid, Android-trusted certificate covering the IP, a /v1 base path, a models list and streamed chat completions. Example address format is https://192.168.1.10:8443/v1. No public endpoints, redirects, proxy discovery, insecure HTTP or disabled certificate checks. Only connect servers authorised to process all content in the thread.

1. In Providers add the exact model name under Private server. Set the actual context size and input capabilities.
2. Under Accounts connect Private server. Enter the private base URL, and if required a dedicated revocable token for that local server. Never enter a third-party cloud key or a password. Blank retains an existing token at an unchanged endpoint. Disconnect to erase it. Test checks the server's model list. Sync in Providers can add other listed names.
3. Keep tokens out of code, Git, Gradle properties, CI variables, chat and screenshots. The encrypted credential field uses a per-connection AES-GCM key generated in Android Keystore. The app never prints request bodies or credentials. Wiping deletes all Luma credential keys and local private connections. Revoke server-side access separately.
4. The local request budget is user-defined. It is independent of provider quotas. Manual counter resets leave cooldowns in force. Requests, characters and images are counted locally. When available, response usage and supported rate headers are displayed. Missing token counts use a rough four-character estimate. Time estimates depend on the observed pace. A monthly window runs to the corresponding day of the next month, starting from setup or reset.
5. A server refusal blocks private routes across both slots. A different eligible on-device model can continue. A permanent quota or access error needs actual resolution at the server. Network errors back off, and repeated failures open a circuit across private connections. The queue survives restarts and retries on network changes, while the screen is active, and via best-effort Android background work. An interrupted stream resumes from a saved partial reply, not from a guaranteed server cursor. Some text may repeat.

## Scope and service terms

OpenAI ChatGPT, Claude, Gemini, Grok, Meta AI, DeepSeek, Mistral, Perplexity, Cohere and OpenRouter appear as **catalog entries only**. There are no hosted API adapters or subscription login flows in this edition. The catalog is illustrative and editable. Availability, age requirements and model names change. Luma cannot retrieve consumer subscription usage, transfer a plan or confer permission to use an API. Plan names are labels. There is no automatic account creation, web scraping or credential cycling around service limits. Review provider terms before distribution. This is a product scope decision, not a legal opinion.

- [OpenAI terms](https://openai.com/policies/terms-of-use/), [Services Agreement](https://openai.com/policies/services-agreement/) and [billing separation](https://help.openai.com/en/articles/9039756-managing-billing-for-chatgpt-and-the-api-platform)
- [Gemini API age and use requirements](https://ai.google.dev/gemini-api/terms)
- [Anthropic policy for consumer and developer services](https://www.anthropic.com/policy)

## Build in Android Studio

1. Clone the branch or extract the source artifact. With Git use the following commands.

~~~sh
git clone --single-branch --branch luma-router https://github.com/evetyuio7/pairpopup.git
cd pairpopup/Luma
~~~

2. Open **Luma**, the folder containing settings.gradle.kts. Use Android Studio with Android Gradle Plugin 8.13.2 support, JDK 17 and Android SDK Platform 36. In SDK Manager install platform tools and build tools 35.0.0. Gradle 8.13 is pinned by the wrapper. The version catalog in gradle/libs.versions.toml lists the other pinned dependencies.
3. Sync Gradle. Select the app run configuration, connect your Android device or start an API 35 x86_64 emulator and press Run. Android 9 (API 28) is the minimum to keep a modern device and security baseline. The target is API 36 for Android 16 behaviour. Native runtime libraries are included for arm64-v8a and x86_64.
4. For command-line builds run the commands below. On Windows use gradlew.bat. Debug output is app/build/outputs/apk/debug/app-debug.apk.

~~~sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest
~~~

5. Optional Google identity uses Android Credential Manager. The repository does not include a registered OAuth client. For a build you administer, register the Android package and signing SHA-1 with Google and create the associated Web client. Put its public client ID in the private user Gradle properties file under LUMA_GOOGLE_CLIENT. Rebuild. No client secret is required in the app. Without configuration the UI says Local profile. The selected email is a local identity label. This app has no remote authentication backend, cloud sync or multiple-user isolation. Do not treat the identity selector as server-side authentication.

## Signing and release

Use Android Studio → Build → Generate Signed Bundle / APK → APK → app. Create or select your own private keystore outside this repository, back it up securely, choose release, then verify the APK with Android SDK apksigner. Keep the same release certificate for upgrades and raise versionCode for each release. The release configuration has shrinking disabled for native inference and reflection compatibility. No production signing credentials are used by GitHub. For personal testing CI optionally accepts a separate LUMA_DEBUG_KEYSTORE_B64 repository secret holding a standard Android debug keystore. Never use the release key for that secret.

## Architecture and privacy

- Compose Material 3, an activity-scoped ViewModel, Flow and Room Paging keep the visible thread bounded. A process-scoped repository explicitly injects storage and adapters so WorkManager and UI share one queue and one inference lock.
- Domain contains RouterEngine, UsageTracker, HandoffManager and redaction. Data contains Room entities, the send queue, preferences, encrypted token vault and file import/export. Providers contains the registry, simulator, LiteRT-LM implementation and Retrofit/OkHttp SSE adapter.
- INTERNET and ACCESS_NETWORK_STATE support the private endpoint and offline queue. POST_NOTIFICATIONS is optional. WorkManager contributes scheduler permissions in the merged manifest. System file pickers and speech intents avoid broad storage and direct microphone permissions. Speech services and browsers have their own privacy settings.
- Chats, drafts, summaries and imported images use app-private storage without separate database encryption. Backup is disabled. Inspect exports before sharing. Redaction cannot identify arbitrary personal information. No analytics or remote crash reporting is configured.

## Verification checklist

- [ ] Create two profiles, try a third and verify the limit dialog. Delete one and confirm that slot can be reused.
- [ ] Follow the simulator sequence above. Check the exact 50% boundary, model labels, rate-limit fallback, fragment recovery and packet editing.
- [ ] Pin Project: Violet, fork to another model and check both histories. Verify that Markdown and plain text include the switch and packet.
- [ ] With only an authorised private server selected, disconnect networking, send, rotate and reopen. Confirm the draft or queue remains. Restore the network and check a single successful turn.
- [ ] Test a throwaway private-server token. Export settings and a chat and search for it. Wipe credentials and verify the private connection is gone after restart.
- [ ] Test notifications, reset windows, a large conversation, voice input, speech stop, device model memory use, vision on a compatible model and attachment removal on the target phone.
- [ ] Check light and dark themes, manual overflow, task order and a release-signed upgrade on a test device before distributing.
