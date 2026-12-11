# Roadmap - Tether Go

This is a living product and engineering roadmap. The goal is to ship a small,
real, phone-owned SSH terminal first, then expand only after the direct mobile
experience is reliable.

Status legend: **[planned]** not started, **[in progress]** active, **[blocked]**
waiting on something, **[done]** implemented in the current codebase.

## Current Bet

Tether Go should prove that a phone can be a useful remote control surface for
agent CLIs without becoming a chat renderer or desktop-session clone. v0.1 stays
small: direct SSH, real PTY, native terminal rendering, phone-owned sessions,
host-key TOFU, encrypted private keys, local notifications, and CLI-native
resume through explicit-ID helpers or manual flags.

The core invariant does not change by phase: raw PTY bytes go into the terminal
emulator, and user input goes back to stdin unchanged. Any status, notification,
usage, or resume feature must be a passive side channel.

## Phase 0 - Stack Proof

Status: **[done]**

Goal: prove the Android stack can render a real terminal surface before product
work depends on it.

- [done] Kotlin + Jetpack Compose Android scaffold.
- [done] ConnectBot `termlib` selected as the native terminal renderer.
- [done] Fake PTY pressure test for ANSI output, scrollback, resize, soft
  keyboard behavior, hardware-style keyboard input, and quick-bar input.
- [done] xterm.js WebView kept as a fallback, not the active path.

Exit gate:

- [done] A real terminal emulator can render TUI-shaped output on phone-sized
  and landscape layouts without app-side terminal re-rendering.

## Phase 1 - Direct SSH Terminal

Status: **[done]**

Goal: connect to a reachable host, open a real remote PTY, and keep the terminal
data path byte-preserving.

- [done] ConnectBot `cbssh` selected for SSH transport.
- [done] Password authentication for direct SSH.
- [done] Private-key authentication with imported key material.
- [done] Remote PTY allocation with `xterm-256color`.
- [done] Shell launch and CLI launch-command typing through PTY stdin.
- [done] Keyboard, terminal, and quick-bar input routed to SSH stdin unchanged.
- [done] SSH output streamed directly into `termlib`.
- [done] Resize propagated to the remote PTY through SSH window-change.

Exit gate:

- [done] Real TUIs such as `bash`, `vim`, `top`, Claude, Codex, and OpenCode can
  run through the same terminal path.

## Phase 2 - v0.1 Product Shell

Status: **[done]**

Goal: turn the transport spike into the smallest usable Tether Go app.

- [done] Session-list home grouped by host, with CLI chips and status dots.
- [done] New Session flow for host, auth, CLI tool, working directory, launch
  flags, environment variables, and labels.
- [done] Full-screen terminal view with mobile quick bar.
- [done] `SessionManager` owning multiple phone-owned SSH runtimes.
- [done] Persistent `termlib` emulator per session so scrollback survives
  navigation.
- [done] Host management, known-host pinning, and fail-closed changed-key
  behavior.
- [done] Encrypted private-key and optional passphrase storage through Android
  Keystore-backed local encryption.
- [done] Tether visual identity, launcher/in-app logo, desktop theme set, live
  theme switching, and terminal font-size setting.
- [done] Tablet/foldable expanded layout with session list plus detail pane.

Exit gate:

- [done] A user can create, reconnect, rename, disconnect, and remove
  phone-owned sessions without introducing desktop, relay, Vault, Coder, or
  local Android PTY dependencies.

## Phase 3 - v0.1 Release Hardening

Status: **[in progress]**

Goal: make the implemented app dependable enough for a first sideloaded v0.1.

- [done] Foreground `SessionService` owns sessions across configuration changes
  and backgrounding.
- [done] Persistent "sessions active" notification while the service is holding
  live SSH sessions.
- [done] Passive status detector for OSC 9, bell, waiting, and idle signals.
- [done] Phone-owned "waiting for input" and bell notifications for observed
  sessions.
- [done] Settings toggle for session notifications.
- [done] Push-to-talk voice input that types final speech recognition text into
  PTY stdin.
- [done] Add Android 13+ runtime notification-permission request/status UX so
  session pings are not silently disabled by the platform permission state.
- [in progress] Device validation for notification permission behavior,
  notification tap routing, foreground-service lifecycle, and swipe-away
  teardown.
- [in progress] Device validation for voice input permissions, unavailable
  recognizer handling, transcript insertion, and terminal focus behavior. Current
  dry-run found unusable transcript quality.
- [in progress] Fix terminal rendering/scrollback quality found during a live
  VM-backed Codex dry run.
- [done] Update `docs/SSH_PTY_SPIKE_TESTING.md` with release-candidate manual
  checks for notifications, voice, lifecycle, and foldable/tablet layout.
