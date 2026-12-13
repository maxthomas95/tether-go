# Release Checklist - Tether Go

This checklist tracks the path from the initial Android scaffold to the first
debug-signed sideload release and later public releases.

## Before First Debug APK

- [x] Android stack selected and documented.
- [x] Gradle project committed.
- [x] Debug build command documented.
- [ ] SonarQube Cloud project imported, `SONAR_TOKEN` configured, automatic
  analysis disabled, and first CI-based analysis passing.
- [ ] License notices for Android dependencies started.
- [x] Basic smoke test documented.

## v0.1 Dry-Run Sideload Candidate

This section records the current dry-run candidate state. Status values are
`pass`, `fail`, or `untested`. No tag has been pushed, release signing is not
configured, and v0.1 is not release-complete.

Artifact:

- Version name: `0.1.0`
- Branch / HEAD: `fix/ssh-error-visibility` / `82d13a0`
- Source APK: `app/build/outputs/apk/debug/app-debug.apk`
- Renamed APK: `tether-go-v0.1.0-82d13a0-dry-run-debug.apk`
- SHA-256:
  `7839B12C46C8E08FF4BDF64695B985E24867F6DBFFEFF9D729A5F81725087DB4`
- Signing: Android debug signing only.

| Check | Status | Evidence / next action |
|---|---|---|
| Unit tests | pass | `.\gradlew.bat test` passed on this branch. |
| Android lint | pass | `.\gradlew.bat lint` passed on this branch. |
| Debug APK build | pass | `.\gradlew.bat assembleDebug` passed and verified `app/build/outputs/apk/debug/app-debug.apk`. |
| Renamed dry-run artifact | pass | Copied the debug APK to `tether-go-v0.1.0-82d13a0-dry-run-debug.apk`. |
| Sideload install | pass | Installed with `adb install -r` on `motorola_razr_fold_2026` over wireless ADB on 2026-07-03. |
| Password SSH auth | pass | Tester connected to a VM over password SSH and ran Codex. |
| Private-key SSH auth | untested | Validate against a reachable host with imported key material. |
| Host-key TOFU accept/pin | pass | Initial host-key TOFU prompt accepted and saved for the password SSH VM. |
| Host-key TOFU changed-key fail-closed | untested | Validate that a changed host key is rejected before authentication. |
| Interactive Codex session | pass | Tester connected to a VM, ran Codex, and confirmed typing/input works. |
| Terminal touch scrolling | pass | Tester reported swiping up/down in the terminal works. |
| Terminal resize and TUIs | fail | Codex session showed awful spacing, overprinted old text, and weird scrollback behavior. Still compare `stty size` after resize once rendering is fixed. |
| Android 13+ notification permission | untested | Validate denial, grant, and app-settings blocked states. |
| Waiting/bell session pings | untested | Validate pings only when the app toggle and Android permission allow posts. |
| Notification tap routing | untested | Validate compact terminal routing and expanded-layout detail selection. |
| Foreground-service lifecycle | untested | Validate backgrounding, active-count notification, and last-session disconnect. |
| Swipe-away teardown | untested | Validate phone-owned sessions disconnect and no stale foreground notification remains. |
| Push-to-talk voice input | fail | Voice-to-text produced very poor transcripts with fake words; permission and focus details still need a narrower retest. |
| Foldable/tablet expanded layout | pass | Folded/unfolded layout tested on `motorola_razr_fold_2026`; unfolded mode reported as excellent. Notification routing still needs coverage. |
| Docs alignment | pass | `CHANGELOG.md`, `ROADMAP.md`, `README.md`, this checklist, and `docs/SSH_PTY_SPIKE_TESTING.md` describe the dry-run artifact and keep unresolved validation open. |

Current dry-run blockers:

- Terminal rendering is not release-candidate quality. A live Codex session on a
  VM over SSH showed spacing problems, overprinted old text, and broken
  scrollback behavior.
- Push-to-talk voice input is not release-candidate quality. Speech recognition
  produced fake words / unusable transcript text during the device pass.

