package com.gamehub.app

import android.os.SystemClock
import android.view.View

/**
 * Frame pacing for NEXUS's moving screens (home and lock screen). When only the slow background is moving, they
 * draw 30 frames a second (20 with battery saver on) instead of at every refresh of the screen: it looks the same
 * and takes a half to a quarter of the work. The moment they're touched, or anything else moves, every frame again.
 */
object FramePace {
    private var checkedAt = 0L
    private var saver = false
    private var hz = 60f

    private fun refresh(v: View) {
        val now = SystemClock.uptimeMillis()
        if (now - checkedAt < 2000L) return
        checkedAt = now
        saver = try { v.context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true } catch (_: Throwable) { false }
        hz = (try { v.display?.refreshRate ?: 60f } catch (_: Throwable) { 60f }).coerceIn(30f, 240f)
    }

    /** Is battery saver on (checked every couple of seconds)? */
    fun saverOn(v: View): Boolean { refresh(v); return saver }

    /** Runs [frame] (which asks for the next frame) about one idle frame's time after this one. */
    fun idle(v: View, frame: Runnable) {
        refresh(v)
        val target = if (saver) 50f else 33.3f
        val wait = (target - 1000f / hz - 1f).toLong()
        if (wait > 0) v.postOnAnimationDelayed(frame, wait) else v.postOnAnimation(frame)
    }
}
