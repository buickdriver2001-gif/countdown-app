package com.wanderstar.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The galaxy you're in: its star systems in a spiral (or a ball), every one made the same way every time from
 * the galaxy's seed, with a black hole at its heart (the last system, [CORE]). Only a system's place, star and
 * name are kept for all of them; its planets are made when asked. The universe holds [Universe.COUNT]
 * galaxies; [load] switches to another (galaxy 0 is the one every game starts in).
 */
object Galaxy {
    const val BASE_SEED = 0x57A12F00DL
    /** How far a hyperdrive jump reaches, in light years. */
    const val JUMP_RANGE = 60f

    /** One galaxy's stars, made from its number (in the universe you're in). */
    class Data(val index: Int) {
        /** The galaxy every game starts in (galaxy 0 of the first universe), made specially. */
        private val first = Universe.home(index)
        val seed = if (first) BASE_SEED else Rng.mix(Universe.baseSeed, index * 7919L + 13)
        private val shape = Rng(seed xor 0x6A1AL)
        /** Spiral arms (0: a round, armless galaxy), its size against the first one's, and its star count (with the core). */
        val arms0 = if (first) 4 else { shape.chance(0.15f); 2 + shape.int(5) }
        val size0 = if (first) 1f else 0.6f + shape.f() * 1.1f
        val count0 = (if (first) 12000 else (6000 + shape.int(10000))) + 1
        val hole0 = if (first) 42_000.0 else 16_000.0 + shape.d() * 80_000.0
        val arms: Int = RealSky.arms(index) ?: arms0
        val size: Float = RealSky.size(index) ?: size0
        val count: Int = (RealSky.stars(index) ?: (count0 - 1)) + 1
        val holeRadius: Double = if (RealSky.fact(index) != null) hole0 * 0.7 else hole0
        val name: String = RealSky.galaxyName(index) ?: if (first) "Milky Way" else Universe.name(index)
        /** This galaxy (in this universe) as one number, for things worked out once per galaxy. */
        val key: Int = Universe.key(index)
        /** Its heart is the Rift, the way into the next universe. */
        val rift: Boolean = Universe.rift == index
        /** How its spiral is shaped: its own winding, arm width, bar and bulge. */
        val look: Look = if (first) HOME_LOOK else Look.of(seed, arms)
        val x = FloatArray(count); val y = FloatArray(count); val z = FloatArray(count)
        val kind = IntArray(count)

        init {
            val r = Rng(seed)
            val stars = count - 1
            val at = FloatArray(3)
            for (i in 0 until stars) {
                lay(look, size, r, at)
                x[i] = at[0]; y[i] = at[1]; z[i] = at[2]
                val k = r.f()
                kind[i] = when {
                    k < 0.36f -> STAR_YELLOW
                    k < 0.58f -> STAR_ORANGE
                    k < 0.76f -> STAR_RED
                    k < 0.88f -> STAR_WHITE
                    k < 0.96f -> STAR_BLUE
                    else -> STAR_GREEN
                }
            }
            // The heart: a black hole
            x[stars] = 0f; y[stars] = 0f; z[stars] = 0f; kind[stars] = STAR_HOLE
            if (first) RealSky.layStars(x, y, z, kind)
        }
    }

    /**
     * How a galaxy's spiral is shaped. Each generated galaxy draws its own from its seed, so no two look alike:
     * tightly or loosely wound arms, slim or broad ones, a bar across the heart or none, a small or big bulge.
     */
    class Look(
        val arms: Int,
        /** How fast the arms open out (the tangent of their pitch): small winds tight, large opens wide. */
        val pitch: Float,
        /** How far out the arms begin (disk units). A barred galaxy's arms start at the bar's ends. */
        val start: Float,
        /** Half the bar's length (disk units, 0 for none) and the way it points. */
        val bar: Float, val barAngle: Float,
        /** The bulge's scale, the arms' width, how much they feather, and each arm's starting angle. */
        val bulge: Float, val width: Float, val feather: Float, val phase: FloatArray,
        /** One of four colours for its picture on the universe map. */
        val tint: Int,
    ) {
        /** The angle arm [j] has wound round to at [raw] disk units out. */
        fun wound(j: Int, raw: Float): Float = phase[j] + ln(max(raw, start) / start) / pitch

        companion object {
            /** A generated galaxy's look, from its seed (its own draws, so nothing else about the galaxy shifts). */
            fun of(seed: Long, arms: Int): Look {
                val n = max(arms, 1)
                val r = Rng(seed xor 0x10C4A5L)
                val turn = 2f * PI.toFloat()
                val pitch = 0.2f + 0.26f * r.f() + 0.025f * (n - 2).coerceAtLeast(0)
                val barred = r.chance(0.45f)
                val bar = if (barred) 160f + 200f * r.f() else { r.f(); 0f }
                val barAngle = r.f() * turn
                val start = if (barred) bar else 90f + 110f * r.f()
                val bulge = 95f + 80f * r.f()
                val width = 0.75f + 0.55f * r.f()
                val feather = 0.03f + 0.08f * r.f()
                val spin = r.f() * turn
                val phase = FloatArray(n) { j ->
                    val jitter = (r.f() - 0.5f)
                    if (barred) barAngle + PI.toFloat() * (j % 2) + (j / 2) * (PI.toFloat() / ((n + 1) / 2)) + jitter * 0.24f
                    else spin + j * turn / n + jitter * 0.45f * (PI.toFloat() / n)
                }
                return Look(arms, pitch, start, bar, barAngle, bulge, width, feather, phase, r.int(4))
            }
        }
    }

