package com.wanderstar.app

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.Locale
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.min

/**
 * Up to three pilots sharing one sky. Phones only send where they are. The galaxy is already the same on every
 * phone, because it is built from the same seed. A public broker carries the messages, so nobody has to run a server.
 */
object Room {
    const val MAX = 3
    private val BROKERS = arrayOf("broker.hivemq.com" to 8883, "broker.emqx.io" to 8883)
    private const val STALE = 4500L
    private const val SEND_MS = 80L
    private const val ABC = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    /** Another pilot, as they are right now (their place is smoothed between the messages we've had). */
    class Pilot(
        val id: String,
        val name: String,
        val universe: Int,
        val galaxy: Int,
        val system: Int,
        val x: Double, val y: Double, val z: Double,
        val vx: Double, val vy: Double, val vz: Double,
        val fx: Double, val fy: Double, val fz: Double,
        val ux: Double, val uy: Double, val uz: Double,
        val ship: Int,
        val big: Boolean,
        val onFoot: Boolean,
        val course: Int,
        val cruise: Double,
        val gcourse: Int,
        val slot: Int,
        val want: Boolean,
        val credits: Int,
        val cargo: IntArray,
    )

    @Volatile var linked = false
        private set
    @Volatile var code = ""
        private set
    @Volatile var status = "Fly together with up to 3 pilots"
        private set
    /** This pilot is asking to trade. The others see a marker. */
    @Volatile var wantTrade = false

    /**
     * A meeting point someone in the room set: a system (in a universe and galaxy) for everyone to go to together.
     * [heard] is when this phone heard of it (the newest one heard wins, whatever the phones' clocks say).
     */
    class Meet(val universe: Int, val galaxy: Int, val system: Int, val name: String, val by: String, val stamp: Long, val heard: Long)

    /** A trade message from another pilot. */
    class Deal(val from: String, val seq: Long, val kind: Char, val res: Int, val qty: Int, val price: Int)

    private val gate = Any()
    @Volatile private var epoch = 0
    private var worker: Thread? = null
    private var stop = false
    @Volatile private var socket: SSLSocket? = null
    private var myId = ""
    private var myName = "Pilot"
    /** The meeting point this pilot set (null: none). */
    private var myMeet: Meet? = null
    private var joined = 0L
    private var hosting = false

    private var snapReady = false
    private var uni = 0; private var gal = 0; private var sys = 0
    private var x = 0.0; private var y = 0.0; private var z = 0.0
    private var fx = 0.0; private var fy = 0.0; private var fz = 1.0
    private var ux = 0.0; private var uy = 1.0; private var uz = 0.0
    private var ship = 0; private var big = false; private var onFoot = false
    private var course = -1; private var cruise = 0.0; private var gcourse = -1
    private var credits = 0
    private val hold = IntArray(16)

    private class Track(val id: String) {
        var name = "Pilot"
        var joined = 0L
        var seen = 0L
        var universe = 0; var galaxy = 0; var system = 0
        var ax = 0.0; var ay = 0.0; var az = 0.0; var at = 0L
        var bx = 0.0; var by = 0.0; var bz = 0.0; var bt = 0L
        var fx = 0.0; var fy = 0.0; var fz = 1.0
        var pfx = 0.0; var pfy = 0.0; var pfz = 1.0
        var ux = 0.0; var uy = 1.0; var uz = 0.0
        var pux = 0.0; var puy = 1.0; var puz = 0.0
        var ship = 0; var big = false; var onFoot = false
        var course = -1; var cruise = 0.0; var gcourse = -1
        var meet: Meet? = null
        var ac = 0.0; var bc = 0.0
        var want = false
        var credits = 0
        val cargo = IntArray(16)
    }

    private val tracks = HashMap<String, Track>()
    private val outbox = ArrayList<String>()
    private val inbox = ArrayList<Deal>()

    /** A fresh room. [name] is what the others see. */
    fun host(name: String) = start(newCode(), name, true)

    /** Join a room by its code. */
    fun join(room: String, name: String) {
        val c = room.trim().uppercase(Locale.US).filter { it in ABC }
        if (c.length != 4) { status = "Enter the 4-character code"; return }
        start(c, name, false)
    }

    fun leave() {
        epoch++
        stop = true
        linked = false
        code = ""
        wantTrade = false
        try { socket?.close() } catch (_: Exception) {}
        synchronized(gate) { tracks.clear(); snapReady = false; outbox.clear(); inbox.clear(); myMeet = null }
        status = "Left the room. You're flying alone"
    }

