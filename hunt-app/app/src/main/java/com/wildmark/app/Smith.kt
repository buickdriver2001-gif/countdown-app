package com.wildmark.app

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/**
 * Tessa, the camp's smith: copper hair tied back with a braid at one side, a soot-marked linen shirt with the
 * sleeves rolled up, a heavy leather apron, gloves, her goggles hanging at her neck. She works at the anvil by the
 * forge, hammering a glowing blade; when you come over to the forge she rests her hammer on her shoulder and turns
 * to talk.
 */
private object SmithLook {
    val skin = rgb(0xD9A47E); val skinDk = rgb(0xB8825E); val blush = rgb(0xD88A70)
    val hair = rgb(0xA8462A); val hairDk = rgb(0x7A2E1C); val hairLt = rgb(0xC8603A)
    val eye = rgb(0x1A1210); val eyeW = rgb(0xEDE6DE); val iris = rgb(0x3A6A4A); val lip = rgb(0x8E3E3A)
    val shirt = rgb(0xC8B898); val shirtDk = rgb(0xA89A7C); val soot = rgb(0x3A3230)
    val apron = rgb(0x7A4C2E); val apronDk = rgb(0x5A361E); val apronLt = rgb(0x946240); val stitch = rgb(0xC8A878)
    val trousers = rgb(0x3E3A34); val trousersDk = rgb(0x2C2925)
    val boot = rgb(0x3A2618); val bootDk = rgb(0x24180F)
    val glove = rgb(0x5A3A24); val gloveDk = rgb(0x3E2616)
    val brass = rgb(0xB8913E); val iron = rgb(0x4A4E56); val ironDk = rgb(0x2A2C30); val glass = rgb(0x2E4440); val strap = rgb(0x4A3020)
    val handle = rgb(0x6A4A2E); val wrap = rgb(0x2A1E16)
    val black = rgb(0x000000)
}

