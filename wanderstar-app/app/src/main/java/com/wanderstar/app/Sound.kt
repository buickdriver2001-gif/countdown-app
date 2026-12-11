package com.wanderstar.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * The ship's and the world's sounds, made as they play (no sound files): the engines' deep thrum (a filtered,
 * slowly throbbing drone with a faint turbine whine over it) rising with thrust, wind when moving through air,
 * the jetpack's hiss, the pulse drive's whine, landing thumps and jump booms, and the fight: laser shots,
 * shield and hull hits, explosions and the pirate alarm. The music ([Music]) plays under it all.
 */
class Sound {
    @Volatile var engine = 0f
    /** 0 when the ship's engines are off altogether (out walking), 1 otherwise. */
    @Volatile var hum = 1f
    @Volatile var wind = 0f
    @Volatile var jet = 0f
    @Volatile var pulse = 0f
    /** The terrain tool's beam: 0 off, 1 digging, 2 building (a lower, softer note). */
    @Volatile var beam = 0
    @Volatile var on = true
    /** The music, mixed in under everything else. */
    val music = Music(RATE)
    @Volatile private var thump = 0f
    @Volatile private var boom = 0f

    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    fun land() { thump = 1f }
    fun jump() { boom = 1f }

    // One-off sounds, queued for the sound thread
    private val queue = java.util.concurrent.ConcurrentLinkedQueue<Int>()
    fun laser(enemy: Boolean) { queue.add(if (enemy) V_ELASER else V_LASER) }
    fun shieldHit() { queue.add(V_SHIELD) }
    fun hit() { queue.add(V_HIT) }
    fun explode() { queue.add(V_BOOM) }
    fun alarm() { queue.add(V_ALARM) }
    fun missile() { queue.add(V_MISSILE) }

    fun start() {
        if (running) return
        try {
            val buf = maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), BLOCK * 4)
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
    }

    fun stop() {
        running = false
        try { thread?.join(300) } catch (_: InterruptedException) {}
        try { track?.stop(); track?.release() } catch (_: Exception) {}
        track = null; thread = null
    }

    private fun play(t: AudioTrack) {
        val out = ShortArray(BLOCK)
        var seed = 12345
        fun noise(): Float { seed = seed * 1103515245 + 12345; return ((seed ushr 9) and 0xffff) / 32768f - 1f }
        var ph3 = 0.0; var phT = 0.0
        var brown = 0f; var windLp = 0f; var windLp2 = 0f; var jetHp = 0f; var jetLast = 0f
        // Smoothed levels
        var eng = 0f; var wnd = 0f; var jt = 0f; var pls = 0f; var vol = 0f; var hm = 0f
        var bm = 0f; var phB = 0.0; var phW = 0.0; var bmF = 300.0
        // The engine's voice: two detuned saws through a two-pole filter, a sub tone, a throb, a turbine whine
        var sawA = 0.0; var sawB = 0.0; var lp1 = 0f; var lp2 = 0f; var phSub = 0.0; var phThrob = 0.0; var phWhine = 0.0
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
            val tEng = engine; val tWnd = wind; val tJet = jet; val tPls = pulse; val tVol = if (on) 1f else 0f; val tHum = hum
            val tBm = if (beam > 0) 1f else 0f; val tBmF = if (beam == 2) 210.0 else 330.0
            for (i in 0 until BLOCK) {
                eng += (tEng - eng) * 0.0008f; wnd += (tWnd - wnd) * 0.0008f
                jt += (tJet - jt) * 0.002f; pls += (tPls - pls) * 0.0006f; vol += (tVol - vol) * 0.001f; hm += (tHum - hm) * 0.0005f
                // Engines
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
                var s = ((lp2 * 2.4f + sin(phSub).toFloat() * 0.42f) * throb + sin(phWhine).toFloat() * 0.018f * eng) * (0.07f + 0.2f * eng) * hm
                if (phSub > 2 * PI) phSub -= 2 * PI; if (phThrob > 2 * PI) phThrob -= 2 * PI; if (phWhine > 2 * PI) phWhine -= 2 * PI
                brown = (brown + noise() * 0.02f) * 0.996f
                // Wind: noise that gets brighter and louder with speed
                val n = noise()
                val cut = 0.02f + 0.25f * wnd
                windLp += (n - windLp) * cut; windLp2 += (windLp - windLp2) * cut
                s += windLp2 * 0.75f * wnd
                // Jetpack hiss
                jetHp = 0.9f * (jetHp + n - jetLast); jetLast = n
                s += jetHp * 0.12f * jt
                // Pulse drive: a whine that climbs as it spools up
                ph3 += 2 * PI * (180.0 + 520.0 * pls) / RATE
                s += sin(ph3).toFloat() * 0.07f * pls + windLp * 0.25f * pls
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
                s += music.next()
                // Soft limit, then volume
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
    }
}