    /** Where this phone is, copied from the game thread. Sent on to the others a few times a second. */
    fun share(universe: Int, galaxy: Int, system: Int, px: Double, py: Double, pz: Double,
              ffx: Double, ffy: Double, ffz: Double, uux: Double, uuy: Double, uuz: Double,
              design: Int, aboard: Boolean, foot: Boolean, courseTo: Int, cruiseAmt: Double, galaxyTo: Int,
              money: Int, holdIn: IntArray) {
        if (!linked && code.isEmpty()) return
        synchronized(gate) {
            uni = universe; gal = galaxy; sys = system
            x = px; y = py; z = pz
            fx = ffx; fy = ffy; fz = ffz
            ux = uux; uy = uuy; uz = uuz
            ship = design; big = aboard; onFoot = foot
            course = courseTo; cruise = cruiseAmt; gcourse = galaxyTo
            credits = money
            val n = min(hold.size, holdIn.size)
            for (i in 0 until n) hold[i] = holdIn[i]
            for (i in n until hold.size) hold[i] = 0
            snapReady = true
        }
    }

    /** Sets a meeting point for everyone in the room: the system [system] of galaxy [galaxy] in universe [universe]. */
    fun proposeMeet(universe: Int, galaxy: Int, system: Int, name: String) {
        val now = System.currentTimeMillis()
        synchronized(gate) { myMeet = Meet(universe, galaxy, system, cleanName(name), "You", now, now) }
    }

    /** The room's meeting point: the newest one anyone set (null: none yet). */
    fun meeting(): Meet? = synchronized(gate) {
        var best = myMeet
        val now = System.currentTimeMillis()
        for (t in tracks.values) {
            if (now - t.seen > STALE) continue
            val m = t.meet ?: continue
            if (best == null || m.heard > best.heard) best = m
        }
        best
    }

    /** Which of eight places beside a meeting point this pilot takes (so ships arriving together don't overlap). */
    fun mySlot(): Int = synchronized(gate) { (myId.hashCode() and 0x7fffffff) % 8 }

    /** A system's name made safe to send (no commas or dots, which split the message). */
    private fun cleanName(n: String) = n.filter { it != ',' && it != '.' && it != '\n' }.take(40)

    /** Ask the others to trade, or stop asking. */
    fun setWant(on: Boolean) { wantTrade = on }

    /** Send one trade message. Comes back to the game as a [Deal] on the other phones. */
    fun postDeal(kind: Char, res: Int, qty: Int, price: Int, answer: Long = 0L): Long {
        val seq = if (answer != 0L) answer else System.currentTimeMillis()
        synchronized(gate) {
            outbox.add("D,$myId,$seq,$kind,$res,$qty,$price")
            if (outbox.size > 24) outbox.removeAt(0)
        }
        return seq
    }

    /** Trade messages that arrived since last time. */
    fun takeDeals(): List<Deal> = synchronized(gate) {
        val l = ArrayList(inbox)
        inbox.clear()
        l
    }

    /** The other pilots, smoothed so they move between messages. Not you. */
    fun pilots(): List<Pilot> {
        val now = System.currentTimeMillis()
        val out = ArrayList<Pilot>()
        synchronized(gate) {
            val dead = tracks.values.filter { now - it.seen > STALE }.map { it.id }
            for (id in dead) tracks.remove(id)
            val live = tracks.values.sortedWith(compareBy({ it.joined }, { it.id }))
            for ((i, t) in live.withIndex()) {
                val span = (t.bt - t.at).coerceAtLeast(1L)
                var u = (now - t.at).toDouble() / span.toDouble()
                if (u < 0.0) u = 0.0
                // Keep gliding a moment past the last message, so the mark does not stop between them.
                val glide = 1.0 + 200.0 / span.toDouble()
                if (u > glide) u = glide
                val k = min(u, 1.0)
                val cr = (t.ac + (t.bc - t.ac) * k).coerceIn(0.0, 1.0)
                val dt = span / 1000.0
                out.add(Pilot(t.id, t.name, t.universe, t.galaxy, t.system,
                    t.ax + (t.bx - t.ax) * u, t.ay + (t.by - t.ay) * u, t.az + (t.bz - t.az) * u,
                    (t.bx - t.ax) / dt, (t.by - t.ay) / dt, (t.bz - t.az) / dt,
                    t.pfx + (t.fx - t.pfx) * k, t.pfy + (t.fy - t.pfy) * k, t.pfz + (t.fz - t.pfz) * k,
                    t.pux + (t.ux - t.pux) * k, t.puy + (t.uy - t.puy) * k, t.puz + (t.uz - t.puz) * k,
                    t.ship, t.big, t.onFoot, t.course, cr, t.gcourse, i, t.want, t.credits, t.cargo.copyOf()))
            }
        }
        return out
    }

