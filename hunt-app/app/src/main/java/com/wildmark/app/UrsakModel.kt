package com.wildmark.app


/** Ursak's looks: thick white fur shading to grey, blue-grey skin at the face and paws, a ridge of ice spines, two great fangs. */
private object UrsakLook {
    val fur = rgb(0xE6EAEC); val furSh = rgb(0xC6CED6); val furDk = rgb(0x9AA6B0)
    val skin = rgb(0x4A5866); val skinDk = rgb(0x323C48); val spine = rgb(0x9CD2EE); val spineLt = rgb(0xD8F2FF)
    val claw = rgb(0x262A30); val fang = rgb(0xEEE8DA); val mouth = rgb(0x3A1E26); val tongue = rgb(0x8A3A4A)
    val nose = rgb(0x1E2228); val flesh = rgb(0xB0404A)
}

internal fun Models.drawUrsak(g: Hunt) {
    val c = UrsakLook
    val m = g.mon
    val rig = g.rig
    val f = rig.f
    val dead = m.state == WState.DEAD
    val rage = if (m.enraged) 1f else 0f
    val ch = Ursak.glow(m)
    val R = WyvernRig
    val sp = rig.spec
    // ---- hindquarters: a great mound of fur, shaggy underneath
    st.load(f, R.PELVIS * 16)
    p(Shapes.BLOB, 0f, 0.05f, 0.1f, 1.1f, 1.0f, 1.2f, c.fur, Mat.HIDE, 0.05f)
    p(Shapes.BLOB, 0f, 0.0f, 0.9f, 1.1f, 1.02f, 1.0f, c.fur, Mat.HIDE, 0.05f)
    p(Shapes.BLOB, 0f, -0.45f, 0.5f, 0.85f, 0.6f, 1.1f, c.furSh, Mat.HIDE, 0.05f)
    for (k in 0 until 6) pr(Shapes.CONE, ((k * 37) % 5 - 2) * 0.3f, -0.85f, -0.2f + k * 0.25f, 0f, 180f, (k % 3 - 1) * 12f, 0.18f, 0.35f, 0.15f, c.furSh, Mat.HIDE, 0.05f)
    // Ice spines down the spine (glowing when angry or gathering frost)
    for (k in 0 until 4) spineCone(0f, 0.95f - k * 0.02f, 0.9f - k * 0.4f, -35f, 0.5f - k * 0.06f, ch + 0.25f * rage)
    // ---- shoulders and chest: the hump of muscle over the forelegs
    st.load(f, R.CHEST * 16)
    p(Shapes.BLOB, 0f, 0.1f, 0f, 1.22f, 1.15f, 1.15f, c.fur, Mat.HIDE, 0.05f)
    p(Shapes.BLOB, 0f, 0.55f, -0.3f, 0.95f, 0.65f, 0.9f, c.fur, Mat.HIDE, 0.05f)
    p(Shapes.BLOB, 0f, -0.4f, 0.4f, 0.9f, 0.7f, 0.85f, c.furSh, Mat.HIDE, 0.05f)
    for (k in 0 until 5) pr(Shapes.CONE, ((k * 53) % 5 - 2) * 0.32f, -0.95f, -0.3f + k * 0.22f, 0f, 180f, (k % 3 - 1) * 14f, 0.2f, 0.38f, 0.16f, c.furSh, Mat.HIDE, 0.05f)
    for (k in 0 until 4) spineCone(0f, 1.1f - k * 0.03f, 0.3f - k * 0.38f, -30f, 0.65f - k * 0.04f, ch + 0.25f * rage)
    for (sd in sides) for (k in 0 until 2) spineCone(sd * (0.45f + k * 0.15f), 0.95f - k * 0.15f, 0.1f - k * 0.3f, -40f, 0.4f - k * 0.08f, ch + 0.25f * rage, sd * 25f)
    // ---- neck: short, buried in a ruff of fur
    val nl = rig.neckLen
    for (i in 0 until R.NECK_N) {
        st.load(f, (R.NECK0 + i) * 16)
        val r = 0.82f - i * 0.05f
        tube(r, r - 0.05f, nl, c.fur)
        if (i == 0) for (k in 0 until 6) { st.push(); st.rz(k * 60f); pr(Shapes.CONE, 0f, r * 0.8f, 0.1f, 0f, -30f, 0f, 0.22f, 0.4f, 0.18f, c.furSh, Mat.HIDE, 0.05f); st.pop() }
    }
    // ---- head: broad, a blunt muzzle of blue-grey skin, small round ears, pale eyes
    st.load(f, R.HEAD * 16)
    st.sc(1.15f, 1.15f, 1.15f)
    p(Shapes.BLOB, 0f, 0.12f, 0.25f, 0.62f, 0.55f, 0.62f, c.fur, Mat.HIDE, 0.05f)
    p(Shapes.BLOB, 0f, -0.02f, 0.75f, 0.42f, 0.36f, 0.42f, c.skin, Mat.HIDE, 0.2f)
    p(Shapes.BLOB, 0f, 0.08f, 1.1f, 0.2f, 0.15f, 0.12f, c.nose, Mat.HIDE, 0.5f)
    for (sd in sides) {
        p(Shapes.BLOB, sd * 0.45f, 0.62f, 0.05f, 0.16f, 0.18f, 0.1f, c.furSh, Mat.HIDE, 0.05f)                       // ears
        p(Shapes.BLOB, sd * 0.45f, 0.62f, 0.09f, 0.09f, 0.11f, 0.04f, c.skinDk, Mat.HIDE, 0.1f)
        val gl = if (dead) 0f else 0.7f + 0.6f * rage
        glow(Shapes.BALL, sd * 0.32f, 0.3f, 0.66f, 0.06f, 0.05f, 0.05f, 0.5f * gl, 0.85f * gl, 1.2f * gl)
        p(Shapes.BOX, sd * 0.3f, 0.4f, 0.62f, 0.16f, 0.05f, 0.08f, c.furDk, Mat.HIDE, 0.05f)                          // brow
        // Cheek fur sweeping back
        pr(Shapes.CONE, sd * 0.55f, 0.0f, 0.2f, sd * -60f, 90f, 0f, 0.16f, 0.4f, 0.14f, c.fur, Mat.HIDE, 0.05f)
    }
    for (sd in sides) for (k in 0 until 4) pr(Shapes.CONE, sd * (0.28f - k * 0.04f), -0.28f, 0.6f + k * 0.13f, 0f, 180f, 0f, 0.03f, 0.1f, 0.03f, c.fang, Mat.HIDE, 0.6f)
    // ---- jaw, with the two great fangs jutting up from it (one snapped once the head is broken)
    st.load(f, R.JAW * 16)
    st.sc(1.15f, 1.15f, 1.15f)
    p(Shapes.BLOB, 0f, -0.12f, 0.55f, 0.38f, 0.2f, 0.5f, c.skin, Mat.HIDE, 0.2f)
    p(Shapes.BOX, 0f, 0.04f, 0.6f, 0.5f, 0.05f, 0.7f, c.mouth, Mat.PLAIN, 0f)
    p(Shapes.BOX, 0f, 0.07f, 0.55f, 0.28f, 0.04f, 0.5f, c.tongue, Mat.HIDE, 0.5f)
    for (sd in sides) {
        val len = if (m.headBroken && sd > 0) 0.18f else 0.5f
        st.push(); st.tr(sd * 0.3f, 0.0f, 0.85f); st.rz(-sd * 10f); st.rx(-15f)
        p(Shapes.CONE, 0f, 0f, 0f, 0.08f, len, 0.08f, c.fang, Mat.HIDE, 0.6f)
        st.pop()
    }
    if (ch > 0.05f && !dead) glow(Shapes.BALL, 0f, 0.15f, 0.5f, 0.2f, 0.08f, 0.3f, 0.5f * ch, 0.8f * ch, 1.2f * ch)
    // ---- the stub of a tail
    st.load(f, R.TAIL0 * 16)
    p(Shapes.BLOB, 0f, 0f, 0.15f, 0.42f, 0.38f, 0.45f, c.fur, Mat.HIDE, 0.05f)
    pr(Shapes.CONE, 0f, 0f, 0.45f, 0f, 90f, 0f, 0.25f, 0.35f, 0.22f, c.furSh, Mat.HIDE, 0.05f)
    // ---- hind legs: heavy haunches, broad paws
    for (b in intArrayOf(R.LEG_L, R.LEG_R)) {
        st.load(f, b * 16)
        p(Shapes.BLOB, 0f, -0.4f, 0.05f, 0.55f, 0.65f, 0.6f, c.fur, Mat.HIDE, 0.05f)
        st.load(f, (b + 1) * 16)
        p(Shapes.BLOB, 0f, -0.38f, 0f, 0.38f, 0.5f, 0.4f, c.furSh, Mat.HIDE, 0.05f)
        st.load(f, (b + 2) * 16)
        p(Shapes.BLOB, 0f, -0.2f, 0f, 0.3f, 0.3f, 0.32f, c.furSh, Mat.HIDE, 0.05f)
        st.load(f, (b + 3) * 16)
        p(Shapes.BLOB, 0f, -0.06f, 0.2f, 0.36f, 0.14f, 0.45f, c.skin, Mat.HIDE, 0.2f)
        for (k in -1..1) pr(Shapes.CONE, k * 0.18f, -0.08f, 0.62f, k * 10f, 100f, 0f, 0.05f, 0.22f, 0.05f, c.claw, Mat.HIDE, 0.6f)
    }
    // ---- forelegs: thick arms, great paws with hooked claws (broken stubs once broken)
    for ((side, b) in intArrayOf(R.WING_L, R.WING_R).withIndex()) {
        st.load(f, b * 16)
        p(Shapes.BLOB, 0f, -sp.arm * 0.45f, 0f, 0.48f, sp.arm * 0.62f, 0.52f, c.fur, Mat.HIDE, 0.05f)
        pr(Shapes.CONE, 0f, -sp.arm * 0.7f, -0.35f, 0f, -150f, 0f, 0.2f, 0.4f, 0.16f, c.furSh, Mat.HIDE, 0.05f)       // shaggy elbow
        st.load(f, (b + 1) * 16)
        p(Shapes.BLOB, 0f, -sp.fore * 0.48f, 0.02f, 0.38f, sp.fore * 0.58f, 0.42f, c.furSh, Mat.HIDE, 0.05f)
        st.load(f, (b + 2) * 16)
        p(Shapes.BLOB, 0f, -0.08f, 0.18f, 0.42f, 0.18f, 0.5f, c.skin, Mat.HIDE, 0.2f)
        p(Shapes.BLOB, 0f, 0.05f, 0.05f, 0.4f, 0.2f, 0.4f, c.fur, Mat.HIDE, 0.05f)
        val broken = m.wingTorn[side]
        for (k in 0 until 4) pr(Shapes.CONE, (k - 1.5f) * 0.18f, -0.1f, 0.62f, (k - 1.5f) * 8f, 110f, 0f, 0.07f, if (broken && k % 2 == 0) 0.12f else 0.38f, 0.07f, c.claw, Mat.HIDE, 0.6f)
        if (broken) p(Shapes.BOX, 0f, 0f, 0.55f, 0.5f, 0.04f, 0.06f, c.flesh, Mat.HIDE, 0.5f)
    }
}

/** One ice spine: pale blue, tipped white, its frost lit from within by [k] (0..1). */
private fun Models.spineCone(x: Float, y: Float, z: Float, pitch: Float, len: Float, k: Float, roll: Float = 0f) {
    val c = UrsakLook
    st.push(); st.tr(x, y, z); st.rz(roll); st.rx(pitch)
    p(Shapes.CONE, 0f, 0f, 0f, 0.13f, len, 0.13f, c.spine, Mat.METAL, 1.2f)
    p(Shapes.CONE, 0f, len * 0.55f, 0f, 0.06f, len * 0.45f, 0.06f, c.spineLt, Mat.METAL, 1.4f)
    if (k > 0.05f) glow(Shapes.CONE, 0f, 0.05f, 0f, 0.08f, len * 0.8f, 0.08f, 0.3f * k, 0.55f * k, 0.8f * k)
    st.pop()
}
