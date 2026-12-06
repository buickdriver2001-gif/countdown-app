package com.wildmark.app

import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The camp's other folk. Odo the trader: a stout man with a grey-shot beard, a wide-brimmed hat, a green waistcoat
 * over his shirt and a purse at his belt; he leans on his counter, counts coins, and turns to talk with his hands
 * when you come to his stall. Pip the courier cat: a ginger cat in a little cap with a satchel of letters, sat on a
 * barrel by the supplies, tail swishing, ears turning, who waves a paw when you come over.
 */
private object NpcLook {
    val skin = rgb(0xC89070); val skinDk = rgb(0xA8704E); val beard = rgb(0x6A5A50); val beardLt = rgb(0x8A7A6E)
    val hat = rgb(0x4A3A2A); val hatBand = rgb(0x8A2A22); val shirt = rgb(0xD8CCB0); val vest = rgb(0x3E5A3A); val vestDk = rgb(0x2E4430)
    val trousers = rgb(0x4A3E34); val boot = rgb(0x2E2218); val belt = rgb(0x3A2618); val purse = rgb(0x7A5232); val coin = rgb(0xE0B84A)
    val eye = rgb(0x1A1210); val eyeW = rgb(0xEDE6DE)
    val fur = rgb(0xD8884A); val furLt = rgb(0xF0C89A); val furDk = rgb(0xA8602E); val nose = rgb(0xC07070)
    val cap = rgb(0x3A5A8A); val satchel = rgb(0x8A5A32); val strap = rgb(0x5A3A22); val letter = rgb(0xE6D8B8)
    val catEye = rgb(0x8AC83A)
    val post = rgb(0x6A4A2E); val straw = rgb(0xC8AA5A); val strawDk = rgb(0xA8883A); val sack = rgb(0xA89068); val board = rgb(0x8A6A44)
}

/** The angle (degrees, clamped to [lim]) a figure at (x, z), facing [baseDeg], turns its head to look at the hunter. */
private fun lookAt(g: Hunt, x: Float, z: Float, baseDeg: Float, lim: Float): Float {
    val a = Math.toDegrees(atan2((g.hunter.x - x).toDouble(), (g.hunter.z - z).toDouble())).toFloat()
    var d = a - baseDeg
    while (d > 180f) d -= 360f
    while (d < -180f) d += 360f
    return d.coerceIn(-lim, lim)
}

