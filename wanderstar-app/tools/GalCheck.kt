import com.wanderstar.app.*
fun main() {
    var h = 17L
    for (i in 0 until 12000) {
        h = h * 31 + java.lang.Float.floatToIntBits(Galaxy.x[i]); h = h * 31 + java.lang.Float.floatToIntBits(Galaxy.y[i]); h = h * 31 + java.lang.Float.floatToIntBits(Galaxy.z[i])
        h = h * 31 + Galaxy.starKind(i); h = h * 31 + Galaxy.name(i).hashCode()
    }
    val s = Galaxy.system(Galaxy.home)
    println("hash $h home ${Galaxy.home} ${s.name} planets ${s.planets.map { it.name + ":" + it.kind + ":" + it.radius.toInt() }} worlds ${Galaxy.worldCount}")
    println("sys 77: ${Galaxy.system(77).planets.map { it.name + " " + it.x.toInt() + "," + it.z.toInt() + " " + it.kind }}")
}