/** Tessa at her anvil (and the blade she's working on, and the forge's fire). */
fun Models.drawSmith(s: Sink, g: Hunt) {
    sink = s
    alpha = 1f; er = 0f; eg = 0f; eb = 0f
    val c = SmithLook
    val t = g.time
    val talk = ease(g.smithTalk)
    // Where she is in the hammer's beat: lifting (0 .. 0.45), the blow (to 0.55), the rebound, a breath
    val u = (g.smithT / Hunt.SMITH_BEAT) % 1f
    val lift = if (u < 0.45f) ease(u / 0.45f) else if (u < 0.55f) 1f - ease((u - 0.45f) / 0.1f) else if (u < 0.72f) 0.18f * sin((u - 0.55f) / 0.17f * PI.toFloat()) else 0f
    val work = 1f - talk
    val breathe = sin(t * 1.9f) * 0.008f
    val sinceBlow = g.time - g.smithStruck

    // ---- the blade on the anvil: glowing, brightest just after each blow (and dull while she talks)
    run {
        val heat = (0.55f + 0.45f * max(0f, 1f - sinceBlow * 2f)) * (0.35f + 0.65f * work)
        st.reset(); st.tr(Land.ANVIL[0] - 0.1f, 0.875f, Land.ANVIL[1])
        glow(Shapes.BOX, 0f, 0f, 0f, 0.62f, 0.025f, 0.07f, 1.6f * heat, 0.6f * heat, 0.15f * heat)
        glow(Shapes.BOX, -0.38f, 0f, 0f, 0.16f, 0.022f, 0.05f, 0.9f * heat, 0.25f * heat, 0.05f * heat)
    }
    // ---- the forge's fire: a flickering heart over the coals
    run {
        val f = 0.8f + 0.2f * sin(t * 11f) * sin(t * 7.3f)
        st.reset(); st.tr(Land.FORGE[0], 1.0f, Land.FORGE[1])
        alpha = 0.55f
        glow(Shapes.BALL, 0f, 0f, 0f, 0.6f, 0.12f * f, 0.35f, 1.4f * f, 0.55f * f, 0.12f)
        alpha = 1f
    }

    st.reset()
    st.tr(Land.SMITH[0], 0f, Land.SMITH[1])
    st.sc(0.95f, 0.95f, 0.95f)
    // Turned toward you while she talks
    val toHunter = (Math.toDegrees(kotlin.math.atan2((g.hunter.x - Land.SMITH[0]).toDouble(), (g.hunter.z - Land.SMITH[1]).toDouble())).toFloat()).coerceIn(-70f, 70f)
    st.ry(talk * toHunter * 0.75f)
    val bob = breathe - work * lift * 0.015f + work * (if (u in 0.45f..0.6f) 0.02f else 0f) * -1f
    st.tr(0f, 0.86f + bob, 0f)
    // Leans into the blow
    val lean = work * (6f + lift * -4f + (if (u in 0.45f..0.62f) 10f else 0f) * (1f - ease(((u - 0.45f) / 0.17f).coerceIn(0f, 1f)) * 0.5f))

    // ---- legs: canvas trousers into heavy boots, feet apart in a smith's stance
    for (side in sides) {
        st.push()
        st.tr(side * 0.11f, 0f, 0f)
        val right = side < 0
        st.rx(if (right) -6f * work else 8f * work); st.rz(side * 4f)
        p(Shapes.BALL, 0f, 0f, 0f, 0.1f, 0.09f, 0.1f, c.trousers)
        p(Shapes.CYL, 0f, -0.43f, 0f, 0.09f, 0.43f, 0.095f, c.trousers)
        st.push(); st.tr(0f, -0.43f, 0f)
        p(Shapes.BALL, 0f, 0f, 0f, 0.082f, 0.08f, 0.082f, c.trousersDk)
        st.rx(if (right) 8f * work else 4f)
        p(Shapes.CYL, 0f, -0.4f, 0f, 0.075f, 0.4f, 0.08f, c.trousers)
        // Boots to mid-shin, a fold at the top
        p(Shapes.CYL, 0f, -0.4f, 0f, 0.085f, 0.24f, 0.09f, c.boot, Mat.HIDE, 0.3f)
        p(Shapes.CYL, 0f, -0.18f, 0f, 0.095f, 0.04f, 0.1f, c.bootDk, Mat.HIDE, 0.3f)
        st.push(); st.tr(0f, -0.4f, 0f); st.rx(if (right) -2f else -6f)
        p(Shapes.BLOB, 0f, -0.03f, 0.05f, 0.085f, 0.065f, 0.15f, c.boot, Mat.HIDE, 0.3f)
        p(Shapes.BOX, 0f, -0.075f, 0.05f, 0.16f, 0.03f, 0.3f, c.bootDk)
        st.pop(); st.pop(); st.pop()
    }

    // ---- body
    st.push()
    st.rx(lean)
    // Hips and waist
    p(Shapes.BLOB, 0f, 0.04f, 0f, 0.17f, 0.12f, 0.12f, c.trousers)
    p(Shapes.BLOB, 0f, 0.3f, -0.005f, 0.13f, 0.19f, 0.1f, c.shirt)
    // A tool belt: a pouch, a chisel and a file tucked in
    p(Shapes.BOX, 0f, 0.12f, 0f, 0.36f, 0.06f, 0.25f, c.apronDk)
    p(Shapes.BOX, 0f, 0.12f, 0.128f, 0.05f, 0.045f, 0.012f, c.brass, Mat.METAL, 1f)
    p(Shapes.BOX, 0.17f, 0.03f, 0.06f, 0.07f, 0.12f, 0.08f, c.apronLt)
    p(Shapes.BOX, -0.17f, 0.04f, 0.04f, 0.03f, 0.16f, 0.03f, c.iron, Mat.METAL, 0.8f)
    p(Shapes.BOX, -0.19f, 0.06f, 0.0f, 0.02f, 0.2f, 0.035f, c.ironDk, Mat.METAL, 0.6f)
    // Her goggles, hung from the belt at her left hip
    pr(Shapes.BOX, 0.2f, 0.06f, 0.07f, 30f, 0f, 0f, 0.012f, 0.1f, 0.04f, c.strap)
    for (k in 0..1) {
        pr(Shapes.CYL, 0.215f + k * 0.03f, 0.0f, 0.1f - k * 0.05f, 30f, 90f, 0f, 0.024f, 0.016f, 0.024f, c.brass, Mat.METAL, 0.8f)
        pr(Shapes.CYL, 0.218f + k * 0.03f, 0.0f, 0.116f - k * 0.05f, 30f, 90f, 0f, 0.018f, 0.004f, 0.018f, c.glass, Mat.PLAIN, 0.4f)
    }
    // Chest and shoulders in the linen shirt
    p(Shapes.BLOB, 0f, 0.49f, 0.0f, 0.155f, 0.14f, 0.11f, c.shirt)
    p(Shapes.BLOB, 0f, 0.585f, -0.01f, 0.175f, 0.075f, 0.1f, c.shirt)
    // The apron: a bib over the chest (narrower at the top), the skirt to below the knee, straps over the shoulders, a front pocket
    p(Shapes.BOX, 0f, 0.4f, 0.112f, 0.25f, 0.16f, 0.03f, c.apron, Mat.HIDE, 0.25f)
    pr(Shapes.BOX, 0f, 0.53f, 0.105f, 0f, -8f, 0f, 0.2f, 0.14f, 0.03f, c.apron, Mat.HIDE, 0.25f)
    p(Shapes.BOX, 0f, 0.47f, 0.128f, 0.22f, 0.005f, 0.005f, c.stitch)
    st.push(); st.tr(0f, 0.2f, 0.115f); st.rx(-4f + lean * -0.5f)
    p(Shapes.BOX, 0f, -0.32f, 0f, 0.4f, 0.64f, 0.03f, c.apron, Mat.HIDE, 0.25f)
    p(Shapes.BOX, 0f, -0.18f, 0.018f, 0.24f, 0.16f, 0.012f, c.apronDk, Mat.HIDE, 0.2f)
    p(Shapes.BOX, 0f, -0.1f, 0.026f, 0.24f, 0.006f, 0.006f, c.stitch)
    p(Shapes.BOX, 0f, -0.635f, 0.0f, 0.41f, 0.02f, 0.035f, c.apronDk)
    // A burn mark near the hem
    p(Shapes.BLOB, -0.1f, -0.5f, 0.018f, 0.04f, 0.03f, 0.008f, c.soot)
    st.pop()
    // Apron's sides wrap a little round the hips
    for (side in sides) pr(Shapes.BOX, side * 0.2f, -0.05f, 0.06f, side * 30f, 0f, 0f, 0.03f, 0.45f, 0.16f, c.apron, Mat.HIDE, 0.25f)
    for (side in sides) pr(Shapes.BOX, side * 0.085f, 0.655f, 0.02f, 0f, 0f, side * -12f, 0.03f, 0.02f, 0.2f, c.apronDk)
    for (side in sides) pr(Shapes.BOX, side * 0.12f, 0.45f, -0.11f, 0f, 0f, side * 22f, 0.03f, 0.45f, 0.012f, c.apronDk)

    // ---- head: an oval face with green eyes, a smudge of soot, copper hair tied back, a braid at one side
    st.push()
    st.tr(0f, 0.675f, 0.01f)
    val headYaw = talk * 12f + work * (-4f + lift * 2f)
    val headPitch = work * (16f + lift * -6f) + talk * (-3f + sin(t * 0.9f) * 2f)
    st.ry(headYaw); st.rx(headPitch); st.rz(talk * 4f)
    p(Shapes.CYL, 0f, -0.05f, 0f, 0.044f, 0.11f, 0.044f, c.skin)
    p(Shapes.CYL, 0f, -0.06f, 0f, 0.06f, 0.03f, 0.056f, c.shirtDk)                       // the shirt's collar
    p(Shapes.BLOB, 0f, 0.13f, 0.012f, 0.094f, 0.12f, 0.1f, c.skin)
    p(Shapes.BLOB, 0f, 0.08f, 0.032f, 0.062f, 0.046f, 0.062f, c.skin)              // jaw and chin, softer
    for (side in sides) {
        // Eyes: whites, green irises, a fine dark lash line above; brows a shade darker than the hair
        p(Shapes.BALL, side * 0.036f, 0.146f, 0.092f, 0.022f, 0.015f, 0.01f, c.eyeW, Mat.PLAIN, 0.3f)
        p(Shapes.BALL, side * 0.036f, 0.145f, 0.1f, 0.012f, 0.012f, 0.005f, c.iris, Mat.PLAIN, 0.5f)
        p(Shapes.BALL, side * 0.036f, 0.145f, 0.104f, 0.006f, 0.006f, 0.003f, c.eye, Mat.PLAIN, 0.6f)
        pr(Shapes.BOX, side * 0.037f, 0.159f, 0.099f, 0f, 0f, side * -7f, 0.044f, 0.005f, 0.007f, c.eye)
        pr(Shapes.BOX, side * 0.039f, 0.181f, 0.096f, 0f, 0f, side * 6f + talk * side * 3f, 0.042f, 0.008f, 0.009f, c.hairDk)
        p(Shapes.BLOB, side * 0.055f, 0.11f, 0.078f, 0.02f, 0.012f, 0.012f, c.blush, Mat.HIDE, 0.05f)
        p(Shapes.BLOB, side * 0.093f, 0.13f, 0.0f, 0.017f, 0.03f, 0.022f, c.skin)       // ears
    }
    p(Shapes.BLOB, 0f, 0.124f, 0.1f, 0.013f, 0.026f, 0.014f, c.skin)                   // nose
    p(Shapes.BALL, 0f, 0.106f, 0.108f, 0.011f, 0.008f, 0.009f, c.skin)
    for (side in sides) p(Shapes.BALL, side * 0.008f, 0.101f, 0.105f, 0.004f, 0.003f, 0.003f, c.skinDk)
    // Mouth: a small smile when she talks, pressed shut while she works
    p(Shapes.BOX, 0f, 0.078f, 0.093f, 0.03f + talk * 0.008f, 0.006f, 0.012f, c.lip)
    if (talk > 0.3f) for (side in sides) pr(Shapes.BOX, side * 0.022f, 0.081f, 0.09f, 0f, 0f, side * -30f, 0.012f, 0.006f, 0.01f, c.lip)
    // A smudge of soot on one cheek
    p(Shapes.BLOB, -0.058f, 0.118f, 0.074f, 0.016f, 0.009f, 0.01f, c.soot)
    // Hair: over the crown and down the back, a fringe swept to one side, tied back in a short tail
    p(Shapes.BLOB, 0f, 0.19f, -0.012f, 0.106f, 0.098f, 0.115f, c.hair)
    p(Shapes.BLOB, 0f, 0.13f, -0.06f, 0.102f, 0.11f, 0.078f, c.hair)
    pr(Shapes.BLOB, 0.03f, 0.226f, 0.074f, 0f, -10f, -22f, 0.072f, 0.026f, 0.036f, c.hair)
    pr(Shapes.BLOB, -0.04f, 0.218f, 0.078f, 0f, -10f, 26f, 0.046f, 0.022f, 0.03f, c.hairDk)
    for (side in sides) p(Shapes.BLOB, side * 0.084f, 0.165f, 0.025f, 0.028f, 0.065f, 0.05f, c.hair)
    // The tie and the tail, swinging a little with her work
    p(Shapes.CYL, 0f, 0.15f, -0.13f, 0.03f, 0.03f, 0.03f, c.apronDk)
    st.push(); st.tr(0f, 0.16f, -0.14f); st.rx(25f + work * lift * 12f + sin(t * 1.3f) * 3f); st.rz(sin(t * 0.8f) * 4f)
    p(Shapes.BLOB, 0f, -0.08f, 0f, 0.04f, 0.1f, 0.035f, c.hair)
    p(Shapes.BLOB, 0f, -0.17f, -0.01f, 0.03f, 0.06f, 0.025f, c.hairDk)
    st.pop()
    // A thin braid down beside her right ear
    st.push(); st.tr(-0.086f, 0.13f, 0.04f); st.rz(-6f); st.rx(-4f)
    for (k in 0 until 4) p(Shapes.BALL, 0f, -0.03f - k * 0.035f, 0f, 0.018f, 0.022f, 0.018f, if (k % 2 == 0) c.hair else c.hairLt)
    p(Shapes.CYL, 0f, -0.175f, 0f, 0.012f, 0.012f, 0.012f, c.brass, Mat.METAL, 1f)
    st.pop()
    st.pop()

    // ---- right arm: the hammer
    st.push(); st.tr(-0.2f, 0.6f, 0f)
    // Working: the shoulder lifts the hammer high and brings it down; talking: the hammer rests on the shoulder
    // (the hammer's line at the blow: about 50 degrees forward of straight down, onto the anvil's face)
    val rPitch = work * (-55f - lift * 100f) + talk * -32f
    val rElbow = work * (7f + lift * 75f) + talk * 128f
    val rYaw = work * 6f + talk * 12f
    st.ry(rYaw); st.rx(rPitch); st.rz(-6f * talk)
    p(Shapes.BALL, 0f, 0f, 0f, 0.056f, 0.058f, 0.056f, c.shirt)
    p(Shapes.CYL, 0f, -0.14f, 0f, 0.05f, 0.14f, 0.052f, c.shirt)                       // sleeve, rolled
    p(Shapes.CYL, 0f, -0.16f, 0f, 0.056f, 0.035f, 0.058f, c.shirtDk)
    p(Shapes.CYL, 0f, -0.25f, 0f, 0.04f, 0.1f, 0.042f, c.skin)
    st.push(); st.tr(0f, -0.25f, 0f); st.rx(-rElbow)
    p(Shapes.BALL, 0f, 0f, 0f, 0.04f, 0.04f, 0.04f, c.skin)
    p(Shapes.CYL, 0f, -0.15f, 0f, 0.035f, 0.15f, 0.038f, c.skin)
    p(Shapes.CYL, 0f, -0.23f, 0f, 0.05f, 0.08f, 0.052f, c.glove)
    st.push(); st.tr(0f, -0.25f, 0f)
    // (wrist: the handle runs on from her fist in line with her forearm, cocked back as she lifts it)
    st.rx(work * (lift * -15f) + talk * -65f)
    p(Shapes.BLOB, 0f, -0.02f, 0f, 0.05f, 0.05f, 0.052f, c.glove)
    p(Shapes.CYL, 0f, -0.34f, 0f, 0.016f, 0.4f, 0.016f, c.handle)                     // handle
    p(Shapes.CYL, 0f, -0.05f, 0f, 0.02f, 0.1f, 0.02f, c.wrap)
    st.push(); st.tr(0f, -0.3f, 0f)
    p(Shapes.BOX, 0f, 0f, 0f, 0.065f, 0.065f, 0.18f, c.iron, Mat.METAL, 1.1f)           // the hammer's head
    p(Shapes.BOX, 0f, 0f, 0.1f, 0.075f, 0.075f, 0.03f, c.ironDk, Mat.METAL, 1.2f)
    p(Shapes.BOX, 0f, 0f, -0.1f, 0.05f, 0.05f, 0.03f, c.ironDk, Mat.METAL, 1.2f)
    st.pop()
    st.pop(); st.pop(); st.pop()

    // ---- left arm: the tongs holding the blade on the anvil; a hand on her hip while she talks
    st.push(); st.tr(0.2f, 0.6f, 0f)
    st.ry(work * -20f + talk * 18f); st.rx(work * -42f + talk * 12f); st.rz(talk * 38f)
    p(Shapes.BALL, 0f, 0f, 0f, 0.056f, 0.058f, 0.056f, c.shirt)
    p(Shapes.CYL, 0f, -0.14f, 0f, 0.05f, 0.14f, 0.052f, c.shirt)
    p(Shapes.CYL, 0f, -0.16f, 0f, 0.056f, 0.035f, 0.058f, c.shirtDk)
    p(Shapes.CYL, 0f, -0.25f, 0f, 0.04f, 0.1f, 0.042f, c.skin)
    st.push(); st.tr(0f, -0.25f, 0f); st.rx(-(work * 62f + talk * 95f)); st.rz(talk * -30f)
    p(Shapes.BALL, 0f, 0f, 0f, 0.04f, 0.04f, 0.04f, c.skin)
    p(Shapes.CYL, 0f, -0.15f, 0f, 0.035f, 0.15f, 0.038f, c.skin)
    p(Shapes.CYL, 0f, -0.23f, 0f, 0.05f, 0.08f, 0.052f, c.glove)
    st.push(); st.tr(0f, -0.25f, 0f)
    p(Shapes.BLOB, 0f, -0.02f, 0f, 0.05f, 0.05f, 0.052f, c.glove)
    if (work > 0.5f) {
        // Tongs: two long arms from the fist to the blade
        st.rx(40f)
        for (side in sides) pr(Shapes.BOX, side * 0.012f, -0.25f, 0.0f, 0f, 0f, side * 2f, 0.012f, 0.46f, 0.016f, c.ironDk, Mat.METAL, 0.8f)
    }
    st.pop(); st.pop(); st.pop()

    st.pop()
    er = 0f; eg = 0f; eb = 0f
}

/** How far a spot on the ground is from the camera (squared), for skipping what's too far off to make out. */
fun camDistance2(g: Hunt, x: Float, z: Float): Float {
    val dx = g.camX - x; val dz = g.camZ - z
    return dx * dx + dz * dz
}

/** How far the smith is from the camera, for skipping her when she's out of sight in the distance. */
fun smithDistance2(g: Hunt): Float {
    val dx = g.camX - Land.SMITH[0]; val dz = g.camZ - Land.SMITH[1]
    return dx * dx + dz * dz
}
