package com.wildmark.app

import kotlin.math.max
import kotlin.math.sin

/** Kaelos's looks: deep red hide under dark armour plates, a pale belly, swept horns, a spiked club of a tail. */
private object KaelosLook {
    val hide = rgb(0x8E2A1E); val hideDk = rgb(0x5A1814); val plate = rgb(0x2E1A18); val plateLt = rgb(0x4A2A24)
    val belly = rgb(0xC98A4A); val bellyDk = rgb(0xB0743E); val horn = rgb(0xDCCDAE); val hornTip = rgb(0x3A3028)
    val claw = rgb(0x221C1A); val membrane = rgb(0x7A2018); val membraneDk = rgb(0x4A120E); val vein = rgb(0x3A0E0A)
    val mouth = rgb(0x3A0A08); val tooth = rgb(0xEDE4CC); val tongue = rgb(0x7A2A2A); val flesh = rgb(0xB0404A)
    val pupil = rgb(0x120806)
    val hornRing = mix(horn, hornTip, 0.4f)
    val wing = WingLook(hide, hideDk, membrane, membraneDk, vein, claw, plateLt)
}

internal fun Models.drawKaelos(g: Hunt) {
    val c = KaelosLook
    val m = g.mon
    val rig = g.rig
    val wp = g.pose
    val f = rig.f
    val time = g.time
    val rage = if (m.enraged) 1f else 0f
    val dead = m.state == WState.DEAD
    val R = WyvernRig
    val sp = rig.spec
    // ---- hips and belly
    st.load(f, R.PELVIS * 16)
    p(Shapes.BLOB, 0f, 0f, 0.15f, 1.35f, 1.22f, 1.75f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, 0.05f, 1.35f, 1.38f, 1.25f, 1.4f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, -0.42f, 0.55f, 1.05f, 0.78f, 1.45f, c.belly, Mat.HIDE, 0.2f)
    p(Shapes.BLOB, 0f, -0.45f, 1.5f, 1.08f, 0.82f, 1.2f, c.belly, Mat.HIDE, 0.2f)
    for (k in 0 until 4) p(Shapes.BOX, 0f, -1.08f + k * 0.02f, -0.3f + k * 0.42f, 1.1f - k * 0.05f, 0.08f, 0.36f, c.bellyDk, Mat.HIDE, 0.3f)
    for (k in 0 until 4) {
        pr(Shapes.BOX, 0f, 1.08f - k * 0.05f, 0.8f - k * 0.55f, 0f, -12f, 0f, 1.15f - k * 0.12f, 0.16f, 0.6f, c.plate, Mat.EARTH, 0.4f)
        pr(Shapes.CONE, 0f, 1.15f - k * 0.05f, 0.75f - k * 0.55f, 0f, -18f, 0f, 0.14f, 0.55f - k * 0.05f, 0.24f, c.plateLt, Mat.HIDE, 0.4f)
    }
    // ---- chest
    st.load(f, R.CHEST * 16)
    p(Shapes.BLOB, 0f, -0.08f, 0f, 1.42f, 1.32f, 1.6f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, -0.55f, 0.35f, 1.12f, 0.85f, 1.3f, c.belly, Mat.HIDE, 0.2f)
    for (k in 0 until 4) p(Shapes.BOX, 0f, -1.2f + k * 0.04f, -0.6f + k * 0.42f, 1.0f - k * 0.08f, 0.08f, 0.36f, c.bellyDk, Mat.HIDE, 0.3f)
    for (k in 0 until 4) {
        pr(Shapes.BOX, 0f, 1.15f - k * 0.03f, 0.9f - k * 0.55f, 0f, -14f, 0f, 1.25f - k * 0.08f, 0.18f, 0.62f, c.plate, Mat.EARTH, 0.4f)
        pr(Shapes.CONE, 0f, 1.25f, 0.85f - k * 0.55f, 0f, -20f, 0f, 0.16f, 0.7f, 0.28f, c.plateLt, Mat.HIDE, 0.4f)
    }
    for (sd in sides) p(Shapes.BLOB, sd * 0.85f, 0.45f, 0.4f, 0.6f, 0.55f, 0.75f, c.hideDk, Mat.EARTH, 0.25f)
    // Ember cracks glowing across the chest when it's angry
    if (rage > 0f && !dead) {
        val gl = 0.8f + 0.3f * sin(time * 7f)
        for (k in 0 until 5) {
            st.push(); st.tr(((k * 37) % 9 - 4) * 0.16f, -0.35f + (k % 3) * 0.25f, 1.42f); st.rz(k * 47f)
            glow(Shapes.BOX, 0f, 0f, 0f, 0.05f, 0.42f, 0.03f, 1.6f * gl, 0.55f * gl, 0.08f)
            st.pop()
        }
    }
    // ---- neck
    val nl = rig.neckLen
    for (i in 0 until R.NECK_N) {
        st.load(f, (R.NECK0 + i) * 16)
        val r = 0.74f - i * 0.07f
        val r2 = 0.74f - (i + 1) * 0.07f
        tube(r, r2, nl, c.hide)
        p(Shapes.BLOB, 0f, -r * 0.42f, nl * 0.5f, r * 0.72f, r * 0.55f, nl * 0.68f, c.belly, Mat.HIDE, 0.2f)
        pr(Shapes.BOX, 0f, r * 0.85f, nl * 0.45f, 0f, -10f, 0f, r * 0.95f, 0.12f, nl * 0.6f, c.plate, Mat.EARTH, 0.4f)
        pr(Shapes.CONE, 0f, r * 0.9f, nl * 0.45f, 0f, -25f, 0f, 0.1f, 0.45f, 0.18f, c.plateLt, Mat.HIDE, 0.4f)
        if (rage > 0f && !dead) glow(Shapes.BOX, 0f, -r * 0.5f, nl * 0.5f, 0.06f, 0.03f, nl * 0.5f, 1.2f, 0.4f, 0.05f)
    }
    // ---- head
    st.load(f, R.HEAD * 16)
    st.sc(1.28f, 1.28f, 1.28f)
    kaelosHead(m, wp, rage, dead)
    // ---- jaw
    st.load(f, R.JAW * 16)
    st.sc(1.28f, 1.28f, 1.28f)
    p(Shapes.BLOB, 0f, -0.08f, 0.68f, 0.44f, 0.2f, 0.92f, c.hideDk, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, -0.14f, 0.6f, 0.36f, 0.12f, 0.8f, c.belly, Mat.HIDE, 0.25f)
    p(Shapes.BOX, 0f, 0.04f, 0.7f, 0.5f, 0.05f, 1.2f, c.mouth, Mat.PLAIN, 0f)
    p(Shapes.BOX, 0f, 0.08f, 0.6f, 0.24f, 0.05f, 0.8f, c.tongue, Mat.HIDE, 0.6f)
    for (sd in sides) for (k in 0 until 7) {
        val z = 0.2f + k * 0.2f
        pr(Shapes.CONE, sd * (0.31f - k * 0.025f), 0.04f, z, 0f, 0f, 0f, 0.035f, 0.12f + (if (k == 5) 0.06f else 0f), 0.035f, c.tooth, Mat.HIDE, 0.8f)
    }
    for (sd in sides) for (k in 0 until 3) pr(Shapes.CONE, sd * (0.4f - k * 0.04f), -0.15f, 0.2f + k * 0.3f, 0f, 20f, -sd * 60f, 0.05f, 0.22f, 0.05f, c.horn, Mat.HIDE, 0.4f)
    // ---- tail
    val tailN = if (m.tailCut) g.species.tailCutAt else R.TAIL_N
    for (i in 0 until tailN) {
        st.load(f, (R.TAIL0 + i) * 16)
        kaelosTail(sp, i)
    }
    if (m.tailCut) {
        st.load(f, (R.TAIL0 + tailN) * 16)
        p(Shapes.BLOB, 0f, 0f, 0f, sp.tailR[tailN] * 1.05f, sp.tailR[tailN] * 0.95f, 0.06f, c.flesh, Mat.HIDE, 0.6f)
    }
    // ---- legs
    for (b in intArrayOf(R.LEG_L, R.LEG_R)) kaelosLeg(f, sp, b)
    // ---- wings
    for (side in 0..1) membraneWing(g, side, m.wingTorn[side], c.wing)
}