- [done] Refresh release checklist for debug-signed artifact distribution.
- [done] Confirm lint/test/assemble checks on the release-candidate branch.

Exit gate:

- [in progress] A debug APK artifact can be sideloaded and tested against a
  real SSH host with password auth, private-key auth, host-key TOFU, terminal
  resize, app backgrounding, notification pings, notification tap-to-session,
  and voice input. The current dry run found terminal rendering/scrollback and
  voice transcript quality blockers before this gate can close.

## Phase 4 - v0.1 Sideload Release

Status: **[in progress]**

Goal: publish a first intentionally scoped APK for trusted testers.

- [in progress] Draft `CHANGELOG.md` for v0.1. Final release notes stay open
  until sideload and device validation are complete.
- [done] Fill `docs/RELEASE_CHECKLIST.md` with the current dry-run pass,
  fail, and untested status.
- [done] Add tester-facing known issues and support notes.
- [done] Build and rename the local dry-run debug APK as
  `tether-go-v0.1.0-82d13a0-dry-run-debug.apk`.
- [in progress] Complete sideload, SSH auth, host-key, resize, notification,
  voice, lifecycle, and expanded-layout validation using the manual test notes.
  Sideload, password SSH, initial host-key TOFU save, interactive Codex typing,
  terminal touch scrolling, and folded/unfolded layout smoke testing have passed
  on one physical foldable; terminal rendering and voice input have failed.
- [planned] Tag the first v0.1 build once validation is complete. Do not tag
  while terminal rendering/scrollback and voice transcript quality are failing.
- [done] Keep Play Store/App Store signing and public distribution out of
  this phase.

Exit gate:

- [in progress] Trusted testers can install the APK, connect to their own SSH
  host, run an agent CLI, and report issues against a documented known-good
  baseline. The dry-run artifact installs and Codex can receive typed input, but
  terminal rendering/scrollback and voice quality failures block the v0.1
  baseline.

## Phase 5 - Post-v0.1 Depth

Status: **[planned]**

Goal: improve the phone-owned experience before adding shared-session backends.

- [planned] Better session lifecycle controls and clearer reconnect failure
  recovery.
- [done] Claude transcript picker per saved host: browse and resume remote
  Claude Code chats through a read-only exec side channel, plus
  reconnect-resumes-conversation via pinned `--session-id`.
- [done] Explicit-ID CLI-native command helpers for Claude, Codex, Copilot, and
  OpenCode, with Default / manual compatibility and fail-closed validation.
  These do not discover history or synchronize desktop sessions.
- [planned] Transcript pickers for Codex, Copilot, and OpenCode, without parsing
  or replacing the terminal stream; no implicit latest/last or missing-ID
  fallback for an explicit resume.
- [done] Guided New Session model (Claude/OpenCode/Codex), agent (OpenCode),
  native remote profile and reasoning effort (Codex) controls, with safe free-form
  identifiers, conservative manual-selector conflicts, and existing flag storage.
  No runtime model/profile catalog or account access is included.
- [planned] App-saved named launch profiles, after a separate design for secure
  launch-value storage and migration. These are distinct from a native Codex
  profile reference.
- [planned] Import/export of desktop-style environment configuration.
- [planned] Usage and quota tracking as passive side-channel data.
- [planned] More complete key management, including key labels, rotation
  guidance, and safer deletion flows.
- [planned] Broader manual test matrix across Android versions, phone sizes,
  foldables, tablets, keyboards, and SSH server configurations.

Exit gate:

- [planned] Tether Go feels reliable as a standalone direct-SSH mobile client,
  with fewer rough edges around reconnects, permissions, and repeat workflows.

## Phase 6 - Tether Family Integration

Status: **[planned]**

Goal: expand toward cross-device Tether behavior only after the direct mobile
client has earned the complexity.

- [planned] Tether Desktop API or Tether Agent for shared live sessions and
  richer notifications.
- [planned] Coder transport once there is a concrete test path.
- [planned] Vault-backed environment variables after a separate secrets design.
- [planned] Claude Remote Control handoff after the local direct-SSH story is
  stable.
- [planned] Local Android transport, likely Termux-backed or bundled userland,
  after a separate Android execution design.
- [planned] iOS only if Android proves valuable enough to justify a second
  platform.

Exit gate:

- [planned] A written architecture/security design exists for each cross-device
  or secrets-related integration before implementation begins.

## Non-Goals for v0.1

- Desktop session discovery.
- Automatic handoff from desktop to phone.
- Public relay service.
- Split panes beyond the existing wide-screen list/detail layout.
- Coder.
- Vault.
- Local Android PTY.
- App store distribution.
