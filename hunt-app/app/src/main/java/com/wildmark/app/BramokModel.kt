package com.wildmark.app

/** Bramok's looks: grey-brown hide caked in dried mud, slabs of stone down its back, a domed stone crown, tusks, a rock club. */
private object BramokLook {
    val hide = rgb(0x6E5A48); val hideDk = rgb(0x4A3C30); val belly = rgb(0x9A8670); val bellyDk = rgb(0x7E6C58)
    val mud = rgb(0x7A6244); val mudDk = rgb(0x5A4632); val stone = rgb(0x9A9284); val stoneDk = rgb(0x6E685E); val stoneLt = rgb(0xB4AC9C)
    val tusk = rgb(0xE6DCC4); val claw = rgb(0x2A2420); val mouth = rgb(0x3A1A14); val tooth = rgb(0xE0D6C0); val flesh = rgb(0xB0404A)
    val pupil = rgb(0x120806); val crack = rgb(0x2E2622)
}

internal fun Models.drawBramok(g: Hunt) {
    val c = BramokLook
    val m = g.mon
    val rig = g.rig
    val f = rig.f
    val dead = m.state == WState.DEAD
    val rage = if (m.enraged) 1f else 0f
    val R = WyvernRig
    val sp = rig.spec
    // ---- hips: massive, mud caked over the hide, stone slabs down the spine
    st.load(f, R.PELVIS * 16)
    p(Shapes.BLOB, 0f, 0.05f, 0.15f, 1.55f, 1.42f, 1.85f, c.hide, Mat.EARTH, 0.15f)
    p(Shapes.BLOB, 0f, 0.05f, 1.3f, 1.5f, 1.4f, 1.4f, c.hide, Mat.EARTH, 0.15f)
    p(Shapes.BLOB, 0f, -0.55f, 0.7f, 1.2f, 0.9f, 1.55f, c.belly, Mat.HIDE, 0.15f)
    for (k in 0 until 5) p(Shapes.BLOB, ((k * 53) % 7 - 3) * 0.3f, 0.6f + (k % 2) * 0.3f, -0.6f + k * 0.5f, 0.6f, 0.4f, 0.55f, if (k % 2 == 0) c.mud else c.mudDk, Mat.EARTH, 0.05f)
    for (k in 0 until 4) pr(Shapes.BOX, 0f, 1.35f - k * 0.05f, 1.0f - k * 0.6f, 0f, -10f, (k % 2 - 0.5f) * 8f, 1.0f - k * 0.08f, 0.35f, 0.62f, if (k % 2 == 0) c.stone else c.stoneDk, Mat.EARTH, 0.1f)
    // ---- chest: deep, with the tiny arms hung beneath
    st.load(f, R.CHEST * 16)
    p(Shapes.BLOB, 0f, -0.05f, 0f, 1.6f, 1.5f, 1.6f, c.hide, Mat.EARTH, 0.15f)
    p(Shapes.BLOB, 0f, -0.6f, 0.4f, 1.25f, 0.95f, 1.3f, c.belly, Mat.HIDE, 0.15f)
    for (k in 0 until 4) p(Shapes.BOX, 0f, -1.35f + k * 0.04f, -0.5f + k * 0.42f, 1.0f - k * 0.08f, 0.08f, 0.36f, c.bellyDk, Mat.HIDE, 0.2f)
    for (k in 0 until 3) pr(Shapes.BOX, 0f, 1.4f - k * 0.04f, 0.9f - k * 0.6f, 0f, -14f, (k % 2 - 0.5f) * 10f, 1.15f - k * 0.08f, 0.38f, 0.64f, if (k % 2 == 0) c.stoneDk else c.stone, Mat.EARTH, 0.1f)
    for (sd in sides) p(Shapes.BLOB, sd * 1.0f, 0.4f, 0.3f, 0.6f, 0.55f, 0.7f, c.mud, Mat.EARTH, 0.05f)
    // ---- neck: short and immensely thick
    val nl = rig.neckLen
    for (i in 0 until R.NECK_N) {
        st.load(f, (R.NECK0 + i) * 16)
        val r = 1.05f - i * 0.06f
        tube(r, r - 0.06f, nl, c.hide)
        p(Shapes.BLOB, 0f, -r * 0.42f, nl * 0.5f, r * 0.75f, r * 0.55f, nl * 0.7f, c.belly, Mat.HIDE, 0.15f)
        pr(Shapes.BOX, 0f, r * 0.82f, nl * 0.4f, 0f, -12f, 0f, r * 0.9f, 0.22f, nl * 0.7f, c.stoneDk, Mat.EARTH, 0.1f)
    }
    // ---- head: the great domed crown of stone (cracked once it's been broken), small deep eyes, tusks
    st.load(f, R.HEAD * 16)
    p(Shapes.BLOB, 0f, 0.0f, 0.55f, 0.82f, 0.72f, 0.95f, c.hide, Mat.EARTH, 0.15f)
    p(Shapes.BLOB, 0f, -0.15f, 1.25f, 0.6f, 0.5f, 0.55f, c.hide, Mat.EARTH, 0.15f)
    // The crown: a dome over the brow, ridged, its front a flat battering face
    p(Shapes.BLOB, 0f, 0.55f, 0.6f, 1.0f, 0.62f, 1.05f, c.stone, Mat.EARTH, 0.1f)
    p(Shapes.BLOB, 0f, 0.45f, 1.25f, 0.85f, 0.58f, 0.42f, c.stoneLt, Mat.EARTH, 0.1f)
    for (sd in sides) {
        pr(Shapes.BLOB, sd * 0.7f, 0.6f, 0.45f, sd * 20f, 0f, sd * 25f, 0.35f, 0.4f, 0.75f, c.stoneDk, Mat.EARTH, 0.1f)
        for (k in 0 until 3) pr(Shapes.CONE, sd * (0.5f + k * 0.15f), 0.9f - k * 0.08f, 0.6f - k * 0.3f, 0f, -40f, sd * 35f, 0.12f, 0.35f, 0.12f, c.stoneDk, Mat.EARTH, 0.1f)
        // Eyes: small, deep under the crown
        val gl = if (dead) 0f else 0.6f + 0.6f * rage
        glow(Shapes.BALL, sd * 0.55f, 0.12f, 1.1f, 0.06f, 0.05f, 0.06f, 1.0f * gl, 0.55f * gl, 0.15f * gl)
        p(Shapes.BOX, sd * 0.25f, -0.12f, 1.78f, 0.08f, 0.05f, 0.05f, c.pupil, Mat.PLAIN, 0f)
    }
    if (m.headBroken) {
        p(Shapes.BOX, 0.2f, 1.02f, 0.7f, 0.06f, 0.05f, 0.9f, c.crack, Mat.PLAIN, 0f); p(Shapes.BOX, -0.3f, 0.95f, 0.9f, 0.05f, 0.05f, 0.6f, c.crack, Mat.PLAIN, 0f)
        p(Shapes.BOX, 0f, 0.8f, 1.5f, 0.6f, 0.06f, 0.05f, c.crack, Mat.PLAIN, 0f)
    }
    for (sd in sides) for (k in 0 until 6) pr(Shapes.CONE, sd * (0.48f - k * 0.04f), -0.42f, 0.8f + k * 0.17f, 0f, 180f, 0f, 0.04f, 0.13f, 0.04f, c.tooth, Mat.HIDE, 0.6f)
    // ---- jaw, with the tusks curving up from its corners
    st.load(f, R.JAW * 16)
    p(Shapes.BLOB, 0f, -0.15f, 0.75f, 0.6f, 0.3f, 0.9f, c.hideDk, Mat.EARTH, 0.15f)
    p(Shapes.BOX, 0f, 0.05f, 0.8f, 0.7f, 0.05f, 1.1f, c.mouth, Mat.PLAIN, 0f)
    for (sd in sides) {
        st.push(); st.tr(sd * 0.5f, -0.05f, 1.15f); st.rz(-sd * 25f); st.rx(-35f)
        val tl = if (m.headBroken && sd > 0) 0.35f else 0.75f
        p(Shapes.CONE, 0f, 0f, 0f, 0.13f, tl, 0.13f, c.tusk, Mat.HIDE, 0.6f)
        st.pop()
    }
    // ---- tail: thick, mud caked, ending in a great club of rock
    val tailN = if (m.tailCut) g.species.tailCutAt else R.TAIL_N
    for (i in 0 until tailN) {
        st.load(f, (R.TAIL0 + i) * 16)
        bramokTail(sp, i)
    }
    if (m.tailCut) {
        st.load(f, (R.TAIL0 + tailN) * 16)
        p(Shapes.BLOB, 0f, 0f, 0f, sp.tailR[tailN] * 1.05f, sp.tailR[tailN] * 0.95f, 0.06f, c.flesh, Mat.HIDE, 0.5f)
    }
    // ---- legs: pillars, round feet with blunt toes
    for (b in intArrayOf(R.LEG_L, R.LEG_R)) {
        st.load(f, b * 16)
        p(Shapes.BLOB, 0f, -0.65f, 0.05f, 0.7f, 1.0f, 0.78f, c.hide, Mat.EARTH, 0.15f)
        p(Shapes.BLOB, 0f, -0.3f, 0.25f, 0.55f, 0.5f, 0.55f, c.mud, Mat.EARTH, 0.05f)
        st.load(f, (b + 1) * 16)
        p(Shapes.BLOB, 0f, -0.55f, 0f, 0.55f, 0.72f, 0.58f, c.hide, Mat.EARTH, 0.15f)
        for (k in 0 until 2) pr(Shapes.BOX, 0f, -0.3f - k * 0.4f, 0.42f, 0f, 6f, 0f, 0.6f, 0.3f, 0.15f, c.stoneDk, Mat.EARTH, 0.1f)
        st.load(f, (b + 2) * 16)
        p(Shapes.BLOB, 0f, -0.32f, 0f, 0.45f, 0.45f, 0.48f, c.hideDk, Mat.EARTH, 0.15f)
        st.load(f, (b + 3) * 16)
        p(Shapes.BLOB, 0f, -0.08f, 0.2f, 0.6f, 0.2f, 0.65f, c.hideDk, Mat.EARTH, 0.15f)
        for (k in -1..1) pr(Shapes.CONE, k * 0.32f, -0.12f, 0.75f, k * 15f, 100f, 0f, 0.13f, 0.28f, 0.11f, c.claw, Mat.HIDE, 0.4f)
    }
    // ---- the stubby arms
    for ((side, b) in intArrayOf(R.WING_L, R.WING_R).withIndex()) {
        st.load(f, b * 16)
        p(Shapes.BLOB, sp.arm * 0.5f, 0f, 0f, sp.arm * 0.6f, 0.3f, 0.32f, c.hide, Mat.EARTH, 0.15f)
        st.load(f, (b + 1) * 16)
        p(Shapes.BLOB, sp.fore * 0.5f, 0f, 0f, sp.fore * 0.55f, 0.24f, 0.26f, if (m.wingTorn[side]) c.flesh else c.hideDk, Mat.EARTH, 0.15f)
        st.load(f, (b + 2) * 16)
        for (k in 0 until 3) pr(Shapes.CONE, 0.05f, 0f, (k - 1) * 0.12f, 0f, 0f, -90f, 0.05f, 0.25f, 0.05f, c.claw, Mat.HIDE, 0.5f)
    }
}

