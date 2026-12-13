# Changelog

All notable changes to Tether Go will be documented in this file.

This project follows a human-maintained changelog. Dates use `YYYY-MM-DD`.

## Unreleased

### Changed

- New Session only starts sessions on saved hosts, as desktop Tether only
  starts them in saved environments. It no longer has address, port, user or
  sign-in fields: pick a host and its saved key or password is used, or the
  app asks for the password when none is saved. With no host yet, New Session
  offers Add host and comes back with it selected. Hosts typed into the old
  form were already saved, so nothing is lost. A session left unnamed takes
  its folder's name, else its host's name rather than the bare address.
- The terminal quick bar is redesigned. It is one row that always fits the
  screen, with nothing hidden off the edge: keyboard and voice, Esc, Tab, Ctrl,
  the up and down arrows, and a wide Enter in the accent color. The rest (menu
  digits, Y and N, new line, Ctrl+C and Ctrl+D, slash, paste, Alt, Shift and
  the navigation keys) is one tap away in a panel of three tidy rows that
  opens above the bar and stays open if you leave it open. Keys are
  same-width keycaps with a keyboard tap; a modifier on for one key is
  outlined, a locked one is filled and dotted. The tabletop deck uses the
  same layout with larger keys.

- Build toolchain: Gradle 9.9.3, Android Gradle Plugin 9.5.3, Kotlin 2.4.21
  and Compose BOM 2026.12.00 (Compose 1.13). The app now compiles against
  API 37.1, which Compose 1.13 requires; the target SDK stays at 36, so
  runtime behavior on the phone is not opted in to anything new.
- Updated Bouncy Castle from 1.85 to 1.87.
- Releases are now signed with a permanent Tether Go release key. From
  v0.1.0-beta.5 on, each release installs over the previous one and keeps
  saved hosts, keys and sessions. Moving from beta.4 or earlier takes one last
  uninstall, in every profile the app is installed in: Android refuses the
  update while any copy signed with another key remains.
- Releases are now release builds: not debuggable, and shrunk with R8 to
  about half the size (17 MB, from 36 MB). Class names are kept, so stack
  traces in logcat stay readable.
