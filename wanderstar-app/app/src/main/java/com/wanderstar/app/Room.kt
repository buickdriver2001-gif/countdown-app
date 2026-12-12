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
    )

    @Volatile var linked = false
        private set
    @Volatile var code = ""
        private set
    @Volatile var status = "Fly together with up to 3 pilots"
        private set

    private val gate = Any()
    @Volatile private var epoch = 0
    private var worker: Thread? = null
    private var stop = false
    @Volatile private var socket: SSLSocket? = null
    private var myId = ""
    private var myName = "Pilot"
    private var joined = 0L
    private var hosting = false

    private var snapReady = false
    private var uni = 0; private var gal = 0; private var sys = 0
    private var x = 0.0; private var y = 0.0; private var z = 0.0
    private var fx = 0.0; private var fy = 0.0; private var fz = 1.0
    private var ux = 0.0; private var uy = 1.0; private var uz = 0.0
    private var ship = 0; private var big = false; private var onFoot = false
    private var course = -1; private var cruise = 0.0; private var gcourse = -1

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
        var ac = 0.0; var bc = 0.0
    }

    private val tracks = HashMap<String, Track>()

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
        try { socket?.close() } catch (_: Exception) {}
        synchronized(gate) { tracks.clear(); snapReady = false }
        status = "Left the room. You're flying alone"
    }

    /** Where this phone is, copied from the game thread. Sent on to the others a few times a second. */
    fun share(universe: Int, galaxy: Int, system: Int, px: Double, py: Double, pz: Double,
              ffx: Double, ffy: Double, ffz: Double, uux: Double, uuy: Double, uuz: Double,
              design: Int, aboard: Boolean, foot: Boolean, courseTo: Int, cruiseAmt: Double, galaxyTo: Int) {
        if (!linked && code.isEmpty()) return
        synchronized(gate) {
            uni = universe; gal = galaxy; sys = system
            x = px; y = py; z = pz
            fx = ffx; fy = ffy; fz = ffz
            ux = uux; uy = uuy; uz = uuz
            ship = design; big = aboard; onFoot = foot
            course = courseTo; cruise = cruiseAmt; gcourse = galaxyTo
            snapReady = true
        }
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
                    t.ship, t.big, t.onFoot, t.course, cr, t.gcourse, i))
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
            s = String.format(Locale.US,
                "%s,%s,%d,%d,%d,%.1f,%.1f,%.1f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%d,%d,%d,%d,%.4f,%d,%d",
                myId, myName, uni, gal, sys, x, y, z, fx, fy, fz, ux, uy, uz, ship, if (big) 1 else 0, joined, course, cruise, gcourse, if (onFoot) 1 else 0)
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
            t.seen = now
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
