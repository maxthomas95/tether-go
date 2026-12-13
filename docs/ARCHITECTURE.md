# Architecture - Tether Go

## Current Status

The app now has the Tether product UI shell on top of the SSH transport. A
session-list home screen, a New Session flow, a full-screen terminal view, host
& key management, and settings (theme + font) are wired through a small
in-memory navigation back stack. A `SessionManager` owns multiple phone-owned
SSH session runtimes, each backed by an `SshTerminalSession` transport and a
persistent ConnectBot `termlib` emulator. The app connects directly to a
user-provided SSH host with password or private-key auth, requests an
`xterm-256color` PTY, opens a shell, types the constructed launch command into
the PTY, streams raw SSH channel bytes into the terminal, and routes keyboard
and quick-bar input back to the SSH channel unchanged.

The current app also persists minimal host records, pinned known-host keys, and
imported SSH private keys. An unknown host key pauses first connection for
explicit SHA-256 fingerprint confirmation, accepted keys are pinned per
host/port, and changed keys fail closed before authentication. Private keys and
optional passphrases are stored through an Android Keystore-backed AES-GCM
wrapper around local preferences; host records store only a selected private-key
id reference. A foreground `SessionService` owns sessions while the app process
is alive, posts phone-owned notifications for observed waiting/bell events, and
exposes a push-to-talk voice input path that types final transcripts into PTY
stdin.

## Scaffold Stack

- Kotlin + Jetpack Compose.
- Android Gradle Plugin 9.5.3 with Gradle 9.9.3.
- AGP 9 built-in Kotlin support plus the Compose compiler plugin.
- Compose BOM 2026.12.00.
- Compile SDK 37.1, target SDK 36, min SDK 26.
- Application ID and namespace `com.tether.go`.
- GitHub Actions runs `./gradlew test`, `./gradlew lint`, and
  `./gradlew assembleDebug` on pull requests and pushes to `main`.
- SonarQube Cloud is configured for CI-based Gradle scanner analysis under
  project key `maxthomas95_tether-go`.
- ConnectBot `termlib` is used for the native terminal renderer.
- ConnectBot `cbssh`, published as `org.connectbot.sshlib:sshlib`, is used for
  the SSH PTY spike.

## Core Invariant

```
Keyboard / quick-bar / voice input
    -> terminal input path
    -> SSH channel stdin
    -> remote PTY
    -> CLI
    -> remote PTY stdout/stderr
    -> terminal renderer
    -> screen
```

The output stream must not be parsed, filtered, transformed into chat UI, or re-rendered as custom widgets. Status detection may observe a passive copy of the stream.

## v0.1 Architecture Direction

```
Android app
    - host/session list
    - terminal view
    - quick input bar
    - local known-hosts store
    - secure key storage
        |
        v
SSH transport
    - authenticate
    - verify/pin host key
    - request PTY
    - open shell or launch command
    - stream bytes
        |
        v
Remote host / VM
    - shell
    - Claude / Codex / Copilot / OpenCode / custom CLI
    - CLI-native transcript and resume metadata
```

## Product UI Architecture

```
TetherGoApp (root)
    - stores: SshHostStore, SshPrivateKeyStore, SessionStore, SettingsStore (including LaunchDefaultsStore)
    - SessionManager (alive for the app process)
    - theme + font state, in-memory navigation back stack
        |
        +-- SessionListScreen   (home: sessions grouped by host, status, CLI chips)
        +-- NewSessionScreen    (saved host/CLI/dir/flags/env/label -> SessionDraft)
        +-- TerminalScreen      (termlib terminal + mobile quick bar)
        +-- HostsScreen         (manage hosts + imported keys)
        +-- SettingsScreen      (theme, terminal font, notifications, CLI defaults, about)
```

- **Sessions run on saved hosts.** As desktop Tether requires a saved
  environment, New Session only picks a saved host; it has no address or
  sign-in fields. The host's stored key or password is resolved through
  `SshStoredAuthResolver` (after a credential unlock when needed), and a host
  with no saved password asks for one in `SshPasswordDialog`. With no host
  saved, New Session offers Add host, and the editor returns to New Session
  with the new host selected.
