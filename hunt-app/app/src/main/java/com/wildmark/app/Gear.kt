package com.wildmark.app

/** A material carved, broken off or given as a reward. [rarity]: 1 common, 2 uncommon, 3 rare. */
class Material(val name: String, val rarity: Int, val monster: Int, val about: String)

/**
 * A weapon: its type (which moves it has), how hard it hits, its element, and what it takes to forge. Tier II
 * weapons are made by upgrading the tier I weapon ([from]) with a rare part.
 */
class WeaponDef(val id: String, val type: Int, val name: String, val attack: Int, val element: Int, val elemValue: Int,
                val rarity: Int, val monster: Int, val recipe: List<Pair<String, Int>>, val from: String? = null,
                /** Blade colour and trim colour (how it looks in your hands). */
                val blade: Int = 0xDCE3EC, val trim: Int = 0xB8913E)

/** A meal at camp before (or during) a hunt: one per hunt. */

/** Everything that can be carved, broken off, forged and eaten. */
object Gear {
    // Weapon types (the numbers are kept in saves: new ones only ever go on the end)
    const val LONG_SWORD = 0; const val SWORD_SHIELD = 1; const val GREAT_SWORD = 2; const val DUAL_BLADES = 3
    const val HAMMER = 4; const val WAR_HORN = 5; const val LANCE = 6; const val CANNON_LANCE = 7
    const val SHIFT_AXE = 8; const val BULWARK = 9; const val VAULT_STAFF = 10; const val BOW = 11
    const val LIGHT_XBOW = 12; const val HEAVY_XBOW = 13
    const val TYPES = 14
    /** Weapon types with their moves made so far (the first [READY_TYPES] types): only these are offered. */
    const val READY_TYPES = 14
    /** The order the types are listed in (the heaviest blades first, the bows and crossbows last). */
    val TYPE_ORDER = intArrayOf(GREAT_SWORD, LONG_SWORD, SWORD_SHIELD, DUAL_BLADES, HAMMER, WAR_HORN, LANCE, CANNON_LANCE,
        SHIFT_AXE, BULWARK, VAULT_STAFF, BOW, LIGHT_XBOW, HEAVY_XBOW)
    val TYPE_NAME = arrayOf("Long Sword", "Sword & Shield", "Great Sword", "Dual Blades", "Hammer", "War Horn", "Lance",
        "Cannon Lance", "Shift Axe", "Bulwark Blade", "Vault Staff", "Bow", "Light Crossbow", "Heavy Crossbow")
    val TYPE_ABOUT = arrayOf(
        "Long, flowing combos. Fill the spirit gauge, roundslash to raise your blade's level, counter its blows.",
        "Quick cuts and shield bashes. Guard with the shield; drink potions with your weapon out.",
        "Slow and mighty. Hold ATTACK to charge a cut, three charges in a row; guard with the broad blade.",
        "A whirlwind of cuts. Demon mode makes you faster and fiercer while your stamina lasts: then the blade dance.",
        "Crushing blows that stun a monster struck on the head. Hold SPECIAL to charge a big swing, or spin into it.",
        "Every swing plays a note; the right notes make a song. Perform your songs for boosts: attack, defense, healing, speed.",
        "Long reach and the best guard of all. Thrust and thrust again; counter-thrust straight out of a block.",
        "A lance with a cannon in it: thrusts, explosive shells that ignore hard hide, and a great blast now and then.",
        "An axe that becomes a sword. Axe blows build the switch gauge; the sword spends it, ending in an element discharge.",
        "A sword and shield that join into a great axe. The sword fills your energy; the axe bursts it out in blasts.",
        "A staff for leaping: vault into the air and cut as you fall. Your beetle gathers extracts from the monster's parts.",
        "Arrows, charged as you hold. Each shot raises the next one's charge; power shots pierce through.",
        "Quick to move and to reload: switch between normal, piercing, spread and elemental shot.",
        "Slow but heavy shots, and siege fire: a storm of bolts while you hold SPECIAL.")
    /** Bows and crossbows: they shoot from range instead of cutting. */
    fun ranged(type: Int) = type == BOW || type == LIGHT_XBOW || type == HEAVY_XBOW
    // Elements
    const val NONE = 0; const val FIRE = 1; const val THUNDER = 2; const val ICE = 3
    val ELEMENT_NAME = arrayOf("None", "Fire", "Thunder", "Ice")
    val ELEMENT_COLOR = intArrayOf(0xFFC9BDB4.toInt(), 0xFFFF8A4A.toInt(), 0xFFFFE066.toInt(), 0xFF9AD8FF.toInt())
    val RARITY_COLOR = intArrayOf(0xFFC9BDB4.toInt(), 0xFFE6DCD4.toInt(), 0xFF8AD86A.toInt(), 0xFF6AB8FF.toInt(), 0xFFC88AFF.toInt(), 0xFFFFB84A.toInt(), 0xFFFF6A6A.toInt())

