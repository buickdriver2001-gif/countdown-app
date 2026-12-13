package com.wanderstar.app

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The real neighbourhood, in the first universe only. Galaxy 0 is the Milky Way. The Sun and the nearest
 * stars sit at their real distances from each other. Andromeda and the other nearby galaxies sit at their
 * real distances from the Milky Way. The wider Milky Way is still drawn small enough to cross.
 */
object RealSky {
    const val SOL = 0
    const val ANDROMEDA = 1

    class GalaxyInfo(val name: String, val raDeg: Double, val decDeg: Double, val mly: Double, val arms: Int, val size: Float)

    private val galaxies = arrayOf(
        GalaxyInfo("Andromeda", 10.6847, 41.269, 2.50, 2, 1.15f),
        GalaxyInfo("Triangulum", 23.462, 30.660, 2.73, 2, 0.55f),
        GalaxyInfo("Large Magellanic Cloud", 80.894, -69.756, 0.163, 1, 0.28f),
        GalaxyInfo("Small Magellanic Cloud", 13.187, -72.828, 0.200, 0, 0.18f),
        GalaxyInfo("Sagittarius Dwarf", 283.83, -30.55, 0.070, 0, 0.08f),
        GalaxyInfo("Canis Major Dwarf", 108.15, -27.67, 0.025, 0, 0.06f),
        GalaxyInfo("Draco Dwarf", 260.05, 57.92, 0.260, 0, 0.07f),
        GalaxyInfo("Ursa Minor Dwarf", 227.29, 67.22, 0.225, 0, 0.06f),
        GalaxyInfo("Sculptor Dwarf", 15.04, -33.71, 0.290, 0, 0.07f),
        GalaxyInfo("Carina Dwarf", 100.40, -50.97, 0.330, 0, 0.07f),
        GalaxyInfo("Fornax Dwarf", 39.99, -34.45, 0.460, 0, 0.08f),
        GalaxyInfo("Leo II", 168.37, 22.15, 0.690, 0, 0.07f),
        GalaxyInfo("Leo I", 152.12, 12.31, 0.820, 0, 0.08f),
        GalaxyInfo("Barnard's Galaxy", 296.24, -14.80, 1.63, 0, 0.16f),
        GalaxyInfo("NGC 185", 9.74, 48.337, 2.01, 0, 0.10f),
        GalaxyInfo("IC 10", 5.10, 59.30, 2.20, 0, 0.10f),
        GalaxyInfo("NGC 147", 8.30, 48.509, 2.20, 0, 0.10f),
        GalaxyInfo("IC 1613", 16.20, 2.13, 2.38, 0, 0.12f),
        GalaxyInfo("M32", 10.675, 40.865, 2.48, 0, 0.09f),
        GalaxyInfo("M110", 10.092, 41.685, 2.69, 0, 0.12f),
    )

    class StarInfo(val name: String, val kind: Int, val raDeg: Double, val decDeg: Double, val ly: Double)

    /** The Sun first, then the nearest real stars. Offsets are from the Sun, in light years. */
    private val stars = arrayOf(
        StarInfo("Sol", Galaxy.STAR_YELLOW, 0.0, 0.0, 0.0),
        StarInfo("Proxima Centauri", Galaxy.STAR_RED, 217.45, -62.68, 4.24),
        StarInfo("Alpha Centauri", Galaxy.STAR_YELLOW, 219.90, -60.83, 4.37),
        StarInfo("Barnard's Star", Galaxy.STAR_RED, 269.45, 4.67, 5.96),
        StarInfo("Wolf 359", Galaxy.STAR_RED, 164.12, 7.02, 7.86),
        StarInfo("Lalande 21185", Galaxy.STAR_RED, 165.83, 35.97, 8.31),
        StarInfo("Sirius", Galaxy.STAR_WHITE, 101.29, -16.72, 8.60),
        StarInfo("UV Ceti", Galaxy.STAR_RED, 24.75, -17.95, 8.73),
        StarInfo("Ross 154", Galaxy.STAR_RED, 282.45, -23.83, 9.69),
        StarInfo("Ross 248", Galaxy.STAR_RED, 355.48, 44.18, 10.32),
        StarInfo("Epsilon Eridani", Galaxy.STAR_ORANGE, 53.23, -9.46, 10.48),
        StarInfo("Ross 128", Galaxy.STAR_RED, 176.94, 0.80, 11.01),
        StarInfo("Procyon", Galaxy.STAR_WHITE, 114.825, 5.225, 11.46),
        StarInfo("Tau Ceti", Galaxy.STAR_YELLOW, 26.02, -15.94, 11.91),
        StarInfo("Epsilon Indi", Galaxy.STAR_ORANGE, 330.84, -56.79, 11.87),
        StarInfo("Altair", Galaxy.STAR_WHITE, 297.70, 8.87, 16.73),
        StarInfo("Vega", Galaxy.STAR_WHITE, 279.23, 38.78, 25.04),
        StarInfo("Fomalhaut", Galaxy.STAR_WHITE, 344.41, -29.62, 25.13),
    )

