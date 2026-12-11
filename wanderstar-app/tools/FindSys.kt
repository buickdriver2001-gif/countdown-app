import com.wanderstar.app.*
fun main() {
    val i = (0 until Galaxy.COUNT).first { Galaxy.name(it) == "Peor" }
    val s = Galaxy.system(i)
    println("Peor $i: belt ${s.belt?.radius} w ${s.belt?.halfWidth} h ${s.belt?.halfHeight}; giant ${s.giant?.radius} at ${s.giant?.let { kotlin.math.sqrt(it.x*it.x+it.z*it.z) }}; nebula ${s.nebula?.radius}")
}
