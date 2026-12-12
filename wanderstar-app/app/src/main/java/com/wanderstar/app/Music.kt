package com.wanderstar.app

/**
 * Recorded music, free and public domain (assets/music, see CREDITS.txt). Each mood has several tracks.
 * One is chosen at random when that mood starts, and a different one when the track ends, so a chase,
 * a planet and open space do not keep playing the same song. Gun sounds are not part of this.
 */
class Music(private val rate: Int) {
    /** 0 on a world, 1 out in space, 2 in a chase. */
    @Volatile var mood = 0
    /** Overall level (the settings: 1, 0.5 or 0). */
    @Volatile var level = 1f
    /** Three banks, in mood order. Empty until the recordings are decoded. */
    @Volatile var banks: Array<Array<FloatArray>>? = null

    private var playing = -1
    private var which = 0
    private var pos = 0
    private var gain = 0f
    private var lvl = 0f
    private var salt = 0x9E3779B9.toInt()

    private fun pick(n: Int, avoid: Int): Int {
        if (n <= 1) return 0
        salt = salt * 1664525 + 1013904223
        var k = (salt ushr 8) and 0x7fffffff
        k %= n
        if (k == avoid) k = (k + 1) % n
        return k
    }

    /** One sample, mixed under the engines. */
    fun next(): Float {
        val banks = this.banks ?: return 0f
        if (banks.isEmpty()) return 0f
        val want = mood.coerceIn(0, banks.size - 1)
        if (want != playing) {
            gain -= 3f / rate
            if (gain <= 0f) {
                gain = 0f
                playing = want
                which = pick(banks[want].size, -1)
                pos = 0
            }
        } else if (gain < 1f) gain = kotlin.math.min(1f, gain + 0.8f / rate)
        lvl += (level - lvl) * 0.0004f
        if (lvl < 0.001f && level == 0f) return 0f
        val bank = banks[playing]
        if (bank.isEmpty()) return 0f
        val tr = bank[which % bank.size]
        if (tr.isEmpty()) return 0f
        if (pos >= tr.size) {
            which = pick(bank.size, which)
            pos = 0
        }
        val s = tr[pos]
        pos++
        return s * gain * lvl * 0.4f
    }
}
