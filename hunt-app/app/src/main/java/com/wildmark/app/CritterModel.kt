package com.wildmark.app

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The small creatures' colours. */
private object CritterLook {
    // Mossback: a stocky grazer, its back grown over with moss, two curling horns
    val mossHide = rgb(0x5A5040); val mossHideDk = rgb(0x403828); val moss = rgb(0x5C7A3A); val mossLt = rgb(0x7A9A4A)
    val horn = rgb(0xD8CCB0); val hoof = rgb(0x2E2620); val muzzle = rgb(0x8A7A66)
    // Snapjaw: a quick little raptor, teal-green with orange bands
    val snapScale = rgb(0x3E6E5A); val snapDk = rgb(0x2A4A3E); val snapBand = rgb(0xC86A2A); val snapBelly = rgb(0xB8B08A)
    val claw = rgb(0x2A2420); val tooth = rgb(0xEDE6D8)
    // Rimehopper: a hopping hare of the snows, white fur, blue-grey tips
    val rimeFur = rgb(0xE6EEF2); val rimeTip = rgb(0x9AB0C0); val rimeNose = rgb(0xC08A90)
    // Cinderling: a squat black lizard with embers glowing through cracks in its hide
    val cinder = rgb(0x2A2422); val cinderLt = rgb(0x4A3E38)
    val eye = rgb(0x120E0C)
}

/** Every small creature within sight of the camera ([near] says which are). */
fun Models.drawCritters(s: Sink, g: Hunt, near: (Critter) -> Boolean) {
    sink = s
    for (c in g.critters.list) {
        if (!near(c)) continue
        // A body that's been carved clean fades away
        alpha = if (c.state == Critter.DEAD && c.carvesLeft <= 0) (1f - (c.deadT - 5f) / 3f).coerceIn(0f, 1f) else 1f
        if (alpha <= 0.01f) continue
        val f = c.hurtFlash
        er = f * 0.35f; eg = f * 0.12f; eb = f * 0.08f
        st.reset()
        st.tr(c.x, 0f, c.z)
        st.ry(Math.toDegrees(c.yaw.toDouble()).toFloat())
        // Fallen: rolled over on its side
        if (c.state == Critter.DEAD) { val k = min(1f, c.t * 3f + c.deadT * 3f); st.tr(0f, c.kind.radius * 0.35f * k, 0f); st.rz(82f * k) }
        when (c.kind.id) {
            Critters.MOSSBACK -> mossback(c, g.time)
            Critters.SNAPJAW -> snapjaw(c, g.time)
            Critters.RIMEHOPPER -> rimehopper(c, g.time)
            else -> cinderling(c, g.time)
        }
    }
    alpha = 1f; er = 0f; eg = 0f; eb = 0f
}

