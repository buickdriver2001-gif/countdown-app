package com.gamehub.app

import android.content.Context
import android.graphics.Color

/**
 * What a spinning object is made of: how its lit and shaded sides look, how see-through it is, its edges, the
 * glow behind it, and whether it catches a glint now and then. [tint] materials take on a colour chosen in Object
 * Studio (keeping their own lightness).
 */
class Material(
    val id: String, val name: String,
    /** The colour of a face in shadow, and fully lit. */ val lo: Int, val hi: Int,
    /** Added on the shiniest spots (rgb), and how tight those spots are. */ val spec: Int, val specPow: Int,
    /** How solid a face is in shadow, and fully lit (255: not see-through at all). */ val aLo: Int, val aHi: Int,
    /** The far side, seen through the glass (alpha 0: not seen). */ val back: Int,
    /** The edges (argb), and the soft glow along them (argb). */ val edge: Int, val edgeGlow: Int,
    /** The glow behind the object (rgb) and how strong (0..255). */ val glow: Int, val glowA: Int,
    val twinkle: Boolean, val tips: Boolean, val tint: Boolean
) {
    val seeThrough get() = aLo < 255

    /** This material taken to [hue] (0..360), each colour keeping its lightness; [hue] < 0: as it is. */
    fun tinted(hue: Float): Material {
        if (hue < 0f || !tint) return this
        fun h(c: Int): Int {
            val hsv = FloatArray(3); Color.colorToHSV(c, hsv)
            hsv[0] = hue
            if (hsv[2] > 0.08f) hsv[1] = hsv[1].coerceAtLeast(0.38f)
            return Color.HSVToColor(Color.alpha(c), hsv)
        }
        return Material(id, name, h(lo), h(hi), spec, specPow, aLo, aHi, h(back), h(edge), h(edgeGlow), h(glow), glowA, twinkle, tips, tint)
    }

    companion object {
        private fun a(al: Int, r: Int, g: Int, b: Int) = Color.argb(al, r, g, b)
        private fun c(r: Int, g: Int, b: Int) = Color.rgb(r, g, b)

        /** The original: blue glass, exactly as the crystals always looked. */
        val GLASS = Material("glass", "Glass", c(110, 160, 255), c(230, 240, 255), c(25, 15, 0), 4, 70, 180,
            a(34, 120, 170, 255), a(150, 190, 220, 255), a(40, 120, 180, 255), c(110, 170, 255), 175, true, true, true)

        val ALL = listOf(
            GLASS,
            Material("ice", "Ice", c(150, 200, 235), c(240, 250, 255), c(15, 5, 0), 4, 90, 200,
                a(40, 170, 215, 240), a(170, 220, 240, 255), a(50, 160, 220, 255), c(170, 220, 255), 150, true, true, true),
            Material("amethyst", "Amethyst", c(120, 60, 200), c(225, 180, 255), c(30, 20, 10), 4, 85, 195,
                a(40, 150, 90, 230), a(150, 215, 170, 255), a(45, 170, 90, 255), c(170, 90, 255), 165, true, true, true),
            Material("emerald", "Emerald", c(20, 140, 80), c(170, 255, 200), c(20, 30, 20), 4, 85, 195,
                a(40, 60, 190, 120), a(150, 170, 255, 200), a(45, 60, 220, 140), c(60, 230, 140), 155, true, true, true),
            Material("ruby", "Ruby", c(170, 20, 50), c(255, 170, 180), c(30, 20, 20), 4, 85, 195,
                a(40, 220, 60, 90), a(150, 255, 170, 180), a(45, 240, 60, 90), c(255, 70, 100), 160, true, true, true),
            Material("gold", "Gold", c(80, 52, 8), c(255, 214, 110), c(60, 50, 30), 6, 255, 255,
                0, a(110, 255, 236, 170), a(30, 255, 200, 80), c(255, 190, 80), 110, true, false, true),
            Material("silver", "Silver", c(52, 56, 64), c(232, 238, 248), c(40, 40, 40), 6, 255, 255,
                0, a(110, 240, 245, 255), a(25, 200, 220, 255), c(200, 215, 240), 90, true, false, true),
            Material("bronze", "Bronze", c(70, 38, 18), c(235, 160, 100), c(40, 30, 20), 5, 255, 255,
                0, a(100, 255, 200, 150), a(25, 240, 150, 90), c(240, 150, 90), 90, true, false, true),
            Material("obsidian", "Obsidian", c(10, 8, 16), c(70, 58, 96), c(150, 140, 180), 10, 255, 255,
                0, a(90, 170, 140, 255), a(30, 140, 100, 255), c(120, 80, 200), 80, true, false, true),
            Material("lava", "Lava", c(36, 8, 4), c(110, 32, 12), c(60, 20, 0), 6, 255, 255,
                0, a(230, 255, 150, 50), a(120, 255, 90, 20), c(255, 90, 30), 170, false, false, true),
            Material("neon", "Neon", c(8, 10, 22), c(30, 36, 60), c(20, 20, 30), 4, 150, 190,
                a(30, 0, 255, 220), a(255, 120, 255, 240), a(150, 60, 255, 230), c(80, 255, 230), 190, false, false, true),
            Material("pearl", "Pearl", c(165, 155, 165), c(255, 250, 246), c(30, 30, 30), 3, 255, 255,
                0, a(70, 255, 255, 255), a(20, 255, 240, 230), c(255, 240, 230), 85, true, false, true)
        )

        fun byId(id: String): Material = ALL.firstOrNull { it.id == id } ?: GLASS
    }
}

