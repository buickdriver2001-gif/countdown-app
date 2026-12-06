package com.wildmark.app

/** What the touch overlay shows, copied from the hunt once a frame (so the two threads never share lists). */
class HudState {
    var mode = 0; var result = 0; var resultT = 0f
    var hp = 0f; var red = 0f; var stamina = 0f; var spirit = 0f; var level = 0; var potions = 0; var shocked = false
    var faints = 0; var questT = 0f; var introCard = -1f; var carve = 0
    var enraged = false; var tired = false; var limping = false; var sleeping = false; var dead = false
    var lockX = 0f; var lockY = 0f; var lockVisible = false; var locked = false
    var lockPart = -1; var lockWeak = false; var lockSince = 9f
    /** What ATTACK and SPIRIT would do next (a cut's number, -1 nothing in particular), for the buttons' hints. */
    var atkHint = -1; var spHint = -1
    var dodgeFlash = 0f
    var hurtFlash = 0f; var counterFlash = 0f; var flash = 0f
    var drawn = false; var state = HState.IDLE; var noticed = false
    val numX = FloatArray(24); val numY = FloatArray(24); val numV = IntArray(24); val numWeak = BooleanArray(24); val numT = FloatArray(24)
    var numN = 0
    val notes = arrayOfNulls<String>(4); val noteColor = IntArray(4); val noteT = FloatArray(4)
    var noteN = 0
    var rewards: List<String> = emptyList()
    var maxHp = Hunter.MAX_HP; var maxStamina = Hunter.MAX_STAMINA
    /** The monster's name and title (for its roar card), and the name of the part locked on. */
    var monName = ""; var monTitle = ""; var monColor = 0; var lockName = ""
    /** Hunter's ailments: burning, frozen, poisoned (seconds left). */
    var burn = 0f; var frost = 0f; var poison = 0f
    /** Standing by the tent in camp during a hunt (the TENT button shows). */
    var nearTent = false
    /**
     * For the map and the minimap: the hunter (where, which way it faces, which way the camera looks, the area it's
     * in), and each monster in the land (where, which kind, the quest's or not, and what it's doing: one of the
     * BEAST_* values).
     */
    var hunterX = 0f; var hunterZ = 0f; var hunterYaw = 0f; var camYaw = 0f; var area = 0
    var beastN = 0
    /**
     * Carving: how many carves are left on what's in reach, how far through the carve under way (0 → 1), and the
     * marker over the nearest body still to carve (on screen at [carveMX], [carveMY], [carveDist] metres off).
     */
    var carveLeft = 0; var carveT = -1f
    var carveMark = false; var carveMX = 0f; var carveMY = 0f; var carveDist = 0f
    /** The meal's boosts still going: which (Economy.B_*), and how much of each is left (1 → 0). */
    var buffN = 0
    val buffKind = IntArray(MAX_BUFFS); val buffFrac = FloatArray(MAX_BUFFS)
    /** Grappling line charges ready (fractional while one refills). */
    var grapples = 0f
    val beastX = FloatArray(MAX_BEASTS); val beastZ = FloatArray(MAX_BEASTS); val beastYaw = FloatArray(MAX_BEASTS)
    val beastKind = IntArray(MAX_BEASTS); val beastTarget = BooleanArray(MAX_BEASTS); val beastDoing = IntArray(MAX_BEASTS)
    val beastName = arrayOfNulls<String>(MAX_BEASTS)
    /**
     * Weapons other than the long sword: the words on the three buttons (null: the long sword's own hints), and the
     * weapon's gauge (a bar, -1 for none), pips (shells, phials, ammo, songs), a tag (FURY, AMPED...), the war horn's notes.
     */
    var atkName: String? = null; var spName: String? = null; var thirdName: String? = null
    var gaugeName = ""; var gauge = -1f; var gaugeColor = 0
    var pips = 0; var pipMax = 0; var pipColor = 0
    var tag = ""; var tagColor = 0
    var hornN = 0; val hornNotes = IntArray(3)
    /** The weapon type in hand (the hunt's buttons' pictures follow it). */
    var weaponType = 0
    companion object {
        const val MAX_BEASTS = 4
        const val MAX_BUFFS = 10
        const val BEAST_ROAMING = 0; const val BEAST_FIGHTING = 1; const val BEAST_LIMPING = 2; const val BEAST_SLEEPING = 3; const val BEAST_DEAD = 4
    }
}