private fun Models.mossback(c: Critter, t: Float) {
    val k = CritterLook
    val ph = c.walkPhase
    val alive = c.state != Critter.DEAD
    val graze = if (alive && c.state == Critter.WANDER && c.moving < 0.15f) (0.5f + 0.5f * sin(t * 0.7f + c.group)) else 0f
    val breathe = sin(t * 1.6f + c.group) * 0.02f
    // Legs: four stout legs, walking in diagonal pairs
    for ((i, lz) in floatArrayOf(0.55f, -0.5f).withIndex()) for (side in sides) {
        val sw = if (alive) sin(ph + (if ((i == 0) == (side > 0)) 0f else 3.1416f)) * 28f * c.moving else 0f
        st.push(); st.tr(side * 0.42f, 0.78f, lz); st.rx(sw)
        p(Shapes.CYL, 0f, -0.72f, 0f, 0.15f, 0.72f, 0.16f, k.mossHideDk)
        p(Shapes.BALL, 0f, -0.06f, 0f, 0.2f, 0.18f, 0.22f, k.mossHide)
        p(Shapes.CYL, 0f, -0.78f, 0f, 0.17f, 0.09f, 0.18f, k.hoof)
        st.pop()
    }
    // Body: a broad barrel with a mossy hump along the back
    st.push(); st.tr(0f, 0.95f + breathe, 0f)
    p(Shapes.BLOB, 0f, 0f, 0f, 0.62f, 0.5f, 0.95f, k.mossHide)
    p(Shapes.BLOB, 0f, -0.18f, 0f, 0.52f, 0.36f, 0.8f, k.muzzle)
    p(Shapes.BLOB, 0f, 0.36f, -0.05f, 0.5f, 0.28f, 0.8f, k.moss, Mat.EARTH)
    for (j in 0 until 5) p(Shapes.BALL, sin(j * 2.1f) * 0.25f, 0.5f + (j % 2) * 0.05f, -0.6f + j * 0.3f, 0.16f, 0.1f, 0.18f, if (j % 2 == 0) k.mossLt else k.moss, Mat.EARTH)
    // Tail: short, swishing
    st.push(); st.tr(0f, 0.05f, -0.92f); st.ry(sin(t * 2.3f + c.group) * 18f); st.rx(-30f)
    p(Shapes.CONE, 0f, 0f, 0f, 0.12f, 0.5f, 0.12f, k.mossHideDk)
    st.pop()
    // Head: low and heavy, dipping to graze; two horns curling back
    st.push(); st.tr(0f, 0.1f, 0.9f); st.rx(25f + graze * 40f)
    p(Shapes.BLOB, 0f, 0f, 0.15f, 0.3f, 0.3f, 0.36f, k.mossHide)
    p(Shapes.BLOB, 0f, -0.08f, 0.45f, 0.22f, 0.2f, 0.24f, k.muzzle)
    for (side in sides) {
        p(Shapes.BALL, side * 0.2f, 0.1f, 0.38f, 0.045f, 0.045f, 0.045f, k.eye, Mat.PLAIN, 0.4f)
        pr(Shapes.CONE, side * 0.2f, 0.2f, 0.05f, side * 30f, -70f, side * -20f, 0.07f, 0.42f, 0.07f, k.horn, Mat.METAL, 0.3f)
    }
    st.pop()
    st.pop()
}

