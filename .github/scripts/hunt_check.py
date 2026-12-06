#!/usr/bin/env python3
"""
Plays Wildmark on the virtual phone like a person would (sideways): the menus; the camp (tent, item box, meals,
the forge, the quest board); then a hunt with thumbs on the stick and the buttons: into the tent mid-hunt, out of
camp toward the monster, turning the camera, attacking, rolling, countering, drinking a potion; pausing, leaving
and coming back, and abandoning the quest. Screenshots along the way, and a check for crashes after every step.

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
        "spirit": (W - 210 * D, H - 66 * D),
        "roll": (W - 86 * D, H - 206 * D),
        "counter": (W - 192 * D, H - 172 * D),
        "potion": (W - 300 * D, H - 112 * D),
        "lock": (W - 172 * D, H - 262 * D),
        "pause": (W - 32 * D, 30 * D),
    }[name]


def tap(name, wait=0.15):
    x, y = button(name)
    p.tap_xy(x, y, wait)


def walk(ms, dx=0, dy=-1):
    """The stick, pushed (dx, dy) for [ms] milliseconds (dy -1 = forward)."""
    x0 = int(130 * p.D); y0 = int(p.H - 110 * p.D)
    p.sh(f"input swipe {x0} {y0} {x0 + int(dx * 55 * p.D)} {y0 + int(dy * 55 * p.D)} {ms}")


def look(dx):
    """A drag on the right side to turn the camera."""
    x0 = int(p.W * 0.62); y0 = int(p.H * 0.4)
    p.sh(f"input swipe {x0} {y0} {x0 + int(dx * p.D)} {y0} 400")


def hunt(seconds, label):
    t0 = time.time()
    last_shot = last_look = t0
    while time.time() - t0 < seconds:
        r = random.random()
        if r < 0.3:
            walk(random.randint(400, 1200), random.uniform(-0.6, 0.6), -1)
        elif r < 0.5:
            tap("attack")
        elif r < 0.62:
            tap("spirit")
        elif r < 0.72:
            tap("roll")
        elif r < 0.8:
            tap("counter")
        elif r < 0.86:
            look(random.choice([-120, 120]))
        elif r < 0.9:
            tap("lock")
        else:
            tap("potion")
        now = time.time()
        if now - last_shot > 10:
            p.shot(f"{label}-{int(now - t0)}s")
            last_shot = now
        if now - last_look > 20:
            last_look = now
            p.alive(label)


def main():
    p.step("Setting up")
    p.setup(sys.argv[1], PKG, sys.argv[2])
    # (Android's one-time "Viewing full screen" tip would sit over the game: on a real phone it's seen once and gone)
    p.sh("settings put secure immersive_mode_confirmations confirmed")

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

    p.step("Camp: the tent (equipment, item box, a meal), the forge, the quest board")
    p.tap("Enter camp", 3)
    p.shot("camp")
    if p.tap("Tent", 2.5):
        p.shot("tent-equipment")
        if p.tap("Item box", 2.5):
            p.shot("tent-item-box")
        if p.tap("Meal", 1.5):
            p.tap("Hearty stew", 1.5)
            p.shot("tent-meal")
        p.tap("Back", 2)
    if p.tap("Forge", 3):
        p.shot("forge")
        p.tap("Palethunder Longblade", 1.5, scroll=True)
        p.shot("forge-not-enough")
        p.tap("Back", 2)
    p.alive("camp")
    if p.tap("Quest board", 2.5):
        p.shot("quest-board")

    p.step("The hunt: into the tent, then out of camp toward the monster")
    # (Depart is under the list of quests: scroll down to it)
    if not p.tap("Depart", 3, scroll=True):
        p.tap("Enter camp", 3)
        p.tap("Quest board", 2.5)
        p.tap("Depart", 3, scroll=True)
    p.shot("hunt-start")
    # Over to the tent (behind and to the left of where you start), then TENT
    walk(900, 0.48, 0.88)
    time.sleep(0.6)
    p.shot("by-the-tent")
    p.tap_xy(90 * p.D, p.H - 211 * p.D, 2)
    if p.find("Rest"):
        p.shot("tent-mid-hunt")
        p.tap("Rest", 1.2)
        p.tap("Rest a while", 1.2)
        p.shot("rested")
        p.tap("Back", 2)
    else:
        p.log("  (the TENT button wasn't reached this time)")
    p.alive("tent mid-hunt")
    p.sh(f"dumpsys gfxinfo {PKG} reset")
    for k in range(6):
        walk(2500, 0, -1)
        p.shot(f"walking-{k + 1}")
    p.frames("walking out of camp")
    p.alive("walking")
    tap("lock", 0.5)
    hunt(70, "hunt")
    p.frames("the hunt")
    p.alive("the hunt")

    p.step("The map: from the minimap (top right), and from the pause menu")
    p.tap_xy(p.W - 102 * p.D, 50 * p.D, 2)
    p.shot("map")
    if not p.tap("Back to the hunt", 1.5):
        p.log("  !! the map didn't open from the minimap")
    p.alive("map")
    tap("pause", 1.5)
    if p.tap("Map", 2):
        p.shot("map-from-pause")
        p.tap("Back to the hunt", 1.5)
    p.tap("Keep hunting", 1.5)
    p.alive("map from pause")

    p.step("Pause and settings from the pause menu")
    tap("pause", 1.5)
    p.shot("paused")
    if p.tap("Settings", 1.5):
        p.shot("settings-from-pause")
        p.tap("Back", 1.5)
    p.tap("Keep hunting", 1.5)
    p.alive("pause")

    p.step("Leaving mid-hunt (Home) and coming back: it should be paused")
    p.key("HOME", 3)
    start()
    time.sleep(3)
    p.shot("back-after-home")
    if not p.tap("Keep hunting", 1.5):
        p.log("  !! the hunt wasn't paused after coming back")
    p.alive("home and back")

    p.step("Hunting on")
    hunt(60, "hunt-more")
    p.alive("hunting on")

    p.step("Out into the land: back through camp and the castle gate")
    p.sh(f"dumpsys gfxinfo {PKG} reset")
    for k in range(5):
        walk(3000, 0, 1)
        p.shot(f"outside-{k + 1}")
    p.frames("out in the land")
    p.alive("out in the land")

    p.step("Abandoning the quest")
    tap("pause", 1.5)
    if p.tap("Abandon the quest", 1.5):
        p.tap("Abandon", 3)
    p.shot("camp-again")
    p.key("BACK", 2)
    p.shot("title-again")
    p.alive("abandoning")


try:
    main()
except p.PhoneGone:
    p.crashes.append("the virtual phone stopped")
except Exception as e:
    p.log(f"!! the check stopped early: {e!r}")
finally:
    p.finish()
sys.exit(1 if p.crashes else 0)
