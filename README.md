# Tether Go

Android client for managing SSH-backed agent CLI sessions from a phone.

Tether Go is the "on the go" surface in the Tether product family:

- **Tether** - desktop session multiplexer for local, SSH, and Coder environments.
- **Tether Go** - Android remote-session client focused on direct SSH.
- **VoidCode VR** - spatial session manager for Valve Index / SteamVR.

## Status

Tether Go now carries the Tether product identity. The session list is the home
screen — phone-owned sessions grouped by host, with CLI-tool chips and status
dots. A New Session flow picks a saved SSH host (sessions only run on saved
hosts, as they only run in saved environments in desktop Tether), then a CLI
tool (Claude, Codex, Copilot, OpenCode, or Custom), working directory, launch
flags, environment variables, and a label, then connects directly, confirms and pins the first
presented host key, requests an `xterm-256color` PTY, and types the launch
command into a full-screen terminal with a mobile quick bar. All 11 built-in desktop themes, the Tether logo, and live theme switching
are in place, including Nord, Gruvbox Dark, Gruvbox Light, and Harbor. Saved
theme preferences and the Mocha default are unchanged. Under the hood it builds a ConnectBot `termlib` terminal per session and
keeps raw SSH bytes flowing both ways unchanged.

Passwords remain temporary in-memory connection input and are not persisted.
Imported private keys and optional passphrases are stored separately from host
records and are not written to plaintext preferences or logs. The Android
Keystore key used for encrypted storage requires recent device credential or
strong biometric authentication before use; when a stored credential is needed
and that authentication has lapsed, the app shows the system fingerprint or
screen-lock prompt and then continues. Phone-owned notifications and
push-to-talk voice input are implemented and still need release-candidate device
validation.

Settings distinguishes the in-app session-alert preference from Android
notification permission and the Session activity channel. Enable Android
notifications explicitly from Settings; after denial or dismissal, use the
notification settings action. Returning from Android settings refreshes the
reported access. No permission prompt opens automatically. The session-alert
switch does not disable the foreground running-session service notification.

Security limitation: session launch environment values and extra arguments are
currently saved in app-private preferences with encoding, not encryption. Do
not put API keys, tokens, or other secrets in those fields. This is separate
from the encrypted SSH private-key store; backup and device-transfer exclusions
do not make the launch fields encrypted. Secure launch-value storage and
migration remain follow-up work before richer saved profiles.

The initial product direction is intentionally small:

- Direct SSH to a reachable VM or remote host.
- Open a real PTY and run Claude, Codex, Copilot, OpenCode, or a custom CLI.
- Preserve the dumb-pipe terminal model: raw PTY bytes into a terminal emulator, input back to stdin unchanged.
- Phone-owned sessions only for v0.1.
- CLI-native resume by an explicit ID, or manual CLI flags, when continuing an older conversation.
- No Coder, Vault, desktop API, agent, public relay, or local Android PTY in v0.1.

## Core Principle

**Dumb pipe, smart shell.** Do not parse, intercept, filter, or re-render CLI output. The terminal stream should remain a real PTY stream. Status detection, notifications, and usage tracking must be passive side channels.

## v0.1 Scope

- SSH host management with host key verification.
- Private-key import and Android secure storage.
- Full-screen terminal view with phone-shaped input controls.
- CLI tool selection for Claude, Codex, Copilot, OpenCode, and custom commands.
- Working directory, env vars, launch flags, and session labels.
- Phone-owned notifications for sessions currently observed by the app.
- Push-to-talk voice input that types final transcripts into the PTY.
- Tether visual identity and theme continuity where practical.

## Guided Launch Settings

**New session** offers Model for Claude; Model and Agent for OpenCode; and
Model, Native profile, and Reasoning effort for Codex. Copilot and Custom keep
manual arguments only. Enter identifiers supported by the CLI installed on your
remote host: there is no model catalog, account access, or availability lookup.
A Codex native profile references existing remote CLI configuration (for example
`work`), not an app-saved Tether Go launch profile. Reasoning is free-form, with
examples such as `low`, `medium`, `high`, and `xhigh`; the remote CLI decides what
it supports.

