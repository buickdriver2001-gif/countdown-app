package com.wanderstar.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * The ship's and the world's sounds, made as they play (no sound files): the engines' hum rising with thrust,
 * wind when moving through air, the jetpack's hiss, the pulse drive's whine, and the thump of landing and the
 * boom of a hyperspace jump.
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
    @Volatile private var thump = 0f
    @Volatile private var boom = 0f

    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    fun land() { thump = 1f }
    fun jump() { boom = 1f }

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
        var ph1 = 0.0; var ph2 = 0.0; var ph3 = 0.0; var phT = 0.0
        var brown = 0f; var windLp = 0f; var windLp2 = 0f; var jetHp = 0f; var jetLast = 0f
        // Smoothed levels
        var eng = 0f; var wnd = 0f; var jt = 0f; var pls = 0f; var vol = 0f; var hm = 0f
        var bm = 0f; var phB = 0.0; var phW = 0.0; var bmF = 300.0
        while (running) {
            val tEng = engine; val tWnd = wind; val tJet = jet; val tPls = pulse; val tVol = if (on) 1f else 0f; val tHum = hum
            val tBm = if (beam > 0) 1f else 0f; val tBmF = if (beam == 2) 210.0 else 330.0
            for (i in 0 until BLOCK) {
                eng += (tEng - eng) * 0.0008f; wnd += (tWnd - wnd) * 0.0008f
                jt += (tJet - jt) * 0.002f; pls += (tPls - pls) * 0.0006f; vol += (tVol - vol) * 0.001f; hm += (tHum - hm) * 0.0005f
                // Engines: a low hum with a rumble under it
                val f1 = 46.0 + 40.0 * eng
                ph1 += 2 * PI * f1 / RATE; ph2 += 2 * PI * f1 * 1.503 / RATE
                brown = (brown + noise() * 0.02f) * 0.996f
                var s = (sin(ph1).toFloat() * 0.5f + sin(ph2).toFloat() * 0.18f + brown * 2.2f) * (0.05f + 0.22f * eng) * hm
                // Wind: noise that gets brighter and louder with speed
                val n = noise()
                val cut = 0.02f + 0.25f * wnd
                windLp += (n - windLp) * cut; windLp2 += (windLp - windLp2) * cut
                s += windLp2 * 0.9f * wnd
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
                if (ph1 > 2 * PI) ph1 -= 2 * PI; if (ph2 > 2 * PI) ph2 -= 2 * PI; if (ph3 > 2 * PI) ph3 -= 2 * PI; if (phT > 2 * PI) phT -= 2 * PI
                // Soft limit, then volume
                val v = (s / (1f + kotlin.math.abs(s))) * vol
                out[i] = (v * 26000f).toInt().coerceIn(-32767, 32767).toShort()
            }
            try { if (t.write(out, 0, BLOCK) < 0) running = false } catch (_: Exception) { running = false }
        }
    }

    companion object {
        const val RATE = 22050
        const val BLOCK = 512
    }
}