/**
 * The spinning objects as designed (Settings → Spinning objects, and Object Studio): their shape (or a mix of
 * shapes, or one drawn in the Studio), what they're made of (or a mix of materials), an optional colour, how many,
 * how big and how fast they turn, a twist and a stretch, how they're arranged (a ring, two rings, a spiral, drifting
 * about, or one big one in the middle), and their glow, sparkle and float. [version] goes up with every change, so
 * whatever draws them builds them again. Designs can be saved and picked again, and there are ready-made themes.
 */
object ObjectDesign {
    val DEFAULT_MIX: List<String> = MeshBank.MIX.toList()
    val DEFAULT_MATS = listOf("glass", "amethyst", "emerald", "ruby", "gold", "silver", "ice", "pearl")
    val LAYOUTS = listOf("ring" to "Ring", "double" to "Double ring", "spiral" to "Spiral", "drift" to "Drifting", "center" to "Centerpiece")
    const val MAX_COUNT = 12
    const val MAX_SAVED = 12

    data class Design(
        val shape: String = "crystal", val mix: Boolean = false, val mixList: List<String> = DEFAULT_MIX,
        val material: String = "glass", val mixMats: Boolean = false, val mats: List<String> = DEFAULT_MATS,
        val hue: Float = -1f, val count: Int = 7, val size: Float = 1f, val speed: Float = 1f,
        val profile: FloatArray = MeshBank.VASE, val sides: Int = 16,
        val twist: Float = 0f, val stretch: Float = 1f,
        val layout: String = "ring", val glow: Float = 1f, val sparkle: Boolean = true, val bob: Float = 1f) {
        /** The shapes the objects take, in turn. */
        fun shapes(): List<String> = if (mix) mixList.ifEmpty { DEFAULT_MIX } else listOf(shape)
        /** The materials they're made of, in turn. */
        fun materials(): List<String> = if (mixMats) mats.ifEmpty { DEFAULT_MATS } else listOf(material)
    }

    /** The original: seven blue glass crystals in a ring. */
    val ORIGINAL = Design()

    @Volatile var version = 0
        private set
    @Volatile var current = ORIGINAL
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("hub", Context.MODE_PRIVATE)

    fun load(c: Context) {
        val p = prefs(c)
        val saved = p.getString("objDesign", null)
        current = if (saved != null) decode(saved) else Design(
            // (as kept by NEXUS 1.0.5)
            shape = p.getString("objShape", "crystal")?.takeIf { it in MeshBank.SHAPE_IDS } ?: "crystal",
            material = p.getString("objMaterial", "glass")?.takeIf { id -> Material.ALL.any { it.id == id } } ?: "glass",
            hue = p.getFloat("objHue", -1f), count = p.getInt("objCount", 7).coerceIn(1, MAX_COUNT),
            size = p.getFloat("objSize", 1f).coerceIn(0.5f, 1.8f), speed = p.getFloat("objSpeed", 1f).coerceIn(0f, 3f),
            mix = p.getBoolean("objMix", false), profile = MeshBank.profileFrom(p.getString("objProfile", "")),
            sides = p.getInt("objSides", 16).coerceIn(3, 24))
        version++
    }