    /** The Milky Way: four arms wound fairly tight, from the ends of a bar about 27° off the Sun's line to the heart. */
    val HOME_LOOK: Look = run {
        val barAngle = kotlin.math.atan2(210f, 640f) + 0.47f
        val pi = PI.toFloat()
        Look(4, 0.24f, 300f, 300f, barAngle, 128f, 1f, 0.05f,
            floatArrayOf(barAngle, barAngle + pi, barAngle + pi / 2f, barAngle + 1.5f * pi), 0)
    }

    /**
     * Lays one star of a galaxy shaped by [look] (scaled by [size]) from its own random draws, into [out] (x, y, z).
     * A broad bulge, a bar across the heart in some, a diffuse disk gathered gently towards the arms, and the arms
     * themselves, each with real width. It always makes the same draws for a star, so a star's kind (drawn after)
     * never depends on the shape.
     */
    fun lay(look: Look, size: Float, r: Rng, out: FloatArray) {
        val arms = look.arms
        val core = r.chance(if (arms == 0) 1f else 0.105f)
        var px: Float
        var pz: Float
        if (core) {
            val rr = if (arms == 0) (-ln(1f - r.f() * 0.98f) * 260f * size).coerceAtMost(1400f * size)
                     else (-ln(1f - r.f() * 0.98f) * look.bulge).coerceAtMost(look.bulge * 4.4f)
            val a = r.f() * 2f * PI.toFloat()
            px = cos(a) * rr; pz = sin(a) * rr
            if (look.bar > 0f && arms > 0) {
                // A barred galaxy's bulge is drawn out along its bar
                val c = cos(look.barAngle); val s = sin(look.barAngle)
                val along = px * c + pz * s
                val side = (pz * c - px * s) * 0.6f
                px = c * along - s * side; pz = s * along + c * side
            }
        } else {
            val raw = 70f + r.f().pow(1.18f) * 1350f
            if (r.chance(0.22f)) {
                // The diffuse disk between the arms, a little thicker where the arms pass
                val a0 = r.f() * 2f * PI.toFloat()
                val n = max(arms, 1)
                val a = a0 - (0.5f / n) * sin(n * (a0 - look.wound(0, raw)))
                px = cos(a) * raw * size; pz = sin(a) * raw * size
            } else {
                val arm = r.int(arms)
                val radialSpread = (r.f() + r.f() - 1f) * (55f + raw * 0.075f)
                val rr = (raw + radialSpread).coerceAtLeast(24f)
                val offset = r.f() + r.f() - 1f
                val end = if (arm % 2 == 0) 0f else PI.toFloat()
                if (look.bar > 0f && raw < look.bar && radialSpread > 0f) {
                    // Along the bar: out from the heart to one of its ends, in a band
                    val along = rr.coerceAtMost(look.bar * 1.08f) * (if (arm % 2 == 0) 1f else -1f)
                    val side = offset * (look.bar * 0.3f + 26f)
                    val c = cos(look.barAngle); val s = sin(look.barAngle)
                    px = (c * along - s * side) * size; pz = (s * along + c * side) * size
                } else if (look.bar > 0f && raw < look.bar) {
                    // Round the bar: a soft lens of stars, thickest towards its ends
                    val a = look.barAngle + end + offset * PI.toFloat() * 0.9f
                    px = cos(a) * rr * size; pz = sin(a) * rr * size
                } else {
                    // The arm: about the same width all the way out, so it narrows in angle as it goes.
                    // Near the heart of an unbarred galaxy the arms blend into an even glow round the bulge.
                    val half = look.width * (52f + 0.1f * raw)
                    var spread = (half / rr).coerceAtMost(0.85f * PI.toFloat() / arms)
                    if (look.bar <= 0f) {
                        val t = ((raw - 0.5f * look.start) / look.start).coerceIn(0f, 1f)
                        spread += (2f * PI.toFloat() / arms - spread) * (1f - t)
                    }
                    val a = look.wound(arm, raw) + offset * spread + look.feather * sin(raw / 47f + arm * 1.9f)
                    px = cos(a) * rr * size; pz = sin(a) * rr * size
                }
            }
        }
        out[0] = px + (r.f() - 0.5f) * 18f
        out[2] = pz + (r.f() - 0.5f) * 18f
        val rad = sqrt(px * px + pz * pz)
        val thickness = if (core) 110f else 42f
        val diskFade = (1f - rad / (1900f * size)).coerceAtLeast(0.12f)
        out[1] = (r.f() + r.f() - 1f) * thickness * diskFade
    }

