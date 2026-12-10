package com.wanderstar.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The whole galaxy: [COUNT] star systems in a spiral disc, every one made the same way every time from the
 * galaxy's seed. Only a system's place, star and name are kept for all of them; its planets are made when asked.
 */
object Galaxy {
    const val SEED = 0x57A12F00DL
    const val COUNT = 12000
    /** How far a hyperdrive jump reaches, in light years. */
    const val JUMP_RANGE = 60f

    val x = FloatArray(COUNT); val y = FloatArray(COUNT); val z = FloatArray(COUNT)
    private val starKind = IntArray(COUNT)

    init {
        val r = Rng(SEED)
        for (i in 0 until COUNT) {
            // Four arms winding out from a bright core; most stars in the arms, some scattered between
            val core = r.chance(0.16f)
            val rad: Float
            val ang: Float
            if (core) {
                rad = (-ln(1f - r.f() * 0.98f) * 90f).coerceAtMost(420f)
                ang = r.f() * 2f * PI.toFloat()
            } else {
                rad = 120f + r.f().pow(0.8f) * 1300f
                val arm = r.int(4)
                val spread = (r.f() - 0.5f) * (0.9f - 0.35f * rad / 1400f) * (if (r.chance(0.25f)) 2.6f else 1f)
                ang = arm * (PI.toFloat() / 2f) + rad / 360f + spread
            }
            x[i] = cos(ang) * rad + (r.f() - 0.5f) * 40f
            z[i] = sin(ang) * rad + (r.f() - 0.5f) * 40f
            y[i] = (r.f() - 0.5f) * (if (core) 110f else 60f) * (1f - rad / 1800f)
            val k = r.f()
            starKind[i] = when {
                k < 0.36f -> STAR_YELLOW
                k < 0.58f -> STAR_ORANGE
                k < 0.76f -> STAR_RED
                k < 0.88f -> STAR_WHITE
                k < 0.96f -> STAR_BLUE
                else -> STAR_GREEN
            }
        }
    }

    const val STAR_YELLOW = 0; const val STAR_ORANGE = 1; const val STAR_RED = 2
    const val STAR_WHITE = 3; const val STAR_BLUE = 4; const val STAR_GREEN = 5
    val STAR_NAMES = arrayOf("Yellow star", "Orange star", "Red dwarf", "White star", "Blue giant", "Green star")
    private val STAR_COLORS = arrayOf(
        floatArrayOf(1f, 0.9f, 0.74f), floatArrayOf(1f, 0.74f, 0.48f), floatArrayOf(1f, 0.55f, 0.36f),
        floatArrayOf(0.96f, 0.97f, 1f), floatArrayOf(0.66f, 0.78f, 1f), floatArrayOf(0.62f, 1f, 0.72f)
    )

    fun starKind(i: Int) = starKind[i]
    fun starColor(i: Int): FloatArray = STAR_COLORS[starKind[i]]
    fun seedOf(i: Int) = Rng.mix(SEED, i.toLong() + 1)
    fun name(i: Int) = Names.system(seedOf(i))
    fun planetCount(i: Int): Int = Rng(seedOf(i)).let { 2 + it.int(5) }

    fun distance(a: Int, b: Int): Float {
        val dx = x[a] - x[b]; val dy = y[a] - y[b]; val dz = z[a] - z[b]
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /** The systems within reach of [from], nearest first (not [from] itself). */
    fun inReach(from: Int, range: Float = JUMP_RANGE): List<Int> {
        val out = ArrayList<Int>()
        for (i in 0 until COUNT) if (i != from && distance(from, i) <= range) out.add(i)
        out.sortBy { distance(from, it) }
        return out
    }

    private val cache = HashMap<Int, StarSystem>()

    @Synchronized
    fun system(i: Int): StarSystem = cache.getOrPut(i) { StarSystem(i) }.also {
        // Keep only a few systems' worth of planets in memory
        if (cache.size > 6) cache.keys.filter { k -> k != i }.take(cache.size - 6).forEach { k -> cache.remove(k) }
    }

    /** The first system with a lush, watery world to wake up on. */
    val home: Int by lazy {
        var found = 0
        for (i in 0 until COUNT) {
            if (starKind[i] != STAR_YELLOW) continue
            val s = StarSystem(i)
            if (s.planets.any { it.kind == Kind.LUSH && !it.moon }) { found = i; break }
        }
        found
    }

    /** Every planet and moon in the galaxy (counted once, the first time it's asked). */
    val worldCount: Int by lazy {
        var n = 0
        for (i in 0 until COUNT) n += StarSystem.countWorlds(seedOf(i))
        n
    }
}

/** The kinds of world, each with its own ground, seas, skies and weather. */
enum class Kind(val label: String) {
    LUSH("Lush"), OCEAN("Ocean"), DESERT("Desert"), FROZEN("Frozen"), VOLCANIC("Volcanic"),
    BARREN("Barren"), EXOTIC("Exotic"), TOXIC("Toxic")
}

/** What a planet's seas are made of. */
enum class Liquid { NONE, WATER, ICE, LAVA, ACID }

/** One star system: its star and its planets (with their moons), all made from the system's seed. */
class StarSystem(val index: Int) {
    val seed = Galaxy.seedOf(index)
    val name = Galaxy.name(index)
    val starColor: FloatArray = Galaxy.starColor(index)
    val starKind = Galaxy.starKind(index)
    val starRadius: Double
    val planets: List<PlanetSpec>

