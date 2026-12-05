package com.wildmark.app

import kotlin.random.Random

/**
 * One kind of monster: its build, its looks (drawn by [Models]), how hard it is, what it's weak to, what it moves
 * like and what can be carved from it. [Hunt] runs the shared part of every fight (noticing you, roaring,
 * flinching, falling, limping off to sleep, breaks, carving); the species decides the rest.
 */
abstract class Species(val id: Int) {
    abstract val name: String
    abstract val title: String
    /** One line for the quest board. */
    abstract val about: String
    /** Difficulty, one to five stars. */
    abstract val stars: Int
    abstract val maxHp: Float
    abstract val rig: RigSpec
    /** Its own element (what its blows can inflict). */
    abstract val element: Int
    /** How much each element hurts it (none, fire, thunder, ice): 0 = not at all .. 2 = very weak. */
    abstract val weak: FloatArray
    /** How well a blade bites each part (1 = fully); 0.6 and over is a weak point. */
    abstract val hitzone: FloatArray
    open val partNames = arrayOf("HEAD", "NECK", "BODY", "LEFT WING", "RIGHT WING", "LEGS", "TAIL")
    /** Damage to break the head, a wing, cut the tail. */
    open val headBreak = 450f
    open val wingBreak = 380f
    open val tailBreak = 520f
    open val canCutTail = true
    /** Which tail joint the tail comes off at. */
    open val tailCutAt = 5
    open val hasWings = true
    /** Seconds it takes for each of its moves, by move number. */
    abstract val moveLen: FloatArray
    /** What carving its body gives (item, weight), and its severed tail. */
    abstract val carves: List<Pair<String, Int>>
    abstract val tailCarves: List<Pair<String, Int>>
    /** The guild's reward for the quest (three are drawn), by weight. */
    abstract val rewards: List<Pair<String, Int>>
    /** What breaking each part gives. */
    abstract fun breakReward(part: Int, rnd: Random): String
    open fun breakText(part: Int): String = when (part) {
        Monster.HEAD -> "Head broken!"; Monster.WING_L -> "Left wing torn!"; Monster.WING_R -> "Right wing torn!"; else -> "Part broken!"
    }
    /** Its name as written in a sentence ("Vorrun"). */
    val display: String get() = name.lowercase().replaceFirstChar { it.uppercase() }
    /** What the hunt says when it gets angry. */
    open val rageText: String get() = "$display is enraged!"
    /** Colour of the name on its roar card. */
    open val titleColor = 0xFFE68C5A.toInt()

    /** How well a blade bites this part right now (some parts soften during some moves). */
    open fun hitzoneNow(g: Hunt, part: Int): Float = hitzone[part.coerceIn(0, Monster.PARTS - 1)]
    /** Picks its next move (calls [Hunt.startMove]). */
    abstract fun chooseMove(g: Hunt, dist: Float, rel: Float)
    /** Set-up when a move starts (its target, which side, a sound); may change the move. */
    open fun onStartMove(g: Hunt, mv: Int) {}
    /** One step of the current move. */
    abstract fun updateMove(g: Hunt, dt: Float, dist: Float, toH: Float)
    /** The pose for the current move at time [t]. */
    abstract fun movePose(g: Hunt, q: WPose, t: Float)
    /** Adjusts its resting pose (how it carries itself when nothing in particular is going on). */
    open fun restPose(g: Hunt, q: WPose) {}
    /** Places its hit spheres on the skeleton (with [Hunt.sphere]). */
    abstract fun buildSpheres(g: Hunt)
    /** For the test hunter: when the current move's blow lands (seconds into the move), or -1. */
    open fun hitTime(g: Hunt, t: Float): Float = -1f
    /** Moves that throw something (the test hunter rolls across their line): when it lets go, or -1. */
    open fun shotTime(g: Hunt): Float = -1f
    /** How strongly its element glows through it right now (0 none .. about 1.5). */
    open fun glow(m: Monster): Float = 0f
    /** Is this move one where it's off the ground (struck hard enough, it falls)? */
    open fun airborne(m: Monster): Boolean = m.y > 1.5f
    /** Colour of the light its element casts (lightning blue-white, fire orange, frost pale blue). */
    open val glowColor = floatArrayOf(0.5f, 0.72f, 1.25f)
    /** Something it does every frame (sparks crawling over it, smoke from its jaws). */
    open fun ambient(g: Hunt, dt: Float) {}

    companion object {
        const val RUKKA = 0; const val URSAK = 1; const val VORRUN = 2; const val BRAMOK = 3; const val KAELOS = 4

        /** Vorrun: low and heavy, stubby legs, a thick neck carried forward, small wings folded at its sides. */
        val VORRUN_RIG = RigSpec(
            pelvisH = 2.25f, neckLen = 0.64f, stretch = 2.1f, neckBase = floatArrayOf(-30f, 2f, 11f, 14f),
            tailLen = floatArrayOf(0.68f, 0.64f, 0.6f, 0.56f, 0.52f, 0.49f, 0.46f, 0.43f, 0.41f, 0.39f),
            tailR = floatArrayOf(1.05f, 0.94f, 0.83f, 0.73f, 0.64f, 0.56f, 0.49f, 0.43f, 0.38f, 0.34f),
            thigh = 1.05f, shin = 0.95f, meta = 0.5f, arm = 1.3f, fore = 1.7f, finger = floatArrayOf(2.6f, 2.3f, 1.9f),
            scale = 1.35f, chestY = 0.2f, chestZ = 2.0f, neckY = 0.3f, neckZ = 0.9f, mouthY = -0.15f, mouthZ = 1.85f,
            tailY = 0.1f, tailZ = -0.85f, tailPitch0 = 17f, tailPitchN = 2.6f, legX = 0.95f, legY = -0.3f, legZ = 0.2f,
            legSwing = 20f, legLift = 34f, waddle = 7f, sway = 0.12f, counter = 4f)

        /** Every monster, easiest first. */
        val ALL: List<Species> by lazy { listOf(Rukka, Ursak, Vorrun, Bramok, Kaelos) }

        fun byId(id: Int): Species = ALL.firstOrNull { it.id == id } ?: Vorrun
    }
}

/** Picks a weighted entry. */
fun pickWeighted(table: List<Pair<String, Int>>, rnd: Random): String {
    var r = rnd.nextInt(table.sumOf { it.second })
    for ((n, w) in table) { if (r < w) return n; r -= w }
    return table[0].first
}