/** Odo behind his stall (facing the camp, toward -x). */
fun Models.drawTrader(s: Sink, g: Hunt) {
    sink = s
    alpha = 1f; er = 0f; eg = 0f; eb = 0f
    val c = NpcLook
    val t = g.time
    val talk = g.traderTalk
    val breathe = sin(t * 1.7f) * 0.012f
    // Idle: now and then he counts coins from his purse onto the counter
    val count = (1f - talk) * max(0f, sin(t * 0.35f)).let { it * it }
    val near = Atlas.dist(g.hunter.x, g.hunter.z, Land.TRADER[0], Land.TRADER[1]) < 14f
    val head = if (near) lookAt(g, Land.TRADER[0], Land.TRADER[1], -90f, 60f) else sin(t * 0.4f) * 25f
    // Talking: a gesture with each phrase
    val ph = (t - g.traderSpoke) * 2.2f
    val gest = talk * (0.5f + 0.5f * sin(ph))
    st.reset()
    st.tr(Land.TRADER[0], 0f, Land.TRADER[1])
    st.ry(-90f)
    st.sc(1.02f, 1.0f, 1.02f)
    // Legs and boots (mostly behind the counter)
    for (side in sides) {
        p(Shapes.CYL, side * 0.13f, 0.1f, 0f, 0.11f, 0.78f, 0.12f, c.trousers)
        p(Shapes.BOX, side * 0.13f, 0.06f, 0.05f, 0.14f, 0.12f, 0.26f, c.boot)
    }
    st.push(); st.tr(0f, 0.92f + breathe, 0f); st.rx(6f + talk * 4f - count * 6f)
    // A round belly under the waistcoat, the belt and purse
    p(Shapes.BLOB, 0f, 0.22f, 0.03f, 0.3f, 0.32f, 0.27f, c.shirt)
    p(Shapes.BLOB, 0f, 0.22f, 0.05f, 0.31f, 0.3f, 0.26f, c.vest)
    p(Shapes.CYL, 0f, -0.02f, 0f, 0.31f, 0.06f, 0.27f, c.belt)
    p(Shapes.BLOB, 0.22f, -0.06f, 0.15f, 0.08f, 0.1f, 0.05f, c.purse)
    for (k in 0 until 3) p(Shapes.BALL, 0f, 0.12f + k * 0.11f, 0.29f, 0.018f, 0.018f, 0.012f, c.coin, Mat.METAL, 0.5f)
    // Chest and shoulders
    p(Shapes.BLOB, 0f, 0.5f, 0f, 0.3f, 0.2f, 0.2f, c.shirt)
    p(Shapes.BLOB, 0f, 0.5f, 0.02f, 0.31f, 0.19f, 0.19f, c.vestDk)
    // Arms: one counting coins or gesturing, the other on the counter
    for (side in sides) {
        val right = side < 0
        st.push(); st.tr(side * 0.33f, 0.58f, 0f)
        val lift = if (right) max(gest * 75f, count * 40f) else gest * 25f
        st.rx(-30f - lift); st.rz(side * (12f + gest * (if (right) 18f else 6f)))
        p(Shapes.BALL, 0f, 0f, 0f, 0.1f, 0.1f, 0.1f, c.shirt)
        p(Shapes.CYL, 0f, -0.3f, 0f, 0.075f, 0.3f, 0.075f, c.shirt)
        st.push(); st.tr(0f, -0.3f, 0f); st.rx(-40f - (if (right) gest * 35f + count * 40f else 20f))
        p(Shapes.CYL, 0f, -0.26f, 0f, 0.065f, 0.26f, 0.065f, c.shirt)
        p(Shapes.BALL, 0f, -0.3f, 0f, 0.07f, 0.075f, 0.06f, c.skin)
        // A coin between his fingers while he counts
        if (right && count > 0.3f) p(Shapes.CYL, 0f, -0.36f, 0.04f, 0.035f, 0.008f, 0.035f, c.coin, Mat.METAL, 0.6f)
        st.pop(); st.pop()
    }
    // Head: a broad face, the beard, the hat
    st.push(); st.tr(0f, 0.7f, 0.02f); st.ry(head * 0.9f); st.rx(-gest * 6f + sin(ph * 0.5f) * talk * 3f)
    p(Shapes.CYL, 0f, 0f, 0f, 0.09f, 0.1f, 0.09f, c.skin)
    p(Shapes.BLOB, 0f, 0.2f, 0.02f, 0.15f, 0.17f, 0.15f, c.skin)
    p(Shapes.BLOB, 0f, 0.1f, 0.08f, 0.14f, 0.12f, 0.1f, c.beard)
    p(Shapes.BLOB, 0f, 0.05f, 0.11f, 0.08f, 0.08f, 0.06f, c.beardLt)
    p(Shapes.BALL, 0f, 0.2f, 0.15f, 0.035f, 0.04f, 0.04f, c.skinDk)
    for (side in sides) {
        p(Shapes.BALL, side * 0.055f, 0.25f, 0.13f, 0.025f, 0.018f, 0.012f, c.eyeW, Mat.PLAIN, 0.3f)
        p(Shapes.BALL, side * 0.055f, 0.25f, 0.137f, 0.012f, 0.012f, 0.008f, c.eye, Mat.PLAIN, 0.5f)
        pr(Shapes.BOX, side * 0.06f, 0.29f, 0.13f, 0f, 0f, side * -8f, 0.06f, 0.012f, 0.012f, c.beard)
    }
    // (his mouth, opening as he talks)
    p(Shapes.BOX, 0f, 0.13f + 0.005f * talk, 0.145f, 0.06f, 0.008f + 0.012f * talk * (0.5f + 0.5f * sin(ph * 3.1f)), 0.01f, rgb(0x3A1A14), Mat.PLAIN)
    p(Shapes.CYL, 0f, 0.32f, 0f, 0.3f, 0.025f, 0.3f, c.hat)
    p(Shapes.CYL, 0f, 0.33f, 0f, 0.15f, 0.15f, 0.15f, c.hat)
    p(Shapes.CYL, 0f, 0.35f, 0f, 0.155f, 0.035f, 0.155f, c.hatBand)
    st.pop()
    st.pop()
}