    fun placeStars(x: FloatArray, y: FloatArray, z: FloatArray, kind: IntArray): Unit = layStars(x, y, z, kind)
    fun placeGalaxies(x: FloatArray, y: FloatArray, z: FloatArray): Unit = layGalaxies(x, y, z)
    fun arms(g: Int): Int? = armsOf(g)
    fun size(g: Int): Float? = sizeOf(g)
    /** Leave the star count alone so the rest of the galaxy stays as it was. */
    fun stars(@Suppress("UNUSED_PARAMETER") g: Int): Int? = null
    fun fact(g: Int): GalaxyInfo? = if (Universe.current == 0 && g - 1 in galaxies.indices) galaxies[g - 1] else null
    fun forcedDwarf(i: Int): Int? = dwarfOf(i)
    fun sol(sys: StarSystem): SolBuilt = makeSol(sys)
    fun milkyWay(): Boolean = Universe.current == 0 && Galaxy.index == 0
    fun isSol(system: Int): Boolean = milkyWay() && system == SOL

    fun starName(i: Int): String? = if (milkyWay() && i in stars.indices) stars[i].name else null
    fun starKind(i: Int): Int? = if (milkyWay() && i in stars.indices) stars[i].kind else null
    /** Named stars keep the kind above. Null means the usual random dwarf roll. */
    fun dwarfOf(i: Int): Int? = if (milkyWay() && i in stars.indices) 0 else null

    fun galaxyName(g: Int): String? = if (Universe.current == 0 && g - 1 in galaxies.indices) galaxies[g - 1].name else null
    fun armsOf(g: Int): Int? = if (Universe.current == 0 && g == 0) 4 else if (Universe.current == 0 && g - 1 in galaxies.indices) galaxies[g - 1].arms else null
    fun sizeOf(g: Int): Float? = if (Universe.current == 0 && g == 0) 1f else if (Universe.current == 0 && g - 1 in galaxies.indices) galaxies[g - 1].size else null

    /** Drops the real stars onto the Milky Way chart, at true distances from the Sun. */
    fun layStars(x: FloatArray, y: FloatArray, z: FloatArray, kind: IntArray) {
        if (x.size < stars.size + 1) return
        val sx = 640f; val sy = 18f; val sz = 210f
        for (i in stars.indices) {
            val s = stars[i]
            val o = if (s.ly <= 0.0) floatArrayOf(0f, 0f, 0f) else offset(s.raDeg, s.decDeg, s.ly)
            x[i] = sx + o[0]; y[i] = sy + o[1]; z[i] = sz + o[2]
            kind[i] = s.kind
        }
    }

    /** Puts the Local Group where it really is, in millions of light years from the Milky Way. */
    fun layGalaxies(x: FloatArray, y: FloatArray, z: FloatArray) {
        for (i in galaxies.indices) {
            val g = i + 1
            if (g >= x.size) break
            val o = offset(galaxies[i].raDeg, galaxies[i].decDeg, galaxies[i].mly)
            x[g] = o[0]; y[g] = o[1]; z[g] = o[2]
        }
    }

