import com.wanderstar.app.*
fun main() {
    for (r in floatArrayOf(40f, 50f, 60f, 70f, 80f)) {
        var mn = 1e9.toInt(); var sum = 0; var zero = 0
        for (s in 0 until Galaxy.COUNT step 37) { val n = Galaxy.inReach(s, r).count { it != s }; mn = minOf(mn, n); sum += n; if (n == 0) zero++ }
        println("range $r: home ${Galaxy.inReach(Galaxy.home, r).size}, min $mn, avg ${sum / (Galaxy.COUNT / 37)}, none $zero")
    }
}
