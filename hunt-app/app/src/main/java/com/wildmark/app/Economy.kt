package com.wildmark.app

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Somewhere to keep numbers and words between visits (the phone's storage; a plain map in the tests). */
interface Store {
    fun int(key: String, def: Int = 0): Int
    fun putInt(key: String, v: Int)
    fun str(key: String, def: String = ""): String
    fun putStr(key: String, v: String)
}

/** A boost from a meal: what it does, how strong, and its picture's colour and letter on the screen. */
class BuffKind(val id: Int, val name: String, val short: String, val color: Int, val glyph: String)

/** A meal cooked on the camp grill from monster parts: what it takes, and the boosts it gives for a while. */
class Recipe(val id: String, val name: String, val about: String, val needs: List<Pair<String, Int>>, val buffs: List<Pair<Int, Float>>)

/** One of the hunter's lasting upgrades bought with gold at the tent. */
class Upgrade(val id: String, val name: String, val about: String, val costs: IntArray, val perLevel: Float, val unit: String)

/** A job on the challenge board. */
class Challenge(val kind: Int, val subject: Int, val item: String, val count: Int, val reward: Int, val text: String) {
    companion object {
        const val SLAY = 0; const val SLAY_SMALL = 1; const val COLLECT = 2; const val TAILS = 3; const val BREAKS = 4
        const val CLEAN_WIN = 5; const val COUNTERS = 6; const val DODGES = 7; const val FAST = 8; const val CARVES = 9
    }
}

/** What one hunt did, for the challenge board and the news cat (filled in by the hunt, read at its end). */
class HuntStats {
    val slain = IntArray(5)            // big monsters, by species id
    val smallSlain = IntArray(Critters.KINDS.size)
    var tails = 0; var breaks = 0; var counters = 0; var dodges = 0; var carves = 0
    var won = false; var faints = 0; var time = 0f; var target = -1
    val items = ArrayList<String>()     // everything carved or broken off (kept or not)
}

/**
 * Gold, and what it buys: selling parts to the trader, the tent's upgrades, meals on the grill, the challenge
 * board's jobs, and the courier cat's news and gifts. Pure Kotlin over a [Store], so the tests can play it out.
 */
object Economy {
    // ------------------------------------------------------------------ the trader

    /** What the trader pays for one [item]. */
    fun price(item: String): Int {
        val m = Gear.material(item) ?: return 10
        val small = m.monster == Gear.SMALL
        return when (m.rarity) {
            1 -> if (small) 12 else 45
            2 -> if (small) 40 else 150
            else -> 750
        }
    }

    /** What the guild pays for completing a quest on [species] (harder monsters pay more). */
    fun questGold(species: Int): Int = when (species) {
        Species.RUKKA -> 300; Species.URSAK -> 450; Species.VORRUN -> 500; Species.BRAMOK -> 650; else -> 800
    }

    // ------------------------------------------------------------------ the tent's upgrades

    const val VITALITY = 0; const val PLATING = 1; const val FLEET = 2; const val WIND = 3
    val UPGRADES = listOf(
        Upgrade("vitality", "Vitality", "More health", intArrayOf(400, 800, 1400, 2200, 3200), 12f, "health"),
        Upgrade("plating", "Plating", "Blows hurt less", intArrayOf(500, 1000, 1600, 2400, 3400), 0.04f, "less damage"),
        Upgrade("fleet", "Fleet foot", "Move faster", intArrayOf(300, 600, 1000, 1500, 2100), 0.04f, "speed"),
        Upgrade("wind", "Second wind", "Stamina comes back faster", intArrayOf(300, 600, 1000, 1500, 2100), 0.12f, "stamina recovery"),
    )

    // ------------------------------------------------------------------ meals

    const val B_HEALTH = 0; const val B_STAMINA = 1; const val B_ATTACK = 2; const val B_DEFENSE = 3
    const val B_FIRE_RES = 4; const val B_ICE_RES = 5; const val B_SHOCK_RES = 6; const val B_POISON_RES = 7
    const val B_REGEN = 8; const val B_HEAL = 9
    // (from the war horn's songs and the vault staff's beetle, not meals: kept apart so they don't replace a meal's boost)
    const val B_SPEED = 10; const val B_RED = 11; const val B_WHITE = 12; const val B_ORANGE = 13
    const val B_SONG_ATK = 14; const val B_SONG_DEF = 15; const val B_EARS = 16
    val BUFFS = listOf(
        BuffKind(B_HEALTH, "Health up", "health", 0xFF6AD86A.toInt(), "+"),
        BuffKind(B_STAMINA, "Stamina up", "stamina", 0xFFF2D24A.toInt(), "S"),
        BuffKind(B_ATTACK, "Attack up", "attack", 0xFFFF6A4A.toInt(), "A"),
        BuffKind(B_DEFENSE, "Defense up", "defense", 0xFF8AB8FF.toInt(), "D"),
        BuffKind(B_FIRE_RES, "Fireproof", "fire", 0xFFFF9A3A.toInt(), "F"),
        BuffKind(B_ICE_RES, "Frostproof", "frost", 0xFFAEE6FF.toInt(), "I"),
        BuffKind(B_SHOCK_RES, "Shockproof", "shock", 0xFFFFE680.toInt(), "T"),
        BuffKind(B_POISON_RES, "Poisonproof", "poison", 0xFFC88AE8.toInt(), "P"),
        BuffKind(B_REGEN, "Quick breath", "stamina recovery", 0xFFE8E0A0.toInt(), "R"),
        BuffKind(B_HEAL, "Strong potions", "potions", 0xFF7AE0B0.toInt(), "H"),
        BuffKind(B_SPEED, "Swift tune", "speed", 0xFF8AE0C8.toInt(), "W"),
        BuffKind(B_RED, "Red extract", "attack", 0xFFFF6A5A.toInt(), "R"),
        BuffKind(B_WHITE, "White extract", "speed", 0xFFF2F2F2.toInt(), "W"),
        BuffKind(B_ORANGE, "Orange extract", "defense", 0xFFFFB84A.toInt(), "O"),
        BuffKind(B_SONG_ATK, "Battle hymn", "attack", 0xFFFF9A7A.toInt(), "A"),
        BuffKind(B_SONG_DEF, "Iron hymn", "defense", 0xFF9AC8FF.toInt(), "D"),
        BuffKind(B_EARS, "Steady ears", "roars", 0xFFD8C8FF.toInt(), "E"),
    )
    /** How long a meal's boosts last (seconds of the hunt). */
    const val MEAL_TIME = 900f

    val RECIPES = listOf(
        Recipe("skewers", "Hunter's skewers", "Simple and filling.", listOf("Raw Meat" to 2), listOf(B_HEALTH to 20f, B_STAMINA to 20f)),
        Recipe("ember", "Ember roast", "Meat roasted over a flame sac.", listOf("Raw Meat" to 2, "Flame Sac" to 1), listOf(B_ATTACK to 0.08f, B_FIRE_RES to 1f)),
        Recipe("ribs", "Frost-cured ribs", "Kept cold in a frost sac, then grilled.", listOf("Raw Meat" to 2, "Frost Sac" to 1), listOf(B_DEFENSE to 0.1f, B_ICE_RES to 1f)),
        Recipe("storm", "Storm broth", "It tingles.", listOf("Raw Meat" to 1, "Thunder Sac" to 1), listOf(B_ATTACK to 0.06f, B_SHOCK_RES to 1f)),
        Recipe("snaptail", "Snaptail fry", "Lean and quick to cook.", listOf("Snapjaw Tail" to 2), listOf(B_REGEN to 0.25f, B_STAMINA to 15f)),
        Recipe("hopper", "Hopper-fat stew", "Rich enough to keep out any cold.", listOf("Rimehopper Fat" to 2), listOf(B_HEALTH to 30f, B_ICE_RES to 1f)),
        Recipe("pepperpot", "Cinder pepperpot", "Fiery. Very fiery.", listOf("Cinder Gland" to 1, "Raw Meat" to 1), listOf(B_ATTACK to 0.1f, B_POISON_RES to 1f)),
        Recipe("feast", "Mossback feast", "A hunter's feast, horn-grilled.", listOf("Raw Meat" to 3, "Mossback Horn" to 1), listOf(B_HEALTH to 40f, B_DEFENSE to 0.08f, B_HEAL to 0.25f)),
    )

    fun recipe(id: String?): Recipe? = RECIPES.firstOrNull { it.id == id }

    /** Words for a meal's boosts ("+20 health, +8% attack, fireproof"). */
    fun buffWords(r: Recipe): String = r.buffs.joinToString(", ") { (b, v) ->
        when (b) {
            B_HEALTH -> "+${v.toInt()} health"; B_STAMINA -> "+${v.toInt()} stamina"
            B_ATTACK -> "+${(v * 100).toInt()}% attack"; B_DEFENSE -> "${(v * 100).toInt()}% less damage"
            B_REGEN -> "+${(v * 100).toInt()}% stamina recovery"; B_HEAL -> "potions heal ${(v * 100).toInt()}% more"
            else -> BUFFS[b].name.lowercase()
        }
    }

    // ------------------------------------------------------------------ the challenge board

    /** A new job for the board, different from those already on it. */
    fun newChallenge(rnd: Random, avoid: List<Challenge>): Challenge {
        for (tries in 0 until 30) {
            val c = when (rnd.nextInt(10)) {
                0, 1 -> { val sp = Species.ALL[rnd.nextInt(Species.ALL.size)]; val n = 1 + rnd.nextInt(2)
                    Challenge(Challenge.SLAY, sp.id, "", n, 400 + 250 * n + difficultyGold(sp.id), "Slay ${if (n == 1) "a" else "$n"} ${sp.display}${if (n == 1) "" else "s"}") }
                2 -> { val k = Critters.KINDS[rnd.nextInt(Critters.KINDS.size)]; val n = 3 + rnd.nextInt(4)
                    Challenge(Challenge.SLAY_SMALL, k.id, "", n, 120 + 40 * n, "Slay $n ${k.name}s") }
                3, 4 -> { val m = Gear.MATERIALS.filter { it.rarity <= 2 }.let { it[rnd.nextInt(it.size)] }; val n = if (m.rarity == 1) 3 + rnd.nextInt(3) else 1 + rnd.nextInt(2)
                    Challenge(Challenge.COLLECT, -1, m.name, n, n * price(m.name) * 2 + 100, "Bring back $n ${m.name}") }
                5 -> Challenge(Challenge.TAILS, -1, "", 1, 500, "Cut off a monster's tail")
                6 -> { val n = 2 + rnd.nextInt(2); Challenge(Challenge.BREAKS, -1, "", n, 300 + 150 * n, "Break $n parts off monsters (heads, wings)") }
                7 -> Challenge(Challenge.CLEAN_WIN, -1, "", 1, 700, "Complete a quest without fainting")
                8 -> { val n = 3 + rnd.nextInt(4); if (rnd.nextBoolean()) Challenge(Challenge.COUNTERS, -1, "", n, 80 * n + 100, "Land $n counters")
                       else Challenge(Challenge.DODGES, -1, "", n, 70 * n + 100, "Pull off $n perfect dodges") }
                else -> { val n = 6 + rnd.nextInt(5); Challenge(Challenge.CARVES, -1, "", n, 30 * n + 100, "Carve $n times") }
            }
            if (avoid.none { it.kind == c.kind && it.subject == c.subject && it.item == c.item }) return c
        }
        return Challenge(Challenge.CARVES, -1, "", 8, 340, "Carve 8 times")
    }

    private fun difficultyGold(species: Int): Int = when (species) { Species.RUKKA -> 0; Species.URSAK -> 150; Species.VORRUN -> 200; Species.BRAMOK -> 300; else -> 400 }

    /** How far [c] has got from what one hunt did. */
    fun progressFrom(c: Challenge, s: HuntStats): Int = when (c.kind) {
        Challenge.SLAY -> s.slain.getOrElse(c.subject) { 0 }
        Challenge.SLAY_SMALL -> s.smallSlain.getOrElse(c.subject) { 0 }
        Challenge.COLLECT -> s.items.count { it == c.item }
        Challenge.TAILS -> s.tails
        Challenge.BREAKS -> s.breaks
        Challenge.CLEAN_WIN -> if (s.won && s.faints == 0) 1 else 0
        Challenge.COUNTERS -> s.counters
        Challenge.DODGES -> s.dodges
        Challenge.CARVES -> s.carves
        else -> 0
    }

    fun encode(c: Challenge): String = listOf(c.kind, c.subject, c.item, c.count, c.reward, c.text).joinToString("|")
    fun decode(s: String): Challenge? {
        val p = s.split('|')
        if (p.size != 6) return null
        return try { Challenge(p[0].toInt(), p[1].toInt(), p[2], p[3].toInt(), p[4].toInt(), p[5]) } catch (_: Exception) { null }
    }

    // ------------------------------------------------------------------ the courier cat

    /** A gift: gold, or some items. */
    class Gift(val gold: Int, val items: List<String>, val why: String)

    /** A gift picked at random (mostly common things, now and then something better, very rarely a rare part). */
    fun randomGift(rnd: Random, why: String, generous: Boolean = false): Gift {
        val roll = rnd.nextFloat()
        return when {
            roll < 0.35f -> Gift((if (generous) 200 else 80) + rnd.nextInt(5) * 30, emptyList(), why)
            else -> {
                val pool = Gear.MATERIALS.filter { if (generous) it.rarity <= 2 else it.rarity == 1 }
                val n = 1 + rnd.nextInt(if (generous) 3 else 2)
                val items = ArrayList<String>()
                repeat(n) { items.add(pool[rnd.nextInt(pool.size)].name) }
                if (rnd.nextFloat() < (if (generous) 0.06f else 0.02f)) items.add(Gear.MATERIALS.filter { it.rarity == 3 }.let { it[rnd.nextInt(it.size)] }.name)
                Gift(0, items, why)
            }
        }
    }

    fun encodeGift(g: Gift): String = "${g.gold}|${g.items.joinToString(",")}|${g.why}"
    fun decodeGift(s: String): Gift? {
        val p = s.split('|')
        if (p.size != 3) return null
        return try { Gift(p[0].toInt(), p[1].split(',').filter { it.isNotEmpty() }, p[2]) } catch (_: Exception) { null }
    }

    /** News from round the land: what the monsters are up to, hunters' talk, and tips. */
    fun news(rnd: Random, store: Store): List<String> {
        val out = ArrayList<String>()
        val sp = Species.ALL[rnd.nextInt(Species.ALL.size)]
        val area = Atlas.AREAS[Atlas.home(sp.id)]
        out.add(listOf(
            "Word from ${area.name}: ${sp.display} has been seen near its nest there.",
            "Travellers say ${sp.display} has grown restless. Watch yourself out by ${area.name}.",
            "A caravan saw ${sp.display} crossing the land at dusk, heading for ${area.name}.",
        )[rnd.nextInt(3)])
        val wins = Species.ALL.sumOf { store.int("wins_${it.id}") }
        out.add(when {
            wins == 0 -> "The guild's waiting to see what the new hunter can do."
            wins < 5 -> "The guild's started talking about you: $wins hunt${if (wins == 1) "" else "s"} won so far."
            else -> "Your name's known in every camp now: $wins hunts won."
        })
        out.add(listOf(
            "Tip: the grill turns monster parts into meals that boost you for a while. Raw meat from Mossbacks goes a long way.",
            "Tip: Snapjaws hunt in packs. Roll out of the middle of them, then cut them down one by one.",
            "Tip: the trader pays well for rare parts, but you may want them for the forge.",
            "Tip: a monster that's limping is heading for its nest. Follow it on the map.",
            "Tip: the challenge board pays gold for jobs you'd likely do anyway.",
            "Tip: the lava pool on the Ember Peak burns. Don't stand in it.",
        )[rnd.nextInt(6)])
        return out
    }
}

/**
 * The hunter's gold and everything bought or earned with it, kept in a [Store]: upgrade levels, the meal waiting on
 * the grill, the challenge board, the courier cat's waiting gifts.
 */
class Wallet(private val s: Store) {
    var gold: Int
        get() = s.int("gold", 0)
        set(v) = s.putInt("gold", max(0, v))

    fun level(u: Int): Int = s.int("up_${Economy.UPGRADES[u].id}", 0).coerceIn(0, Economy.UPGRADES[u].costs.size)
    fun nextCost(u: Int): Int? = Economy.UPGRADES[u].costs.getOrNull(level(u))
    /** Buys the next level of upgrade [u] if there's gold for it. */
    fun buy(u: Int): Boolean {
        val c = nextCost(u) ?: return false
        if (gold < c) return false
        gold -= c
        s.putInt("up_${Economy.UPGRADES[u].id}", level(u) + 1)
        return true
    }

    /** What the upgrades add up to: extra health, the share of each blow taken off, faster feet, faster stamina. */
    val bonusHp: Float get() = level(Economy.VITALITY) * Economy.UPGRADES[Economy.VITALITY].perLevel
    val plating: Float get() = level(Economy.PLATING) * Economy.UPGRADES[Economy.PLATING].perLevel
    val speed: Float get() = level(Economy.FLEET) * Economy.UPGRADES[Economy.FLEET].perLevel
    val wind: Float get() = level(Economy.WIND) * Economy.UPGRADES[Economy.WIND].perLevel

    // ---- the challenge board: three jobs, each with how far it's got
    fun challenges(rnd: Random): List<Pair<Challenge, Int>> {
        val out = ArrayList<Pair<Challenge, Int>>()
        for (k in 0 until 3) {
            var c = Economy.decode(s.str("ch_$k"))
            if (c == null) { c = Economy.newChallenge(rnd, out.map { it.first }); s.putStr("ch_$k", Economy.encode(c)); s.putInt("chp_$k", 0) }
            out.add(c to s.int("chp_$k", 0))
        }
        return out
    }
    /** A hunt's worth of progress on each job. */
    fun record(stats: HuntStats, rnd: Random) {
        val list = challenges(rnd)
        for ((k, cp) in list.withIndex()) {
            val got = Economy.progressFrom(cp.first, stats)
            if (got > 0) s.putInt("chp_$k", min(cp.first.count, cp.second + got))
        }
    }
    /** Claims job [k] if it's done: its gold, and a new job in its place. */
    fun claim(k: Int, rnd: Random): Int {
        val list = challenges(rnd)
        val (c, p) = list.getOrNull(k) ?: return 0
        if (p < c.count) return 0
        gold += c.reward
        val fresh = Economy.newChallenge(rnd, list.map { it.first })
        s.putStr("ch_$k", Economy.encode(fresh)); s.putInt("chp_$k", 0)
        return c.reward
    }

    // ---- the courier cat's gifts, waiting to be collected (at most six)
    fun gifts(): List<Economy.Gift> = s.str("gifts").split('\n').mapNotNull { if (it.isBlank()) null else Economy.decodeGift(it) }
    /** Puts a gift by for collecting; false if the cat's satchel is already full. */
    fun addGift(g: Economy.Gift): Boolean {
        val list = gifts().toMutableList()
        if (list.size >= 6) return false
        list.add(g)
        s.putStr("gifts", list.joinToString("\n") { Economy.encodeGift(it) })
        return true
    }
    fun takeGifts(): List<Economy.Gift> { val g = gifts(); s.putStr("gifts", ""); return g }

    /**
     * After a hunt, and whenever the camp is visited: gifts turn up now and then: after every few hunts, the first
     * time a monster is slain, after a clean win, and with time spent hunting.
     */
    fun giftsFor(stats: HuntStats?, playSeconds: Int, rnd: Random) {
        if (stats != null) {
            val hunts = s.int("cat_hunts", 0) + 1
            s.putInt("cat_hunts", hunts)
            if (hunts % 3 == 0) addGift(Economy.randomGift(rnd, "Found this on my rounds, for you."))
            for ((sp, n) in stats.slain.withIndex()) if (n > 0 && s.int("cat_first_$sp", 0) == 0) {
                // (only marked as given once it's actually in the satchel)
                if (addGift(Economy.randomGift(rnd, "The guild sent this for your first ${Species.byId(sp).display}!", generous = true))) s.putInt("cat_first_$sp", 1)
            }
            if (stats.won && stats.faints == 0 && rnd.nextFloat() < 0.35f) addGift(Economy.randomGift(rnd, "Not a scratch on you! Have this.", generous = true))
        }
        // Time out hunting: one more gift every 20 minutes of it
        val banked = s.int("cat_time", 0) + playSeconds
        if (banked >= 1200) { addGift(Economy.randomGift(rnd, "You've been working hard. A little something.")); s.putInt("cat_time", banked - 1200) }
        else s.putInt("cat_time", banked)
    }
}
