package com.wanderstar.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import kotlin.math.PI
import kotlin.math.sin

/**
 * The ship's and the world's sounds. The engines, wind, jetpack and pulse are recorded loops. Lasers and the other
 * one-off sounds are recorded too, and each gun keeps a steady pitch. The music is a set of free recordings
 * ([Music]), one mood at a time.
 */
class Sound {
    @Volatile var engine = 0f
    /** 0 when the ship's engines are off altogether (out walking, paused, or the game still loading), 1 otherwise.
     * (It starts at 0: nothing but the music plays until the game is up and says the engines are running.) */
    @Volatile var hum = 0f
    @Volatile var wind = 0f
    @Volatile var jet = 0f
    @Volatile var pulse = 0f
    /** 0..1 while super pulse is carrying the ship. */
    @Volatile var superDrive = 0f
    /** The terrain tool's beam: 0 off, 1 digging, 2 building (a lower, softer note). */
    @Volatile var beam = 0
    @Volatile var on = true
    /** The music: a stream of its own, on a thread of its own (see [Music]). */
    val music = Music()
    @Volatile private var thump = 0f
    @Volatile private var boom = 0f

    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    fun land() { if (!sample("land", 0.8f)) thump = 1f }
    fun jump() { if (!sample("jump", 0.85f)) boom = 1f }