private fun Models.snapjaw(c: Critter, t: Float) {
    val k = CritterLook
    val ph = c.walkPhase
    val alive = c.state != Critter.DEAD
    // Lunging: low and forward, then a snap of the jaws
    val lunge = if (c.state == Critter.ATTACK) (if (c.t < 0.35f) -c.t / 0.35f else if (c.t < 0.6f) 1f else 1f - (c.t - 0.6f) / 0.35f) else 0f
    val jaw = if (c.state == Critter.ATTACK && c.t in 0.3f..0.6f) 35f else (if (alive) 6f + 4f * sin(t * 3f + c.group) else 20f)
    val bob = if (alive) kotlin.math.abs(sin(ph)) * 0.06f * c.moving else 0f
    // Legs: two strong hind legs, bent the wrong way
    for (side in sides) {
        val sw = if (alive) sin(ph + (if (side > 0) 0f else 3.1416f)) * 40f * c.moving else 0f
        st.push(); st.tr(side * 0.18f, 0.72f + bob, -0.05f); st.rx(sw - 15f)
        p(Shapes.BLOB, 0f, -0.12f, 0.04f, 0.12f, 0.2f, 0.15f, k.snapScale)
        st.push(); st.tr(0f, -0.34f, 0.08f); st.rx(40f)
        p(Shapes.CYL, 0f, -0.36f, 0f, 0.05f, 0.36f, 0.05f, k.snapDk)
        st.push(); st.tr(0f, -0.36f, 0f); st.rx(-30f - sw * 0.5f)
        p(Shapes.BOX, 0f, -0.02f, 0.08f, 0.1f, 0.04f, 0.2f, k.snapDk)
        p(Shapes.CONE, 0f, -0.02f, 0.2f, 0.025f, 0.08f, 0.025f, k.claw)
        st.pop(); st.pop(); st.pop()
    }
    // Body: leaning forward, the tail held out straight behind for balance
    st.push(); st.tr(0f, 0.85f + bob - lunge * 0.12f, 0f); st.rx(12f + lunge * 14f)
    p(Shapes.BLOB, 0f, 0f, 0f, 0.24f, 0.26f, 0.45f, k.snapScale)
    p(Shapes.BLOB, 0f, -0.1f, 0.05f, 0.18f, 0.16f, 0.36f, k.snapBelly)
    for (j in 0 until 3) p(Shapes.BOX, 0f, 0.2f, -0.2f + j * 0.2f, 0.26f, 0.05f, 0.06f, k.snapBand)
    // Tail
    st.push(); st.tr(0f, 0.04f, -0.4f); st.ry(if (alive) sin(t * 4f + c.group) * 10f * (0.3f + c.moving) else 0f); st.rx(-96f)
    p(Shapes.CONE, 0f, 0f, 0f, 0.13f, 0.95f, 0.11f, k.snapScale)
    st.pop()
    // Little arms
    for (side in sides) pr(Shapes.CYL, side * 0.16f, -0.05f, 0.32f, 0f, 60f, 0f, 0.03f, 0.18f, 0.03f, k.snapDk)
    // Neck and head: a long snout full of teeth, a crest of orange spines
    st.push(); st.tr(0f, 0.18f, 0.38f); st.rx(-20f + lunge * 30f)
    p(Shapes.CYL, 0f, 0f, 0f, 0.08f, 0.25f, 0.08f, k.snapScale)
    st.push(); st.tr(0f, 0.25f, 0.06f); st.rx(70f)
    p(Shapes.BLOB, 0f, 0.08f, 0.05f, 0.13f, 0.14f, 0.16f, k.snapScale)
    p(Shapes.BOX, 0f, 0.05f, 0.24f, 0.12f, 0.08f, 0.26f, k.snapScale)
    for (side in sides) {
        p(Shapes.BALL, side * 0.09f, 0.12f, 0.12f, 0.03f, 0.03f, 0.03f, k.eye, Mat.PLAIN, 0.4f)
        for (j in 0 until 3) pr(Shapes.CONE, side * 0.05f, 0f, 0.18f + j * 0.08f, 0f, 180f, 0f, 0.012f, 0.035f, 0.012f, k.tooth)
    }
    for (j in 0 until 3) pr(Shapes.CONE, 0f, 0.15f, -0.02f - j * 0.07f, 0f, -20f, 0f, 0.025f, 0.12f - j * 0.025f, 0.02f, k.snapBand)
    // The lower jaw, dropping open
    st.push(); st.tr(0f, -0.01f, 0.05f); st.rx(jaw)
    p(Shapes.BOX, 0f, -0.02f, 0.18f, 0.1f, 0.04f, 0.24f, k.snapBelly)
    st.pop()
    st.pop(); st.pop()
    st.pop()
}

