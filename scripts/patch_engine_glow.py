from pathlib import Path

p = Path("wanderstar-app/app/src/main/java/com/wanderstar/app/Effects.kt")
t = p.read_text()
pairs = [
    (
        "gc[2], k * 1.4f)",
        "gc[2], k * 1.15f)",
    ),
    (
        "0.6f + 0.4f * gc[0], 0.6f + 0.4f * gc[1], 0.6f + 0.4f * gc[2], k * 3f)",
        "0.25f + 0.75f * gc[0], 0.25f + 0.75f * gc[1], 0.25f + 0.75f * gc[2], k * 2.6f)",
    ),
    (
        "val core = (0.7f + 1.1f * s.engine + 1.4f * s.boost) * flick",
        "val core = (0.85f + 1.25f * s.engine + 1.5f * s.boost) * flick\n            val nr = ship.nozzleRadius(e)",
    ),
    (
        "puff(px + f.fwd.x * 0.2, py + f.fwd.y * 0.2, pz + f.fwd.z * 0.2, ship.nozzleRadius(e) * 1.05,",
        "puff(px + f.fwd.x * 0.15, py + f.fwd.y * 0.15, pz + f.fwd.z * 0.15, nr * 0.95,",
    ),
    (
        "0.55f + 0.45f * gc[0], 0.55f + 0.45f * gc[1], 0.55f + 0.45f * gc[2], core, 0f, 0f, GLOW)",
        "0.12f + 0.88f * gc[0], 0.12f + 0.88f * gc[1], 0.12f + 0.88f * gc[2], core, 0f, 0f, GLOW)\n            puff(px + f.fwd.x * 0.45, py + f.fwd.y * 0.45, pz + f.fwd.z * 0.45, nr * 0.7,\n                0.08f + 0.92f * gc[0], 0.08f + 0.92f * gc[1], 0.08f + 0.92f * gc[2], core * 0.65f, 0f, 0f, GLOW)",
    ),
]
for old, new in pairs:
    n = t.count(old)
    if n != 1:
        raise SystemExit(f"expected 1 occurrence, found {n}: {old[:60]}")
    t = t.replace(old, new, 1)
p.write_text(t)
print("patched exhaust glow")
