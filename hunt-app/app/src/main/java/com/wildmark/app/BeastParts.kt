package com.wildmark.app

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

/** Pieces the monsters' models share: degrees, a membrane wing on the rig's wing bones. */
internal fun degOf(rad: Float) = rad * 180f / PI.toFloat()

/** The colours of a membrane wing: its bones, the membrane (two shades), the veins, the claws. */
internal class WingLook(val bone: FloatArray, val boneDk: FloatArray, val mem: FloatArray, val memDk: FloatArray, val vein: FloatArray,
                        val claw: FloatArray, val spike: FloatArray? = null)

/**
 * A wing on the rig's wing bones: arm, forearm, wrist with a thumb claw, three long fingers, and the membrane stretched
 * between them and back to the flank (torn: ragged, in two pieces). [thick] scales the bones.
 */
internal fun Models.membraneWing(g: Hunt, side: Int, torn: Boolean, c: WingLook, thick: Float = 1f, fingerClaws: Boolean = true) {
    val R = WyvernRig
    val f = g.rig.f
    val sp = g.rig.spec
    val base = if (side == 0) R.WING_L else R.WING_R
    st.load(f, base * 16)
    p(Shapes.BLOB, sp.arm * 0.5f, 0f, 0f, sp.arm * 0.58f, 0.36f * thick, 0.4f * thick, c.bone, Mat.EARTH, 0.25f)
    st.load(f, (base + 1) * 16)
    p(Shapes.BLOB, sp.fore * 0.5f, 0f, 0f, sp.fore * 0.55f, 0.26f * thick, 0.28f * thick, c.bone, Mat.EARTH, 0.25f)
    if (c.spike != null) for (k in 0 until 3) pr(Shapes.CONE, 0.4f + k * sp.fore * 0.25f, 0.2f * thick, 0f, 0f, 0f, -20f, 0.07f * thick, 0.3f * thick, 0.07f * thick, c.spike, Mat.HIDE, 0.4f)
    st.load(f, (base + 2) * 16)
    p(Shapes.BLOB, 0f, 0f, 0f, 0.3f * thick, 0.26f * thick, 0.3f * thick, c.boneDk, Mat.EARTH, 0.3f)
    pr(Shapes.CONE, 0.05f, 0f, 0.15f, 0f, 75f, 0f, 0.1f * thick, 0.55f * thick, 0.1f * thick, c.claw, Mat.HIDE, 0.7f)
    for (k in 0 until 3) {
        st.load(f, (base + 3 + k) * 16)
        val L = sp.finger[k]
        pr(Shapes.BOX, L * 0.5f, 0f, 0f, 0f, 0f, 0f, L, (0.12f - k * 0.02f) * thick, (0.12f - k * 0.02f) * thick, c.boneDk, Mat.EARTH, 0.3f)
        p(Shapes.BALL, L * 0.33f, 0f, 0f, 0.1f * thick, 0.1f * thick, 0.1f * thick, c.boneDk, Mat.EARTH, 0.3f)
        if (fingerClaws) pr(Shapes.CONE, L, 0f, 0f, 0f, 0f, -90f, 0.05f * thick, 0.25f * thick, 0.05f * thick, c.claw, Mat.HIDE, 0.7f)
    }
    val w = g.rig.wingPts
    val o = side * 8 * 3
    fun px(i: Int) = w[o + i * 3]
    fun py(i: Int) = w[o + i * 3 + 1]
    fun pz(i: Int) = w[o + i * 3 + 2]
    val S = 0; val E = 1; val W = 2; val T0 = 3; val T1 = 4; val T2 = 5; val F = 6; val H = 7
    if (!torn) tri(px(W), py(W), pz(W), px(T0), py(T0), pz(T0), px(T1), py(T1), pz(T1), c.mem)
    else {
        val mx = (px(T0) + px(T1)) / 2; val my = (py(T0) + py(T1)) / 2; val mz = (pz(T0) + pz(T1)) / 2
        val cx = px(W) + (mx - px(W)) * 0.55f; val cy = py(W) + (my - py(W)) * 0.55f; val cz = pz(W) + (mz - pz(W)) * 0.55f
        tri(px(W), py(W), pz(W), px(T0), py(T0), pz(T0), cx, cy, cz, c.mem)
        tri(px(W), py(W), pz(W), cx, cy, cz, px(T1), py(T1), pz(T1), c.memDk)
    }
    tri(px(W), py(W), pz(W), px(T1), py(T1), pz(T1), px(T2), py(T2), pz(T2), c.memDk)
    tri(px(W), py(W), pz(W), px(T2), py(T2), pz(T2), px(E), py(E), pz(E), c.mem)
    tri(px(E), py(E), pz(E), px(T2), py(T2), pz(T2), px(F), py(F), pz(F), if (torn) c.memDk else c.mem)
    tri(px(S), py(S), pz(S), px(E), py(E), pz(E), px(F), py(F), pz(F), c.memDk)
    tri(px(S), py(S), pz(S), px(F), py(F), pz(F), px(H), py(H), pz(H), c.memDk)
    tri(px(S), py(S), pz(S), px(W), py(W), pz(W), px(E), py(E), pz(E), c.mem)
    // Veins: thin ridges out across each panel
    for ((a, b) in arrayOf(T0 to T1, T1 to T2, T2 to F)) {
        val mx = (px(a) + px(b)) * 0.5f; val my = (py(a) + py(b)) * 0.5f; val mz = (pz(a) + pz(b)) * 0.5f
        val sx = if (b == F) px(E) else px(W); val sy = if (b == F) py(E) else py(W); val sz = if (b == F) pz(E) else pz(W)
        val dx = mx - sx; val dy = my - sy; val dz = mz - sz
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l < 0.2f) continue
        st.reset()
        st.tr((sx + mx) / 2, (sy + my) / 2, (sz + mz) / 2)
        st.ry(degOf(atan2(dx, dz))); st.rx(-degOf(atan2(dy, sqrt(dx * dx + dz * dz))))
        p(Shapes.BOX, 0f, 0f, 0f, 0.05f * thick, 0.05f * thick, l * 0.85f, c.vein, Mat.HIDE, 0.2f)
    }
}