/** One joint of Bramok's tail (also drawn for the severed tail): the last ones are the club. */
internal fun Models.bramokTail(sp: RigSpec, i: Int) {
    val c = BramokLook
    val len = sp.tailLen[i]; val r = sp.tailR[i]
    val r2 = if (i + 1 < WyvernRig.TAIL_N) sp.tailR[i + 1] else r * 0.9f
    tube(r, r2, len, c.hide)
    p(Shapes.BLOB, 0f, -r * 0.4f, len * 0.5f, r * 0.78f, r * 0.55f, len * 0.6f, c.belly, Mat.HIDE, 0.15f)
    if (i % 2 == 0) pr(Shapes.BOX, 0f, r * 0.85f, len * 0.5f, 0f, 8f, 0f, r * 1.0f, 0.18f, len * 0.6f, c.stoneDk, Mat.EARTH, 0.1f)
    if (i == WyvernRig.TAIL_N - 1) {
        // The club: a great knobbed lump of rock
        p(Shapes.BLOB, 0f, 0f, len * 1.1f, 0.95f, 0.8f, 1.1f, c.stone, Mat.EARTH, 0.1f)
        for (k in 0 until 6) {
            val a = k * 60f
            st.push(); st.tr(0f, 0f, len * 1.1f); st.rz(a); st.rx(70f + (k % 2) * 25f)
            p(Shapes.CONE, 0f, 0.6f, 0f, 0.28f, 0.5f, 0.28f, if (k % 2 == 0) c.stoneDk else c.stoneLt, Mat.EARTH, 0.1f)
            st.pop()
        }
    }
}
