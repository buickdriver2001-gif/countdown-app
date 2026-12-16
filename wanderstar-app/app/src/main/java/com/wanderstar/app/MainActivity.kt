package com.wanderstar.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10

/**
 * Wanderstar: the screen (the game drawn by OpenGL ES 3, the controls over it), the menus, the galaxy map, and
 * keeping your place between visits.
 */
class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var glView: GLSurfaceView
    private lateinit var hud: HudView
    private lateinit var map: MapView
    private lateinit var root: FrameLayout
    private val loop = Loop()
    private val sound = Sound()
    private var d = 1f

    // Menus (one shown at a time over the game)
    private var shown: View? = null
    private lateinit var pausePanel: FrameLayout
    private lateinit var settingsPanel: FrameLayout
    private lateinit var testPanel: FrameLayout
    private lateinit var howPanel: FrameLayout
    private lateinit var shipsPanel: FrameLayout
    private lateinit var stationPanel: FrameLayout
    private lateinit var stationCol: LinearLayout
    private lateinit var discoveriesPanel: FrameLayout
    private lateinit var discoveriesCol: LinearLayout
    private lateinit var menuPanel: FrameLayout
    private lateinit var togetherPanel: FrameLayout
    private lateinit var tradePanel: FrameLayout
    private lateinit var tradeCol: LinearLayout
    private lateinit var tradeHead: TextView
    private lateinit var tradeNote: TextView
    private var tradeSig = ""
    private lateinit var roomStatus: TextView
    private lateinit var meetStatus: TextView
    private lateinit var roomCode: TextView
    private lateinit var tradeSignal: TextView
    private lateinit var pilotName: EditText
    private lateinit var joinCode: EditText
    private lateinit var menuContinue: TextView
    private lateinit var menuWhere: TextView
    /** The main menu's up (the game waits behind it). */
    @Volatile private var atMenu = true
    private var hadSave = false
    private val shipButtons = ArrayList<TextView>()
    @Volatile private var paused = false

    // Settings
    private var quality = 3          // 0 smooth .. 2 sharp, 3 ultra
    private var invert = false
    private var lookSpeed = 1
    private var soundOn = true
    private var steer = 1            // 0 gentle .. 2 sharp
    private var stick = 1            // 0 small .. 2 large
    private var autoChase = true
    private var autoPilot = true
    /** The flying camera: free look (true) or the chase camera. */
    private var freeLook = false
    private var units = 0            // 0 imperial (mph, feet, miles), 1 metric (m/s, metres, km)
    private var stickSide = 0        // 0 stick on the left, 1 on the right
    private var btnSize = 1          // 0 small, 1 normal, 2 large
    private var musicLvl = 0         // 0 on, 1 quiet, 2 off
    private var heardPulse = false
    private var heardSuper = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        d = resources.displayMetrics.density
        prefs = getSharedPreferences("wanderstar", Context.MODE_PRIVATE)
        hadSave = prefs.contains("game")
        // Start painting what can be painted ahead (off the drawing thread)
        Textures.prepare()
        quality = prefs.getInt("quality", 2).coerceIn(0, 3)
        invert = prefs.getBoolean("invert", false)
        lookSpeed = prefs.getInt("look", 1).coerceIn(0, 2)
        soundOn = prefs.getBoolean("sound", true)
        steer = prefs.getInt("steer", 1).coerceIn(0, 2)
        stick = prefs.getInt("stick", 1).coerceIn(0, 2)
        autoChase = prefs.getBoolean("chase", true)
        autoPilot = prefs.getBoolean("autopilot", true)
        freeLook = prefs.getBoolean("freeLook", false)
        // (imperial in the United States and the few others that use it, metric everywhere else, until chosen)
        units = prefs.getInt("units", if (java.util.Locale.getDefault().country in setOf("US", "LR", "MM")) 0 else 1).coerceIn(0, 1)
        stickSide = prefs.getInt("stickSide", 0).coerceIn(0, 1)
        btnSize = prefs.getInt("btnSize", 1).coerceIn(0, 2)
        musicLvl = prefs.getInt("music", 0).coerceIn(0, 2)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        root = FrameLayout(this)
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            setEGLConfigChooser(Es3ConfigChooser())
            preserveEGLContextOnPause = true
            setRenderer(loop)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        root.addView(glView, FrameLayout.LayoutParams(-1, -1))
        hud = HudView(this, loop.input) { action(it) }
        sound.loadSamples(this)
        applySettings()
        hud.loadLayout(prefs.getString("layout", "") ?: "")
        // (no buttons until the main menu's up and you've chosen to play)
        hud.hidden = true
        root.addView(hud, FrameLayout.LayoutParams(-1, -1))
        map = MapView(this, { jumpTo(it) }, { closeMap() }, { setCourse(it) }, { sys, nav -> planetCourse(sys, nav) }, { prefer -> seekLeviathan(prefer) }).apply { visibility = View.GONE }
        root.addView(map, FrameLayout.LayoutParams(-1, -1))
        pausePanel = buildPause()
        settingsPanel = buildSettings()
        testPanel = buildTest()
        howPanel = buildHow()
        shipsPanel = buildShips()
        // (see-through, on a card: the hangar shows round it when docked)
        stationPanel = panel(see = true) { col -> stationCol = col }
        discoveriesPanel = panel { col -> discoveriesCol = col }
        menuPanel = buildMenu()
        togetherPanel = buildTogether()
        tradePanel = buildTrade()
        for (p in listOf(pausePanel, settingsPanel, howPanel, shipsPanel, stationPanel, discoveriesPanel, menuPanel, testPanel, togetherPanel, tradePanel)) root.addView(p, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        hideBars()
        LaunchFade.attach(this, "WANDERSTAR") { loop.ready }
    }

    // ---- Buttons on the HUD ----

    private fun action(id: String) {
        val inp = loop.input
        sound.sample("click", 0.5f)
        when (id) {
            "pulse" -> inp.pulse = true
            "land" -> inp.land = true
            "takeoff" -> inp.takeOff = true
            "exit" -> inp.exit = true
            "eva" -> inp.exit = true
            "board" -> inp.board = true
            "place" -> inp.usePlace = true
            "swap" -> inp.swap = true
            "missile" -> inp.missile = true
            "lock" -> inp.lockBtn = true
            "scan" -> inp.scan = true
            "cab" -> inp.cab = true
            "superpulse" -> inp.superPulse = true
            "refuel" -> inp.refuel = true
            "dock" -> inp.dock = true
            "undock" -> inp.undock = true
            "cvdock" -> inp.cvDock = true
            "cvlaunch" -> inp.cvLaunch = true
            "cvcall" -> inp.cvCall = true
            "trade" -> openTrade()
            "mystery" -> loop.game?.scanMystery()
            "station" -> openStation()
            "map" -> openMap()
            "pause" -> pauseGame()
            "cam" -> {
                freeLook = !freeLook
                inp.freeLook = freeLook
                prefs.edit().putBoolean("freeLook", freeLook).apply()
                hud.message(if (freeLook) "Free look: drag to look around, and the view stays where you leave it" else "Chase camera: the view swings back behind the ship")
            }
            else -> when {
                id.startsWith("nav:") -> inp.nav = id.substring(4).toIntOrNull() ?: -1
                id.startsWith("lock:") -> inp.lockPick = id.substring(5).toIntOrNull() ?: -1
            }
        }
    }

    // ---- The galaxy map ----

    private fun openMap() {
        if (loop.game == null) return
        hud.releaseAll()
        paused = true
        val s = hud.state
        val (sys, reason, seen) = synchronized(s) { Triple(s.system, s.warpBlocked, s.visited) }
        map.range = loop.game?.jumpRange ?: Galaxy.JUMP_RANGE
        map.goals = loop.game?.goalSystems() ?: emptySet()
        map.course = loop.game?.course ?: -1
        map.galaxy = Galaxy.index
        map.galaxiesSeen = loop.game?.galaxiesSeen?.toSet() ?: setOf(0)
        map.galaxyCourse = loop.game?.galaxyCourse ?: -1
        map.mysterySys = loop.game?.mysterySystem() ?: -1
        map.nav = loop.game?.nav ?: -1
        map.aimSystem = loop.game?.aimSystem ?: -1
        map.aimNav = loop.game?.aimNav ?: -1
        loop.game?.let { g ->
            val p = if (g.mode == Game.Mode.WALK) g.walkPos else g.pos
            map.shipX = p.x; map.shipY = p.y; map.shipZ = p.z
            map.stationX = g.scene.stationPos.x
            map.stationY = g.scene.stationPos.y
            map.stationZ = g.scene.stationPos.z
            map.stationName = g.scene.stationName
        }
        map.cruiseSeconds = { ly -> loop.game?.cruiseSeconds(ly) ?: 10.0 }
        map.cruiseFuel = { ly -> loop.game?.cruiseFuel(ly) ?: 0.0 }
        map.open(sys, seen, reason.isEmpty(), reason)
        map.visibility = View.VISIBLE
        hud.hidden = true
    }

    private fun closeMap() {
        map.visibility = View.GONE
        hud.hidden = false
        paused = false
    }

    /** A course chosen on the map (-2 clears it): the game takes it from here. */
    private fun setCourse(target: Int) {
        loop.input.course = target
        if (target >= 0 || target <= -1000) closeMap()
    }

    /** A world picked on the system chart. In this system the ship tracks it; in another, the course is that system and the world is tracked on arrival. -2 clears. */
    private fun planetCourse(system: Int, nav: Int) {
        val g = loop.game ?: return
        if (nav == -2) {
            if (system == g.system) loop.input.nav = -2 else { g.clearAim(); loop.input.course = -2 }
            return
        }
        if (system == g.system) loop.input.nav = nav else { g.aimAt(system, nav); loop.input.course = system }
        closeMap()
    }

    /** The map's FIND LEVIATHAN button. Closes the chart and points the ship at one. */
    private fun seekLeviathan(prefer: Int) {
        val g = loop.game ?: return
        val msg = g.seekLeviathan(prefer)
        closeMap()
        toast(msg)
    }

    private fun jumpTo(target: Int) {
        closeMap()
        loop.input.warpTo = target
    }

    // ---- Pause and the other menus ----

    private fun pauseGame() {
        hud.releaseAll()
        paused = true
        show(pausePanel)
    }

    private fun resume() {
        show(null)
        paused = false
    }

    private fun show(p: View?) {
        if (p != null && hud.editing) { hud.stopEditing(); saveLayout() }
        if (p === shipsPanel) markShips(loop.game?.design ?: 0)
        if (p === stationPanel) fillStation()
        if (p === menuPanel) fillMenu()
        if (p === discoveriesPanel) fillDiscoveries()
        if (p === togetherPanel) { paintRoom(); togetherPanel.post(roomTick) }
        if (p === tradePanel) { tradeSig = ""; fillTrade(); tradePanel.post(tradeTick) }
        for (v in listOf(pausePanel, settingsPanel, howPanel, shipsPanel, stationPanel, discoveriesPanel, menuPanel, testPanel, togetherPanel, tradePanel)) v.visibility = if (v === p) View.VISIBLE else View.GONE
        shown = p
        hud.hidden = p != null
    }

    private fun buildPause() = panel { col ->
        col.addView(heading("Paused"))
        col.addView(button("Carry on", true) { resume() })
        col.addView(button("Discoveries") { show(discoveriesPanel) })
        col.addView(button("Galaxy map") { show(null); openMap() })
        col.addView(button("Play together") { show(togetherPanel) })
        col.addView(button("Missions & cargo") { show(stationPanel) })
        col.addView(button("Ships") { show(shipsPanel) })
        col.addView(button("How to play") { show(howPanel) })
        col.addView(button("Settings") { show(settingsPanel) })
        if (BuildConfig.TESTER) col.addView(button("Test tools") { show(testPanel) })
        col.addView(button("Main menu") { saveNow(); openMenu() })
        if (HubLink.installed(this)) col.addView(button("Return to NEXUS") { saveNow(); HubLink.open(this) })
    }

    private val roomTick: Runnable = object : Runnable {
        override fun run() {
            if (shown === togetherPanel) {
                paintRoom()
                togetherPanel.postDelayed(this, 400)
            }
        }
    }

    private val tradeTick: Runnable = object : Runnable {
        override fun run() {
            if (shown === tradePanel) {
                fillTrade()
                tradePanel.postDelayed(this, 700)
            }
        }
    }

    private fun openTrade() {
        val g = loop.game ?: return
        if (g.tradePartner() == null) {
            hud.message("Get within about half a kilometre of the other pilot. If they are asking, their marker says WANTS TO TRADE.")
            return
        }
        hud.releaseAll()
        paused = true
        show(tradePanel)
    }

    private fun buildTrade() = panel { col ->
        tradeHead = heading("TRADING")
        col.addView(tradeHead)
        tradeNote = note("Meet within half a kilometre. GIVE is free. SELL puts one item up for a price. They have to tap BUY.")
        col.addView(tradeNote)
        tradeCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tradeCol)
        col.addView(button("Close") { show(null); paused = false })
    }

    private fun fillTrade() {
        val g = loop.game
        val menu = g?.tradeMenu()
        if (g == null || menu == null) {
            tradeHead.text = "NOBODY CLOSE ENOUGH"
            tradeNote.text = "Fly to within about half a kilometre of the other pilot, then open TRADE again."
            if (tradeSig != "none") {
                tradeSig = "none"
                tradeCol.removeAllViews()
            }
            return
        }
        tradeHead.text = "TRADING WITH ${menu.partner.uppercase()}"
        tradeNote.text = "You are ${menu.metres} m apart. Your credits: ${menu.myCredits} cr. Their credits: ${menu.theirCredits} cr.\nGIVE hands them one item for free. SELL puts one item up. Nothing moves until they tap BUY, or you tap CANCEL."
        val sig = buildString {
            append(menu.myCredits); append('|'); append(menu.theirCredits); append('|')
            append(menu.selling); append('|'); append(menu.buying); append('|')
            for ((r, n) in menu.mine) append(r).append(':').append(n).append(',')
            append('|')
            for ((r, n) in menu.theirs) append(r).append(':').append(n).append(',')
        }
        if (sig == tradeSig) return
        tradeSig = sig
        tradeCol.removeAllViews()
        tradeCol.addView(section("YOUR HOLD"))
        if (menu.mine.isEmpty()) tradeCol.addView(card("You are not carrying any materials."))
        else for ((res, n) in menu.mine) {
            val name = Trade.RES[res].name
            val price = Trade.sellPrice(g.system, res)
            tradeCol.addView(card("$name  ·  you have $n"))
            tradeCol.addView(chips(listOf("Give 1 free", "Sell 1 for $price cr")) { which ->
                val msg = if (which == 0) g.giveTrade(res) else g.sellTrade(res)
                hud.message(msg)
                tradeSig = ""
                fillTrade()
            })
        }
        tradeCol.addView(section("${menu.partner.uppercase()}'S HOLD"))
        if (menu.theirs.isEmpty()) tradeCol.addView(card("Their hold looks empty. They may still buy what you sell."))
        else {
            val line = menu.theirs.joinToString(", ") { (res, n) -> "${Trade.RES[res].name} × $n" }
            tradeCol.addView(card("They are carrying: $line"))
        }
        tradeCol.addView(section("THE SALE"))
        if (menu.selling.isNotEmpty()) {
            tradeCol.addView(card(menu.selling))
            tradeCol.addView(button("Cancel the sale") {
                hud.message(g.cancelTrade())
                tradeSig = ""
                fillTrade()
            })
        }
        tradeCol.addView(card(menu.buying))
        if (menu.canBuy) {
            tradeCol.addView(button("BUY FOR ${menu.buyPrice} cr", true) {
                hud.message(g.buyTrade())
                tradeSig = ""
                fillTrade()
            })
        }
    }

    private fun buildTogether() = panel { col ->
        col.addView(heading("PLAY TOGETHER"))
        col.addView(note("Up to 3 pilots. One of you hosts, the others join with the code. Open any map: their mark moves on it, live, while you watch."))
        pilotName = field("Your name")
        pilotName.setText(prefs.getString("pilotName", "") ?: "")
        col.addView(pilotName)
        joinCode = field("Room code")
        col.addView(joinCode)
        col.addView(button("Host a room", true) {
            val name = callSign()
            prefs.edit().putString("pilotName", name).apply()
            Room.host(name)
            paintRoom()
        })
        col.addView(button("Join with code") {
            val name = callSign()
            prefs.edit().putString("pilotName", name).apply()
            Room.join(joinCode.text?.toString() ?: "", name)
            paintRoom()
        })
        roomCode = TextView(this).apply {
            text = ""; textSize = 32f; setTextColor(Color.rgb(140, 235, 255)); gravity = Gravity.CENTER
            letterSpacing = 0.28f; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setPadding(0, dp(8f), 0, 0)
        }
        col.addView(roomCode)
        roomStatus = note("")
        roomStatus.gravity = Gravity.CENTER
        col.addView(roomStatus)
        // Spawning together: a meeting point anyone in the room can set, and a button to jump there
        meetStatus = note("")
        meetStatus.gravity = Gravity.CENTER
        col.addView(meetStatus)
        col.addView(button("Meet at my system") {
            val g = loop.game
            if (!Room.linked || g == null || g.system < 0) { hud.message("Host or join a room first"); return@button }
            val gal = g.galaxy
            val name = Galaxy.name(g.system) + if (gal != 0 || Universe.current != 0) " (${Universe.name(gal)})" else ""
            Room.proposeMeet(Universe.current, gal, g.system, name)
            paintRoom()
        })
        col.addView(button("Meet at the star on my course") {
            val g = loop.game
            if (!Room.linked || g == null) { hud.message("Host or join a room first"); return@button }
            val c = g.course
            if (c < 0) { hud.message("Set a course to a star on the map first"); return@button }
            val gal = g.galaxy
            val name = Galaxy.name(c) + if (gal != 0 || Universe.current != 0) " (${Universe.name(gal)})" else ""
            Room.proposeMeet(Universe.current, gal, c, name)
            paintRoom()
        })
        col.addView(button("Meet at Sol (where everyone starts)") {
            if (!Room.linked) { hud.message("Host or join a room first"); return@button }
            Room.proposeMeet(0, 0, RealSky.SOL, "Sol")
            paintRoom()
        })
        col.addView(button("Go to the meeting point", true) {
            val m = Room.meeting()
            if (!Room.linked || m == null) { hud.message("No meeting point yet: set one above, or wait for a friend to"); return@button }
            loop.input.meetTo = intArrayOf(m.universe, m.galaxy, m.system)
            // (back to the game, to see the jump)
            resume()
        })
        col.addView(button("Leave the room") { Room.leave(); paintRoom() })
        tradeSignal = button("Trade signal: OFF") {
            val on = !Room.wantTrade
            loop.game?.setTradeSignal(on) ?: Room.setWant(on)
            paintRoom()
            hud.message(if (on) "Trade signal on. Their screen shows WANTS TO TRADE." else "Trade signal off.")
        }
        col.addView(tradeSignal)
        col.addView(note("I WANT TO TRADE puts a marker on the other pilots that says WANTS TO TRADE. Fly to within about half a kilometre. A TRADE button appears. In the trade screen, GIVE is free and SELL waits until they tap BUY."))
        col.addView(button("Back") { show(pausePanel) })
    }

    private fun callSign(): String {
        val n = pilotName.text?.toString()?.trim().orEmpty()
        return n.ifBlank { "Pilot" }
    }

    private fun paintRoom() {
        if (!::roomStatus.isInitialized) return
        val linked = Room.linked
        roomCode.text = if (linked || Room.code.length == 4) Room.code else ""
        val who = if (linked) Room.pilots().joinToString("\n") { "● ${it.name}" } else ""
        roomStatus.text = Room.status + if (who.isEmpty()) "" else "\n$who"
        val m = if (linked) Room.meeting() else null
        if (::meetStatus.isInitialized) meetStatus.text = when {
            !linked -> "In a room, you can pick a system to meet in, and jump there together."
            m == null -> "Meeting point: none yet. Set one, and everyone in the room can jump to it."
            else -> "Meeting point: ${m.name}, set by ${m.by}"
        }
        paintTradeSignal()
    }

    /** The trade button itself says whether the signal is on. */
    private fun paintTradeSignal() {
        if (!::tradeSignal.isInitialized) return
        val on = Room.wantTrade
        tradeSignal.text = if (on) "Trade signal: ON" else "Trade signal: OFF"
        (tradeSignal.background as? CutDrawable)?.setColor(
            if (on) Color.argb(220, 30, 120, 170) else Color.argb(170, 8, 20, 38))
    }

    private fun field(hint: String) = EditText(this).apply {
        this.hint = hint
        setHintTextColor(Color.argb(120, 180, 210, 230))
        setTextColor(Color.WHITE)
        textSize = 16f
        isSingleLine = true
        setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        background = CutDrawable(Color.argb(170, 8, 20, 38), Color.argb(150, 110, 228, 255), 9 * d, 1.3f * d)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(5f), 0, dp(5f)) }
    }

    private lateinit var qualityRow: LinearLayout
    private lateinit var invertRow: LinearLayout
    private lateinit var lookRow: LinearLayout
    private lateinit var steerRow: LinearLayout
    private lateinit var stickRow: LinearLayout
    private lateinit var pilotRow: LinearLayout
    private lateinit var chaseRow: LinearLayout
    private lateinit var unitsRow: LinearLayout
    private lateinit var soundRow: LinearLayout
    private lateinit var sideRow: LinearLayout
    private lateinit var sizeRow: LinearLayout
    private lateinit var musicRow: LinearLayout

    private fun buildSettings() = panel { col ->
        col.addView(heading("Settings"))
        col.addView(section("GRAPHICS"))
        qualityRow = chips(listOf("Smooth", "Balanced", "Sharp", "Ultra")) { quality = it; saveSettings() }
        col.addView(qualityRow)
        col.addView(note("Ultra: real sun shadows, smoothed edges, the sky and clouds mirrored in the ship and the sea, the finest ground and plants further out, the most detailed 3D clouds. Sharp has the shadows and reflections with a little less detail. Balanced and Smooth keep the 3D clouds, simpler. Balanced and Smooth run best on older phones (and use less battery). The game also eases off its resolution on its own if your phone can't keep up."))
        col.addView(section("STEERING"))
        col.addView(note("Pitch: which way to push the left stick to point the nose up."))
        invertRow = chips(listOf("Push up to climb", "Pull down to climb")) { invert = it == 1; saveSettings() }
        col.addView(invertRow)
        col.addView(note("Turning speed: how sharply the ship turns for the same push of the stick."))
        steerRow = chips(listOf("Gentle", "Normal", "Sharp")) { steer = it; saveSettings() }
        col.addView(steerRow)
        col.addView(note("Thumbstick size: how far your thumb moves for a full turn. Smaller is quicker, larger is finer."))
        stickRow = chips(listOf("Small", "Normal", "Large")) { stick = it; saveSettings() }
        col.addView(stickRow)
        col.addView(section("BUTTON LAYOUT"))
        col.addView(note("Move the on-screen buttons wherever suits your thumbs: drag them about, then tap DONE."))
        col.addView(button("Arrange buttons") { arrangeButtons() })
        col.addView(note("Which side the stick is on (the buttons go to the other side)."))
        sideRow = chips(listOf("Stick on left", "Stick on right")) { stickSide = it; saveSettings() }
        col.addView(sideRow)
        col.addView(note("Button size."))
        sizeRow = chips(listOf("Small", "Normal", "Large")) { btnSize = it; saveSettings() }
        col.addView(sizeRow)
        col.addView(section("FLYING HELP"))
        col.addView(note("Pulse autopilot: tap a planet's or the station's marker to make it your target; with the pulse drive on, the ship steers itself there (any push on the stick takes over)."))
        pilotRow = chips(listOf("On", "Off")) { autoPilot = it == 0; saveSettings() }
        col.addView(pilotRow)
        col.addView(note("Chase locked pirates: when you're locked on (tap a pirate to pick one), the ship turns and keeps pace after it while you leave the stick alone."))
        chaseRow = chips(listOf("On", "Off")) { autoChase = it == 0; saveSettings() }
        col.addView(chaseRow)
        col.addView(section("UNITS"))
        col.addView(note("How speeds, heights and distances are shown."))
        unitsRow = chips(listOf("Imperial (mph, feet, miles)", "Metric (m/s, metres, km)")) { units = it; saveSettings() }
        col.addView(unitsRow)
        col.addView(section("LOOKING ROUND"))
        col.addView(note("How fast the view turns when you drag on the right side of the screen."))
        lookRow = chips(listOf("Slow", "Normal", "Fast")) { lookSpeed = it; saveSettings() }
        col.addView(lookRow)
        col.addView(section("SOUND EFFECTS"))
        soundRow = chips(listOf("On", "Off")) { soundOn = it == 0; saveSettings() }
        col.addView(soundRow)
        col.addView(section("MUSIC"))
        col.addView(note("On, quiet, or off by itself. A different free track plays on a world, in space, and in a chase."))
        musicRow = chips(listOf("On", "Quiet", "Off")) { musicLvl = it; saveSettings() }
        col.addView(musicRow)
        col.addView(button("Back") { show(home()) })
        refreshChips()
    }

    private fun buildShips() = panel { col ->
        col.addView(heading("Ships"))
        col.addView(note("Switch between ships you own at any time. New ships are bought at trade stations."))
        val pics = intArrayOf(R.drawable.ship_0, R.drawable.ship_1, R.drawable.ship_2, R.drawable.ship_3, R.drawable.ship_4, R.drawable.ship_5)
        for ((k, dz) in ShipModel.DESIGNS.withIndex()) {
            // (a ship without a picture yet is listed without one)
            val pic = pics.getOrNull(k)
            if (pic != null) col.addView(ImageView(this).apply {
                setImageResource(pic); scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply { cornerRadius = 14 * d; setColor(Color.BLACK) }
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(-1, dp(170f)).apply { setMargins(0, dp(12f), 0, 0) }
            })
            fun bar(v: Float) = "■".repeat((v * 5f).toInt().coerceIn(1, 7))
            col.addView(card("${dz.name}  ·  ${dz.role}\n${dz.about}\nSpeed ${bar(dz.speed)}   Turning ${bar(dz.agility)}   Pulse ${bar(dz.pulse)}"))
            val b = button("Fly the ${dz.name}") {
                val g = loop.game ?: return@button
                if (!g.owns(k)) {
                    val why = g.buyShip(k)
                    if (why != null) { toast(why); return@button }
                    toast("The ${dz.name} is yours")
                }
                loop.input.ship = k
                markShips(k)
                resume()
            }
            shipButtons.add(b)
            col.addView(b)
        }
        col.addView(button("Back") { show(pausePanel) })
    }

    private fun markShips(on: Int) {
        val g = loop.game
        for ((k, b) in shipButtons.withIndex()) {
            val have = g?.owns(k) ?: (k == 0)
            b.text = when {
                k == on -> "Flying now"
                have -> "Fly the ${ShipModel.DESIGNS[k].name}"
                else -> "Buy for %,d cr  ·  holds %d".format(Trade.SHIP_PRICE[k], Trade.CARGO[k])
            }
            (b.background as? CutDrawable)?.setColor(if (k == on) Color.argb(220, 30, 120, 170) else Color.argb(170, 8, 20, 38))
        }
    }

    /** Where Back goes from Settings and How to play. */
    private fun home(): View = if (atMenu) menuPanel else pausePanel

    private fun openMenu() {
        hud.releaseAll()
        paused = true
        atMenu = true
        show(menuPanel)
    }

    /** The main menu: the title down the left over the game's own scene, slowly turning. */
    private fun buildMenu(): FrameLayout {
        val frame = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.argb(225, 2, 4, 12), Color.argb(150, 2, 4, 12), Color.argb(0, 2, 4, 12)))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(40f), dp(22f), dp(12f), dp(18f)) }
        col.addView(TextView(this).apply {
            text = "WANDERSTAR"; textSize = 31f; setTextColor(Color.WHITE); letterSpacing = 0.2f; isSingleLine = true
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            setShadowLayer(18f, 0f, 0f, Color.argb(160, 90, 160, 255))
        })
        col.addView(TextView(this).apply {
            text = "Hundreds of galaxies. Every world yours to land on."
            textSize = 13f; setTextColor(Color.argb(200, 200, 220, 245)); letterSpacing = 0.04f
            setPadding(dp(3f), 0, 0, dp(16f))
        })
        menuContinue = button("Continue", true) { atMenu = false; hadSave = true; resume() }
        col.addView(menuContinue)
        menuWhere = note("")
        col.addView(menuWhere)
        col.addView(button("New game") {
            confirm("Start a new game?", "You'll begin again on your first planet with 250 credits. Your discoveries, cargo, ships and missions will be forgotten.", "Start again") {
                loop.newGame = true
                atMenu = false
                hadSave = true
                resume()
            }
        })
        col.addView(button("How to play") { show(howPanel) })
        col.addView(button("Settings") { show(settingsPanel) })
        col.addView(button("Quit") { saveNow(); finishAndRemoveTask() })
        col.addView(TextView(this).apply {
            text = "v" + packageManager.getPackageInfo(packageName, 0).versionName
            textSize = 11f; setTextColor(Color.argb(120, 200, 215, 235)); setPadding(dp(4f), dp(10f), 0, 0)
        })
        val scroll = ScrollView(this).apply {
            isFillViewport = true; isVerticalScrollBarEnabled = false
            addView(FrameLayout(this@MainActivity).apply {
                addView(col, FrameLayout.LayoutParams(dp(360f), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL or Gravity.START))
            })
        }
        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        return frame
    }

    /** Where your game's up to, under Continue. */
    private fun fillMenu() {
        menuContinue.text = if (hadSave) "Continue" else "Start"
        val g = loop.game
        menuWhere.text = if (g == null) "" else {
            val place = g.near?.takeIf { it.altitude(g.pos) < 60_000 }?.spec?.name
            listOfNotNull(place, g.sys.name, "%,d cr".format(g.credits)).joinToString("  ·  ")
        }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun openStation() {
        hud.releaseAll()
        paused = true
        show(stationPanel)
    }

    /** One line of text with small buttons beside it. */
    private fun row(t: String, vararg acts: Pair<String, () -> Unit>) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(3f), 0, dp(3f)) }
        addView(TextView(this@MainActivity).apply {
            text = t; textSize = 14f; setTextColor(Color.rgb(222, 230, 242)); setPadding(dp(8f), 0, dp(6f), 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        for ((label, act) in acts) addView(button(label) { act() }.apply { textSize = 13.5f; setPadding(dp(12f), dp(9f), dp(12f), dp(9f)) },
            LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(4f), 0, 0, 0) })
    }

    /** Which part of the station's screen is showing: 0 sell, 1 buy, 2 missions, 3 ships and upgrades. */
    private var stationTab = 0

    /** A row of tabs; the chosen one lit. */
    private fun tabs(labels: List<String>, on: Int, pick: (Int) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(6f), 0, dp(8f)) }
        for ((i, l) in labels.withIndex()) addView(button(l, i == on) { pick(i) }.apply { textSize = 13.5f; setPadding(dp(4f), dp(10f), dp(4f), dp(10f)) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3f), 0, dp(3f), 0) })
    }

    /** A thin bar showing how full something is. */
    private fun meter(frac: Float, col: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(-1, dp(6f)).apply { setMargins(dp(2f), dp(2f), dp(2f), dp(8f)) }
        setBackgroundColor(Color.argb(90, 110, 228, 255))
        addView(View(this@MainActivity).apply { setBackgroundColor(col) }, LinearLayout.LayoutParams(0, -1, frac.coerceIn(0f, 1f) + 0.0001f))
        addView(View(this@MainActivity), LinearLayout.LayoutParams(0, -1, (1f - frac).coerceIn(0f, 1f) + 0.0001f))
    }

    private fun missionKind(m: Trade.Mission) = when (m.kind) {
        Trade.Mission.GATHER -> "DELIVERY"
        Trade.Mission.SURVEY -> "SURVEY"
        Trade.Mission.HUNT -> "HUNT"
        else -> "PARCEL"
    }

    /** The station's screen when docked (sell, buy, missions, ships); otherwise your cargo and missions. */
    private fun fillStation() {
        val g = loop.game ?: return
        val shop = g.shop()
        val col = stationCol
        col.removeAllViews()
        val refresh = { fillStation() }
        val used = shop.cargo.sum()
        col.addView(heading(if (shop.docked) Trade.stationName(shop.sys) else "Cargo & missions"))
        col.addView(card("Credits:  ${"%,d".format(shop.credits)}\nCargo hold:  $used of ${shop.capacity} spaces used"))
        col.addView(meter(used / shop.capacity.toFloat(), if (used >= shop.capacity) Color.rgb(255, 120, 90) else Color.rgb(110, 228, 255)))
        // Wanted: pay the pirate clans off here
        val bounty = g.bountyCost()
        if (shop.docked && bounty > 0) {
            col.addView(card("Wanted: ${"★".repeat(maxOf(1, g.combat.stars))}  the pirate clans are after you" + (if (g.combat.stars >= Combat.BS_STARS) ", and a battleship hunts you from system to system." else ".") +
                "\nIt wears off if you keep out of fights for a while (faster while docked), or pay it off now."))
            col.addView(button(if (shop.credits >= bounty) "Clear your record: ${"%,d".format(bounty)} credits" else "Clear your record: ${"%,d".format(bounty)} credits (not enough)", shop.credits >= bounty) {
                if (g.payBounty()) { toast("Record cleared: no longer wanted"); refresh() } else toast("Not enough credits")
            })
        }
        val names = if (shop.docked) listOf("Sell", "Buy", "Missions", "Ships") else listOf("Cargo", "Missions")
        if (stationTab >= names.size) stationTab = 0
        col.addView(tabs(names, stationTab) { stationTab = it; refresh() })
        val tab = if (shop.docked) stationTab else (if (stationTab == 1) 2 else 0)
        when (tab) {
            0 -> {
                // Selling (or, away from a station, just what you're carrying)
                val items = shop.cargo.withIndex().filter { it.value > 0 }
                if (items.isEmpty()) col.addView(note("Your cargo hold is empty. On foot, dig with the terrain tool and mine the glowing crystals; shoot down pirates for their loot."))
                else if (shop.docked) {
                    val total = items.sumOf { it.value * Trade.sellPrice(shop.sys, it.index) }
                    col.addView(note("Tap Sell to turn cargo into credits. Prices differ between systems: ▲ means this station pays more than usual, ▼ less."))
                    col.addView(button("Sell everything for ${"%,d".format(total)} credits", true) {
                        var got = 0
                        for ((k, n) in items) got += g.sell(k, n)
                        toast("Sold everything for ${"%,d".format(got)} credits"); refresh()
                    })
                } else col.addView(note("Dock at a trade station to sell. Every system has one near where you arrive."))
                for ((k, n) in items) {
                    val name = Trade.RES[k].name
                    if (shop.docked) {
                        val p = Trade.sellPrice(shop.sys, k)
                        val rate = p / Trade.RES[k].value.toFloat()
                        val tag = when { rate >= 1.15f -> "  ▲ good price"; rate <= 0.85f -> "  ▼ low price"; else -> "" }
                        col.addView(row("$name  ×$n\n$p credits each$tag", "Sell 1" to { g.sell(k, 1); refresh() },
                            "Sell all\n${"%,d".format(p * n)} cr" to { val got = g.sell(k, n); toast("Sold $n $name for ${"%,d".format(got)} credits"); refresh() }))
                    } else col.addView(row("$name  ×$n\nworth about ${Trade.RES[k].value} credits each"))
                }
            }
            1 -> {
                val room = shop.capacity - used
                col.addView(note("Goods sold here, cheaper than usual. Carry them to another system to sell, or use them for delivery missions. Room in your hold: $room."))
                for (k in Trade.forSale(shop.sys)) {
                    val p = Trade.buyPrice(shop.sys, k)
                    val fit = minOf(room, shop.credits / p)
                    col.addView(row("${Trade.RES[k].name}\n$p credits each", "Buy 1" to { g.buy(k, 1)?.let { toast(it) }; refresh() },
                        (if (fit > 0) "Buy $fit\n${"%,d".format(fit * p)} cr" else "Can't\nbuy more") to { if (fit > 0) g.buy(k, fit)?.let { toast(it) }; refresh() }))
                }
            }
            2 -> {
                col.addView(note("Your missions: ${shop.missions.count { it.kind != Trade.Mission.HUNT }} of ${Trade.MAX_MISSIONS}"))
                if (shop.missions.isEmpty()) col.addView(note(if (shop.docked) "None yet. Pick one from the list below." else "None yet. Dock at a trade station to find work."))
                for (m in shop.missions) {
                    val progress = if (m.kind == Trade.Mission.GATHER) "\nYou have ${minOf(shop.cargo[m.res], m.qty)} of ${m.qty}." else ""
                    col.addView(card("${missionKind(m)}  ·  pays ${"%,d".format(m.reward)} credits\n${m.title}\n${m.detail}$progress"))
                    if (m.kind != Trade.Mission.HUNT) col.addView(row("", "Abandon" to { confirm("Abandon this mission?", m.title, "Abandon") { g.abandon(m); refresh() } }))
                }
                if (shop.docked) {
                    col.addView(note("On offer here"))
                    for (m in shop.offers) {
                        col.addView(card("${missionKind(m)}  ·  pays ${"%,d".format(m.reward)} credits\n${m.title}\n${m.detail}"))
                        col.addView(row("", "Take this mission" to { val why = g.accept(m); toast(why ?: "Mission added: ${m.title}"); refresh() }))
                    }
                }
            }
            else -> {
                col.addView(note("Your ship is repaired every time you dock."))
                if (shop.rangeLevel < Trade.RANGE.size - 1) {
                    val next = shop.rangeLevel + 1
                    col.addView(row("Hyperdrive upgrade\nJump range ${Trade.RANGE[shop.rangeLevel].toInt()} → ${Trade.RANGE[next].toInt()} light years",
                        "Buy\n${"%,d".format(Trade.RANGE_PRICE[next])} cr" to { val why = g.buyRange(); toast(why ?: "Hyperdrive upgraded"); refresh() }))
                } else col.addView(note("Your hyperdrive is fully upgraded (${Trade.RANGE.last().toInt()} light years)."))
                col.addView(button("Browse ships for sale") { show(shipsPanel) })
            }
        }
        if (shop.docked) {
            col.addView(button("Undock and fly", true) { loop.input.undock = true; resume() })
            col.addView(button("Stay docked") { resume() })
        } else col.addView(button("Back") { show(pausePanel) })
    }

    /** Worlds, creatures and plants you've uploaded, kept like a discoveries page. */
    private fun fillDiscoveries() {
        val col = discoveriesCol
        col.removeAllViews()
        val g = loop.game
        col.addView(heading("Discoveries"))
        if (g == null) {
            col.addView(note("Nothing uploaded yet."))
            col.addView(button("Back") { show(home()) })
            return
        }
        col.addView(note("${g.discovered.size} worlds  ·  ${g.foundFauna.size} creatures  ·  ${g.foundFlora.size} plants"))
        col.addView(note("A world is logged when you fly down to it. Scan its life, on foot or low over it, and the creatures and plants are uploaded for credits."))
        val lines = g.logbook()
        if (lines.isEmpty()) col.addView(note("None yet. The first world you set down on will be the first entry."))
        else for (line in lines) col.addView(card(line))
        col.addView(button("Back") { show(home()) })
    }

    /** The test build's tools: set things up at once to try them out. Each one closes the menu and carries on. */
    private fun buildTest() = panel { col ->
        col.addView(heading("Test tools"))
        col.addView(note("Only in the test build. Land to line the models up. Pirates and the dust cloud need you flying, away from a station."))
        for ((label, cmd) in listOf(
            "Line up every animal" to "animals", "Line up every plant and rock" to "plants", "Clear the model rows" to "clearmodels",
            "Next planet type" to "worlds", "Fly into a dust cloud" to "dust", "Next weather" to "weather",
            "Pirates attack now" to "pirates", "Wanted +1 star" to "star", "Battleship now (3 stars)" to "battleship",
            "Clear wanted level" to "clear", "+10,000 credits" to "credits", "Unlock every ship" to "ships", "Repair ship" to "repair",
            "Fly out to space" to "space",
            "Go to a leviathan" to "leviathan", "Go to a wormhole" to "wormhole",
            "Empty the fuel tank" to "dry", "Fill the fuel tank" to "fuel", "Go to the Rift (flying)" to "rift")) {
            col.addView(button(label) { loop.input.test = cmd; resume() })
        }
        col.addView(button("Back") { show(home()) })
    }

    private fun buildHow() = panel { col ->
        col.addView(heading("How to play"))
        for (t in HOW) col.addView(card(t))
        col.addView(button("Back") { show(home()) })
    }

    /** The arranging screen: the panels go, the buttons are dragged about; DONE goes back to the settings. */
    private fun arrangeButtons() {
        show(null)
        hud.onEditDone = { saveLayout(); show(settingsPanel) }
        hud.startEditing()
    }

    private fun saveLayout() { prefs.edit().putString("layout", hud.layoutText()).apply() }

    private fun saveSettings() {
        prefs.edit().putInt("quality", quality).putBoolean("invert", invert).putInt("look", lookSpeed).putBoolean("sound", soundOn)
            .putInt("steer", steer).putInt("stick", stick).putBoolean("chase", autoChase).putBoolean("autopilot", autoPilot).putInt("units", units)
            .putInt("stickSide", stickSide).putInt("btnSize", btnSize).putInt("music", musicLvl).apply()
        applySettings()
        refreshChips()
    }

    private fun applySettings() {
        hud.invertPitch = invert
        Units.imperial = units == 0
        hud.stickR = when (stick) { 0 -> 44f; 2 -> 76f; else -> 58f }
        hud.stickRight = stickSide == 1
        hud.buttonScale = when (btnSize) { 0 -> 0.82f; 2 -> 1.2f; else -> 1f }
        loop.input.steer = when (steer) { 0 -> 0.7f; 2 -> 1.35f; else -> 1f }
        loop.input.autoChase = autoChase
        loop.input.autoPilot = autoPilot
        loop.input.freeLook = freeLook
        hud.lookSpeed = when (lookSpeed) { 0 -> 0.6f; 2 -> 1.6f; else -> 1f }
        loop.quality = quality
        sound.on = soundOn
        sound.music.level = when (musicLvl) { 0 -> 1f; 1 -> 0.45f; else -> 0f }
    }

    private fun refreshChips() {
        if (!::qualityRow.isInitialized) return
        mark(qualityRow, quality); mark(invertRow, if (invert) 1 else 0); mark(lookRow, lookSpeed); mark(soundRow, if (soundOn) 0 else 1)
        mark(steerRow, steer); mark(stickRow, stick); mark(pilotRow, if (autoPilot) 0 else 1); mark(chaseRow, if (autoChase) 0 else 1)
        mark(sideRow, stickSide); mark(sizeRow, btnSize); mark(musicRow, musicLvl); mark(unitsRow, units)
    }

    /** A short buzz (when the phone allows it). */
    private fun buzz(ms: Long) {
        try {
            getSystemService(android.os.Vibrator::class.java)?.takeIf { it.hasVibrator() }
                ?.vibrate(android.os.VibrationEffect.createOneShot(ms, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
    }

    // ---- Keeping your place ----

    private fun saveNow() {
        loop.lastSave?.let { persistSave(it) }
    }

    /** The save, from preferences or the file copy. An update keeps both. */
    private fun readSave(): String? {
        val p = prefs.getString("game", null)
        if (!p.isNullOrBlank()) return p
        return readFile("wanderstar-save.txt")
    }

    private fun readBackup(): String? {
        val p = prefs.getString("game.bak", null)
        if (!p.isNullOrBlank()) return p
        return readFile("wanderstar-save.bak")
    }

    private fun readFile(name: String): String? = try {
        val f = java.io.File(filesDir, name)
        if (f.isFile && f.length() > 0) f.readText() else null
    } catch (_: Exception) { null }

    /** Saves made while you play are written here, off the drawing thread, so writing never holds up a frame. */
    private val saveExec = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "save").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }

    /** Writes the save and keeps the previous one, so a bad write cannot erase where you were. */
    @Synchronized private fun persistSave(text: String) {
        if (text.isBlank()) return
        val cur = prefs.getString("game", null)
        val ed = prefs.edit().putString("game", text)
        if (!cur.isNullOrBlank() && cur != text) ed.putString("game.bak", cur)
        ed.commit()
        try {
            val f = java.io.File(filesDir, "wanderstar-save.txt")
            val bak = java.io.File(filesDir, "wanderstar-save.bak")
            if (f.isFile && f.length() > 0) f.copyTo(bak, overwrite = true)
            f.writeText(text)
        } catch (_: Exception) {}
    }

    override fun onPause() {
        super.onPause()
        // Back from another app to the pause menu, not straight into the action
        if (!atMenu && shown == null && map.visibility != View.VISIBLE && loop.game != null) pauseGame()
        saveNow()
        hud.releaseAll()
        sound.stop()
        glView.onPause()
    }

    override fun onResume() {
        super.onResume()
        glView.onResume()
        sound.start()
        hideBars()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            hud.editing -> { hud.stopEditing(); saveLayout(); show(settingsPanel) }
            map.visibility == View.VISIBLE -> closeMap()
            atMenu && shown == null -> {}
            shown === pausePanel -> resume()
            shown === stationPanel && loop.game?.mode == Game.Mode.DOCKED -> resume()
            shown === shipsPanel && loop.game?.mode == Game.Mode.DOCKED -> show(stationPanel)
            shown === menuPanel -> { saveNow(); finish() }
            shown != null -> show(home())
            else -> pauseGame()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun hideBars() {
        if (Build.VERSION.SDK_INT < 30) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            return
        }
        try {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } catch (_: Exception) {}
    }

    /** Out of fuel in space: offer a fuel cab (it can also be called later with the FUEL CAB button). */
    private fun offerCab() {
        val g = loop.game ?: return
        // (whether one can be called was worked out on the game's thread, for the HUD)
        val callable = synchronized(hud.state) { hud.state.cabCall }
        if (isFinishing || atMenu || shown != null || !callable) return
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Out of fuel")
            .setMessage("Your tank's dry. A fuel cab can be alongside in about ten seconds and fill you right up.\n\n" +
                "Price: ${"%,d".format(Game.CAB_PRICE)} cr, paid when the hose connects (you have ${"%,d".format(g.credits)} cr).\n\n" +
                "You can also call one later with the FUEL CAB button.")
            .setPositiveButton("Call a fuel cab") { _, _ -> loop.input.cab = true }
            .setNegativeButton("Not now", null)
            .create().apply { setCanceledOnTouchOutside(false); show() }
    }

    /** Through the Rift: where you are now, how far you've come, and how far is left (or, at the Far Shore, the journey's end). */
    private fun showCrossing() {
        if (isFinishing) return
        val u = Universe.current
        val far = Universe.toFarShore == 0
        val title = if (far) "The Far Shore" else "Welcome to ${Universe.title()}"
        val msg = if (far)
            "You've crossed seven Rifts and come ${Units.ly(Universe.fromHome())} from where you began. Nobody has ever come further.\n\n" +
            "This is the last universe: there's no Rift here, only ${Universe.COUNT} galaxies no one has ever seen. Your ship, credits and cargo came with you. Explore as long as you like."
        else
            "Universe ${u + 1} of ${Universe.UNIVERSES}: ${Units.ly(Universe.fromHome())} from home, with ${Universe.COUNT} new galaxies to explore.\n\n" +
            "Your ship, credits and cargo came through with you. Somewhere out there is this universe's Rift (marked violet on the UNIVERSE map), " +
            "the way on toward the Far Shore, ${Units.ly(Universe.fromHome(Universe.UNIVERSES - 1) - Universe.fromHome())} further."
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setMessage(msg)
            .setPositiveButton(if (far) "Keep exploring" else "Carry on", null)
            .create().apply { setCanceledOnTouchOutside(false); show() }
    }

    private fun confirm(title: String, message: String, yes: String, action: () -> Unit) {
        if (isFinishing) return
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setMessage(message)
            .setPositiveButton(yes) { _, _ -> action() }
            .setNegativeButton("Cancel", null)
            .create().apply { setCanceledOnTouchOutside(false); show() }
    }

    // ---- Building the menus ----

    private fun dp(v: Float) = (v * d).toInt()

    private fun panel(see: Boolean = false, build: (LinearLayout) -> Unit): FrameLayout {
        val frame = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            background = if (see) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.argb(70, 2, 8, 18), Color.argb(110, 3, 6, 14)))
                else GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.argb(215, 2, 8, 18), Color.argb(225, 3, 6, 14)))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (see) {
                setPadding(dp(14f), dp(18f), dp(14f), dp(14f))
                background = GradientDrawable().apply { cornerRadius = dp(14f).toFloat(); setColor(Color.argb(200, 3, 9, 20)); setStroke(dp(1f), Color.argb(90, 80, 200, 255)) }
            } else setPadding(dp(4f), dp(18f), dp(4f), dp(14f))
        }
        build(col)
        val width = minOf(resources.displayMetrics.widthPixels - dp(32f), dp(430f))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(FrameLayout(this@MainActivity).apply { addView(col, FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)) })
        }
        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        return frame
    }

    private fun heading(t: String) = TextView(this).apply {
        text = t; textSize = 24f; setTextColor(Color.WHITE); typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.22f; gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(12f))
        setShadowLayer(14f, 0f, 0f, Color.argb(150, 80, 200, 255))
    }

    private fun section(t: String) = TextView(this).apply {
        text = t; textSize = 12f; setTextColor(Color.rgb(140, 190, 255)); letterSpacing = 0.18f; typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(6f), dp(14f), 0, dp(6f))
    }

    private fun note(t: String) = TextView(this).apply {
        text = t; textSize = 12.5f; setTextColor(Color.argb(190, 220, 230, 245)); setPadding(dp(6f), dp(6f), dp(6f), dp(4f))
    }

    private fun card(t: String) = TextView(this).apply {
        text = t; textSize = 14f; setTextColor(Color.rgb(222, 230, 242)); setLineSpacing(0f, 1.15f)
        background = CutDrawable(Color.argb(150, 10, 22, 40), Color.argb(70, 110, 228, 255), 10 * d, 1 * d)
        setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(5f), 0, dp(5f)) }
    }

    private fun button(t: String, primary: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
        text = t; textSize = 16f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacing = 0.08f
        background = CutDrawable(if (primary) Color.argb(220, 30, 120, 170) else Color.argb(170, 8, 20, 38),
            if (primary) Color.rgb(140, 235, 255) else Color.argb(150, 110, 228, 255), 9 * d, 1.3f * d)
        setPadding(0, dp(13f), 0, dp(13f))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(5f), 0, dp(5f)) }
        isClickable = true
        setOnClickListener { sound.sample("select", 0.45f); onClick() }
    }

    private fun chips(labels: List<String>, pick: (Int) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for ((i, l) in labels.withIndex()) {
            addView(button(l) { pick(i) }.apply {
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3f), dp(3f), dp(3f), dp(3f)) }
            })
        }
    }

    private fun mark(row: LinearLayout, on: Int) {
        for (i in 0 until row.childCount) {
            (row.getChildAt(i).background as? CutDrawable)?.setColor(if (i == on) Color.argb(220, 30, 120, 170) else Color.argb(170, 8, 20, 38))
        }
    }

    // ---- The game loop, on the drawing thread ----

    inner class Loop : GLSurfaceView.Renderer {
        /** The controls write here; the game reads it. */
        val input = Input()
        @Volatile var game: Game? = null
        private var renderer: Renderer? = null
        private val gl = AndroidGl()
        private var last = 0L
        private var width = 1; private var height = 1
        @Volatile var ready = false
        @Volatile var lastSave: String? = null
        @Volatile var newGame = false
        /** A save was there but could not be read. Don't write a new game over it until you actually play. */
        @Volatile var holdSave = false
        /** The main menu's been put up over the game (once it's loaded). */
        var menuShown = false
        @Volatile var quality = 3
        private var scale = 0.8f
        private var appliedQuality = -1
        private var avg = 0.033
        private var sinceChange = 0.0
        private var sinceSave = 0.0
        private var frames = 0
        private var okFrames = 0
        private var startedOk = false

        override fun onSurfaceCreated(unused: GL10?, config: EGLConfig?) {
            val r = renderer ?: Renderer(gl) { name -> assets.open("shaders/$name").bufferedReader().use { it.readText() } }.also { nr ->
                renderer = nr
                // The made (CC0) ship models: read from the APK's assets, their textures decoded by Android
                nr.ship.loadAsset = { n -> try { assets.open(n).use { it.readBytes() } } catch (_: Exception) { null } }
                nr.ship.decodeImage = { b ->
                    try {
                        android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.let { bm ->
                            val w = bm.width; val h = bm.height; val px = IntArray(w * h)
                            bm.getPixels(px, 0, w, 0, 0, w, h); bm.recycle()
                            ShipModel.Image(w, h, px)
                        }
                    } catch (_: Exception) { null }
                }
            }
            // A new graphics context: whatever the game had on the card is gone (setting up again happens a
            // little each frame, so the app keeps answering while it starts)
            game?.let { g -> for (b in g.scene.bodies) { b.terrain.lostGpu(); b.lutTex = 0; b.foliage?.lost() } }
            r.init()
            last = System.nanoTime()
        }

        override fun onSurfaceChanged(unused: GL10?, w: Int, h: Int) {
            width = w; height = h
            renderer?.resize(w, h, scale)
        }

        override fun onDrawFrame(unused: GL10?) {
            val r = renderer ?: return
            if (!r.ready) {
                gl.clearColor(0.008f, 0.016f, 0.055f, 1f); gl.clear(Gl.COLOR_BUFFER_BIT)
                r.initStep()
                last = System.nanoTime()
                return
            }
            if (game == null) {
                // How many starts in a row never reached the game: after one, you're put safe at the station;
                // after two, the backup save is used; after three, a fresh start (your save is kept, not overwritten)
                val stalls = prefs.getInt("startStalls", 0)
                prefs.edit().putInt("startStalls", stalls + 1).commit()
                val g = Game(r, { r.release(it) }, input)
                val saved = if (stalls >= 2) null else readSave()
                val bak = if (stalls >= 3) null else readBackup()
                var resumed = try { saved != null && g.load(saved) } catch (_: Exception) { false }
                if (!resumed) {
                    resumed = try { bak != null && bak != saved && g.load(bak) } catch (_: Exception) { false }
                    if (resumed) { if (stalls < 2) persistSave(bak!!) }
                    else {
                        g.start()
                        if (readSave() != null || readBackup() != null) holdSave = true
                    }
                }
                // (a stalled start last time: not back to the same spot, but safe in the station)
                if (stalls >= 1 && resumed) { try { g.rescueToStation() } catch (_: Exception) {} }
                // One small step so everything the picture needs is set up, before the menu takes the camera
                g.step(0.001)
                game = g
                last = System.nanoTime()
                return
            }
            val g = game ?: return
            val now = System.nanoTime()
            val frameSeconds = ((now - last) / 1e9).coerceIn(0.001, 0.25)
            val dt = frameSeconds.coerceAtMost(0.1)
            last = now
            if (quality != appliedQuality) {
                // A new graphics setting: start a little under its most pixels, and adjust from there
                appliedQuality = quality
                scale = MAX_SCALE[quality] * 0.9f
                Terrain.maxError = DETAIL[quality]
                r.shadowSize = when (quality) { 3 -> 1024; 2 -> 1024; else -> 0 }
                r.smoothEdges = quality >= 2
                r.airReflections = quality >= 2
                r.cloudLayers = when (quality) { 3 -> 2; 2 -> 2; else -> 1 }
                // (volumetric clouds on every setting: more steps through them the higher it is)
                r.cloudSteps = when (quality) { 3 -> 16; 2 -> 14; 1 -> 10; else -> 8 }
                Foliage.reach = if (quality >= 2) 1.15 else 0.85
                r.resize(width, height, scale)
                sinceChange = 0.0
            }
            if (newGame) {
                newGame = false
                holdSave = false
                g.discovered.clear(); g.visited.clear()
                g.start()
            }
            val warp = g.input.warpTo
            if (warp >= 0) { g.input.warpTo = -1; g.startWarp(warp) }
            if (atMenu) {
                g.menuView(dt)
                if (!menuShown) { menuShown = true; runOnUiThread { if (atMenu) openMenu() } }
            } else if (!paused) g.step(dt) else g.pausedView(dt)
            r.draw(g.scene)
            report(g, r)
            g.takeMessages()
            for (e in g.takeEvents()) when (e) {
                "land" -> { sound.land(); buzz(35) }
                "scrape" -> buzz(25)
                "jump" -> { sound.jump(); buzz(90) }
                "dig", "build" -> { sound.sample("dig", 0.22f, 0.9f + (System.nanoTime() % 200) / 1000f); buzz(8) }
                "laser" -> sound.laser(false)
                "enemylaser" -> sound.laser(true)
                "shieldhit" -> { sound.shieldHit(); buzz(15) }
                "hit" -> sound.hit()
                "hurt" -> { sound.hit(); buzz(45) }
                "boom" -> { sound.explode(); buzz(120) }
                "pirates" -> { sound.alarm(); buzz(80) }
                "battleship" -> { sound.alarm(); sound.jump(); buzz(300) }
                "bigboom" -> { if (!sound.sample("bigboom", 1f)) { sound.explode(); sound.jump() }; buzz(500) }
                "thunder" -> { if (!sound.sample("thunder", 0.9f)) sound.jump(); buzz(60) }
                "scan" -> { if (!sound.sample("scan", 0.6f)) sound.shieldHit(); buzz(30) }
                "step" -> sound.step()
                "outoffuel" -> { sound.alarm(); buzz(80); runOnUiThread { offerCab() } }
                "cabcall" -> buzz(20)
                "cabdrop", "cabjump" -> { sound.jump(); buzz(40) }
                "cabhook", "cabfill" -> { if (!sound.sample("hose", 0.8f)) sound.land(); buzz(30) }
                "missile" -> { sound.missile(); buzz(40) }
                "wormhole" -> { sound.jump(); sound.explode(); buzz(300) }
                // (through the Rift: a card for the new universe, or for the journey's end)
                "crossed" -> { if (!sound.sample("reward", 0.8f)) sound.jump(); buzz(200); runOnUiThread { showCrossing() } }
                "destroyed" -> { if (!sound.sample("bigboom", 1f)) sound.explode(); buzz(400) }
                "blackout" -> { sound.hit(); buzz(250) }
                "mine" -> buzz(6)
                "collect" -> { sound.sample("collect", 0.6f); buzz(30) }
                "reward" -> { sound.sample("reward", 0.7f); buzz(60) }
                "dock" -> { sound.sample("dock", 0.8f); buzz(40) }
                // (inside the hangar: the station's screen comes up over it)
                "inside" -> runOnUiThread { if (shown == null && loop.game?.mode == Game.Mode.DOCKED) openStation() }
            }
            // What you hear
            val walking = g.mode == Game.Mode.WALK
            // (dying: the ship's sounds and the wind fall silent)
            val quiet = paused || g.dying
            sound.hum = if (walking || quiet) 0f else 1f
            sound.engine = if (quiet) 0f else g.scene.engine + g.scene.boost * 0.3f
            val gale = if (g.scene.weatherBody != null) g.scene.weatherAmt * when (g.scene.weather) { Weather.STORM, Weather.BLIZZARD, Weather.DUST, Weather.HAIL -> 0.55f; Weather.RAIN, Weather.ACID, Weather.EMBERS -> 0.25f; else -> 0f } else 0f
            sound.wind = if (quiet) 0f else if (walking) (if (g.inAir) 0.12f + gale else 0f) else if (g.inAir) maxOf(gale, (g.speed / 320.0).toFloat().coerceIn(0f, 1f)) else 0f
            sound.jet = if (walking && !quiet && g.input.jet && g.fuel > 0) 1f else 0f
            sound.pulse = if (quiet) 0f else g.scene.pulse
            sound.superDrive = if (!quiet && g.superPulsing) 1f else 0f
            if (!quiet && g.scene.pulse > 0.35f) { if (!heardPulse) sound.sample("pulse_on", 0.8f); heardPulse = true } else heardPulse = false
            if (!quiet && g.superPulsing) { if (!heardSuper) sound.sample("super_on", 0.9f); heardSuper = true } else heardSuper = false
            sound.beam = if (walking && !paused && g.scene.beam > 0.5f) (if (g.toolBuild) 2 else 1) else 0
            // The music: a fight, out in space, or on a world (at the main menu the opening music carries on)
            if (!atMenu) sound.music.mood = when {
                g.combat.pirates.isNotEmpty() || g.combat.battleship != null -> 2
                (g.mode == Game.Mode.FLY || g.mode == Game.Mode.WARP) && !g.inAir && g.altitude > 20_000 -> 1
                else -> 0
            }
            // Keep up: fewer pixels when the phone struggles, more again when it's coping easily
            frames++
            // Use real frame time, not the physics delta capped at 0.1s.
            // Otherwise slow rendering is hidden from the automatic quality adjustment.
            avg = avg * 0.95 + frameSeconds * 0.05
            sinceChange += dt
            // (steps in below about 37 fps, so it stays smooth rather than rescuing a slideshow; back up only with room to spare)
            if (frames > 20 && sinceChange > 1.2 && avg > 0.027 && scale > 0.55f) {
                scale = maxOf(0.55f, scale - 0.12f); r.resize(width, height, scale); sinceChange = 0.0
            } else if (sinceChange > 8 && avg < 0.019 && scale < MAX_SCALE[quality] - 0.01f) {
                scale = minOf(MAX_SCALE[quality], scale + 0.05f); r.resize(width, height, scale); sinceChange = 0.0
            } else if (frames > 20 && sinceChange > 2.5 && avg > 0.033 && scale <= 0.56f && quality > 0 && !paused && !atMenu) {
                quality -= 1
                hud.message("Graphics eased to ${when (quality) { 2 -> "Sharp"; 1 -> "Balanced"; else -> "Smooth" }} to keep things smooth (change it in Settings)")
                sinceChange = 0.0
            }
            if (holdSave && !atMenu) holdSave = false
            sinceSave += dt
            if (!holdSave && (sinceSave > 5 || lastSave == null)) {
                sinceSave = 0.0
                lastSave = g.save()
                val text = lastSave
                if (text != null) saveExec.execute { persistSave(text) }
            }
            // Ready to show once the ground near the camera has been built (or after a while regardless)
            if (!ready && (frames > 240 || (frames > 20 && (g.near?.terrain?.pending ?: 0) < 4))) ready = true
            // (a few seconds of running game after that: this start worked)
            if (ready && !startedOk) { okFrames++; if (okFrames > 120) { startedOk = true; prefs.edit().putInt("startStalls", 0).apply() } }
        }

        private fun report(g: Game, r: Renderer) {
            val s = hud.state
            synchronized(s) {
                s.mode = g.mode
                s.freeLook = g.input.freeLook
                s.deathShown = g.deathShown; s.deathTitle = g.deathTitle; s.deathLine = g.deathLine
                s.systemName = g.sys.name
                val b = g.near
                val close = b != null && b.altitude(if (g.mode == Game.Mode.WALK) g.walkPos else g.pos) < b.R * 1.5
                s.planetName = if (close) b!!.spec.name else ""
                s.planetKind = if (close) b!!.spec.kind.label + (if (b.spec.moon) " moon" else "") else ""
                s.weather = if (close) (if (g.scene.weatherBody === b && b!!.spec.hasAir) Weather.NAMES[g.scene.weather] else b!!.spec.weather) else ""
                s.speed = g.speed
                s.altitude = g.altitude
                s.inAir = g.inAir
                s.canLand = g.canLand()
                s.canDock = g.canDock()
                s.canBoard = g.canBoard()
                s.aboardCv = g.aboardCorvette
                s.canCall = g.canCallCorvette()
                s.canExit = g.canSpacewalk()
                s.spacewalk = g.spacewalking
                s.tetherM = g.tetherMetres()
                s.canTrade = g.tradePartner() != null
                s.mysteryScan = g.showMysteryScan()
                s.credits = g.credits; s.cargoUsed = g.cargoUsed; s.cargoCap = g.capacity
                s.goal = g.goalText()
                s.courseOn = g.courseOn
                if (g.courseOn) {
                    s.courseName = g.courseName()
                    s.courseLy = g.courseLeft()
                    s.courseEta = g.cruiseLeftSeconds()
                    s.courseProgress = g.cruise.toFloat()
                    System.arraycopy(r.courseMark, 0, s.cMark, 0, 5)
                }
                s.cruise = g.scene.cruise
                // The fight
                val cb = g.combat
                s.shield = (cb.shield / Combat.SHIELD).toFloat(); s.hull = (cb.hull / Combat.HULL).toFloat()
                s.shieldHit = cb.shieldHit; s.hurt = cb.hurt
                val ps = cb.pirates.take(4)
                s.pirates = ps.size
                System.arraycopy(r.pirateMarks, 0, s.pm, 0, 20)
                s.locked = -1
                for ((k, pr) in ps.withIndex()) {
                    s.pShield[k] = (pr.shield / Combat.PIRATE_SHIELD).toFloat().coerceAtLeast(0f)
                    s.pHull[k] = (pr.hull / Combat.PIRATE_HULL).toFloat().coerceAtLeast(0f)
                    if (pr === cb.lock) s.locked = k
                }
                s.leadOn = cb.leadOn && cb.lock != null
                if (s.leadOn) System.arraycopy(r.leadMark, 0, s.lead, 0, 5)
                s.onTarget = cb.onTarget
                s.nav = g.nav
                s.missile = (cb.missileCd / Combat.MISSILE_COOLDOWN).toFloat()
                s.wanted = cb.heat.toFloat(); s.hunted = cb.huntT >= 0
                s.lockOn = cb.lock != null
                s.hazard = g.hazard.toFloat(); s.life = g.life.toFloat(); s.health = g.health.toFloat(); s.hazardName = g.hazardName
                s.launchFuel = g.launchFuel.toFloat(); s.scanCd = (g.scanCd / Game.SCAN_COOLDOWN).toFloat(); s.scanAge = g.scanAge.toFloat()
                s.survey = g.survey; s.surveyNote = g.surveyNote; s.surveyOn = g.scanAge < Game.SCAN_SHOWS && g.survey.isNotEmpty()
                s.shipFuel = g.tank().toFloat()
                s.fuelRate = g.burnRate.toFloat()
                s.nearName = b?.spec?.name ?: ""
                val wp = if (g.mode == Game.Mode.WALK) g.walkPos else g.pos
                s.starDist = wp.len()
                s.cabHeld = g.cabHeld
                s.superOn = g.superPulsing
                val cabNow = g.cab
                s.cabCall = cabNow == null && g.tank() < 0.1 && g.cabOk().isEmpty()
                s.cabPhase = if (cabNow == null || cabNow.phase == FuelCab.Phase.GONE) -1 else cabNow.phase.ordinal
                s.cabEta = cabNow?.eta?.toFloat() ?: 0f; s.cabFill = cabNow?.fill?.toFloat() ?: 0f
                s.cvCall = g.battleshipCall(); s.cvEta = g.battleshipEta()
                val bsx = cb.battleship
                s.bsOn = bsx != null && bsx.dying < 0
                if (bsx != null) { System.arraycopy(r.bsMark, 0, s.bsm, 0, 5); s.bsTurrets = bsx.turretsLeft; s.bsExposed = bsx.exposed }
                s.chasing = g.chasing
                System.arraycopy(r.noseMark, 0, s.nose, 0, 5)
                s.canPulse = g.canPulse()
                s.canSuper = g.canSuperPulse()
                s.pulsing = g.pulsing
                s.nearShip = g.nearShip()
                s.placeAct = g.placeAction()
                s.toolBuild = g.toolBuild
                s.fuel = g.fuel
                s.found = g.discovered.size
                s.heat = g.scene.heat
                s.system = g.system
                s.warpBlocked = g.warpBlocked()
                s.visited = g.visitedCopy
                var n = 0
                if (g.mode != Game.Mode.DOCKED && g.mode != Game.Mode.WARP) {
                    val mouth = Highways.mouth(g.system)
                    if (mouth != null) {
                        val tmp = FloatArray(5)
                        r.project(mouth.x - g.scene.cam.x, mouth.y - g.scene.cam.y, mouth.z - g.scene.cam.z, tmp)
                        s.code[n] = Game.NAV_WORM
                        s.names[n] = "Wormhole"
                        s.kind[n] = "Fly into it"
                        s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                        n++
                    }
                }
                for ((bi, o) in g.scene.bodies.withIndex()) {
                    if (n >= 16) break
                    val m = r.marks[o] ?: continue
                    // Only planets you're not standing on or about to land on
                    if (o === b && close) continue
                    s.code[n] = bi
                    s.names[n] = o.spec.name; s.kind[n] = o.spec.kind.label
                    s.mx[n] = m[0]; s.my[n] = m[1]; s.dist[n] = m[2]; s.ax[n] = m[3]; s.ay[n] = m[4]
                    val tf = kotlin.math.tan(g.scene.fov / 2.0)
                    s.span[n] = (o.spec.radius / m[2].toDouble().coerceAtLeast(1.0) / tf * 0.5).toFloat()
                    n++
                }
                // The black hole, in a galaxy's heart
                if (g.mode == Game.Mode.FLY && n < 16 && g.sys.starKind == Galaxy.STAR_HOLE) {
                    val m = r.holeMark
                    s.code[n] = Game.NAV_HOLE
                    s.names[n] = if (g.sys.rift) "The Rift" else "Black hole"; s.kind[n] = "Horizon ${Units.dist(g.sys.starRadius)}"
                    s.mx[n] = m[0]; s.my[n] = m[1]; s.dist[n] = m[2]; s.ax[n] = m[3]; s.ay[n] = m[4]
                    s.span[n] = (g.sys.starRadius / m[2].toDouble().coerceAtLeast(1.0) / kotlin.math.tan(g.scene.fov / 2.0) * 0.5).toFloat()
                    n++
                }
                // The gas giant
                if (g.mode == Game.Mode.FLY && !g.inAir) {
                    val tmp = FloatArray(5)
                    for ((i, gsp) in g.sys.giants.withIndex()) {
                        if (n >= 16) break
                        r.project(gsp.x - g.scene.cam.x, gsp.y - g.scene.cam.y, gsp.z - g.scene.cam.z, tmp)
                        s.code[n] = Game.NAV_GIANT + i
                        s.names[n] = gsp.name; s.kind[n] = "Gas giant · no ground"
                        s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                        s.span[n] = (gsp.radius / tmp[2].toDouble().coerceAtLeast(1.0) / kotlin.math.tan(g.scene.fov / 2.0) * 0.5).toFloat()
                        n++
                    }
                }
                // What the scanner found: animals (tap to analyse) and crystal deposits
                val wb = g.near
                // (on foot, or from the ship landed or low over the ground)
                val lowShip = wb != null && (g.mode == Game.Mode.LANDED || (g.mode == Game.Mode.FLY && wb.spec.hasAir && wb.altitude(g.pos) < 900))
                if ((g.mode == Game.Mode.WALK || lowShip) && g.scanAge < Game.SCAN_SHOWS && wb != null) {
                    val tmp = FloatArray(5)
                    // Your ship, however far off it is (with an arrow at the edge when it's out of view), when you're out of it
                    if (n < 16 && g.mode == Game.Mode.WALK) {
                        r.project(g.pos.x - g.scene.cam.x, g.pos.y - g.scene.cam.y, g.pos.z - g.scene.cam.z, tmp)
                        s.code[n] = -1
                        s.names[n] = HudView.SHIP_MARK; s.kind[n] = "Ship"
                        s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                        n++
                    }
                    val sc = g.scanCentre
                    val fa = wb.fauna
                    if (fa != null) for (cr in fa.near.sortedBy { it.pos.dist(V3(sc.x - wb.pos.x, sc.y - wb.pos.y, sc.z - wb.pos.z)) }.take(6)) {
                        if (n >= 16) break
                        val wx = wb.pos.x + cr.pos.x; val wy = wb.pos.y + cr.pos.y; val wz = wb.pos.z + cr.pos.z
                        if (V3(wx, wy, wz).dist(sc) > g.scanReach()) continue
                        val lift = cr.species.size * 1.5 / cr.pos.len()
                        r.project(wx + cr.pos.x * lift - g.scene.cam.x, wy + cr.pos.y * lift - g.scene.cam.y, wz + cr.pos.z * lift - g.scene.cam.z, tmp)
                        val known = g.foundFauna.contains("${g.system}:${wb.spec.index}:${cr.species.index}")
                        s.code[n] = Game.NAV_FAUNA + cr.species.index
                        s.names[n] = if (known) cr.species.name else "Unknown creature"; s.kind[n] = if (known) "Discovered" else "Tap to analyse"
                        s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                        n++
                    }
                    for (dp in g.scene.deposits.take(4)) {
                        if (n >= 16) break
                        val wx = wb.pos.x + dp.local.x; val wy = wb.pos.y + dp.local.y; val wz = wb.pos.z + dp.local.z
                        if (V3(wx, wy, wz).dist(sc) > g.scanReach()) continue
                        r.project(wx - g.scene.cam.x, wy - g.scene.cam.y, wz - g.scene.cam.z, tmp)
                        s.code[n] = -1
                        s.names[n] = Trade.RES[dp.res].name; s.kind[n] = "Crystals"
                        s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                        n++
                    }
                }
                // Places on the world below: the ones a scan found (on foot, landed, or flying low), and always the one
                // you've marked and the ones an outpost's map charted
                if (wb != null && g.places.isNotEmpty() && g.mode != Game.Mode.DOCKED && g.mode != Game.Mode.WARP) {
                    val tmp = FloatArray(5)
                    val scanning = g.scanAge < Game.SCAN_SHOWS
                    val tracked = g.trackedIndex()
                    var scannedShown = 0
                    for ((i, pl) in g.places.withIndex()) {
                        if (n >= 16) break
                        val used = g.placeUsed(pl)
                        val wx = wb.pos.x + pl.local.x; val wy = wb.pos.y + pl.local.y; val wz = wb.pos.z + pl.local.z
                        val found = scanning && !used && scannedShown < 6 && V3(wx, wy, wz).dist(g.scanCentre) < Places.SHOW
                        if (i != tracked && !found && !(g.placeCharted(pl) && !used)) continue
                        if (found) scannedShown++
                        // (marked a little above it, so the marker sits on what stands there)
                        val lift = 4.0 / pl.local.len()
                        r.project(wx + pl.local.x * lift - g.scene.cam.x, wy + pl.local.y * lift - g.scene.cam.y, wz + pl.local.z * lift - g.scene.cam.z, tmp)
                        s.code[n] = Game.NAV_PLACE + i
                        s.names[n] = pl.name
                        s.kind[n] = if (used) Places.DONE[pl.kind] else if (i == tracked) "Marked" else Places.HINT[pl.kind]
                        s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                        if (i == tracked && g.nav < 0) s.nav = Game.NAV_PLACE + i
                        n++
                    }
                }
                // The fuel cab, coming in
                val cb2 = g.cab
                if (g.mode == Game.Mode.FLY && n < 16 && cb2 != null && cb2.shown && cb2.phase == FuelCab.Phase.INBOUND) {
                    val tmp = FloatArray(5)
                    r.project(cb2.pos.x - g.scene.cam.x, cb2.pos.y - g.scene.cam.y, cb2.pos.z - g.scene.cam.z, tmp)
                    s.code[n] = -1
                    s.names[n] = "Fuel cab"; s.kind[n] = "Alongside in %d:%02d".format(cb2.eta.toInt() / 60, cb2.eta.toInt() % 60)
                    s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                    n++
                }
                // The trade station, out in space
                if (g.mode == Game.Mode.FLY && n < 16 && g.scene.stationName.isNotEmpty()) {
                    val m = r.stationMark
                    s.code[n] = Game.NAV_STATION
                    s.names[n] = g.scene.stationName.ifEmpty { "Station" }; s.kind[n] = "Station"
                    s.mx[n] = m[0]; s.my[n] = m[1]; s.dist[n] = m[2]; s.ax[n] = m[3]; s.ay[n] = m[4]
                    n++
                }
                if (g.mode == Game.Mode.FLY && n < 16 && g.corvetteParked()) {
                    val tmp = FloatArray(5)
                    val c = g.corvetteAt()
                    r.project(c.x - g.scene.cam.x, c.y - g.scene.cam.y, c.z - g.scene.cam.z, tmp)
                    s.code[n] = -1
                    s.names[n] = "Your ship"; s.kind[n] = "Personal battleship"
                    s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                    n++
                }
                if (Room.linked && n < 16 && (g.mode == Game.Mode.FLY || g.mode == Game.Mode.WALK)) {
                    val tmp = FloatArray(5)
                    for (p in Room.pilots()) {
                        if (n >= 16) break
                        if (p.universe != Universe.current || p.galaxy != g.galaxy || p.system != g.system) continue
                        r.project(p.x - g.scene.cam.x, p.y - g.scene.cam.y, p.z - g.scene.cam.z, tmp)
                        s.code[n] = Game.NAV_PILOT
                        s.names[n] = p.name
                        s.kind[n] = when {
                            p.want -> "Wants to trade"
                            p.onFoot -> "On foot"
                            else -> "Pilot"
                        }
                        s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                        n++
                    }
                }
                if (n < 16 && Leviathans.has(g.system) && g.mode != Game.Mode.DOCKED && g.mode != Game.Mode.WARP) {
                    val a = g.scene.leviPos
                    val tmp = FloatArray(5)
                    r.project(a.x - g.scene.cam.x, a.y - g.scene.cam.y, a.z - g.scene.cam.z, tmp)
                    s.code[n] = Game.NAV_LEVI
                    s.names[n] = "Leviathan"
                    s.kind[n] = "It will not attack you"
                    s.mx[n] = tmp[0]; s.my[n] = tmp[1]; s.dist[n] = tmp[2]; s.ax[n] = tmp[3]; s.ay[n] = tmp[4]
                    n++
                }
                s.count = n
            }
        }
    }

    companion object {
        private val MAX_SCALE = floatArrayOf(0.62f, 0.8f, 1f, 1f)
        private val DETAIL = doubleArrayOf(6.5, 4.5, 3.2, 2.7)

        private val HOW = listOf(
            "Wanderstar is a galaxy of ${"%,d".format(Galaxy.COUNT)} star systems, every planet and moon a whole world you can fly down to, land on and walk around. Each world is made fresh from the galaxy's seed: oceans, deserts, frozen wastes, lava worlds, toxic swamps and stranger places.",
            "Flying: drag the left side of the screen to steer (a stick appears under your thumb). Hold BOOST to go faster and BRAKE to slow down. With nothing held, the ship creeps at 1 mph, so you can line up a dock. Hold BOOST and it climbs to the old cruising speed, then on to full boost. Drag the right side to look round the ship: the view swings back behind it when you let go, or tap CAM (top right) for free look, where it stays wherever you leave it.",
            "Play together: from the pause menu, one of you taps Play together and Host a room. Tell the other the 4-character code. They tap Join with that code. Up to 3 pilots. You see each other's ships in the same system. On the system map their mark moves as they fly. On the galaxy map it moves around their star, and slides to the next star while they cruise. On the universe map it moves around their galaxy, and slides across while they cross to another. The marks keep moving while the map is open. To start out together, anyone in the room can set a meeting point (their own system, the star on their course, or Sol), and everyone taps Go to the meeting point: from open space it jumps you there, by the trade station. Tap Trade signal if you want to trade. Their marker says WANTS TO TRADE. Meet within about half a kilometre and tap TRADE. GIVE is free. SELL waits until they tap BUY.",
            "The real sky: the galaxy you start in is the Milky Way. You wake on Earth, in the Solar System: Mercury, Venus, Earth and the Moon, Mars, the asteroid belt, Jupiter, Saturn, Uranus, Neptune and Pluto, in that order. The nearest stars (Proxima Centauri, Sirius, Vega and the others) sit at their real distances from the Sun. On the universe map, Andromeda is 2.5 million light years out, with the Magellanic Clouds close by and the other nearby galaxies where they really are. The rest of each galaxy is drawn smaller, so you can still cross it.",
            "Wormholes and leviathans: the first time you load this update, a wormhole mouth is in the system you are in. It is a real opening you can see from far away. Fly into it and you travel a tunnel, then come out in a random system. Turn around before the tunnel bends if you want to come back out where you entered. After you go through, more mouths can appear in other systems. Leviathans are not on the map. Each galaxy has several. You only see one when you arrive. It swims, and it will not attack you. A pirate battleship near it gets destroyed.",
            "Personal battleship: a capital ship (a free model, the Imperial) is parked in the system, marked YOUR SHIP. Fly up to the stern and slow down, then tap BOARD. It will not pull you in from far away. The battleship has its own fuel tank, so an empty starship does not empty it. LAUNCH puts you back in the small ship. CALL brings the battleship to you.",
            "Landing: fly low (under about 300 m) and not too fast, and LAND appears. The ship sets itself down. GET OUT to walk; TAKE OFF to lift off again.",
            "On foot: the left side walks, the right side looks. Hold JETPACK to fly up for a moment (it refills on the ground) and RUN to go faster. Walk back to the ship and tap BOARD.",
            "Terrain tool: on foot, hold DIG to blast a hole where you're looking, or tap SWITCH TO BUILD and hold BUILD to heap ground up. It never runs out. It won't work right next to your ship.",
            "Collecting: on foot, digging with the terrain tool turns up the world's ground (carbon, silica, iron…) and the glowing crystal deposits are worth far more: hold DIG on one to mine it.",
            "Places to find: every world with ground hides supply pods (a suit upgrade inside: hazard protection and life support last longer), abandoned outposts (their terminals pay out and mark the places round them), crashed ships (salvage: rare metals and credits) and ancient monoliths (a word of the old tongue, and a jetpack upgrade). SCAN on foot, landed or flying low marks the ones within about 3 km; tap a marker to keep it marked. Walk up to one and tap its button. Each one can be used once.",
            "Targets: tap SCAN and every world is marked for a few seconds, with its name. Tap a marker to track it: gold brackets stay on it, and an arrow at the edge of the screen if it's behind you. PULSE flies you there. Tap the marker again to stop. You can't track a world you haven't just scanned. The station works the same way.",
            "Pirates: out in space they may come for your cargo (sooner the more you carry). Hold FIRE to shoot your twin cannons; tap MISSILE for a homing missile (it reloads in a few seconds). The ship locks on to the pirate nearest your sight (or tap a pirate to lock it) and, while you leave the stick alone, chases it. A lead ring shows where to aim: when your small gun sight (it swings out as you turn and catches up) sits in the ring, it turns green and your shots go true. Your shield soaks up hits and refills when you stop being hit; the hull under it is mended at stations. Pirates jam the pulse drive and hyperdrive, and keep away from stations. If you're shot down, they take your cargo and you're towed to the station.",
            "Fuel: the pulse drive, the boost, cruising between the stars and hyperdrive jumps (3% of a tank each) burn your ship's fuel; run dry and the engines cut out. The map shows what a trip takes. Docking at a station fills the tank at its price; landed, REFUEL turns 5 of something you've mined into a quarter of a tank.",
            "Fuel cab: run dry out in space and you can call a fuel cab (450 cr). It drops out of hyperspace a few kilometres off, comes alongside in about ten seconds, runs a hose across and fills you up in half a minute: hold still while it does. If pirates are about, it waits until the fight's over.",
            "Creatures: worlds with air have animals of their own (grazers, runners, hoppers, flyers) that wander, graze and run from you. Walk up to a new kind, or SCAN and tap its marker, to discover it for credits.",
            "Scanner: tap SCAN. Near a world it marks the animals, crystals and places to find. Out in space it marks the planets, moons and the station for a few seconds, and you tap one to track it.",
            "Survival: out on foot your suit's hazard protection wears down on hot, cold, toxic and radioactive worlds (much faster in storms), and life support slowly runs down everywhere. Both recharge aboard your ship. Run out and you'll black out, waking at your ship with half your cargo gone. Taking off uses launch fuel: it refuels itself from three of anything you've mined (or for free at a station).",
            "Wanted level: shooting down pirates makes the pirate clans want you (the stars at the top). The more stars, the more often pirates come. At three stars they send a battleship, four kilometres long: it hunts you, launches fighters and follows you to other systems and galaxies. Shoot out four of its turrets to drop its reactor's shield, then destroy the glowing reactor at its stern for a huge bounty. Being wanted wears off if you keep out of fights (faster while docked), or pay it off at a station.",
            "Out in the systems: some stars are dwarfs (small white ones, dim brown ones). Many systems have a gas giant far out (no ground to land on: tap its marker to fly there), some an asteroid field to weave through, and now and then a vast glowing dust cloud fills much of a system.",
            "Black holes and other galaxies: every galaxy has a black hole at its heart (on the map). Fly close and its pull drags you in; boost away while you can. Fall through its event horizon and you're stretched out and thrown through a wormhole into another galaxy, chosen at random. Or open the map, switch to UNIVERSE, pick a galaxy and SET COURSE, then PULSE at the marker (or tap SUPER PULSE, six times as fast, and it uses more fuel): it carries you across millions of light years in a few minutes. Your progress in each galaxy is kept.",
            "The Far Shore: this universe is one of eight, each unimaginably far beyond the last, and the eighth is the Far Shore, about 1.2 quintillion light years from where you began. In every universe but the last, one galaxy's black hole is the Rift (violet, and marked on the UNIVERSE map). Fall through it and you cross into the next universe, with your ship, credits and cargo, but there's no way back, and what you found in the universe you left stays behind.",
            "The maps: SYSTEM, GALAXY and UNIVERSE. The left stick flies through the chart (push to move in, like walking) and the right stick looks around. You can still drag to turn. Tap a star and SET COURSE, then out in space aim at the gold marker and hold PULSE (or SUPER PULSE, six times as fast, and it uses more fuel). JUMP is quicker but only reaches as far as your hyperdrive.",
            "Trade stations: every system has one, near where you arrive. Pulse straight at it (or tap its marker to target it) and you'll drop out and dock by yourself; or fly up to it and tap DOCK to sell your cargo, buy goods, take on missions, buy ships and upgrade your hyperdrive. Prices differ from system to system.",
            "Missions: bring a station what it asks for, land on a world it wants surveyed, or carry a parcel to another system's station. Your current goal shows top left; mission systems are ringed in gold on the map.",
            "Ships: switch between the ships you own from the MENU. Each flies differently and carries a different amount; the hauler carries the most.",
            "Between planets: once you're out of a planet's air, tap PULSE to cross the system fast. Steer toward the planet markers; the pulse drive stops by itself before you reach one.",
            "Between stars: open the MAP, tap a star inside the circle (your hyperdrive's reach) and tap Jump here. You need to be out in space, not on the pulse drive.",
            "Coming down into a planet's air too fast makes the ship burn up the air round it: slow down and the flames die away. Your place is saved as you go."
        )
    }
}

