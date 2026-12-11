# SSH PTY Spike and v0.1 RC Manual Test Notes

This spike connects directly to a user-provided SSH host, authenticates with a
password or imported SSH private key, requests an `xterm-256color` PTY, opens a
shell, streams SSH channel bytes into ConnectBot `termlib`, and sends terminal
input bytes back to the SSH session unchanged.

The v0.1 release-candidate pass extends the SSH/PTY checks with Android
notification permission behavior, session notification routing, foreground
service lifecycle, push-to-talk voice input, and expanded foldable/tablet
layout. These checks are manual because they need a real Android notification
manager, microphone permission flow, recognizer availability, and at least one
reachable SSH host.

## Stack Decision

- Renderer: ConnectBot `termlib`, the native Compose/libvterm renderer selected
  in PR #4.
- SSH: ConnectBot `cbssh`, published as `org.connectbot.sshlib:sshlib:0.6.12`.
- `cbssh` is viable for this spike because it supports password and public-key
  auth, host-key verification callbacks, session channels, `requestPty`,
  `requestShell`, raw stdout/stderr channels, stdin writes, and window-change
  resize requests.
- The older `org.connectbot:sshlib` artifact is not used; that artifact points
  at the previous ConnectBot SSH library lineage, while the current `cbssh`
  repository publishes under `org.connectbot.sshlib`.

## Security Boundary

- Passwords are held only in the running Compose state for this spike.
- Imported private keys and optional passphrases are persisted only through the
  Android Keystore-backed encrypted private-key store. The Keystore key requires
  recent device credential or strong biometric authentication before use.
- Minimal host records are persisted with host, port, username, timestamps, and
  an optional private-key id reference. Host records do not contain private key
  bytes, passphrases, passwords, or tokens.
- Private-key metadata and material are separate from host records. Deleting a
  host does not delete imported key material; deleting a key removes its
  encrypted material and metadata.
- The first presented host key for a host/port is shown in a fingerprint
  confirmation prompt before authentication. Accepting pins the key in local
  known-hosts storage; rejecting fails the connection closed.
- A later different key for the same host/port is rejected before password
  authentication. Delete the saved host before intentionally trusting a changed
  server key.
- Do not paste private keys into logs, issue comments, screenshots, or bug
  reports. The app should not log private keys, passphrases, passwords, or
  tokens.

## Setup

1. Build and install the debug APK.
2. Launch Tether Go.
3. Enter host, port, username, and password, then tap `Save host` if you want to
   keep the host record before connecting. For private-key auth, use the
   private-key flow below before connecting.
4. Tap `Connect`.
5. On first connect to a host/port, compare the displayed SHA-256 host-key
   fingerprint with a trusted source. For an OpenSSH server, one check is:

   ```bash
   ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub -E sha256
   ```

6. Tap `Accept` only for the intended server. Confirm the status line reports an
   `xterm-256color` shell and shows the host-key SHA-256 fingerprint.

## v0.1 Release-Candidate Setup

Use a physical device or emulator that can reach the SSH host. Cover at least
one Android 13+ device or emulator for notification runtime permission behavior.
The current dry-run artifact is
`tether-go-v0.1.0-82d13a0-dry-run-debug.apk`, SHA-256
`7839B12C46C8E08FF4BDF64695B985E24867F6DBFFEFF9D729A5F81725087DB4`.
It is debug-signed, sideload-only, and not a tagged release.

1. Run the release-candidate checks from the dry-run branch:

   ```powershell
   .\gradlew.bat test
   .\gradlew.bat lint
   .\gradlew.bat assembleDebug
   ```

2. Install the renamed debug artifact:

   ```powershell
   adb install -r .\tether-go-v0.1.0-82d13a0-dry-run-debug.apk
   ```

3. Start with app notifications allowed, then repeat the notification-permission
   subsection with app notifications denied from Android settings.
4. Use one password-auth SSH account and one private-key-auth SSH account, or
   clear the private-key subsection as not covered for that device pass.

Record device model, Android version, screen mode (phone, tablet, folded,
unfolded), auth type, SSH server, artifact filename, SHA-256, and APK commit for
each pass. If a later dry-run artifact replaces this APK, update the filename
and hash here before testing.

## Host-Key TOFU

Unknown host:

