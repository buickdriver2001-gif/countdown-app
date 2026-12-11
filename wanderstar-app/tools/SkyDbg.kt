import com.wanderstar.app.*
fun main() {
    for (i in intArrayOf(5, 40, 300)) {
        val sys = Galaxy.system(i)
        val r = Rng(Rng.mix(sys.seed, 404))
        val ca = FloatArray(3); val cb = FloatArray(3); val cc = FloatArray(3)
        val h = r.f()
        PlanetSpec.hsv(h, 0.65f + r.f() * 0.3f, 0.9f, ca)
        PlanetSpec.hsv(h + 0.12f + r.f() * 0.25f, 0.6f, 0.85f, cb)
        PlanetSpec.hsv(h + 0.5f, 0.5f, 0.9f, cc)
        val neb = 0.35f + r.f() * 0.9f
        println("sys $i h=$h neb=$neb A=${ca.toList()} B=${cb.toList()} seed=${r.f()*50} ${r.f()*50} ${r.f()*50}")
    }
}