    val MATERIALS: List<Material> = listOf(
        // Rukka, the bird wyvern
        Material("Rukka Scale", 1, Species.RUKKA, "Small scales, warm to the touch."),
        Material("Rukka Shell", 1, Species.RUKKA, "A light, tough plate from its back."),
        Material("Rukka Webbing", 2, Species.RUKKA, "Thin wing membrane, near see-through."),
        Material("Rukka Ear", 2, Species.RUKKA, "One of its great fan-like ears. Broken from its head."),
        Material("Rukka Tail", 2, Species.RUKKA, "Its whip of a tail, still twitching."),
        Material("Flame Sac", 2, Species.RUKKA, "Holds the oil it spits alight."),
        Material("Ember Plume", 3, Species.RUKKA, "A rare crest feather that glows like a coal."),
        // Ursak, the fanged beast
        Material("Ursak Fur", 1, Species.URSAK, "Thick white fur, cold even in the sun."),
        Material("Ursak Pelt", 1, Species.URSAK, "A heavy strip of hide."),
        Material("Ursak Claw", 2, Species.URSAK, "A hooked claw, broken from a forelimb."),
        Material("Ursak Fang", 2, Species.URSAK, "A tusk-like fang, broken from its jaw."),
        Material("Frost Sac", 2, Species.URSAK, "Breathes out a chill when squeezed."),
        Material("Frost Pearl", 3, Species.URSAK, "A rare pearl of ice that never melts."),
        // Vorrun, the pale thunder
        Material("Pale Hide", 1, Species.VORRUN, "Soft, rubbery, pale hide."),
        Material("Rubbery Skin", 1, Species.VORRUN, "Stretches to twice its length and snaps back."),
        Material("Pale Webbing", 2, Species.VORRUN, "Wing membrane, faintly veined."),
        Material("Vorrun Fang", 2, Species.VORRUN, "A long tooth from its mouth. Broken from its head."),
        Material("Thunder Sac", 2, Species.VORRUN, "Still crackles now and then."),
        Material("Vorrun Tail", 2, Species.VORRUN, "Its thick, blunt tail."),
        Material("Pale Tail Pad", 2, Species.VORRUN, "The ridged pad from the end of its tail."),
        Material("Storm Pearl", 3, Species.VORRUN, "A rare pearl with a storm trapped inside."),
        // Bramok, the brute wyvern
        Material("Bramok Hide", 1, Species.BRAMOK, "Hide caked with dried mud."),
        Material("Bramok Shell", 1, Species.BRAMOK, "A thick plate of shell."),
        Material("Bramok Tusk", 2, Species.BRAMOK, "A great tusk from its battering head."),
        Material("Bramok Club", 2, Species.BRAMOK, "The stony club from the end of its tail."),
        Material("Bramok Plate", 2, Species.BRAMOK, "Armour plate from its back, hard as rock."),
        Material("Heartstone", 3, Species.BRAMOK, "A rare stone grown inside it over many years."),
        // Kaelos, the sky flame
        Material("Kaelos Scale", 1, Species.KAELOS, "Red scales, edged with gold."),
        Material("Kaelos Shell", 1, Species.KAELOS, "A hard, heat-proof plate."),
        Material("Kaelos Webbing", 2, Species.KAELOS, "Great wing membrane, tough as leather."),
        Material("Kaelos Crest", 2, Species.KAELOS, "A horned crest, broken from its head."),
        Material("Kaelos Tail", 2, Species.KAELOS, "Its long, spiked tail."),
        Material("Inferno Sac", 2, Species.KAELOS, "The source of its fire. Handle with care."),
        Material("Kaelos Plate", 3, Species.KAELOS, "A rare, flawless plate of shell."),
        Material("Sky Ruby", 3, Species.KAELOS, "A rare gem formed in its body over a lifetime."),
        // The small creatures
        Material("Raw Meat", 1, SMALL, "A good cut from a Mossback. For the grill."),
        Material("Mossback Hide", 1, SMALL, "Tough hide, still green with moss."),
        Material("Mossback Horn", 2, SMALL, "A curling horn, heavy as stone."),
        Material("Snapjaw Scale", 1, SMALL, "Small teal scales with an orange edge."),
        Material("Snapjaw Tail", 1, SMALL, "Lean and tasty, they say, grilled."),
        Material("Snapjaw Fang", 2, SMALL, "A sharp little fang."),
        Material("Rimehopper Fur", 1, SMALL, "Soft white fur that keeps out any cold."),
        Material("Rimehopper Fat", 1, SMALL, "Rich fat that keeps a hunter going in the snow."),
        Material("Cinder Scale", 1, SMALL, "Black scale, warm from the fire beneath it."),
        Material("Cinder Gland", 2, SMALL, "Hot to hold. Makes a fiery pepper."),
    )
    /** The [Material.monster] of what comes from the small creatures. */
    const val SMALL = -2

    /** Each monster's weapons: the word for it, its element and strength, the materials (common, common, uncommon, uncommon, rare). */
    private class Line(val monster: Int, val word: String, val element: Int, val elem1: Int, val elem2: Int, val attack: Int, val rarity: Int,
                       val c1: String, val c2: String, val u1: String, val u2: String, val rare: String, val blade: Int, val trim: Int)

