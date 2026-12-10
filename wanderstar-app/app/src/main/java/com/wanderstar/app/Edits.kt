package com.wanderstar.app

import kotlin.math.cos
import kotlin.math.sqrt

/**
 * The changes made to one planet's ground with the terrain tool: spheres dug out of it or built onto it, in
 * the order they were made, centres relative to the planet's middle (metres). Added to on the drawing thread
 * and read by the terrain builders on theirs, so each change replaces the lists the readers see rather than
 * altering them.
 */
class Edits(private val R: Double) {
    /** Changes close together, so most of the ground needs only one check to know none of them reach it. */
    class Group(val ux: Double, val uy: Double, val uz: Double, val reach: Double, val e: DoubleArray, val n: Int) {
        /** (cosine of [reach], the angle from the middle that any of its changes can reach) */
        val cosReach = cos(reach)
    }

    @Volatile var groups: Array<Group> = emptyArray(); private set
    /** Every change in order (x, y, z, radius, +1 built / -1 dug), for saving. */
    private var all = DoubleArray(64)
    var count = 0; private set
    /** Goes up with every change (to know when to save again). */
    var version = 0; private set

    val full get() = count >= MAX

    /** Adds a change; false if this world can't take any more. */
    fun add(x: Double, y: Double, z: Double, r: Double, build: Boolean): Boolean {
        if (full) return false
        val l = sqrt(x * x + y * y + z * z)
        if (l < 1.0) return false
        val ux = x / l; val uy = y / l; val uz = z / l
        val t = if (build) 1.0 else -1.0
        // Join the group whose middle is near enough, or start a new one
        val gs = groups
        var gi = -1
        val near = cos(GROUP / R)
        for (k in gs.indices) { val g = gs[k]; if (g.ux * ux + g.uy * uy + g.uz * uz > near) { gi = k; break } }
        val made = if (gi < 0) {
            val reach = (GROUP + MAX_RADIUS + TALUS + 1.0) / R
            Group(ux, uy, uz, reach, doubleArrayOf(x, y, z, r, t), 1)
        } else {
            val g = gs[gi]
            val e = g.e.copyOf((g.n + 1) * 5)
            val o = g.n * 5
            e[o] = x; e[o + 1] = y; e[o + 2] = z; e[o + 3] = r; e[o + 4] = t
            Group(g.ux, g.uy, g.uz, g.reach, e, g.n + 1)
        }
        val at = if (gi < 0) gs.size else gi
        val next = Array(if (gi < 0) gs.size + 1 else gs.size) { k -> if (k == at) made else gs[k] }
        if ((count + 1) * 5 > all.size) all = all.copyOf(all.size * 2)
        val o = count * 5
        all[o] = x; all[o + 1] = y; all[o + 2] = z; all[o + 3] = r; all[o + 4] = t
        count++; version++
        groups = next
        return true
    }

    /**
     * The ground's height [h] (metres above the base radius) toward unit (x, y, z), changed by every edit that
     * reaches it. A dug sphere takes the ground down to its floor, and anything left standing round it slumps
     * back at a steep slope (ground can't overhang); a built one raises the ground to its top, its sides
     * spreading down at a slope like a heap. So holes and heaps always meet the ground round them smoothly.
     */
    fun apply(x: Double, y: Double, z: Double, h0: Float): Float {
        var h = h0.toDouble()
        for (g in groups) {
            if (g.ux * x + g.uy * y + g.uz * z < g.cosReach) continue
            val e = g.e
            for (k in 0 until g.n) {
                val o = k * 5
                val cx = e[o]; val cy = e[o + 1]; val cz = e[o + 2]; val r = e[o + 3]
                val along = cx * x + cy * y + cz * z
                val perp2 = cx * cx + cy * cy + cz * cz - along * along
                val reach = r + TALUS
                if (perp2 >= reach * reach || along <= 0) continue
                val mid = along - R
                if (e[o + 4] < 0) {
                    val floor = if (perp2 < r * r) mid - sqrt(r * r - perp2) else mid + (sqrt(perp2) - r) * DIG_SLOPE
                    if (h > floor) h = floor
                } else {
                    val top = if (perp2 < r * r) mid + sqrt(r * r - perp2) else mid - (sqrt(perp2) - r) * BUILD_SLOPE
                    if (h < top) h = top
                }
            }
        }
        return h.toFloat()
    }

    /** True if any change may reach within [angle] radians of unit (x, y, z). */
    fun near(x: Double, y: Double, z: Double, angle: Double): Boolean {
        for (g in groups) {
            val d = (g.ux * x + g.uy * y + g.uz * z).coerceIn(-1.0, 1.0)
            if (kotlin.math.acos(d) < g.reach + angle) return true
        }
        return false
    }

    /** How much of a dug (below 0) or built (above 0) patch the direction (x, y, z) is in, for its colour. */
    fun mark(x: Double, y: Double, z: Double): Float {
        var m = 0f
        for (g in groups) {
            if (g.ux * x + g.uy * y + g.uz * z < g.cosReach) continue
            val e = g.e
            for (k in 0 until g.n) {
                val o = k * 5
                val cx = e[o]; val cy = e[o + 1]; val cz = e[o + 2]; val r = e[o + 3] * 1.1
                val along = cx * x + cy * y + cz * z
                val perp2 = cx * cx + cy * cy + cz * cz - along * along
                if (perp2 < r * r) m = if (e[o + 4] < 0) -1f else 1f
            }
        }
        return m
    }

    /** All the changes as text (for the save). */
    fun write(sb: StringBuilder) {
        for (k in 0 until count) {
            val o = k * 5
            for (i in 0..3) sb.append(' ').append(Math.round(all[o + i] * 100.0) / 100.0)
            sb.append(' ').append(if (all[o + 4] > 0) 'b' else 'd')
        }
    }

    /** Adds the changes in [p] (from [write]). */
    fun read(p: List<String>) {
        var i = 0
        while (i + 4 < p.size) {
            val x = p[i].toDoubleOrNull(); val y = p[i + 1].toDoubleOrNull(); val z = p[i + 2].toDoubleOrNull(); val r = p[i + 3].toDoubleOrNull()
            if (x != null && y != null && z != null && r != null && r > 0 && r <= MAX_RADIUS) add(x, y, z, r, p[i + 4] == "b")
            i += 5
        }
    }

    companion object {
        /** Most changes one world keeps. */
        const val MAX = 2500
        const val MAX_RADIUS = 3.0
        /** How far past a change's sphere its slopes can reach (metres). */
        const val TALUS = 4.5
        /** Steepness of the slopes round a hole and a heap (rise over run). */
        private const val DIG_SLOPE = 1.5
        private const val BUILD_SLOPE = 1.15
        /** Changes whose middles are within this many metres of a group's share it. */
        private const val GROUP = 14.0
        /** Ground built with detail coarser than this (metres) doesn't show the changes (they'd be lost in it). */
        const val DETAIL = 10f
    }
}