/** Picks a plain screen setup that can run OpenGL ES 3 (the game draws into its own buffers, so no depth here). */
private class Es3ConfigChooser : GLSurfaceView.EGLConfigChooser {
    private val es3 = 0x40

    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        for (depth in intArrayOf(0, 16, 24)) {
            pick(egl, display, intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, depth, EGL10.EGL_RENDERABLE_TYPE, es3, EGL10.EGL_NONE)) { c ->
                attr(egl, display, c, EGL10.EGL_RED_SIZE) == 8 && attr(egl, display, c, EGL10.EGL_GREEN_SIZE) == 8 &&
                    attr(egl, display, c, EGL10.EGL_BLUE_SIZE) == 8
            }?.let { return it }
        }
        return pick(egl, display, intArrayOf(EGL10.EGL_RENDERABLE_TYPE, es3, EGL10.EGL_NONE)) { true }
            ?: throw IllegalArgumentException("This phone can't run OpenGL ES 3")
    }

    private fun pick(egl: EGL10, display: EGLDisplay, attrs: IntArray, ok: (EGLConfig) -> Boolean): EGLConfig? {
        val num = IntArray(1)
        if (!egl.eglChooseConfig(display, attrs, null, 0, num) || num[0] <= 0) return null
        val cfgs = arrayOfNulls<EGLConfig>(num[0])
        if (!egl.eglChooseConfig(display, attrs, cfgs, num[0], num)) return null
        return cfgs.firstOrNull { it != null && ok(it) }
    }

    private fun attr(egl: EGL10, d: EGLDisplay, c: EGLConfig, a: Int): Int {
        val v = IntArray(1)
        return if (egl.eglGetConfigAttrib(d, c, a, v)) v[0] else 0
    }
}