    @Volatile private var d = Data(0)
    val index: Int get() = d.index
    val SEED: Long get() = d.seed
    val COUNT: Int get() = d.count
    /** The black hole at the galaxy's heart. */
    val CORE: Int get() = d.count - 1
    val x: FloatArray get() = d.x
    val y: FloatArray get() = d.y
    val z: FloatArray get() = d.z
    val galaxyName: String get() = d.name
    /** This galaxy, in this universe, as one number (the galaxy's number in the first universe). */
    val key: Int get() = d.key
    /** This galaxy's black hole is the Rift. */
    val isRift: Boolean get() = d.rift
    val arms: Int get() = d.arms
    val holeRadius: Double get() = d.holeRadius

    /** Switches to galaxy [g] (its systems, names and planets from then on). */
    @Synchronized fun load(g: Int) {
        if (g == d.index && d.key == Universe.key(g)) return
        reload(g)
    }

    /** Makes galaxy [g] afresh (after moving to another universe, where galaxy [g] is a different one). */
    @Synchronized fun reload(g: Int) {
        d = Data(g)
        cache.clear(); homeCache = -1; worldCache = -1
    }

    const val STAR_YELLOW = 0; const val STAR_ORANGE = 1; const val STAR_RED = 2
    const val STAR_WHITE = 3; const val STAR_BLUE = 4; const val STAR_GREEN = 5; const val STAR_HOLE = 6
    /** A black hole pulls ships in from this many event-horizon radii out. */
    const val PULL_REACH = 9.0
    val STAR_NAMES = arrayOf("Yellow star", "Orange star", "Red dwarf", "White star", "Blue giant", "Green star", "Black hole")
    private val STAR_COLORS = arrayOf(
        floatArrayOf(1f, 0.9f, 0.74f), floatArrayOf(1f, 0.74f, 0.48f), floatArrayOf(1f, 0.55f, 0.36f),
        floatArrayOf(0.96f, 0.97f, 1f), floatArrayOf(0.66f, 0.78f, 1f), floatArrayOf(0.62f, 1f, 0.72f),
        // (a black hole's light is its glowing disc's: dimmer, warm)
        floatArrayOf(0.62f, 0.5f, 0.45f)
    )

    fun starKind(i: Int): Int = d.kind[i]
    fun starColor(i: Int): FloatArray = STAR_COLORS[d.kind[i]]
    fun seedOf(i: Int) = Rng.mix(d.seed, i.toLong() + 1)
    fun name(i: Int): String = RealSky.starName(i) ?: if (i == CORE) (if (d.rift) "The Rift" else "Heart of ${d.name}") else Names.system(seedOf(i))
    fun planetCount(i: Int): Int = Rng(seedOf(i)).let { 2 + it.int(5) }

    fun distance(a: Int, b: Int): Float {
        val dd = d
        val dx = dd.x[a] - dd.x[b]; val dy = dd.y[a] - dd.y[b]; val dz = dd.z[a] - dd.z[b]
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

    private var homeCache = -1
    /** The first system with a lush, watery world to wake up on (in galaxy 0 that's where every game starts). */
    val home: Int get() {
        if (homeCache >= 0) return homeCache
        var found = 0
        for (i in 0 until COUNT - 1) {
            if (starKind(i) != STAR_YELLOW) continue
            val s = StarSystem(i)
            if (s.planets.any { it.kind == Kind.LUSH && !it.moon }) { found = i; break }
        }
        homeCache = found
        return found
    }

    private var worldCache = -1
    /** Every planet and moon in the galaxy (counted once, the first time it's asked). */
    val worldCount: Int get() {
        if (worldCache >= 0) return worldCache
        var n = 0
        for (i in 0 until COUNT) n += StarSystem.countWorlds(seedOf(i))
        worldCache = n
        return n
    }

    /** A system on the galaxy's outskirts (where ships arrive from other galaxies), chosen by [r]. */
    fun outskirts(r: Rng): Int {
        var best = 0; var far = -1f
        repeat(40) {
            val i = r.int(COUNT - 1)
            val dd = x[i] * x[i] + z[i] * z[i]
            if (dd > far) { far = dd; best = i }
        }
        return best
    }
}

/**
 * The universe you're in: galaxies scattered through millions of light years, each a different distance from the
 * next. Positions are in millions of light years; galaxy 0 sits at the middle. There are [UNIVERSES] universes, each
 * unimaginably far beyond the last: in each (but the last) one galaxy's heart is a Rift, a black hole that tears you
 * through into the next. The last is the Far Shore, the end of the journey.
 */
object Universe {
    const val COUNT = 256
    const val UNIVERSES = 8
    /** Light years from one universe to the next (the Far Shore lies seven out: about 1.2 quintillion from home). */
    const val GAP_LY = 1.7e17
    val TITLES = arrayOf("the Home Cosmos", "the Ember Deep", "the Glass Tide", "the Hollow Reach", "the Lattice",
        "the Long Dark", "the Veil", "the Far Shore")
    /** Which universe you're in (0: the one every game starts in). */
    @Volatile var current = 0; private set
    @Volatile var x = FloatArray(COUNT); private set
    @Volatile var y = FloatArray(COUNT); private set
    @Volatile var z = FloatArray(COUNT); private set
    /** The galaxy whose heart is this universe's Rift (-1 in the last universe, which has none). */
    @Volatile var rift = -1; private set

    init { load(0) }