/** Pip on the barrel by the supplies (facing the camp). */
fun Models.drawCat(s: Sink, g: Hunt) {
    sink = s
    alpha = 1f; er = 0f; eg = 0f; eb = 0f
    val c = NpcLook
    val t = g.time
    val talk = g.catTalk
    val near = Atlas.dist(g.hunter.x, g.hunter.z, Land.CAT[0], Land.CAT[1]) < 10f
    val base = 200f
    val head = if (near) lookAt(g, Land.CAT[0], Land.CAT[1], base, 70f) else sin(t * 0.3f) * 30f
    val wave = talk * max(0f, sin((t - g.catSpoke) * 6f))
    val breathe = sin(t * 2.6f) * 0.006f
    st.reset()
    st.tr(Land.CAT[0], 1.02f, Land.CAT[1])
    st.ry(base)
    // Sitting: haunches, the chest upright, forepaws together (one waving while it talks)
    p(Shapes.BLOB, 0f, 0.1f, -0.04f, 0.14f, 0.12f, 0.16f, c.fur)
    p(Shapes.BLOB, 0f, 0.24f + breathe, 0.04f, 0.1f, 0.15f, 0.1f, c.fur)
    p(Shapes.BLOB, 0f, 0.22f + breathe, 0.1f, 0.06f, 0.1f, 0.04f, c.furLt)
    for (side in sides) {
        val waving = side > 0 && talk > 0.3f
        st.push(); st.tr(side * 0.05f, 0.2f, 0.1f)
        st.rx(if (waving) -110f - wave * 25f else 0f); st.rz(if (waving) side * (15f + wave * 25f) else 0f)
        p(Shapes.CYL, 0f, -0.18f, 0f, 0.025f, 0.18f, 0.025f, c.fur)
        p(Shapes.BALL, 0f, -0.19f, 0.01f, 0.03f, 0.022f, 0.035f, c.furLt)
        st.pop()
    }
    // The satchel of letters, its strap across the chest
    pr(Shapes.BOX, 0f, 0.25f, 0.05f, 0f, 0f, 35f, 0.025f, 0.3f, 0.12f, c.strap)
    p(Shapes.BOX, -0.11f, 0.1f, 0.02f, 0.05f, 0.1f, 0.14f, c.satchel)
    for (k in 0 until 2) p(Shapes.BOX, -0.11f, 0.17f, 0.0f + k * 0.04f, 0.04f, 0.04f, 0.005f, c.letter)
    // Tail: curling round, swishing slowly (faster while it talks)
    st.push(); st.tr(0f, 0.04f, -0.16f)
    val sw = sin(t * (1.4f + talk * 2f)) * 22f
    for (k in 0 until 6) {
        st.ry(sw * 0.3f + 18f); st.rx(-12f)
        p(Shapes.CYL, 0f, 0f, 0f, 0.022f, 0.07f, 0.022f, if (k == 5) c.furDk else c.fur)
        st.tr(0f, 0.065f, 0f)
    }
    st.pop()
    // Head: big eyes, ears that twitch, the little cap
    st.push(); st.tr(0f, 0.42f + breathe, 0.05f); st.ry(head); st.rz(talk * sin((t - g.catSpoke) * 2f) * 10f)
    p(Shapes.BLOB, 0f, 0f, 0f, 0.1f, 0.088f, 0.09f, c.fur)
    p(Shapes.BLOB, 0f, -0.03f, 0.06f, 0.05f, 0.035f, 0.035f, c.furLt)
    p(Shapes.BALL, 0f, -0.005f, 0.09f, 0.012f, 0.009f, 0.008f, c.nose, Mat.PLAIN)
    val blink = if ((t * 0.7f) % 4f < 0.12f) 0.15f else 1f
    for (side in sides) {
        p(Shapes.BALL, side * 0.04f, 0.015f, 0.075f, 0.018f, 0.02f * blink, 0.012f, c.catEye, Mat.PLAIN, 0.6f)
        p(Shapes.BALL, side * 0.04f, 0.015f, 0.083f, 0.006f, 0.014f * blink, 0.006f, c.eye, Mat.PLAIN)
        val twitch = if (side > 0) max(0f, sin(t * 3f + 1f)) * 12f else max(0f, sin(t * 2.3f)) * 10f
        pr(Shapes.CONE, side * 0.055f, 0.06f, -0.005f, 0f, -8f, side * (-18f - twitch), 0.035f, 0.07f, 0.02f, c.fur)
        pr(Shapes.CONE, side * 0.055f, 0.062f, 0.0f, 0f, -8f, side * (-18f - twitch), 0.02f, 0.05f, 0.01f, c.nose)
        for (w in 0 until 2) pr(Shapes.BOX, side * 0.06f, -0.025f + w * 0.012f, 0.07f, side * 12f, 0f, side * (5f - w * 10f), 0.07f, 0.003f, 0.003f, c.furLt, Mat.PLAIN)
    }
    p(Shapes.CYL, 0f, 0.065f, -0.01f, 0.075f, 0.04f, 0.075f, c.cap)
    pr(Shapes.BOX, 0f, 0.068f, 0.07f, 0f, -10f, 0f, 0.08f, 0.01f, 0.06f, c.cap)
    st.pop()
}

