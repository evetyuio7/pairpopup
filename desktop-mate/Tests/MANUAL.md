# M1 hardware checklist

Run the automated benchmark separately via `bash Tests/benchmark.sh`. These checks need physical hardware or interaction.

- [ ] On a fresh install verify that Nova blinks, nods and reacts to the pointer. Confirm clicks pass through empty space around ears and tail.
- [ ] Check all right-click submenus and menu bar fallback while hidden.
- [ ] Hold Control and Option in another app for 0.5 s. Type, dismiss with Esc, and re-open. A short tap should do nothing. Verify suspension while VoiceOver is active.
- [ ] Switch from Polybot to Lite via the displayed shortcut, then restore it. Repeat with an imported VRM during loading. Check that the imported file survives.
- [ ] Test the conditional local Apple provider if available, and the offline provider picker. Changing provider should isolate context.
- [ ] Compare the status panel against the Orbit row in Activity Monitor. Run the synthetic policy tests for recovery and quit thresholds. Avoid intentionally heating up the computer.


- [ ] Native-only build with Xcode command line tools; codesign verification; launch via open.
- [ ] Full build with Node; verify local renderer assets exist; no runtime CDN or blank background.
- [ ] Menu bar icon; no dock icon; selected avatar visible and background transparent; click through empty space.
- [ ] Single click pat, double click poke, drag and release, inspect right-click menu; test pointer at silhouette margins.
- [ ] Move across monitors with different scaling and negative coordinates; disconnect monitor; verify pet remains visible.
- [ ] Deny Accessibility and confirm graceful desktop-floor motion; grant and test focused-window edge perching.
- [ ] Test Spaces with toggle enabled/disabled; ordinary fullscreen, Stage Manager; note OS restrictions.
- [ ] Import permitted VRM 0.x and 1.0 files; verify pose, blink, look, spring bones, tint, drag/dance/sleep; reject malformed and external-resource models.
- [ ] Switch back to original; restart; verify import persistence when a valid model is selected.
- [ ] Schedule reminder 1 min ahead; hide pet; reminder appears at due time; test deletion and overdue restart.
- [ ] Offline chat; no external request; test local and independently authorized cloud provider credentials; invalid model, timeout, bad key, non-HTTPS external endpoint.
- [ ] No memory file by default, enable and save messages, clear and confirm file removed. Verify API keys absent from settings.json.
- [ ] Enable speech then mute; ensure no speech while muted.
- [ ] Start-at-login toggle and user approval; relaunch.
- [ ] Enable bridge then run smoke_bridge.py; disable and confirm port closed; restart and confirm old token rejected.
- [ ] Activity Monitor: compare native idle, VRM idle, walking, hidden; record CPU%, energy impact, RAM; test thermal behaviour under extended idle.
- [ ] Validate signing/notarization on actual macOS distribution and review actual dependency licences before release.