    /** Names of the other pilots, one a line, so the game can say when someone arrives or leaves. */
    fun pilotNames(): String = pilots().joinToString("\n") { it.name }

    private fun start(room: String, name: String, host: Boolean) {
        epoch++
        val mine = epoch
        stop = true
        linked = false
        try { socket?.close() } catch (_: Exception) {}
        val called = name.trim().filter { it.isLetterOrDigit() || it == ' ' }.take(14).ifBlank { "Pilot" }
        synchronized(gate) {
            stop = false
            myId = newCode() + newCode().take(2)
            myName = called
            joined = System.currentTimeMillis()
            hosting = host
            code = room
            tracks.clear()
            outbox.clear()
            inbox.clear()
            myMeet = null
            snapReady = false
            status = if (host) "Opening room $room…" else "Joining $room…"
            linked = false
        }
        if (epoch != mine) return
        val t = Thread({ run(mine) }, "wanderstar-room")
        t.isDaemon = true
        worker = t
        t.start()
    }

    private fun newCode(): String {
        val r = java.security.SecureRandom()
        return String(CharArray(4) { ABC[r.nextInt(ABC.length)] })
    }

    private fun run(mine: Int) {
        var tries = 0
        while (!stop && epoch == mine && tries < 5) {
            val (host, port) = BROKERS[tries % BROKERS.size]
            try {
                session(host, port, mine)
                if (stop || epoch != mine || overcrowded()) break
            } catch (_: Exception) {
                if (stop || epoch != mine) break
                tries++
                status = if (tries < 5) "Reconnecting…" else "Can't reach the other pilots. You're still flying alone"
                try { Thread.sleep(700) } catch (_: InterruptedException) {}
            }
        }
        if (epoch != mine) return
        linked = false
        if (!stop && status.startsWith("Room")) status = "Link lost. You're still flying alone"
    }

    private fun session(host: String, port: Int, mine: Int) {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val s = factory.createSocket() as SSLSocket
        socket = s
        s.connect(InetSocketAddress(host, port), 8000)
        s.soTimeout = 8000
        s.tcpNoDelay = true
        s.startHandshake()
        val inn = s.inputStream
        val out = s.outputStream
        val topic = "wanderstar/v1/$code"
        write(out, connectPacket(myId))
        val ack = readPacket(inn, 8000) ?: throw java.io.IOException("no answer")
        if (ack.size < 3 || ack[0] != 0x20.toByte() || ack[2] != 0.toByte()) throw java.io.IOException("refused")
        write(out, subscribePacket(topic))
        readPacket(inn, 8000)
        if (epoch != mine || code.isEmpty()) return
        linked = true
        status = "Room $code · 1 of $MAX"
        val opened = System.currentTimeMillis()
        var nextSend = opened + if (hosting) 0L else 600L
        var nextPing = opened + 10000
        while (!stop && epoch == mine) {
            val now = System.currentTimeMillis()
            if (overcrowded()) {
                status = "That room already has 3 pilots"
                linked = false
                break
            }
            if (now >= nextSend && snapReady()) {
                write(out, publishPacket(topic, payload()))
                nextSend = now + SEND_MS
                val n = synchronized(gate) { tracks.size }
                status = "Room $code · ${n + 1} of $MAX"
            }
            val extra = synchronized(gate) { if (outbox.isEmpty()) null else outbox.removeAt(0) }
            if (extra != null) write(out, publishPacket(topic, extra))
            if (!hosting && now - opened > 700 && synchronized(gate) { tracks.size } >= MAX) {
                status = "That room already has 3 pilots"
                linked = false
                break
            }
            if (now >= nextPing) {
                write(out, byteArrayOf(0xC0.toByte(), 0))
                nextPing = now + 10000
            }
            val pkt = readPacket(inn, 40) ?: continue
            if (pkt.isNotEmpty() && (pkt[0].toInt() and 0xF0) == 0x30) takePublish(pkt)
        }
        try { write(out, byteArrayOf(0xE0.toByte(), 0)) } catch (_: Exception) {}
        try { s.close() } catch (_: Exception) {}
        if (socket === s) socket = null
    }