/** The practice post in the training yard: a stout post with a stuffed sack for a body and a board for a head; it rocks when struck. */
fun Models.drawPost(s: Sink, g: Hunt) {
    sink = s
    alpha = 1f
    val c = NpcLook
    val f = g.dummyHurt
    er = f * 0.3f; eg = f * 0.12f; eb = f * 0.06f
    val rock = g.dummyRock
    st.reset()
    st.tr(Land.YARD[0], 0f, Land.YARD[1])
    st.ry(Math.toDegrees(g.dummyYaw.toDouble()).toFloat())
    st.rx(rock * 9f)
    // (as big as a hunter's foe should be: the size of a smaller monster's body)
    st.sc(1.4f, 1.4f, 1.4f)
    p(Shapes.CYL, 0f, 0f, 0f, 0.13f, 1.0f, 0.13f, c.post, Mat.EARTH)
    // The body: a straw-stuffed sack bound with rope
    p(Shapes.BLOB, 0f, 1.25f, 0f, 0.36f, 0.45f, 0.3f, c.sack)
    for (k in 0 until 3) p(Shapes.CYL, 0f, 0.95f + k * 0.25f, 0f, 0.37f, 0.03f, 0.31f, c.strawDk)
    // Arms: a crossbar with straw tufts
    p(Shapes.BOX, 0f, 1.45f, 0f, 1.2f, 0.09f, 0.09f, c.post, Mat.EARTH)
    for (side in sides) p(Shapes.BLOB, side * 0.62f, 1.45f, 0f, 0.1f, 0.12f, 0.1f, c.straw)
    // The head: a board with a painted target
    p(Shapes.BOX, 0f, 1.95f, 0f, 0.42f, 0.42f, 0.08f, c.board, Mat.EARTH)
    pr(Shapes.CYL, 0f, 1.95f, 0.04f, 0f, 90f, 0f, 0.15f, 0.01f, 0.15f, rgb(0x9A2A22), Mat.PLAIN)
    pr(Shapes.CYL, 0f, 1.95f, 0.051f, 0f, 90f, 0f, 0.07f, 0.01f, 0.07f, rgb(0xE6D8B8), Mat.PLAIN)
    er = 0f; eg = 0f; eb = 0f
}
