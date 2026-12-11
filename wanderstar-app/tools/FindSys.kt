import com.wanderstar.app.*
fun main() {
    // How common the dust clouds are now, and the first few systems near home with one
    val n = (0 until Galaxy.COUNT).count { Galaxy.system(it).nebula != null }
    println("systems with a dust cloud: $n of ${Galaxy.COUNT}")
    println("home ${Galaxy.home} ${Galaxy.name(Galaxy.home)} nebula ${Galaxy.system(Galaxy.home).nebula?.radius}")
    println("first with one: " + (0 until Galaxy.COUNT).filter { Galaxy.system(it).nebula != null }.take(5))
}