    /** Moves to universe [u]: its galaxies (and, from then on, their stars, names and worlds). */
    fun load(u: Int) {
        val nx = FloatArray(COUNT); val ny = FloatArray(COUNT); val nz = FloatArray(COUNT)
        val r = Rng(if (u == 0) 0x0DD5EEDL else Rng.mix(0x0DD5EEDL, u * 104729L + 7))
        for (g in 1 until COUNT) {
            // Clumped: some in groups close together, some far out on their own
            val rad = 1.2f + r.f().pow(0.6f) * 60f
            val a = r.f() * 2f * PI.toFloat()
            val e = (r.f() - 0.5f) * 1.4f
            nx[g] = cos(a) * cos(e) * rad; nz[g] = sin(a) * cos(e) * rad; ny[g] = sin(e) * rad * 0.5f
        }
        x = nx; y = ny; z = nz
        if (u == 0) RealSky.placeGalaxies(nx, ny, nz)
        current = u.coerceIn(0, UNIVERSES - 1)
        rift = if (current >= UNIVERSES - 1) -1 else pickRift(current)
    }

    /** The Rift's galaxy: a fair way out from where you arrive (18 to 45 million light years), always the same one. */
    private fun pickRift(u: Int): Int {
        val r = Rng(Rng.mix(0xF4A5E0L, u.toLong()))
        var far = 1; var farD = -1f
        repeat(2000) {
            val g = 1 + r.int(COUNT - 1)
            val d = distance(0, g)
            if (d in 18f..45f) return g
            if (d > farD) { farD = d; far = g }
        }
        return far
    }

    /** Galaxy [g] in this universe as one number (just [g] in the first universe). */
    fun key(g: Int): Int = current * COUNT + g
    /** Galaxy [g] is the one every game starts in. */
    fun home(g: Int): Boolean = current == 0 && g == 0
    /** The universe's name ("the Ember Deep"). */
    fun title(u: Int = current): String = TITLES[u.coerceIn(0, UNIVERSES - 1)]
    /** How far it is from the universe you started in (light years). */
    fun fromHome(u: Int = current): Double = u * GAP_LY
    /** Universes still to cross to the Far Shore. */
    val toFarShore: Int get() = UNIVERSES - 1 - current
    /** The seed this universe's galaxies are made from. */
    val baseSeed: Long get() = if (current == 0) Galaxy.BASE_SEED else Rng.mix(Galaxy.BASE_SEED, 0xC05305L + current * 7_777_777L)