    private val LINES = listOf(
        Line(Species.RUKKA, "Emberbeak", FIRE, 14, 22, 118, 2, "Rukka Scale", "Rukka Shell", "Rukka Ear", "Flame Sac", "Ember Plume", 0xE8B090, 0xD86A4A),
        Line(Species.URSAK, "Frostpaw", ICE, 18, 27, 130, 3, "Ursak Fur", "Ursak Pelt", "Ursak Claw", "Frost Sac", "Frost Pearl", 0xD8F0FF, 0x7AB8E8),
        Line(Species.VORRUN, "Palethunder", THUNDER, 20, 30, 138, 3, "Pale Hide", "Rubbery Skin", "Vorrun Fang", "Thunder Sac", "Storm Pearl", 0xF0E6E2, 0x9AC8F0),
        Line(Species.BRAMOK, "Stoneram", NONE, 0, 0, 158, 4, "Bramok Hide", "Bramok Shell", "Bramok Tusk", "Bramok Plate", "Heartstone", 0xB8A890, 0x8A6A4A),
        Line(Species.KAELOS, "Skyflame", FIRE, 26, 36, 165, 5, "Kaelos Scale", "Kaelos Shell", "Kaelos Crest", "Inferno Sac", "Sky Ruby", 0xF0C8A0, 0xE04A2A),
    )
    private val NOUN = arrayOf("Longblade", "Sword", "Greatblade", "Twinblades", "Maul", "Warhorn", "Lance", "Cannonlance",
        "Shiftaxe", "Bulwark", "Vaultstaff", "Bow", "Repeater", "Arbalest")
    private val TYPE_ID = arrayOf("ls", "sns", "gs", "db", "hm", "horn", "lance", "cl", "sa", "bb", "vs", "bow", "lxb", "hxb")

    /** One starter of each type, free from the start. */
    val STARTERS: List<WeaponDef> = listOf(
        WeaponDef("iron_ls", LONG_SWORD, "Iron Longblade", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_sns", SWORD_SHIELD, "Hunter's Sword", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_gs", GREAT_SWORD, "Iron Greatblade", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_db", DUAL_BLADES, "Twin Daggers", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_hm", HAMMER, "Iron Maul", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_horn", WAR_HORN, "Bone Warhorn", 100, NONE, 0, 1, -1, emptyList(), blade = 0xE6DCC8, trim = 0x8A6A4A),
        WeaponDef("iron_lance", LANCE, "Iron Lance", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_cl", CANNON_LANCE, "Iron Cannonlance", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_sa", SHIFT_AXE, "Iron Shiftaxe", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_bb", BULWARK, "Iron Bulwark", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_vs", VAULT_STAFF, "Iron Vaultstaff", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_bow", BOW, "Hunter's Bow", 100, NONE, 0, 1, -1, emptyList(), blade = 0xB89A6A, trim = 0x6A4A2A),
        WeaponDef("iron_lxb", LIGHT_XBOW, "Iron Repeater", 100, NONE, 0, 1, -1, emptyList()),
        WeaponDef("iron_hxb", HEAVY_XBOW, "Iron Arbalest", 100, NONE, 0, 1, -1, emptyList()),
    )

    val WEAPONS: List<WeaponDef> = run {
        val out = ArrayList<WeaponDef>(STARTERS)
        for (l in LINES) for (t in 0 until TYPES) {
            // Each type asks for a slightly different mix (the heavy ones want more shell, the light ones more of the soft parts)
            val heavy = t == GREAT_SWORD || t == HAMMER || t == LANCE || t == CANNON_LANCE || t == HEAVY_XBOW
            val light = t == DUAL_BLADES || t == BOW || t == VAULT_STAFF || t == LIGHT_XBOW
            val c1 = if (heavy) 4 else 3; val c2 = if (light) 3 else 2
            val id1 = "${TYPE_ID[t]}_${l.monster}_1"
            out.add(WeaponDef(id1, t, "${l.word} ${NOUN[t]}", l.attack, l.element, l.elem1, l.rarity, l.monster,
                listOf(l.c1 to c1, l.c2 to c2, l.u1 to 1, l.u2 to 1), null, l.blade, l.trim))
            out.add(WeaponDef("${TYPE_ID[t]}_${l.monster}_2", t, "True ${l.word} ${NOUN[t]}", l.attack + 25, l.element, l.elem2, l.rarity + 1, l.monster,
                listOf(l.rare to 1, l.u1 to 2, l.u2 to 2, l.c1 to 3), id1, l.blade, l.trim))
        }
        out
    }

    fun weapon(id: String?): WeaponDef = WEAPONS.firstOrNull { it.id == id } ?: STARTERS[0]
    fun material(name: String): Material? = MATERIALS.firstOrNull { it.name == name }
    fun rarity(name: String): Int = material(name)?.rarity ?: 1
    fun starterOf(type: Int): WeaponDef = STARTERS[type]
}
