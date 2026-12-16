package com.rideordie.sidekick.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Somewhere small to keep numbers between runs (the phone's preferences; a map in tests). */
interface KeyValue {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

class MemoryKeyValue : KeyValue {
    private val map = HashMap<String, String>()
    override fun getString(key: String) = map[key]
    override fun putString(key: String, value: String) {
        map[key] = value
    }
}

/**
 * Keeps the app inside the free tier: no more than [perMinute] AI calls in any minute, a count of today's calls
 * (Google's day resets at midnight Pacific time), and a pause after Google says to slow down.
 */
class RequestBudget(
    private val store: KeyValue,
    private val clock: () -> Long,
    @Volatile var perMinute: Int = 14,
) {
    companion object {
        val PACIFIC: ZoneId = ZoneId.of("America/Los_Angeles")

        /** When Google's free daily allowance next resets (midnight in California), after [now]. */
        fun nextReset(now: Long): Long {
            val day = Instant.ofEpochMilli(now).atZone(PACIFIC).toLocalDate()
            return day.plusDays(1).atStartOfDay(PACIFIC).toInstant().toEpochMilli()
        }

        private fun dayKey(now: Long): String = Instant.ofEpochMilli(now).atZone(PACIFIC).toLocalDate().toString()
    }

    private val recent = ArrayDeque<Long>()
    private var pausedUntil = 0L

    @Synchronized
    fun usedToday(): Int {
        val now = clock()
        return if (store.getString("budget.day") == dayKey(now)) store.getString("budget.count")?.toIntOrNull() ?: 0 else 0
    }

    /** True once Google has said today's free allowance is used up (until the reset). */
    @Synchronized
    fun dailyCapHit(): Boolean {
        val until = store.getString("budget.capUntil")?.toLongOrNull() ?: 0L
        return clock() < until
    }

    /** Milliseconds until a call may go out now (0 = go ahead), keeping [reserve] calls a minute spare. */
    @Synchronized
    fun waitMs(reserve: Int = 0): Long {
        val now = clock()
        while (recent.isNotEmpty() && now - recent.first() >= 60_000L) recent.removeFirst()
        if (now < pausedUntil) return pausedUntil - now
        val allowed = (perMinute - reserve).coerceAtLeast(1)
        if (recent.size < allowed) return 0L
        return (recent.elementAt(recent.size - allowed) + 60_000L - now).coerceAtLeast(1L)
    }

    /** Counts a call that went out. */
    @Synchronized
    fun record() {
        val now = clock()
        recent.addLast(now)
        while (recent.size > 200) recent.removeFirst()
        val key = dayKey(now)
        val count = if (store.getString("budget.day") == key) store.getString("budget.count")?.toIntOrNull() ?: 0 else 0
        store.putString("budget.day", key)
        store.putString("budget.count", (count + 1).toString())
    }

    /** Google said to slow down (or that today's allowance is gone). */
    @Synchronized
    fun limited(retryAfterSec: Int, daily: Boolean) {
        val now = clock()
        pausedUntil = maxOf(pausedUntil, now + retryAfterSec.coerceIn(1, 3600) * 1000L)
        if (daily) store.putString("budget.capUntil", nextReset(now).toString())
    }

    /** A new key starts with a clean slate. */
    @Synchronized
    fun reset() {
        recent.clear()
        pausedUntil = 0L
        store.putString("budget.capUntil", "0")
    }

    /** The date (Pacific) the counts belong to, for display. */
    fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(PACIFIC).toLocalDate()
}