- **Posture-aware layout.** `ui/fold/WindowPosture.kt` turns the window width
  and the Jetpack WindowManager `FoldingFeature` into one of four postures with
  a pure, unit-tested function: `Compact` (cover screen, slab phones),
  `Expanded` (unfolded flat, tablets), `Tabletop` (half open, fold horizontal)
  and `Book` (half open, fold vertical). `TetherGoApp` picks the layout from
  it: the back stack alone on compact; the session sidebar (or its rail) beside
  `TerminalWorkspace` on expanded and book, with the panes meeting at the fold
  in book; `TabletopTerminal` (terminal above the fold, control deck below)
  in tabletop. One back stack records what is open for every layout, so a fold
  or unfold needs no hand-off. A split view (`ui/fold/SplitView.kt`) only
  remembers the focused session's companion; navigation always points at one
  focused session, which is the pane that owns the keyboard and quick bar.
  Each visible terminal reports its own grid, so each pane has its own remote
  PTY size. `WorkspaceMemory`, owned by the foreground service, keeps the
  arrangement for the life of the process.
- **Attention queue.** `session/AttentionQueue.kt` orders waiting sessions by
  how long they have waited. It feeds the "Needs you" section, the header's
  waiting pill, the switcher order and the rail. The passive `StatusDetector`
  has three taps, none of which alter the stream: PTY output (as before), PTY
  input (typing answers a wait the CLI announced with OSC 9, which otherwise
  does not fade to idle) and PTY resize (a repaint right after a resize is not
  activity for a session at rest).
- **Terminal input helpers.** `ui/terminal/` holds the quick bar and tabletop
  deck (`QuickBar.kt`: one weighted row that never scrolls, plus a "more keys"
  panel of fixed rows), the key layout and how each key is sent
  (`QuickKeys.kt`), and `StickyModifiers`, which is also `termlib`'s
  `ModifierManager` so a pending Ctrl, Alt or Shift applies to soft-keyboard
  input too. Every key goes through the emulator's key encoder, never as a
  hand-built escape sequence, so application cursor mode and bracketed paste
  are honored.
- **What the remote may ask the phone to do** is limited to three emulator
  callbacks, each with a policy in pure, tested code: open a hyperlink (OSC 8,
  `http`/`https` only, `TerminalLinks.kt`), copy to the clipboard (OSC 52,
  write-only, size-capped, user switch, `TerminalSideChannels.kt`) and ring
  the bell. Nothing reads or rewrites the output stream for these.
- **Session details.** `session/SessionDetails.kt` builds the details sheet's
  rows as a pure function. The launch command shown there is built from a copy
  of the profile whose environment values are replaced, so no code path can
  put a value on screen. Live facts (connected-since, last PTY size, host-key
  fingerprint) come from `SessionManager.runtimeInfo`.
- **Remote context.** Facts about the host come from exec channels on the
  live SSH connection, never from the terminal stream. `session/GitStatus.kt`
  builds the read-only `git status` command and parses its porcelain v2
  output; `SessionManager.refreshGit` runs it when a session connects and
  when the status detector reports the agent stopped, rate-limited per
  session, and clears the result on disconnect.
- **Notification reply.** The session notification's Reply action starts the
  foreground service with a `RemoteInput` result; `SessionManager.sendLine`
  strips control characters (`replyLine`) and writes the line, then Enter, to
  that session's PTY stdin. The action requires an unlocked device.
- **SessionManager** holds one runtime per session: an `SshTerminalSession`
  transport plus a persistent `termlib` `TerminalEmulator`. It exposes an
  observable `StateFlow<List<SessionUiModel>>` (metadata + derived status) for
  the list, creates/persists sessions, reconnects using stored private-key auth
  when available, and types the launch command into the PTY once on connect.
