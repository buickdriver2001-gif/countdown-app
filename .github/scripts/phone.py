"""
Shared helpers for checking an app on the virtual phone (an Android emulator on GitHub's machines): taps,
screenshots, reading the screen, and watching for crashes or freezes. Used by the game checks.
"""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PKG = ""
OUT = "."
W, H, D = 1080, 2400, 2.625
report = []
crashes = []
_shot_no = [0]


def log(msg):
    print(msg, flush=True)
    report.append(msg)


def adb(*args, timeout=60):
    try:
        return subprocess.run(["adb", *args], capture_output=True, timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        log(f"  adb {' '.join(args)} timed out")
        return b""


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout).decode(errors="replace")


def shot(name):
    _shot_no[0] += 1
    path = os.path.join(OUT, f"{_shot_no[0]:02d}-{name}.png")
    with open(path, "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", timeout=30))
    log(f"  [screenshot] {os.path.basename(path)}")


def nodes():
    """Everything on screen with a label (text or description, and its middle), or [] if Android couldn't say."""
    out = ""
    for attempt in range(2):
        try:
            r = subprocess.run(["adb", "shell", "uiautomator dump /sdcard/ui.xml"], capture_output=True, timeout=40)
            out = (r.stdout + r.stderr).decode(errors="replace")
        except subprocess.TimeoutExpired:
            out = "timed out"
        if "dumped" in out:
            break
        time.sleep(1.5)  # (Android's screen reader sometimes isn't ready the first time: once more)
    if "dumped" not in out:
        log(f"  (couldn't read the screen: {out.strip()[:120] or 'no answer'})")
        return []
    try:
        root = ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml", timeout=20))
    except ET.ParseError:
        return []
    found = []
    for n in root.iter("node"):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        found.append({"text": n.get("text", ""), "desc": n.get("content-desc", ""),
                      "x": (x1 + x2) // 2, "y": (y1 + y2) // 2})
    return found


def ocr_words():
    png = os.path.join(OUT, "_ocr.png")
    with open(png, "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", timeout=30))
    try:
        tsv = subprocess.run(["tesseract", png, "-", "--psm", "11", "tsv"], capture_output=True, text=True, timeout=60).stdout
    except Exception as e:
        log(f"  (couldn't read the screenshot: {e!r})")
        return []
    words = []
    for line in tsv.splitlines()[1:]:
        p = line.split("\t")
        if len(p) < 12 or not p[11].strip():
            continue
        try:
            if float(p[10]) < 30:
                continue
        except ValueError:
            continue
        words.append((p[11].strip(), int(p[6]), int(p[7]), int(p[8]), int(p[9])))
    return words


def ocr_find(label):
    want = label.lower().split()
    clean = lambda t: re.sub(r"[^a-z0-9]", "", t.lower())
    words = ocr_words()
    for (wd, x, y, w, h) in words:
        if clean(wd) != clean(want[0]):
            continue
        line = sorted([q for q in words if abs((q[2] + q[4] / 2) - (y + h / 2)) < h * 0.8 and q[1] >= x], key=lambda q: q[1])
        if [clean(q[0]) for q in line[:len(want)]] == [clean(t) for t in want]:
            last = line[len(want) - 1]
            if len(line) > len(want) and line[len(want)][1] - (last[1] + last[3]) < 2.5 * h:
                continue  # (the start of a longer label)
            return {"text": label, "x": (x + last[1] + last[3]) // 2, "y": y + h // 2}
    return None


def find(label):
    for n in nodes():
        if label in (n["text"], n["desc"]):
            return n
    return ocr_find(label)


def tap_xy(x, y, wait=1.2):
    sh(f"input tap {int(x)} {int(y)}")
    time.sleep(wait)


def wait_for(label, seconds=8.0):
    """Looks for [label] until it shows or [seconds] pass (the virtual phone can be slow to draw a new panel)."""
    end = time.time() + seconds
    while True:
        n = find(label)
        if n or time.time() > end:
            return n
        time.sleep(1.0)


def tap(label, wait=1.2, scroll=False, scroll_x=None, tries=6):
    """Taps the button or words [label]; with [scroll], scrolls the list (at [scroll_x] across, default the middle) to
    find it, up to [tries] looks."""
    for attempt in range(tries):
        n = find(label)
        if n:
            tap_xy(n["x"], n["y"], wait)
            return n
        if scroll and attempt < tries - 1:
            sx = int(scroll_x) if scroll_x is not None else W // 2
            sh(f"input swipe {sx} {int(H * 0.75)} {sx} {int(H * 0.4)} 450")
            time.sleep(1.0)
        else:
            break
    log(f"  !! couldn't find \"{label}\"")
    return None


def key(k, wait=1.2):
    sh(f"input keyevent {k}")
    time.sleep(wait)


class PhoneGone(Exception):
    pass


def alive(step):
    """Is the virtual phone still there, is the app still running, did it crash or stop responding?"""
    state = adb("get-state", timeout=15).decode(errors="replace").strip()
    if state != "device":
        log(f"  !! the virtual phone stopped responding after \"{step}\"")
        raise PhoneGone(step)
    if not sh(f"pidof {PKG}").strip():
        log(f"  !! the app isn't running after \"{step}\"")
    out = sh("logcat -d -b crash", timeout=30)
    if PKG in out and out not in crashes:
        crashes.append(out)
        log(f"  !! CRASH after \"{step}\":\n" + "\n".join(out.strip().splitlines()[-40:]))
        sh("logcat -b crash -c")
    anr = sh("dumpsys activity processes | grep -i 'notResponding' | head -3")
    if PKG in anr:
        log(f"  !! NOT RESPONDING after \"{step}\": {anr.strip()}")
        crashes.append(anr)
    saved = sh(f"run-as {PKG} cat files/last_crash.txt 2>/dev/null")
    if saved.strip() and saved not in crashes:
        crashes.append(saved)
        log("  !! the app saved a crash report:\n" + "\n".join(saved.strip().splitlines()[:30]))


def clear_dialogs():
    for _ in range(3):
        focus = sh("dumpsys window | grep -m1 mCurrentFocus")
        if "Not Responding" not in focus and "Application Error" not in focus:
            return
        log(f"  (closing Android's box: {focus.strip()[:120]})")
        n = ocr_find("Close app") or ocr_find("Wait")
        if n:
            tap_xy(n["x"], n["y"], 2)
        else:
            key("BACK", 2)


def step(name):
    log(f"\n== {name}")
    clear_dialogs()


def setup(apk, pkg, out):
    """Screen size, a settled phone, the app installed, logs cleared."""
    global PKG, OUT, W, H, D
    PKG, OUT = pkg, out
    os.makedirs(OUT, exist_ok=True)
    m = re.search(r"(\d+)x(\d+)", sh("wm size"))
    if m:
        W, H = int(m.group(1)), int(m.group(2))
    dm = re.search(r"(\d+)", sh("wm density"))
    if dm:
        D = int(dm.group(1)) / 160.0
    log(f"  screen {W}x{H}, density {D:.3f}, Android {sh('getprop ro.build.version.release').strip()}")
    for _ in range(20):
        load = sh("cat /proc/loadavg").split()
        if load and float(load[0]) < 4:
            break
        time.sleep(6)
    log("  settled, load " + sh("cat /proc/loadavg").strip())
    sh("settings put system screen_off_timeout 600000")
    sh("svc power stayon true")
    sh("logcat -c")
    sh("logcat -b crash -c")
    log("  " + (adb("install", "-r", "-g", apk, timeout=180).decode(errors="replace").strip().splitlines() or ["?"])[-1])
    ver = re.search(r"versionName=(\S+)", sh(f"dumpsys package {pkg} | grep versionName"))
    log(f"  {pkg} {ver.group(1) if ver else '?'} installed")


def screen_size():
    """The screen as the app is showing it right now (turned sideways for a landscape app), from a screenshot."""
    import struct
    global W, H
    data = adb("exec-out", "screencap", "-p", timeout=30)
    if len(data) > 24 and data[:8] == b"\x89PNG\r\n\x1a\n":
        W, H = struct.unpack(">II", data[16:24])
    return W, H


def frames(label):
    """How smoothly it drew since the last call (the virtual phone draws in software: slower than a real phone)."""
    out = sh(f"dumpsys gfxinfo {PKG}")
    keep = [l.strip() for l in out.splitlines() if re.match(r"\s*(Total frames rendered|Janky frames|50th|90th|95th|99th)", l)]
    log(f"  frames ({label}): " + " | ".join(keep[:6]))
    sh(f"dumpsys gfxinfo {PKG} reset")


def finish():
    full = sh("logcat -d -v time", timeout=60)
    with open(os.path.join(OUT, "logcat.txt"), "w") as f:
        f.write(full)
    # "Isn't responding" can come and go between checks: count every time Android said so
    anrs = len(re.findall(r"E/ActivityManager\(\s*\d+\): ANR in " + re.escape(PKG) + r"\b", full))
    if anrs:
        log(f"\n  !! Android said the app wasn't responding {anrs} time(s) (see anr-traces.txt)")
        crashes.append(f"not responding x{anrs}")
        save_anr_traces()
    log(f"\nCrashes or freezes: {len(crashes)}")
    with open(os.path.join(OUT, "report.txt"), "w") as f:
        f.write("\n".join(report) + "\n")
    try:
        os.remove(os.path.join(OUT, "_ocr.png"))
    except OSError:
        pass


def save_anr_traces():
    """What each of the app's threads was doing when Android said it wasn't responding (needs a test phone image)."""
    try:
        adb("root", timeout=30)
        time.sleep(3)
        adb("wait-for-device", timeout=60)
        names = [n for n in sh("ls /data/anr").split() if n.startswith("anr_")]
        parts = []
        for n in names[-3:]:
            text = sh(f"cat /data/anr/{n}", timeout=60)
            if PKG not in text:
                continue
            parts.append(f"===== {n}\n" + "\n".join(text.splitlines()[:700]))
        if parts:
            with open(os.path.join(OUT, "anr-traces.txt"), "w") as f:
                f.write("\n\n".join(parts))
    except Exception as e:
        log(f"  (couldn't read the traces: {e!r})")
