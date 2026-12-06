#!/usr/bin/env python3
"""
Wildmark: every field of HudState that the touch overlay (HudView) reads as s.<field> must be copied across in
HudView.copy(), or the screen shows its default (0, false) forever. Fails the build if one is missed.
"""
import glob
import os
import re
import sys

src = os.path.join(os.path.dirname(__file__), "..", "..", "hunt-app", "app", "src", "main", "java", "com", "wildmark", "app")
files = {os.path.basename(p): open(p, encoding="utf-8").read() for p in glob.glob(os.path.join(src, "*.kt"))}

state = None
for text in files.values():
    m = re.search(r"\nclass HudState \{", text)
    if m:
        end = re.search(r"\n\}\n", text[m.end():])
        state = text[m.end(): m.end() + (end.start() if end else len(text))]
        break
if state is None:
    sys.exit("hud_fields_check: no HudState class found")
fields = set(re.findall(r"(?:var|val) (\w+)", state))

view = files.get("HudView.kt", "")
i = view.find("private fun copy(h: HudState)")
if i < 0:
    sys.exit("hud_fields_check: no HudView.copy() found")
j = view.find("\n    }\n", i)
copy = view[i:j]
copied = set(re.findall(r"\bs\.(\w+)", copy))
used = set(re.findall(r"\bs\.(\w+)", view)) & fields
missing = sorted(used - copied)
if missing:
    print("HudView reads these HudState fields but never copies them in copy():", ", ".join(missing))
    sys.exit(1)
print(f"hud_fields_check: all {len(used)} fields HudView reads are copied")
