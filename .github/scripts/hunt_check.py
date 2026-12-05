#!/usr/bin/env python3
"""
Plays Wildmark on the virtual phone like a person would (sideways): the menus, then the dragon fight with thumbs on
the stick and the buttons: the landing and roar, walking in, turning the camera, attacking, heavy smashes, holding
the shield up, rolling, drinking a flask; pausing, leaving and coming back, falling and rising again, and leaving the
fight. Screenshots along the way, and a check for crashes after every step.

    python3 hunt_check.py Wildmark.apk OUT_DIR
"""
import random
import sys
import time

import phone as p

PKG = "com.wildmark.app"


def start():
    p.sh(f"am start -W -n {PKG}/.MainActivity")


def button(name):
    """Where a hunt button is drawn (the same layout as HudView)."""
    W, H, D = p.W, p.H, p.D
    return {
        "attack": (W - 92 * D, H - 90 * D),
        "heavy": (W - 212 * D, H - 62 * D),
        "block": (W - 200 * D, H - 172 * D),
        "roll": (W - 84 * D, H - 210 * D),
        "flask": (W - 304 * D, H - 112 * D),
        "lock": (W - 56 * D, H - 302 * D),
        "pause": (W - 36 * D, 34 * D),
    }[name]


def tap(name, wait=0.15):
    x, y = button(name)
    p.tap_xy(x, y, wait)


def hold(name, ms):
    """A button held down (the shield)."""
    x, y = button(name)
    p.sh(f"input swipe {int(x)} {int(y)} {int(x)} {int(y)} {ms}")


def walk(ms, dx=0, dy=-1):
    """The stick, pushed (dx, dy) for [ms] milliseconds (dy -1 = forward)."""
    x0 = int(130 * p.D); y0 = int(p.H - 110 * p.D)
    p.sh(f"input swipe {x0} {y0} {x0 + int(dx * 55 * p.D)} {y0 + int(dy * 55 * p.D)} {ms}")


def look(dx):
    """A drag on the right side to turn the camera."""
    x0 = int(p.W * 0.62); y0 = int(p.H * 0.4)
    p.sh(f"input swipe {x0} {y0} {x0 + int(dx * p.D)} {y0} 400")


def fight(seconds, label, stop_on_end=False):
    t0 = time.time()
    last_shot = last_look = t0
    while time.time() - t0 < seconds:
        r = random.random()
        if r < 0.28:
            walk(random.randint(400, 1200), random.uniform(-0.6, 0.6), -1)
        elif r < 0.48:
            tap("attack")
        elif r < 0.56:
            tap("heavy")
        elif r < 0.68:
            hold("block", random.randint(500, 1400))
        elif r < 0.78:
            tap("roll")
        elif r < 0.84:
            look(random.choice([-120, 120]))
        elif r < 0.88:
            tap("lock")
        else:
            tap("flask")
        now = time.time()
        if now - last_shot > 10:
            p.shot(f"{label}-{int(now - t0)}s")
            last_shot = now
        if now - last_look > 20:
            last_look = now
            p.alive(label)
            if stop_on_end and p.find("Rise again"):
                return True
    return False


def main():
    p.step("Setting up")
    p.setup(sys.argv[1], PKG, sys.argv[2])

    p.step("First start (sideways; the castle builds, then fades in)")
    start()
    time.sleep(10)
    p.screen_size()
    p.log(f"  showing at {p.W}x{p.H}")
    p.shot("title")
    time.sleep(6)
    p.shot("title-later")
    p.alive("first start")

    p.step("How to play, Settings")
    if p.tap("How to play", 1.5):
        p.shot("how-to-play")
        p.tap("Back", 1.5)
    if p.tap("Settings", 1.5):
        p.shot("settings")
        p.tap("Back", 1.5)
    p.alive("menus")

    p.step("Into the courtyard: the dragon lands and roars")
    p.tap("Enter the courtyard", 1)
    p.sh(f"dumpsys gfxinfo {PKG} reset")
    for k in range(5):
        time.sleep(1.2)
        p.shot(f"landing-{k + 1}")
    p.alive("the landing")
    for k in range(3):
        walk(1800, 0, -1)
        p.shot(f"walking-in-{k + 1}")
    tap("lock", 0.5)
    p.shot("locked-on")
    hold("block", 1500)
    p.shot("shield-up")
    fight(70, "fight")
    p.frames("the fight")
    p.alive("the fight")

    p.step("Pause and settings from the pause menu")
    tap("pause", 1.5)
    p.shot("paused")
    if p.tap("Settings", 1.5):
        p.shot("settings-from-pause")
        p.tap("Back", 1.5)
    p.tap("Keep fighting", 1.5)
    p.alive("pause")

    p.step("Leaving mid-fight (Home) and coming back: it should be paused")
    p.key("HOME", 3)
    start()
    time.sleep(3)
    p.shot("back-after-home")
    if not p.tap("Keep fighting", 1.5):
        p.log("  !! the fight wasn't paused after coming back")
    p.alive("home and back")

    p.step("Fighting on (until the knight falls, or three minutes)")
    ended = fight(180, "fight-more", stop_on_end=True)
    if ended or p.find("Rise again"):
        p.shot("fallen")
        p.tap("Rise again", 3)
        p.shot("risen")
        fight(30, "second-try")
    p.alive("fighting on")

    p.step("Leaving the fight")
    tap("pause", 1.5)
    if p.tap("Leave the fight", 1.5):
        p.tap("Leave", 3)
    p.shot("title-again")
    p.key("BACK", 2)
    p.alive("leaving")


try:
    main()
except p.PhoneGone:
    p.crashes.append("the virtual phone stopped")
except Exception as e:
    p.log(f"!! the check stopped early: {e!r}")
finally:
    p.finish()
sys.exit(1 if p.crashes else 0)
