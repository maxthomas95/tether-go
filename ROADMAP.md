# Roadmap - Tether Go

This is a living product and engineering roadmap.

Status legend: **[planned]** not started, **[in progress]** active, **[blocked]**
waiting on something, **[done]** implemented in the current codebase.

## Current Bet

Tether Go is desktop Tether translated for a phone: every desktop capability
that makes sense on a phone should have a phone-shaped equivalent, and the phone
it is designed around is a book-style foldable.

Two things stay fixed while that happens.

- **Dumb pipe, smart shell.** Raw PTY bytes go into the terminal emulator and
  user input goes back to stdin unchanged. Status, notifications, usage, git
  state and anything else the app knows about a session come from passive side
  channels, never from reading or rewriting the terminal stream.
- **The phone talks SSH and nothing else.** Desktop Tether has no network API,
  relay or agent today, so the phone does everything over direct SSH to the
  host: the terminal on a PTY channel, and read-only context on short exec
  channels beside it. Shared sessions with the desktop wait for a written
  design (see Tether Family).

## Designed For A Fold

The reference device is a book-style foldable (Motorola Razr Fold): a tall,
narrow cover screen and a near-square inner screen of about 850 dp. Layout
follows the window and the hinge, never the device model, so slab phones get
the cover-screen experience and tablets get the unfolded one.

| Posture | What it is for | Layout |
| --- | --- | --- |
| Folded, cover screen | Glance and intervene with one thumb | One pane. Sessions that need you are listed first. Terminal is full-screen with the quick bar at the bottom edge. |
| Unfolded, flat | Workspace | Session sidebar beside the terminal. The sidebar collapses to a rail to give the terminal the width. Two sessions can be open side by side or stacked. |
| Half-open, hinge horizontal (tabletop) | Watch and reply hands-free | Terminal on the upper half; a control deck (quick keys, voice, session switcher) on the lower half. |
| Half-open, hinge vertical (book) | Read and steer | Sidebar on the left half, terminal on the right half, split at the hinge. |
| Unfolded with a hardware keyboard | Desk mode | Keyboard shortcuts for switching, next-waiting and split; the quick bar gets out of the way. |

Rules every screen follows:

1. Folding or unfolding never drops a session, loses scrollback, or leaves the
   remote PTY at the old size.
2. Nothing interactive sits under the hinge.
3. On the cover screen, the actions you take most are within reach of one
   thumb at the bottom of the screen.
4. Unfolded space is spent on a second thing (a second session, or context
   about this one), not on wider margins.
5. The terminal view is the only source of the terminal grid size. The remote
   PTY follows it.

## Desktop Tether On A Phone

How each desktop capability translates. "Phase" points at the section below.