    init {
        val r = Rng(seed)
        val count = 2 + r.int(5)
        starRadius = 60000.0 * (when (starKind) { Galaxy.STAR_RED -> 0.62; Galaxy.STAR_ORANGE -> 0.85; Galaxy.STAR_BLUE -> 1.55; Galaxy.STAR_WHITE -> 1.15; else -> 1.0 })
        val list = ArrayList<PlanetSpec>()
        // Planets on near-circular paths spaced out from the star, all roughly in one plane
        var orbit = 160_000.0 + r.d() * 60_000.0
        val tiltX = (r.d() - 0.5) * 0.3; val tiltZ = (r.d() - 0.5) * 0.3
        val moonsLeft = intArrayOf(r.int(4))
        for (i in 0 until count) {
            val ang = r.d() * 2 * PI
            val px = cos(ang) * orbit; val pz = sin(ang) * orbit
            val py = px * tiltX + pz * tiltZ + (r.d() - 0.5) * 6000.0
            val heat = (1.0 - (orbit - 150_000.0) / 900_000.0).coerceIn(0.0, 1.0)
            val spec = PlanetSpec.make(this, list.size, Rng.mix(seed, i.toLong() * 31 + 5), px, py, pz, heat, false, -1)
            list.add(spec)
            // A moon or two for some planets
            if (moonsLeft[0] > 0 && r.chance(0.5f)) {
                moonsLeft[0]--
                val mr = spec.radius * (3.2 + r.d() * 2.5)
                val ma = r.d() * 2 * PI
                val moon = PlanetSpec.make(this, list.size, Rng.mix(seed, i.toLong() * 31 + 17),
                    px + cos(ma) * mr, py + (r.d() - 0.5) * spec.radius, pz + sin(ma) * mr, heat, true, list.size - 1)
                list.add(moon)
            }
            orbit += 70_000.0 + r.d() * 110_000.0 + spec.radius * 4
        }
        planets = list
    }

