package com.starwake.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Real vibration patterns (works even when the phone's touch feedback is turned off). */
object Haptics {
    var enabled = true

    enum class Kind(val timings: LongArray, val amps: IntArray) {
        TICK(longArrayOf(0, 25), intArrayOf(0, 140)),
        POWER(longArrayOf(0, 35, 50, 35), intArrayOf(0, 150, 0, 210)),
        HURT(longArrayOf(0, 120), intArrayOf(0, 240)),
        BOMB(longArrayOf(0, 140, 50, 300), intArrayOf(0, 255, 0, 170)),
        BOSS(longArrayOf(0, 90, 120, 90, 120, 260), intArrayOf(0, 200, 0, 200, 0, 255)),
        BIG(longArrayOf(0, 260, 80, 420), intArrayOf(0, 255, 0, 200)),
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
