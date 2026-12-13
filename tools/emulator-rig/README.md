# Emulator rig

Tools for exercising Tether Go end to end without a real host or a physical
phone: a throwaway SSH host in Docker, stand-in agent CLIs, and a small driver
for a foldable emulator. Everything here is for local development; none of it
ships in the app.

## What is in here

| Path | Purpose |
| --- | --- |
| `ssh-test-host/` | Docker image: `sshd`, a `dev` user, seeded Claude and Codex transcripts, and stand-in `claude` / `codex` / `copilot` / `opencode` commands. |
| `ssh-test-host/fake-agent` | The stand-in agent. It never calls a model. `work`, `ask` (emits an OSC 9 "needs input"), `bell`, `wide`, `size`, `quit`. |
| `ui.py` | Drives the emulator by visible text: `texts`, `tap`, `tapxy`, `type`, `key`, `shot`, `wait`. |
| `rig.sh` | Shell helpers: start the host, fold and unfold, set tabletop or book, read remote PTY sizes, unlock prompts. |

## Test host

```sh
. tools/emulator-rig/rig.sh
host_up            # builds the image, runs it on 127.0.0.1:2222
host_fingerprint   # the key to expect in the app's first-connect prompt
```

In the app, add a host with address `10.0.2.2`, port `2222`, user `dev`,
password `tether-dev`. `10.0.2.2` is the emulator's name for the machine it
runs on.

The login is a fixed test fixture, not a secret. Keep the container published
to loopback only, as `host_up` does, and do not run it on a shared network.
To test key authentication, generate a throwaway key outside the repository,
append its public half to `/home/dev/.ssh/authorized_keys` in the container,
and import the private half in the app. Do not commit keys.

## Foldable emulator

Create a `pixel_9_pro_fold` AVD (inner display about 852x883 dp, which is
close to the Razr Fold) and set a screen-lock PIN on it: the app's stored
credentials need a secure lock screen. The helpers assume PIN `1234`; set
`TETHER_RIG_PIN` if yours differs.

```sh
./gradlew assembleDebug
. tools/emulator-rig/rig.sh
app_install && app_start   # com.tether.go.dev; TETHER_RIG_PACKAGE=com.tether.go for a release build
ui texts                 # what is on screen, with tap coordinates
ui tap "New session"
fold                     # cover screen (folding locks the emulator; this unlocks it)
unfold
tabletop                 # half open, fold horizontal
book                     # half open, fold vertical
flat
sizes                    # remote rows and columns of every open PTY
ui shot my-screen        # build/emulator-shots/my-screen.png
```

Things that cost time once already:

- Do not send a bare back key to close the keyboard. With no keyboard open it
  leaves the app. Use `hide_ime`.
- `ui tap "Y"` falls back to a substring match and will happily tap something
  else. Use `ui texts` and `ui tapxy` for short labels.
- The system credential prompt is a secure window: screenshots of it are
  black. `focus` shows `BiometricPrompt` while it is up.
- Reinstalling the app kills the process, so sessions disconnect.
- A stale `uiautomator` dump can survive an emulator restart; if `ui texts`
  shows a screen that is not there, run it again.