Current dry-run passes:

- The dry-run APK installs and launches on a physical `motorola_razr_fold_2026`.
- Password SSH to a VM works, the initial host-key TOFU pin is saved, and a
  VM-backed Codex session can run and receive typed input.
- Terminal touch scrolling works, though scrollback/rendering correctness is
  still blocked.
- Folded and unfolded layout behavior is good enough to continue validation.

## Debug Artifact Distribution

The July dry-run candidate below was debug-signed for trusted sideload
testers. Tagged pre-releases are now signed with the release key (see
[RELEASE.md](../RELEASE.md#signing)); app-store distribution remains out of
scope until the public release path is designed.

July dry-run handoff:

1. Build from a clean release-candidate branch:

   ```powershell
   .\gradlew.bat test
   .\gradlew.bat lint
   .\gradlew.bat assembleDebug
   ```

2. Rename the artifact with the version, commit, and dry-run scope:

   ```powershell
   copy app\build\outputs\apk\debug\app-debug.apk tether-go-v0.1.0-82d13a0-dry-run-debug.apk
   ```

3. Verify the artifact hash before sharing:

   ```powershell
   Get-FileHash .\tether-go-v0.1.0-82d13a0-dry-run-debug.apk -Algorithm SHA256
   ```

4. Share the renamed APK only with trusted testers, together with
   `docs/SSH_PTY_SPIKE_TESTING.md` and the known-issues section of the release
   notes.

Tagged pre-releases follow [RELEASE.md](../RELEASE.md): a `v*` tag on `main`
makes the `Release` workflow test, build, sign, checksum, attest and publish
`tether-go-<tag>.apk` as a release-signed GitHub pre-release.

## Before First Public Release

- [x] Release signing approach documented ([RELEASE.md](../RELEASE.md#signing)).
- [x] Signing keys excluded from the repo (Actions environment secrets, with an
  encrypted backup held outside GitHub).
- [ ] Dependency licenses reviewed.
- [ ] Host key verification tested.
- [ ] Private key storage reviewed.
- [ ] Logs checked for secret redaction.
- [ ] Release APK built from a clean checkout.
- [ ] Required checks in the `main-protection` ruleset match the active CI
  jobs (see [RELEASE.md](../RELEASE.md)). Once the Sonar token works, decide
  whether the **Gradle checks** build + Sonar aggregate becomes required; do
  not swap in a build-only aggregate.
- [ ] On the exact release PR head, inspect the coverage artifact and confirm
  both **SonarQube scan** and the Sonar quality gate pass; scan submission alone
  is not approval. Resolve the existing bootstrap 403 through project/token
  access, not by weakening the gate (see [SONAR.md](SONAR.md)).
- [ ] Confirm `versionName` is the intended release version; Sonar reads the same
  value. Recheck the main-branch scan and overall coverage after merge.
- [ ] GitHub Release notes written.

## Release Commands

Current debug build checks:

```bash
./gradlew test :app:createDebugUnitTestCoverageReport
./gradlew lint
./gradlew assembleDebug
```

`./gradlew assembleRelease` builds the unsigned, R8-shrunk release APK. Only
the `Release` workflow signs it; see [RELEASE.md](../RELEASE.md#signing).

## Debug Smoke Test

Build the debug APK with `./gradlew assembleDebug`, install it on an emulator or
device, launch Tether Go, and confirm the terminal screen renders. SSH terminal
rendering, host-key verification, and private-key import/auth have separate
manual checks in `docs/SSH_PTY_SPIKE_TESTING.md`.

### Session Discovery and Notification Controls

Validate on a phone and an expanded tablet/foldable layout:

- [ ] With no saved sessions, show **No sessions yet**. With saved sessions but
  no search/filter matches, show **No matching sessions** and a clear action.
- [ ] Find sessions by label, abbreviated fuzzy query, username, hostname, port,
  directory, CLI display name, and custom binary; matching results rank across
  hosts. Clearing search restores host grouping.
- [ ] All / Waiting combines with search; Idle and Running are not Waiting.
- [ ] Filtering the selected session out leaves its detail terminal open and
  connected. Clear the filter to restore its selected-row highlight. Navigate
  away/back and fold/unfold without losing the query or selected terminal.
- [ ] Connecting, Running, Waiting, and Idle count as active and offer
  Disconnect. Saved Disconnected/Error sessions offer Reconnect when supported.
- [ ] Mute one session through its menu; its row displays **Notifications muted**
  and an existing session alert disappears. Another session can still alert.
- [ ] Navigate away/back and restart the app: the mute preference remains.
  Upgrade from old saved sessions: all records remain and start unmuted.
- [ ] Unmute permits the next observed waiting/bell alert without replaying an
  old one. Global notification disable and active-terminal suppression still
  apply, and menu toggles do not interrupt raw terminal input/output.

### Built-in Theme Parity

- [ ] All 11 built-in themes are reachable in the Settings picker, including
  Nord, Gruvbox Dark, Gruvbox Light, and Harbor.
- [ ] Switching themes updates phone/expanded chrome and terminal foreground,
  background, and ANSI colors without reconnecting sessions.
- [ ] Saved theme choices survive restart; missing/unknown choices use Mocha.
- [ ] Check muted labels and light/dark terminal readability on a device.
  Native cursor/selection rendering is not claimed to match desktop exactly.

### Android Notification Access

- [ ] On Android 13+, a fresh install shows accurate permission status and
  requests permission only after tapping Enable Android notifications.
- [ ] Grant, deny, and dismiss the prompt: no fake success or automatic retry.
  After denial/dismissal, the action opens Android notification settings.
- [ ] Disable app notifications and the Session activity channel separately;
  the settings affordance targets the relevant page and status refreshes on return.
- [ ] On Android 8-12, never request POST_NOTIFICATIONS; use system settings.
- [ ] Repeated taps, cancellation, navigation, and configuration changes do not
  leave a stuck action or change the in-app session-alert switch.
- [ ] The foreground service continues its required ongoing notification
  independently of the in-app session-alert preference.

### Explicit Native Resume and Launch Validation

These device/real-host checks remain outstanding; JVM tests use fake local CLIs,
not real agent accounts. Validate on phone and expanded/foldable layouts:

- [ ] Default / manual with empty guided settings keeps existing raw flags (including manual resume) and
  is never labeled New. Custom cannot enable guided resume.
- [ ] Resume a known full native ID on the selected host with Claude, Codex,
  Copilot, and OpenCode; verify native CLI results and raw terminal behavior.
  Do not infer Copilot remote history discovery from its explicit command helper.
- [ ] Blank, whitespace/control, overlong, or option-like IDs show an inline
  error and disable Start. Correcting input restores the preview and Start.
- [ ] Conflicting split/equals/attached/grouped/quoted selectors, incomplete
  known options, and shell expansions/operators/globs block guided launch;
  safe quoted values work. Default / manual with all guided settings cleared
  remains the escape hatch.
- [ ] Switching CLI clears guided mode and ID, does not reuse another CLI's ID,
  and revalidates retained Extra arguments when guided mode is selected again.
- [ ] Cancel/back/reopen, repeated taps, and fold/unfold never start a hidden
  launch or silently change resume intent. No latest/last choice is offered.
- [ ] Unknown/missing IDs are handled by the native CLI without any app retry
  as fresh/latest or a Claude/Copilot `--session-id` substitution.
- [ ] Restart, rename, mute, and reconnect preserve the configured explicit ID;
  upgrade fourteen-/fifteen-field records without losing flags/env/timestamps.
- [ ] Invalid saved guided configuration fails before SSH, with a readable
  reconnect error rather than a crash or fresh launch.
- [ ] Valid env values with spaces, quotes, dollars, and semicolons arrive
  unchanged; invalid names show an error instead of crashing the preview.
  Do not use secrets: launch fields are not encrypted.

### Guided Model, Agent, and Codex Settings

These device/real-host checks remain outstanding; fake local CLI argv tests do
not verify remote model, agent, profile, or reasoning availability:

- [ ] Claude shows Model; OpenCode shows Model and Agent; Codex shows Model,
  Native profile, and Reasoning effort. Copilot/Custom show none of these.
- [ ] Empty controls preserve manual/native defaults. Valid identifiers produce
  the expected preview; overlapping manual selectors, invalid identifiers,
  incomplete options, ambiguous short groups, and `--` show an error and block
  Start without rewriting Extra arguments or incorrectly marking the resume ID.
- [ ] Claude/OpenCode bracket model aliases arrive literally. Codex reasoning
  reaches the CLI as one `model_reasoning_effort="high"` config argument; test
  another supported effort such as `xhigh` on the actual remote installation.
- [ ] Choose an existing Codex native profile on the selected host, including a
  safe name such as `resume`/`fork` if configured. Combine settings with explicit
  resume IDs and confirm the remote CLI accepts the invocation.
- [ ] Clear fields, change CLI repeatedly, cancel/back/reopen, and fold/unfold.
  No stale guided values cross tools: each switch loads only that CLI's saved
  defaults and resets resume mode/ID. Retained Extra arguments are revalidated;
  repeated Start taps never duplicate the launch.
- [ ] Restart/reconnect reproduces resolved flags both with and without an
  explicit resume ID. Existing fourteen-/fifteen-/sixteen-field records retain
  flags, environment, timestamps, mute, and resume behavior. No new schema
  column or app-saved launch profile is introduced.

### Phone-local CLI Launch Defaults

These UI/device checks remain outstanding; JVM store/state tests are not device QA:

- [ ] Fresh install/no saved records starts with blank fields for every tool;
  Copilot and Custom have no managed-default editor or preference access.
- [ ] Settings Save normalizes and persists only valid fields for the selected
  Claude/OpenCode/Codex CLI. Other tools' records remain unchanged. Invalid typing
  stays visible with an inline message and cannot be saved.
- [ ] Change tools repeatedly, Cancel edits, Back, reopen Settings, and fold/unfold
  while editing. Unsaved edits never become defaults. Repeated Save/Clear actions
  do not affect another tool. Clear and all-empty Save reset only this CLI.
  Exercise tool-switch then Save/Clear/Cancel/field edit before recomposition:
  callbacks from the old editor must not act on the newly selected CLI.
- [ ] New Session starts from the selected tool's saved snapshot. Edit fields,
  cancel/back, and reopen: the per-session override never changes Settings.
- [ ] Conflicting Extra arguments remain byte-for-byte visible and block Start.
  Use no defaults clears only guided fields; Restore saved defaults reloads them.
  Both retain manual arguments and explicit resume ID/mode. Tool change still
  resets resume ID/mode and common flags, with no cross-tool default leakage.
  Exercise tool-switch then Restore/field edit before recomposition: stale
  callbacks must not copy the previous CLI's defaults into the current tool.
  Delayed old-tool resume mode/ID edits and common-flag toggles must likewise
  leave the new tool's reset state intact; retained Extra arguments stay shared.
- [ ] Simulate malformed/unknown-version defaults: show a recoverable error,
  preserve the record, block Save and Start rather than silently discarding it.
  Explicit Settings Clear recovers; no-default use acknowledges the error only
  for this session. Failed save/clear/read actions surface an error, not success.
  After a valid preview, force Restore to fail and immediately tap Start before
  recomposition: current-state validation must block all key reads/host saves/SSH.
  Likewise, a same-frame tool/field/manual-argument change must use the current
  validated profile rather than the earlier preview.
- [ ] Start a session using saved defaults, then change/clear them in Settings.
  Existing/running sessions and reconnect retain their original resolved flags,
  explicit ID and sixteen-field schema; no defaults lookup changes their launch.
- [ ] Confirm local preferences survive ordinary process restart; do not interpret
  an `apply()`/Save return as proof of synchronous disk durability. No host/native
  config inspection, secret storage, desktop/backend sync or model lookup occurs.