- **Session discovery** is pure metadata-only fuzzy ranking, adapted from the
  desktop session switcher. Label / directory / SSH endpoint / CLI weights are
  1.0 / 0.6 / 0.45 / 0.4, with stable input order on ties. The All / Waiting
  filter uses the shared status helpers. Query state is hoisted above compact
  and expanded layouts and never drives session selection or transport state.
- **Launch command** is assembled by `LaunchCommandBuilder` from the
  `cli` package (CLI registry + POSIX `ShellQuote`), ported from desktop Tether
  shared code. Default / manual with empty guided settings preserves raw shell flags. Explicit native
  resume-by-ID uses a pure literal-only POSIX argument reader, conservative
  selector-conflict validation, and single-argument shell quoting. This parses
  launch input only, never CLI output. Validated commands are cached before
  saving/connecting and written once to stdin; invalid restored configurations
  publish an existing session error without allocating a terminal/opening SSH.
  Nonempty environment assignments are prefixed with `env`; zero-env commands
  are unchanged.
- **Guided launch settings** use immutable `GuidedLaunchSelection` snapshots:
  Claude model, OpenCode model/agent, and Codex model/native profile/reasoning.
  The pure `GuidedLaunchFlags.normalize` validator is shared by saved defaults
  and per-session resolution. `GuidedLaunchFlags.resolve` returns the
  original fragments untouched when all fields are empty. Active fields use
  desktop-compatible bounded identifier allowlists, the literal-only POSIX
  argument reader, and a value-aware conflict scan. Overlapping manual selectors,
  ambiguous short forms, incomplete known options, and end-of-options markers
  fail closed; unrelated words and config payloads are not removed. Every final
  token is shell-quoted, including literal TOML quotes in Codex reasoning config.
  One resolved flag list feeds both preview and `SessionDraft`, then the existing
  native resume builder if selected. Only those flags persist; no column or
  transport changes are needed. Native profile means a pre-existing remote
  Codex configuration reference, not an app-saved launch profile. There is no
  runtime catalog, account lookup, or availability verification.
- **CLI launch defaults** use `PreferenceBackedLaunchDefaultsStore` over the
  existing `StringPreferenceStore` abstraction. Each supported CLI owns one
  `guided_launch_<cli>_v1` key in `tether_go_launch_defaults`, containing one
  version/tool/model/agent/native-profile/reasoning record. The shared identifier
  validator excludes tab delimiters. Exact field count, version, tool identity,
  length, supported fields and identifiers are checked on read. Missing records
  are empty; malformed/unsupported records raise recoverable errors and are
  never automatically deleted or overwritten, including on empty Save. Only
  explicit Clear bypasses that read guard. Save validates before accessing
  preferences; all-empty Save clears just the selected key. Each operation is
  one whole-record put/remove, not independent field writes. SharedPreferences
  `apply()` updates memory and flushes asynchronously, not a disk-durability
  acknowledgment. No secret-bearing data, resume IDs or raw arguments are added.
  Copilot and Custom have no managed defaults and do not access these keys.
  Settings uses controlled shared fields and explicit Save/Clear/Cancel; changing
  tool or leaving discards unsaved edits. New Session snapshots defaults on entry
  and tool change, blocks launch on a failed load until explicit bypass/recovery,
  and never writes the defaults store. Clear-for-this-session and restore affect
  only guided choices, not manual arguments or explicit resume intent. Later
  defaults changes cannot alter existing Session flags or reconnect commands.
  `SessionLaunchState.resolveLaunch` is shared by preview and Start; Start resolves
  afresh from current inputs before credential reads, never from a cached
  preview. Editor actions and default-restore callbacks reject a stale composed
  tool so rapid switches cannot apply another CLI's draft/defaults.
  This is phone-local preference parity, not backend sync or named launch profiles.
- **Theme** tokens (`TetherTheme`) are ported 1:1 from the desktop renderer
  theme registry and provided via `LocalTetherTheme`; the same tokens drive the
  Material3 color scheme and the terminal ANSI palette.