Empty fields leave manual selectors and native defaults untouched. Surrounding
whitespace is trimmed. Populated fields accept at most 128 ASCII letters/digits
or `. _ : @ / + ~ -` (also `[` and `]` for Claude/OpenCode), with no leading `-`,
embedded whitespace, quotes, or shell operators. A manual selector overlapping
a populated field blocks Start: remove that manual selector or clear the guided
field. No manual token is silently removed or replaced. Incomplete known
options, ambiguous short groups, and `--` also block guided launch.

### Saved defaults versus this session

In **Settings → CLI launch defaults**, choose Claude, OpenCode, or Codex and
explicitly **Save** the guided choices you want for future sessions. All defaults
start blank; existing behavior is unchanged until you save. **Clear defaults**
resets only that CLI, as does saving all-empty fields. Invalid input cannot be
saved. **Cancel edits**, Back, or changing the selected CLI does not save an
unfinished draft. Save before switching tools or leaving Settings.

**New session** loads a snapshot for the initially selected CLI and reloads that
CLI's saved defaults whenever you switch tools. Per-session edits never rewrite
Settings. Tool changes still reset resume mode/ID and common-flag selections,
while retaining Extra arguments for revalidation. An overlapping manual selector
shows an error; defaults never replace or remove Extra arguments.

**Use no defaults for this session** clears the guided fields without changing
the saved defaults. **Restore saved defaults** reloads them. Both actions preserve
Extra arguments and any explicit resume ID. For advanced shell syntax, choose
**Default / manual** and clear every guided launch field. If a saved record is
unreadable or unsupported, launch is blocked until you explicitly use no defaults
for this session or successfully restore them. Settings preserves that record
and blocks Save until you explicitly clear it; a failed save/clear is reported.

Only the resolved, shell-quoted flags are saved in existing session metadata, so
restart/reconnect uses the same command even after you change or clear global
defaults. No session schema field is added and existing/running sessions do not
change. Defaults are phone-local app-private preferences, not desktop/backend
sync, a named Tether launch profile, or encrypted secret storage. Only the
validated model/agent/native-profile/reasoning identifiers are saved here: no
resume IDs, raw arguments, environment values, passwords, or private keys.
Never enter secrets. Android applies preference changes in memory and writes
them to disk asynchronously; Save is not a synchronous disk-durability guarantee.

## Resuming by Native ID

In **New session**, keep **Default / manual** with empty guided settings for the existing launch behavior,
including any resume flags you enter yourself. It does not promise a new
conversation. Choose **Resume by ID** for Claude, Codex, Copilot, or OpenCode and
enter the full native session ID from that CLI on the selected remote host.
Custom commands support Default / manual only. Switching CLI clears the guided
mode and ID; retained Extra arguments are validated when guided mode is enabled.

This is a CLI-native command helper, not remote history discovery, a transcript
picker, or desktop synchronization. Tether Go does not verify ID existence or
uniqueness (Copilot itself may also accept names/prefixes). The native CLI decides
whether the supplied ID can resume; Tether Go never retries a missing ID as a
fresh or latest conversation. Reconnect uses the same saved explicit ID.

Guided resume preserves desktop argument order: Claude appends `--resume ID` to
manual arguments; Codex prepends `resume ID`; Copilot prepends `--resume ID`;
OpenCode prepends `--session ID`. It never substitutes Claude or Copilot
`--session-id`, which can create a session rather than resume it.

IDs must be 1–256 characters, without whitespace/control characters or a leading
`-`. Guided arguments accept literal POSIX quotes and escapes, but reject shell
expansions, operators, and unquoted globs. Conflicting resume/continue/fork or
worktree selectors and ambiguous option groups show an inline error and disable
Start; remove the conflict or switch to Default / manual and clear guided launch
settings. Nothing is silently
removed. Invalid saved launch configurations show an error before reconnecting.
Rows marked **Resume by ID configured** describe configuration, not live history.

Environment assignments use `env` so quoted values reach the remote CLI as
values, not shell commands. The existing warning about unencrypted launch fields
still applies; do not put secrets in environment, argument, or session-ID fields.

## Finding Sessions and Controlling Alerts

Use **Search sessions** to find a label, SSH endpoint (`username@host:port`),
working directory, or CLI tool, including a custom binary. Search uses Tether's
case-insensitive fuzzy matching: for example, `apsv` can find `api-server`.
Label matches rank ahead of equivalent directory, endpoint, and CLI matches.
Search results are shown in ranked order; clearing the search restores host
groups. Terminal output, environment values, flags, and credentials are never
searched.