    /** Millions of light years between two galaxies. */
    fun distance(a: Int, b: Int): Float {
        val dx = x[a] - x[b]; val dy = y[a] - y[b]; val dz = z[a] - z[b]
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun name(g: Int): String {
        RealSky.galaxyName(g)?.let { return it }
        if (home(g)) return "Milky Way"
        val u = current.toLong()
        val r = Rng(Rng.mix(0x6A1A7L + u * 31L, g.toLong()))
        val word = Names.system(Rng.mix(0x7EA1L + u * 131L, g.toLong())).split(' ', '-')[0]
        return word + " " + arrayOf("Spiral", "Cloud", "Wheel", "Drift", "Expanse", "Veil", "Crown", "Whorl", "Lantern", "Deep")[r.int(10)]
    }

    /** The galaxy's shape for the map (arms, 0 for a round one), without making its stars. */
    fun arms(g: Int): Int {
        RealSky.arms(g)?.let { return it }
        if (home(g)) return 4
        val shape = Rng(Rng.mix(baseSeed, g * 7919L + 13) xor 0x6A1AL)
        shape.chance(0.15f) // Keep the seeded shape sequence stable; generated galaxies are always spiral.
        return 2 + shape.int(5)
    }

    /** The galaxy's look (winding, bar, bulge) as [Galaxy.Data] makes it, without making its stars. */
    fun look(g: Int): Galaxy.Look =
        if (home(g)) Galaxy.HOME_LOOK else Galaxy.Look.of(Rng.mix(baseSeed, g * 7919L + 13), arms(g))

    fun shape(g: Int): String = when (val a = arms(g)) {
        0 -> "Round (elliptical)"
        else -> if (look(g).bar > 0f) "Barred $a-armed spiral" else "$a-armed spiral"
    }

    /** The galaxy's shape numbers, past its arms (drawn in the same order [Galaxy.Data] draws them). */
    private fun shapeRng(g: Int) = Rng(Rng.mix(baseSeed, g * 7919L + 13) xor 0x6A1AL).also { it.chance(0.15f); it.int(5) }

    /** Its size against the first galaxy's, its star systems, and its black hole's event horizon in km (as [Galaxy.Data] makes them). */
    fun size(g: Int): Float { RealSky.size(g)?.let { return it }; if (home(g)) return 1f; val r = shapeRng(g); return 0.6f + r.f() * 1.1f }
    fun stars(g: Int): Int { RealSky.stars(g)?.let { return it }; if (home(g)) return 12000; val r = shapeRng(g); r.f(); return 6000 + r.int(10000) }
    fun holeKm(g: Int): Int { if (home(g)) return 42; val r = shapeRng(g); r.f(); r.int(10000); return ((16_000.0 + r.d() * 80_000.0) / 1000).toInt() }
}

/** The kinds of world, each with its own ground, seas, skies and weather. */
enum class Kind(val label: String) {
    LUSH("Lush"), OCEAN("Ocean"), DESERT("Desert"), FROZEN("Frozen"), VOLCANIC("Volcanic"),
    BARREN("Barren"), EXOTIC("Exotic"), TOXIC("Toxic"),
    SCORCHED("Scorched"), MARSH("Marsh"), FUNGAL("Fungal"), GLACIAL("Glacial")
}

/** What a planet's seas are made of. */
enum class Liquid { NONE, WATER, ICE, LAVA, ACID }

/** One star system: its star and its planets (with their moons), all made from the system's seed. */
/** A gas giant: a huge banded world with no ground to land on (where, how big, its two colours, rings). */
class GiantSpec(val x: Double, val y: Double, val z: Double, val radius: Double, val colA: FloatArray, val colB: FloatArray, val seed: Float, val rings: Boolean, val name: String)

/** An asteroid field: a ring of tumbling rocks round the star (its radius, half its width and height). */
class BeltSpec(val radius: Double, val halfWidth: Double, val halfHeight: Double, val seed: Long)

/** A cloud of meteorites drifting between the worlds (its middle, how wide it is). */
class MeteorSpec(val x: Double, val y: Double, val z: Double, val radius: Double, val seed: Long)

/** A vast cloud of glowing dust drifting through the system: its middle, its size, its two colours. */
class NebulaSpec(val x: Double, val y: Double, val z: Double, val radius: Double, val colA: FloatArray, val colB: FloatArray, val seed: Float)

class StarSystem(val index: Int) {
    /** The galaxy it's in. */
    val galaxy = Galaxy.index
    val seed = Galaxy.seedOf(index)
    val name = Galaxy.name(index)
    val starKind = Galaxy.starKind(index)
    /** Its black hole is the Rift, the way into the next universe. */
    val rift = starKind == Galaxy.STAR_HOLE && Galaxy.isRift
    /** Some stars are dwarfs (from their own random draw, so nothing else about the system changes): 0 no, 1 a white dwarf, 2 a brown dwarf. */
    val dwarf: Int = RealSky.forcedDwarf(index) ?: if (starKind == Galaxy.STAR_HOLE) 0 else Rng(Rng.mix(seed, 0xD3A7F)).let { r ->
        when { starKind == Galaxy.STAR_WHITE && r.chance(0.35f) -> 1; starKind == Galaxy.STAR_RED && r.chance(0.4f) -> 2; r.chance(0.04f) -> 1; else -> 0 } }
    val starColor: FloatArray = when (dwarf) { 1 -> floatArrayOf(0.82f, 0.9f, 1.25f); 2 -> floatArrayOf(0.62f, 0.32f, 0.2f); else -> Galaxy.starColor(index) }
    /** What to call the star on the map. */
    val starLabel get() = when (dwarf) { 1 -> "White dwarf"; 2 -> "Brown dwarf"; else -> Galaxy.STAR_NAMES[starKind] }
    val starRadius: Double
    val planets: List<PlanetSpec>
    /** Gas giants (the Solar System has four; most systems have one or none). [giant] is the first. */
    val giants: List<GiantSpec>
    val giant: GiantSpec? get() = giants.firstOrNull()
    val belt: BeltSpec?
    /** A second, farther ring of meteorites, past the last world, like a Kuiper belt. */
    val kuiper: BeltSpec?
    val meteors: MeteorSpec?
    val nebula: NebulaSpec?
    /** Smaller dust clouds you can fly through (none in a black hole). */
    val dust: List<NebulaSpec>

