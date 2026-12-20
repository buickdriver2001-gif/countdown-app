#!/usr/bin/env python3
"""
Drives NEXUS on an Android emulator the way a person would: makes it the Home app, goes through the guide, every
home style, Settings, the spinning objects and Object Studio, the Home app page (switching back to the phone's own
home screen and coming back), Recent Apps and the lock screen. A screenshot after every step, and a check for
crashes after each one.

    python3 nexus_check.py NEXUS.apk OUT_DIR

Writes OUT_DIR/NN-name.png, OUT_DIR/report.txt (every step, what was found, any crash) and the phone's log.
Exits 1 if NEXUS crashed or stopped responding.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.gamehub.app"
APK, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
report = []
shot_no = [0]
W, H, D = 1080, 2400, 2.625


def log(msg):
    print(msg, flush=True)
    report.append(msg)


def adb(*args, timeout=60, check=False):
    try:
        r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
        if check and r.returncode != 0:
            log(f"  adb {' '.join(args)} failed: {r.stderr.decode(errors='replace').strip()}")
        return r.stdout
    except subprocess.TimeoutExpired:
        log(f"  adb {' '.join(args)} timed out")
        return b""


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout).decode(errors="replace")


def shot(name):
    shot_no[0] += 1
    path = os.path.join(OUT, f"{shot_no[0]:02d}-{name}.png")
    data = adb("exec-out", "screencap", "-p", timeout=30)
    with open(path, "wb") as f:
        f.write(data)
    log(f"  [screenshot] {os.path.basename(path)}")


def nodes():
    """Everything on screen (text, description, middle point), or [] if Android couldn't read the screen."""
    try:
        r = subprocess.run(["adb", "shell", "uiautomator dump /sdcard/ui.xml"], capture_output=True, timeout=40)
        out = (r.stdout + r.stderr).decode(errors="replace")
    except subprocess.TimeoutExpired:
        out = "timed out"
    if "dumped" not in out:
        log(f"  (couldn't read the screen: {out.strip()[:160] or 'no answer'})")
        return []
    xml = adb("exec-out", "cat", "/sdcard/ui.xml", timeout=20)
    try:
        root = ET.fromstring(xml)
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
        found.append({"text": n.get("text", ""), "desc": n.get("content-desc", ""), "pkg": n.get("package", ""),
                      "x": (x1 + x2) // 2, "y": (y1 + y2) // 2, "box": (x1, y1, x2, y2)})
    return found


def ocr_words():
    """When Android can't say what's on screen (it waits for the screen to be still, and NEXUS is always gently
    moving): read the words off a screenshot instead. Returns lines of (word, x, y, height)."""
    png = os.path.join(OUT, "_ocr.png")
    with open(png, "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", timeout=30))
    try:
        tsv = subprocess.run(["tesseract", png, "-", "--psm", "11", "tsv"], capture_output=True, text=True, timeout=60).stdout
    except Exception as e:
        log(f"  (couldn't read the screenshot either: {e!r})")
        return []
    words = []
    for line in tsv.splitlines()[1:]:
        p = line.split("\t")
        if len(p) < 12 or not p[11].strip():
            continue
        try:
            conf = float(p[10])
        except ValueError:
            continue
        if conf < 30:
            continue
        x, y, w, h = int(p[6]), int(p[7]), int(p[8]), int(p[9])
        words.append((p[11].strip(), x, y, w, h))
    return words


def ocr_find(label, exact=True):
    want = label.lower().split()
    if not want:
        return None
    words = ocr_words()
    clean = lambda t: re.sub(r"[^a-z0-9]", "", t.lower())
    for i, (wd, x, y, w, h) in enumerate(words):
        if clean(wd) != clean(want[0]):
            continue
        # the rest of the words on the same line, to the right
        line = sorted([q for q in words if abs((q[2] + q[4] / 2) - (y + h / 2)) < h * 0.8 and q[1] >= x], key=lambda q: q[1])
        got = [clean(q[0]) for q in line[:len(want)]]
        if got == [clean(t) for t in want] or (not exact and got[:1] == [clean(want[0])]):
            last = line[len(want) - 1] if len(line) >= len(want) else line[-1]
            # (Exactly these words: not the start of a longer label, like "Back to the original crystals")
            if exact and len(line) > len(want) and clean(line[len(want)][0]) and line[len(want)][1] - (last[1] + last[3]) < 2.5 * h:
                continue
            return {"text": label, "desc": "", "pkg": PKG, "x": (x + last[1] + last[3]) // 2, "y": y + h // 2, "box": (x, y, last[1] + last[3], y + h), "ocr": True}
    return None


# Once NEXUS's Recent Apps helper is on, the screen is only read from screenshots: Android's own way of reading the
# screen (for tests) pauses accessibility services such as the helper while it looks, which would upset it.
HELPER_ON = [False]


def find(label, exact=True, ns=None):
    if not HELPER_ON[0]:
        ns = nodes() if ns is None else ns
        for n in ns:
            for v in (n["text"], n["desc"]):
                if v and (v == label if exact else v.startswith(label)):
                    return n
    return ocr_find(label, exact)


def tap_xy(x, y, wait=1.2):
    sh(f"input tap {int(x)} {int(y)}")
    time.sleep(wait)


def tap(label, wait=1.2, exact=True, row=None, scroll=False):
    """Taps the thing labelled [label]; scrolls down to it ([scroll]) or sideways along a row of chips ([row]: its y)."""
    for attempt in range(8):
        n = find(label, exact)
        if n:
            tap_xy(n["x"], n["y"], wait)
            return n
        if row is not None and attempt < 6:
            sh(f"input swipe {int(W * 0.85)} {row} {int(W * 0.2)} {row} 350"); time.sleep(0.8)
        elif scroll and attempt < 7:
            sh(f"input swipe {W // 2} {int(H * 0.8)} {W // 2} {int(H * 0.45)} 450"); time.sleep(1.0)
        else:
            break
    log(f"  !! couldn't find \"{label}\"")
    return None


def key(k, wait=1.2):
    sh(f"input keyevent {k}")
    time.sleep(wait)


crashes = []


def notif_count():
    """How many notifications the test posted are still on the phone."""
    out = sh("dumpsys notification --noredact | grep -c 'NotificationRecord(.*pkg=com.android.shell'")
    try:
        return int(out.strip().splitlines()[-1])
    except (ValueError, IndexError):
        return -1


def task_count():
    out = sh("dumpsys activity recents | grep -c '  \\* Recent #'")
    try:
        return int(out.strip().splitlines()[-1])
    except (ValueError, IndexError):
        return -1


class PhoneGone(Exception):
    pass


def alive(step):
    """After each step: is the virtual phone still there, is NEXUS still running, did it crash or stop responding?"""
    state = adb("get-state", timeout=15).decode(errors="replace").strip()
    if state != "device":
        host = subprocess.run("free -m; ps -eo pid,rss,pcpu,comm | grep -iE 'qemu|emulator' | head", shell=True, capture_output=True, text=True).stdout
        log(f"  !! the virtual phone stopped responding after \"{step}\" (adb: {state or 'nothing'})\n{host}")
        raise PhoneGone(step)
    if not sh(f"pidof {PKG}").strip():
        log(f"  !! NEXUS isn't running after \"{step}\"")
    out = sh("logcat -d -b crash", timeout=30)
    if PKG in out and out not in crashes:
        crashes.append(out)
        log(f"  !! CRASH after \"{step}\":\n" + "\n".join(out.strip().splitlines()[-40:]))
        sh("logcat -b crash -c")
    anr = sh("dumpsys activity processes | grep -i 'notResponding' | head -3")
    if PKG in anr:
        log(f"  !! NOT RESPONDING after \"{step}\": {anr.strip()}")
        crashes.append(anr)


def step(name):
    log(f"\n== {name}")
    clear_dialogs()


def clear_dialogs():
    """Android's own "isn't responding" box (the virtual phone is slow, mostly just after it starts): closed."""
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


def skip_guide():
    """The NEXUS guide, if it's showing: skipped (it covers the home screen)."""
    n = find("SKIP")
    if n:
        tap_xy(n["x"], n["y"], 2)
        return True
    n = find("START")
    if n:
        tap_xy(n["x"], n["y"], 2)
        return True
    return False


def close_panels(max_taps=6):
    """Closes NEXUS's panels with their own Done / Back buttons (as a person would)."""
    for _ in range(max_taps):
        ns = [] if HELPER_ON[0] else nodes()
        n = next((x for x in ns if x["pkg"] == PKG and x["text"] in ("Done", "Back", "Not now", "Stay", "Cancel")), None)
        if not n:
            for lab in ("Done", "Back", "Not now", "Stay"):
                n = ocr_find(lab)
                if n:
                    break
        if not n:
            return
        tap_xy(n["x"], n["y"], 1.0)


def open_settings():
    skip_guide()
    n = None if HELPER_ON[0] else find("NEXUS settings")
    if n:
        tap_xy(n["x"], n["y"], 1.5)
    else:
        log("  (gear not found by name; tapping where it is drawn)")
        # Standard home styles place the gear near 58dp. Terminal has its own
        # wider CONFIG target, centred at 79dp; try that actual hit target too.
        tap_xy(W - 32 * D, 58 * D, 1.5)
    if not find("Settings"):
        # Terminal CONFIG is centred at (width - 60dp, 79dp), not the standard
        # gear position above. Retrying here tests the real Terminal navigation
        # target instead of recording a false failure from the generic tap.
        tap_xy(W - 60 * D, 79 * D, 1.5)
    if not find("Settings"):
        log("  !! Settings didn't open")


def main():
    global W, H, D
    step("Setting up the phone")
    size = sh("wm size")
    m = re.search(r"(\d+)x(\d+)", size)
    if m:
        W, H = int(m.group(1)), int(m.group(2))
    dm = re.search(r"(\d+)", sh("wm density"))
    if dm:
        D = int(dm.group(1)) / 160.0
    log(f"  screen {W}x{H}, density {D:.3f}, Android {sh('getprop ro.build.version.release').strip()}")
    # (A virtual phone that's just started is busy for a while: let it settle first)
    for _ in range(20):
        load = sh("cat /proc/loadavg").split()
        if load and float(load[0]) < 4:
            break
        time.sleep(6)
    log("  settled, load " + sh("cat /proc/loadavg").strip())
    sh("settings put system screen_off_timeout 600000")
    # (Android's one-time "Viewing full screen" tip would sit over NEXUS: it's been seen already on a real phone)
    sh("settings put secure immersive_mode_confirmations confirmed")
    sh("svc power stayon true")
    sh("logcat -c")
    sh("logcat -b crash -c")
    log("  " + adb("install", "-r", "-g", APK, timeout=180).decode(errors="replace").strip().splitlines()[-1])
    ver = re.search(r"versionName=(\S+)", sh(f"dumpsys package {PKG} | grep versionName"))
    log(f"  NEXUS {ver.group(1) if ver else '?'} installed")
    # NEXUS as the Home app, as on a real phone
    sh(f"cmd role add-role-holder --user 0 android.app.role.HOME {PKG}")
    time.sleep(2)
    log("  Home app: " + sh("cmd role get-role-holders --user 0 android.app.role.HOME").strip())

    step("First start, from its icon")
    sh(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {PKG}/.MainActivity")
    time.sleep(4); shot("start-up")
    # The start-up show, then the guide (slow on a virtual phone): wait for the guide's buttons
    for _ in range(12):
        if find("SKIP") or find("NEXT"):
            break
        time.sleep(3)
    shot("first-start")
    alive("first start")
    log("  load: " + sh("cat /proc/loadavg").strip() + " | " + sh("dumpsys cpuinfo | head -6").strip().replace("\n", " | ")[:400])
    clear_dialogs()
    if find("SKIP"):
        step("The guide")
        tap("NEXT", 1.2); shot("guide-page-2")
        for _ in range(7):
            tap("NEXT", 0.8)
        shot("guide-page-8")
        tap("START", 2) or key("BACK")
    else:
        log("  (no guide shown)")
    shot("home-list-empty")
    alive("guide")

    step("Adding apps (ADD APP)")
    skip_guide()
    if tap("Add an app to NEXUS", 2.5) or tap("ADD APP", 2.5):
        shot("add-apps")
        for name in ("Chrome", "Settings", "Clock", "Contacts", "Files", "Photos"):
            tap(name, 0.6)
        shot("add-apps-ticked")
        tap("ADD ", 2.5, exact=False) or key("BACK")
    shot("home-list-with-apps")
    alive("adding apps")

    step("Smoothness (on a virtual phone drawing in software: slower than a real one, but good for comparing builds)")
    def gfx(label):
        out = sh(f"dumpsys gfxinfo {PKG} | grep -E 'Total frames rendered|Janky frames|50th percentile|90th percentile|99th percentile' | head -5")
        log(f"  {label}: " + " | ".join(l.strip() for l in out.strip().splitlines()))
        sh(f"dumpsys gfxinfo {PKG} reset")
    skip_guide()
    sh(f"dumpsys gfxinfo {PKG} reset"); time.sleep(8); gfx("home screen, still")
    for _ in range(6):
        sh(f"input swipe {W // 2} {int(H * 0.62)} {W // 2} {int(H * 0.38)} 250"); time.sleep(0.5)
        sh(f"input swipe {W // 2} {int(H * 0.38)} {W // 2} {int(H * 0.62)} 250"); time.sleep(0.5)
    gfx("home screen, scrolling")
    # (A swipe down at the top of the list pulls down the phone's notifications, as it should: put them away
    # again, or they cover every step after this one)
    sh("cmd statusbar collapse"); time.sleep(1.0)
    aa = find("ALL APPS") or find("ALL")
    if aa:
        for _ in range(4):
            tap_xy(aa["x"], aa["y"], 1.4); key("BACK", 1.2)
        gfx("All apps, opening and closing")
    else:
        log("  (ALL APPS not found)")
    alive("smoothness")

    step("Settings")
    open_settings(); shot("settings")
    alive("settings")

    styles = ["Data grid", "Archive", "Dashboard", "Desktop", "Tiles", "List"]
    for s in styles:
        step(f"Home style: {s}")
        if not find("Home style"):
            close_panels(); open_settings()
        if tap("Home style", 1.5):
            if tap(s, 2.5):
                close_panels()
                time.sleep(2.5)
                shot(f"style-{s.lower().replace(' ', '-')}")
                open_settings()
        alive(f"style {s}")
    close_panels()

    step("Terminal style: how smooth it is (frames drawn while still, scrolling, a flick gliding on)")
    sh("cmd statusbar collapse"); time.sleep(0.5)
    open_settings()
    card = None
    if tap("Home style", 1.5):
        # (The style cards are a strip along the bottom: Terminal is the last, so it may need a swipe along it)
        near = find("Tiles") or find("Desktop") or find("List")
        card = tap("Terminal", 2.5, row=near["y"] if near else int(H * 0.82))
    if card:
        close_panels()
        time.sleep(4)
        shot("style-terminal")
        sh(f"dumpsys gfxinfo {PKG} reset"); time.sleep(10); gfx("terminal home, still for 10 s")
        for _ in range(6):
            sh(f"input swipe {W // 2} {int(H * 0.62)} {W // 2} {int(H * 0.38)} 250"); time.sleep(0.5)
            sh(f"input swipe {W // 2} {int(H * 0.38)} {W // 2} {int(H * 0.62)} 250"); time.sleep(0.5)
        gfx("terminal home, scrolling")
        sh("cmd statusbar collapse"); time.sleep(1.0)
        sh(f"input swipe {W // 2} {int(H * 0.66)} {W // 2} {int(H * 0.36)} 70"); time.sleep(0.25)
        shot("terminal-flick-gliding")
        time.sleep(3); shot("terminal-flick-settled")
        sh("monkey -p com.android.settings -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"); time.sleep(2.5)
        key("HOME", 3)
        sh(f"dumpsys gfxinfo {PKG} reset"); time.sleep(10); gfx("terminal home after opening an app, still for 10 s")
        shot("terminal-back-from-app")
        alive("terminal style")
        open_settings()
        if tap("Home style", 1.5):
            near = find("Terminal") or find("Tiles")
            if tap("List", 2, row=near["y"] if near else None):
                close_panels()
    else:
        log("  (Terminal style not found)")
    close_panels()

    step("Spinning objects (Settings)")
    open_settings()
    if tap("Spinning objects", 2):
        shot("spinning-objects-page")
        if tap("Material", 1.5):
            tap("Gold", 2); shot("gold-behind-panel")
            tap("Glass", 1.5)
    alive("spinning objects page")

    step("Object Studio")
    close_panels(); open_settings(); tap("Spinning objects", 1.5)
    if tap("Open Object Studio", 3):
        shot("studio")
        cat = find("Crystals")
        crow = cat["y"] if cat else int(H * 0.55)
        for g in ["Magic", "Treasure", "Battle", "Games", "Nature"]:
            if tap(g, 2, exact=(g != "Nature"), row=crow):
                shot(f"studio-shapes-{g.lower()}")
            alive(f"shapes {g}")
        tap("All", 1.5, row=crow)
        tap("Crown", 2, scroll=True) and shot("studio-crown")
        for _ in range(3):
            sh(f"input swipe {W // 2} {int(H * 0.6)} {W // 2} {int(H * 0.95)} 300"); time.sleep(0.5)
        tap("A mix of shapes", 2) and shot("studio-mix")
        alive("shapes")
        tabs = find("SHAPES")
        trow = tabs["y"] if tabs else int(H * 0.5)
        if tap("MATERIAL", 2, row=trow):
            tap("Gold", 2.5); shot("studio-gold")
        if tap("TOOLS", 2, exact=False, row=trow) or tap("SHAPE TOOLS", 2, row=trow):
            tap("A lot", 2.5); shot("studio-twisted")
            tap("None", 1.5)
            tap("Flat, cut out", 2.5, exact=False); shot("studio-cut-out")
        alive("tools")
        if tap("SCENE", 2.5, row=trow):
            shot("studio-scene-ring")
            for lay in ["Spiral", "Drifting", "Centerpiece", "Double ring"]:
                if tap(lay, 3):
                    shot(f"studio-scene-{lay.lower().replace(' ', '-')}")
            alive("scene")
        if tap("THEMES", 2.5, row=trow):
            for th in ["Royal treasure", "Dragon forge", "Deep space", "Neon arcade"]:
                if tap(th, 3, scroll=True):
                    shot(f"studio-theme-{th.lower().replace(' ', '-')}")
            alive("themes")
        if tap("SAVED", 2, row=trow):
            tap("Save this design", 2); shot("studio-saved")
        tap("‹  Back", 2) or tap("Back", 2) or key("BACK", 2)
    alive("object studio")
    open_settings(); shot("settings-with-the-design-behind")
    close_panels()
    time.sleep(2); shot("home-list-with-the-design")

    step("Back to the original crystals")
    open_settings(); tap("Spinning objects", 1.5)
    tap("Back to the original crystals", 1.5)
    shot("original-crystals")
    close_panels()
    alive("reset")

    step("Home app page")
    open_settings()
    if tap("Home app", 2):
        shot("home-app-page")
        if tap("Switch to", 2, exact=False):
            shot("switch-explained")
            if tap("Open the Home app setting", 4):
                shot("android-home-app-setting")
                key("BACK", 2.5)
                shot("back-in-nexus")
    alive("home app page")
    close_panels()

    step("Home button while NEXUS is closed")
    key("HOME", 3); shot("home-goes-to-the-phones-own")
    log("  in front: " + sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'").strip())
    step("Opening NEXUS from its icon again")
    sh(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {PKG}/.MainActivity")
    time.sleep(9); shot("asks-before-home-again")
    if tap("Yes, use NEXUS", 2):
        shot("nexus-home-again")
    key("HOME", 2.5); shot("home-goes-to-nexus")
    alive("home again")

    step("Close NEXUS for now")
    open_settings(); tap("Home app", 1.5)
    if tap("Close NEXUS for now", 1.5):
        shot("close-nexus-ask")
        tap("Close NEXUS", 3)
        shot("closed")
    key("HOME", 2.5); shot("home-after-closing")
    sh(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {PKG}/.MainActivity")
    time.sleep(9)
    tap("Yes, use NEXUS", 2)
    alive("close for now")

    step("Notifications on the home screen")
    sh(f"cmd notification allow_listener {PKG}/{PKG}.NexusNotifications")
    time.sleep(2)
    sh("cmd notification post -t 'Dinner' dinner 'Are we still on for 7?'")
    sh("cmd notification post -t 'Package' parcel 'Delivered to your front door'")
    time.sleep(2)
    key("HOME", 2.5); shot("home-with-notifications")
    log(f"  shell notifications before swiping: {notif_count()}")
    n = find("Notification from", exact=False) or find("Dinner") or find("Package")
    if n:
        sh(f"input swipe {int(W * 0.25)} {n['y']} {int(W * 0.95)} {n['y']} 220"); time.sleep(2)
        shot("home-after-swiping-one")
        log(f"  shell notifications after swiping one away: {notif_count()}")
    else:
        log("  !! no notification box found on the home screen")
    alive("home notifications")

    step("Recent Apps helper, and Clear all (timed)")
    sh(f"settings put secure enabled_accessibility_services {PKG}/{PKG}.NexusAccessibility")
    sh("settings put secure accessibility_enabled 1")
    HELPER_ON[0] = True
    time.sleep(3)
    for app in ("com.android.settings", "com.google.android.deskclock", "com.google.android.contacts", "com.android.chrome", "com.google.android.calendar"):
        sh(f"monkey -p {app} -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"); time.sleep(2.2)
    key("APP_SWITCH", 3); shot("recent-apps")
    log("  phone's recent tasks before Clear all: " + str(task_count()))
    c = find("CLEAR ALL") or find("CLEARALL")
    cx, cy = (c["x"], c["y"]) if c else (W / 2, H - 50 * D - 48 * D)
    if not c:
        log("  (Clear all not found by reading the screen; tapping where it is drawn)")
    rec = subprocess.Popen(["adb", "shell", "screenrecord", "--time-limit", "8", "/sdcard/clear.mp4"])
    time.sleep(1.2)
    tap_xy(cx, cy, 0)
    rec.wait(timeout=30)
    adb("pull", "/sdcard/clear.mp4", os.path.join(OUT, "clear-all.mp4"), timeout=60)
    shot("after-clear-all")
    log("  phone's recent tasks after Clear all: " + str(task_count()))
    alive("clear all")

    step("Archive style: Recent Apps and the lock screen match it")
    open_settings()
    if tap("Home style", 1.5) and tap("Archive", 2):
        close_panels(); time.sleep(1.5)
    shot("archive-home")
    sh("monkey -p com.android.settings -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"); time.sleep(2.5)
    key("APP_SWITCH", 3); shot("archive-recent-apps")
    key("HOME", 3)
    open_settings()
    if tap("Lock screen", 1.5, scroll=True):
        tap("NEXUS lock screen", 2)
        shot("lock-settings-on")
    close_panels()
    sh("cmd notification post -t 'Reminder' remind 'Take the bins out'")
    # (The NEXUS lock screen only covers a locked phone: a PIN for the test, removed afterwards)
    sh("locksettings set-pin 1590")
    time.sleep(1.5)
    key("SLEEP", 3)
    key("WAKEUP", 4); shot("lock-screen-archive")
    before = notif_count()
    cy = int(H * 0.24 + 124 * D)
    sh(f"input swipe {int(W * 0.3)} {cy} {int(W * 0.97)} {cy} 220"); time.sleep(2)
    shot("lock-after-swiping-a-card")
    log(f"  shell notifications on the lock screen: {before} before swiping, {notif_count()} after")
    sh(f"input swipe {W // 2} {int(H * 0.85)} {W // 2} {int(H * 0.2)} 300"); time.sleep(3)
    shot("pin-asked")
    sh("input text 1590"); key("ENTER", 3)
    shot("after-unlock")
    sh("locksettings clear --old 1590")
    alive("lock screen")
    open_settings()
    if tap("Home style", 1.5) and tap("List", 2):
        close_panels()

    step("Done")
    log("  NEXUS running: " + ("yes" if sh(f"pidof {PKG}").strip() else "NO"))


try:
    main()
except PhoneGone:
    crashes.append("the virtual phone stopped")
except Exception as e:  # the test itself went wrong: keep what we have
    log(f"!! the check stopped early: {e!r}")
finally:
    full = sh("logcat -d -v time", timeout=60)
    with open(os.path.join(OUT, "logcat.txt"), "w") as f:
        f.write(full)
    mine = [l for l in full.splitlines() if PKG in l or "AndroidRuntime" in l or "NEXUS" in l or "ANR" in l]
    with open(os.path.join(OUT, "logcat-nexus.txt"), "w") as f:
        f.write("\n".join(mine))
    log(f"\nCrashes or freezes: {len(crashes)}")
    with open(os.path.join(OUT, "report.txt"), "w") as f:
        f.write("\n".join(report) + "\n")

sys.exit(1 if crashes else 0)
