package com.wildmark.app

import android.content.Context

/** Settings and the hunter's records, kept on the phone. */
class Save(context: Context) : Store {
    private val p = context.applicationContext.getSharedPreferences("wildmark", Context.MODE_PRIVATE)

    // (the plain store under the gold, the upgrades, the challenge board and the cat's gifts: see Wallet)
    override fun int(key: String, def: Int): Int = p.getInt(key, def)
    override fun putInt(key: String, v: Int) { p.edit().putInt(key, v).apply() }
    override fun str(key: String, def: String): String = p.getString(key, def) ?: def
    override fun putStr(key: String, v: String) { p.edit().putString(key, v).apply() }

    var sound: Boolean
        get() = p.getBoolean("sound", true)
        set(v) = p.edit().putBoolean("sound", v).apply()
    var music: Boolean
        get() = p.getBoolean("music", true)
        set(v) = p.edit().putBoolean("music", v).apply()
    var vibration: Boolean
        get() = p.getBoolean("vibration", true)
        set(v) = p.edit().putBoolean("vibration", v).apply()
    var numbers: Boolean
        get() = p.getBoolean("numbers", true)
        set(v) = p.edit().putBoolean("numbers", v).apply()
    /** The Detailed look (true) or the Classic one. */
    var detailed: Boolean
        get() = p.getBoolean("detailed", true)
        set(v) = p.edit().putBoolean("detailed", v).apply()
    var hunts: Int
        get() = p.getInt("hunts", 0)
        set(v) = p.edit().putInt("hunts", v).apply()
    var wins: Int
        get() = p.getInt("wins", 0)
        set(v) = p.edit().putInt("wins", v).apply()
    /** Best time for any hunt, in seconds (0 = not yet). */
    var best: Float
        get() = p.getFloat("best", 0f)
        set(v) = p.edit().putFloat("best", v).apply()

    /** Records kept from before there were other monsters (they were all Vorrun's) move to Vorrun's own. */
    private fun migrate() {
        if (p.getInt("saveVersion", 1) >= 2) return
        val e = p.edit()
        if (p.contains("wins")) e.putInt("wins_${Species.VORRUN}", p.getInt("wins", 0))
        if (p.contains("best")) e.putFloat("best_${Species.VORRUN}", p.getFloat("best", 0f))
        e.putInt("saveVersion", 2).apply()
    }
    init { try { migrate() } catch (_: Exception) {} }

    /** Hunts won against each monster, and the best time (seconds, 0 = not yet). */
    fun winsOf(species: Int): Int = p.getInt("wins_$species", 0)
    fun bestOf(species: Int): Float = p.getFloat("best_$species", 0f)
    fun recordWin(species: Int, time: Float) {
        val best = bestOf(species)
        p.edit().putInt("wins_$species", winsOf(species) + 1).putInt("wins", wins + 1)
            .putFloat("best_$species", if (best == 0f || time < best) time else best).apply()
    }

    /** The weapons forged so far (the four starters are always there). */
    fun owned(): Set<String> {
        val out = LinkedHashSet<String>()
        for (w in Gear.STARTERS) out.add(w.id)
        for (id in p.getString("weapons", "")!!.split(';')) if (id.isNotEmpty() && Gear.WEAPONS.any { it.id == id }) out.add(id)
        return out
    }

    /** The weapon taken on the hunt. */
    var equipped: String
        get() = p.getString("equipped", Gear.STARTERS[0].id)!!.let { id -> if (id in owned()) id else Gear.STARTERS[0].id }
        set(v) = p.edit().putString("equipped", v).apply()

    /** The meal cooked on the grill, waiting for the next hunt (a recipe's number, -1 none). */
    var meal: Int
        get() = p.getInt("meal2", -1).let { if (it in Economy.RECIPES.indices) it else -1 }
        set(v) = p.edit().putInt("meal2", v).apply()

    /** Takes [items] from the box if they're all there (one write: never half taken). */
    fun takeFromBox(items: List<Pair<String, Int>>): Boolean {
        val b = box().toMutableMap()
        if (items.any { (name, n) -> (b[name] ?: 0) < n }) return false
        for ((name, n) in items) { val left = (b[name] ?: 0) - n; if (left > 0) b[name] = left else b.remove(name) }
        p.edit().putString("box", b.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
        return true
    }

    /** Can [w] be forged now: the materials are in the box, the weapon it's upgraded from is owned, and it isn't owned yet. */
    fun canForge(w: WeaponDef): Boolean {
        val own = owned()
        if (w.id in own) return false
        if (w.from != null && w.from !in own) return false
        val b = box()
        return w.recipe.all { (name, n) -> (b[name] ?: 0) >= n }
    }

    /**
     * Forges [w]: takes its materials from the box and adds it to the weapons owned; an upgrade replaces the weapon
     * it was made from (and is equipped in its place if that one was). One write, so nothing is half done.
     */
    fun forge(w: WeaponDef): Boolean {
        if (!canForge(w)) return false
        val b = box().toMutableMap()
        for ((name, n) in w.recipe) { val left = (b[name] ?: 0) - n; if (left > 0) b[name] = left else b.remove(name) }
        val own = owned().toMutableSet()
        own.add(w.id)
        var eq = equipped
        if (w.from != null) { own.remove(w.from); if (eq == w.from) eq = w.id }
        val forged = own.filter { id -> Gear.STARTERS.none { it.id == id } }
        p.edit().putString("box", b.entries.joinToString(";") { "${it.key}=${it.value}" })
            .putString("weapons", forged.joinToString(";"))
            .putString("equipped", eq).apply()
        return true
    }

    /** The materials box: how many of each item has been carved or broken off so far. */
    fun box(): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for (entry in p.getString("box", "")!!.split(';')) {
            val kv = entry.split('=')
            if (kv.size == 2) kv[1].toIntOrNull()?.let { out[kv[0]] = it }
        }
        return out
    }

    fun addToBox(items: List<String>) {
        val b = box().toMutableMap()
        for (i in items) b[i] = (b[i] ?: 0) + 1
        p.edit().putString("box", b.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
    }
}
