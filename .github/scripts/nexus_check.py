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
    out = sh("uiautomator dump /sdcard/ui.xml 2>&1", timeout=40)
    if "dumped" not in out:
        log(f"  (couldn't read the screen: {out.strip()[:120]})")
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


def find(label, exact=True, ns=None):
    ns = nodes() if ns is None else ns
    for n in ns:
        for v in (n["text"], n["desc"]):
            if v and (v == label if exact else v.startswith(label)):
                return n
    return None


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


def alive(step):
    """After each step: is NEXUS still running, and did it crash or stop responding?"""
    out = adb("logcat", "-d", "-b", "crash", timeout=30).decode(errors="replace")
    if PKG in out and out not in crashes:
        crashes.append(out)
        log(f"  !! CRASH after \"{step}\":\n" + "\n".join(out.strip().splitlines()[-40:]))
        adb("logcat", "-b", "crash", "-c")
    anr = sh("dumpsys activity processes | grep -i 'notResponding' | head -3")
    if PKG in anr:
        log(f"  !! NOT RESPONDING after \"{step}\": {anr.strip()}")
        crashes.append(anr)


def step(name):
    log(f"\n== {name}")


def close_panels(max_taps=6):
    """Closes NEXUS's panels with their own Done / Back buttons (as a person would)."""
    for _ in range(max_taps):
        ns = nodes()
        n = next((x for x in ns if x["pkg"] == PKG and x["text"] in ("Done", "Back", "Not now", "Stay", "Cancel")), None)
        if not n:
            return
        tap_xy(n["x"], n["y"], 1.0)