    fun save(c: Context, d: Design) {
        prefs(c).edit().putString("objDesign", encode(d)).apply()
        current = d
        version++
    }

    /** Back to the original: seven blue glass crystals. */
    fun reset(c: Context) = save(c, ORIGINAL)

    /** The same design (its outline compared by value). */
    fun same(a: Design, b: Design) = encode(a) == encode(b)

    fun summary(d: Design = current): String =
        (if (d.mix) "Mix of ${d.shapes().size}" else MeshBank.name(d.shape)) + " · " + (if (d.mixMats) "Mixed" else Material.byId(d.material).name)

    // ---- Kept as text: "key=value;key=value" (lists with commas)

    fun encode(d: Design): String = listOf(
        "shape=${d.shape}", "mix=${d.mix}", "mixList=${d.mixList.joinToString(",")}", "material=${d.material}",
        "mixMats=${d.mixMats}", "mats=${d.mats.joinToString(",")}", "hue=${d.hue}", "count=${d.count}", "size=${d.size}",
        "speed=${d.speed}", "profile=${MeshBank.profileText(d.profile)}", "sides=${d.sides}", "twist=${d.twist}",
        "stretch=${d.stretch}", "layout=${d.layout}", "glow=${d.glow}", "sparkle=${d.sparkle}", "bob=${d.bob}").joinToString(";")

    fun decode(s: String): Design {
        val m = HashMap<String, String>()
        for (part in s.split(';')) { val i = part.indexOf('='); if (i > 0) m[part.substring(0, i)] = part.substring(i + 1) }
        fun f(k: String, def: Float, lo: Float, hi: Float) = (m[k]?.toFloatOrNull() ?: def).coerceIn(lo, hi)
        fun b(k: String, def: Boolean) = m[k]?.toBooleanStrictOrNull() ?: def
        val shapes = m["mixList"]?.split(',')?.filter { it in MeshBank.SHAPE_IDS }?.take(MAX_COUNT).orEmpty()
        val mats = m["mats"]?.split(',')?.filter { id -> Material.ALL.any { it.id == id } }?.take(MAX_COUNT).orEmpty()
        return Design(
            shape = m["shape"]?.takeIf { it in MeshBank.SHAPE_IDS } ?: "crystal",
            mix = b("mix", false), mixList = shapes.ifEmpty { DEFAULT_MIX },
            material = m["material"]?.takeIf { id -> Material.ALL.any { it.id == id } } ?: "glass",
            mixMats = b("mixMats", false), mats = mats.ifEmpty { DEFAULT_MATS },
            hue = f("hue", -1f, -1f, 360f), count = (m["count"]?.toIntOrNull() ?: 7).coerceIn(1, MAX_COUNT),
            size = f("size", 1f, 0.5f, 1.8f), speed = f("speed", 1f, 0f, 3f),
            profile = MeshBank.profileFrom(m["profile"]), sides = (m["sides"]?.toIntOrNull() ?: 16).coerceIn(3, 24),
            twist = f("twist", 0f, -360f, 360f), stretch = f("stretch", 1f, 0.6f, 1.6f),
            layout = m["layout"]?.takeIf { l -> LAYOUTS.any { it.first == l } } ?: "ring",
            glow = f("glow", 1f, 0f, 2f), sparkle = b("sparkle", true), bob = f("bob", 1f, 0f, 2f))
    }

    // ---- Saved designs (Object Studio → Saved): name and design, newest first

    class Saved(val name: String, val design: Design)

    fun savedList(c: Context): List<Saved> = prefs(c).getString("objSaved", "").orEmpty().lineSequence().mapNotNull { l ->
        val i = l.indexOf('\t'); if (i <= 0) null else Saved(l.substring(0, i), decode(l.substring(i + 1)))
    }.toList()

    private fun keepSaved(c: Context, l: List<Saved>) =
        prefs(c).edit().putString("objSaved", l.take(MAX_SAVED).joinToString("\n") { it.name + "\t" + encode(it.design) }).apply()