    init {
        if (RealSky.isSol(index)) {
            val sol = RealSky.sol(this)
            starRadius = sol.starRadius
            planets = sol.planets
            giants = sol.giants
            belt = sol.belt
            kuiper = sol.kuiper
            meteors = null
            nebula = null
            dust = emptyList()
        } else {
        val r = Rng(seed)
        val count = 5 + r.int(4)
        starRadius = if (starKind == Galaxy.STAR_HOLE) Galaxy.holeRadius
            else 60000.0 * (when (dwarf) { 1 -> 0.3; 2 -> 0.42; else -> 1.0 }) *
                (when (starKind) { Galaxy.STAR_RED -> 0.62; Galaxy.STAR_ORANGE -> 0.85; Galaxy.STAR_BLUE -> 1.55; Galaxy.STAR_WHITE -> 1.15; else -> 1.0 })
        val list = ArrayList<PlanetSpec>()
        // The first world sits many star-widths out, so the star is a sun in the sky, not a wall beside the planet
        val warm = starWarmth()
        val hole = starKind == Galaxy.STAR_HOLE
        val inner = starRadius * (if (hole) Galaxy.PULL_REACH + 3.0 else 18.0) + 350_000.0
        var orbit = inner + r.d() * (starRadius * 4.0 + 250_000.0)
        val tiltX = (r.d() - 0.5) * 0.22; val tiltZ = (r.d() - 0.5) * 0.22
        val span = inner * (3.2 + warm * 1.6)
        for (i in 0 until count) {
            val ang = r.d() * 2 * PI
            val px = cos(ang) * orbit; val pz = sin(ang) * orbit
            val py = px * tiltX + pz * tiltZ + (r.d() - 0.5) * orbit * 0.04
            val heat = (1.0 - (orbit - inner) / span).coerceIn(0.0, 1.0)
            val spec = PlanetSpec.make(this, list.size, Rng.mix(seed, i.toLong() * 31 + 5), px, py, pz, heat, false, -1)
            list.add(spec)
            val moons = if (r.chance(0.16f)) 2 else if (r.chance(0.55f)) 1 else 0
            repeat(moons) { mi ->
                val mr = spec.radius * (8.0 + r.d() * 10.0)
                val ma = r.d() * 2 * PI
                val moon = PlanetSpec.make(this, list.size, Rng.mix(seed, i.toLong() * 31 + 17 + mi),
                    px + cos(ma) * mr, py + (r.d() - 0.5) * spec.radius * 1.4, pz + sin(ma) * mr, heat * 0.85, true, spec.index)
                list.add(moon)
            }
            orbit += (700_000.0 + r.d() * 1_100_000.0) * (0.75 + warm * 0.35) + spec.radius * 10
        }
        planets = list
        // The extras, from their own random draws (the worlds above stay as they always were)
        val e = Rng(Rng.mix(seed, 0x6A5E7))
        val oneGiant = if (e.chance(0.4f)) {
            val go = orbit + 160_000.0 + e.d() * 180_000.0
            val ga = e.d() * 2 * PI
            val gx = cos(ga) * go; val gz = sin(ga) * go
            val warm = e.chance(0.6f)
            val h = e.f()
            val a = FloatArray(3); val b = FloatArray(3)
            if (warm) { PlanetSpec.hsv(0.04f + h * 0.09f, 0.35f + e.f() * 0.3f, 0.85f, a); PlanetSpec.hsv(0.02f + h * 0.08f, 0.55f + e.f() * 0.3f, 0.55f, b) }
            else { PlanetSpec.hsv(0.5f + h * 0.15f, 0.25f + e.f() * 0.3f, 0.85f, a); PlanetSpec.hsv(0.55f + h * 0.12f, 0.45f + e.f() * 0.3f, 0.6f, b) }
            GiantSpec(gx, gx * tiltX + gz * tiltZ, gz, 38_000.0 + e.d() * 30_000.0, a, b, e.f() * 100f, e.chance(0.55f), "$name Major")
        } else null
        giants = listOfNotNull(oneGiant)
        belt = if (starKind != Galaxy.STAR_HOLE && e.chance(0.42f)) {
            // A circular meteor field between the worlds, the way the asteroid belt sits between the planets
            val inner = list.filter { !it.moon }.map { kotlin.math.sqrt(it.x * it.x + it.z * it.z) }.sorted()
            val k = e.int(inner.size)
            val r0 = if (k + 1 < inner.size) (inner[k] + inner[k + 1]) / 2 else inner[k] + 90_000.0
            BeltSpec(r0, 70_000.0 + e.d() * 110_000.0, 22_000.0 + e.d() * 24_000.0, Rng.mix(seed, 0xBE17))
        } else null
        // A cloud of meteorites in some systems, not most
        meteors = if (starKind != Galaxy.STAR_HOLE && e.chance(0.48f)) {
            val worlds = list.filter { !it.moon }
            val host = worlds[e.int(worlds.size)]
            val ang = e.d() * 2 * PI
            val dist = sqrt(host.x * host.x + host.z * host.z) * (0.55 + e.d() * 0.5)
            val mx = cos(ang) * dist; val mz = sin(ang) * dist
            MeteorSpec(mx, (e.d() - 0.5) * dist * 0.15, mz, 140_000.0 + e.d() * 220_000.0, Rng.mix(seed, 0x3E7E01))
        } else null
        nebula = if (e.chance(0.45f)) {
            val reach = list.maxOf { sqrt(it.x * it.x + it.z * it.z) }
            val na = e.d() * 2 * PI; val nd = reach * (0.3 + e.d() * 0.55)
            val h = e.f()
            val a = FloatArray(3); val b = FloatArray(3)
            PlanetSpec.hsv(h, 0.85f, 1f, a); PlanetSpec.hsv(h + 0.06f + e.f() * 0.12f, 0.8f, 0.95f, b)
            NebulaSpec(cos(na) * nd, (e.d() - 0.5) * reach * 0.08, sin(na) * nd, reach * (0.22 + e.d() * 0.28), a, b, e.f() * 100f)
        } else null
        dust = if (starKind == Galaxy.STAR_HOLE) emptyList() else {
            val reach = list.maxOf { sqrt(it.x * it.x + it.z * it.z) }.coerceAtLeast(200_000.0)
            val n = 7 + e.int(3)
            val clouds = ArrayList<NebulaSpec>(n)
            for (i in 0 until n) {
                val ang = e.d() * 2 * PI
                val dist = reach * (0.12 + e.d() * 0.8)
                val rad = 180_000.0 + e.d() * 280_000.0
                val h = e.f()
                val ca = FloatArray(3); val cb = FloatArray(3)
                PlanetSpec.hsv(h, 0.32f + e.f() * 0.38f, 0.62f + e.f() * 0.32f, ca)
                PlanetSpec.hsv(h + 0.08f, 0.18f + e.f() * 0.2f, 0.4f + e.f() * 0.25f, cb)
                clouds.add(NebulaSpec(cos(ang) * dist, (e.d() - 0.5) * reach * 0.1, sin(ang) * dist, rad, ca, cb, e.f() * 100f))
            }
            clouds
        }
        val outer = Rng(Rng.mix(seed, 0xB017))
        kuiper = if (starKind == Galaxy.STAR_HOLE || !outer.chance(0.4f)) null else {
            val last = list.filter { !it.moon }.maxOf { kotlin.math.sqrt(it.x * it.x + it.z * it.z) }
            BeltSpec(last * (1.55 + outer.d() * 0.4) + 140_000.0, 90_000.0 + outer.d() * 120_000.0, 28_000.0 + outer.d() * 30_000.0, Rng.mix(seed, 0xB017))
        }
        }
    }

