#!/usr/bin/env python3
"""Checks Ride or Die on the virtual phone: first-run setup with a key, typed questions, the tracker, wiki
lookups, a reminder, the camera and "what's on screen?", watch mode, hands-free and the talk button without a
microphone, Google telling it to slow down, turning the phone sideways, and coming back after the app is closed.

The app's test build talks to a stand-in server (sidekick_mock.py) on this computer instead of Google and the wiki.
Exit code 1 if anything failed or crashed, so the build doesn't become the download.

Usage: sidekick_check.py <test apk> <output folder>
"""
import json
import os
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(__file__))
import phone as P  # noqa: E402

APK, OUT = sys.argv[1], sys.argv[2]
PKG = "com.rideordie.sidekick.test"
PORT = 8765
os.makedirs(OUT, exist_ok=True)
MOCK_LOG = os.path.join(OUT, "mock-log.jsonl")
fails = []


def ok(cond, what):
    P.log(("  ok   " if cond else "  !! FAIL ") + what)
    if not cond:
        fails.append(what)
    return cond


def labels():
    """Every label on screen, joined (text and descriptions)."""
    return "\n".join(f"{n['text']} {n['desc']}" for n in P.nodes())


def on_screen(part, seconds=10.0):
    """Waits for words containing [part] to show (labels first, then reading the screenshot)."""
    end = time.time() + seconds
    while True:
        if part.lower() in labels().lower():
            return True
        words = " ".join(w[0] for w in P.ocr_words()).lower()
        if part.lower() in words:
            return True
        if time.time() > end:
            return False
        time.sleep(1.5)


def type_text(text):
    # (adb's text input: spaces as %s; the checks avoid quotes and shell characters)
    P.sh("input text '" + text.replace(" ", "%s") + "'")
    time.sleep(0.8)


def clear_field(n=40):
    P.sh("input keyevent KEYCODE_MOVE_END")
    P.sh("input keyevent " + " ".join(["67"] * n))
    time.sleep(0.5)


def hide_keyboard():
    """Closes the on-screen keyboard if it's showing (Back would otherwise leave the app)."""
    if "mInputShown=true" in P.sh("dumpsys input_method | grep -m1 mInputShown"):
        P.key("BACK", wait=0.8)


def say(text):
    """Types [text] in the message box and sends it."""
    if not P.tap("Message", wait=0.8):
        return False
    type_text(text)
    sent = bool(P.tap("Send", wait=1.0))
    hide_keyboard()
    return sent


def mock_entries():
    try:
        with open(MOCK_LOG) as f:
            return [json.loads(line) for line in f if line.strip()]
    except OSError:
        return []


def launch():
    P.sh(f"am start -W -n {PKG}/com.rideordie.sidekick.MainActivity --es test_base http://10.0.2.2:{PORT} --es test_wiki http://10.0.2.2:{PORT}", timeout=60)
    time.sleep(4)


def main():
    mock = subprocess.Popen([sys.executable, os.path.join(os.path.dirname(__file__), "sidekick_mock.py"), str(PORT), MOCK_LOG])
    time.sleep(1.5)
    try:
        run()
    except P.PhoneGone:
        fails.append("the virtual phone stopped responding")
    except Exception as e:  # (a broken check counts as a failure, with what went wrong)
        P.log(f"  !! the check itself failed: {e!r}")
        fails.append(f"check error {e!r}")
    finally:
        mock.terminate()
        P.finish()
    P.log(f"\nFailed checks: {len(fails)}")
    for f in fails:
        P.log(f"  - {f}")
    with open(os.path.join(OUT, "report.txt"), "a") as f:
        f.write(f"\nFailed checks: {len(fails)}\n" + "".join(f"  - {x}\n" for x in fails))
    sys.exit(1 if fails or P.crashes else 0)


