package com.wanderstar.app

import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File

/**
 * Free recorded music, streamed one song at a time (so it cannot fill the phone's memory at startup).
 * Each mood has several tracks. A different one is picked when the mood starts and when the song ends.
 *
 * The songs play straight out of the APK (nothing to copy first), so the music starts the moment the app opens.
 * It runs on a thread of its own: starting a song can take a moment, and that must never hold up the thread that
 * mixes the engines and the other sounds (a held-up mixer crackles).
 */
class Music {
    /** A song: one stored in the APK ([asset], opened with [openAsset]), or a copy on disk ([file]). */
    class Song(val asset: String?, val file: File?)

    /** 0 on a world, 1 out in space, 2 in a chase. */
    @Volatile var mood = 0
    /** Overall level (the settings: 1, quiet, or 0 for off). */
    @Volatile var level = 1f
    /** Three banks, in mood order. Null until the songs have been found. */
    @Volatile var songs: Array<Array<Song>>? = null
    /** Opens a song stored in the APK. */
    @Volatile var openAsset: ((String) -> AssetFileDescriptor)? = null

    private val lock = Any()
    @Volatile private var thread: Thread? = null
    @Volatile private var running = false

    // (all below: only touched holding [lock])
    private var player: MediaPlayer? = null
    private var playing = -1
    private var which = -1
    private var applied = -1f
    private var salt = 0x9E3779B9.toInt()
    private var hold = 0
    /** Songs that failed to start, one after another (then it waits a while before trying again). */
    private var failures = 0

    private fun pick(n: Int, avoid: Int): Int {
        if (n <= 1) return 0
        salt = salt * 1664525 + 1013904223
        var k = (salt ushr 8) and 0x7fffffff
        k %= n
        if (k == avoid) k = (k + 1) % n
        return k
    }

    /** Starts the music's own thread (while the app's in front). */
    fun start() {
        synchronized(lock) {
            if (running && thread != null) return
            running = true
            // (named as the newest before it starts, so its own check that it is the newest holds)
            val t = Thread({ loop() }, "music").apply { isDaemon = true }
            thread = t
            t.start()
        }
    }

    private fun loop() {
        // (only the newest thread carries on: one left over from before a pause stops here)
        while (running && thread === Thread.currentThread()) {
            try { synchronized(lock) { if (running && thread === Thread.currentThread()) service() } } catch (_: Throwable) {}
            try { Thread.sleep(TICK_MS) } catch (_: InterruptedException) {}
        }
    }

    private fun service() {
        val banks = songs ?: return
        if (banks.isEmpty()) return
        val vol = level.coerceIn(0f, 1f)
        // Switched off: nothing plays (and nothing is decoded)
        if (vol <= 0f) { if (player != null || playing >= 0) drop(); return }
        val want = mood.coerceIn(0, banks.size - 1)
        if (hold > 0) hold--
        val ended = try { player?.isPlaying != true } catch (_: Throwable) { true }
        if (want != playing || (ended && hold <= 0)) begin(want)
        if (vol != applied) {
            try { player?.setVolume(vol, vol) } catch (_: Throwable) {}
            applied = vol
        }
    }

    private fun drop() {
        try { player?.stop() } catch (_: Throwable) {}
        try { player?.release() } catch (_: Throwable) {}
        player = null
        playing = -1
        applied = -1f
    }

    private fun begin(bank: Int) {
        val list = songs?.getOrNull(bank) ?: return
        val same = playing == bank
        try { player?.stop() } catch (_: Throwable) {}
        try { player?.release() } catch (_: Throwable) {}
        player = null
        playing = bank
        if (list.isEmpty()) { hold = RETRY_TICKS; return }
        which = pick(list.size, if (same) which else -1)
        hold = 4
        val song = list[which]
        var mp: MediaPlayer? = null
        try {
            mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            val open = openAsset
            if (song.asset != null && open != null) {
                // (the player keeps its own handle on the file: ours is closed as soon as it has it)
                val fd = open(song.asset)
                try { mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) } finally { try { fd.close() } catch (_: Throwable) {} }
            } else if (song.file != null) mp.setDataSource(song.file.absolutePath)
            else throw IllegalStateException("no source")
            mp.prepare()
            val vol = level.coerceIn(0f, 1f)
            mp.setVolume(vol, vol)
            applied = vol
            mp.start()
            player = mp
            failures = 0
        } catch (_: Throwable) {
            try { mp?.release() } catch (_: Throwable) {}
            player = null
            // A song that won't play: try another shortly; if none will, leave it a good while (never a busy loop)
            failures++
            hold = if (failures >= 3) RETRY_TICKS else 8
        }
    }

    /** Stops the music and its thread (the app's left the front). */
    fun release() {
        running = false
        val t = thread
        thread = null
        try { t?.interrupt() } catch (_: Throwable) {}
        synchronized(lock) { drop() }
    }

    companion object {
        /** How often the music's looked after (milliseconds). */
        private const val TICK_MS = 120L
        /** After repeated failures, how long before trying again (ticks: about half a minute). */
        private const val RETRY_TICKS = 250
    }
}
