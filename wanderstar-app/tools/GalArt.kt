import com.wanderstar.app.GalaxyArt
fun main() {
    val n = 96
    val out = java.io.DataOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream("/tmp/gal/k.raw")))
    for (arms in intArrayOf(0, 2, 3, 4, 5, 6)) for (t in 0 until 4) for (p in GalaxyArt.pixels(arms, t, n)) out.writeInt(p)
    out.close()
}