private fun Models.kaelosHead(m: Monster, wp: WPose, rage: Float, dead: Boolean) {
    val c = KaelosLook
    // Skull, snout, cheekbones, brow ridges
    p(Shapes.BLOB, 0f, 0.12f, 0.45f, 0.62f, 0.52f, 0.9f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, 0.0f, 1.2f, 0.46f, 0.36f, 0.68f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, 0.22f, 1.25f, 0.3f, 0.16f, 0.55f, c.hideDk, Mat.EARTH, 0.3f)
    for (sd in sides) {
        p(Shapes.BLOB, sd * 0.42f, 0.02f, 0.62f, 0.2f, 0.22f, 0.45f, c.hideDk, Mat.EARTH, 0.3f)
        pr(Shapes.BOX, sd * 0.3f, 0.36f, 0.85f, -sd * 10f, -8f, sd * 12f, 0.22f, 0.08f, 0.42f, c.plate, Mat.EARTH, 0.5f)
        // Eye: amber, glowing (brighter when angry), a slit pupil
        val gl = if (dead) 0f else 0.9f + 0.5f * rage
        glow(Shapes.BALL, sd * 0.36f, 0.22f, 0.92f, 0.085f, 0.07f, 0.085f, 1.2f * gl, 0.62f * gl, 0.1f * gl)
        p(Shapes.BOX, sd * 0.43f, 0.22f, 0.93f, 0.01f, 0.1f, 0.025f, c.pupil, Mat.PLAIN, 0f)
        p(Shapes.BOX, sd * 0.11f, 0.08f, 1.82f, 0.05f, 0.04f, 0.04f, c.pupil, Mat.PLAIN, 0f)
    }
    for (sd in sides) for (k in 0 until 8) {
        val z = 0.5f + k * 0.17f
        pr(Shapes.CONE, sd * (0.4f - k * 0.025f), -0.2f, z, 0f, 180f, 0f, 0.035f, 0.13f + (if (k == 1) 0.08f else 0f), 0.035f, c.tooth, Mat.HIDE, 0.8f)
    }
    // Horns: two great swept-back horns (snapped short when broken), smaller ones behind
    for (sd in sides) {
        st.push(); st.tr(sd * 0.3f, 0.45f, 0.35f); st.ry(-sd * 20f); st.rx(-58f)
        val segs = if (m.headBroken) 1 else 3
        for (k in 0 until segs) {
            val r = 0.17f - k * 0.045f
            p(Shapes.CYL, 0f, 0f, 0f, r, 0.48f, r, if (k == 2) c.hornTip else c.horn, Mat.HIDE, 0.5f)
            for (ring in 0..1) p(Shapes.CYL, 0f, 0.12f + ring * 0.2f, 0f, r * 1.06f, 0.025f, r * 1.06f, c.hornRing, Mat.HIDE, 0.5f)
            st.tr(0f, 0.46f, 0f); st.rx(-16f)
        }
        if (m.headBroken) {
            pr(Shapes.CONE, 0.03f, 0f, 0f, 0f, 0f, 12f, 0.1f, 0.12f, 0.1f, c.hornTip, Mat.HIDE, 0.5f)
            pr(Shapes.CONE, -0.04f, 0f, 0.03f, 0f, 10f, -15f, 0.07f, 0.09f, 0.07f, c.horn, Mat.HIDE, 0.5f)
        } else p(Shapes.CONE, 0f, 0f, 0f, 0.075f, 0.32f, 0.075f, c.hornTip, Mat.HIDE, 0.6f)
        st.pop()
        for (k in 0 until 3) pr(Shapes.CONE, sd * (0.27f + k * 0.07f), 0.28f - k * 0.1f, 0.05f - k * 0.1f, -sd * 35f, -75f, 0f, 0.07f, 0.4f - k * 0.07f, 0.07f, c.horn, Mat.HIDE, 0.4f)
    }
    for (k in 0 until 3) pr(Shapes.BOX, 0f, 0.55f - k * 0.08f, 0.15f - k * 0.25f, 0f, -30f, 0f, 0.08f, 0.32f, 0.3f, if (m.headBroken && k == 0) c.plateLt else c.plate, Mat.EARTH, 0.5f)
    if (m.headBroken) { p(Shapes.BOX, 0.12f, 0.5f, 0.6f, 0.02f, 0.03f, 0.4f, c.vein, Mat.PLAIN, 0f); p(Shapes.BOX, -0.18f, 0.42f, 0.9f, 0.02f, 0.03f, 0.3f, c.vein, Mat.PLAIN, 0f) }
    // Fire in its throat: when it's about to breathe, or a little when angry
    val firing = m.state == WState.MOVE && (m.move == Kaelos.FIRE || m.move == Kaelos.FIRE3 || m.move == Kaelos.HOP_FIRE || m.move == Kaelos.FLY)
    val throat = max(rage * 0.35f, wp.jaw * (if (firing) 1.4f else 0.2f))
    if (throat > 0.05f && !dead && !m.tired) glow(Shapes.BALL, 0f, -0.12f, 1.0f, 0.22f, 0.12f, 0.5f, 1.8f * throat, 0.7f * throat, 0.1f * throat)
}

