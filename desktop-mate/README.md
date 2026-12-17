# Orbit • macOS desktop companion MVP (0.1.0)

An original, expressive robot character with optional user-supplied VRM avatars. This is a separate macOS project inside PairPopup, not a reproduction of Desktop Mate assets or interface. It does not touch the existing Android files.

## Run on Apple Silicon

Requirements: M1 or later, macOS 14+ (targeting macOS 26), Xcode Command Line Tools, and Node.js 22+ for the VRM renderer.

From the repository:

```bash
git fetch origin
git switch desktop-mate-macos
cd desktop-mate
xcode-select --install   # only if command line tools are not installed
bash build.sh
open build/Orbit.app
```

If Node/npm is unavailable or you only need the native original robot:

```bash
bash build.sh --native-only
open build/Orbit.app
```

The script bundles the app (arm64), compiles the native host with the installed macOS SDK, optionally bundles pinned npm dependencies with esbuild, and ad-hoc signs the bundle. npm requires internet for the initial dependency installation; the built renderer does not use a CDN. npm will produce a package lock on first successful install; commit that lock after testing for reproducibility. No installer, Apple developer account, API subscription, or AI service is required for the offline MVP.

Move the built app to Applications before granting Accessibility or setting Start at Login. Use a consistent app path and signing identity to avoid permission resets on rebuild. Launch once and look for the sparkle icon in the menu bar. The app intentionally has no Dock icon.

## Controls

- Orbit idles near the bottom of the display and looks toward your cursor.
- Click to pat, double-click to poke, drag to move, right-click for commands.
- Menu: Hide/Show, Chat, New reminder, Manage reminders, Import VRM, original avatar, Dance, Sleep, Mute, Settings, permission request, Milo bridge token, Quit.
- Settings: choose accent color, provider + model, endpoint, optional Keychain key, personality, local memory, speech, automatic movement, all Spaces, fullscreen preference, localhost bridge, and launch at login.
- The built-in robot is hand drawn in AppKit; no copied artwork. Its outfit equivalent is a customizable accent shell. The VRM renderer tints materials but does not swap clothing meshes.
- To import an avatar, select a self-contained VRM/GLB 2.0 file under 40 MB that you have permission to use. VRM 0.x/1.0 compatibility depends on model features and the upstream library. Imported files are copied into Orbit's private Application Support directory. Select original avatar to remove the saved copy.

## Window edge behaviour and permissions

Choose "Enable window-edge tracking…" in the menu. The optional macOS Accessibility request opens a system prompt. Grant Orbit access via System Settings > Privacy & Security > Accessibility. Orbit checks trust before accessing only the focused window's rectangle. It does not read window titles, text, keyboard input or screenshots. Without permission, normal desktop-floor motion works.

The algorithm reads focused-window position/size at approximately 1.1-second intervals on a background queue, converts AX global top-left coordinates into AppKit bottom-left coordinates, chooses the display and clamps movement to its visible bounds. When an edge has enough space, the pet moves or jumps toward it; otherwise it walks at the desktop floor. No dependency on private window server APIs. Window-edge collisions and multiple simultaneous platform candidates are v1 work.

The floating transparent NSPanel uses a small character-only window. The native silhouette hit test toggles ignoresMouseEvents on the pointer polling loop; while dragging it remains interactive. Imported VRM uses a conservative rectangular hit zone, not pixel-perfect alpha hit testing. Bubbles never capture input. A hide command gives complete click-through. Pointer polling can leave a one-frame transition.

Multiple displays with negative coordinates are supported by the screen-clamp algorithm. Spaces and fullscreen use AppKit collection behaviours; macOS 26, Stage Manager, fullscreen apps and protected/system surfaces may override them. Orbit never tries to bypass OS boundaries. Fullscreen opt-in is disabled by default.

## AI and data

Offline mode is the default. The provider switch implements OpenAI-compatible chat completions, Anthropic Messages, Gemini generateContent, and local Ollama /api/chat. Custom uses the OpenAI-compatible request/response format. Enter the exact model ID available in your independently authorized provider account. Endpoint is configurable for Ollama or Custom; Ollama is restricted to loopback. HTTPS is required for non-local custom endpoints. Redirects are disabled to avoid forwarding credentials. No model discovery or account setup is performed.

API keys live in Keychain per provider. Chat history is session-only unless memory is enabled. Memory file is a bounded recent transcript, not a vector database. Clearing memory deletes the file. Changing provider can include recent chat turns, so clear memory first if you do not want previous conversation sent to the new provider. Be aware that enabled cloud providers receive typed prompts and recent chat messages; nothing from Accessibility is sent. TTS is optional and silent by default, using system speech; microphone/STT is not implemented. No AI calls take place in the background.

Local files: ~/Library/Application Support/Orbit/
- settings.json: preferences (no secret)
- memory.json: opt-in recent conversation
- reminders.json: scheduled reminders
- avatar.vrm: imported avatar
- Keys: macOS Keychain service com.orbit.desktopmate

Reminders are persisted and shown when due while Orbit runs; an overdue reminder is shown when Orbit next runs. They are not guaranteed to wake a sleeping or powered-off Mac. Optional speech requires the sound setting. Start at Login uses SMAppService and may require user approval in System Settings > General > Login Items.

## Milo local bridge