- **Lifecycle**: the activity sets `configChanges` so rotation does not recreate
  it (sessions stay alive); the `SessionManager` scope is tied to the root
  composition, so intentionally closing the app tears sessions down.
- **Persistence**: session metadata is stored with the same tab/base64 encoding
  as the host store, with only a `privateKeyId` reference to secure key storage.
  A fifteenth field stores `notificationsMuted`; a sixteenth optional field
  stores `resumeToolSessionId`. Fourteen-field records load unmuted with no
  guided resume ID; fifteen-field records retain mute with no ID. Nonempty
  invalid IDs remain intact so launch validation fails closed, never silently
  changing explicit resume into default/fresh launch. Preference-only mute updates preserve activity timestamps and
  equal-timestamp ordering. The manager submits changes to storage before
  publishing them (SharedPreferences flushes asynchronously),
  cancels an existing alert when muted, and applies the stored setting alongside
  the global, active-terminal, and connection notification gates. Launch env
  values remain existing session metadata and are excluded from discovery.

## Explicit Native Resume Boundary

New Session offers **Default / manual** and **Resume by ID** for Claude, Codex,
Copilot, and OpenCode. Custom cannot enable guided mode. Tool changes clear the
mode/ID and replace guided choices with the selected CLI's saved-default snapshot
to prevent cross-tool reuse, while retained Extra arguments are checked again
when guided mode is selected. The ID is bounded to 256 characters, cannot
contain whitespace/control characters or start with `-`, and is quoted as one
shell argument. It is not verified against the remote CLI's history.

Native argv mirrors desktop `buildCliArgsForTool`: Claude manual arguments then
`--resume ID`; Codex `resume ID` then manual arguments; Copilot `--resume ID`
then manual arguments; OpenCode `--session ID` then manual arguments. The
Copilot helper is explicit-command support, not a claim of desktop remote
history-discovery parity. No `--session-id` substitution, missing-ID retry,
latest/last lookup, transcript parsing, remote history probing, or desktop API
is introduced. Reconnect preserves the explicit ID; the CLI alone resolves it.

Managed mode rejects conflicting native selectors, end-of-options markers,
ambiguous short groups, incomplete known value options, and nonliteral shell
syntax. Known model/agent and Codex profile/config values are not treated as selectors. Literal quotes
and escapes are accepted and re-quoted safely. Default / manual is deliberately
not tokenized or restricted by these guided-mode checks when the guided launch
settings are empty. App-saved named launch profiles, secure launch-value storage,
history capture/pickers, and shared desktop sessions remain separate work.

## Terminal Renderer Decision

The first renderer spike uses the preferred native path: ConnectBot `termlib`,
an Android Compose terminal component backed by `libvterm`.

Why this path is viable:

- `org.connectbot:termlib` is published as an AAR on Maven Central and is aligned
  with this scaffold's Kotlin and Compose stack (chosen at Kotlin 2.3.21 and
  Compose BOM 2026.05.00; now Kotlin 2.4.21 and BOM 2026.12.00).
- The library exposes a Compose `Terminal` surface plus a service-compatible
  `TerminalEmulator` API with raw byte writes, keyboard byte callbacks, resize
  callbacks, color palette control, scrollback, selection, zoom, and soft
  keyboard handling.
- The renderer path keeps Tether Go's data flow byte-preserving: SSH PTY output
  bytes are written to the terminal emulator, and keyboard/quick-bar bytes are
  captured from the terminal input callback and written to SSH stdin without
  parsing terminal output.

The xterm.js WebView fallback is not used in this spike because the native
renderer is available, builds in the app, supports mobile terminal gestures, and
avoids adding a JavaScript/WebView bridge before it is needed.

Renderer validation from PR #4:

- The app streams ANSI-colored fake PTY output at scrollback-building volume.
- Portrait and landscape emulator screenshots verify readable text, theme fit,
  automatic resize, and stable quick-bar/input-strip layout.