/** One joint of Kaelos's tail (also drawn for the severed tail). */
internal fun Models.kaelosTail(sp: RigSpec, i: Int) {
    val c = KaelosLook
    val len = sp.tailLen[i]; val r = sp.tailR[i]
    val r2 = if (i + 1 < WyvernRig.TAIL_N) sp.tailR[i + 1] else r * 0.85f
    tube(r, r2, len, c.hide)
    p(Shapes.BLOB, 0f, -r * 0.42f, len * 0.5f, r * 0.78f, r * 0.55f, len * 0.62f, c.belly, Mat.HIDE, 0.2f)
    p(Shapes.BOX, 0f, -r * 0.92f, len * 0.5f, r * 0.85f, 0.03f, len * 0.42f, c.bellyDk, Mat.HIDE, 0.3f)
    pr(Shapes.BOX, 0f, r * 0.88f, len * 0.45f, 0f, 8f, 0f, r * 1.1f, 0.1f, len * 0.6f, c.plate, Mat.EARTH, 0.4f)
    pr(Shapes.CONE, 0f, r * 0.9f, len * 0.5f, 0f, 30f, 0f, 0.06f + r * 0.12f, 0.2f + r * 0.5f, 0.1f + r * 0.15f, c.plateLt, Mat.HIDE, 0.4f)
    if (i == WyvernRig.TAIL_N - 1) {
        // The tip: a club of bone plates and spikes
        p(Shapes.BLOB, 0f, 0f, len * 1.0f, 0.42f, 0.32f, 0.55f, c.plate, Mat.EARTH, 0.45f)
        for (sd in sides) for (k in 0 until 3) pr(Shapes.CONE, sd * 0.3f, 0.05f, len * 0.7f + k * 0.22f, 0f, 0f, -sd * 80f, 0.07f, 0.42f - k * 0.08f, 0.07f, c.horn, Mat.HIDE, 0.5f)
        pr(Shapes.CONE, 0f, 0f, len * 1.45f, 0f, 90f, 0f, 0.12f, 0.5f, 0.12f, c.hornTip, Mat.HIDE, 0.5f)
        pr(Shapes.CONE, 0f, 0.3f, len * 0.9f, 0f, 20f, 0f, 0.08f, 0.45f, 0.08f, c.horn, Mat.HIDE, 0.5f)
    }
}

