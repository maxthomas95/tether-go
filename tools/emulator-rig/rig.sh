#!/usr/bin/env bash
# Helpers for driving Tether Go on a foldable emulator against the local test
# SSH host. Source it from Git Bash or any POSIX shell:  . tools/emulator-rig/rig.sh
#
# The emulator's screen-lock PIN is read from TETHER_RIG_PIN (default 1234, the
# PIN this rig's docs tell you to set on the throwaway AVD).

RIG_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RIG_PIN="${TETHER_RIG_PIN:-1234}"
RIG_HOST_CONTAINER="${TETHER_RIG_CONTAINER:-tether-test-host}"
RIG_HOST_IMAGE="${TETHER_RIG_IMAGE:-tether-go-test-host}"

if [ -n "${ANDROID_HOME:-}" ]; then ADB="$ANDROID_HOME/platform-tools/adb"
elif [ -n "${LOCALAPPDATA:-}" ]; then ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
else ADB="adb"; fi

# Build and start the test SSH host on 127.0.0.1:2222 (the emulator reaches it
# as 10.0.2.2:2222). Login: dev / tether-dev.
host_up() {
  docker build -q -t "$RIG_HOST_IMAGE" "$RIG_DIR/ssh-test-host" >/dev/null &&
    docker rm -f "$RIG_HOST_CONTAINER" >/dev/null 2>&1
  docker run -d --name "$RIG_HOST_CONTAINER" -p 127.0.0.1:2222:22 "$RIG_HOST_IMAGE" >/dev/null &&
    echo "test host: ssh -p 2222 dev@127.0.0.1 (from the emulator: 10.0.2.2:2222)"
}
host_down() { docker rm -f "$RIG_HOST_CONTAINER" >/dev/null 2>&1; }
# The host key fingerprint to expect in the app's first-connect prompt.
host_fingerprint() {
  MSYS_NO_PATHCONV=1 docker exec "$RIG_HOST_CONTAINER" ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub
}
# Remote PTY sizes ("rows cols") of every open session, as the host sees them.
sizes() {
  MSYS_NO_PATHCONV=1 docker exec "$RIG_HOST_CONTAINER" sh -c \
    'for p in /dev/pts/[0-9]*; do [ -e "$p" ] && printf "%s=%s  " "$p" "$(stty -F "$p" size 2>/dev/null)"; done; echo'
}
# sshd's auth log lines (which method was accepted).
host_auth_log() { docker logs "$RIG_HOST_CONTAINER" 2>&1 | grep -E "Accepted|Failed" | tail -"${1:-5}"; }

ui() { python -I "$RIG_DIR/ui.py" "$@" 2>&1; }
focus() { "$ADB" shell dumpsys window | grep mCurrentFocus | grep -o "u0 [^}]*"; }
# Debug builds are com.tether.go.dev; set TETHER_RIG_PACKAGE=com.tether.go to
# drive a release build. Activity names keep the com.tether.go namespace.
RIG_PACKAGE="${TETHER_RIG_PACKAGE:-com.tether.go.dev}"
app_start() { "$ADB" shell am start -n "$RIG_PACKAGE/com.tether.go.MainActivity" >/dev/null 2>&1; sleep "${1:-3}"; }
# Installs the debug build, or the APK given. --user 0 keeps it out of any
# secondary profile, where a leftover copy would block later installs.
app_install() { "$ADB" install -r --user 0 "${1:-$RIG_DIR/../../app/build/outputs/apk/debug/app-debug.apk}" 2>&1 | tail -1; }

ime_shown() { "$ADB" shell dumpsys input_method | grep -q "mInputShown=true"; }
# Close the on-screen keyboard. Never send a bare back key for this: with no
# keyboard open it leaves the app.
hide_ime() { if ime_shown; then "$ADB" shell input keyevent 4; sleep 1; fi; }

keyguard_up() { "$ADB" shell dumpsys window | grep -q "isKeyguardShowing=true"; }
unlock_device() {
  "$ADB" shell input keyevent KEYCODE_WAKEUP; sleep 1
  keyguard_up || return 0
  "$ADB" shell input keyevent 82; sleep 1
  # Menu alone dismisses a keyguard that is not asking for the PIN; typing the
  # PIN then would send it to whatever is on screen (a terminal, usually).
  keyguard_up || return 0
  "$ADB" shell input text "$RIG_PIN"; "$ADB" shell input keyevent 66; sleep 3
}
# Answer the app's "Unlock saved SSH credentials" system prompt if it is up.
unlock_if_prompted() {
  if focus | grep -q BiometricPrompt; then
    "$ADB" shell input text "$RIG_PIN"; "$ADB" shell input keyevent 66; sleep 4
  fi
}

# Postures. Folding locks the emulator, so fold() unlocks it again.
fold() { "$ADB" emu fold >/dev/null; sleep 3; unlock_device; }
unfold() { "$ADB" emu unfold >/dev/null; sleep 4; }
hinge() { "$ADB" emu sensor set hinge-angle0 "$1" >/dev/null; sleep 3; }
flat() { "$ADB" shell settings put system user_rotation 0; hinge 180; }
book() { "$ADB" shell settings put system accelerometer_rotation 0; "$ADB" shell settings put system user_rotation 0; hinge 90; }
tabletop() { "$ADB" shell settings put system accelerometer_rotation 0; "$ADB" shell settings put system user_rotation 1; hinge 90; }

# Type into the focused terminal as a hardware keyboard would, then Enter.
term_line() { "$ADB" shell input text "${1// /%s}"; "$ADB" shell input keyevent 66; sleep "${2:-1}"; }
# Ctrl+Shift+<letter keycode>, e.g. `chord 44` for Ctrl+Shift+P.
chord() { "$ADB" shell input keycombination 113 59 "$1"; sleep 1; }
