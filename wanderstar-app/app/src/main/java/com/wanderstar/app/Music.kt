package com.wanderstar.app

import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File

/**
 * Free recorded music, streamed one song at a time (so it cannot fill the phone's memory at startup).
 * Each mood has several tracks. A different one is picked when the mood starts and when the song ends.
 */
class Music(private val rate: Int) {
    /** 0 on a world, 1 out in space, 2 in a chase. */
    @Volatile var mood = 0
    /** Overall level (the settings: 1, 0.5 or 0). */
    @Volatile var level = 1f
    /** Three banks, in mood order. Empty until the files are copied out of the apk. */
    @Volatile var files: Array<Array<File>>? = null

    private var player: MediaPlayer? = null
    private var playing = -1
    private var which = -1
    private var applied = -1f
    private var salt = 0x9E3779B9.toInt()
    private var ticks = 0
    private var hold = 0

    private fun pick(n: Int, avoid: Int): Int {
        if (n <= 1) return 0
        salt = salt * 1664525 + 1013904223
        var k = (salt ushr 8) and 0x7fffffff
        k %= n
        if (k == avoid) k = (k + 1) % n
        return k
    }

    /** Called once a sample from the sound thread. Plays nothing into that mix; the song is its own stream. */
    fun next(): Float {
        if (++ticks < rate / 8) return 0f
        ticks = 0
        try { service() } catch (_: Throwable) {}
        return 0f
    }

    private fun service() {
        val banks = files ?: return
        if (banks.isEmpty()) return
        val want = mood.coerceIn(0, banks.size - 1)
        val vol = level.coerceIn(0f, 1f)
        if (hold > 0) hold--
        val ended = player?.isPlaying != true
        if (want != playing || (ended && hold <= 0)) start(want)
        if (vol != applied) {
            player?.setVolume(vol, vol)
            applied = vol
        }
    }

    private fun start(bank: Int) {
        val list = files?.getOrNull(bank) ?: return
        if (list.isEmpty()) return
        try { player?.stop() } catch (_: Throwable) {}
        try { player?.release() } catch (_: Throwable) {}
        player = null
        which = pick(list.size, if (playing == bank) which else -1)
        playing = bank
        hold = 4
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            mp.setDataSource(list[which].absolutePath)
            mp.prepare()
            val vol = level.coerceIn(0f, 1f)
            mp.setVolume(vol, vol)
            applied = vol
            mp.start()
            player = mp
        } catch (_: Throwable) {
            player = null
        }
    }

    fun release() {
        try { player?.stop() } catch (_: Throwable) {}
        try { player?.release() } catch (_: Throwable) {}
        player = null
        playing = -1
    }
}