private fun Models.kaelosLeg(f: FloatArray, sp: RigSpec, b: Int) {
    val c = KaelosLook
    st.load(f, b * 16)
    p(Shapes.BLOB, 0f, -0.68f, 0.05f, 0.55f, 0.95f, 0.66f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, -0.95f, 0.28f, 0.38f, 0.55f, 0.36f, c.hideDk, Mat.EARTH, 0.25f)
    for (k in 0 until 3) pr(Shapes.BOX, 0f, -0.35f - k * 0.38f, 0.55f, 0f, 8f, 0f, 0.5f, 0.26f, 0.12f, c.plate, Mat.EARTH, 0.4f)
    st.push(); st.tr(0f, -sp.thigh, 0f)
    pr(Shapes.CONE, 0f, 0.05f, 0.25f, 0f, 70f, 0f, 0.14f, 0.45f, 0.14f, c.horn, Mat.HIDE, 0.4f)
    st.pop()
    st.load(f, (b + 1) * 16)
    p(Shapes.BLOB, 0f, -0.62f, 0f, 0.42f, 0.78f, 0.46f, c.hide, Mat.EARTH, 0.25f)
    for (k in 0 until 4) p(Shapes.BOX, 0f, -0.25f - k * 0.27f, 0.36f, 0.4f, 0.18f, 0.08f, c.plate, Mat.EARTH, 0.45f)
    st.load(f, (b + 2) * 16)
    p(Shapes.BLOB, 0f, -0.4f, 0f, 0.3f, 0.5f, 0.32f, c.hideDk, Mat.EARTH, 0.3f)
    for (k in 0 until 3) p(Shapes.BOX, 0f, -0.15f - k * 0.22f, 0.26f, 0.3f, 0.12f, 0.06f, c.plate, Mat.EARTH, 0.45f)
    pr(Shapes.CONE, 0f, -0.55f, -0.25f, 0f, -110f, 0f, 0.08f, 0.35f, 0.08f, c.claw, Mat.HIDE, 0.6f)
    st.load(f, (b + 3) * 16)
    p(Shapes.BLOB, 0f, -0.08f, 0.15f, 0.42f, 0.16f, 0.4f, c.hideDk, Mat.EARTH, 0.3f)
    for (k in -1..1) {
        st.push(); st.ry(k * 22f)
        p(Shapes.BOX, 0f, -0.1f, 0.6f, 0.2f, 0.17f, 0.85f, c.hide, Mat.EARTH, 0.3f)
        for (j in 0..2) p(Shapes.BOX, 0f, -0.01f, 0.32f + j * 0.25f, 0.21f, 0.03f, 0.12f, c.plate, Mat.EARTH, 0.4f)
        pr(Shapes.CONE, 0f, -0.1f, 1.02f, 0f, 105f, 0f, 0.09f, 0.48f, 0.09f, c.claw, Mat.HIDE, 0.7f)
        st.pop()
    }
}
