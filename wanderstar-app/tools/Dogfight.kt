import com.wanderstar.app.*
fun main() {
    val g = Game(object : Terrain.Gpu { override fun upload(c: Terrain.Chunk) = true; override fun free(c: Terrain.Chunk) {} }, { it.terrain.dispose() })
    g.start()
    val dt = 1.0 / 30
    g.input.takeOff = true
    var t = 0.0
    while (t < 40 && g.scene.bodies.any { it.altitude(g.pos) < it.spec.airHeight + 4000 }) {
        val b = g.near!!; val up = V3(g.pos.x - b.pos.x, g.pos.y - b.pos.y, g.pos.z - b.pos.z).norm()
        g.frame.look(V3(g.frame.fwd.x * 0.3 + up.x, g.frame.fwd.y * 0.3 + up.y, g.frame.fwd.z * 0.3 + up.z).norm(), g.frame.up)
        g.input.boost = true; g.step(dt); t += dt; g.takeMessages()
    }
    g.input.boost = false
    g.combat.spawn(1000)
    t = 0.0
    var log = 0.0
    while (t < 90 && g.mode == Game.Mode.FLY) {
        g.step(dt); t += dt; g.takeMessages()
        if (t - log >= 7.5) { log = t; println("t=${t.toInt()} shield ${g.combat.shield.toInt()} hull ${g.combat.hull.toInt()} pirates ${g.combat.pirates.size} dist ${g.combat.pirates.map { it.pos.dist(g.pos).toInt() }} mode ${g.mode}") }
    }
}
