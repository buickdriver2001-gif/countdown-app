#!/usr/bin/env python3
"""
Plays Wildmark on the virtual phone like a person would (sideways): the menus and arranging the buttons; the camp
(tent, item box, upgrades, the grill, the trader, the courier cat, the challenge board, the training yard, the forge,
the quest board); then a hunt with thumbs on the stick and the buttons: into the tent mid-hunt, out of camp toward
the monster, turning the camera, attacking, rolling, countering, the grappling line, drinking a potion; pausing,
leaving and coming back, and returning to camp. Screenshots along the way, and a check for crashes after every step.

    python3 hunt_check.py Wildmark.apk OUT_DIR
"""
import random
import sys
import time

import phone as p

PKG = "com.wildmark.app"


def start():
    p.sh(f"am start -W -n {PKG}/.MainActivity")


# How big the buttons are to begin with (HudView's ControlLayout.DEFAULT_SCALE)
SCALE = 0.8
# How far in from the left edge the controls start (a notch can push them in); measured in Settings
LEFT = 0


def button(name):
    """Where a hunt button is drawn (the same layout as HudView, at its starting size)."""
    W, H, D, k = p.W, p.H, p.D, SCALE
    if name == "pause":
        return (W - 32 * D, 30 * D)
    dx, dy = {
        "attack": (92, 90), "spirit": (210, 66), "roll": (86, 206), "counter": (192, 172),
        "potion": (300, 112), "lock": (172, 262), "grapple": (292, 208),
    }[name]
    return (W - dx * k * D, H - dy * k * D)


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
        elif r < 0.95:
            tap("grapple")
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
    global LEFT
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

    p.step("How to play, Settings, arranging the buttons")
    if p.tap("How to play", 1.5):
        p.shot("how-to-play")
        p.tap("Back", 1.5)
    if p.tap("Settings", 1.5):
        p.shot("settings")
        # The look: Classic, then back to Detailed (it changes at once)
        if p.tap("Classic", 2, scroll=True):
            p.shot("settings-classic")
            if not p.tap("Detailed", 2, scroll=True):
                p.log("  !! couldn't switch back to Detailed")
        if p.tap("Arrange buttons", 3, scroll=True):
            D = p.D
            time.sleep(1.5)
            p.shot("arrange-buttons")
            # Where the controls start on the screen (a notch can push them in from the left edge)
            hud = None
            for k in range(3):
                hud = p.find("Hunt controls")
                if hud:
                    break
                time.sleep(1.5)
            left = max(0, 2 * hud["x"] - p.W) if hud else 0
            if not hud:
                # (or from where the arranging panel's Reset is drawn)
                r = p.ocr_find("Reset")
                if r:
                    left = max(0, int(r["x"] - 233 * D))
            p.log(f"  controls start {left}px in from the left")
            LEFT = left
            # Drag ATTACK up and left, make them all bigger, then Reset and Done (the panel at the top left)
            ax, ay = button("attack")
            p.sh(f"input swipe {int(ax)} {int(ay)} {int(ax - 160 * D)} {int(ay - 60 * D)} 900")
            time.sleep(1.5)
            p.tap_xy(left + 250 * D, 78 * D, 1.5)
            p.shot("arrange-moved-and-bigger")
            p.tap_xy(left + 233 * D, 33 * D, 1.5)
            p.shot("arrange-reset")
            p.tap_xy(left + 310 * D, 33 * D, 2)
            # (still arranging? Back also finishes it)
            if p.ocr_find("Reset"):
                p.log("  !! Done didn't close the arranging (pressing Back)")
                p.key("BACK", 2)
        p.tap("Back", 1.5)
    p.alive("menus")

    p.step("Camp: the tent (equipment, item box, upgrades), the grill, the trader, the courier cat, the challenges")
    p.tap("Enter camp", 3)
    p.shot("camp")
    side = p.W * 0.2
    if p.tap("Tent", 2.5, scroll=True, scroll_x=side):
        p.shot("tent-equipment")
        if p.tap("Item box", 2.5):
            p.shot("tent-item-box")
        if p.tap("Upgrades", 2):
            p.shot("tent-upgrades")
        p.tap("Back", 2)
    if p.tap("Grill", 2.5, scroll=True, scroll_x=side):
        p.shot("grill")
        if p.tap("Hunter's skewers", 1.5, scroll=True, scroll_x=side):
            p.shot("grill-not-enough")
            p.tap("OK", 1.2)
        p.tap("Back", 2)
    if p.tap("Trader", 2.5, scroll=True, scroll_x=side):
        p.shot("trader")
        p.tap("Back", 2)
    if p.tap("Courier cat", 2.5, scroll=True, scroll_x=side):
        p.shot("courier-cat")
        p.tap("Back", 2)
    if p.tap("Challenges", 2.5, scroll=True, scroll_x=side):
        p.shot("challenges")
        p.tap("Back", 2)
    p.alive("camp corners")

    p.step("The training yard with the great sword: charged slashes, the guard, the grappling line")
    # Into the tent first to take up the great sword
    if p.tap("Tent", 2.5, scroll=True, scroll_x=side):
        if p.tap("Iron Greatblade", 1.5, scroll=True, scroll_x=side):
            p.shot("tent-great-sword")
        p.tap("Back", 2)
    if p.tap("Training yard", 3, scroll=True, scroll_x=side):
        time.sleep(2)
        p.shot("training-yard")
        # Hold ATTACK to charge (a long press), let go to strike; then hold the guard
        ax, ay = button("attack")
        p.sh(f"input swipe {int(ax)} {int(ay)} {int(ax)} {int(ay)} 1700")
        time.sleep(0.3)
        p.shot("training-charged-slash")
        for k in range(4):
            tap("attack", 0.6)
        cx, cy = button("counter")
        p.sh(f"input swipe {int(cx)} {int(cy)} {int(cx)} {int(cy)} 1200")
        tap("spirit", 1.0)
        tap("grapple", 1.0)
        p.shot("training-cuts")
        walk(1200, 0.5, -1)
        tap("grapple", 0.3)
        p.shot("training-grapple")
        time.sleep(1)
        tap("pause", 1.5)
        p.shot("training-paused")
        if not p.tap("Leave the training yard", 3):
            p.key("BACK", 2)
    p.alive("training yard")
    if p.tap("Forge", 3, scroll=True, scroll_x=side):
        p.shot("forge")
        # (the forge opens on the weapon type in hand: pick the long swords)
        p.tap("Long Sword", 1.5)
        p.tap("Palethunder Longblade", 1.5, scroll=True, scroll_x=side, tries=14)
        p.shot("forge-not-enough")
        p.tap("Back", 2)
    p.alive("camp")
    # Out on the hunt with the bow this time (arrows in flight)
    if p.tap("Tent", 2.5, scroll=True, scroll_x=side):
        p.tap("Hunter's Bow", 1.5, scroll=True, scroll_x=side, tries=14)
        p.shot("tent-bow")
        p.tap("Back", 2)
    if p.tap("Quest board", 2.5, scroll=True, scroll_x=side):
        p.shot("quest-board")

    p.step("The hunt: into the tent, then out of camp toward the monster")
    # (Depart is under the list of quests: scroll down to it)
    if not p.tap("Depart", 3, scroll=True, scroll_x=side):
        p.tap("Enter camp", 3)
        p.tap("Quest board", 2.5, scroll=True, scroll_x=side)
        p.tap("Depart", 3, scroll=True, scroll_x=side)
    p.shot("hunt-start")
    # Over to the tent (behind and to the left of where you start), then TENT
    walk(900, 0.48, 0.88)
    time.sleep(0.6)
    p.shot("by-the-tent")
    p.tap_xy(LEFT + 90 * p.D, p.H - 211 * p.D, 2)
    if p.wait_for("Rest", 10):
        p.shot("tent-mid-hunt")
        p.tap("Rest", 1.2)
        p.tap("Rest a while", 1.2)
        p.shot("rested")
        p.tap("Back", 2)
    else:
        p.log("  (the TENT button wasn't reached this time)")
    # (never walk on with a panel left open over the hunt)
    if p.find("Back"):
        p.tap("Back", 2)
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

    p.step("Pause and settings from the pause menu; switching the look mid-hunt")
    tap("pause", 1.5)
    p.shot("paused")
    if p.tap("Settings", 1.5):
        p.shot("settings-from-pause")
        p.tap("Back", 1.5)
    if p.tap("Switch the look", 1.5):
        p.tap("Keep hunting", 2.5)
        p.shot("hunt-classic")
        tap("pause", 1.5)
        if not p.tap("Switch the look", 1.5):
            p.log("  !! couldn't switch back to Detailed")
        p.tap("Keep hunting", 2.5)
        p.shot("hunt-detailed")
    else:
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

    p.step("Returning to camp from the field (keeping what was carved)")
    tap("pause", 1.5)
    if p.tap("Return to camp", 1.5):
        p.tap("Return", 3)
        p.shot("back-at-camp-results")
        p.tap("Return to camp", 3)
    p.shot("camp-again")
    p.key("BACK", 2)
    p.shot("title-again")
    p.alive("returning to camp")


try:
    main()
except p.PhoneGone:
    p.crashes.append("the virtual phone stopped")
except Exception as e:
    p.log(f"!! the check stopped early: {e!r}")
finally:
    p.finish()
sys.exit(1 if p.crashes else 0)