def run():
    P.setup(APK, PKG, OUT)
    P.sh("settings put system accelerometer_rotation 0")
    P.sh("settings put system user_rotation 0")

    P.step("First run")
    launch()
    P.shot("welcome")
    ok(on_screen("Meet your sidekick"), "the welcome page shows")
    P.alive("first run")
    P.tap("Next")

    P.step("The free key")
    ok(on_screen("Get your free AI key"), "the key page shows")
    P.shot("key-page")
    P.tap("AI key", wait=0.8)
    type_text("wrong-key")
    hide_keyboard()
    P.tap("Check & save key", wait=2.5)
    ok(on_screen("didn't work"), "a wrong key is caught")
    P.shot("wrong-key")
    P.tap("AI key", wait=0.8)
    clear_field()
    type_text("test-key-123")
    hide_keyboard()
    P.tap("Check & save key", wait=3)
    ok(on_screen("Your key works"), "the right key is accepted")
    ok(on_screen("Gemma 4"), "Gemma 4 is picked as the model")
    P.shot("key-ok")
    P.alive("key")
    P.tap("Next")

    P.step("Permissions")
    ok(on_screen("Microphone and camera"), "the permissions page shows")
    P.shot("permissions")
    P.tap("Next")

    P.step("Choosing the sidekick")
    ok(on_screen("riding with you"), "the personality page shows")
    P.tap("Calm crew planner")
    P.shot("personality")
    P.tap("Let's ride", wait=3)
    ok(on_screen("Sloane"), "the planner, Sloane, says hello")
    P.shot("talk-screen")
    P.alive("setup done")

    P.step("Typing to the sidekick")
    say("I just made 12000 on the job")
    ok(on_screen("Twelve grand", 12), "an answer comes back")
    ok(on_screen("12,000", 6), "the cash goes in the tracker")
    P.shot("cash")
    say("who is Jason Duval")
    ok(on_screen("Wiki says", 12), "a wiki lookup answers")
    ok(on_screen("From the GTA Wiki", 6), "the wiki page is credited")
    P.shot("wiki")
    say("add a goal to buy a speedboat")
    ok(on_screen("on the list", 12), "a goal is added")
    say("remind me to check the stash")
    ok(on_screen("Reminder in 1 min", 12), "a reminder is set")
    P.alive("typing")

    P.step("The tracker")
    P.tap("Tracker", wait=2)
    ok(on_screen("Session tracker"), "the tracker opens")
    ok(on_screen("12,000"), "cash shows")
    ok(on_screen("speedboat"), "the goal shows")
    ok(on_screen("Check the stash"), "the reminder shows")
    P.shot("tracker")
    P.tap("Back", wait=1.5)

    P.step("The reminder comes due")
    ok(on_screen("Reminder: Check the stash", 75), "the reminder comes up after a minute")
    P.shot("reminder")

    P.step("Google says slow down")
    say("slow down test")
    ok(on_screen("Catching my breath", 6) or on_screen("needs a breather", 15), "it waits when told to slow down")
    ok(on_screen("needs a breather", 25), "and says so when it still can't get through")
    P.shot("slow-down")
    P.alive("slow down")

    P.step("The camera")
    P.tap("Camera", wait=6)
    P.shot("camera-on")
    P.alive("camera")
    P.tap("What's on screen?", wait=2)
    ok(on_screen("I can see your screen", 20), "it answers with a photo of the TV")
    photos = [e for e in mock_entries() if e.get("image")]
    ok(bool(photos) and photos[-1].get("image_bytes", 0) > 5000, f"a real photo was sent ({photos[-1].get('image_bytes', 0) if photos else 0} bytes)")
    P.shot("looked")

    P.step("Watch mode")
    P.tap("Watch", wait=2)
    ok(on_screen("Watching the TV"), "watch mode starts")
    ok(on_screen("Clean drift", 75), "it reacts to the TV by itself")
    P.shot("watching")
    P.tap("Watch", wait=2)
    ok(on_screen("Stopped watching"), "watch mode stops")
    P.tap("Turn the camera off", wait=2)
    P.alive("watch")

    P.step("Talking without a microphone")
    P.tap("Talk", wait=4)
    P.shot("talk-button")
    P.alive("talk button")
    if P.find("Stop listening"):
        P.tap("Stop listening", wait=2)
    P.tap("Hands-free", wait=15)
    P.shot("hands-free")
    P.alive("hands-free")
    if "Hands-free is on" in labels() and "couldn't" not in labels():
        P.tap("Hands-free", wait=2)

    P.step("Settings")
    P.tap("Settings", wait=2)
    ok(on_screen("Your free AI key"), "settings open")
    P.shot("settings-top")
    P.sh(f"input swipe {P.W // 2} {int(P.H * 0.8)} {P.W // 2} {int(P.H * 0.2)} 400")
    time.sleep(1)
    P.shot("settings-middle")
    P.sh(f"input swipe {P.W // 2} {int(P.H * 0.8)} {P.W // 2} {int(P.H * 0.2)} 400")
    time.sleep(1)
    P.sh(f"input swipe {P.W // 2} {int(P.H * 0.8)} {P.W // 2} {int(P.H * 0.2)} 400")
    time.sleep(1)
    ok(on_screen("not affiliated"), "the about section is there")
    P.shot("settings-bottom")
    P.tap("Back", wait=1.5)

    P.step("Sideways")
    P.sh("settings put system user_rotation 1")
    time.sleep(3)
    P.screen_size()
    P.shot("landscape")
    ok(on_screen("Sloane"), "the landscape layout shows")
    P.alive("landscape")
    P.sh("settings put system user_rotation 0")
    time.sleep(3)
    P.screen_size()

    P.step("Coming back after the app is closed")
    P.sh(f"am force-stop {PKG}")
    time.sleep(1)
    launch()
    ok(on_screen("Sloane"), "it opens straight to the sidekick")
    ok(on_screen("Clean drift") or on_screen("Stopped watching"), "the conversation is still there")
    P.shot("reopened")
    P.tap("Tracker", wait=2)
    ok(on_screen("12,000"), "the tracker is still there")
    P.tap("Back", wait=1.5)
    say("anything new")
    ok(on_screen("Copy that", 12), "it still talks after a restart")
    P.alive("reopened")

    P.step("What the app sent")
    posts = [e for e in mock_entries() if e.get("method") == "POST"]
    ok(len(posts) >= 8, f"{len(posts)} AI requests went out")
    ok(all(e.get("key_ok") for e in posts), "every request carried the key")
    ok(any("You are Sloane" in e.get("system", "") for e in posts), "the planner's instructions went with them")
    gets = [e for e in mock_entries() if e.get("path") == "/api.php"]
    ok(len(gets) >= 2 and all(e.get("ua", "").startswith("RideOrDie") for e in gets), "the wiki was asked politely")


if __name__ == "__main__":
    main()
