package com.steelwind.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Real vibration patterns (works even when the phone's touch feedback is turned off). */
object Haptics {
    var enabled = true

    /** In the order of Duel.H_* (the game asks for them by number). */
    enum class Kind(val timings: LongArray, val amps: IntArray) {
        TICK(longArrayOf(0, 18), intArrayOf(0, 110)),
        // A deflect: two crisp, sharp taps. A guard: one dull, heavier push that fades
        DEFLECT(longArrayOf(0, 14, 28, 10), intArrayOf(0, 255, 0, 200)),
        BLOCK(longArrayOf(0, 30, 10, 45), intArrayOf(0, 150, 0, 70)),
        HIT(longArrayOf(0, 90), intArrayOf(0, 240)),
        BREAK(longArrayOf(0, 60, 40, 160), intArrayOf(0, 255, 0, 200)),
        FINISH(longArrayOf(0, 40, 80, 320), intArrayOf(0, 255, 0, 230)),
        DANGER(longArrayOf(0, 20, 60, 20), intArrayOf(0, 160, 0, 160)),
    }

    fun play(ctx: Context, kind: Kind) {
        if (!enabled) return
        try {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
                ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (v == null || !v.hasVibrator()) return
            val amps = if (v.hasAmplitudeControl()) kind.amps
                else IntArray(kind.amps.size) { if (kind.amps[it] > 0) VibrationEffect.DEFAULT_AMPLITUDE else 0 }
            v.vibrate(VibrationEffect.createWaveform(kind.timings, amps, -1))
        } catch (_: Exception) {
        }
    }
}