1. Clear app data or delete the saved host from Tether Go.
2. Connect to the host.
3. Confirm the prompt shows host, port, key type, and SHA-256 fingerprint.
4. Tap `Reject`.

Expected:

- The connection fails before password authentication.
- The host key is not pinned.

Accepted host:

1. Connect to the same unknown host again.
2. Tap `Accept`.
3. Disconnect and reconnect to the same host/port.

Expected:

- The first accepted connection pins the host key.
- The reconnect does not show another host-key prompt.
- The shell opens after password authentication.

Changed key:

1. Point the same host/port at an SSH server with a different host key, or rotate
   the test server's host key.
2. Connect again from Tether Go.

Expected:

- Tether Go rejects the connection before password authentication.
- The status line reports a host-key mismatch with the expected and presented
  SHA-256 fingerprints.
- Deleting the saved host removes the pin when no other saved host record uses
  that host/port.

## Private-Key Import and Auth

Import:

1. Tap `Private key`, then `Import key`.
2. Enter a label and paste an existing PEM private key, such as an OpenSSH key
   beginning with `-----BEGIN OPENSSH PRIVATE KEY-----`.
3. Enter the key passphrase when the key is encrypted and you want Tether Go to
   reuse it for auth.
4. Tap `Import`.

Expected:

- A new key chip appears with the label and is selected for private-key auth.
- Invalid PEM input is rejected before it is stored.
- Private key bytes and passphrase text do not appear in app logs.
- If the device has not been recently unlocked with a credential or strong
  biometric, encrypted key reads may fail until it is unlocked again.

Host selection:

1. Select an imported key.
2. Enter host, port, and username.
3. Tap `Save host`.
4. Select another host, then reselect the saved host.

Expected:

- The saved host restores private-key auth when the referenced key still exists.
- The host record stores only the key id reference, not key material.
- If the key was deleted, the host falls back to password auth and reports that
  the saved private key is unavailable.

Private-key connection:

1. Select an imported key for a test SSH account that accepts that key.
2. Tap `Connect`.
3. Accept the host-key fingerprint only after comparing it with a trusted
   source if this is the first connection to that host/port.

Expected:

- Host-key TOFU behavior is unchanged: unknown keys prompt, rejected keys fail,
  and changed keys fail closed before authentication.
- Authentication uses the selected private key and optional passphrase.
- The shell opens in an `xterm-256color` PTY and terminal input/output remains
  byte-preserving.

Delete key:

1. Disconnect.
2. Select an imported key and tap `Delete key`.
3. Try to connect with private-key auth without selecting another key.

Expected:

- The key is removed from the key list.
- Connecting with private-key auth is disabled until another key is selected or
  imported.

## Notifications and Service Lifecycle

Android 13+ runtime permission:

1. On Android 13 or later, clear app data and set Android app notifications to
   denied before launching Tether Go.
2. Open `Settings`.
3. Confirm the Notifications section shows that Android notification permission
   is off and that session pings cannot appear.
4. Turn on `Session notifications` or tap `Allow`.
5. Deny the permission request.
6. Return to `Settings`.
7. Tap `Allow` again, then grant the permission.

Expected:

- The app-level session notification toggle remains visible and independent of
  the Android permission state.
- The Android permission status is not silently hidden when pings are blocked.
- Granting permission changes the status to allowed without restarting the app.
- On Android 12 or earlier, the row reports that runtime permission is not
  required unless app notifications are disabled in Android settings.

Waiting and bell pings:

1. Connect to a real SSH host and open a shell.
2. Open a CLI or shell state that waits for input while the app is backgrounded.
3. Trigger a terminal bell, for example:

   ```bash
   printf '\a'
   ```

4. Background the app and wait for the session ping.
5. Tap the notification.

Expected:

- With Tether Go Settings notifications on and Android notifications allowed,
  waiting/bell session pings appear.
- With either the app toggle off or Android notifications denied, pings do not
  appear and the app does not crash.
- Tapping a session notification opens Tether Go directly to the matching
  terminal in compact layout, or selects that terminal in the expanded detail
  pane.
- Viewing a session suppresses its own waiting/bell pings while it is active.

Foreground service and swipe-away teardown:

1. Connect at least one SSH session.
2. Background the app.
3. Confirm Android shows the persistent `Tether Go` foreground-service
   notification with the active session count.
