#!/usr/bin/env python3
"""
Plays Wanderstar on the virtual phone like a person would (sideways): waking up landed on the first planet,
looking round the ship, getting out and walking, the jetpack, boarding, taking off and flying with the boost,
steering, the galaxy map, the pause menu (settings, how to play), and leaving and coming back. Screenshots
along the way and a check for crashes after every step. The virtual phone draws in software, so it's slow.

    python3 wanderstar_check.py Wanderstar.apk OUT_DIR
"""
import sys
import time

import phone as p

PKG = "com.wanderstar.app"


def start():
    p.sh(f"am start -W -n {PKG}/.MainActivity")


def spot(i):
    """Where HudView draws its i-th action button (0 the main one, bottom right)."""
    W, H, D = p.W, p.H, p.D
    return [(W - 62 * D, H - 70 * D), (W - 148 * D, H - 52 * D), (W - 70 * D, H - 158 * D), (W - 160 * D, H - 138 * D)][i]


def tap_spot(i, wait=2.0):
    x, y = spot(i)
    p.tap_xy(int(x), int(y), wait)


def hold_spot(i, ms):
    x, y = spot(i)
    p.sh(f"input swipe {int(x)} {int(y)} {int(x)} {int(y)} {ms}", timeout=ms // 1000 + 30)
    time.sleep(0.5)


def stick(ms, dx=0.0, dy=-1.0):
    """The left thumb: down on the left side, pushed in a direction and held."""
    x0, y0 = int(150 * p.D), int(p.H - 120 * p.D)
    p.sh(f"input swipe {x0} {y0} {x0 + int(dx * 55 * p.D)} {y0 + int(dy * 55 * p.D)} {ms}", timeout=ms // 1000 + 30)
    time.sleep(0.4)


def look(dx_dp, ms=700):
    """A drag on the right side of the screen to look round."""
    x0, y0 = int(p.W * 0.62), int(p.H * 0.45)
    p.sh(f"input swipe {x0} {y0} {x0 + int(dx_dp * p.D)} {y0} {ms}")
    time.sleep(0.6)


def main():
    apk, out = sys.argv[1], sys.argv[2]
    p.setup(apk, PKG, out)
    # (Android's one-time "Viewing full screen" box would otherwise sit over the game for the whole check)
    p.sh("settings put secure immersive_mode_confirmations confirmed")

    p.step("First start: landed on the home planet (the ground builds as it starts)")
    start()
    time.sleep(30)
    p.screen_size()
    p.log(f"  screen as the app shows it: {p.W}x{p.H}")
    p.shot("main-menu")
    time.sleep(8)
    p.shot("main-menu-later")
    # The emulator uses software rendering. Start at the lowest graphics preset so the
    # virtual phone can exercise menus and gameplay without its renderer starving Android.
    if p.tap("Settings", 3, scroll=True):
        p.shot("initial-settings")
        p.tap("Smooth", 2)
        p.tap("Back", 3, scroll=True)
    if not p.tap("Start", 3):
        p.tap("Continue", 3)
    time.sleep(6)
    p.shot("landed")
    p.alive("first start")

    p.step("Looking round the ship")
    look(-220)
    p.shot("orbit-1")
    look(260)
    p.shot("orbit-2")
    p.alive("looking round")

    p.step("Getting out and walking")
    tap_spot(1, 4)               # GET OUT
    p.shot("on-foot")
    stick(2500, 0, -1)           # forward
    p.shot("walked")
    look(-300)
    p.shot("looked-round")
    hold_spot(0, 1500)           # JETPACK
    p.shot("jetpack")
    time.sleep(3)
    look(300)
    stick(2500, 0, 1)            # back again, beside the ship
    p.shot("walked-back")
    tap_spot(2, 3)               # BOARD
    p.shot("boarded")
    p.alive("on foot")

    p.step("Taking off and flying")
    tap_spot(0, 6)               # TAKE OFF
    p.shot("taking-off")
    hold_spot(0, 5000)           # BOOST
    p.shot("boost")
    stick(3000, 0, 1)            # nose up
    p.shot("climbing")
    stick(2000, 1, 0)            # turn right
    p.shot("turning")
    p.sh(f"dumpsys gfxinfo {PKG} reset")
    hold_spot(0, 6000)
    p.frames("flying")
    p.shot("flying")
    p.alive("flying")

    p.step("The galaxy map")
    p.tap_xy(int(p.W - 78 * p.D), int(30 * p.D), 4)
    p.shot("map")
    p.tap_xy(int(p.W / 2 + 60 * p.D), int(p.H / 2 + 20 * p.D), 2)
    p.shot("map-star")
    p.tap_xy(int(p.W - 55 * p.D), int(32 * p.D), 3)     # Close
    p.shot("map-closed")
    p.alive("galaxy map")

    p.step("The pause menu: settings, how to play")
    p.tap_xy(int(p.W - 30 * p.D), int(30 * p.D), 3)
    p.shot("paused")
    if p.tap("Settings", 2, scroll=True):
        p.shot("settings")
        p.tap("Smooth", 2)
        p.shot("settings-smooth")
        p.tap("Stick on left", 2, scroll=True)                   # (scrolls the button into view; already chosen)
        if p.tap("Arrange buttons", 3):
            p.shot("arrange-buttons")
            p.tap_xy(int(p.W / 2 + 68 * p.D), int(83 * p.D), 3)     # DONE
            p.shot("arranged")
        p.tap("Back", 2, scroll=True)
    if p.tap("How to play", 2, scroll=True):
        p.shot("how-to-play")
        p.tap("Back", 2, scroll=True)
    p.tap("Carry on", 3)
    p.shot("carried-on")
    p.alive("pause menu")

    p.step("Leaving (Home) and coming back")
    p.key("HOME", 4)
    start()
    time.sleep(10)
    p.shot("back-again")
    p.tap("Carry on", 3)
    p.alive("coming back")

    # A real cold restart is important: progress must survive Android removing the process,
    # not just returning from the background with the old game still in memory.
    p.step("Saving progress and relaunching from a cold start")
    p.sh(f"am force-stop {PKG}")
    time.sleep(2)
    start()
    time.sleep(20)
    p.shot("cold-start-menu")
    if not p.tap("Continue", 5):
        p.crashes.append("saved game did not offer Continue after a cold restart")
        p.log("  !! saved game did not offer Continue after a cold restart")
    else:
        time.sleep(8)
        p.shot("loaded-after-restart")
    p.alive("cold restart and saved-game load")

    p.step("Flying on")
    p.sh(f"dumpsys gfxinfo {PKG} reset")
    hold_spot(0, 8000)
    p.frames("flying on")
    p.shot("flying-on")
    p.alive("flying on")


try:
    main()
except p.PhoneGone:
    p.crashes.append("the virtual phone stopped")
except Exception as e:
    p.log(f"!! the check stopped early: {e!r}")
finally:
    p.finish()
sys.exit(1 if p.crashes else 0)
