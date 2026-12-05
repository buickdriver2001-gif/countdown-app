package com.wildmark.app


/** Rukka's looks: rust and ochre scales, a cream belly, a hooked yellow beak, great teal fan ears, a feathered crest. */
private object RukkaLook {
    val hide = rgb(0xB8683A); val hideDk = rgb(0x7A3E22); val belly = rgb(0xE6C08A); val bellyDk = rgb(0xC89E6A)
    val beak = rgb(0xE8C04A); val beakDk = rgb(0x8A6A2A); val ear = rgb(0x3E8A9A); val earRim = rgb(0x1E4A56); val earIn = rgb(0x8AD0D8)
    val crest = rgb(0xD84A2A); val claw = rgb(0x2A2018); val mouth = rgb(0x4A1A14); val flesh = rgb(0xB0404A)
    val membrane = rgb(0xA8582E); val membraneDk = rgb(0x7A3A1E); val vein = rgb(0x5A2A16); val pupil = rgb(0x120806)
    val wing = WingLook(hide, hideDk, membrane, membraneDk, vein, claw)
}

internal fun Models.drawRukka(g: Hunt) {
    val c = RukkaLook
    val m = g.mon
    val rig = g.rig
    val f = rig.f
    val dead = m.state == WState.DEAD
    val rage = if (m.enraged) 1f else 0f
    val R = WyvernRig
    val sp = rig.spec
    // ---- hips and body: rounded, a keel of cream belly, a row of raised scales down the back
    st.load(f, R.PELVIS * 16)
    p(Shapes.BLOB, 0f, 0.05f, 0.1f, 0.92f, 0.82f, 1.2f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, 0.05f, 0.95f, 0.9f, 0.82f, 0.95f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, -0.32f, 0.5f, 0.72f, 0.55f, 1.15f, c.belly, Mat.HIDE, 0.2f)
    for (k in 0 until 5) pr(Shapes.CONE, 0f, 0.78f - k * 0.03f, 0.9f - k * 0.38f, 0f, -25f, 0f, 0.1f, 0.32f, 0.16f, c.hideDk, Mat.HIDE, 0.3f)
    for (k in 0 until 4) p(Shapes.BOX, 0f, -0.82f, -0.1f + k * 0.32f, 0.7f - k * 0.04f, 0.05f, 0.26f, c.bellyDk, Mat.HIDE, 0.3f)
    // ---- chest
    st.load(f, R.CHEST * 16)
    p(Shapes.BLOB, 0f, -0.05f, 0f, 0.9f, 0.85f, 1.0f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, -0.35f, 0.3f, 0.72f, 0.6f, 0.85f, c.belly, Mat.HIDE, 0.2f)
    for (k in 0 until 3) pr(Shapes.CONE, 0f, 0.8f, 0.5f - k * 0.38f, 0f, -25f, 0f, 0.1f, 0.34f, 0.16f, c.hideDk, Mat.HIDE, 0.3f)
    for (sd in sides) p(Shapes.BLOB, sd * 0.6f, 0.3f, 0.25f, 0.38f, 0.36f, 0.5f, c.hideDk, Mat.EARTH, 0.25f)
    // ---- neck: slender, a cream throat
    val nl = rig.neckLen
    for (i in 0 until R.NECK_N) {
        st.load(f, (R.NECK0 + i) * 16)
        val r = 0.44f - i * 0.04f
        val r2 = 0.44f - (i + 1) * 0.04f
        tube(r, r2, nl, c.hide)
        p(Shapes.BLOB, 0f, -r * 0.42f, nl * 0.5f, r * 0.7f, r * 0.55f, nl * 0.66f, c.belly, Mat.HIDE, 0.2f)
        pr(Shapes.CONE, 0f, r * 0.85f, nl * 0.4f, 0f, -30f, 0f, 0.06f, 0.22f, 0.1f, c.hideDk, Mat.HIDE, 0.3f)
    }
    // ---- head: a round skull, a long hooked beak, amber eyes, the great fan ears, a crest of red feathers
    st.load(f, R.HEAD * 16)
    p(Shapes.BLOB, 0f, 0.12f, 0.22f, 0.36f, 0.32f, 0.44f, c.hide, Mat.EARTH, 0.25f)
    p(Shapes.BLOB, 0f, 0.0f, 0.5f, 0.28f, 0.24f, 0.32f, c.hide, Mat.EARTH, 0.25f)
    pr(Shapes.CONE, 0f, 0.03f, 0.55f, 0f, 90f, 0f, 0.21f, 0.82f, 0.17f, c.beak, Mat.HIDE, 0.6f)        // upper beak
    pr(Shapes.CONE, 0f, 0.0f, 1.3f, 0f, 150f, 0f, 0.07f, 0.2f, 0.06f, c.beakDk, Mat.HIDE, 0.6f)       // its hooked tip
    p(Shapes.BOX, 0f, -0.08f, 0.85f, 0.3f, 0.04f, 0.65f, c.mouth, Mat.PLAIN, 0f)
    for (sd in sides) {
        val gl = if (dead) 0f else 0.8f + 0.5f * rage
        glow(Shapes.BALL, sd * 0.26f, 0.2f, 0.42f, 0.06f, 0.06f, 0.06f, 1.2f * gl, 0.75f * gl, 0.15f * gl)
        p(Shapes.BALL, sd * 0.3f, 0.2f, 0.44f, 0.02f, 0.035f, 0.02f, c.pupil, Mat.PLAIN, 0f)
        p(Shapes.BOX, sd * 0.07f, 0.1f, 0.95f, 0.03f, 0.02f, 0.06f, c.pupil, Mat.PLAIN, 0f)              // nostril
        // The fan ear: folded back along the skull when calm, thrown wide open when it's angry (torn: notched)
        val open = Rukka.earsOpen(m)
        st.push(); st.tr(sd * 0.3f, 0.24f, 0.08f)
        st.ry(sd * (28f + 62f * open)); st.rz(-sd * (14f - 10f * open)); st.rx(-12f * open)
        val torn = m.headBroken
        val s = if (torn) 0.72f else 1f
        p(Shapes.BLOB, sd * 0.03f, 0.18f, -0.28f, 0.03f, 0.5f * s, 0.45f * s, c.earRim, Mat.HIDE, 0.25f)
        p(Shapes.BLOB, sd * 0.05f, 0.18f, -0.26f, 0.025f, 0.44f * s, 0.39f * s, c.ear, Mat.HIDE, 0.3f)
        p(Shapes.BLOB, sd * 0.06f, 0.16f, -0.2f, 0.02f, 0.26f * s, 0.22f * s, c.earIn, Mat.HIDE, 0.3f)
        if (torn) p(Shapes.BOX, sd * 0.07f, 0.4f, -0.4f, 0.02f, 0.06f, 0.24f, c.flesh, Mat.HIDE, 0.5f)
        st.pop()
    }
    // Crest: red feathers raised in anger (a coal's glow in them then)
    for (k in 0 until 3) {
        st.push(); st.tr(0f, 0.4f, 0.25f - k * 0.16f); st.rx(-60f + k * 12f - 20f * rage)
        p(Shapes.CONE, 0f, 0f, 0f, 0.05f, 0.42f - k * 0.08f, 0.09f, c.crest, Mat.HIDE, 0.3f)
        if (rage > 0f && !dead) glow(Shapes.CONE, 0f, 0.25f, 0f, 0.025f, 0.15f, 0.05f, 0.9f, 0.3f, 0.05f)
        st.pop()
    }
    // ---- lower beak
    st.load(f, R.JAW * 16)
    pr(Shapes.CONE, 0f, 0.12f, 0.38f, 0f, 90f, 0f, 0.15f, 0.7f, 0.1f, c.beak, Mat.HIDE, 0.6f)
    p(Shapes.BOX, 0f, 0.18f, 0.6f, 0.2f, 0.03f, 0.5f, c.mouth, Mat.PLAIN, 0f)
    // Fire in its throat before it spits
    val ch = Rukka.glow(m)
    if (ch > 0.05f) glow(Shapes.BALL, 0f, 0.2f, 0.5f, 0.12f, 0.06f, 0.3f, 1.6f * ch, 0.7f * ch, 0.1f * ch)
    // ---- tail: long and whip-thin, a tuft of feathers at the end
    val tailN = if (m.tailCut) g.species.tailCutAt else R.TAIL_N
    for (i in 0 until tailN) {
        st.load(f, (R.TAIL0 + i) * 16)
        rukkaTail(sp, i)
    }
    if (m.tailCut) {
        st.load(f, (R.TAIL0 + tailN) * 16)
        p(Shapes.BLOB, 0f, 0f, 0f, sp.tailR[tailN] * 1.05f, sp.tailR[tailN] * 0.95f, 0.05f, c.flesh, Mat.HIDE, 0.6f)
    }
    // ---- legs: long, thin and bird-like, three toes forward and one back
    for (b in intArrayOf(R.LEG_L, R.LEG_R)) {
        st.load(f, b * 16)
        p(Shapes.BLOB, 0f, -0.55f, 0.05f, 0.4f, 0.75f, 0.45f, c.hide, Mat.EARTH, 0.25f)
        st.load(f, (b + 1) * 16)
        p(Shapes.CYL, 0f, -sp.shin, 0f, 0.16f, sp.shin, 0.18f, c.hideDk, Mat.EARTH, 0.3f)
        p(Shapes.BALL, 0f, 0f, 0f, 0.2f, 0.2f, 0.2f, c.hideDk, Mat.EARTH, 0.3f)
        st.load(f, (b + 2) * 16)
        p(Shapes.CYL, 0f, -sp.meta, 0f, 0.11f, sp.meta, 0.12f, c.beakDk, Mat.HIDE, 0.4f)
        for (k in 0 until 4) p(Shapes.CYL, 0f, -0.15f - k * 0.17f, 0f, 0.125f, 0.03f, 0.135f, c.claw, Mat.HIDE, 0.4f)
        st.load(f, (b + 3) * 16)
        p(Shapes.BALL, 0f, -0.05f, 0.05f, 0.16f, 0.1f, 0.16f, c.beakDk, Mat.HIDE, 0.4f)
        for (k in -1..1) {
            st.push(); st.ry(k * 28f)
            p(Shapes.BOX, 0f, -0.07f, 0.35f, 0.09f, 0.08f, 0.6f, c.beakDk, Mat.HIDE, 0.4f)
            pr(Shapes.CONE, 0f, -0.07f, 0.64f, 0f, 105f, 0f, 0.05f, 0.25f, 0.05f, c.claw, Mat.HIDE, 0.7f)
            st.pop()
        }
        pr(Shapes.CONE, 0f, -0.05f, -0.15f, 0f, -100f, 0f, 0.05f, 0.25f, 0.05f, c.claw, Mat.HIDE, 0.7f)
    }
    // ---- wings
    for (side in 0..1) membraneWing(g, side, m.wingTorn[side], c.wing, thick = 0.75f)
}

/** One joint of Rukka's tail (also drawn for the severed tail). */
internal fun Models.rukkaTail(sp: RigSpec, i: Int) {
    val c = RukkaLook
    val len = sp.tailLen[i]; val r = sp.tailR[i]
    val r2 = if (i + 1 < WyvernRig.TAIL_N) sp.tailR[i + 1] else r * 0.85f
    tube(r, r2, len, c.hide)
    p(Shapes.BLOB, 0f, -r * 0.4f, len * 0.5f, r * 0.75f, r * 0.55f, len * 0.6f, c.belly, Mat.HIDE, 0.2f)
    if (i % 2 == 0) pr(Shapes.CONE, 0f, r * 0.85f, len * 0.5f, 0f, 30f, 0f, 0.05f, 0.15f + r * 0.3f, 0.08f, c.hideDk, Mat.HIDE, 0.3f)
    if (i == WyvernRig.TAIL_N - 1) {
        for (k in -1..1) pr(Shapes.CONE, k * 0.08f, 0f, len * 0.9f, k * 18f, 95f, 0f, 0.08f, 0.6f - kotlin.math.abs(k) * 0.12f, 0.03f, c.crest, Mat.HIDE, 0.3f)
    }
}
