package com.wanderstar.app

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * A fuel cab, called when you've run dry out in space. A few seconds after the call it drops out of hyperspace
 * some kilometres off, then comes in slowly to hold alongside your starboard side (about ten seconds after
 * the call). It runs a hose across to your ship, fills you up over half a minute, reels the hose back in, turns away
 * and jumps out.
 *
 * Positions are absolute (the same space as the ship's); the cab keeps station on you even if you drift.
 */
class FuelCab {
    enum class Phase { CALLED, INBOUND, HOOKING, FILLING, UNHOOKING, LEAVING, GONE }

    var phase = Phase.CALLED; private set
    /** Seconds since the call, and since this phase began. */
    var since = 0.0; private set
    var t = 0.0; private set
    val pos = V3()
    val frame = Frame()
    val vel = V3()
    /** How far the hose is run out (0 stowed .. 1 plugged in to your ship). */
    var hose = 0.0; private set
    /** How hard the engines are burning (for their glow), 0..1. */
    var thrust = 0.0; private set
    /** The hyperspace flash: seconds since it (large: none), where, and which way the cab was going. */
    var flashAge = 99.0; private set
    val flashAt = V3()
    val flashDir = V3()
    /** Seen at all (between dropping out of hyperspace and jumping away). */
    val shown get() = phase == Phase.INBOUND || phase == Phase.HOOKING || phase == Phase.FILLING || phase == Phase.UNHOOKING ||
        (phase == Phase.LEAVING && t < JUMP)
    /** Holding alongside with the hose out: your ship must hold still. */
    val holding get() = phase == Phase.HOOKING || phase == Phase.FILLING || phase == Phase.UNHOOKING
    /** Seconds until it's alongside (0 once it is). */
    val eta get() = max(0.0, ARRIVE - since)
    /** How far through the fill (0..1). */
    val fill get() = when (phase) { Phase.FILLING -> min(1.0, t / FILL); Phase.UNHOOKING, Phase.LEAVING, Phase.GONE -> 1.0; else -> 0.0 }

    private val from = V3()
    private val hold = V3()
    private val last = V3()
    private var started = false

    /** Where it holds: off your starboard side and a little above, facing the way you face. */
    private fun holdPoint(shipPos: V3, shipFrame: Frame, out: V3): V3 =
        out.set(shipPos).add(shipFrame.right, SIDE).add(shipFrame.up, RISE)

    /**
     * One step. Returns what happened this step, if anything: "drop" (out of hyperspace), "alongside", "connected",
     * "full", "stowed", "jump" (gone into hyperspace), "gone".
     */
    fun step(dt: Double, shipPos: V3, shipFrame: Frame): String? {
        since += dt; t += dt
        flashAge += dt
        last.set(pos)
        holdPoint(shipPos, shipFrame, hold)
        var ev: String? = null
        when (phase) {
            Phase.CALLED -> if (since >= DROP) {
                // Out of hyperspace ahead and off to starboard, where you can see it, kilometres off
                from.set(shipFrame.fwd).scale(0.9).add(shipFrame.right, 0.32).add(shipFrame.up, 0.1).norm().scale(DROP_DIST)
                pos.set(hold).add(from, 1.0)
                last.set(pos)
                flashAge = 0.0; flashAt.set(pos); flashDir.set(from).norm().scale(-1.0)
                go(Phase.INBOUND); ev = "drop"
            }
            Phase.INBOUND -> {
                // In fast from the jump, easing off as it closes (the whole way taking until [ARRIVE])
                val u = ((since - DROP) / (ARRIVE - DROP)).coerceIn(0.0, 1.0)
                val e = 1 - (1 - u).pow(2.4)
                pos.set(hold).add(from, 1 - e)
                // Nose along its path, turning to lie alongside you at the end
                val d = V3(-from.x, -from.y, -from.z).norm()
                val k = smooth(0.72, 1.0, u)
                val f = V3(d.x + (shipFrame.fwd.x - d.x) * k, d.y + (shipFrame.fwd.y - d.y) * k, d.z + (shipFrame.fwd.z - d.z) * k)
                if (f.len() > 1e-3) frame.look(f.norm(), shipFrame.up)
                thrust = 0.35 + 0.65 * (1 - u)
                if (u >= 1.0) { go(Phase.HOOKING); ev = "alongside" }
            }
            Phase.HOOKING -> {
                sitAlongside(shipFrame)
                hose = smooth(0.0, 1.0, t / HOOK)
                if (t >= HOOK) { hose = 1.0; go(Phase.FILLING); ev = "connected" }
            }
            Phase.FILLING -> {
                sitAlongside(shipFrame)
                if (t >= FILL) { go(Phase.UNHOOKING); ev = "full" }
            }
            Phase.UNHOOKING -> {
                sitAlongside(shipFrame)
                hose = 1 - smooth(0.0, 1.0, t / UNHOOK)
                if (t >= UNHOOK) { hose = 0.0; go(Phase.LEAVING); ev = "stowed" }
            }
            Phase.LEAVING -> {
                if (!started) { started = true; from.set(shipFrame.right).scale(0.75).add(shipFrame.fwd, 0.55).add(shipFrame.up, 0.35).norm() }
                // Peel away from you, then light out
                val k = smooth(0.0, 1.0, t / 2.5)
                val f = V3(shipFrame.fwd.x + (from.x - shipFrame.fwd.x) * k, shipFrame.fwd.y + (from.y - shipFrame.fwd.y) * k, shipFrame.fwd.z + (from.z - shipFrame.fwd.z) * k)
                if (f.len() > 1e-3) frame.look(f.norm(), shipFrame.up)
                val sp = if (t < JUMP) 4.0 + 60.0 * t * t / JUMP else 20000.0
                pos.add(frame.fwd, sp * dt)
                thrust = min(1.0, 0.3 + t / JUMP)
                if (t >= JUMP && flashAge > 50) { flashAge = 0.0; flashAt.set(pos); flashDir.set(frame.fwd); ev = "jump" }
                if (t >= JUMP + 1.5) { go(Phase.GONE); ev = "gone" }
            }
            Phase.GONE -> {}
        }
        if (dt > 0) vel.set((pos.x - last.x) / dt, (pos.y - last.y) / dt, (pos.z - last.z) / dt)
        return ev
    }

    private fun sitAlongside(shipFrame: Frame) {
        pos.set(hold); frame.set(shipFrame); thrust = 0.15
    }

    private fun go(p: Phase) { phase = p; t = 0.0 }

    /** Where the hose leaves the cab, and where it plugs in to your ship (absolute positions). */
    fun nozzle(out: V3): V3 = model(pos, frame, NOZZLE, out)
    fun port(shipPos: V3, shipFrame: Frame, out: V3): V3 = model(shipPos, shipFrame, PORT, out)

    companion object {
        /** Seconds from the call until it drops out of hyperspace, and until it's alongside. */
        const val DROP = 2.0
        /** (ten seconds from when it drops out of hyperspace and you see it, to alongside) */
        const val ARRIVE = DROP + 10.0
        /** Seconds to run the hose out, to fill you up, to reel it in, and from peeling away to the jump. */
        const val HOOK = 3.5
        const val FILL = 30.0
        const val UNHOOK = 3.0
        const val JUMP = 4.0
        /** Metres off it drops out of hyperspace. */
        const val DROP_DIST = 2500.0
        /** Where it holds: metres off your starboard side, and up. */
        const val SIDE = 24.0
        const val RISE = 2.0
        /** The hose's ends in model space (x is port, y up, z forward): on the cab's port side, on your starboard side. */
        val NOZZLE = doubleArrayOf(6.1, 0.2, 0.8)
        val PORT = doubleArrayOf(-1.2, 0.25, -1.0)

        /** The cab's engine exhausts (model space), pointing back along -z. */
        val ENGINES = arrayOf(doubleArrayOf(4.0, -0.4, -10.0), doubleArrayOf(-4.0, -0.4, -10.0))

        /**
         * A point [u] (0 at the cab .. 1 at its head) along the hose from [a] (the cab's nozzle) toward [b] (your
         * ship's port), run out [run] of the way, sagging a little below the line between them ([down]: which way's down).
         */
        fun hosePoint(a: V3, b: V3, down: V3, run: Double, u: Double, out: V3): V3 {
            val k = u * run
            val len = a.dist(b)
            val sag = kotlin.math.sin(Math.PI * u) * (0.6 + len * 0.09) * run
            return out.set(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k, a.z + (b.z - a.z) * k).add(down, sag)
        }

        fun model(at: V3, f: Frame, m: DoubleArray, out: V3): V3 =
            out.set(at).add(f.right, -m[0]).add(f.up, m[1]).add(f.fwd, m[2])

        private fun smooth(a: Double, b: Double, x: Double): Double {
            val k = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
            return k * k * (3 - 2 * k)
        }
    }
}
