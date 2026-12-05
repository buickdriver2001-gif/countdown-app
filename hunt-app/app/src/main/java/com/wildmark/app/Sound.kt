package com.wildmark.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Plays the hunt's sounds and its two pieces of music (the calm valley, and the hunt once Kaelos has seen you).
 * The sounds are made by [Synth] the first time (on a background thread, so the game never waits) and kept in the
 * app's cache after that.
 */
class Sound(context: Context) {
    private val app = context.applicationContext
    private val lock = Any()

    @Volatile var effectsOn = true
    @Volatile private var pool: SoundPool? = null
    private val ids = IntArray(COUNT)
    private val loaded: MutableSet<Int> = Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())
    private val last = LongArray(COUNT)
    private val tracks = arrayOfNulls<AudioTrack>(2)
    private var wantMusic = -1
    private var released = false

    fun load() {
        val t = Thread({
            try { prepare() } catch (e: Throwable) { Log.w("Wildmark", "Sound didn't load", e) }
        }, "wildmark-sound")
        t.priority = Thread.NORM_PRIORITY - 1
        t.start()
    }

    /** The sound for hunt event [id] (Hunt.E_*), at [volume] 0..1. */
    fun play(id: Int, volume: Float) {
        if (!effectsOn || id < 0 || id >= COUNT) return
        val p = pool ?: return
        val sid = ids[id]
        if (sid == 0 || !loaded.contains(sid)) return
        val now = SystemClock.uptimeMillis()
        if (now - last[id] < GAP[id]) return
        last[id] = now
        val v = (volume * VOLUME[id]).coerceIn(0f, 1f)
        val rate = if (id == Hunt.E_SWING || id == Hunt.E_HIT || id == Hunt.E_STEP || id == Hunt.E_STOMP) 0.94f + Math.random().toFloat() * 0.12f else 1f
        try { p.play(sid, v, v, PRIORITY[id], 0, rate) } catch (_: Exception) {}
    }

    /** Plays piece [which] (0 calm, 1 the hunt; -1 none), pausing the other. */
    fun music(which: Int) {
        synchronized(lock) {
            wantMusic = which
            for (i in tracks.indices) {
                val t = tracks[i] ?: continue
                try {
                    if (i == which) { if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play() }
                    else if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.pause()
                } catch (_: Exception) {}
            }
        }
    }

    fun release() {
        synchronized(lock) {
            released = true
            try { pool?.release() } catch (_: Exception) {}
            pool = null
            for (i in tracks.indices) { try { tracks[i]?.release() } catch (_: Exception) {}; tracks[i] = null }
        }
    }

    private fun prepare() {
        try { for (old in 1..4) File(app.cacheDir, "sound$old").deleteRecursively() } catch (_: Exception) {}
        val dir = File(app.cacheDir, "sound5")
        if (!dir.isDirectory && !dir.mkdirs()) return
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val p = SoundPool.Builder().setMaxStreams(12).setAudioAttributes(attrs).build()
        p.setOnLoadCompleteListener { _, sampleId, status -> if (status == 0) loaded.add(sampleId) }
        synchronized(lock) { if (released) { p.release(); return }; pool = p }
        for (id in 0 until COUNT) {
            val f = File(dir, "fx$id.wav")
            if (!f.isFile || f.length() <= 44L) writeWav(f, Synth.sfx(id))
            synchronized(lock) { if (released) return; ids[id] = p.load(f.path, 1) }
        }
        for (i in 0..1) {
            val mf = File(dir, "music$i.pcm")
            val samples = if (i == 0) Synth.CALM_SAMPLES else Synth.HUNT_SAMPLES
            var music: ShortArray? = if (mf.isFile && mf.length() == samples * 2L) readPcm(mf) else null
            if (music == null) {
                music = if (i == 0) Synth.calm() else Synth.hunt()
                writeFile(mf, toBytes(music, 0))
            }
            startTrack(i, music)
        }
    }

    private fun startTrack(index: Int, pcm: ShortArray) {
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val format = AudioFormat.Builder().setSampleRate(Synth.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val t = AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(format).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
        try {
            if (t.write(pcm, 0, pcm.size) != pcm.size) { t.release(); return }
            t.setLoopPoints(0, pcm.size, -1)
            t.setVolume(MUSIC_VOLUME)
        } catch (e: Exception) { t.release(); return }
        synchronized(lock) {
            if (released) { t.release(); return }
            tracks[index] = t
            if (wantMusic == index) { try { t.play() } catch (_: Exception) {} }
        }
    }

    private fun writeWav(f: File, s: ShortArray) {
        val data = s.size * 2
        val b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray(Charsets.US_ASCII)); b.putInt(36 + data); b.put("WAVE".toByteArray(Charsets.US_ASCII))
        b.put("fmt ".toByteArray(Charsets.US_ASCII)); b.putInt(16)
        b.putShort(1); b.putShort(1); b.putInt(Synth.RATE); b.putInt(Synth.RATE * 2); b.putShort(2); b.putShort(16)
        b.put("data".toByteArray(Charsets.US_ASCII)); b.putInt(data)
        writeFile(f, toBytes(s, 44).also { System.arraycopy(b.array(), 0, it, 0, 44) })
    }

    private fun toBytes(s: ShortArray, skip: Int): ByteArray {
        val out = ByteArray(skip + s.size * 2)
        ByteBuffer.wrap(out, skip, s.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(s)
        return out
    }

    private fun writeFile(f: File, bytes: ByteArray) {
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) tmp.delete() }
    }

    private fun readPcm(f: File): ShortArray? = try {
        val bytes = f.readBytes()
        val out = ShortArray(bytes.size / 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        out
    } catch (_: Exception) { null }

    private companion object {
        const val COUNT = Hunt.EVENTS
        const val MUSIC_VOLUME = 0.45f
        // swing hit weak counter roll stomp shriek bite wing spit thunderclap hurt knock drink break tailcut topple carve complete failed
        // faint level sheathe draw crash discharge growl sputter step spin charge far-thunder land perfect-dodge
        // burst flame ice guard bash charge-level demon anvil forged
        val GAP = longArrayOf(50, 40, 40, 200, 150, 120, 800, 200, 150, 120, 150, 200, 300, 500, 300, 500, 400, 300, 2000, 2000,
            1000, 300, 200, 200, 600, 900, 400, 400, 110, 300, 400, 1500, 400, 300,
            150, 400, 200, 120, 150, 200, 500, 400, 1000)
        val PRIORITY = intArrayOf(2, 4, 4, 6, 2, 3, 6, 4, 3, 4, 5, 5, 5, 3, 6, 6, 5, 4, 7, 7, 6, 4, 2, 2, 5, 6, 5, 4, 1, 4, 5, 3, 5, 6,
            5, 5, 4, 5, 5, 4, 5, 1, 6)
        val VOLUME = floatArrayOf(0.6f, 0.9f, 1f, 1f, 0.5f, 0.85f, 1f, 0.8f, 0.7f, 0.85f, 1f, 0.8f, 0.85f, 0.7f, 1f, 1f, 1f, 0.8f, 1f, 1f,
            0.9f, 0.7f, 0.6f, 0.7f, 1f, 1f, 0.9f, 0.8f, 0.35f, 0.8f, 0.85f, 0.6f, 1f, 0.9f,
            0.9f, 0.85f, 0.8f, 0.9f, 0.85f, 0.7f, 0.8f, 0.4f, 0.9f)
        init { check(GAP.size == COUNT && PRIORITY.size == COUNT && VOLUME.size == COUNT) }
    }
}