    /**
     * Galactic cartesian offset. x toward the centre, y to the north galactic pole, z along the rotation.
     * [dist] is in the same unit the caller wants back (light years, or millions of them).
     */
    private fun offset(raDeg: Double, decDeg: Double, dist: Double): FloatArray {
        val ra = Math.toRadians(raDeg)
        val dec = Math.toRadians(decDeg)
        val poleRa = Math.toRadians(192.85948)
        val poleDec = Math.toRadians(27.12825)
        val node = Math.toRadians(122.93192)
        val sinB = sin(dec) * sin(poleDec) + cos(dec) * cos(poleDec) * cos(ra - poleRa)
        val b = asin(sinB.coerceIn(-1.0, 1.0))
        val yy = cos(dec) * sin(ra - poleRa)
        val xx = sin(dec) * cos(poleDec) - cos(dec) * sin(poleDec) * cos(ra - poleRa)
        val l = node - atan2(yy, xx)
        val cb = cos(b)
        return floatArrayOf((dist * cb * cos(l)).toFloat(), (dist * sin(b)).toFloat(), (dist * cb * sin(l)).toFloat())
    }

    class SolBuilt(
        val starRadius: Double,
        val planets: List<PlanetSpec>,
        val giants: List<GiantSpec>,
        val belt: BeltSpec,
        val kuiper: BeltSpec,
    )

    /** The Sun, the eight planets, the Moon and the main moons. Distances keep the real order. Sizes are big enough to land on. */
    fun makeSol(sys: StarSystem): SolBuilt {
        val au = 780_000.0
        val list = ArrayList<PlanetSpec>()
        fun world(name: String, kind: Kind, auDist: Double, ang: Double, radius: Double, moon: Boolean, parent: Int, yLift: Double = 0.0): PlanetSpec {
            val x = cos(ang) * auDist * au
            val z = sin(ang) * auDist * au
            val p = PlanetSpec.makeFixed(sys, list.size, Rng.mix(sys.seed, list.size * 97L + 3), name, kind, moon, parent, x, yLift, z, radius)
            list.add(p)
            return p
        }
        val mercury = world("Mercury", Kind.BARREN, 0.39, 0.4, 2440.0, false, -1)
        val venus = world("Venus", Kind.SCORCHED, 0.72, 1.2, 6050.0, false, -1)
        val earth = world("Earth", Kind.LUSH, 1.0, 2.15, 6371.0, false, -1)
        world("The Moon", Kind.BARREN, 0.0, 0.0, 1740.0, true, earth.index).let { list.removeAt(list.lastIndex) }
        list.add(PlanetSpec.makeFixed(sys, list.size, Rng.mix(sys.seed, 40), "The Moon", Kind.BARREN, true, earth.index,
            earth.x + 70_000.0, earth.y + 4_000.0, earth.z + 18_000.0, 1740.0))
        val mars = world("Mars", Kind.DESERT, 1.52, 3.5, 3390.0, false, -1)
        list.add(PlanetSpec.makeFixed(sys, list.size, Rng.mix(sys.seed, 51), "Phobos", Kind.BARREN, true, mars.index, mars.x + 18_000, mars.y + 2_000, mars.z + 6_000, 700.0))
        list.add(PlanetSpec.makeFixed(sys, list.size, Rng.mix(sys.seed, 52), "Deimos", Kind.BARREN, true, mars.index, mars.x - 22_000, mars.y - 3_000, mars.z + 14_000, 520.0))
        paint(mercury, 0.45f, 0.42f, 0.40f, "Airless and scorched", false)
        paint(venus, 0.86f, 0.72f, 0.42f, "Thick yellow cloud. Crushing heat", true)
        paintEarth(earth)
        paint(mars, 0.72f, 0.32f, 0.18f, "Thin air, cold and red", true)
        venus.cloudCover = 0.92f
        mars.cloudCover = 0.08f
        mercury.craterAmp = 40f
        mercury.hasAir = false

        fun giant(name: String, auDist: Double, ang: Double, radius: Double, rings: Boolean, ar: Float, ag: Float, ab: Float, br: Float, bg: Float, bb: Float): GiantSpec {
            val a = lin(ar, ag, ab); val b = lin(br, bg, bb)
            return GiantSpec(cos(ang) * auDist * au, sin(ang * 0.2) * 40_000.0, sin(ang) * auDist * au, radius, a, b, (ang * 10).toFloat(), rings, name)
        }
        val jupiter = giant("Jupiter", 5.20, 4.6, 48_000.0, false, 0.86f, 0.75f, 0.58f, 0.62f, 0.38f, 0.22f)
        val saturn = giant("Saturn", 9.58, 5.5, 40_000.0, true, 0.90f, 0.82f, 0.62f, 0.72f, 0.58f, 0.36f)
        val uranus = giant("Uranus", 19.2, 1.05, 26_000.0, false, 0.70f, 0.88f, 0.90f, 0.45f, 0.70f, 0.78f)
        val neptune = giant("Neptune", 30.1, 2.7, 25_000.0, false, 0.25f, 0.40f, 0.85f, 0.10f, 0.22f, 0.55f)
        // Landable moons, parked just outside each giant
        fun gmoon(name: String, kind: Kind, g: GiantSpec, dist: Double, ang: Double, radius: Double) {
            list.add(PlanetSpec.makeFixed(sys, list.size, Rng.mix(sys.seed, list.size * 13L + 9), name, kind, true, -1,
                g.x + cos(ang) * dist, g.y + sin(ang) * dist * 0.2, g.z + sin(ang) * dist, radius))
        }
        gmoon("Io", Kind.VOLCANIC, jupiter, 160_000.0, 0.4, 1820.0)
        gmoon("Europa", Kind.FROZEN, jupiter, 210_000.0, 1.7, 1560.0)
        gmoon("Ganymede", Kind.GLACIAL, jupiter, 280_000.0, 3.1, 2630.0)
        gmoon("Callisto", Kind.BARREN, jupiter, 360_000.0, 4.8, 2410.0)
        gmoon("Titan", Kind.EXOTIC, saturn, 180_000.0, 0.8, 2575.0)
        gmoon("Enceladus", Kind.FROZEN, saturn, 120_000.0, 2.4, 900.0)
        val pluto = world("Pluto", Kind.FROZEN, 39.5, 4.1, 1188.0, false, -1, 80_000.0)
        paint(pluto, 0.72f, 0.62f, 0.52f, "A dwarf planet. Frozen", true)
        list.add(PlanetSpec.makeFixed(sys, list.size, Rng.mix(sys.seed, 90), "Charon", Kind.FROZEN, true, pluto.index,
            pluto.x + 22_000, pluto.y + 2_000, pluto.z - 8_000, 606.0))

        val belt = BeltSpec(2.7 * au, 0.55 * au, 40_000.0, Rng.mix(sys.seed, 0xBE17))
        val kuiper = BeltSpec(48.0 * au, 6.0 * au, 80_000.0, Rng.mix(sys.seed, 0xB017))
        return SolBuilt(52_000.0, list, listOf(jupiter, saturn, uranus, neptune), belt, kuiper)
    }