def open_settings():
    n = find("NEXUS settings")
    if n:
        tap_xy(n["x"], n["y"], 1.5)
    else:
        log("  (gear not found by name; tapping where it is drawn)")
        tap_xy(W - 32 * D, 58 * D, 1.5)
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
    sh("settings put system screen_off_timeout 600000")
    sh("svc power stayon true")
    adb("logcat", "-c")
    adb("logcat", "-b", "crash", "-c")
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
    time.sleep(7); shot("first-start")
    alive("first start")
    if find("SKIP"):
        step("The guide")
        tap("NEXT", 1.2); shot("guide-page-2")
        for _ in range(6):
            tap("NEXT", 0.8)
        shot("guide-page-8")
        tap("START", 2) or key("BACK")
    else:
        log("  (no guide shown)")
    shot("home-list-empty")
    alive("guide")

    step("Adding apps (ADD APP)")
    if tap("Add an app to NEXUS", 2.5):
        shot("add-apps")
        for name in ("Chrome", "Settings", "Clock", "Contacts", "Files", "Photos"):
            tap(name, 0.6)
        shot("add-apps-ticked")
        tap("ADD ", 2.5, exact=False) or key("BACK")
    shot("home-list-with-apps")
    alive("adding apps")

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
        sh(f"dumpsys gfxinfo {PKG} reset")
        crystal = find("Crystal")
        row = crystal["y"] if crystal else int(H * 0.5)
        for s in ["Gem", "Shard", "Orb", "Cube", "Star", "Rune stone", "Potion", "Ring", "Coin", "Sword"]:
            if tap(s, 1.6, row=row):
                shot(f"shape-{s.lower().replace(' ', '-')}")
            alive(f"shape {s}")
        # A drag to spin it
        sh(f"input swipe {int(W * 0.2)} {int(H * 0.3)} {int(W * 0.9)} {int(H * 0.3)} 200"); time.sleep(0.6)
        shot("after-a-spin")
        # Materials (on the sword)
        n = tap("Glass", 1.2, scroll=True)
        mrow = n["y"] if n else int(H * 0.6)
        for mat in ["Ice", "Amethyst", "Emerald", "Ruby", "Gold", "Silver", "Bronze", "Obsidian", "Lava", "Neon", "Pearl"]:
            if tap(mat, 1.6, row=mrow):
                shot(f"material-{mat.lower()}")
            alive(f"material {mat}")
        # A colour
        tap("Glass", 1.0, row=mrow, scroll=True)
        if tap("Purple", 1.6, exact=False, scroll=True):
            shot("colour-purple")
        tap("As it comes", 1.0, exact=False, scroll=True)
        # Your own shape: scroll back up to the shapes
        for _ in range(4):
            sh(f"input swipe {W // 2} {int(H * 0.5)} {W // 2} {int(H * 0.95)} 400"); time.sleep(0.6)
        crystal = find("Crystal") or find("Gem")
        row = crystal["y"] if crystal else row
        if tap("Your own", 2, row=row):
            shot("your-own")
            box = find("YOUR OWN OUTLINE")
            if box:
                # Draw an outline: wide at the bottom, a narrow neck at the top
                y0 = box["y"] + int(80 * D)
                y1 = y0 + int(150 * D)
                sh(f"input swipe {int(W * 0.56)} {y0} {int(W * 0.9)} {y1} 900"); time.sleep(1.5)
                shot("your-own-drawn")
            tap("Spindle", 1.5, exact=True, scroll=True); shot("your-own-spindle")
            tap("6", 1.5, exact=True, scroll=False); shot("your-own-6-sides")
        alive("your own shape")
        gfx = sh(f"dumpsys gfxinfo {PKG} | grep -E 'Total frames|Janky|90th|95th|99th' | head -8")
        log("  Drawing speed in Object Studio (emulator, software drawing, so slower than a phone):\n  " + gfx.strip().replace("\n", "\n  "))
        # Many of them: a mix of nine
        tap("A mix of shapes", 1.5, row=row)
        tap("9", 1.2, scroll=True)
        shot("studio-mix")
        tap("‹  Back", 2) or key("BACK", 2)
    alive("object studio")
    open_settings(); shot("settings-with-the-mix-behind")
    close_panels()
    time.sleep(2); shot("home-list-with-the-mix")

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

    step("Recent Apps helper")
    sh(f"settings put secure enabled_accessibility_services {PKG}/{PKG}.NexusAccessibility")
    sh("settings put secure accessibility_enabled 1")
    time.sleep(3)
    sh("am start -a android.settings.SETTINGS"); time.sleep(3)
    key("APP_SWITCH", 3); shot("recent-apps")
    key("HOME", 3); shot("home-after-recents")
    alive("recent apps")

    step("NEXUS lock screen")
    open_settings()
    if tap("Lock screen", 1.5):
        tap("NEXUS lock screen", 2)
        shot("lock-settings-on")
    close_panels()
    key("SLEEP", 3)
    key("WAKEUP", 3); shot("lock-screen")
    sh(f"input swipe {W // 2} {int(H * 0.85)} {W // 2} {int(H * 0.2)} 300"); time.sleep(3)
    shot("after-unlock")
    alive("lock screen")

    step("Done")
    log("  NEXUS running: " + ("yes" if sh(f"pidof {PKG}").strip() else "NO"))


try:
    main()
except Exception as e:  # the test itself went wrong: keep what we have
    log(f"!! the check stopped early: {e!r}")
finally:
    full = adb("logcat", "-d", "-v", "time", timeout=60).decode(errors="replace")
    with open(os.path.join(OUT, "logcat.txt"), "w") as f:
        f.write(full)
    mine = [l for l in full.splitlines() if PKG in l or "AndroidRuntime" in l or "NEXUS" in l or "ANR" in l]
    with open(os.path.join(OUT, "logcat-nexus.txt"), "w") as f:
        f.write("\n".join(mine))
    log(f"\nCrashes or freezes: {len(crashes)}")
    with open(os.path.join(OUT, "report.txt"), "w") as f:
        f.write("\n".join(report) + "\n")

sys.exit(1 if crashes else 0)
