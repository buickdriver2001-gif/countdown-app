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
 * The spinning objects as designed (Settings → Spinning objects, and Object Studio): their shape (or "custom", an
 * outline drawn in the Studio, turned [sides] times round), what they're made of, an optional colour, how many,
 * how big and how fast they turn, and whether each takes a different shape. [version] goes up with every change,
 * so whatever draws them builds them again.
 */
object ObjectDesign {
    class Design(val shape: String, val material: String, val hue: Float, val count: Int, val size: Float, val speed: Float,
                 val mix: Boolean, val profile: FloatArray, val sides: Int)

    @Volatile var version = 0
        private set
    @Volatile var current = Design("crystal", "glass", -1f, 7, 1f, 1f, false, MeshBank.VASE, 16)
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("hub", Context.MODE_PRIVATE)

    fun load(c: Context) {
        val p = prefs(c)
        current = Design(
            p.getString("objShape", "crystal")?.takeIf { it in MeshBank.SHAPE_IDS } ?: "crystal",
            p.getString("objMaterial", "glass")?.takeIf { id -> Material.ALL.any { it.id == id } } ?: "glass",
            p.getFloat("objHue", -1f),
            p.getInt("objCount", 7).coerceIn(1, 9),
            p.getFloat("objSize", 1f).coerceIn(0.5f, 1.8f),
            p.getFloat("objSpeed", 1f).coerceIn(0f, 3f),
            p.getBoolean("objMix", false),
            MeshBank.profileFrom(p.getString("objProfile", "")),
            p.getInt("objSides", 16).coerceIn(3, 24))
        version++
    }

    fun save(c: Context, d: Design) {
        prefs(c).edit().putString("objShape", d.shape).putString("objMaterial", d.material).putFloat("objHue", d.hue)
            .putInt("objCount", d.count).putFloat("objSize", d.size).putFloat("objSpeed", d.speed).putBoolean("objMix", d.mix)
            .putString("objProfile", MeshBank.profileText(d.profile)).putInt("objSides", d.sides).apply()
        current = d
        version++
    }

    /** Back to the original: seven blue glass crystals. */
    fun reset(c: Context) = save(c, Design("crystal", "glass", -1f, 7, 1f, 1f, false, MeshBank.VASE, 16))

    fun summary(d: Design = current): String =
        (if (d.mix) "Mixed" else MeshBank.name(d.shape)) + " · " + Material.byId(d.material).name

    fun copy(d: Design, shape: String = d.shape, material: String = d.material, hue: Float = d.hue, count: Int = d.count,
             size: Float = d.size, speed: Float = d.speed, mix: Boolean = d.mix, profile: FloatArray = d.profile, sides: Int = d.sides) =
        Design(shape, material, hue, count, size, speed, mix, profile, sides)
}