    private fun snapReady(): Boolean = synchronized(gate) { snapReady }

    private fun overcrowded(): Boolean {
        synchronized(gate) {
            val ids = ArrayList<Pair<Long, String>>()
            ids.add(joined to myId)
            for (t in tracks.values) ids.add(t.joined to t.id)
            ids.sortWith(compareBy({ it.first }, { it.second }))
            return ids.take(MAX).none { it.second == myId }
        }
    }

    private fun payload(): String {
        val s: String
        synchronized(gate) {
            // (the meeting point goes last, as two fields older versions simply ignore)
            val m = myMeet
            val meet = if (m == null) "-" else "${m.universe}.${m.galaxy}.${m.system}.${m.stamp}"
            s = String.format(Locale.US,
                "%s,%s,%d,%d,%d,%.1f,%.1f,%.1f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%d,%d,%d,%d,%.4f,%d,%d,%d,%d,%s,%s,%s",
                myId, myName, uni, gal, sys, x, y, z, fx, fy, fz, ux, uy, uz, ship, if (big) 1 else 0, joined, course, cruise, gcourse, if (onFoot) 1 else 0,
                if (wantTrade) 1 else 0, credits, hold.joinToString("."), meet, m?.name ?: "")
        }
        return s
    }

    private fun takePublish(pkt: ByteArray) {
        // pkt[0] is the header. What follows is the topic, then the message (the length bytes were already taken off).
        if (pkt.size < 5) return
        val tlen = ((pkt[1].toInt() and 0xFF) shl 8) or (pkt[2].toInt() and 0xFF)
        val body = 3 + tlen
        if (tlen < 0 || body > pkt.size) return
        val text = pkt.copyOfRange(body, pkt.size).toString(Charsets.UTF_8)
        if (text.startsWith("D,")) { takeDeal(text); return }
        val f = text.split(',')
        if (f.size < 21) return
        val id = f[0]
        if (id == myId || id.length !in 4..8) return
        val now = System.currentTimeMillis()
        synchronized(gate) {
            val t = tracks.getOrPut(id) { Track(id) }
            val nx = f[5].toDoubleOrNull() ?: return
            val ny = f[6].toDoubleOrNull() ?: return
            val nz = f[7].toDoubleOrNull() ?: return
            val nsys = f[4].toIntOrNull() ?: return
            val ngal = f[3].toIntOrNull() ?: return
            val jump = t.seen != 0L && (nsys != t.system || ngal != t.galaxy)
            t.name = f[1].ifBlank { "Pilot" }
            t.universe = f[2].toIntOrNull() ?: 0
            t.galaxy = ngal
            t.system = nsys
            val nfx = f[8].toDoubleOrNull() ?: 0.0
            val nfy = f[9].toDoubleOrNull() ?: 0.0
            val nfz = f[10].toDoubleOrNull() ?: 1.0
            val nux = f[11].toDoubleOrNull() ?: 0.0
            val nuy = f[12].toDoubleOrNull() ?: 1.0
            val nuz = f[13].toDoubleOrNull() ?: 0.0
            val nc = f[18].toDoubleOrNull() ?: 0.0
            if (jump || t.seen == 0L) {
                t.ax = nx; t.ay = ny; t.az = nz; t.at = now
                t.pfx = nfx; t.pfy = nfy; t.pfz = nfz
                t.pux = nux; t.puy = nuy; t.puz = nuz
                t.ac = nc
            } else {
                t.ax = t.bx; t.ay = t.by; t.az = t.bz; t.at = t.bt
                t.pfx = t.fx; t.pfy = t.fy; t.pfz = t.fz
                t.pux = t.ux; t.puy = t.uy; t.puz = t.uz
                t.ac = t.bc
            }
            t.bx = nx; t.by = ny; t.bz = nz; t.bt = now
            t.fx = nfx; t.fy = nfy; t.fz = nfz
            t.ux = nux; t.uy = nuy; t.uz = nuz
            t.ship = f[14].toIntOrNull() ?: 0
            t.big = f[15] == "1"
            t.joined = f[16].toLongOrNull() ?: now
            t.course = f[17].toIntOrNull() ?: -1
            t.bc = nc
            t.cruise = nc
            t.gcourse = f[19].toIntOrNull() ?: -1
            t.onFoot = f[20] == "1"
            t.want = f.getOrNull(21) == "1"
            t.credits = f.getOrNull(22)?.toIntOrNull() ?: 0
            val bits = f.getOrNull(23)?.split('.') ?: emptyList()
            for (i in t.cargo.indices) t.cargo[i] = bits.getOrNull(i)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            // Their meeting point, if they've set one (heard now if it's new)
            val mf = f.getOrNull(24)?.split('.')
            if (mf != null && mf.size == 4) {
                val mu = mf[0].toIntOrNull(); val mg = mf[1].toIntOrNull(); val ms = mf[2].toIntOrNull(); val mst = mf[3].toLongOrNull()
                if (mu != null && mg != null && ms != null && mst != null && mu in 0 until Universe.UNIVERSES && mg in 0 until Universe.COUNT && ms >= 0) {
                    val old = t.meet
                    if (old == null || old.stamp != mst) t.meet = Meet(mu, mg, ms, cleanName(f.getOrNull(25) ?: ""), t.name, mst, now)
                }
            } else if (f.getOrNull(24) == "-") t.meet = null
            t.seen = now
        }
    }

