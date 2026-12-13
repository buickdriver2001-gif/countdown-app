package com.wanderstar.app

import kotlin.math.roundToInt

/** What there is to collect and sell, what stations pay for it, what ships and upgrades cost, and missions. */
object Trade {
    /** Something to collect: dug out of the ground ([crystal] false) or mined from crystal deposits. */
    class Res(val name: String, val value: Int, val crystal: Boolean, val color: FloatArray)

    val RES = arrayOf(
        Res("Carbon", 4, false, floatArrayOf(0.3f, 0.28f, 0.26f)),
        Res("Silica", 4, false, floatArrayOf(0.85f, 0.8f, 0.7f)),
        Res("Iron", 6, false, floatArrayOf(0.55f, 0.4f, 0.32f)),
        Res("Sulfur", 7, false, floatArrayOf(0.9f, 0.85f, 0.3f)),
        Res("Ice", 3, false, floatArrayOf(0.8f, 0.9f, 1f)),
        Res("Verdite", 26, true, floatArrayOf(0.25f, 1f, 0.45f)),
        Res("Pearlite", 30, true, floatArrayOf(0.75f, 0.95f, 1f)),
        Res("Sunstone", 28, true, floatArrayOf(1f, 0.68f, 0.2f)),
        Res("Frostglass", 32, true, floatArrayOf(0.45f, 0.75f, 1f)),
        Res("Emberite", 38, true, floatArrayOf(1f, 0.3f, 0.12f)),
        Res("Cobalt", 34, true, floatArrayOf(0.22f, 0.4f, 1f)),
        Res("Aurium", 72, true, floatArrayOf(1f, 0.85f, 0.35f)),
        Res("Venomite", 44, true, floatArrayOf(0.75f, 1f, 0.15f)),
    )

    /** What the terrain tool digs out of a world's ground. */
    fun soil(k: Kind) = when (k) {
        Kind.LUSH, Kind.OCEAN -> 0
        Kind.DESERT, Kind.EXOTIC -> 1
        Kind.BARREN -> 2
        Kind.VOLCANIC, Kind.TOXIC, Kind.SCORCHED -> 3
        Kind.FROZEN, Kind.GLACIAL -> 4
        Kind.MARSH -> 0
        Kind.FUNGAL -> 1
    }

    /** The crystal that grows on a world. */
    fun crystal(k: Kind) = when (k) {
        Kind.LUSH -> 5; Kind.OCEAN -> 6; Kind.DESERT -> 7; Kind.FROZEN -> 8
        Kind.VOLCANIC, Kind.SCORCHED -> 9; Kind.BARREN -> 10; Kind.EXOTIC, Kind.FUNGAL -> 11; Kind.TOXIC -> 12
        Kind.MARSH -> 5; Kind.GLACIAL -> 8
    }

    fun hash01(a: Long): Double {
        var z = a * -0x61c8864680b583ebL + 0x2545F4914F6CDD1DL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        z = z xor (z ushr 31)
        return (z ushr 11).toDouble() / (1L shl 53).toDouble()
    }

    /** How a system's station values [res] against its usual worth (0.65 to 1.55). */
    private fun factor(sys: Int, res: Int) = 0.65 + 0.9 * hash01(sys * 7919L + res * 104729L + 17)

    /** What the station in [sys] pays for one [res]. */
    fun sellPrice(sys: Int, res: Int) = (RES[res].value * factor(sys, res)).roundToInt().coerceAtLeast(1)

    /** What the station in [sys] charges for one [res]. */
    fun buyPrice(sys: Int, res: Int) = (RES[res].value * factor(sys, res) * 1.3).roundToInt() + 1

    /** The four things the station in [sys] has for sale: whatever's cheapest there. */
    fun forSale(sys: Int): List<Int> = RES.indices.sortedBy { factor(sys, it) }.take(4)

    fun stationName(sys: Int) = "${Galaxy.system(sys).name} Station"