    companion object {
        /** How many planets and moons a system has, without making them (for the galaxy's count). */
        fun countWorlds(seed: Long): Int {
            val r = Rng(seed)
            val count = 2 + r.int(5)
            r.d(); r.d(); r.d()           // first orbit, tilt
            var moons = r.int(4)
            var n = count
            for (i in 0 until count) {
                r.d(); r.d()                // where on its orbit, height
                if (moons > 0 && r.chance(0.5f)) { moons--; n++; r.d(); r.d(); r.d() }
                r.d()
            }
            return n
        }
    }
}

/** Everything that makes one planet the planet it is. All distances in metres. */
class PlanetSpec(
    val system: StarSystem, val index: Int, val seed: Long, val name: String,
    val kind: Kind, val moon: Boolean, val parent: Int,
    val x: Double, val y: Double, val z: Double, val radius: Double,
) {
    // Ground shape
    var seaLevel = 0f           // metres above the base radius where the seas lie
    var liquid = Liquid.WATER
    var continentAmp = 0f; var continentBias = 0f
    var mountainAmp = 0f; var mountainFreq = 5f
    var hillAmp = 0f; var detailAmp = 0f
    var warp = 0.3f
    var terrace = 0f; var duneAmp = 0f; var craterAmp = 0f; var craterFill = 0.5f; var spireAmp = 0f
    var plateau = 0f

    // Colours (linear RGB)
    val deep = FloatArray(3); val shallow = FloatArray(3); val beach = FloatArray(3)
    val low = FloatArray(3); val high = FloatArray(3); val rock = FloatArray(3); val snow = FloatArray(3)
    val alt = FloatArray(3)     // a second ground colour, laid in patches
    var snowLine = 0.75f        // 0..1 of the highest ground where snow starts
    var polarSnow = 0.85f       // |latitude| past which the poles are white

    // Air
    var hasAir = true
    var airHeight = 0.0         // metres from the base radius to the top of the air
    val betaR = FloatArray(3)   // Rayleigh scattering per metre at the ground
    var betaM = 0f              // haze (Mie) per metre at the ground
    var mieG = 0.76f
    var hR = 0f; var hM = 0f    // scale heights (metres)

    // Weather
    var cloudCover = 0f         // 0 none .. 1 overcast
    val cloudColor = FloatArray(3)
    var cloudHeight = 0.0

    // Rings
    var rings = false
    var ringInner = 0.0; var ringOuter = 0.0
    val ringNormal = DoubleArray(3)
    val ringColor = FloatArray(3)

    var weather = ""
    /** Gravity in m/s² at the surface. */
    var gravity = 9f

    val maxHeight get() = continentAmp + mountainAmp + hillAmp + detailAmp + spireAmp + duneAmp + plateau

    companion object {
        fun make(sys: StarSystem, index: Int, seed: Long, x: Double, y: Double, z: Double, heat: Double, moon: Boolean, parent: Int): PlanetSpec {
            val r = Rng(seed)
            val kind: Kind = if (moon) {
                when (r.int(6)) { 0, 1, 2 -> Kind.BARREN; 3 -> Kind.FROZEN; 4 -> Kind.VOLCANIC; else -> Kind.EXOTIC }
            } else {
                val k = r.f()
                // Hot worlds near the star, cold ones far out, anything in between
                val k2 = r.f()
                when {
                    heat > 0.85 && k2 < 0.3f -> Kind.VOLCANIC
                    heat > 0.7 && k2 < 0.3f -> Kind.DESERT
                    heat < 0.2 && k2 < 0.4f -> Kind.FROZEN
                    k < 0.25f -> Kind.LUSH
                    k < 0.34f -> Kind.OCEAN
                    k < 0.47f -> Kind.DESERT
                    k < 0.58f -> Kind.FROZEN
                    k < 0.7f -> Kind.EXOTIC
                    k < 0.81f -> Kind.TOXIC
                    k < 0.92f -> Kind.BARREN
                    else -> Kind.VOLCANIC
                }
            }
            val radius = if (moon) 3600.0 + r.d() * 2400.0 else 7000.0 + r.d() * 6000.0
            val p = PlanetSpec(sys, index, seed, Names.planet(seed), kind, moon, parent, x, y, z, radius)
            p.setUp(r)
            return p
        }

        fun hsv(h: Float, s: Float, v: Float, out: FloatArray) {
            val hh = ((h % 1f) + 1f) % 1f * 6f
            val i = hh.toInt(); val f = hh - i
            val pp = v * (1 - s); val q = v * (1 - s * f); val t = v * (1 - s * (1 - f))
            val (rr, gg, bb) = when (i) { 0 -> Triple(v, t, pp); 1 -> Triple(q, v, pp); 2 -> Triple(pp, v, t); 3 -> Triple(pp, q, v); 4 -> Triple(t, pp, v); else -> Triple(v, pp, q) }
            // to linear light
            out[0] = rr.pow(2.2f); out[1] = gg.pow(2.2f); out[2] = bb.pow(2.2f)
        }

        private fun set(o: FloatArray, r: Float, g: Float, b: Float) { o[0] = r.pow(2.2f); o[1] = g.pow(2.2f); o[2] = b.pow(2.2f) }
    }

    private fun setUp(r: Rng) {
        val R = radius.toFloat()
        gravity = (5f + (radius.toFloat() / 13000f) * 8f)
        warp = 0.2f + r.f() * 0.35f
        mountainFreq = 3.5f + r.f() * 4f
        hasAir = true
        var tint = floatArrayOf(0.18f, 0.41f, 1f)   // blue sky
        // How much the air and the haze scatter straight up through them: kept thin, so the ground stays clear for
        // kilometres on these small worlds (the shaders brighten the scattered light to make up for it)
        var haze = 0.004f
        var depth = 0.05f
        cloudCover = 0.2f + r.f() * 0.5f
        set(cloudColor, 1f, 1f, 1f)
        set(snow, 0.94f, 0.96f, 1f)
        val hue = r.f()
        when (kind) {
            Kind.LUSH, Kind.OCEAN -> {
                liquid = Liquid.WATER
                continentAmp = R * 0.03f; continentBias = if (kind == Kind.OCEAN) -0.32f else -0.02f + r.f() * 0.12f
                mountainAmp = R * (0.04f + r.f() * 0.04f); hillAmp = R * 0.008f; detailAmp = 5f
                if (kind == Kind.OCEAN) mountainAmp *= 0.6f
                // Grass in greens most often, sometimes stranger
                val gh = if (r.chance(0.6f)) 0.2f + r.f() * 0.12f else r.f()
                hsv(gh, 0.42f + r.f() * 0.2f, 0.4f + r.f() * 0.1f, low)
                hsv(gh + 0.04f, 0.35f, 0.34f, high)
                hsv(gh - 0.1f + r.f() * 0.1f, 0.38f, 0.44f, alt)
                set(beach, 0.78f, 0.72f, 0.56f)
                hsv(0.07f + r.f() * 0.04f, 0.2f, 0.42f, rock)
                set(deep, 0.015f, 0.07f, 0.16f); set(shallow, 0.06f, 0.38f, 0.42f)
                if (r.chance(0.3f)) { hsv(hue, 0.6f, 0.2f, deep); hsv(hue + 0.05f, 0.5f, 0.5f, shallow) }
                tint = if (r.chance(0.75f)) floatArrayOf(0.18f, 0.41f, 1f) else floatArrayOf(0.3f + r.f() * 0.7f, 0.3f + r.f() * 0.7f, 1f)
                cloudCover = 0.2f + r.f() * 0.38f
                snowLine = 0.72f; polarSnow = 0.82f
                weather = if (cloudCover > 0.6f) "Frequent rain" else "Mild and clear"
            }
            Kind.DESERT -> {
                liquid = if (r.chance(0.3f)) Liquid.WATER else Liquid.NONE
                continentAmp = R * 0.025f; continentBias = 0.35f
                mountainAmp = R * (0.025f + r.f() * 0.03f); hillAmp = R * 0.006f; detailAmp = 3f
                duneAmp = 24f + r.f() * 30f
                terrace = if (r.chance(0.6f)) 30f + r.f() * 50f else 0f
                hsv(0.06f + r.f() * 0.06f, 0.55f + r.f() * 0.25f, 0.78f, low)
                hsv(0.04f + r.f() * 0.04f, 0.6f, 0.62f, high)
                hsv(0.02f + r.f() * 0.05f, 0.65f, 0.55f, alt)
                copy(low, beach)
                hsv(0.03f + r.f() * 0.05f, 0.5f, 0.48f, rock)
                set(deep, 0.03f, 0.12f, 0.16f); set(shallow, 0.1f, 0.42f, 0.4f)
                tint = floatArrayOf(1f, 0.62f + r.f() * 0.2f, 0.36f + r.f() * 0.2f)
                haze = 0.018f + r.f() * 0.015f; depth = 0.035f
                cloudCover = r.f() * 0.15f
                snowLine = 2f; polarSnow = 0.93f
                weather = if (r.chance(0.5f)) "Dust storms" else "Scorching days"
            }
            Kind.FROZEN -> {
                liquid = Liquid.ICE
                continentAmp = R * 0.025f; continentBias = -0.05f + r.f() * 0.2f
                mountainAmp = R * (0.035f + r.f() * 0.04f); hillAmp = R * 0.007f; detailAmp = 3f
                hsv(0.55f + r.f() * 0.1f, 0.06f, 0.9f, low)
                hsv(0.58f, 0.12f, 0.8f, high)
                hsv(0.6f, 0.2f, 0.75f, alt)
                set(beach, 0.85f, 0.9f, 0.95f)
                hsv(0.6f, 0.15f, 0.4f, rock)
                set(deep, 0.55f, 0.75f, 0.88f); set(shallow, 0.75f, 0.9f, 0.96f)
                tint = floatArrayOf(0.3f, 0.6f, 1f)
                cloudCover = 0.35f + r.f() * 0.4f
                snowLine = 0f; polarSnow = 0.5f
                weather = "Freezing, with snow"
            }
            Kind.VOLCANIC -> {
                liquid = Liquid.LAVA
                continentAmp = R * 0.03f; continentBias = 0.15f
                mountainAmp = R * (0.05f + r.f() * 0.04f); hillAmp = R * 0.008f; detailAmp = 4f
                craterAmp = R * 0.008f; craterFill = 0.25f
                set(low, 0.16f, 0.13f, 0.12f); set(high, 0.11f, 0.1f, 0.1f); set(alt, 0.3f, 0.16f, 0.1f)
                set(beach, 0.12f, 0.1f, 0.09f); set(rock, 0.09f, 0.085f, 0.08f)
                set(deep, 1f, 0.35f, 0.05f); set(shallow, 1f, 0.6f, 0.15f)
                tint = floatArrayOf(1f, 0.45f, 0.3f)
                haze = 0.016f; depth = 0.04f
                cloudCover = 0.25f + r.f() * 0.3f
                set(cloudColor, 0.42f, 0.38f, 0.36f)
                snowLine = 2f; polarSnow = 2f
                weather = "Ash and fire storms"
            }
            Kind.BARREN -> {
                liquid = Liquid.NONE
                continentAmp = R * 0.02f; continentBias = 0.2f
                mountainAmp = R * (0.02f + r.f() * 0.02f); hillAmp = R * 0.005f; detailAmp = 2.5f
                craterAmp = R * (0.012f + r.f() * 0.01f); craterFill = 0.55f
                val v = 0.38f + r.f() * 0.22f
                hsv(0.06f + r.f() * 0.06f, 0.08f + r.f() * 0.15f, v, low)
                hsv(0.07f, 0.06f, v * 0.85f, high)
                hsv(0.05f, 0.12f, v * 0.7f, alt)
                copy(low, beach)
                hsv(0.06f, 0.06f, v * 0.6f, rock)
                hasAir = !moon && r.chance(0.5f)
                tint = floatArrayOf(0.6f, 0.62f, 0.7f); depth = 0.02f; haze = 0.006f
                cloudCover = 0f
                snowLine = 2f; polarSnow = 2f
                weather = if (hasAir) "Thin air, no weather" else "No air"
            }
            Kind.EXOTIC -> {
                liquid = if (r.chance(0.7f)) Liquid.WATER else Liquid.NONE
                continentAmp = R * 0.03f; continentBias = 0.0f + r.f() * 0.2f
                mountainAmp = R * (0.02f + r.f() * 0.03f); hillAmp = R * 0.007f; detailAmp = 4f
                spireAmp = R * (0.012f + r.f() * 0.012f)
                plateau = if (r.chance(0.5f)) R * 0.01f else 0f
                hsv(hue, 0.62f, 0.58f, low)
                hsv(hue + 0.08f, 0.58f, 0.48f, high)
                hsv(hue + 0.5f, 0.5f, 0.52f, alt)
                hsv(hue + 0.1f, 0.3f, 0.75f, beach)
                hsv(hue + 0.6f, 0.25f, 0.35f, rock)
                hsv(hue + 0.45f, 0.7f, 0.18f, deep); hsv(hue + 0.45f, 0.55f, 0.55f, shallow)
                tint = floatArrayOf(0.25f + r.f() * 0.75f, 0.2f + r.f() * 0.6f, 0.4f + r.f() * 0.6f)
                cloudCover = 0.15f + r.f() * 0.4f
                hsv(hue + 0.2f, 0.15f, 0.95f, cloudColor)
                snowLine = 2f; polarSnow = 0.92f
                weather = "Strange lights in the sky"
            }
            Kind.TOXIC -> {
                liquid = Liquid.ACID
                continentAmp = R * 0.03f; continentBias = 0.05f
                mountainAmp = R * (0.03f + r.f() * 0.03f); hillAmp = R * 0.008f; detailAmp = 4f
                hsv(0.17f + r.f() * 0.08f, 0.6f, 0.5f, low)
                hsv(0.2f, 0.5f, 0.38f, high)
                hsv(0.12f, 0.55f, 0.45f, alt)
                hsv(0.15f, 0.4f, 0.6f, beach)
                hsv(0.1f, 0.3f, 0.3f, rock)
                set(deep, 0.1f, 0.35f, 0.05f); set(shallow, 0.45f, 0.85f, 0.2f)
                tint = floatArrayOf(0.9f, 1f, 0.35f)
                haze = 0.022f; depth = 0.045f
                cloudCover = 0.4f + r.f() * 0.4f
                set(cloudColor, 0.9f, 0.95f, 0.7f)
                snowLine = 2f; polarSnow = 2f
                weather = "Toxic rain"
            }
        }
        if (moon) { cloudCover *= 0.5f }
        if (liquid == Liquid.NONE) seaLevel = -1e6f
        // The air: a shell about an eighth of the radius thick, its colour set by which light it scatters most
        airHeight = radius * 0.13
        hR = (airHeight * 0.42).toFloat(); hM = (airHeight * 0.12).toFloat()
        val mx = max(tint[0], max(tint[1], tint[2]))
        for (i in 0..2) betaR[i] = tint[i] / mx * depth / hR
        betaM = haze / hM
        mieG = 0.72f + r.f() * 0.12f
        if (!hasAir) { betaR.fill(0f); betaM = 0f; cloudCover = 0f }
        cloudHeight = airHeight * 0.5
        // Rings on about one planet in five
        if (!moon && r.chance(0.22f)) {
            rings = true
            ringInner = radius * (1.6 + r.d() * 0.4); ringOuter = ringInner + radius * (0.8 + r.d() * 1.2)
            val ax = (r.d() - 0.5) * 0.9; val az = (r.d() - 0.5) * 0.9
            val l = sqrt(ax * ax + 1 + az * az)
            ringNormal[0] = ax / l; ringNormal[1] = 1 / l; ringNormal[2] = az / l
            // Dusty, rocky or icy
            hsv(if (r.chance(0.6f)) 0.06f + r.f() * 0.08f else 0.55f + r.f() * 0.08f, 0.12f + r.f() * 0.22f, 0.8f, ringColor)
        }
    }

    private fun copy(a: FloatArray, b: FloatArray) { b[0] = a[0]; b[1] = a[1]; b[2] = a[2] }
}

/** Made-up names for systems and planets, from syllables. */
object Names {
    private val start = arrayOf("ka", "ve", "zo", "an", "ri", "tha", "ul", "mor", "es", "ix", "ny", "or", "sel", "dra", "qu", "ae", "lo", "ber", "cy", "fa",
        "gal", "hy", "ja", "kel", "lu", "mi", "na", "pe", "rho", "sa", "te", "vy", "xe", "yo", "zen", "bra", "cor", "del", "eon", "fy")
    private val mid = arrayOf("ra", "lo", "ni", "te", "va", "ru", "si", "dra", "ke", "mo", "phi", "la", "ze", "to", "ri", "ga", "no", "the", "ly", "cu")
    private val end = arrayOf("n", "s", "x", "th", "ra", "on", "is", "ar", "us", "ia", "or", "en", "ax", "um", "e", "a", "os", "ix", "el", "ur")
    private val suffix = arrayOf("Prime", "Major", "Minor", "Alpha", "Beta", "IV", "VII", "Reach", "Expanse", "Drift")

    private fun word(r: Rng, parts: Int): String {
        val sb = StringBuilder(start[r.int(start.size)])
        for (i in 1 until parts) sb.append(mid[r.int(mid.size)])
        sb.append(end[r.int(end.size)])
        return sb.toString().replaceFirstChar { it.uppercase() }
    }

    fun system(seed: Long): String {
        val r = Rng(Rng.mix(seed, 99))
        val w = word(r, 1 + r.int(2))
        return when (r.int(6)) { 0 -> "$w ${suffix[r.int(suffix.size)]}"; 1 -> "${w}-${10 + r.int(90)}"; else -> w }
    }

    fun planet(seed: Long): String {
        val r = Rng(Rng.mix(seed, 7))
        val w = word(r, 1 + r.int(3))
        return if (r.chance(0.2f)) "$w ${arrayOf("I", "II", "III", "V", "Ka", "Tor")[r.int(6)]}" else w
    }
}