4. Reopen the app from the launcher and confirm the same session still has its
   terminal scrollback.
5. Disconnect all sessions.
6. Start another session, background the app, then swipe Tether Go away from the
   recents screen.
7. Relaunch Tether Go.

Expected:

- Live sessions survive configuration changes and backgrounding.
- The persistent notification appears only while the service is holding live
  SSH sessions.
- Disconnecting the last live session removes the foreground-service
  notification.
- Swiping the task away intentionally disconnects phone-owned sessions and does
  not leave a stale foreground-service notification behind.

## Push-to-Talk Voice Input

Permission and transcript insertion:

1. Clear microphone permission for Tether Go in Android settings.
2. Connect to a shell and tap the terminal so it can receive input.
3. Press and hold the microphone quick-bar control.
4. Grant `RECORD_AUDIO`.
5. Press and hold again, say a short phrase, and release.

Expected:

- The first press requests microphone permission.
- The held state is visually distinct while recording.
- Only the final speech-recognition transcript is typed into the PTY stdin.
- Terminal focus remains usable after the transcript is inserted; Enter,
  arrows, Esc, Ctrl-C, and normal keyboard input still route to the remote PTY.

Denied permission:

1. Clear microphone permission again.
2. Press and hold the microphone quick-bar control.
3. Deny the permission request.
4. Press normal quick-bar keys and type in the terminal.

Expected:

- Voice input does not start after denial.
- Other terminal input remains unaffected.

Unavailable recognizer:

1. Use an image/device with no speech-recognition service, or disable the
   recognizer provider for the test profile.
2. Press and hold the microphone quick-bar control.

Expected:

- Tether Go shows a short unavailable message.
- The terminal remains focused and usable.

## Foldable and Tablet Layout

1. Open the app on a phone-width display and connect a session.
2. Rotate between portrait and landscape.
3. On a foldable/tablet, use a width at or above the expanded breakpoint.
4. Select sessions, open Settings, open Hosts, and return to the terminal.
5. Trigger a session notification and tap it while in the expanded layout.

Expected:

- Phone-width layouts remain single-column.
- Expanded layouts show the session list and detail pane without recreating the
  activity or losing the selected session.
- Terminal scrollback survives rotation and fold/unfold configuration changes.
- Notification taps select the correct terminal in the detail pane.
- Text and controls do not overlap in Settings, Hosts, New Session, terminal
  quick bar, reconnect bar, or session cards.

## Bash

Run:

```bash
echo "$TERM"
printf '\e[31mred\e[0m \e[32mgreen\e[0m\n'
stty size
```

Expected:

- `$TERM` is `xterm-256color`.
- ANSI color renders in the terminal.
- `stty size` matches the displayed terminal rows and columns.
- Typed text, Enter, Tab, arrows, Ctrl-C, and Ctrl-D route to the remote shell.

## Resize

1. Rotate the device or use the quick bar `80x24`, `132x40`, and `Auto` controls.
2. Run `stty size` after each resize.

Expected:

- The remote PTY receives the new rows and columns through SSH window-change.
- Full-screen TUIs redraw rather than being clipped to the old dimensions.

## Vim

Run:

```bash
vim /tmp/tether-go-vim-test.txt
```

Expected:

- Vim opens full screen without corrupted borders.
- Insert mode receives typed text exactly.
- Esc exits insert mode.
- Arrow keys move the cursor.
- `:wq` exits cleanly and returns to the shell.

## Top

Run:

```bash
top
```

Expected:

- The screen updates in place without app-side parsing or repaint artifacts.
- Ctrl-C or `q` returns to the shell.
- Resizing while `top` is running causes a TUI redraw.

## Claude

Run:

```bash
claude
```

Expected:

- The CLI owns the full terminal surface.
- Prompts, spinners, alternate-screen behavior, and streaming output render as
  raw PTY output.
- Keyboard and quick-bar Enter/Esc/Ctrl-C reach the CLI unchanged.

## Codex

Run:

```bash
codex
```

Expected:

- The CLI starts and draws its native terminal UI.
- Text input, command submission, arrows, and Ctrl-C behave as they do in a
  normal SSH terminal.
- Resume commands remain CLI-native and manual.