    private fun takeDeal(text: String) {
        val f = text.split(',')
        if (f.size < 7) return
        val id = f[1]
        if (id == myId || id.length !in 4..8) return
        val seq = f[2].toLongOrNull() ?: return
        val kind = f[3].firstOrNull() ?: return
        if (kind !in "GSRBC") return
        val res = f[4].toIntOrNull() ?: return
        val qty = f[5].toIntOrNull() ?: return
        val price = f[6].toIntOrNull() ?: return
        if (res !in 0..15 || qty !in 1..99 || price !in 0..1_000_000) return
        synchronized(gate) {
            if (inbox.size < 32) inbox.add(Deal(id, seq, kind, res, qty, price))
        }
    }

    private fun connectPacket(id: String): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(byteArrayOf(0, 4))
        body.write("MQTT".toByteArray())
        body.write(byteArrayOf(4, 2, 0, 20))
        putStr(body, id)
        return wrap(0x10, body.toByteArray())
    }

    private fun subscribePacket(topic: String): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(byteArrayOf(0, 1))
        putStr(body, topic)
        body.write(0)
        return wrap(0x82, body.toByteArray())
    }

    private fun publishPacket(topic: String, payload: String): ByteArray {
        val body = ByteArrayOutputStream()
        putStr(body, topic)
        body.write(payload.toByteArray(Charsets.UTF_8))
        return wrap(0x30, body.toByteArray())
    }

    private fun putStr(o: ByteArrayOutputStream, s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        o.write((b.size shr 8) and 0xFF)
        o.write(b.size and 0xFF)
        o.write(b)
    }

    private fun wrap(head: Int, body: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(head)
        var n = body.size
        do {
            var enc = n % 128
            n /= 128
            if (n > 0) enc = enc or 0x80
            o.write(enc)
        } while (n > 0)
        o.write(body)
        return o.toByteArray()
    }

    private fun write(out: OutputStream, pkt: ByteArray) {
        out.write(pkt)
        out.flush()
    }

    /** One MQTT packet, or null if nothing arrived in [waitMs]. */
    private fun readPacket(input: InputStream, waitMs: Int): ByteArray? {
        val s = socket ?: return null
        s.soTimeout = waitMs
        val first = try { input.read() } catch (_: SocketTimeoutException) { return null }
        if (first < 0) throw java.io.IOException("closed")
        s.soTimeout = 5000
        var len = 0; var mul = 1
        while (true) {
            val b = input.read()
            if (b < 0) throw java.io.IOException("closed")
            len += (b and 127) * mul
            mul *= 128
            if (mul > 128 * 128 * 128) throw java.io.IOException("bad length")
            if ((b and 128) == 0) break
        }
        if (len > 8000) throw java.io.IOException("too big")
        val body = ByteArray(len)
        var o = 0
        while (o < len) {
            val n = input.read(body, o, len - o)
            if (n < 0) throw java.io.IOException("closed")
            o += n
        }
        val out = ByteArray(1 + body.size)
        out[0] = first.toByte()
        System.arraycopy(body, 0, out, 1, body.size)
        return out
    }
}