    // Recorded one-off sounds (CC0: Kenney's Sci-Fi and Interface sounds, and OpenGameArt's 100 SFX v2; see
    // assets/sfx/CREDITS.txt), played by Android's SoundPool. The made-up ones above stand in for any that aren't loaded.
    private var pool: SoundPool? = null
    private val ids = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val loaded = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Int, Boolean>())
    /** Recordings that could not be read at all (only these fall back to a made-up stand-in). */
    private val failed = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Int, Boolean>())
    private var lastStep = 0
    /**
     * Recorded loops (assets/sfx/loops: raw 16-bit mono at [RATE], made seamless by tools/make_loops.py): the engines'
     * rumble and roar, the jetpack's thruster, the pulse drive's whirr. Mixed in here, so their pitch and volume follow
     * the throttle smoothly. Null until loaded (the made-up voices play instead).
     */
    @Volatile private var loops: Array<FloatArray>? = null

    /** Loads the recorded sounds from assets/sfx (copied out to the cache first, so it works however the APK stores them). */
    fun loadSamples(ctx: Context) {
        if (pool != null) return
        try {
            val p = SoundPool.Builder().setMaxStreams(14)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .build()
            p.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded.add(id) else failed.add(id) }
            val dir = java.io.File(ctx.cacheDir, "sfx").apply { mkdirs() }
            for (n in ctx.assets.list("sfx") ?: emptyArray()) {
                if (!n.endsWith(".ogg")) continue
                val f = java.io.File(dir, n)
                ctx.assets.open("sfx/$n").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                ids[n.removeSuffix(".ogg")] = p.load(f.path, 1)
            }
            pool = p
        } catch (_: Exception) { }
        try {
            val got = LOOPS.map { n ->
                val b = ctx.assets.open("sfx/loops/$n.pcm").use { it.readBytes() }
                val sb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                FloatArray(sb.remaining()) { sb.get(it) / 32768f }
            }
            if (got.all { it.size > RATE / 2 }) loops = got.toTypedArray()
        } catch (_: Exception) { }
        // The songs: found in the background (they are not decoded here: that once filled memory and the game never opened).
        val app = ctx.applicationContext
        music.openAsset = { n -> app.assets.openFd(n) }
        Thread({
            try { prepareMusic(app) } catch (_: Throwable) {}
        }, "music-find").apply { isDaemon = true }.start()
    }

    /**
     * Finds the free songs. They play straight out of the APK, where they're stored as they are, so the music can
     * start at once. A song that can't be opened that way (an APK that squeezed it) is copied to the cache and played
     * from there instead. The world songs come first, so the music at opening never waits for the rest.
     */
    private fun prepareMusic(ctx: Context) {
        val dir = java.io.File(ctx.cacheDir, "music")
        fun bank(names: Array<String>): Array<Music.Song> {
            val out = ArrayList<Music.Song>()
            for (n in names) {
                val f = java.io.File(dir, n.substringAfterLast('/'))
                val direct = try { ctx.assets.openFd(n).use { it.length > 1000 } } catch (_: Throwable) { false }
                if (direct) {
                    out.add(Music.Song(n, null))
                    // (an older version's copy of it isn't needed any more)
                    try { if (f.exists()) f.delete() } catch (_: Throwable) {}
                    continue
                }
                try {
                    dir.mkdirs()
                    // Copied to a spare name and renamed once whole, so a copy cut short is never played
                    val size = ctx.assets.open(n).use { i -> var t = 0L; val b = ByteArray(65536); while (true) { val k = i.read(b); if (k < 0) break; t += k }; t }
                    if (!f.exists() || f.length() != size) {
                        val tmp = java.io.File(dir, f.name + ".part")
                        ctx.assets.open(n).use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                        if (tmp.length() == size) { f.delete(); tmp.renameTo(f) } else tmp.delete()
                    }
                    if (f.exists() && f.length() == size && size > 1000) out.add(Music.Song(null, f))
                } catch (_: Throwable) {}
            }
            return out.toTypedArray()
        }
        val planet = bank(arrayOf("music/planet_calm.ogg", "music/planet_heaven.ogg", "music/planet_ambient.ogg"))
        // (the world songs can play while the others are found)
        if (planet.isNotEmpty()) music.songs = arrayOf(planet, emptyArray(), emptyArray())
        val space = bank(arrayOf("music/space_temple.ogg", "music/space_array.ogg"))
        val chase = bank(arrayOf("music/chase_battle.ogg", "music/chase_fight.ogg", "music/chase_shooter.mp3"))
        if (planet.isNotEmpty() || space.isNotEmpty() || chase.isNotEmpty()) music.songs = arrayOf(planet, space, chase)
    }

    /** Plays a recorded sound at [vol] (0..1) and [rate] (pitch, 0.5..2); false if it isn't loaded. */
    fun sample(name: String, vol: Float = 1f, rate: Float = 1f): Boolean {
        val p = pool ?: return false
        val id = ids[name] ?: return false
        if (id in failed) return false
        // Still being read in (the first second or two after opening): stay quiet. The made-up stand-ins are bursts of
        // noise, and sounded like static at start-up.
        if (id !in loaded) return true
        if (on) try { p.play(id, vol, vol, 1, 0, rate.coerceIn(0.5f, 2f)) } catch (_: Exception) {}
        return true
    }

    /** A footstep (alternating two, a little varied). */
    fun step() { lastStep = 1 - lastStep; sample(if (lastStep == 0) "step" else "step2", 0.3f, 0.9f + (System.nanoTime() % 200) / 1000f) }

    // One-off sounds, queued for the sound thread
    private val queue = java.util.concurrent.ConcurrentLinkedQueue<Int>()
    fun laser(enemy: Boolean) {
        // Recorded shots only, at a steady pitch. No made-up zap if the file is not ready yet.
        sample(if (enemy) "laser_enemy" else "laser", if (enemy) 0.62f else 0.78f, 1f)
    }
    fun shieldHit() { if (!sample("shield", 0.55f)) queue.add(V_SHIELD) }
    fun hit() { if (!sample("hit", 0.7f)) queue.add(V_HIT) }
    fun explode() { if (!sample("explode", 0.9f)) queue.add(V_BOOM) }
    fun alarm() { queue.add(V_ALARM) }
    fun missile() { if (!sample("missile", 1f)) queue.add(V_MISSILE) }

    fun start() {
        if (running) return
        try {
            // Room for several blocks (about a fifth of a second), so a moment's hold-up (the game loading, a
            // pause for memory) doesn't run it dry: a mixer run dry crackles
            val buf = maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2, BLOCK * 2 * 8)
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(buf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track = t
            t.play()
            running = true
            thread = Thread({ play(t) }, "sound").apply { isDaemon = true; start() }
        } catch (_: Exception) {
            running = false
        }
        // (the music has its own stream and thread: it plays even if the mixer could not start)
        music.start()
    }

    fun stop() {
        running = false
        try { thread?.join(300) } catch (_: InterruptedException) {}
        try { track?.stop(); track?.release() } catch (_: Exception) {}
        track = null; thread = null
        music.release()
    }

    private fun play(t: AudioTrack) {
        // Ahead of the game's other work, as sound should be: held up, it runs dry and crackles
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO) } catch (_: Throwable) {}
        val out = ShortArray(BLOCK)
        var seed = 12345
        fun noise(): Float { seed = seed * 1103515245 + 12345; return ((seed ushr 9) and 0xffff) / 32768f - 1f }
        var ph3 = 0.0; var phT = 0.0
        var brown = 0f; var windLp = 0f; var windLp2 = 0f; var jetHp = 0f; var jetLast = 0f
        // Smoothed levels
            var eng = 0f; var wnd = 0f; var jt = 0f; var pls = 0f; var sup = 0f; var vol = 0f; var hm = 0f
        var bm = 0f; var phB = 0.0; var phW = 0.0; var bmF = 300.0
        // The engine's voice: two detuned saws through a two-pole filter, a sub tone, a throb, a turbine whine
        var sawA = 0.0; var sawB = 0.0; var lp1 = 0f; var lp2 = 0f; var phSub = 0.0; var phThrob = 0.0; var phWhine = 0.0
        // The recorded loops: where each is playing from (samples, fractional)
        val lpos = DoubleArray(LOOPS.size)
        fun loopAt(k: Int, buf: FloatArray, rate: Double): Float {
            var p = lpos[k]
            val i = p.toInt(); val f = (p - i).toFloat()
            val a = buf[i]; val b = buf[if (i + 1 >= buf.size) 0 else i + 1]
            p += rate; if (p >= buf.size) p -= buf.size
            lpos[k] = p
            return a + (b - a) * f
        }
        // One-off voices: kind, age (samples), phase
        val vKind = IntArray(VOICES) { -1 }; val vAge = IntArray(VOICES); val vPh = DoubleArray(VOICES); val vLp = FloatArray(VOICES)
        while (running) {
            while (true) {
                val k = queue.poll() ?: break
                // Into a free voice, or the oldest one
                var slot = vKind.indexOf(-1)
                if (slot < 0) { slot = 0; for (j in 1 until VOICES) if (vAge[j] > vAge[slot]) slot = j }
                vKind[slot] = k; vAge[slot] = 0; vPh[slot] = 0.0; vLp[slot] = 0f
            }
            val tEng = engine; val tWnd = wind; val tJet = jet; val tPls = pulse; val tSup = superDrive; val tVol = if (on) 1f else 0f; val tHum = hum
            val rec = loops
            val tBm = if (beam > 0) 1f else 0f; val tBmF = if (beam == 2) 210.0 else 330.0
            for (i in 0 until BLOCK) {
                eng += (tEng - eng) * 0.0008f; wnd += (tWnd - wnd) * 0.0008f
                jt += (tJet - jt) * 0.002f; pls += (tPls - pls) * 0.0006f; sup += (tSup - sup) * 0.001f; vol += (tVol - vol) * 0.001f; hm += (tHum - hm) * 0.0005f
                // Engines: the recorded rumble (deepening to a roar with thrust), or the made-up thrum
                var s: Float
                if (rec != null) {
                    s = 0f
                    if (hm > 0.002f) {
                        s += loopAt(0, rec[0], 0.85 + 0.35 * eng) * (0.12f + 0.5f * eng) * hm
                        if (eng > 0.02f) s += loopAt(1, rec[1], 0.8 + 0.45 * eng) * 0.42f * eng * eng * hm
                    }
                } else {
                    val f1 = 41.0 + 34.0 * eng
                    sawA += f1 / RATE; if (sawA >= 1) sawA -= 1
                    sawB += f1 * 1.0062 / RATE; if (sawB >= 1) sawB -= 1
                    val raw = ((sawA * 2 - 1) + (sawB * 2 - 1)).toFloat() * 0.5f
                    val cutE = 0.012f + 0.05f * eng
                    lp1 += (raw - lp1) * cutE; lp2 += (lp1 - lp2) * cutE
                    phSub += 2 * PI * f1 * 0.5 / RATE
                    phThrob += 2 * PI * (2.2 + 5.5 * eng) / RATE
                    phWhine += 2 * PI * (520.0 + 780.0 * eng) / RATE
                    val throb = 0.78f + 0.22f * sin(phThrob).toFloat()
                    s = ((lp2 * 2.4f + sin(phSub).toFloat() * 0.42f) * throb + sin(phWhine).toFloat() * 0.018f * eng) * (0.07f + 0.2f * eng) * hm
                    if (phSub > 2 * PI) phSub -= 2 * PI; if (phThrob > 2 * PI) phThrob -= 2 * PI; if (phWhine > 2 * PI) phWhine -= 2 * PI
                }
                brown = (brown + noise() * 0.02f) * 0.996f
                // Wind: noise that gets brighter and louder with speed
                val n = noise()
                val cut = 0.02f + 0.25f * wnd
                windLp += (n - windLp) * cut; windLp2 += (windLp - windLp2) * cut
                s += windLp2 * 0.75f * wnd
                // Jetpack: the recorded thruster, or a hiss
                jetHp = 0.9f * (jetHp + n - jetLast); jetLast = n
                if (rec != null) { if (jt > 0.002f) s += loopAt(2, rec[2], 0.95 + 0.1 * jt) * 0.6f * jt }
                else s += jetHp * 0.12f * jt
                // Pulse drive and super pulse: recorded loops only
                if (rec != null) {
                    if (pls > 0.002f) s += loopAt(3, rec[3], 0.75 + 0.55 * pls) * 0.55f * pls
                    if (sup > 0.002f && rec.size > 4) s += loopAt(4, rec[4], 0.95 + 0.4 * sup) * 0.62f * sup
                }
                // The terrain tool: a buzzing tone that wavers, with a crackle
                bm += (tBm - bm) * 0.004f; bmF += (tBmF - bmF) * 0.002
                if (bm > 0.0005f) {
                    phW += 2 * PI * 7.0 / RATE
                    phB += 2 * PI * bmF * (1.0 + 0.03 * sin(phW)) / RATE
                    val saw = (phB / PI - 1.0).toFloat()
                    s += (saw * 0.05f + sin(phB * 2).toFloat() * 0.04f + jetHp * 0.05f) * bm
                    if (phB > 2 * PI) phB -= 2 * PI; if (phW > 2 * PI) phW -= 2 * PI
                }
                // A landing thump, a jump's boom
                if (thump > 0.0005f) { phT += 2 * PI * 52.0 / RATE; s += sin(phT).toFloat() * thump * 0.7f; thump *= 0.99975f }
                if (boom > 0.0005f) { s += (brown * 6f + n * 0.3f) * boom; boom *= 0.99985f }
                if (ph3 > 2 * PI) ph3 -= 2 * PI; if (phT > 2 * PI) phT -= 2 * PI
                // The fight's one-off sounds
                for (v in 0 until VOICES) {
                    val kind = vKind[v]
                    if (kind < 0) continue
                    val age = vAge[v]++
                    val t = age.toFloat() / RATE
                    when (kind) {
                        V_LASER, V_ELASER -> {
                            // A falling zap: a square-ish tone sweeping down fast
                            val enemy = kind == V_ELASER
                            val f = (if (enemy) 900.0 else 1700.0) * Math.exp(-t * 22.0) + (if (enemy) 160.0 else 260.0)
                            vPh[v] += 2 * PI * f / RATE
                            val sq = (sin(vPh[v]) + 0.3 * sin(vPh[v] * 3.0)).toFloat()
                            s += sq * (if (enemy) 0.07f else 0.09f) * exp(-t * 18f)
                            if (t > 0.18f) vKind[v] = -1
                        }
                        V_SHIELD -> {
                            // A rising shimmer with crackle
                            vPh[v] += 2 * PI * (380.0 + 2600.0 * t) / RATE
                            s += (sin(vPh[v]).toFloat() * 0.08f + n * 0.05f) * exp(-t * 9f)
                            if (t > 0.35f) vKind[v] = -1
                        }
                        V_HIT -> {
                            vLp[v] += (n - vLp[v]) * 0.25f
                            s += vLp[v] * 0.5f * exp(-t * 14f) + sin(2 * PI * 90.0 * t).toFloat() * 0.25f * exp(-t * 20f)
                            if (t > 0.3f) vKind[v] = -1
                        }
                        V_BOOM -> {
                            // A deep roar: low-passed noise and a falling thud
                            vLp[v] += (n - vLp[v]) * (0.08f * exp(-t * 1.5f) + 0.01f)
                            vPh[v] += 2 * PI * (70.0 * Math.exp(-t * 2.0) + 30.0) / RATE
                            s += (vLp[v] * 1.6f + sin(vPh[v]).toFloat() * 0.35f) * exp(-t * 1.6f)
                            if (t > 2.5f) vKind[v] = -1
                        }
                        V_MISSILE -> {
                            // A rushing whoosh that rises, over a low roar
                            vLp[v] += (n - vLp[v]) * (0.05f + 0.25f * kotlin.math.min(1f, t * 2f))
                            vPh[v] += 2 * PI * (60.0 + 40.0 * t) / RATE
                            s += (vLp[v] * 0.6f + sin(vPh[v]).toFloat() * 0.15f) * exp(-t * 1.8f) * kotlin.math.min(1f, t * 20f)
                            if (t > 1.6f) vKind[v] = -1
                        }
                        V_ALARM -> {
                            // Three two-tone beeps
                            val step = (t / 0.16f).toInt()
                            val f = if (step % 2 == 0) 880.0 else 660.0
                            vPh[v] += 2 * PI * f / RATE
                            val gate = if ((t % 0.16f) < 0.13f) 1f else 0f
                            s += sin(vPh[v]).toFloat() * 0.07f * gate
                            if (t > 0.96f) vKind[v] = -1
                        }
                    }
                }
                // Sound effects follow the sound switch. Music has its own switch and its own stream (see [Music]).
                val v = (s / (1f + kotlin.math.abs(s))) * vol
                out[i] = (v * 26000f).toInt().coerceIn(-32767, 32767).toShort()
            }
            try { if (t.write(out, 0, BLOCK) < 0) running = false } catch (_: Exception) { running = false }
        }
    }

    private fun exp(x: Float) = kotlin.math.exp(x)

    companion object {
        private const val VOICES = 10
        private const val V_LASER = 0
        private const val V_ELASER = 1
        private const val V_SHIELD = 2
        private const val V_HIT = 3
        private const val V_BOOM = 4
        private const val V_ALARM = 5
        private const val V_MISSILE = 6
        const val RATE = 22050
        const val BLOCK = 512
        /** The recorded loops, in the order they're mixed: engine rumble, engine roar, jetpack, pulse drive, super pulse. */
        private val LOOPS = arrayOf("engine_low", "engine_high", "jet", "pulse", "super")
    }
}