- Development builds are a separate app, `com.tether.go.dev` ("Tether Go
  Dev"), so one installed for testing no longer blocks installing a release.

## [0.1.0-beta.4] - 2026-12-11

The first pre-release since beta.3, and the first one cut with the process in
`RELEASE.md`. It adds the fold workspace, faster answers from the terminal and
from notifications, session management, per-session git state and Claude chat
browsing. It also fixes the remote PTY size mismatch behind the broken
terminal rendering in the July dry run, and reconnecting to a Claude session.

Checked on a foldable emulator against a test SSH host. Not yet checked on a
physical Razr Fold: fingerprint unlock and Bluetooth keyboards in particular
are untested in this build. Push-to-talk voice input has not been reworked
since the July dry run, where its transcripts were poor.

### Added

- Git state per session. A connected session shows its working directory's
  branch, how many files are changed, and how far it is ahead of or behind its
  upstream, on its card, in the terminal header and in Details. It is read
  with a read-only `git status` on a separate SSH exec channel when the
  session connects and each time the agent stops; nothing is read from the
  terminal and nothing is installed or written on the host. A directory that
  is not a repository, or a host without git, shows nothing.
- Session management:
  - **Details** (session **⋮** menu, or **Session details** in the terminal
    menu) shows how a session is launched and connected: status, endpoint,
    host-key fingerprint, working directory, launch command, flags,
    conversation id, terminal size and time connected. Environment variables
    are listed by name only; their values are never shown, including inside
    the launch command.
  - **Duplicate** saves a copy with the same host, credential, CLI,
    directory, flags and environment and connects it. The copy gets its own
    conversation: an explicit resume id is not copied.
  - **Restart** in the terminal menu reconnects a session in one step.
  - Host groups in the session list fold away (tap the host name) and stay
    folded across restarts. Each group has **Disconnect all** and
    **Remove ended…**, which asks first.
- Faster answers from the terminal:
  - The quick bar has a second row (the "⋯" key hides it, and the choice is
    remembered): sticky Ctrl, Alt and Shift, Tab, arrows, PgUp, PgDn, Home,
    End, ^C, ^D, "/" and Paste. A modifier applies to the next key from the
    bar or the keyboard; tap it twice to lock it. The first row gains a
    new-line key that adds a line without sending. Tabletop shows the same
    keys as a deck.
  - Paste goes through the terminal emulator, so programs that ask for
    bracketed paste get it.
  - Links a program marks as hyperlinks (OSC 8) open in the browser when
    tapped. Only `http` and `https` links are opened.
  - A remote program can copy text to the phone's clipboard (OSC 52), for
    example a yank in vim or tmux. Copies over 100,000 characters are dropped,
    the remote can never read the clipboard, and **Settings > Terminal** can
    turn this off.
  - Session notifications have a **Reply** action that types one line into
    that session and presses Enter, without opening the app. Android asks for
    the device to be unlocked first. Control characters are removed from the
    reply and it is capped at 2,000 characters.
- Fold workspace. The app now lays itself out for the phone's posture instead
  of only its width:
  - Unfolded, a terminal can be split with a second session, stacked or side
    by side. Each pane keeps its own remote PTY size, one pane owns the
    keyboard and the quick bar, and the session sidebar collapses to a rail of
    session badges (the choice is remembered).
  - Half open like a laptop (tabletop), the terminal fills the upper half and
    the lower half becomes a control deck: a strip of sessions and a grid of
    large quick keys. Nothing is drawn across the fold.
  - Half open like a book, the session list takes the left page and the
    terminal the right, meeting at the fold.
  - Folded, the session list opens with a "Needs you" section: waiting
    sessions first, longest wait first.
- Every terminal header now has a session switcher (tap the title) and, when
  other sessions are waiting, an "N waiting" pill that jumps to the next one.
- Hardware keyboard shortcuts: Ctrl+Shift+P switch session, Ctrl+Shift+N next
  waiting session, Ctrl+Shift+S split, Ctrl+Shift+O other pane, Ctrl+Shift+B
  sidebar. A terminal takes keyboard focus when it opens.
- Browse and resume Claude Code chats on a saved host. A host's chat list reads
  the CLI's own transcripts (`~/.claude/projects`) over a separate SSH exec
  channel, groups conversations by project with title, last prompt, and age,
  and opens a terminal running `claude --resume <id>` in the right directory.
  Each project also has "New chat", and Claude launch flags can be toggled.
- Add / edit host screen with a nickname and optional saved password
  (Android Keystore-encrypted). The home screen shows saved hosts as quick
  entry points to their chats.
- New Claude sessions are pinned with `--session-id`, so reconnecting after a
  dropped connection resumes the same conversation when its transcript exists.
- Guided New Session settings: Claude model; OpenCode model and agent; Codex
  model, native remote profile reference, and free-form reasoning effort.
  Active fields validate safe identifiers and reject overlapping manual
  selectors without deleting arguments. Empty controls preserve existing
  manual flags/defaults; changing CLI clears guided input. Only resolved quoted
  flags persist in the existing metadata schema. No catalog, account access,
  app-saved launch profiles, or secure launch-value storage is added.
- Explicit **Resume by ID** command helper for Claude, Codex, Copilot, and
  OpenCode, with safe native argument ordering/quoting, inline ID/argument
  validation, and a saved-configuration indicator. **Default / manual** retains
  raw flags and shell behavior; Custom has no guided resume mode. No remote
  history discovery, latest-session lookup, or desktop synchronization is added.
- Saved explicit resume IDs survive restart, rename, mute, and reconnect.
  Session records now carry the mute flag, the explicit resume ID, and the
  app-managed conversation ID as separate fields; records written by earlier
  builds (14, 15, or 16 fields) still load with their prior behavior. Invalid launch intent fails before save/connect,
  and invalid restored configurations surface an error rather than launching.
- Explicit Android 13+ notification permission action in Settings, with an
  Android settings fallback after denial/dismissal and refreshed app/channel
  access status on return. The app alert preference remains independent.
- Nord, Gruvbox Dark, Gruvbox Light, and Harbor appearance themes, completing
  the 11 built-in desktop theme choices.
- Ranked fuzzy session search across labels, SSH endpoints, working directories,
  and CLI tools, plus an All / Waiting filter in phone and expanded layouts.
  No-match results can be cleared without changing the active terminal.
- Per-session notification mute / unmute actions and a visible muted state.
  Mute preferences persist across app restarts; existing saved sessions default
  to unmuted, and muting clears an existing session alert.

### Changed

- Output that follows your typing counts as activity even when the keyboard
  opening had just resized the terminal.
- A session that announced it needs you (an OSC 9 notification, which Claude
  Code sends for permission prompts and at the end of a turn) now stays
  "waiting" until you type into it. Before, every wait faded to idle after 30
  seconds, so a prompt you had not seen yet dropped out of the Waiting filter.
  Waits inferred only from silence still fade to idle.
- A fold, rotation, split or keyboard change resizes the remote PTY and the
  remote program repaints. For a session at rest that repaint is no longer
  read as activity followed by a new "waiting".
- Session rows show "Waiting for you" or "Idle" instead of the transport's
  "xterm-256color shell connected".
- Leaving the app with the back key and reopening it returns to the session
  (and split) you had open, for as long as the app process is alive.
- Updated ConnectBot `termlib` from 0.0.39 to 0.2.0.
- Built-in theme colors now match corresponding current desktop tokens,
  including improved muted-text contrast. Stored theme IDs, picker order for
  existing themes, and the Mocha default are unchanged. Native terminal
  cursor/selection behavior and custom-theme import remain separate work.
- Session counts and connection actions consistently treat Connecting, Running,
  Waiting, and Idle as live; Idle sessions correctly offer Disconnect.

### Security

- Updated Bouncy Castle from 1.79 to 1.85. The app uses it for Ed25519 keys
  and host-key signatures, and 1.79 has published advisories that later
  versions fix.

### Fixed

- The remote PTY now matches the terminal you see. The grid size reported by
  the terminal view was dropped when it arrived before the shell was open
  (which is the usual order), so the host kept the 96x32 default while the
  phone drew a narrower grid; full-screen CLIs then wrapped, overprinted and
  scrolled wrongly. The last reported size is now remembered across connection
  attempts, used to open the PTY, and re-sent if it changed while connecting,
  so reconnecting and folding or unfolding keep the two in step.
- Reconnecting a Claude session resumes its conversation again. The check for
  an existing transcript runs on a second channel of the live connection, and
  the SSH library in use could not open one while the shell channel was open:
  every reconnect waited ten seconds and then started Claude with a
  `--session-id` that was already taken. The SSH library is updated from 0.3.0
  to 0.6.12, which multiplexes channels.
- Saved passwords and private keys work again after the phone has been unlocked
  for more than five minutes. The Keystore key that protects them needs a
  recent device authentication, and nothing asked for one: reconnect fell back
  to a password field (useless for a key-only host), key import and password
  save failed with "storage could not be updated", and the chat list asked for
  a password that was already saved. The app now shows the system fingerprint
  or screen-lock prompt when a stored credential is locked and then carries on
  with what you asked for. A phone with no screen lock is told to set one.
- Codex explicit resume recognizes profile/config option values (including
  short attached forms) rather than mistaking values named `resume` or `fork`
  for competing subcommands. Real selectors still fail closed.
- Argument errors use a general guided-launch hint; unrelated launch errors no
  longer mark the resume-ID field as invalid.
- Launch environment assignments now use `env` before quoted `NAME=value`
  arguments instead of attempting to execute the assignment as a command.
  Empty-environment launches are unchanged; real local POSIX-shell tests cover
  environment values, working directories, and native argument boundaries.
- Invalid launch previews display validation errors and disable Start rather
  than throwing during form rendering. Guided commands are prevalidated before
  SSH connection, not rebuilt unsafely in the connected-state coroutine.

## 0.1.0 dry-run candidate - 2026-07-03 (not tagged)

Prepared a debug-signed sideload candidate for tester dry-run validation. This
is not a tagged release, public release, or declaration that v0.1 validation is
complete.

Artifact for this pass:

- `tether-go-v0.1.0-82d13a0-dry-run-debug.apk`
- Source note: built locally from the current `fix/ssh-error-visibility`
  dry-run workspace. Commit `82d13a0` is the branch HEAD, not a release tag.
- SHA-256:
  `7839B12C46C8E08FF4BDF64695B985E24867F6DBFFEFF9D729A5F81725087DB4`

Validation recorded for this pass:

- Passed: `.\gradlew.bat test`, `.\gradlew.bat lint`, and
  `.\gradlew.bat assembleDebug`.
- Passed on `motorola_razr_fold_2026`: sideload install, app launch, password
  SSH to a VM, initial host-key TOFU accept/save, VM-backed Codex interactive
  typing, terminal touch scrolling, and folded/unfolded layout smoke testing.
- Failed on `motorola_razr_fold_2026`: terminal rendering/scrollback quality in
  a live Codex session, and push-to-talk voice transcript quality.
- Untested: private-key auth, changed-key host-key fail-closed behavior,
  terminal resize against `stty size`, Android notification permission behavior,
  notification tap routing, foreground-service lifecycle, and swipe-away
  teardown.

Known issues and tester support notes:

- The APK is debug-signed and intended only for trusted sideload testers.
  Release signing, Play Store distribution, and public release workflow are not
  configured for this dry run.
- Sessions are phone-owned for v0.1. Swipe-away, OS-kill, reconnect, and
  CLI-native resume behavior must be tested and reported as part of the dry run.
- Session pings require both the Tether Go session-notification toggle and
  Android app notification permission to allow posts.
- Push-to-talk voice input depends on microphone permission and an available
  Android speech-recognition service.
- Current dry-run blocker: push-to-talk speech recognition produced fake words
  and unusable transcript text during physical-device testing.
- Current dry-run blocker: the terminal showed bad spacing, overprinted old
  text, and broken scrollback behavior in a live Codex session.
- Reports should include the artifact filename, SHA-256, device model, Android
  version, screen mode, auth type, SSH server type, command or CLI under test,
  and exact reproduction steps.
- Do not include private keys, passphrases, passwords, tokens, or unredacted
  host details in reports, screenshots, logs, or issue comments.

## [0.1.0-beta.3] - 2026-06-07

Betas 1 to 3 (2026-05-29 to 2026-06-07) were tagged without changelog
sections of their own. This section covers all three.

### Added

- Tether product UI shell with the house visual identity. The session list is
  now the home screen, grouped by host, with CLI-tool chips, status dots, and
  per-session rename / disconnect / reconnect / remove actions.
- New Session flow: pick or enter an SSH host, choose password or imported
  private-key auth, select a CLI tool (Claude / Codex / Copilot / OpenCode /
  Custom), a working directory, common launch flags, environment variables, and
  a session label, with a live launch-command preview.
- Full-screen terminal view with a mobile quick bar (Esc, Tab, Enter, arrows,
  Ctrl-C, Ctrl-D, `/`, `Y`, `N`, soft-keyboard toggle) and inline reconnect.
- `SessionManager` owns multiple phone-owned SSH session runtimes, each with a
  persistent ConnectBot `termlib` emulator so scrollback survives navigation,
  and exposes observable session status. Launch commands are typed into the PTY
  on connect, preserving the dumb-pipe invariant.
- CLI tool registry, POSIX shell quoting, and launch-command builder ported from
  desktop Tether shared code.
- Theme system ported from desktop Tether: Catppuccin Mocha (default),
  Macchiato, Frappé, Latte, Tether (Default Dark), Tether Light, and Brass, with
  live theme switching and a terminal font-size setting.
- Hosts & keys management screen and a Settings screen (theme picker, font
  size, about).
- Tether logo branding for the launcher icon and in-app, plus a dark launch
  window background.
- CI now uploads the debug APK as a build artifact for sideloading.

### Changed

- `MainActivity` hosts the product navigation (`TetherGoApp`) instead of the
  terminal renderer spike screen.

### Removed

- The terminal renderer spike screen and fake-PTY pressure-test scaffolding,
  superseded by the product terminal view.

## Initial scaffold

- Initial repository structure, Android scaffold, terminal-renderer and SSH PTY
  spikes, host-key TOFU store, and private-key import storage.