| Desktop Tether | Tether Go | Phase |
| --- | --- | --- |
| Session sidebar, grouped by environment and working directory | Session list grouped by host, then by working directory | 2 done, 8 |
| Attention queue and "N waiting" pill | Waiting filter; waiting count and "next waiting" in the terminal header; waiting sessions first on the cover screen | 5 done, 6 |
| Ctrl+P fuzzy switcher | Fuzzy session search; a switcher sheet inside the terminal; Ctrl+P on a hardware keyboard | 5 done, 6 |
| Split panes (2 or 4) and canvas | Two sessions on the unfolded screen, side by side or stacked. No four-way split or canvas: the cells would be too small to read | 6 |
| Hover preview of a session's last lines | Deferred until the terminal library exposes a read-only screen snapshot | later |
| Broadcast input to several sessions | Send one line to both sessions of a split | later |
| Bulk group actions (stop, restart, clear all) | Host group menu: reconnect all, disconnect all, remove ended | 8 |
| Duplicate session | Session menu | 8 |
| Workspace recipes | Saved sets of sessions that open together | later |
| Notification kinds with per-kind toggles, mute, suppress when focused | Waiting, bell and idle notifications with per-kind toggles; per-session mute; no ping for the session on screen | 3 done, 7 |
| (none: desktop has a keyboard) | Reply, approve or deny from the notification without opening the app | 7 |
| Outbound webhook | Not translated. The phone is the thing being notified | - |
| Ctrl+click URLs and OSC 8 links | Tap a URL or hyperlink to open it | 7 |
| OSC 52 clipboard (write-only) | Copies to the Android clipboard (write-only) | 7 |
| Bracketed paste | Paste key on the quick bar | 7 |
| Shift+Enter newline | Quick-bar key | 7 |
| Customizable keybindings | Editable quick bar; sticky Ctrl, Alt and Shift; a fixed hardware-keyboard shortcut set | 7 |
| Terminal search | Search in scrollback | later |
| 11 themes and JSON theme packs | Same theme set (done); theme packs | 2 done, later |
| Terminal and UI font choice, zoom | Font size (done); pinch to set font size | 2 done, 7 |
| Resume picker | Chat browser per host: Claude (done), then Codex, Copilot and OpenCode | 5 done, 9 |
| Conversation recovery by native id | Reconnect resumes the same conversation (Claude); explicit resume-by-id for all four CLIs | done |
| Git badges | Branch and dirty state per session, read over an exec channel | 9 |
| Worktrees, clone, new folder | Remote directory browser and recent directories in New Session. Worktree creation and clone stay on the desktop for now | 9 |
| Usage and cost per session | Read from the CLI's own transcript on the host | 9 |
| Quota | Later. It needs the CLI's OAuth token, which the phone should not read without a design | later |
| Child-agent listing | Subagent rows under a Claude session | 9 |
| CLI maintenance (check and update CLIs) | Host check: which agent CLIs are installed, and their versions. No remote updates | 9 |
| Environment cascade (app, environment, profile, session) | App defaults per CLI (done), host defaults, per-session overrides | 5 done, 10 |
| Launch profiles and environment presets with masking | Named launch profiles with values encrypted on the phone | 10 |
| Vault (KV v2, OIDC) | Later, after a secrets design | 13 |
| Coder workspaces | Later. It needs a Coder CLI or API path that does not exist on Android | 13 |
| Remote hooks (Node, SFTP, reverse forward on the host) | Not translated. Passive detection covers the phone's needs without installing anything on the host | - |
| Known-hosts management | View and forget pinned host keys | 12 |
| Encrypted local state | Keys, passphrases and passwords are Keystore-encrypted (done) | 2 done |
| Sessions that outlive the app | Opt-in tmux-backed sessions on the host; automatic reconnect when the network returns | 11 |
| Setup wizard | First-run onboarding: add a host, pick a CLI, start a session | 12 |
| Diagnostics export (scrubbed) | Share a scrubbed diagnostics file | 12 |
| Update check | Check GitHub Releases for a newer APK | 12 |
| In-app docs | Short help screen | 12 |
| Helm, J.O.B.S., Pip mascot, GIF panel | Not translated | - |

## Shipped Foundation (Phases 0-2)

Status: **[done]**

- Kotlin + Jetpack Compose app; ConnectBot `termlib` (libvterm) as the native
  terminal renderer; ConnectBot `sshlib` for SSH with a real remote PTY.
- Password and private-key authentication; host-key trust on first use with
  fail-closed changed-key handling; Keystore-encrypted keys, passphrases and
  saved passwords.
- Session-list home, New Session flow, full-screen terminal with a quick bar,
  host and key management, themes and font size.
- `SessionManager` owns several phone-owned SSH sessions, each with a
  persistent emulator so scrollback survives navigation.
- Two-pane layout on wide windows.

## Phase 3 - v0.1 Release Hardening

Status: **[in progress]**

Goal: make the implemented app dependable enough for a first sideloaded v0.1.

- [done] Foreground `SessionService` owns sessions across configuration changes
  and backgrounding, with a persistent "sessions active" notification.
- [done] Passive status detector for OSC 9, bell, waiting and idle signals, and
  phone-owned waiting and bell notifications.
- [done] Android 13+ notification-permission request and status UX.
- [done] Push-to-talk voice input that types the final transcript into PTY
  stdin.
- [done] Remote PTY follows the terminal view. The July dry run's rendering
  failure (wrapping, overprinting, broken scrollback in a live Codex session)
  was the host drawing for a 96x32 screen while the phone showed a narrower
  one. Verified on the foldable emulator across connect, reconnect, keyboard
  open and close, and fold and unfold.
- [done] Reconnecting a Claude session resumes its conversation without a
  ten-second stall (SSH library updated so a second channel can open on a live
  connection).
- [done] Saved passwords and private keys unlock on demand. The Keystore keys
  are usable for five minutes after a device unlock; the app now shows the
  system fingerprint or screen-lock prompt when one is needed instead of
  failing or asking for a password.
- [in progress] Re-run the dry-run checks on the physical Razr Fold: terminal
  rendering in a live Codex and Claude session, private-key auth, changed
  host-key handling, notification permission states, notification tap routing,
  foreground-service lifecycle, swipe-away teardown.