    /** Saves [d] (as "My design N"); returns its name, or null if there's no room left. */
    fun saveAs(c: Context, d: Design): String? {
        val l = savedList(c)
        if (l.size >= MAX_SAVED) return null
        var n = l.size + 1
        while (l.any { it.name == "My design $n" }) n++
        val name = "My design $n"
        keepSaved(c, listOf(Saved(name, d)) + l)
        return name
    }

    fun deleteSaved(c: Context, name: String) = keepSaved(c, savedList(c).filter { it.name != name })

    // ---- Ready-made themes

    class Theme(val name: String, val about: String, val design: Design)

    val THEMES = listOf(
        Theme("Original crystals", "Seven blue glass crystals", ORIGINAL),
        Theme("Royal treasure", "Crowns, coins, rings and keys in gold", Design(mix = true,
            mixList = listOf("crown", "coin", "ring", "key", "chalice", "diamond"), material = "gold", count = 9, sparkle = true)),
        Theme("Frost palace", "Ice crystals in two rings", Design(mix = true,
            mixList = listOf("crystal", "shard", "diamond", "d8", "gem"), material = "ice", count = 10, layout = "double")),
        Theme("Dragon forge", "Swords, shields and dragon eggs, red hot", Design(mix = true,
            mixList = listOf("sword", "shield", "egg", "bolt", "crown"), mixMats = true, mats = listOf("lava", "bronze", "obsidian", "gold"),
            count = 9, layout = "spiral", glow = 1.6f)),
        Theme("Arcane library", "Orbs, potions and runes drifting about", Design(mix = true,
            mixList = listOf("orb", "potion", "rune", "moon", "star", "hourglass"), mixMats = true,
            mats = listOf("amethyst", "glass", "pearl", "neon"), count = 8, layout = "drift", bob = 2f)),
        Theme("Neon arcade", "Dice and lightning in neon", Design(mix = true,
            mixList = listOf("d20", "d12", "d8", "cube", "bolt", "star"), material = "neon", count = 10, layout = "double", speed = 1.5f, sparkle = false)),
        Theme("Enchanted garden", "Mushrooms, hearts and eggs", Design(mix = true,
            mixList = listOf("mushroom", "heart", "egg", "moon", "star"), mixMats = true, mats = listOf("emerald", "pearl", "ruby", "amethyst"),
            count = 8, layout = "drift")),
        Theme("Deep space", "Planets and moons in a spiral", Design(mix = true,
            mixList = listOf("planet", "moon", "star", "orb", "d20"), mixMats = true, mats = listOf("obsidian", "silver", "neon", "pearl"),
            count = 9, layout = "spiral", speed = 0.6f)),
        Theme("Chess night", "Kings and spinning tops in black and white", Design(mix = true,
            mixList = listOf("king", "top", "d8", "cube"), mixMats = true, mats = listOf("obsidian", "pearl"), count = 8)),
        Theme("The one gem", "A single diamond, big, in the middle", Design(shape = "diamond", material = "glass", count = 1, size = 1.5f, layout = "center", glow = 1.6f))
    )

    /** Something new: a random mix of shapes, materials and arrangement. */
    fun surprise(): Design {
        val r = java.util.Random()
        val pool = MeshBank.SHAPE_IDS.filter { !MeshBank.own(it) }.shuffled(r)
        val mats = Material.ALL.map { it.id }.shuffled(r)
        val mix = r.nextInt(4) != 0
        return Design(shape = pool[0], mix = mix, mixList = pool.take(3 + r.nextInt(4)),
            material = mats[0], mixMats = r.nextBoolean(), mats = mats.take(2 + r.nextInt(3)),
            hue = if (r.nextInt(3) == 0) listOf(0f, 45f, 140f, 196f, 280f, 318f)[r.nextInt(6)] else -1f,
            count = listOf(5, 7, 8, 9, 10, 12)[r.nextInt(6)], layout = LAYOUTS[r.nextInt(LAYOUTS.size)].first,
            twist = if (r.nextInt(4) == 0) 30f else 0f, glow = listOf(0.5f, 1f, 1.6f)[r.nextInt(3)], sparkle = r.nextInt(3) != 0,
            bob = listOf(0f, 1f, 2f)[r.nextInt(3)], speed = listOf(0.5f, 1f, 1.5f)[r.nextInt(3)])
    }
}
