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
    const val HAIL = 11; const val MIST = 12; const val SPORES = 13; const val EMBERS = 14

    val NAMES = arrayOf("Clear skies", "Cloudy", "Rain", "Thunderstorm", "Snow", "Blizzard", "Dust storm", "Ash falling", "Thick fog", "Toxic rain", "Strange lights", "Hail", "Sea mist", "Spore drift", "Ember fall")
    /** Extra cloud cover (-1..1), fog density (per metre), how much sunlight it takes away (0..1), and the fog's tint. */
    val COVER = floatArrayOf(-0.25f, 0.25f, 0.4f, 0.55f, 0.35f, 0.5f, 0.1f, 0.35f, 0.3f, 0.45f, 0f, 0.4f, 0.15f, 0.2f, 0.15f)
    val FOG_DENSITY = floatArrayOf(0f, 0.00002f, 0.00011f, 0.0002f, 0.00016f, 0.0008f, 0.001f, 0.00035f, 0.0012f, 0.00022f, 0.00008f, 0.00018f, 0.0009f, 0.0004f, 0.00012f)
    val DARK = floatArrayOf(0f, 0.2f, 0.4f, 0.62f, 0.3f, 0.5f, 0.35f, 0.45f, 0.3f, 0.45f, 0.05f, 0.4f, 0.15f, 0.25f, 0.2f)
    val FOG_TINT = arrayOf(
        floatArrayOf(0.7f, 0.8f, 0.95f), floatArrayOf(0.7f, 0.75f, 0.82f), floatArrayOf(0.55f, 0.6f, 0.68f), floatArrayOf(0.4f, 0.44f, 0.52f),
        floatArrayOf(0.85f, 0.88f, 0.95f), floatArrayOf(0.88f, 0.9f, 0.96f), floatArrayOf(0.85f, 0.65f, 0.42f), floatArrayOf(0.35f, 0.28f, 0.25f),
        floatArrayOf(0.78f, 0.8f, 0.84f), floatArrayOf(0.55f, 0.66f, 0.35f), floatArrayOf(0.6f, 0.5f, 0.9f),
        floatArrayOf(0.82f, 0.86f, 0.92f), floatArrayOf(0.75f, 0.82f, 0.86f), floatArrayOf(0.62f, 0.78f, 0.45f), floatArrayOf(1f, 0.45f, 0.18f))
    /** How long each spell of weather lasts (seconds). */
    const val SPELL = 160.0

    /** The kinds of weather a world can have (some more often than others). */
    fun options(spec: PlanetSpec): IntArray {
        if (!spec.hasAir) return intArrayOf(CLEAR)
        return when (spec.kind) {
            Kind.LUSH -> intArrayOf(CLEAR, CLOUDY, RAIN, RAIN, STORM, FOG, MIST, HAIL)
            Kind.OCEAN -> intArrayOf(CLEAR, CLOUDY, RAIN, STORM, FOG, MIST, HAIL)
            Kind.DESERT -> intArrayOf(CLEAR, CLEAR, DUST, DUST, EMBERS)
            Kind.FROZEN -> intArrayOf(CLEAR, CLOUDY, SNOW, SNOW, BLIZZARD, HAIL, FOG)
            Kind.VOLCANIC -> intArrayOf(CLOUDY, ASH, ASH, EMBERS, STORM)
            Kind.TOXIC -> intArrayOf(CLOUDY, ACID, ACID, FOG, SPORES)
            Kind.EXOTIC -> intArrayOf(CLEAR, LIGHTS, LIGHTS, FOG, SPORES)
            Kind.BARREN -> intArrayOf(CLEAR, CLEAR, DUST, EMBERS)
            Kind.SCORCHED -> intArrayOf(CLEAR, DUST, ASH, EMBERS)
            Kind.MARSH -> intArrayOf(CLOUDY, RAIN, FOG, MIST, STORM, SPORES)
            Kind.FUNGAL -> intArrayOf(FOG, CLOUDY, LIGHTS, SPORES, SPORES, RAIN)
            Kind.GLACIAL -> intArrayOf(CLEAR, SNOW, BLIZZARD, HAIL, FOG)
        }
    }

    /** The weather on [spec] at [time] (seconds into the game). */
    fun at(spec: PlanetSpec, time: Double): Int {
        val o = options(spec)
        val slot = floor(time / SPELL).toLong()
        return o[Rng(Rng.mix(spec.seed xor 0x3EA7L, slot)).int(o.size)]
    }

    fun falls(w: Int) = w == RAIN || w == STORM || w == SNOW || w == BLIZZARD || w == DUST || w == ASH || w == ACID || w == LIGHTS || w == HAIL || w == SPORES || w == EMBERS
}