- [in progress] Voice input: the dry run found unusable transcript quality.
  Needs a pass on the device with the system recognizer's settings.
- [blocked] SonarCloud scan: the repository's `SONAR_TOKEN` is rejected
  (HTTP 403). Build, tests and lint run in a separate CI job and pass; the
  aggregate check stays red until the token is replaced.

Exit gate:

- [in progress] A debug APK can be sideloaded and tested against a real SSH
  host with password auth, private-key auth, host-key TOFU, terminal resize,
  backgrounding, notification pings, notification tap-to-session and voice
  input.

## Phase 4 - v0.1 Sideload Release

Status: **[in progress]**

Goal: publish a first intentionally scoped APK for trusted testers.

- [in progress] Draft `CHANGELOG.md` for v0.1. Final notes stay open until
  device validation is complete.
- [done] `docs/RELEASE_CHECKLIST.md` records the July dry-run pass, fail and
  untested status, with tester-facing known issues.
- [planned] Tag the first v0.1 build once the Phase 3 device pass is clean.
- [done] Keep store signing and public distribution out of this phase.

## Phase 5 - Launch And Resume Depth

Status: **[done]**

- [done] Fuzzy session search and an All / Waiting filter.
- [done] Per-session notification mute.
- [done] Guided launch settings (model, agent, Codex profile and reasoning) and
  phone-local per-CLI defaults.
- [done] Explicit resume-by-id for Claude, Codex, Copilot and OpenCode, with
  fail-closed validation.
- [done] Claude chat browser per saved host, and reconnect that resumes the
  same conversation.

## Phase 6 - Fold Workspace

Status: **[done on the emulator; needs a pass on the Razr Fold]**

Goal: the app uses the fold instead of merely fitting on it.

- [done] Posture model from Jetpack WindowManager (`FoldingFeature`) plus
  window size, unit-tested as a pure function: cover, unfolded, tabletop, book.
- [done] Unfolded: the session sidebar collapses to a rail and back, and the
  choice is remembered.
- [done] Unfolded split view: open a second session below or beside the
  first; each keeps its own PTY size; one has keyboard focus at a time.
- [done] Tabletop: terminal on the upper half, control deck on the lower
  half, nothing under the hinge.
- [done] Book posture: the list and terminal panes split at the hinge.
- [done] Terminal header: waiting count that jumps to the next waiting
  session, and a session switcher, so moving between sessions never needs the
  list.
- [done] Cover screen: sessions that need you are listed first, longest wait
  first.
- [done] A wait the CLI announced (OSC 9) stays "waiting" until you type into
  that session, instead of fading to idle after 30 seconds; a repaint caused
  by a fold or resize no longer reads as activity.
- [done] The workspace (open session and split) survives fold, unfold and
  leaving and reopening the app while the process lives.
- [done] Hardware keyboard: focus goes to the terminal when a session opens;
  Ctrl+Shift shortcuts for the switcher (P), next waiting (N), split (S),
  other pane (O) and sidebar (B).

Exit gate:

- [done] On the foldable emulator: open two sessions unfolded, fold, answer
  a waiting session from the cover screen, unfold, and find both sessions
  exactly as left, with matching remote PTY sizes at every step.
- [planned] The same pass on the Razr Fold, including a real tabletop hinge
  angle and a Bluetooth keyboard.

## Phase 7 - Intervene Faster

Status: **[in progress; first slice done on the emulator]**

Goal: answering an agent takes one or two taps, in any posture.

- [done] Quick bar with a second row of keys that can be hidden; sticky Ctrl,
  Alt and Shift (tap for one key, tap again to lock); a new-line key; paste;
  page up and down, home and end. In tabletop the same keys fill the deck.
- [done] Tap OSC 8 hyperlinks to open them. Only `http` and `https` links
  leave the app.
- [done] OSC 52 copy to the Android clipboard: write-only, dropped above
  100,000 characters, with a switch in Settings.
- [done] Reply from the notification: a line of text typed into PTY stdin
  exactly as if entered on the keyboard, after the device is unlocked.
- [done] No ping for a session that is on screen (landed with Phase 6).
- [planned] Edit which keys the quick bar shows.
- [planned] Tap plain-text URLs. `termlib` 0.2.0 only reports OSC 8 links.
- [planned] Quick replies: saved one-tap lines (for example "yes", "continue",
  "run the tests"), per CLI.
- [planned] Per-kind notification toggles (waiting, bell, idle).
- [planned] Pinch to set the terminal font size and keep it. `termlib` 0.2.0
  zooms on pinch but does not report the new size, so this waits for a newer
  `termlib`.