**All** includes saved and live sessions. **Waiting** narrows the list to
sessions whose passive status detector reports waiting, and combines with the
search. Filtering never disconnects a session or changes the terminal selected
in the tablet/foldable detail pane. Search and filter choices survive navigation
and fold/unfold changes while the app UI remains open.

Tap a host name to fold its sessions away; the header then shows how many
sessions it holds and how many are live, and the choice survives restarts.
Sessions that are waiting for you still appear under **Needs you**. The host's
**⋮** menu has **Disconnect all** and **Remove ended…**, which lists what it
will remove and asks first. Removing a session never touches the host.

Each session's **⋮** menu also has:

- **Details**: status, endpoint, host-key fingerprint, working directory, the
  launch command, flags, conversation id, terminal size and time connected.
  Environment variables are listed by name; values are never shown. The same
  sheet is **Session details** in the terminal's **⋮** menu.
- **Duplicate**: a copy with the same host, credential, CLI, directory, flags
  and environment, connected right away when a saved credential allows it. The
  copy starts its own conversation.

**Restart** in the terminal's **⋮** menu reconnects in one step; a Claude
session resumes its conversation.

A connected session whose working directory is a git repository shows its
branch and change count (for example `feat/pagination · 2 changed · ↑1`) on
its card and in the terminal header. The app reads this with a read-only
`git status` over a separate SSH channel when the session connects and each
time the agent stops. It disappears when the session disconnects, because it
can no longer be checked.

![A session card and terminal header showing the branch and change count](docs/screenshots/sessions/git-status.png)

| Session details | A duplicate with its own conversation |
| --- | --- |
| ![The session details sheet](docs/screenshots/sessions/details.png) | ![A duplicated session connected beside the original](docs/screenshots/sessions/duplicate.png) |

Each session's **⋮** menu has **Mute notifications** / **Unmute notifications**.
Muted rows show **Notifications muted**. This preference survives app restarts;
previously saved sessions start unmuted. Muting dismisses an existing alert for
that session and suppresses future waiting/bell alerts without disconnecting it
or hiding its status. Unmuting permits future alerts; it does not replay past
ones. The global notification setting and active-terminal suppression still
apply. These controls only affect phone-owned alerts, not desktop sessions or
Android's notification permission.

## Using a Foldable

Tether Go lays itself out for the phone's posture. Screenshots are from the
Pixel 9 Pro Fold emulator against a test host.

| Posture | What you get |
| --- | --- |
| Folded (cover screen) | One column. The list opens with **Needs you**: waiting sessions first, longest wait first. |
| Unfolded, flat | Session sidebar plus one terminal, or two in a split. |
| Half open like a laptop (tabletop) | Terminal above the fold, control deck below it. |
| Half open like a book | Session list on the left page, terminal on the right. |

In any terminal:

- Tap the **title** to switch sessions without going back to the list.
- An **N waiting** pill appears when other sessions need you; tap it to jump
  to the one that has waited longest.

Unfolded:

- **⋮ > Split view…** opens a second session below the first. From either
  pane's **⋮** you can put them **Side by side**, **Close this pane**, or
  **Show only this session**. Tap a pane to give it the keyboard; the quick
  bar types into the pane with the accent line. Each pane has its own remote
  terminal size.
- **«** in the list header collapses the sidebar to a rail of session badges;
  **»** brings it back. The choice is remembered.

With a hardware keyboard, typing goes to the terminal as soon as a session
opens. These shortcuts use Ctrl+Shift so plain Ctrl keys still reach the
remote program:

| Shortcut | Action |
| --- | --- |
| Ctrl+Shift+P | Switch session |
| Ctrl+Shift+N | Next waiting session |
| Ctrl+Shift+S | Open or close the split |
| Ctrl+Shift+O | Other pane |
| Ctrl+Shift+B | Collapse or expand the sidebar |

A session that announced it needs you (Claude Code does this for permission
prompts and at the end of a turn) stays **Waiting for you** until you type
into it. A session that merely went quiet fades to **Idle** after 30 seconds.

| Unfolded split | Side by side with the rail |
| --- | --- |
| ![Two sessions stacked beside the session list](docs/screenshots/fold/unfolded-split.png) | ![Two sessions side by side with the sidebar collapsed](docs/screenshots/fold/unfolded-side-by-side-rail.png) |