- Forced-size controls exercise fixed 80x24 and 132x40 terminal sizing.
- Hardware-style keyboard input and quick-bar input both reach the stdin test
  buffer.

Current SSH PTY validation path:

- Direct SSH connection uses password auth or imported private-key auth with
  persisted host-key TOFU.
- Unknown host keys show a fingerprint confirmation prompt before
  authentication.
- Accepted host keys are pinned in local known-hosts storage keyed by host and
  port.
- Reconnecting to the same key continues without another prompt; a different key
  for the same host and port is rejected before password authentication.
- The app requests an `xterm-256color` PTY, opens a shell, and routes terminal
  input/output through the same native terminal path.
- Run real TUIs such as `bash`, `vim`, `top`, Claude, Codex, and OpenCode.
- Test Android lifecycle behavior with a live SSH channel.
- Validate private-key import and auth against representative unencrypted and
  passphrase-protected keys before using production private keys.

## Leading SSH Spike

The preferred first spike is Kotlin + Jetpack Compose with native SSH and
terminal libraries.

- ConnectBot `cbssh` is viable and selected for SSH. The current published
  artifact is `org.connectbot.sshlib:sshlib:0.6.12`, while the older
  `org.connectbot:sshlib` artifact is not used for this spike.
- ConnectBot `termlib` remains selected for terminal rendering.
- The app keeps the terminal data path byte-preserving: SSH stdout/stderr chunks
  are written directly to `termlib`, and terminal keyboard/quick-bar bytes are
  written directly to the SSH session.

Fallback:

- SSHJ or mwiede/jsch for SSH.
- xterm.js inside Android WebView, with a native byte bridge.

The spike must run real TUIs (`bash`, `vim`, `top`, Claude, Codex) before the stack is accepted.

## Lifecycle Semantics

For v0.1, sessions are phone-owned.

- While the app is open, keep SSH sessions connected.
- If the user intentionally closes the app, close SSH channels and let remote PTYs die where Android allows.
- Background, swipe-away, and OS-kill behavior must be tested and documented with the chosen stack.

Durable shared sessions are a later backend/agent problem, not a v0.1 requirement.

## Security Baseline

- SSH host key TOFU is implemented for the current SSH spike.
- First connection to an unknown host/port requires explicit fingerprint
  confirmation.
- Accepted host keys are stored as pinned known-host entries containing key type,
  encoded public key, SHA-256 fingerprint, and acceptance time. Host records and
  host keys are not secrets; passwords remain in transient UI state and are not
  persisted.
- Imported private keys are stored in `tether_go_ssh_private_keys` preferences
  only after AES-GCM encryption with a symmetric key generated and held by
  Android Keystore under the app alias. The Keystore key requires recent device
  credential or strong biometric authentication before use. Optional
  private-key passphrases use the same encrypted store.
- Authentication lapses five minutes after the last device unlock. Every screen
  that reads or writes a stored credential goes through `CredentialUnlock`
  first: it asks the Keystore (with a throwaway key of the same policy, never a
  stored credential) whether keys are usable, and only if they are not shows
  the system prompt (strong biometric or screen lock). The original action
  then continues. A device with no screen lock is told to set one instead of
  seeing a storage error. Nothing can prompt while the app is in the
  background, so background reconnects must not depend on stored credentials.
- Host records stay in the non-secret host store and include only host, port,
  username, timestamps, and an optional private-key id. They do not contain
  private key bytes or passphrases.
- Android backup and device-transfer extraction are disabled for shared
  preferences in `data_extraction_rules.xml`, and `allowBackup` is disabled in
  the manifest so encrypted blobs are not restored without their Keystore key.
- Fail closed on host key changes.
- Private key material encrypted at rest.
- No plaintext tokens, passphrases, private keys, or Vault material in logs or config.
- No public relay service.

## Deferred Architecture

The following need separate design before implementation:

- Coder transport.
- Vault integration.
- Usage/quota tracking.
- Tether Desktop API.
- Tether Agent.
- Local Android transport.
- Remote Control handoff.