    /** Price of each ship (by [ShipModel.DESIGNS] order) and how much each can carry. */
    val SHIP_PRICE = intArrayOf(0, 14000, 9000, 3500, 32000, 150000)
    val CARGO = intArrayOf(60, 90, 260, 110, 70, 45)

    /** Hyperdrive reach (light years) at each level, and the price of each. */
    val RANGE = floatArrayOf(60f, 90f, 130f, 180f)
    val RANGE_PRICE = intArrayOf(0, 5000, 15000, 40000)

    const val MAX_MISSIONS = 3

    /** A job: bring things to a station, land on a world, or carry a parcel to another system's station. */
    class Mission(val kind: Int, val sys: Int, val target: Int, val res: Int, val qty: Int, val reward: Int) {
        val title get() = when (kind) {
            GATHER -> "Bring $qty ${RES[res].name}"
            SURVEY -> "Survey ${Galaxy.system(sys).planets.firstOrNull { it.index == target }?.name ?: "a world"}"
            HUNT -> "Find the mysterious space creature"
            else -> "Parcel for ${Galaxy.system(sys).name}"
        }
        val detail get() = when (kind) {
            GATHER -> "Hand them in at ${stationName(sys)}. ${RES[res].name} is ${if (RES[res].crystal) "mined from glowing crystal deposits" else "dug from the ground with the terrain tool"}" +
                (Galaxy.system(sys).planets.firstOrNull { if (RES[res].crystal) crystal(it.kind) == res else soil(it.kind) == res }?.let { " on worlds like ${it.name}." } ?: ".")
            SURVEY -> "Land anywhere on it, in the ${Galaxy.system(sys).name} system."
            HUNT -> "It is not marked on the map. Search systems you can reach in one jump. It swims past the outer worlds, and it will not attack you. Fly up close to finish the hunt."
            else -> "Dock at ${stationName(sys)} with it (it's in reach of your hyperdrive)."
        }
        fun write() = "$kind,$sys,$target,$res,$qty,$reward"

        companion object {
            const val GATHER = 0
            const val SURVEY = 1
            const val COURIER = 2
            const val HUNT = 3
            fun read(t: String): Mission? {
                val p = t.split(',').map { it.toIntOrNull() ?: return null }
                if (p.size != 6 || p[0] !in 0..3 || p[1] !in 0 until Galaxy.COUNT || p[3] !in RES.indices) return null
                return Mission(p[0], p[1], p[2], p[3], p[4], p[5])
            }
        }
    }

    /** The jobs on offer at the station in [sys] (they change each time one's taken or done: [round]). */
    fun offers(sys: Int, round: Int): List<Mission> {
        val rng = Rng(sys * 1_000_003L + round * 7_919L + 99)
        val s = Galaxy.system(sys)
        val out = ArrayList<Mission>()
        val kinds = intArrayOf(Mission.GATHER, Mission.SURVEY, Mission.COURIER)
        for (k in kinds) {
            when (k) {
                Mission.GATHER -> {
                    val p = s.planets[rng.int(s.planets.size)]
                    val crystalJob = rng.f() < 0.6f
                    val res = if (crystalJob) crystal(p.kind) else soil(p.kind)
                    val qty = if (crystalJob) 10 + rng.int(4) * 5 else 20 + rng.int(5) * 5
                    val reward = ((qty * RES[res].value * (1.9 + rng.f())) / 10).roundToInt() * 10
                    out.add(Mission(k, sys, 0, res, qty, reward))
                }
                Mission.SURVEY -> {
                    val p = s.planets[rng.int(s.planets.size)]
                    out.add(Mission(k, sys, p.index, 0, 0, 400 + rng.int(9) * 100))
                }
                else -> {
                    val near = Galaxy.inReach(sys, RANGE[0]).filter { it != sys }
                    if (near.isEmpty()) continue
                    val to = near[rng.int(near.size)]
                    val reward = ((900 + Galaxy.distance(sys, to) * 14 + rng.int(6) * 100) / 50).roundToInt() * 50
                    out.add(Mission(k, to, 0, 0, 0, reward))
                }
            }
        }
        return out
    }
}
