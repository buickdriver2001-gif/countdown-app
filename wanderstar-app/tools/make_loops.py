#!/usr/bin/env python3
"""Makes Wanderstar's seamless sound loops (assets/sfx/loops/*.pcm: raw 16-bit mono at 22050 Hz, little-endian) from
CC0 recordings: a steady middle stretch of each, its end crossfaded (equal power) into its start so it loops without a
click, levelled to the same loudness. Needs ffmpeg.

usage: make_loops.py src_dir out_dir
"""
import subprocess, sys, os
import numpy as np

SR = 22050
# name in the game: (recording, where the stretch starts and ends in seconds, crossfade seconds)
LOOPS = {
    "engine_low": ("spaceEngineLow_004.ogg", 0.4, 4.6, 0.6),
    "engine_high": ("spaceEngine_001.ogg", 0.4, 4.6, 0.6),
    "jet": ("thrusterFire_001.ogg", 0.4, 4.6, 0.5),
    "pulse": ("engineCircular_001.ogg", 0.4, 4.6, 0.5),
}
LEVEL = 0.25    # loudness (RMS) of every loop


def load(path):
    raw = subprocess.run(["ffmpeg", "-v", "quiet", "-i", path, "-ac", "1", "-ar", str(SR), "-f", "s16le", "-"],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.int16).astype(np.float64) / 32768.0


def make(x, a, b, fade):
    a = int(a * SR); b = int(b * SR); f = int(fade * SR)
    seg = x[a:b]
    n = len(seg) - f
    y = seg[f:].copy()                                    # n samples: plays seg[f..end]
    t = np.linspace(0.0, 1.0, f, endpoint=False)
    # the last f samples blend from the stretch's end into its start, so y wraps straight back onto seg[f]
    y[n - f:] = seg[len(seg) - f:] * np.cos(t * np.pi / 2) + seg[:f] * np.sin(t * np.pi / 2)
    y -= y.mean()
    # (as loud as LEVEL, unless its peaks would clip first)
    y *= min(LEVEL / max(np.sqrt(np.mean(y * y)), 1e-9), 0.92 / max(np.abs(y).max(), 1e-9))
    return y


def seam(y):
    """How big the jump across the loop point is, against the usual step between samples (about 1 is seamless)."""
    steps = np.abs(np.diff(y))
    return abs(y[0] - y[-1]) / (np.mean(steps) + 1e-12)


if __name__ == "__main__":
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    for name, (f, a, b, fade) in LOOPS.items():
        y = make(load(os.path.join(src, f)), a, b, fade)
        (np.round(y * 32767).astype("<i2")).tofile(os.path.join(out, name + ".pcm"))
        print("%-12s %s  %.2f s  seam %.2f  peak %.2f  rms %.3f" % (name, f, len(y) / SR, seam(y), np.abs(y).max(), np.sqrt(np.mean(y * y))))