| Tabletop | Book |
| --- | --- |
| ![Terminal above the fold and a key deck below](docs/screenshots/fold/tabletop.png) | ![Session list on the left page and terminal on the right](docs/screenshots/fold/book.png) |

| Cover: needs you | Cover: waiting pill |
| --- | --- |
| ![Waiting sessions listed first on the cover screen](docs/screenshots/fold/cover-needs-you.png) | ![A terminal on the cover screen with a 1 waiting pill](docs/screenshots/fold/cover-waiting-pill.png) |

## Answering Quickly

The quick bar above the keyboard (the deck below the fold in tabletop) is for
answering an agent without hunting through the on-screen keyboard.

- **The bar** is one row that always fits the screen: keyboard, voice, Esc,
  Tab, Ctrl, ↑, ↓ and a wide Enter.
- **More keys.** The chevron at the end opens a panel above the bar, in three
  rows: 1, 2, 3, Y, N and a new-line key that adds a line without sending;
  ^C, ^D, /, Paste, Alt and Shift; ←, →, Home, End, PgUp and PgDn. It stays
  open until you close it.
- **Ctrl, Alt and Shift are sticky.** Tap once to apply to the next key (from
  the bar or the keyboard; the key is outlined); tap again to lock (filled,
  with a dot); tap a third time to release.
- **Links** a program marks as hyperlinks open in the browser when tapped.
  Only web links are opened.
- **Clipboard.** A remote program can copy text to the phone's clipboard (a
  yank in vim or tmux, an agent's copy action). It cannot read the clipboard.
  Turn this off in **Settings > Terminal**.
- **Reply from the notification.** When a session needs you, the notification
  has a **Reply** action: type a line, send it, and it is typed into that
  session followed by Enter. Android asks you to unlock the phone first.
  There is no one-tap approve: the app does not read what the agent printed,
  so it cannot show you what you would be approving.

| Quick bar | Reply from the notification |
| --- | --- |
| ![A terminal with the quick bar and its more-keys panel open](docs/screenshots/intervene/quick-bar.png) | ![A session notification with a reply being typed](docs/screenshots/intervene/notification-reply.png) |

## Documentation

| File | Contents |
|---|---|
| [ROADMAP.md](ROADMAP.md) | v0.1 scope, later phases, and deferred ideas |
| [CHANGELOG.md](CHANGELOG.md) | Release notes, dry-run artifact details, and tester known issues |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Initial architecture direction and open decisions |
| [docs/SSH_PTY_SPIKE_TESTING.md](docs/SSH_PTY_SPIKE_TESTING.md) | Manual validation notes for SSH, notifications, voice, lifecycle, and layouts |
| [RELEASE.md](RELEASE.md) | How to cut a release, what the release workflow checks, and the required repository checks |
| [docs/RELEASE_CHECKLIST.md](docs/RELEASE_CHECKLIST.md) | Dry-run sideload candidate status and future release mechanics |
| [docs/SONAR.md](docs/SONAR.md) | Android coverage, CI gates, and SonarQube Cloud setup |
| [AGENTS.md](AGENTS.md) | Repository rules for coding agents and contributors |

## Development

The initial scaffold uses Kotlin + Jetpack Compose with:

- Android Gradle Plugin 9.5.3 and Gradle 9.9.3.
- AGP 9 built-in Kotlin support plus the Compose compiler plugin.
- Jetpack Compose BOM 2026.12.00.
- Compile SDK 37.1, target SDK 36, min SDK 26.
- Application ID and namespace `com.tether.go`.

Use the Gradle wrapper for local development:

```bash
./gradlew test :app:createDebugUnitTestCoverageReport
./gradlew lint
./gradlew assembleDebug
```

The GitHub Actions workflow runs these checks on pull requests, pushes to
`main`, and manual dispatch. A separate Gradle SonarQube Cloud job imports the
coverage report and waits for the quality gate. The stable **Gradle checks**
context requires both build and applicable Sonar success; fork/Dependabot PRs
intentionally skip only the authenticated scan. See [docs/SONAR.md](docs/SONAR.md)
for reports, coverage scope, and token/bootstrap troubleshooting.
Release signing is not configured yet, so release APK commands are still out of
scope. Tagged pre-releases are debug-signed APKs built by CI; see
[RELEASE.md](RELEASE.md).

## License

MIT - see [LICENSE](LICENSE).
