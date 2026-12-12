package com.wanderstar.app

import kotlin.math.floor

/**
 * Weather on a world: what's falling (rain, snow, dust, ash...), how thick the clouds and the fog are, how dark it
 * gets and whether there's lightning. Each world has the kinds of weather that suit it, and changes between them
 * every few minutes.
 */
object Weather {
    const val CLEAR = 0; const val CLOUDY = 1; const val RAIN = 2; const val STORM = 3; const val SNOW = 4
    const val BLIZZARD = 5; const val DUST = 6; const val ASH = 7; const val FOG = 8; const val ACID = 9; const val LIGHTS = 10

    val NAMES = arrayOf("Clear skies", "Cloudy", "Rain", "Thunderstorm", "Snow", "Blizzard", "Dust storm", "Ash falling", "Thick fog", "Toxic rain", "Strange lights")
    /** Extra cloud cover (-1..1), fog density (per metre), how much sunlight it takes away (0..1), and the fog's tint. */
    val COVER = floatArrayOf(-0.25f, 0.25f, 0.4f, 0.55f, 0.35f, 0.5f, 0.1f, 0.35f, 0.3f, 0.45f, 0f)
    val FOG_DENSITY = floatArrayOf(0f, 0.00002f, 0.00011f, 0.0002f, 0.00016f, 0.0008f, 0.001f, 0.00035f, 0.0012f, 0.00022f, 0.00008f)
    val DARK = floatArrayOf(0f, 0.2f, 0.4f, 0.62f, 0.3f, 0.5f, 0.35f, 0.45f, 0.3f, 0.45f, 0.05f)
    val FOG_TINT = arrayOf(
        floatArrayOf(0.7f, 0.8f, 0.95f), floatArrayOf(0.7f, 0.75f, 0.82f), floatArrayOf(0.55f, 0.6f, 0.68f), floatArrayOf(0.4f, 0.44f, 0.52f),
        floatArrayOf(0.85f, 0.88f, 0.95f), floatArrayOf(0.88f, 0.9f, 0.96f), floatArrayOf(0.85f, 0.65f, 0.42f), floatArrayOf(0.35f, 0.28f, 0.25f),
        floatArrayOf(0.78f, 0.8f, 0.84f), floatArrayOf(0.55f, 0.66f, 0.35f), floatArrayOf(0.6f, 0.5f, 0.9f))
    /** How long each spell of weather lasts (seconds). */
    const val SPELL = 160.0

    /** The kinds of weather a world can have (some more often than others). */
    fun options(spec: PlanetSpec): IntArray {
        if (!spec.hasAir) return intArrayOf(CLEAR)
        return when (spec.kind) {
            Kind.LUSH -> intArrayOf(CLEAR, CLEAR, CLOUDY, RAIN, RAIN, STORM, FOG)
            Kind.OCEAN -> intArrayOf(CLEAR, CLOUDY, RAIN, STORM, STORM, FOG)
            Kind.DESERT -> intArrayOf(CLEAR, CLEAR, CLEAR, DUST, DUST)
            Kind.FROZEN -> intArrayOf(CLEAR, CLOUDY, SNOW, SNOW, BLIZZARD, FOG)
            Kind.VOLCANIC -> intArrayOf(CLOUDY, ASH, ASH, STORM)
            Kind.TOXIC -> intArrayOf(CLOUDY, ACID, ACID, FOG)
            Kind.EXOTIC -> intArrayOf(CLEAR, LIGHTS, LIGHTS, FOG)
            Kind.BARREN -> intArrayOf(CLEAR, CLEAR, DUST)
            Kind.SCORCHED -> intArrayOf(CLEAR, DUST, DUST, ASH)
            Kind.MARSH -> intArrayOf(CLOUDY, RAIN, RAIN, FOG, STORM)
            Kind.FUNGAL -> intArrayOf(FOG, CLOUDY, LIGHTS, RAIN)
            Kind.GLACIAL -> intArrayOf(CLEAR, SNOW, SNOW, BLIZZARD, FOG)
        }
    }

    /** The weather on [spec] at [time] (seconds into the game). */
    fun at(spec: PlanetSpec, time: Double): Int {
        val o = options(spec)
        val slot = floor(time / SPELL).toLong()
        return o[Rng(Rng.mix(spec.seed xor 0x3EA7L, slot)).int(o.size)]
    }

    fun falls(w: Int) = w == RAIN || w == STORM || w == SNOW || w == BLIZZARD || w == DUST || w == ASH || w == ACID || w == LIGHTS
}