- [decided against] One-tap approve or deny from the notification. The app
  never reads terminal output, so the notification cannot show what would be
  approved; a typed reply keeps that decision with the person.
- [planned] Move `termlib` past 0.2.0 (adopted in Phase 6). 0.2.1 and later
  need compile SDK 37, and 0.3.16 and later also need Compose 1.13. Both are
  in place since the December 2026 toolchain upgrade (compile SDK 37.1,
  Compose 1.13), so what remains is the upgrade itself and a rendering
  regression pass. Dependabot ignores newer `termlib` until then.

## Phase 8 - Session Management

Status: **[in progress; first slice done on the emulator]**

- [done] Host groups fold away and stay folded; a folded group still says how
  many sessions it holds and how many are live. Waiting sessions keep showing
  under "Needs you".
- [done] Group actions: disconnect all, and remove ended (with a
  confirmation).
- [done] Duplicate a session (same host, credential, CLI, directory, flags
  and environment; its own conversation).
- [done] Session details sheet: launch command, flags, environment variable
  names (never values), host-key fingerprint, conversation id, PTY size and
  how long it has been connected.
- [done] Restart: reconnect in one action from the terminal menu; a Claude
  session resumes its conversation.
- [planned] Group by working directory inside a host.
- [planned] Reconnect all. Each session may need its own credential unlock or
  password, so this needs a queue, not a loop.
- [planned] Clearer reconnect failures, with the saved credential used
  automatically when one exists.

## Phase 9 - Remote Context

Status: **[in progress; git state done on the emulator]**

Goal: the things desktop Tether learns from the local machine, learned from the
host over read-only exec channels. Nothing here touches the terminal stream,
and nothing is installed on the host.

- [done] Git branch and change count per session
  (`git --no-optional-locks status --porcelain=v2 --branch`), read when the
  session connects and each time the agent stops, at most every 10 seconds.
  Shown on the session card, in the terminal header and in Details.
- [planned] Refresh git state on demand, and show it for a second directory
  when the agent works in a worktree.
- [planned] Remote directory browser and recent directories in New Session.
- [planned] Host check: which agent CLIs are installed, and their versions.
- [planned] Chat browsers for Codex, Copilot and OpenCode, matching the Claude
  one. No implicit "latest" fallback.
- [planned] Usage and cost per session from the CLI's transcript.
- [planned] Subagent rows under a Claude session.

## Phase 10 - Launch Configuration

Status: **[planned]**

- [planned] Host-level default flags and environment, between app defaults and
  per-session values.
- [planned] Named launch profiles. Environment values are Keystore-encrypted,
  masked in the UI, and never written to logs, previews or diagnostics.
- [planned] Environment presets that can be applied to a session or profile.
- [planned] Import of desktop Tether environment configuration from a file the
  user picks. Secret values are never exported by the desktop, so they are
  re-entered on the phone.

## Phase 11 - Staying Connected

Status: **[planned]**

- [planned] Automatic reconnect with backoff when the network changes or
  returns, using saved credentials only.
- [planned] Opt-in tmux-backed sessions: the CLI runs inside a named tmux
  session on the host, so it survives the phone losing signal, and reconnect
  reattaches. Off by default; requires tmux on the host; the terminal stream is
  still raw PTY bytes.
- [planned] Battery and data notes: keepalive interval setting.

## Phase 12 - App Plumbing

Status: **[planned]**

- [planned] First-run onboarding.
- [planned] Known-hosts management: view and forget pinned host keys.
- [planned] Diagnostics export, scrubbed of hosts, usernames, paths and any
  environment values.
- [planned] Update check against GitHub Releases.
- [planned] Help screen.
- [planned] Key management: labels, rotation guidance, safer deletion.

## Phase 13 - Tether Family

Status: **[planned]**

Each item needs a written architecture and security design before any code.

- [planned] Tether Agent or a desktop API for sessions shared live between
  desktop and phone, and for push notifications when the app is not running.
- [planned] Vault-backed environment values.
- [planned] Coder workspaces.
- [planned] Local Android execution (Termux-backed or bundled userland).
- [planned] iOS, only if Android earns it.

## Non-Goals

- A public relay service.
- Rendering agent output as chat bubbles, or any app-side re-rendering of the
  terminal.
- Installing helpers on the host for core features.
- Four-way splits or a free-form canvas.
- App store distribution before a sideloaded release has been validated.
