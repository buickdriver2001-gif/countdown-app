package com.rideordie.sidekick.core

import com.google.gson.Gson
import java.text.NumberFormat
import java.util.Locale

data class Goal(val text: String, val done: Boolean = false)

data class Reminder(val text: String, val dueAt: Long)

data class Snapshot(val money: Long?, val goals: List<Goal>, val missions: List<String>, val notes: List<String>, val reminders: List<Reminder>)

/** What the sidekick keeps track of for you during a session: cash, goals, missions done, notes and reminders. */
class Tracker {
    var money: Long? = null
    val goals = ArrayList<Goal>()
    val missions = ArrayList<String>()
    val notes = ArrayList<String>()
    val reminders = ArrayList<Reminder>()

    companion object {
        const val MAX_GOALS = 40
        const val MAX_MISSIONS = 120
        const val MAX_NOTES = 60
        const val MAX_REMINDERS = 20
        private const val MAX_MONEY = 1_000_000_000_000L
        private val gson = Gson()

        fun dollars(n: Long): String = "$" + NumberFormat.getNumberInstance(Locale.US).format(n)

        fun fromJson(s: String?): Tracker {
            val t = Tracker()
            if (s.isNullOrBlank()) return t
            try {
                val saved = gson.fromJson(s, Saved::class.java) ?: return t
                t.money = saved.money
                saved.goals?.filterNotNull()?.forEach { if (it.text != null) t.goals.add(Goal(it.text, it.done)) }
                saved.missions?.filterNotNull()?.let { t.missions.addAll(it) }
                saved.notes?.filterNotNull()?.let { t.notes.addAll(it) }
                saved.reminders?.filterNotNull()?.forEach { if (it.text != null) t.reminders.add(Reminder(it.text, it.dueAt)) }
            } catch (e: Exception) {
                // (a damaged save starts a fresh tracker)
            }
            return t
        }

        /** Word overlap between two phrases (0 to 1), for matching "the boat" to "Buy a boat". */
        fun similarity(a: String, b: String): Double {
            fun words(s: String) = s.lowercase().split(Regex("""[^a-z0-9]+""")).filter { it.length > 2 && it !in STOP }.toSet()
            val wa = words(a)
            val wb = words(b)
            if (wa.isEmpty() || wb.isEmpty()) return if (a.trim().equals(b.trim(), true)) 1.0 else 0.0
            val common = wa.intersect(wb).size.toDouble()
            return common / minOf(wa.size, wb.size)
        }

        private val STOP = setOf("the", "and", "for", "with", "that", "this", "get", "got", "from", "into", "our", "your", "mission")
    }

    private class SavedGoal(val text: String?, val done: Boolean)
    private class SavedReminder(val text: String?, val dueAt: Long)
    private class Saved(
        val money: Long?, val goals: List<SavedGoal?>?, val missions: List<String?>?,
        val notes: List<String?>?, val reminders: List<SavedReminder?>?,
    )

    @Synchronized
    fun toJson(): String = gson.toJson(
        Saved(money, goals.map { SavedGoal(it.text, it.done) }, missions.toList(), notes.toList(),
            reminders.map { SavedReminder(it.text, it.dueAt) })
    )

