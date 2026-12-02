#!/usr/bin/env python3
"""
Plays Starwake on the virtual phone like a person would: the menus, a real run (flying around, bombing, pausing,
leaving and coming back) until the ship is destroyed, the Hangar, and quitting a run. Screenshots along the way,
and a check for crashes after every step.

    python3 starwake_check.py Starwake.apk OUT_DIR
"""
import random
import sys
import time

import phone as p

PKG = "com.starwake.app"


def start():
    p.sh(f"am start -W -n {PKG}/.MainActivity")


def fly(seconds, shots_every=12.0, bomb_every=20.0):
    """Steers around the lower half of the screen; bombs now and then. Stops early when the run is over."""
    t0 = time.time()
    last_shot = last_bomb = last_look = t0
    x, y = p.W // 2, int(p.H * 0.75)
    while time.time() - t0 < seconds:
        # (Kept well away from the side edges: on phones with swipe navigation, a swipe there is Android's Back)
        edge = int(60 * p.D)
        nx = min(p.W - edge, max(edge, x + random.randint(-p.W // 3, p.W // 3)))
        ny = min(p.H - 260, max(int(p.H * 0.45), y + random.randint(-p.H // 8, p.H // 8)))
        p.sh(f"input swipe {x} {y} {nx} {ny} {random.randint(250, 700)}")
        x, y = nx, ny
        now = time.time()
        if now - last_bomb > bomb_every:
            p.tap_xy(p.W - 52 * p.D, p.H - 52 * p.D, 0.3)
            last_bomb = now
        if now - last_shot > shots_every:
            p.shot(f"flying-{int(now - t0)}s")
            last_shot = now
        if now - last_look > 25:
            last_look = now
            p.alive("flying")
            if p.ocr_find("Play again"):
                return True
    return bool(p.ocr_find("Play again"))


def main():
    p.step("Setting up")
    p.setup(sys.argv[1], PKG, sys.argv[2])

    p.step("First start")
    start()
    time.sleep(6)
    p.shot("title")
    p.alive("first start")

    p.step("Settings")
    if p.tap("Settings", 1.5):
        p.shot("settings")
        p.tap("Screen shake and flashes", 1)
        p.shot("settings-effects-off")
        p.tap("Screen shake and flashes", 1)
        p.tap("Back", 1.5)
    p.alive("settings")

    p.step("How to play")
    if p.tap("How to play", 1.5):
        p.shot("how-to-play")
        p.sh(f"input swipe {p.W // 2} {int(p.H * 0.7)} {p.W // 2} {int(p.H * 0.25)} 400")
        time.sleep(1)
        p.shot("how-to-play-end")
        p.tap("Back", 1.5)
    p.alive("how to play")

    p.step("Hangar")
    if p.tap("Hangar", 1.5):
        p.shot("hangar")
        p.tap("Back", 1.5)
    p.alive("hangar")

    p.step("Playing")
    p.sh(f"dumpsys gfxinfo {PKG} reset")
    if not p.tap("Play", 3):
        p.tap_xy(p.W // 2, p.H * 0.62, 3)
    p.shot("run-start")
    fly(30)
    p.frames("first 30 s of a run")
    p.alive("30 s of play")

    p.step("Pausing (the pause button), Settings from the pause menu, then back to the game")
    p.tap_xy(p.W - 34 * p.D, 32 * p.D, 1.5)
    p.shot("paused")
    if p.tap("Settings", 1.5):
        p.shot("paused-settings")
        p.tap("Back", 1.5)
    p.tap("Keep playing", 1.5)
    p.alive("pause")

    p.step("Leaving mid-run (Home) and coming back: it should be paused, waiting")
    p.key("HOME", 3)
    start()
    time.sleep(3)
    p.shot("back-after-home")
    if not p.tap("Keep playing", 1.5):
        log_missing = "  !! the run wasn't paused after coming back"
        p.log(log_missing)
    p.alive("home and back")

    p.step("Playing until the ship is destroyed (up to 4 minutes)")
    over = fly(240)
    p.frames("the rest of the run")
    p.shot("game-over" if over else "still-flying")
    p.alive("the run")

    if over:
        p.step("After the run: the Hangar, then another go")
        if p.tap("Hangar", 1.5):
            p.shot("hangar-after-run")
            p.tap("Back", 1.5)
        p.tap("Play again", 3)
        fly(15)
        p.shot("second-run")
    p.step("Quitting a run from the pause menu")
    p.tap_xy(p.W - 34 * p.D, 32 * p.D, 1.5)
    if p.tap("Quit to title", 1.5):
        p.shot("quit-asked")
        p.tap("Quit", 2)
    p.shot("title-again")
    p.alive("quitting")

    p.step("Back closes the app from the title")
    p.key("BACK", 2)
    p.alive("back")


try:
    main()
except p.PhoneGone:
    p.crashes.append("the virtual phone stopped")
except Exception as e:
    p.log(f"!! the check stopped early: {e!r}")
finally:
    p.finish()
sys.exit(1 if p.crashes else 0)