private fun Models.rimehopper(c: Critter, t: Float) {
    val k = CritterLook
    val alive = c.state != Critter.DEAD
    // Hops: up and down with every bound while it moves
    val hop = if (alive) kotlin.math.abs(sin(c.walkPhase * 0.8f)) * 0.35f * min(1f, c.moving * 1.5f) else 0f
    val twitch = if (alive && c.moving < 0.1f) max(0f, sin(t * 6f + c.group * 1.7f)) * 6f else 0f
    st.push(); st.tr(0f, hop, 0f)
    // Hind legs folded under, big feet; small forelegs
    for (side in sides) {
        p(Shapes.BLOB, side * 0.2f, 0.25f, -0.2f, 0.14f, 0.2f, 0.24f, k.rimeFur)
        p(Shapes.BOX, side * 0.2f, 0.04f, -0.08f, 0.1f, 0.06f, 0.32f, k.rimeTip)
        p(Shapes.CYL, side * 0.12f, 0.05f, 0.22f, 0.04f, 0.25f, 0.04f, k.rimeFur)
    }
    // Body: round and fluffy
    p(Shapes.BLOB, 0f, 0.42f, 0f, 0.3f, 0.3f, 0.42f, k.rimeFur)
    p(Shapes.BALL, 0f, 0.48f, -0.42f, 0.11f, 0.11f, 0.11f, k.rimeFur)
    // Head with long ears, laid back when it runs
    st.push(); st.tr(0f, 0.72f, 0.32f)
    p(Shapes.BLOB, 0f, 0f, 0f, 0.17f, 0.16f, 0.2f, k.rimeFur)
    p(Shapes.BALL, 0f, -0.02f, 0.19f, 0.03f, 0.025f, 0.02f, k.rimeNose, Mat.PLAIN)
    for (side in sides) {
        p(Shapes.BALL, side * 0.1f, 0.04f, 0.12f, 0.03f, 0.035f, 0.03f, k.eye, Mat.PLAIN, 0.5f)
        val lay = -20f - c.moving * 55f + twitch
        pr(Shapes.BLOB, side * 0.07f, 0.12f, -0.02f, 0f, lay, side * 10f, 0.05f, 0.3f, 0.025f, k.rimeFur)
        pr(Shapes.BLOB, side * 0.07f, 0.14f, -0.02f, 0f, lay, side * 10f, 0.03f, 0.22f, 0.02f, k.rimeTip)
    }
    st.pop()
    st.pop()
}

private fun Models.cinderling(c: Critter, t: Float) {
    val k = CritterLook
    val ph = c.walkPhase
    val alive = c.state != Critter.DEAD
    val heat = if (alive) 0.75f + 0.25f * sin(t * 5f + c.group) else 0.2f
    // Four splayed legs, scuttling
    for ((i, lz) in floatArrayOf(0.22f, -0.2f).withIndex()) for (side in sides) {
        val sw = if (alive) sin(ph + (if ((i == 0) == (side > 0)) 0f else 3.1416f)) * 35f * c.moving else 0f
        st.push(); st.tr(side * 0.2f, 0.18f, lz); st.ry(sw); st.rz(side * 50f)
        p(Shapes.CYL, 0f, -0.2f, 0f, 0.045f, 0.2f, 0.045f, k.cinder)
        st.pop()
    }
    // Body: low and flat, cracks of fire along it
    val lunge = if (c.state == Critter.ATTACK && c.t in 0.35f..0.6f) 0.12f else 0f
    st.push(); st.tr(0f, 0.22f, lunge)
    p(Shapes.BLOB, 0f, 0f, 0f, 0.22f, 0.14f, 0.42f, k.cinder)
    for (j in 0 until 4) glow(Shapes.BOX, sin(j * 1.9f) * 0.08f, 0.12f, -0.25f + j * 0.16f, 0.12f, 0.02f, 0.03f, 1.4f * heat, 0.5f * heat, 0.1f * heat)
    // Tail: a long whip with a glowing tip
    st.push(); st.tr(0f, 0f, -0.38f); st.ry(if (alive) sin(t * 5f + c.group) * 20f else 0f); st.rx(-95f)
    p(Shapes.CONE, 0f, 0f, 0f, 0.09f, 0.6f, 0.07f, k.cinderLt)
    glow(Shapes.BALL, 0f, 0.6f, 0f, 0.04f, 0.04f, 0.04f, 1.6f * heat, 0.6f * heat, 0.1f * heat)
    st.pop()
    // Head: flat and wide, a glowing throat
    st.push(); st.tr(0f, 0.02f, 0.44f)
    p(Shapes.BLOB, 0f, 0f, 0f, 0.15f, 0.08f, 0.16f, k.cinderLt)
    glow(Shapes.BLOB, 0f, -0.05f, 0.02f, 0.1f, 0.03f, 0.1f, 1.2f * heat, 0.4f * heat, 0.05f * heat)
    for (side in sides) glow(Shapes.BALL, side * 0.09f, 0.05f, 0.08f, 0.025f, 0.025f, 0.025f, 1.6f, 0.9f, 0.2f)
    st.pop()
    st.pop()
}