    /**
     * Applies one of the AI's actions. Returns a short line saying what changed (shown in the app), or null if
     * the action isn't one the tracker keeps (watching the TV is the app's job) or made no sense.
     */
    @Synchronized
    fun apply(a: Action, now: Long): String? {
        val text = a.text.trim().take(140)
        when (a.type) {
            "money" -> {
                val amt = a.amount ?: return null
                val n = kotlin.math.abs(amt).coerceAtMost(MAX_MONEY)
                val before = money ?: 0L
                money = when (a.op) {
                    "set" -> n
                    "spend", "sub", "subtract", "minus", "remove" -> before - n
                    else -> before + (if (amt < 0) -n else n)
                }.coerceIn(-MAX_MONEY, MAX_MONEY)
                return "Cash: ${dollars(money!!)}"
            }
            "goal_add", "goal" -> {
                if (text.isBlank()) return null
                if (goals.any { !it.done && similarity(it.text, text) >= 0.99 }) return null
                goals.add(Goal(text))
                while (goals.size > MAX_GOALS) {
                    val i = goals.indexOfFirst { it.done }
                    goals.removeAt(if (i >= 0) i else 0)
                }
                return "Goal: $text"
            }
            "goal_done" -> {
                if (text.isBlank()) return null
                val best = goals.withIndex().filter { !it.value.done }
                    .maxByOrNull { similarity(it.value.text, text) }
                if (best != null && similarity(best.value.text, text) >= 0.34) {
                    goals[best.index] = best.value.copy(done = true)
                    return "Done: ${best.value.text}"
                }
                goals.add(Goal(text, true))
                return "Done: $text"
            }
            "goal_remove" -> {
                val best = goals.withIndex().maxByOrNull { similarity(it.value.text, text) } ?: return null
                if (similarity(best.value.text, text) < 0.34) return null
                goals.removeAt(best.index)
                return "Removed: ${best.value.text}"
            }
            "mission_done", "mission" -> {
                if (text.isBlank()) return null
                missions.add(text)
                while (missions.size > MAX_MISSIONS) missions.removeAt(0)
                // (finishing a mission also ticks off a goal that names it)
                val g = goals.withIndex().filter { !it.value.done }.maxByOrNull { similarity(it.value.text, text) }
                if (g != null && similarity(g.value.text, text) >= 0.5) goals[g.index] = g.value.copy(done = true)
                return "Mission done: $text"
            }
            "note" -> {
                if (text.isBlank()) return null
                notes.add(text)
                while (notes.size > MAX_NOTES) notes.removeAt(0)
                return "Note: $text"
            }
            "remind", "reminder" -> {
                if (text.isBlank()) return null
                val mins = (a.minutes ?: 10).coerceIn(1, 24 * 60)
                reminders.add(Reminder(text, now + mins * 60_000L))
                reminders.sortBy { it.dueAt }
                while (reminders.size > MAX_REMINDERS) reminders.removeAt(reminders.size - 1)
                return "Reminder in $mins min: $text"
            }
            else -> return null
        }
    }

    /** Reminders that are due, taken off the list. */
    @Synchronized
    fun takeDue(now: Long): List<Reminder> {
        val due = reminders.filter { it.dueAt <= now }
        reminders.removeAll(due.toSet())
        return due
    }

    /** A copy for the screen (safe while the AI updates the tracker on another thread). */
    @Synchronized
    fun snapshot(): Snapshot = Snapshot(money, goals.toList(), missions.toList(), notes.toList(), reminders.toList())

    /** Changes made by hand on the screen. */
    @Synchronized
    fun <T> edit(block: Tracker.() -> T): T = block()

    @Synchronized
    fun clear() {
        money = null
        goals.clear()
        missions.clear()
        notes.clear()
        reminders.clear()
    }

    /** The tracker as a few lines for the AI to read. */
    @Synchronized
    fun summary(now: Long): String {
        val sb = StringBuilder()
        sb.append("Cash: ").append(money?.let { dollars(it) } ?: "not told yet").append('\n')
        val open = goals.filter { !it.done }
        val done = goals.filter { it.done }
        sb.append("Goals: ").append(if (open.isEmpty()) "none" else open.takeLast(12).joinToString("; ") { it.text }).append('\n')
        if (done.isNotEmpty()) sb.append("Goals done: ").append(done.takeLast(8).joinToString("; ") { it.text }).append('\n')
        sb.append("Missions done this session: ").append(if (missions.isEmpty()) "none" else missions.takeLast(10).joinToString("; ")).append('\n')
        if (notes.isNotEmpty()) sb.append("Notes: ").append(notes.takeLast(10).joinToString("; ")).append('\n')
        if (reminders.isNotEmpty()) {
            sb.append("Reminders: ").append(reminders.joinToString("; ") {
                val m = ((it.dueAt - now) / 60_000L).coerceAtLeast(0)
                "${it.text} (in $m min)"
            }).append('\n')
        }
        return sb.toString().trimEnd()
    }
}
