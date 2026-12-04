#!/usr/bin/env python3
"""
Plays Steelwind on the virtual phone like a person would (sideways): the menus, every training lesson, a fight
against Ren with thumbs on the stick and the buttons (until one of them falls, or a few minutes), pausing,
leaving and coming back, and quitting. Screenshots along the way, and a check for crashes after every step.

    python3 steelwind_check.py Steelwind.apk OUT_DIR
"""
import random
import sys
import time

import phone as p

PKG = "com.steelwind.app"


def start():
    p.sh(f"am start -W -n {PKG}/.MainActivity")


def button(name):
    """Where a fight button is drawn (the same layout as the game's Controls)."""
    W, H, D = p.W, p.H, p.D
    return {
        "attack": (W - 186 * D, H - 60 * D),
        "guard": (W - 80 * D, H - 78 * D),
        "dodge": (W - 64 * D, H - 186 * D),
        "jump": (W - 162 * D, H - 160 * D),
        "heal": (52 * D, H - 196 * D),
        "pause": (W - 32 * D, 30 * D),
    }[name]


def tap(name, wait=0.15):
    x, y = button(name)
    p.tap_xy(x, y, wait)


def fight(seconds, label, look_for=None):
    """Thumbs on the stick and the buttons for [seconds] (stops early when [look_for] shows up)."""
    t0 = time.time()
    last_shot = last_look = t0
    while time.time() - t0 < seconds:
        r = random.random()
        if r < 0.3:
            # The stick: a drag on the left side (well away from the screen's edge)
            x0 = int(130 * p.D)
            y0 = int(p.H - 100 * p.D)
            dx = random.choice([-1, 1]) * int(random.uniform(30, 60) * p.D)
            p.sh(f"input swipe {x0} {y0} {x0 + dx} {y0} {random.randint(300, 800)}")
        elif r < 0.55:
            tap("guard")
        elif r < 0.8:
            tap("attack")
        elif r < 0.88:
            tap("dodge")
        elif r < 0.95:
            tap("jump")
        else:
            tap("heal")
        now = time.time()
        if now - last_shot > 10:
            p.shot(f"{label}-{int(now - t0)}s")
            last_shot = now
        # (Often enough that a fight that ends early is noticed before random thumbs reach the menu's buttons)
        if now - last_look > (5 if look_for else 20):
            last_look = now
            p.alive(label)
            if look_for and p.ocr_find(look_for):
                return True
            # Fallen: the choice to rise again (once a fight) or give up, shown while the view closes in
            if look_for and p.ocr_find("REVIVE"):
                p.shot(f"{label}-fallen")
                time.sleep(1.5)
                p.shot(f"{label}-fallen-closer")
                p.tap("REVIVE", 3)
                p.shot(f"{label}-revived")
                p.alive("reviving")
    return bool(look_for and p.ocr_find(look_for))


def main():
    p.step("Setting up")
    p.setup(sys.argv[1], PKG, sys.argv[2])

    p.step("First start (the game turns the screen sideways)")
    start()
    time.sleep(7)
    p.screen_size()
    p.log(f"  showing at {p.W}x{p.H}")
    p.shot("title")
    p.alive("first start")

    p.step("How to play, Settings")
    if p.tap("How to play", 1.5):
        p.shot("how-to-play")
        p.tap("Back", 1.5)
    if p.tap("Settings", 1.5):
        p.shot("settings")
        p.tap("Back", 1.5)
    p.alive("menus")

    p.step("Watch it done: a master plays the fight, explaining as it goes")
    # (The screen reader can miss these words over the lantern drawn behind them: then it's the button under
    # Training, one button's step further down than Training is from Fight Ren)
    watching = p.tap("Watch it done", 4)
    if not watching:
        f, tr = p.find("Fight Ren"), p.find("Training")
        if f and tr:
            p.log("  (tapping the button under Training)")
            p.tap_xy(tr["x"], tr["y"] + (tr["y"] - f["y"]), 4)
            watching = True
    if watching:
        for k in range(6):
            time.sleep(6)
            p.shot(f"watch-{(k + 1) * 6}s")
        p.alive("watching")
        tap("pause", 1.5)
        p.shot("watch-paused")
        if p.tap("Quit to title", 1.5):
            p.tap("Leave", 3)
        p.alive("leaving the demonstration")

    p.step("Training: each lesson, then skipping to the next")
    if p.tap("Training", 4):
        p.shot("lesson-1")
        fight(15, "lesson-1")
        for lesson in range(2, 7):
            tap("pause", 1.5)
            p.shot(f"paused-in-lesson-{lesson - 1}")
            if not p.tap("Skip this lesson", 3):
                break
            p.shot(f"lesson-{lesson}" if lesson <= 5 else "training-done")
            if lesson <= 5:
                fight(6, f"lesson-{lesson}")
        p.alive("training")

    p.step("The fight")
    if not p.tap("Fight Ren", 4):
        p.key("BACK", 1.5)
        p.tap("Fight Ren", 4)
    # The opening scene (the first tap of the fight below skips the rest of it)
    time.sleep(2.5)
    p.shot("opening-scene-wanderer")
    time.sleep(3.5)
    p.shot("opening-scene-ren")
    p.sh(f"dumpsys gfxinfo {PKG} reset")
    p.shot("fight-start")
    fight(25, "fight")
    p.frames("the first 25 s of the fight")

    p.step("Pause, Settings from the pause menu, and back")
    tap("pause", 1.5)
    p.shot("paused")
    if p.tap("Settings", 1.5):
        p.tap("Back", 1.5)
    p.tap("Keep going", 1.5)
    p.alive("pause")

    p.step("The practice room: Ren uses only the move chosen (Stormfall), then back to a real fight")
    tap("pause", 1.5)
    if p.tap("Practice a move", 2):
        p.shot("practice-list")
        if p.tap("Stormfall", 2, scroll=True):
            for k in range(4):
                time.sleep(1.5)
                p.shot(f"practice-stormfall-{k + 1}")
            # (GUARD held down through a landing)
            gx, gy = button("guard")
            p.sh(f"input swipe {int(gx)} {int(gy)} {int(gx)} {int(gy)} 4500")
            p.shot("practice-stormfall-after-holding")
        tap("pause", 1.5)
        p.shot("practice-paused")
        if p.tap("Fight Ren", 1.5):
            p.tap("Fight", 3)
    p.alive("practice")

    p.step("Leaving mid-fight (Home) and coming back: it should be paused")
    p.key("HOME", 3)
    start()
    time.sleep(3)
    p.shot("back-after-home")
    if not p.tap("Keep going", 1.5):
        p.log("  !! the fight wasn't paused after coming back")
    p.alive("home and back")

    p.step("Fighting on until one of them falls (up to 4 minutes)")
    over = fight(240, "fight", look_for="Fight again")
    p.frames("the rest of the fight")
    p.shot("result" if over else "still-fighting")
    p.alive("the fight")

    p.step("Quitting")
    if over:
        p.tap("Title screen", 3)
    else:
        tap("pause", 1.5)
        if p.tap("Quit to title", 1.5):
            p.tap("Leave", 3)
    p.shot("title-again")
    p.key("BACK", 2)
    p.alive("quitting")


try:
    main()
except p.PhoneGone:
    p.crashes.append("the virtual phone stopped")
except Exception as e:
    p.log(f"!! the check stopped early: {e!r}")
finally:
    p.finish()
sys.exit(1 if p.crashes else 0)
