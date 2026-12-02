package com.starwake.app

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
 * Plays Starwake's sound effects and its music loop. The sounds are made by [Synth] the first time (on a
 * background thread, so the game never waits for them) and kept in the app's cache after that.
 */
class Sound(context: Context) {
    private val app = context.applicationContext
    private val lock = Any()

    @Volatile var effectsOn = true
    @Volatile private var pool: SoundPool? = null
    private val ids = IntArray(COUNT)
    private val loaded: MutableSet<Int> = Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())
    private val last = LongArray(COUNT)
    private var track: AudioTrack? = null
    private var wantMusic = false
    private var released = false

    val musicPlaying: Boolean
        get() = synchronized(lock) { track?.playState == AudioTrack.PLAYSTATE_PLAYING }

    fun load() {
        val t = Thread({
            try {
                prepare()
            } catch (e: Throwable) {
                Log.w("Starwake", "Sound didn't load", e)
            }
        }, "starwake-sound")
        t.priority = Thread.NORM_PRIORITY - 1
        t.start()
    }

    /** Sound effect [id] (World.S_*), at [volume] 0..1, played at [rate] (1 = as made). */
    fun play(id: Int, volume: Float, rate: Float) {
        if (!effectsOn || id < 0 || id >= COUNT) return
        val p = pool ?: return
        val sid = ids[id]
        if (sid == 0 || !loaded.contains(sid)) return
        val now = SystemClock.uptimeMillis()
        if (now - last[id] < GAP[id]) return
        last[id] = now
        val v = (volume * 0.9f).coerceIn(0f, 1f)
        try {
            p.play(sid, v, v, PRIORITY[id], 0, rate.coerceIn(0.5f, 2f))
        } catch (_: Exception) {
        }
    }

    /** Starts or pauses the music (it picks up where it left off). */
    fun music(on: Boolean) {
        synchronized(lock) {
            wantMusic = on
            val t = track ?: return
            try {
                if (on) {
                    if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play()
                } else if (t.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    t.pause()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        synchronized(lock) {
            released = true
            try { pool?.release() } catch (_: Exception) {}
            pool = null
            try { track?.release() } catch (_: Exception) {}
            track = null
        }
    }

    // ------------------------------------------------------------------ setting up

    private fun prepare() {
        val dir = File(app.cacheDir, "sound1")
        if (!dir.isDirectory && !dir.mkdirs()) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val p = SoundPool.Builder().setMaxStreams(10).setAudioAttributes(attrs).build()
        p.setOnLoadCompleteListener { _, sampleId, status -> if (status == 0) loaded.add(sampleId) }
        synchronized(lock) {
            if (released) {
                p.release()
                return
            }
            pool = p
        }
        for (id in 0 until COUNT) {
            val f = File(dir, "fx$id.wav")
            if (!f.isFile || f.length() <= 44L) writeWav(f, Synth.sfx(id))
            synchronized(lock) {
                if (released) return
                ids[id] = p.load(f.path, 1)
            }
        }
        val mf = File(dir, "music.pcm")
        var music: ShortArray? = if (mf.isFile && mf.length() == Synth.MUSIC_SAMPLES * 2L) readPcm(mf) else null
        if (music == null) {
            music = Synth.music()
            writeFile(mf, toBytes(music, 0))
        }
        startTrack(music)
    }

    private fun startTrack(pcm: ShortArray) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(Synth.RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val t = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        try {
            if (t.write(pcm, 0, pcm.size) != pcm.size) {
                t.release()
                return
            }
            t.setLoopPoints(0, pcm.size, -1)
            t.setVolume(MUSIC_VOLUME)
        } catch (e: Exception) {
            t.release()
            return
        }
        synchronized(lock) {
            if (released) {
                t.release()
                return
            }
            track = t
            if (wantMusic) {
                try { t.play() } catch (_: Exception) {}
            }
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

    /** The samples as little-endian bytes, after [skip] empty bytes at the start. */
    private fun toBytes(s: ShortArray, skip: Int): ByteArray {
        val out = ByteArray(skip + s.size * 2)
        ByteBuffer.wrap(out, skip, s.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(s)
        return out
    }

    /** Written to a spare file first, then swapped in, so a half-written file is never used. */
    private fun writeFile(f: File, bytes: ByteArray) {
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) {
            f.delete()
            if (!tmp.renameTo(f)) tmp.delete()
        }
    }

    private fun readPcm(f: File): ShortArray? = try {
        val bytes = f.readBytes()
        val out = ShortArray(bytes.size / 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        out
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val COUNT = 11
        const val MUSIC_VOLUME = 0.55f
        // The shortest time between two plays of the same sound (ms), so rapid fire never piles up into noise
        val GAP = longArrayOf(55, 45, 30, 45, 120, 80, 200, 300, 500, 30, 200)
        val PRIORITY = intArrayOf(1, 1, 2, 3, 5, 4, 5, 5, 5, 1, 4)
    }
}
