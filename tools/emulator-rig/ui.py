"""Drive the emulator UI by visible text. Usage:
  ui.py texts                 list visible text nodes with centers
  ui.py tap "<text>" [n]      tap the nth (default 0) node whose text/desc is <text>;
                              falls back to a case-insensitive substring match
  ui.py tapxy X Y
  ui.py type "<text>"         type into the focused field
  ui.py key <KEYCODE>
  ui.py shot <name>           save a screenshot (build/emulator-shots, or $TETHER_RIG_SHOTS)
  ui.py wait "<text>" [secs]  wait until text appears
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET



def find_adb():
    """adb from ANDROID_HOME / ANDROID_SDK_ROOT, the default Windows SDK path, or PATH."""
    exe = "adb.exe" if os.name == "nt" else "adb"
    roots = [os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT")]
    if os.environ.get("LOCALAPPDATA"):
        roots.append(os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk"))
    for root in roots:
        if root and os.path.isfile(os.path.join(root, "platform-tools", exe)):
            return os.path.join(root, "platform-tools", exe)
    return exe


ADB = find_adb()
HERE = os.path.dirname(os.path.abspath(__file__))
# Screenshots go under the repo's ignored build/ directory unless told otherwise.
SHOTS = os.environ.get("TETHER_RIG_SHOTS") or os.path.join(HERE, "..", "..", "build", "emulator-shots")
SHOTS = os.path.abspath(SHOTS)
os.makedirs(SHOTS, exist_ok=True)
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")


def adb(*args, capture=True):
    return subprocess.run([ADB, *args], capture_output=capture, text=True, env=ENV, encoding="utf-8", errors="replace")


def nodes():
    for _ in range(4):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        out = adb("shell", "cat", "/sdcard/ui.xml").stdout
        if out.strip().startswith("<?xml"):
            break
        time.sleep(0.5)
    else:
        return []
    root = ET.fromstring(out)
    found = []
    for node in root.iter("node"):
        label = node.get("text") or node.get("content-desc") or ""
        if not label:
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        found.append((label, (x1 + x2) // 2, (y1 + y2) // 2, (x1, y1, x2, y2)))
    return found


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    cmd = sys.argv[1]
    if cmd == "texts":
        for label, x, y, b in nodes():
            print(f"{x:5d},{y:5d}  {label[:110]!r}")
    elif cmd == "tap":
        want = sys.argv[2]
        index = int(sys.argv[3]) if len(sys.argv) > 3 else 0
        exact = [n for n in nodes() if n[0] == want]
        hits = exact or [n for n in nodes() if want.lower() in n[0].lower()]
        if len(hits) <= index:
            sys.exit(f"no node #{index} matching {want!r}")
        label, x, y, _ = hits[index]
        adb("shell", "input", "tap", str(x), str(y))
        print(f"tapped {label[:60]!r} at {x},{y}")
    elif cmd == "tapxy":
        adb("shell", "input", "tap", sys.argv[2], sys.argv[3])
    elif cmd == "type":
        text = sys.argv[2].replace(" ", "%s")
        adb("shell", "input", "text", text)
    elif cmd == "key":
        adb("shell", "input", "keyevent", sys.argv[2])
    elif cmd == "shot":
        name = sys.argv[2]
        adb("shell", "screencap", "-p", "/sdcard/s.png")
        dest = os.path.join(SHOTS, name + ".png")
        adb("pull", "/sdcard/s.png", dest)
        print(dest)
    elif cmd == "wait":
        want = sys.argv[2].lower()
        deadline = time.time() + (float(sys.argv[3]) if len(sys.argv) > 3 else 15)
        while time.time() < deadline:
            if any(want in n[0].lower() for n in nodes()):
                print("found")
                return
            time.sleep(0.7)
        sys.exit(f"timed out waiting for {want!r}")


if __name__ == "__main__":
    main()