    private fun lin(r: Float, g: Float, b: Float) = floatArrayOf(r.pow(2.2f), g.pow(2.2f), b.pow(2.2f))

    private fun paint(p: PlanetSpec, r: Float, g: Float, b: Float, weather: String, air: Boolean) {
        val c = lin(r, g, b)
        p.low[0] = c[0]; p.low[1] = c[1]; p.low[2] = c[2]
        p.high[0] = c[0] * 0.72f; p.high[1] = c[1] * 0.72f; p.high[2] = c[2] * 0.72f
        p.alt[0] = c[0] * 0.85f; p.alt[1] = c[1] * 0.8f; p.alt[2] = c[2] * 0.75f
        p.rock[0] = c[0] * 0.4f; p.rock[1] = c[1] * 0.38f; p.rock[2] = c[2] * 0.35f
        p.weather = weather
        p.hasAir = air
        if (!air) p.cloudCover = 0f
    }

    private fun paintEarth(p: PlanetSpec) {
        val grass = lin(0.22f, 0.45f, 0.16f)
        val dirt = lin(0.45f, 0.36f, 0.22f)
        p.low[0] = grass[0]; p.low[1] = grass[1]; p.low[2] = grass[2]
        p.high[0] = dirt[0]; p.high[1] = dirt[1]; p.high[2] = dirt[2]
        p.alt[0] = grass[0] * 0.8f; p.alt[1] = grass[1]; p.alt[2] = grass[2] * 0.7f
        val deep = lin(0.02f, 0.08f, 0.22f)
        val shallow = lin(0.08f, 0.45f, 0.55f)
        p.deep[0] = deep[0]; p.deep[1] = deep[1]; p.deep[2] = deep[2]
        p.shallow[0] = shallow[0]; p.shallow[1] = shallow[1]; p.shallow[2] = shallow[2]
        p.liquid = Liquid.WATER
        p.continentBias = 0.02f
        p.cloudCover = 0.45f
        p.weather = "Blue skies and liquid water"
        p.gravity = 9.8f
        p.hasAir = true
    }
}
