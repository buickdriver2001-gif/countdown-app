import com.wanderstar.app.*
fun main() {
    val sys = Galaxy.system(Galaxy.home)
    val gpu = FakeGpu()
    val b = Body(sys.planets.first { it.kind == Kind.LUSH }, gpu)
    // Stand on the ground and let the terrain build around the camera, timing it
    val d = V3(b.sunDir.x + 0.6, b.sunDir.y + 0.3, b.sunDir.z).norm()
    val g = b.world.groundRadius(d.x, d.y, d.z, 1.2f)
    val cam = V3(d.x * (g + 2), d.y * (g + 2), d.z * (g + 2))
    val t0 = System.nanoTime()
    var frames = 0
    while (frames < 5000) {
        b.terrain.update(cam.x, cam.y, cam.z, null, 50, 785.0)
        frames++
        if (frames > 5 && b.terrain.pending == 0) break
        Thread.sleep(2)
    }
    val ms = (System.nanoTime() - t0) / 1e6
    println("built ${b.terrain.built} patches in ${"%.0f".format(ms)} ms with 3 threads: ${"%.1f".format(ms * 3 / b.terrain.built)} ms per patch per thread; drawn ${b.terrain.drawList.size}")
}
