package com.palmline.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What the touch controls ask for (written on the screen's thread, read each step). */
class Input {
    @Volatile var mx = 0f           // the stick, -1..1 (right +)
    @Volatile var my = 0f           // (up +)
    @Volatile var run = false
    @Volatile var jump = false
    private var lookX = 0f; private var lookY = 0f
    @Synchronized fun addLook(dx: Float, dy: Float) { lookX += dx; lookY += dy }
    @Synchronized fun takeLook(out: FloatArray) { out[0] = lookX; out[1] = lookY; lookX = 0f; lookY = 0f }
}

/**
 * You, walking and running round the city: the stick moves you relative to the camera, you turn smoothly to face
 * the way you're going, bump against buildings, palms, lamps and cars, step up kerbs and jump. The camera follows
 * over your shoulder; drag to look round, and it pulls in rather than going through walls.
 */
class Game(val city: City) {
    val input = Input()
    val pos = V3(-215.0 + 74.0 * 3, 0.0, -170.0)
    var yaw = 0.0; private set
    var speed = 0.0; private set
    var air = 0.0; private set
    private var vy = 0.0
    private var onGround = true
    private val vel = V3()
    // The camera
    var camYaw = 0.0; private set
    var camPitch = 0.18; private set
    val cam = V3()
    val camFrame = Frame()
    var time = 0.0; private set
    private val look = FloatArray(2)
    private var camDist = 4.6

    fun step(dtIn: Double) {
        val dt = min(dtIn, 0.05)
        time += dt
        input.takeLook(look)
        camYaw -= look[0] * 0.0055
        camPitch = (camPitch + look[1] * 0.004).coerceIn(-0.45, 1.1)
        // Where the stick points, on the ground, as the camera sees it
        val fx = sin(camYaw); val fz = cos(camYaw)
        val rx = -fz; val rz = fx
        var wx = fx * input.my + rx * input.mx
        var wz = fz * input.my + rz * input.mx
        val push = sqrt(wx * wx + wz * wz).coerceAtMost(1.0)
        val top = if (input.run) RUN else WALK
        val want = push * top
        if (push > 0.05) { wx /= push.coerceAtLeast(1e-6); wz /= push.coerceAtLeast(1e-6) }
        // Speed up and slow down smoothly; turn to face the way you're going
        speed += (want - speed) * min(1.0, dt * (if (want > speed) 5.0 else 8.0))
        if (push > 0.05) {
            val target = atan2(wx, wz)
            var d = target - yaw
            while (d > PI) d -= 2 * PI; while (d < -PI) d += 2 * PI
            yaw += d * min(1.0, dt * 10.0)
        }
        vel.set(sin(yaw) * speed, 0.0, cos(yaw) * speed)
        pos.x += vel.x * dt; pos.z += vel.z * dt
        collide()
        // Up kerbs, jumping, falling back down
        val g = city.ground(pos.x, pos.z)
        if (input.jump && onGround) { vy = 4.6; onGround = false }
        input.jump = false
        if (!onGround) {
            vy -= 13.0 * dt
            pos.y += vy * dt
            if (pos.y <= g) { pos.y = g; onGround = true; vy = 0.0 }
        } else {
            pos.y += (g - pos.y) * min(1.0, dt * 18.0)
        }
        air += ((if (onGround) 0.0 else 1.0) - air) * min(1.0, dt * 10.0)
        followCamera(dt)
    }

    /** Keeps you out of everything solid (a circle pushed out of boxes), and on the beach. */
    private fun collide() {
        val r = 0.35
        for (s in city.solids) {
            if (pos.y > s.h - 0.3) continue
            val cx = pos.x.coerceIn(s.x0.toDouble(), s.x1.toDouble())
            val cz = pos.z.coerceIn(s.z0.toDouble(), s.z1.toDouble())
            val dx = pos.x - cx; val dz = pos.z - cz
            val d2 = dx * dx + dz * dz
            if (d2 >= r * r) continue
            if (d2 > 1e-9) {
                val d = sqrt(d2)
                pos.x = cx + dx / d * r; pos.z = cz + dz / d * r
            } else {
                // Inside: out the nearest side
                val l = pos.x - s.x0; val ri = s.x1 - pos.x; val b = pos.z - s.z0; val t = s.z1 - pos.z
                when (minOf(minOf(l, ri), minOf(b, t))) {
                    l -> pos.x = s.x0 - r; ri -> pos.x = s.x1 + r; b -> pos.z = s.z0 - r; else -> pos.z = s.z1 + r
                }
            }
        }
        val lim = City.BEACH - 2
        pos.x = pos.x.coerceIn(-lim, lim); pos.z = pos.z.coerceIn(-lim, lim)
    }

    private fun followCamera(dt: Double) {
        val head = V3(pos.x, pos.y + 1.55, pos.z)
        val cp = cos(camPitch)
        val back = V3(-sin(camYaw) * cp, sin(camPitch), -cos(camYaw) * cp)
        // Pull in rather than through a wall
        var want = 4.6
        for (s in city.solids) {
            val t = rayBox(head, back, s, want)
            if (t < want) want = max(0.8, t - 0.3)
        }
        camDist += (want - camDist) * min(1.0, dt * (if (want < camDist) 20.0 else 4.0))
        // A little to the right of your shoulder
        val side = V3(-cos(camYaw), 0.0, sin(camYaw))
        cam.set(head).add(back, camDist).add(side, 0.45)
        cam.y = max(cam.y, city.ground(cam.x, cam.z) + 0.3)
        val tgt = V3(head.x, head.y - 0.1, head.z).add(side, 0.45)
        camFrame.look(V3(tgt.x - cam.x, tgt.y - cam.y, tgt.z - cam.z).norm(), V3(0.0, 1.0, 0.0))
    }

    /** How far along a ray from [o] in [d] it meets box [s] (or [max] if it doesn't). */
    private fun rayBox(o: V3, d: V3, s: Solid, max: Double): Double {
        var t0 = 0.0; var t1 = max
        fun slab(o1: Double, d1: Double, a: Double, b: Double): Boolean {
            if (abs(d1) < 1e-9) return o1 in a..b
            var ta = (a - o1) / d1; var tb = (b - o1) / d1
            if (ta > tb) { val tmp = ta; ta = tb; tb = tmp }
            t0 = max(t0, ta); t1 = min(t1, tb)
            return t0 <= t1
        }
        if (!slab(o.x, d.x, s.x0.toDouble(), s.x1.toDouble())) return max
        if (!slab(o.y, d.y, -1.0, s.h.toDouble())) return max
        if (!slab(o.z, d.z, s.z0.toDouble(), s.z1.toDouble())) return max
        return t0
    }

    companion object {
        const val WALK = 1.9
        const val RUN = 6.2
    }
}
