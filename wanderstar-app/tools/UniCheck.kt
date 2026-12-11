import com.wanderstar.app.*
fun main() {
    for (g in intArrayOf(1, 2, 3, 17, 200)) {
        Galaxy.load(g)
        println("$g ${Galaxy.galaxyName} arms ${Galaxy.arms}/${Universe.arms(g)} stars ${Galaxy.COUNT - 1}/${Universe.stars(g)} hole ${(Galaxy.holeRadius / 1000).toInt()}/${Universe.holeKm(g)} dist ${"%.1f".format(Universe.distance(0, g))} Mly home ${Galaxy.home} core ${Galaxy.name(Galaxy.CORE)} planets ${Galaxy.system(Galaxy.CORE).planets.size}")
    }
    var near = 1e9f; var far = 0f
    for (g in 1 until Universe.COUNT) { near = minOf(near, Universe.distance(0, g)); far = maxOf(far, Universe.distance(0, g)) }
    println("nearest galaxy ${"%.1f".format(near)} Mly, farthest ${"%.1f".format(far)} Mly")
}