Off by default. Turn on in Settings, then use "Copy Milo bridge token." The server listens only on 127.0.0.1:48765. Each enable/start generates a new token. It has a five-second connection timeout, bounded connections/body sizes, no remote listening, no shell, no filesystem read/write operations beyond the pet's existing persistence features, and only five allowed actions.

```bash
# Copy the token in Orbit's menu, then paste it when prompted:
read -r -s -p "Orbit token: " ORBIT_TOKEN; echo
curl --fail-with-body -sS http://127.0.0.1:48765/v1/action \
  -H "Authorization: Bearer $ORBIT_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"action":"speak","text":"Task complete."}'
unset ORBIT_TOKEN
```

POST /v1/action JSON:
| action | fields | meaning |
|---|---|---|
| speak | text | Text bubble (and speech only if enabled) |
| emote | name | idle, walk, sit, jump, fall, pat, poke, sleep, dance |
| moveTo | x, y | AppKit global logical points, bottom-left origin; clamped |
| remind | text, time | Unix epoch seconds, future time |
| setMood | mood | neutral, happy, relaxed, surprised, angry, sad |

Example: {"action":"remind","text":"Stretch break","time":1797550200} (replace timestamp with a future value).

Success: HTTP 200 + {"ok":true}. Invalid token: 401. Unsupported or invalid action: 422. Request parsing errors: 400/413. Only HTTP POST is implemented. Milo can use the REST endpoint from the same Mac. Do not expose it through a tunnel or port forwarding. A future MCP server can wrap these five methods as schema-validated tools; WebSocket and MCP transports themselves are not included in this MVP.

## Architecture

```
desktop-mate/
  build.sh
  Info.plist
  Sources/
    main.swift        App delegate, panels, movement, reminders, menu, chat
    Character.swift   Native robot renderer, VRM adapter, avatar validation
    Services.swift    Persistence, Keychain, AX, pluggable AI, HTTP bridge
    Settings.swift    Native settings and chat views
  Web/
    package.json
    index.html        Local WebKit content
    orbit.js          three-vrm load, pose, spring bones, facial expressions
  Tests/
    smoke_bridge.py
    MANUAL.md
```

Swift/AppKit is the host because overlays, permissions, screen coordinates, login and menu bar are macOS-native. Three.js with three-vrm is a replaceable renderer: the original robot requires no JS runtime at all. UniVRM/Unity offers stronger animation tooling but a larger runtime and native overlay bridge. Godot is an alternative with third-party VRM support; window geometry and permissions would still need native code.

Native geometry/input update 30 Hz; AX polling at ~0.9 Hz, on a background queue; renderer at 24 fps, pixel ratio capped at 1.5; hidden state pauses drawing. Actual CPU/battery must be measured. VRM uses procedural skeletal poses and VRM.update (including spring bones), not a production animation library. Rendering depends on avatar skeleton and expressions. WKWebView's drawsBackground KVC is a non-public implementation detail; validate transparency on macOS 26 and consider replacing it during hardening if unsupported.

## Test and release

Run the manual checklist in Tests/MANUAL.md on the M1. To exercise the HTTP bridge after enabling it, run python3 Tests/smoke_bridge.py (paste the token at prompt). Tests are opt-in and send harmless visible action commands.

For personal builds the script ad-hoc signs. For public distribution, use your authorized Developer ID Application certificate, a stable bundle identifier and hardened runtime:

```bash
codesign --force --options runtime --timestamp --sign "Developer ID Application: YOUR NAME (TEAMID)" build/Orbit.app
codesign --verify --strict --verbose=2 build/Orbit.app
ditto -c -k --keepParent build/Orbit.app build/Orbit.zip
xcrun notarytool submit build/Orbit.zip --keychain-profile YOUR_NOTARY_PROFILE --wait
xcrun stapler staple build/Orbit.app
spctl --assess --type execute --verbose=2 build/Orbit.app
```

Use Apple's official Developer ID and notarization instructions to configure a notary profile. Do not grant unnecessary entitlements or broadly disable Gatekeeper. This initial source has not been compiled on a Mac, notarized, performance profiled or tested with a physical VRM model. An App Store shipment would need a separate review of sandboxing, Accessibility and WebKit transparency.

## MVP to v1

- 0.1.0: Original character, transparent panel, pointer interactions, simple poses and perching, accent tint, VRM loader/animation path, chat adapters and Keychain, local reminders, menu, login, authenticated loopback HTTP.
- 0.2: Native macOS build fixes from real device tests, pixel-exact VRM hit masks, model-library management, renderer cancellation/error handling, richer motion clips and VRM variants.
- 0.3: Multi-window geometry cache (eligible windows only), path planning, collision/contact and edge following, monitor/Spaces stress tests, renderer/idle performance measurements.
- 0.4: Explicitly enabled STT with microphone privacy onboarding, richer reminder management and notification delivery, separate opt-in MCP adapter for the existing allowlist and optional WebSocket transport.
- 1.0: Stable signed/notarized package, reproducible dependencies, robust avatar clothing/texture variations, accessibility review, privacy review, automated macOS regression tests and M1 battery benchmarks.

References: Apple AppKit NSWindow.CollectionBehavior, AXIsProcessTrustedWithOptions, SMAppService, Developer ID notarization, and pixiv/three-vrm documentation. All model/texture assets are user-supplied or original.