    /** How strongly this star warms its worlds (a blue giant's habitable band sits farther out). */
    private fun starWarmth(): Double {
        val k = when (starKind) {
            Galaxy.STAR_BLUE -> 1.7; Galaxy.STAR_WHITE -> 1.3; Galaxy.STAR_YELLOW -> 1.0
            Galaxy.STAR_GREEN -> 1.05; Galaxy.STAR_ORANGE -> 0.78; Galaxy.STAR_RED -> 0.48; else -> 0.3
        }
        return k * when (dwarf) { 1 -> 0.42; 2 -> 0.32; else -> 1.0 }
    }

    companion object {
        /** How many planets and moons a system has, without making them (for the galaxy's count). */
        fun countWorlds(seed: Long): Int {
            val r = Rng(seed)
            val count = 5 + r.int(4)
            r.d(); r.d(); r.d()
            var n = count
            for (i in 0 until count) {
                r.d(); r.d()
                val moons = if (r.chance(0.16f)) 2 else if (r.chance(0.55f)) 1 else 0
                n += moons
                repeat(moons) { r.d(); r.d(); r.d() }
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
                when (r.int(7)) { 0, 1 -> Kind.BARREN; 2 -> Kind.FROZEN; 3 -> Kind.GLACIAL; 4 -> Kind.VOLCANIC; 5 -> Kind.SCORCHED; else -> Kind.EXOTIC }
            } else when {
                heat > 0.84 -> when (r.int(5)) { 0, 1 -> Kind.SCORCHED; 2 -> Kind.VOLCANIC; 3 -> Kind.DESERT; else -> Kind.BARREN }
                heat > 0.64 -> when (r.int(6)) { 0, 1 -> Kind.DESERT; 2 -> Kind.SCORCHED; 3 -> Kind.TOXIC; 4 -> Kind.BARREN; else -> Kind.VOLCANIC }
                heat > 0.40 -> when (r.int(8)) { 0, 1 -> Kind.LUSH; 2 -> Kind.OCEAN; 3 -> Kind.MARSH; 4 -> Kind.FUNGAL; 5 -> Kind.EXOTIC; 6 -> Kind.TOXIC; else -> Kind.DESERT }
                heat > 0.20 -> when (r.int(6)) { 0 -> Kind.LUSH; 1 -> Kind.FROZEN; 2 -> Kind.GLACIAL; 3 -> Kind.BARREN; 4 -> Kind.FUNGAL; else -> Kind.EXOTIC }
                else -> when (r.int(5)) { 0, 1 -> Kind.FROZEN; 2 -> Kind.GLACIAL; 3 -> Kind.BARREN; else -> Kind.EXOTIC }
            }
            val radius = when {
                moon -> 2200.0 + r.d() * 3400.0
                r.chance(0.32f) -> 3400.0 + r.d() * 2800.0
                else -> 7800.0 + r.d() * 9000.0
            }
            val p = PlanetSpec(sys, index, seed, Names.planet(seed), kind, moon, parent, x, y, z, radius)
            p.setUp(r)
            return p
        }

        /** A world with a chosen name and kind (the real Solar System). */
        fun makeFixed(sys: StarSystem, index: Int, seed: Long, name: String, kind: Kind, moon: Boolean, parent: Int, x: Double, y: Double, z: Double, radius: Double): PlanetSpec {
            val p = PlanetSpec(sys, index, seed, name, kind, moon, parent, x, y, z, radius)
            p.setUp(Rng(seed))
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
            Kind.SCORCHED -> {
                liquid = Liquid.NONE
                continentAmp = R * 0.02f; continentBias = 0.28f
                mountainAmp = R * (0.02f + r.f() * 0.025f); hillAmp = R * 0.004f; detailAmp = 2.5f
                craterAmp = R * 0.006f; craterFill = 0.2f
                set(low, 0.42f, 0.16f, 0.08f); set(high, 0.28f, 0.1f, 0.06f); set(alt, 0.55f, 0.22f, 0.08f)
                set(beach, 0.35f, 0.14f, 0.07f); set(rock, 0.18f, 0.08f, 0.05f)
                set(deep, 0.4f, 0.08f, 0.02f); set(shallow, 0.7f, 0.25f, 0.08f)
                tint = floatArrayOf(1f, 0.42f, 0.22f)
                haze = 0.02f; depth = 0.04f
                cloudCover = r.f() * 0.12f
                snowLine = 2f; polarSnow = 2f
                weather = "Scorched rock, no rain"
            }
            Kind.MARSH -> {
                liquid = Liquid.WATER
                continentAmp = R * 0.02f; continentBias = -0.18f
                mountainAmp = R * (0.012f + r.f() * 0.012f); hillAmp = R * 0.004f; detailAmp = 3f
                hsv(0.18f + r.f() * 0.08f, 0.45f, 0.32f, low)
                hsv(0.22f, 0.35f, 0.28f, high)
                hsv(0.12f, 0.4f, 0.3f, alt)
                set(beach, 0.35f, 0.32f, 0.2f)
                hsv(0.08f, 0.25f, 0.28f, rock)
                set(deep, 0.02f, 0.08f, 0.05f); set(shallow, 0.15f, 0.35f, 0.18f)
                tint = floatArrayOf(0.55f, 0.7f, 0.45f)
                haze = 0.012f
                cloudCover = 0.45f + r.f() * 0.4f
                snowLine = 2f; polarSnow = 0.95f
                weather = "Wet, with long rains"
            }
            Kind.FUNGAL -> {
                liquid = if (r.chance(0.4f)) Liquid.WATER else Liquid.NONE
                continentAmp = R * 0.025f; continentBias = 0.05f
                mountainAmp = R * (0.015f + r.f() * 0.02f); hillAmp = R * 0.006f; detailAmp = 4f
                hsv(0.78f + r.f() * 0.1f, 0.45f, 0.42f, low)
                hsv(0.08f, 0.55f, 0.4f, high)
                hsv(0.85f, 0.4f, 0.35f, alt)
                hsv(0.1f, 0.3f, 0.55f, beach)
                hsv(0.75f, 0.2f, 0.3f, rock)
                set(deep, 0.12f, 0.05f, 0.16f); set(shallow, 0.45f, 0.2f, 0.55f)
                tint = floatArrayOf(0.7f, 0.4f, 0.85f)
                haze = 0.016f
                cloudCover = 0.3f + r.f() * 0.4f
                hsv(0.8f, 0.2f, 0.85f, cloudColor)
                snowLine = 2f; polarSnow = 2f
                weather = "Spore haze"
            }
            Kind.GLACIAL -> {
                liquid = Liquid.ICE
                continentAmp = R * 0.02f; continentBias = 0.05f
                mountainAmp = R * (0.02f + r.f() * 0.02f); hillAmp = R * 0.004f; detailAmp = 2f
                craterAmp = R * 0.004f; craterFill = 0.8f
                hsv(0.55f, 0.18f, 0.95f, low)
                hsv(0.58f, 0.25f, 0.8f, high)
                hsv(0.52f, 0.1f, 0.9f, alt)
                set(beach, 0.8f, 0.92f, 1f)
                hsv(0.58f, 0.15f, 0.55f, rock)
                set(deep, 0.15f, 0.45f, 0.7f); set(shallow, 0.55f, 0.85f, 0.98f)
                tint = floatArrayOf(0.55f, 0.8f, 1f)
                cloudCover = 0.2f + r.f() * 0.35f
                snowLine = 0.15f; polarSnow = 0.35f
                weather = "Ice and pale sun"
            }
        }
        // A second look, from its own draw, so the kind of world stays the same and the ground still changes
        val look = Rng(seed xor 0x10CCE1)
        when (kind) {
            Kind.LUSH -> if (look.chance(0.34f)) {
                mountainAmp *= 1.4f; cloudCover = (cloudCover + 0.28f).coerceAtMost(0.92f); weather = "Rainforest, thick and wet"
            } else if (look.chance(0.5f)) {
                mountainAmp *= 0.55f; hillAmp *= 1.5f; weather = "Open meadow"
            }
            Kind.DESERT -> if (look.chance(0.4f)) {
                duneAmp *= 1.7f; weather = "High dunes"
            } else if (look.chance(0.5f)) {
                duneAmp *= 0.25f; terrace = 70f + look.f() * 40f; weather = "Salt flats"
            }
            Kind.OCEAN -> if (look.chance(0.45f)) { continentBias -= 0.12f; weather = "Deep ocean, scattered isles" }
            Kind.FROZEN -> if (look.chance(0.4f)) { mountainAmp *= 1.45f; weather = "Ice cliffs" }
            Kind.VOLCANIC -> if (look.chance(0.4f)) { craterAmp *= 1.8f; weather = "Crater fields and lava" }
            Kind.MARSH -> if (look.chance(0.5f)) { cloudCover = (cloudCover + 0.2f).coerceAtMost(0.95f); weather = "Sodden marsh" }
            Kind.FUNGAL -> if (look.chance(0.5f)) { weather = "A forest of giant mushrooms" }
            Kind.SCORCHED -> if (look.chance(0.45f)) { duneAmp = (duneAmp + 18f); weather = "Glass and cinders" }
            else -> {}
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
        // Rings on some worlds only: about one in six, so many systems have none
        if (!moon && r.chance(0.16f)) {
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
