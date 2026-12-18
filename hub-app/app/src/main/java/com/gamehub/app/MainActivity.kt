package com.gamehub.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Bundle
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class MainActivity : Activity(), NexusUi.NavHost {

    private val builtIn = listOf(
        GameEntry("Zombie Dots", "com.zombiedots.app", Color.rgb(255, 80, 80), 0),
        GameEntry("Ashen Vow", "com.ashenvow.app", Color.rgb(230, 150, 60), 1),
        GameEntry("SynthPad", "com.synthpad.app", Color.rgb(120, 220, 255), 2),
        GameEntry("Torque Street", "com.torquestreet.app", Color.rgb(255, 122, 26), 3)
    )
    private lateinit var hub: HubView
    private lateinit var drawer: AppDrawer
    private lateinit var tutorial: TutorialView
    private lateinit var navBar: NavBar
    private val sfx by lazy { Sfx() }
    private var leftForApp = false
    private val prefs by lazy { getSharedPreferences("hub", MODE_PRIVATE) }

    /** Games the player added from their phone, in the order they were added. */
    private fun customPkgs(): List<String> = prefs.getString("custom", "")!!.split(",").filter { it.isNotBlank() }

    /** NEXUS's own games taken off the home screen (Remove from NEXUS); adding one from All apps puts it back. */
    private fun hiddenGames(): Set<String> = prefs.getString("hiddenGames", "")!!.split(",").filter { it.isNotBlank() }.toSet()
    private fun isOwnGame(pkg: String) = builtIn.any { it.pkg == pkg }

    /**
     * Added apps' tiles (name and icon), read from Android once and kept: coming back to NEXUS doesn't
     * ask Android again. An app's tile is read afresh when it's installed, updated or removed.
     */
    private val entries = HashMap<String, GameEntry>()
    /** Whether each app can be opened (also only re-checked when apps change). */
    private val installed = HashMap<String, Boolean>()

    /** Forget what's known about [pkg] (it was installed, updated or removed). */
    private fun forgetApp(pkg: String) { entries.remove(pkg); installed.remove(pkg) }

    private fun buildList(): List<GameEntry> {
        // NEXUS's own games only show on phones that have them installed (and unless they were removed)
        val hidden = hiddenGames()
        val list = ArrayList(builtIn.filter { g ->
            g.pkg !in hidden && installed.getOrPut(g.pkg) { packageManager.getLaunchIntentForPackage(g.pkg) != null }
        })
        for (pkg in customPkgs()) {
            if (isOwnGame(pkg)) continue
            val known = entries[pkg]
            if (known != null) { list.add(known); continue }
            try {
                val info = packageManager.getApplicationInfo(pkg, 0)
                val label = packageManager.getApplicationLabel(info).toString()
                val g = GameEntry(label, pkg, Color.rgb(170, 200, 255), -1, custom = true,
                    drawable = packageManager.getApplicationIcon(pkg))
                entries[pkg] = g
                list.add(g)
            } catch (_: Exception) { /* uninstalled since: skip it */ }
        }
        return list
    }

    /** Descriptions are gone: tidy away any that were saved by older versions. */
    private fun dropOldDescriptions() {
        val old = prefs.all.keys.filter { it.startsWith("desc_") }
        if (old.isNotEmpty()) prefs.edit().apply { old.forEach { remove(it) } }.apply()
    }

    /** Hold an app (without moving it): its shortcuts, tile size, App info, and remove / uninstall. */
    private fun appOptions(g: GameEntry) {
        val opts = ArrayList<NexusUi.Option>()
        // The app's own shortcuts first (Android shares them with the Home app), then NEXUS's options
        opts.addAll(AppActions.shortcutOptions(this, g.pkg))
        if (homeStyle() == "tiles") opts.add(NexusUi.Option("Tile size:  ${sizeName(g.tileW, g.tileH)}", primary = true) { chooseTileSize(g) })
        opts.add(NexusUi.Option("Open") { open(g) })
        if (g.installed) opts.add(AppActions.infoOption(this, g.pkg))
        opts.add(NexusUi.Option("Remove from NEXUS", danger = true) { removeGame(g) })
        if (g.installed) AppActions.uninstallOption(this, g.pkg)?.let { opts.add(it) }
        NexusUi.panel(this, g.name, null, opts)
    }

    private fun sizeName(w: Int, h: Int): String = when {
        w >= hub.gridCols && h == 1 -> "Full row"
        w == 1 && h == 1 -> "Small 1×1"
        w == 2 && h == 1 -> "Wide 2×1"
        w == 1 && h == 2 -> "Tall 1×2"
        w == 2 && h == 2 -> "Large 2×2"
        else -> "${w}×$h"
    }

    private fun chooseTileSize(g: GameEntry) {
        val sizes = listOf(1 to 1, 2 to 1, 1 to 2, 2 to 2, 99 to 1)
        NexusUi.panel(this, "Tile size", g.name, sizes.map { (w, h) ->
            val cur = (if (w == 99) g.tileW >= hub.gridCols else g.tileW == w) && g.tileH == h
            NexusUi.Option(if (w == 99) "Full row" else sizeName(w, h), value = if (cur) "✓" else null) {
                prefs.edit().putString("tile_${g.pkg}", "${w}x$h").apply()
                refresh()
            }
        })
    }

    private fun chooseGrid() {
        val cur = prefs.getString("grid", "4x6")
        val grids = listOf("3x5" to "3 × 5  (big tiles)", "4x6" to "4 × 6  (standard)", "4x8" to "4 × 8  (compact)")
        NexusUi.panel(this, "Grid size", "Columns × rows that fit on one screen. More apps scroll.", grids.map { (k, label) ->
            NexusUi.Option(label, value = if (k == cur) "✓" else null) {
                prefs.edit().putString("grid", k).apply()
                refresh()
                homeScreenSettings()
            }
        }, cancel = "Back", back = { homeScreenSettings() })
    }

    /** The home screen list in A–Z order (Settings → Home screen → App order). */
    private fun alphabetical() = prefs.getBoolean("alphaOrder", false)

    /** Settings → Home screen → App order: A–Z, or the order you arranged them in (kept while A–Z is on). */
    private fun toggleAlphabetical(back: () -> Unit = { homeSettings() }) {
        val az = !alphabetical()
        prefs.edit().putBoolean("alphaOrder", az).apply()
        refresh()
        back()
        NexusUi.note(this, if (az) "Apps are in A–Z order" else "Apps are back in your own order")
    }

    /** Saves a new position for an app (the order is kept by package name). */
    private fun moveApp(from: Int, to: Int) {
        if (alphabetical()) return
        val pkgs = hub.games.map { it.pkg }.toMutableList()
        val p = pkgs.removeAt(from); pkgs.add(to, p)
        prefs.edit().putString("order", pkgs.joinToString(",")).apply()
        refresh()
    }

    private fun refresh() {
        val list = buildList().toMutableList()
        val order = prefs.getString("order", "")!!.split(",").filter { it.isNotBlank() }
        if (order.isNotEmpty()) {
            // Saved order first; anything new goes at the end in its usual place
            val natural = list.withIndex().associate { it.value.pkg to it.index }
            list.sortBy { g -> order.indexOf(g.pkg).let { if (it < 0) 10_000 + (natural[g.pkg] ?: 0) else it } }
        }
        // A–Z order (Settings → Home screen): by name, as your language sorts it (capitals and accents don't matter).
        // Your own order stays saved underneath, for when you switch back.
        val az = alphabetical()
        if (az) {
            val coll = java.text.Collator.getInstance().apply { strength = java.text.Collator.PRIMARY }
            list.sortWith { a, b -> coll.compare(a.name.trim(), b.name.trim()).let { c -> if (c != 0) c else a.pkg.compareTo(b.pkg) } }
        }
        hub.canReorder = !az
        for (g in list) {
            g.installed = installed.getOrPut(g.pkg) { packageManager.getLaunchIntentForPackage(g.pkg) != null }
            val t = prefs.getString("tile_${g.pkg}", "2x1")!!.split("x")
            g.tileW = t.getOrNull(0)?.toIntOrNull() ?: 2; g.tileH = t.getOrNull(1)?.toIntOrNull() ?: 1
        }
        val grid = prefs.getString("grid", "4x6")!!.split("x")
        hub.gridCols = grid.getOrNull(0)?.toIntOrNull() ?: 4; hub.gridRows = grid.getOrNull(1)?.toIntOrNull() ?: 6
        styleFlags(homeStyle())
        hub.notifIcons = NexusNotifications.barOn(this)
        hub.notifBoxes = NexusNotifications.boxesOn(this)
        hub.games = list
        hub.loadLiveShots()
    }

    /** Adds one or more apps from the drawer to the NEXUS list. */
    private fun addApps(items: List<AppItem>) {
        val have = hub.games.map { it.pkg }.toSet()
        val fresh = items.filter { it.pkg !in have }
        if (fresh.isEmpty()) return
        // One of NEXUS's own games comes back with its own tile; any other app is added
        val (own, others) = fresh.partition { isOwnGame(it.pkg) }
        val e = prefs.edit()
        if (others.isNotEmpty()) e.putString("custom", (customPkgs() + others.map { it.pkg }).joinToString(","))
        if (own.isNotEmpty()) e.putString("hiddenGames", (hiddenGames() - own.map { it.pkg }.toSet()).joinToString(","))
        e.apply()
        refresh()
        val msg = if (fresh.size == 1) "${fresh[0].label} added to NEXUS" else "${fresh.size} apps added to NEXUS"
        NexusUi.note(this, msg)
    }

    /** Opens any app from All Apps (that exact icon, if the app has more than one), with the same smooth fade. */
    private fun openItem(item: AppItem) {
        // The app opens out of the icon that was tapped in All Apps
        val v = drawer.lastTapped
        val opts = if (v != null && v.isAttachedToWindow) Transitions.grow(v, android.graphics.RectF(0f, 0f, v.width.toFloat(), v.height.toFloat()))
                   else Transitions.app(window.decorView)
        drawer.lastTapped = null
        // NEXUS's own quick fade covers the opening (instead of the phone's slide-in)
        val veiled = NexusAccessibility.instance?.veilForLaunch(item.pkg, null, 90L) == true
        if (AppActions.open(this, item.pkg, item.component, opts)) leftForApp = true
        else if (veiled) NexusAccessibility.instance?.cancelVeil()
    }

    private fun removeGame(g: GameEntry) {
        NexusUi.panel(this, "Remove ${g.name}?", "This only removes it from NEXUS. The app stays on your phone, and you can add it back any time from ALL APPS.", listOf(
            NexusUi.Option("Remove", danger = true) {
                val e = prefs.edit()
                if (g.custom) e.putString("custom", customPkgs().filter { it != g.pkg }.joinToString(","))
                else e.putString("hiddenGames", (hiddenGames() + g.pkg).joinToString(","))
                e.apply()
                refresh()
            }
        ))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (App.crashFile(this).exists()) {
            startActivity(Intent(this, CrashActivity::class.java))
            finish()
            return
        }
        startEmptyOnce()
        hub = HubView(this, buildList(), { open(it) }, { drawer.open(add = true) }, { appOptions(it) }, sfx, { homeSettings() },
            { from, to -> moveApp(from, to) }, { drawer.open(add = false) }, { openSwitcher() }, { openSystem() })
        drawer = AppDrawer(this, sfx, { openItem(it) }, { addApps(it) }, { pkg -> hub.games.any { it.pkg == pkg } })
        hub.onPullDown = { pullShade() }
        hub.onReorderBlocked = { NexusUi.note(this, "Apps are in A–Z order. To arrange them yourself, switch Settings → App order to your own", long = true) }
        hub.onNotification = { item, from -> openNotification(item, from) }
        // The phone's own buttons show over NEXUS's for a moment after a swipe down from the top: NEXUS's step aside
        hub.onPhoneBars = { away ->
            if (::navBar.isInitialized && !hub.booting && navBar.visibility == android.view.View.VISIBLE)
                navBar.animate().alpha(if (away) 0f else 1f).setDuration(if (away) 90L else 220L).start()
        }
        drawer.onVisible = { open -> hub.covered = open; if (open) hub.clearSelection() }
        val root = android.widget.FrameLayout(this)
        root.addView(hub)
        root.addView(drawer)
        hub.stillCovered = { ::drawer.isInitialized && drawer.isOpen }
        navBar = NavBar(this,
            onBack = { sfx.tick(); @Suppress("DEPRECATION") onBackPressed() },
            onHome = { sfx.tick(); goHome(onScreen = true) },
            onRecent = { sfx.tick(); openSwitcher() })
        // Above All apps / Add app too (which sits raised over the home screen), so the buttons work there as well;
        // only the first-run guide covers them. (No shadow: it's a flat strip)
        navBar.elevation = 35 * resources.displayMetrics.density
        navBar.outlineProvider = null
        root.addView(navBar, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            NavBar.heightPx(this), android.view.Gravity.BOTTOM))
        applyNavBar()
        tutorial = TutorialView(this, sfx, object : TutorialView.Actions {
            override fun setHome() = openHomeSettings()
            override fun appInfo() = openAppInfo()
            override fun accessibility() = openAccessibility()
            override fun notificationAccess() = openNotificationAccess()
            override fun done() = closeTutorial()
        }).apply { visibility = android.view.View.GONE }
        root.addView(tutorial)
        setContentView(root)
        // The home screen paints the whole screen itself every frame: no need to paint the window under it too
        window.setBackgroundDrawable(null)
        home = java.lang.ref.WeakReference(this)
        // A panel open over the home screen (Settings and the like): its crystals come out
        NexusUi.onPanels = { act, open -> if (act === this && ::hub.isInitialized) hub.panelOpen = open }
        dropOldDescriptions()
        addCountdownTileOnce()
        drawer.load()
        // Keep up with apps being installed, updated or removed (an app being updated briefly disappears)
        try { getSystemService(android.content.pm.LauncherApps::class.java)?.registerCallback(appsChanged, android.os.Handler(mainLooper)) } catch (_: Exception) {}
        // Full screen: no status bar, no navigation buttons (swipe from an edge to peek at them)
        if (android.os.Build.VERSION.SDK_INT >= 28) window.attributes.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        hideBars()
        val fromApp = intent?.getBooleanExtra("fromApp", false) == true
        val newBoot = firstStartSincePhoneOn()
        if (fromApp) { hub.skipIntro(); leftForApp = true }
        else if (isHomeIntent(intent) && !HomeMode.isOn(this) && HomeMode.goNormalHome(this)) {
            // NEXUS was closed on purpose: Home goes to the normal home screen
            hub.skipIntro()
        } else {
            // Opened from its icon (or Home while NEXUS mode is on): NEXUS mode on, unless it was closed on purpose
            // and you'd rather be asked first (then it asks once the start-up show has played)
            val fromIcon = intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true && !isHomeIntent(intent)
            if (fromIcon && shouldAskHomeAgain()) askHomeAgainSoon()
            else HomeMode.setOn(this, true)
            // The start-up show (and chime) plays when the phone has just been turned on, or when NEXUS is
            // started from its icon. When Android just brings NEXUS back as the Home app, it's there at once.
            if ((newBoot || fromIcon) && savedInstanceState == null && chimeAllowed()) Thread { playChime() }.start()
            else hub.skipIntro()
            // First time: show the guide once the start-up animation has finished
            if (!prefs.getBoolean("tutorialSeen", false)) waitThenTutorial()
        }
    }

    private fun isHomeIntent(i: Intent?) = i?.hasCategory(Intent.CATEGORY_HOME) == true

    /** NEXUS is the Home app but was closed on purpose, and you'd like to be asked before it's your home again. */
    private fun shouldAskHomeAgain() = !HomeMode.isOn(this) && HomeMode.isDefault(this) && !iconMakesHome()

    /** True the first time NEXUS starts after the phone was turned on (remembered, so only once). */
    private fun firstStartSincePhoneOn(): Boolean {
        val bootAt = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()
        val last = prefs.getLong("introBootAt", 0L)
        if (kotlin.math.abs(bootAt - last) < 120_000L) return false
        prefs.edit().putLong("introBootAt", bootAt).apply()
        return true
    }

    private var pausedAt = 0L
    /** When this screen last came into view (with pausedAt: whether it was really on screen when Home came). */
    private var resumedAt = 0L

    override fun onPause() {
        super.onPause()
        pausedAt = android.os.SystemClock.uptimeMillis()
        ambience.stop()
    }

    /** The home screen's soft background sound (Settings → Sound). */
    private val ambience by lazy { Ambience(this) }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            ::tutorial.isInitialized && tutorial.visibility == android.view.View.VISIBLE -> closeTutorial()
            ::drawer.isInitialized && drawer.isOpen -> drawer.close()
            // As the phone's Home app, NEXUS stays put on Back (like any launcher); Close NEXUS is under the gear
            HomeMode.isDefault(this) -> if (::hub.isInitialized) hub.clearSelection()
            else -> askClose()
        }
    }

    /**
     * Home pressed: tidy up like other launchers. Panels and All Apps close; if NEXUS was already
     * on screen with nothing open, the list glides back to the top.
     */
    private fun goHome(onScreen: Boolean) {
        var tidied = NexusUi.dismissAll(this)
        if (::drawer.isInitialized && drawer.isOpen) { drawer.close(animate = onScreen); tidied = true }
        if (::hub.isInitialized) { if (onScreen && !tidied) hub.toTop() else hub.clearSelection() }
    }

    /**
     * A notification box on the home screen tapped: what it leads to opens (as if it had been tapped in the
     * notification shade), growing out of the box. If it leads nowhere, the app itself opens.
     */
    private fun openNotification(item: NexusNotifications.Item, from: android.graphics.RectF) =
        sendNotification(item.pkg, item.intent, item.key, item.autoCancel, from)

    /**
     * Opens what a notification leads to (from a home screen box), as if it had been
     * tapped in the phone's own shade, growing out of [from]. If it leads nowhere, the app itself opens.
     */
    private fun sendNotification(pkg: String, intent: android.app.PendingIntent?, key: String, autoCancel: Boolean, from: android.graphics.RectF?) {
        var ok = false
        intent?.let { pi ->
            ok = try { pi.send(this, 0, null, null, null, null, startOpts(from)); true } catch (_: Exception) { false }
        }
        if (!ok) ok = try {
            AppActions.launchIntent(this, pkg)?.let { startActivity(it); true } ?: false
        } catch (_: Exception) { false }
        if (ok) leftForApp = true
        else NexusUi.note(this, "That notification couldn't be opened")
        // (Only ones the app marked to go away when tapped, as the notification shade does)
        if (autoCancel) NexusNotifications.dismiss(key)
    }

    /** How a notification's app opens: growing out of [from] (if given); NEXUS is in front, so it may open, as from the shade. */
    private fun startOpts(from: android.graphics.RectF?): android.os.Bundle {
        val base = if (from != null) android.app.ActivityOptions.makeScaleUpAnimation(hub, from.left.toInt(), from.top.toInt(),
            from.width().toInt().coerceAtLeast(1), from.height().toInt().coerceAtLeast(1)) else android.app.ActivityOptions.makeBasic()
        @Suppress("DEPRECATION")
        val o = if (android.os.Build.VERSION.SDK_INT >= 34)
            base.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED) else base
        return o.toBundle()
    }


    /**
     * Swipe down from the top of NEXUS (or a tap on its status bar): the phone's whole notification panel comes
     * down at once. If it hasn't (NEXUS still has the focus a moment later, which the panel takes when it's down),
     * it's asked for once more, the other way.
     */
    private fun pullShade() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - shadeAskedAt < 700L) return
        shadeAskedAt = now
        openNotifications(otherWayFirst = false)
        window.decorView.postDelayed({
            if (isFinishing || isDestroyed || shadeAskedAt != now) return@postDelayed
            if (!hasWindowFocus()) {
                if (shadeOk < 3) { shadeOk++; LockTrace.log(this, "notification panel: came down at once") }
                return@postDelayed
            }
            if (shadeRetries < 20) { shadeRetries++; LockTrace.log(this, "notification panel: didn't come down at first, asked again") }
            openNotifications(otherWayFirst = true)
        }, 450L)
    }
    private var shadeAskedAt = 0L
    private var shadeRetries = 0
    private var shadeOk = 0

    /** The phone's own notification panel: through NEXUS's helper (the supported way) or the status bar itself. */
    private fun openNotifications(otherWayFirst: Boolean) {
        val viaHelper = {
            try { NexusAccessibility.instance?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) == true }
            catch (_: Exception) { false }
        }
        val viaBar = {
            try {
                @android.annotation.SuppressLint("WrongConstant") val bar = getSystemService("statusbar")
                Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(bar)
                true
            } catch (_: Throwable) { false }
        }
        if (otherWayFirst) { if (!viaBar()) viaHelper() } else { if (!viaHelper()) viaBar() }
    }

    // A swipe down that starts at the very top edge of any NEXUS screen (the home screen, All apps, Settings) brings
    // the notification panel as soon as it's clearly going down, before the phone would only show its status bar.
    // Only watched: the touch still goes where it would anyway.
    private var edgeDown = false
    private var edgeFired = false
    private var edgeX = 0f
    private var edgeY = 0f
    private var edgeAt = 0L
    private val edgePx: Float by lazy {
        val d = resources.displayMetrics.density
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val bar = if (id != 0) try { resources.getDimensionPixelSize(id) } catch (_: Exception) { 0 } else 0
        maxOf(bar.toFloat(), 24 * d) + 6 * d
    }

    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean {
        try {
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    edgeDown = e.rawY <= edgePx && ::hub.isInitialized && !hub.booting &&
                        !(::tutorial.isInitialized && tutorial.visibility == android.view.View.VISIBLE)
                    edgeFired = false; edgeX = e.rawX; edgeY = e.rawY; edgeAt = android.os.SystemClock.uptimeMillis()
                }
                android.view.MotionEvent.ACTION_MOVE -> if (edgeDown && !edgeFired) {
                    val dy = e.rawY - edgeY
                    val d = resources.displayMetrics.density
                    if (dy > 8 * d && dy > kotlin.math.abs(e.rawX - edgeX)) { edgeFired = true; pullShade() }
                }
                // (The phone took the swipe over at the edge: it was a pull-down all the same)
                android.view.MotionEvent.ACTION_CANCEL -> {
                    if (edgeDown && !edgeFired && android.os.SystemClock.uptimeMillis() - edgeAt < 600L) { edgeFired = true; pullShade() }
                    edgeDown = false
                }
                android.view.MotionEvent.ACTION_UP -> edgeDown = false
            }
        } catch (_: Throwable) {}
        return super.dispatchTouchEvent(e)
    }

    private fun waitThenTutorial() {
        hub.postDelayed({
            if (isFinishing) return@postDelayed
            if (hub.booting) waitThenTutorial() else showTutorial()
        }, 300)
    }

    private fun showTutorial() {
        tutorial.restart()
        tutorial.visibility = android.view.View.VISIBLE
        tutorial.alpha = 0f
        tutorial.animate().alpha(1f).setDuration(350).start()
    }

    private fun closeTutorial() {
        prefs.edit().putBoolean("tutorialSeen", true).apply()
        tutorial.animate().alpha(0f).setDuration(250).withEndAction { tutorial.visibility = android.view.View.GONE }.start()
    }

    private fun openSystem() {
        startActivity(Intent(this, SystemActivity::class.java), Transitions.rise(this, solidSplash = true))
    }

    private fun openSwitcher() = openRecents(this)

    // NEXUS's Back / Home / Recent buttons over a panel (see NexusUi.NavHost)
    override fun navTick() { sfx.tick() }
    override fun navHome() { sfx.tick(); goHome(onScreen = true) }
    override fun navRecent() { sfx.tick(); openSwitcher() }

    /** NEXUS's own App info page (where "Allow restricted settings" lives, under ⋮). */
    private fun openAppInfo() {
        try { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } catch (_: Exception) {}
    }

    private fun openAccessibility() {
        try { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}
    }

    /** Settings → Recent apps: status, setup steps, and an on/off switch for the square button. */
    private fun openAppsSettings() {
        val on = Recents.serviceOn(this)
        val running = on && helperRunning()
        val replace = prefs.getBoolean("replaceRecents", true)
        val back = { openAppsSettings() }
        val status = when {
            running -> "The helper is on: NEXUS Recent Apps, the lock screen and the buttons in apps can all work."
            on -> "The helper is switched on, but Android has stopped it. Turn it off and on again in Accessibility."
            else -> "The helper is off. Two steps turn it on:"
        }
        val opts = ArrayList<NexusUi.Option>()
        if (!on) {
            opts.add(NexusUi.Option("1.  Turn on the helper", primary = true, more = true, sub = "Accessibility → NEXUS Recent Apps") { openAccessibility() })
            opts.add(NexusUi.Option("2.  Allow restricted settings", more = true, sub = "Only if Android says \"Restricted setting\"") { openAppInfo() })
        } else opts.add(NexusUi.Option("Helper", value = if (running) "On" else "Stopped", more = true, sub = "Opens Accessibility, to turn it off or on") { openAccessibility() })
        opts.add(NexusUi.Option.header("Recent Apps"))
        opts.add(NexusUi.Option("Square button opens NEXUS Recent Apps", value = onOff(replace)) {
            prefs.edit().putBoolean("replaceRecents", !replace).apply()
            openAppsSettings()
        })
        val full = NexusAccessibility.fullCloseOn(this)
        opts.add(NexusUi.Option("Fully close apps you swipe away", value = onOff(full)) {
            prefs.edit().putBoolean("fullClose", !full).apply()
            openAppsSettings()
        })
        if (running && full) opts.add(NexusUi.Option("Close every open app now") { askCloseEverything() })
        opts.add(NexusUi.Option("Show Recent Apps now") { openSwitcher() })
        opts.add(NexusUi.Option("About the helper", more = true) {
            info("About the helper",
                "The helper runs NEXUS Recent Apps, the NEXUS lock screen and NEXUS's buttons in apps.\n\n" +
                "To turn it on: in Accessibility, choose NEXUS Recent Apps and switch it on. If Android says \"Restricted setting\", " +
                "open App info, tap ⋮ at the top right, choose Allow restricted settings, then try again.\n\n" +
                "Fully closing apps: Android only lets its own recent apps screen close other apps, so when you swipe an app away in " +
                "NEXUS Recent Apps, NEXUS opens that screen behind Recent Apps and presses Close for you. While it's there, it also " +
                "closes any app still open in the phone that NEXUS Recent Apps doesn't show, so the two always match. It only reads " +
                "that screen, only while closing apps. Nothing is ever sent anywhere.", back)
        })
        NexusUi.panel(this, "Recent Apps helper", status, opts, cancel = "Back", back = { homeSettings() })
    }

    /** Settings → Recent Apps helper → Close every open app: everything open in the phone closes, with the closing cube. */
    private fun askCloseEverything() {
        NexusUi.panel(this, "Close every open app?",
            "Every app open on your phone is closed, including any that NEXUS Recent Apps doesn't show. Apps keep " +
                "whatever they've saved, as when you swipe them away. It takes a few seconds.",
            listOf(NexusUi.Option("Close them all", primary = true) {
                NexusUi.dismissAll(this)
                if (!NexusAccessibility.closeEverything(this)) NexusUi.note(this, "Couldn't start: the Recent Apps helper isn't running, or NEXUS is busy")
            }), cancel = "Back", back = { openAppsSettings() })
    }

    /** Closing NEXUS on purpose: NEXUS mode off until it's opened again from its icon. */
    private fun askClose() {
        NexusUi.panel(this, "Close NEXUS?",
            if (HomeMode.isDefault(this)) "Home will go to your normal home screen until you open NEXUS again." else "NEXUS will close.",
            listOf(NexusUi.Option("Close NEXUS", danger = true) { closeNexus() }), cancel = "Stay")
    }

    private fun closeNexus() {
        HomeMode.setOn(this, false)
        if (HomeMode.isDefault(this)) HomeMode.goNormalHome(this)
        finishAndRemoveTask()
    }

    private fun offerHome() {
        NexusUi.panel(this, "Make NEXUS your home screen?",
            "Home will take you to NEXUS, even after the screen turns off and on. You can go back to your phone's own home screen any time: Settings → Home app.\n\nOn the next screen, choose NEXUS as your Home app.",
            listOf(NexusUi.Option("Set it up", primary = true) { openHomeSettings() }), cancel = "Not now")
    }

    private var homeAskedAt = 0L

    /** Make NEXUS the Home app: Android's own prompt (Android 10 and up), or the Home app setting. */
    private fun openHomeSettings() {
        HomeMode.setOn(this, true)
        if (android.os.Build.VERSION.SDK_INT >= 29 && !HomeMode.isDefault(this)) {
            try {
                val rm = getSystemService(android.app.role.RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) && !rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                    homeAskedAt = android.os.SystemClock.uptimeMillis()
                    startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), REQ_HOME)
                    return
                }
            } catch (_: Exception) {}
        }
        homeAppSetting()
    }

    private fun homeAppSetting() {
        for (action in listOf(android.provider.Settings.ACTION_HOME_SETTINGS, android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, android.provider.Settings.ACTION_SETTINGS)) {
            try { startActivity(Intent(action)); return } catch (_: Exception) {}
        }
    }

    /** The phone's own home screen, by name ("your phone's own home screen" if it can't be named). */
    private fun phoneHomeLabel(): String {
        val n = normalHomeName()
        return if (n == "Phone's own") "your phone's own home screen" else n
    }

    /**
     * Settings → Spinning objects: a strip of picture cards along the bottom of the screen (themes, shapes,
     * materials, arrangement, how many), with the home screen and its objects in plain view above, changing as you
     * tap; Object Studio for everything else.
     */
    private fun objectSettings() {
        ObjectDesign.load(this)
        val px = (56 * resources.displayMetrics.density).toInt()
        fun cur() = ObjectDesign.current
        fun thumb(shape: String, mat: String, d: ObjectDesign.Design = cur()): (android.widget.ImageView) -> Unit = { iv -> ObjectThumbs.into(iv, shape, mat, d, px) }
        val buttons = listOf(
            NexusUi.Option("Open Object Studio", primary = true) { NexusUi.dismissAll(this); openStudio() },
            NexusUi.Option("On the home screen", value = onOff(hub.objectsOnHome)) {
                val on = !hub.objectsOnHome
                prefs.edit().putBoolean("objHome", on).apply(); hub.objectsOnHome = on
                NexusUi.dismissAll(this); objectSettings()
                NexusUi.note(this, if (on) "Spinning objects on the home screen" else "Spinning objects only behind Settings")
            })
        val about = mapOf("ring" to "Round you", "double" to "Two rings", "spiral" to "Rising round", "drift" to "Floating about", "center" to "One big one")
        val tabs = listOf(
            NexusUi.Tab("Themes", { ObjectDesign.THEMES.map { t ->
                NexusUi.Card(t.name, null, thumb(t.design.shapes()[0], t.design.materials()[0], t.design), chosen = { ObjectDesign.same(cur(), t.design) }) { setDesign(t.design) }
            } }, buttons),
            NexusUi.Tab("Shape", { listOf(NexusUi.Card("A mix", "of ${cur().mixList.size} shapes", thumb(cur().mixList[0], cur().materials()[0]), chosen = { cur().mix }) {
                setDesign(cur().copy(mix = true)) }) + MeshBank.SHAPE_IDS.indices.filter { !MeshBank.own(MeshBank.SHAPE_IDS[it]) }.map { i ->
                val id = MeshBank.SHAPE_IDS[i]
                NexusUi.Card(MeshBank.SHAPE_NAMES[i], null, thumb(id, cur().materials()[0]), chosen = { !cur().mix && cur().shape == id }) { setDesign(cur().copy(shape = id, mix = false)) }
            } }, buttons),
            NexusUi.Tab("Material", { listOf(NexusUi.Card("A mix", "of ${cur().mats.size}", thumb(cur().shapes()[0], cur().mats[0]), chosen = { cur().mixMats }) {
                setDesign(cur().copy(mixMats = true)) }) + Material.ALL.map { m ->
                NexusUi.Card(m.name, null, thumb(cur().shapes()[0], m.id), chosen = { !cur().mixMats && cur().material == m.id }) { setDesign(cur().copy(material = m.id, mixMats = false)) }
            } }, buttons),
            NexusUi.Tab("Arrangement", { ObjectDesign.LAYOUTS.map { (k, name) ->
                NexusUi.Card(name, about[k], chosen = { cur().layout == k }) { setDesign(cur().copy(layout = k)) }
            } }, buttons),
            NexusUi.Tab("How many", { listOf(1, 3, 5, 7, 9, 12).map { n ->
                NexusUi.Card(n.toString(), if (n == 7) "The original" else null, chosen = { cur().count == n }) { setDesign(cur().copy(count = n)) }
            } }, buttons))
        NexusUi.sheet(this, "Spinning objects", tabs, done = { homeSettings() })
        if (!hub.objectsOnHome) NexusUi.note(this, "They're off on the home screen: switch them on below to see them here")
    }

    private fun openStudio() {
        NexusUi.dismissAll(this)
        startActivity(Intent(this, StudioActivity::class.java), Transitions.rise(this, solidSplash = true))
    }

    private fun setDesign(d: ObjectDesign.Design) = ObjectDesign.save(this, d)

    /** Settings → Home app, in a word or two: NEXUS (closed for now, perhaps), or the phone's own. */
    private fun homeAppName(): String = when {
        !HomeMode.isDefault(this) -> "Phone's own"
        !HomeMode.isOn(this) -> "NEXUS (closed)"
        else -> "NEXUS"
    }

    /** Opened from its icon while closed: "ask" (the default) asks before NEXUS is your home screen again; "always" doesn't ask. */
    private fun iconMakesHome() = prefs.getString("iconHome", "ask") == "always"

    /**
     * Settings → Home app: which home screen the phone uses, and the way back to the phone's own one. Android only
     * lets you change the Home app yourself, on its own settings screen, so NEXUS explains and opens that screen.
     */
    private fun homeAppSettings() {
        val isHome = HomeMode.isDefault(this)
        val closed = isHome && !HomeMode.isOn(this)
        val other = phoneHomeLabel()
        val msg = when {
            !isHome -> "Your phone uses ${other.replaceFirstChar { it.uppercase() }} as its Home app. NEXUS opens from its icon."
            closed -> "NEXUS is your phone's Home app, but it's closed for now: Home goes to $other until you open NEXUS again."
            else -> "NEXUS is your phone's Home app: Home always brings you here."
        }
        val opts = ArrayList<NexusUi.Option>()
        if (!isHome) opts.add(NexusUi.Option("Make NEXUS my home screen", primary = true) { openHomeSettings() })
        else {
            opts.add(NexusUi.Option("Switch to $other", primary = true, more = true, sub = "Stop using NEXUS as your home screen") { askPhoneHome() })
            if (!closed) opts.add(NexusUi.Option("Close NEXUS for now", sub = "Home goes to $other until you open NEXUS again") { askClose() })
        }
        opts.add(NexusUi.Option.header("When NEXUS is closed"))
        opts.add(NexusUi.Option("Home screen to use", value = normalHomeName(), more = true) { chooseNormalHome() })
        opts.add(NexusUi.Option("Opening NEXUS from its icon", value = if (iconMakesHome()) "Makes it home" else "Asks first",
            sub = "Whether it becomes your home screen again") {
            prefs.edit().putString("iconHome", if (iconMakesHome()) "ask" else "always").apply()
            homeAppSettings()
        })
        opts.add(NexusUi.Option.header("About"))
        opts.add(NexusUi.Option("How the Home app works", more = true) {
            info("How the Home app works",
                "• Close NEXUS (for now): NEXUS stays your Home app, but Home takes you to $other. Open NEXUS from its icon when you want it back.\n\n" +
                    "• Switch to $other: your phone's own home screen becomes the Home app again, in Android's settings. NEXUS stays installed with everything you've set up, and opens from its icon like any app.\n\n" +
                    "• If anything ever goes wrong, your phone's Settings → Apps → Default apps → Home app always lets you choose a different home screen.",
                back = { homeAppSettings() })
        })
        NexusUi.panel(this, "Home app", msg, opts, cancel = "Back", back = { homeSettings() })
    }

    /** Back to the phone's own home screen for good (until NEXUS is chosen again): explained, then Android's Home app setting. */
    private fun askPhoneHome() {
        val other = phoneHomeLabel()
        NexusUi.panel(this, "Use $other?",
            "Android only lets you change the Home app yourself. On the next screen, choose ${other.replaceFirstChar { it.uppercase() }}.\n\n" +
                "NEXUS stays installed with all your apps, styles and settings. Open it any time from its icon, and make it your home screen again in Settings → Home app.",
            listOf(NexusUi.Option("Open the Home app setting", primary = true) {
                // Until it's switched, Home already goes to the phone's own home screen
                HomeMode.setOn(this, false)
                switchingHomeAt = System.currentTimeMillis()
                NexusUi.dismissAll(this)
                homeAppSetting()
            }), cancel = "Back", back = { homeAppSettings() })
    }

    private var switchingHomeAt = 0L

    /** Asks once the start-up show has finished (and not over the guide or another panel). */
    private fun askHomeAgainSoon() {
        hub.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            if (hub.booting) { askHomeAgainSoon(); return@postDelayed }
            if (!NexusUi.anyOpen(this) && tutorial.visibility != android.view.View.VISIBLE && shouldAskHomeAgain()) askHomeAgain()
        }, 400)
    }

    /** Opened from its icon after being closed: NEXUS as home again? */
    private fun askHomeAgain() {
        NexusUi.panel(this, "Use NEXUS as your home screen again?",
            "You closed NEXUS earlier, so Home goes to ${phoneHomeLabel()}. You can look around NEXUS either way.",
            listOf(NexusUi.Option("Yes, use NEXUS", primary = true) {
                HomeMode.setOn(this, true); NexusUi.note(this, "NEXUS is your home screen again")
            }), cancel = "Not now")
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_LOCK_PHOTO) { if (resultCode == RESULT_OK) data?.data?.let { saveLockPhoto(it) }; return }
        if (requestCode != REQ_HOME) return
        if (HomeMode.isDefault(this)) { NexusUi.note(this, "NEXUS is now your home screen"); return }
        // Answered instantly = Android has stopped asking (it was declined before): open the setting instead
        if (android.os.SystemClock.uptimeMillis() - homeAskedAt < 700) homeAppSetting()
    }

    /** The home screen NEXUS goes back to when it's closed, by name (for Settings). */
    private fun normalHomeName(): String {
        val cur = HomeMode.normalHome(this)
        return try { HomeMode.otherHomes(this).firstOrNull { it.second == cur }?.first } catch (_: Exception) { null } ?: "Phone's own"
    }

    private fun chooseNormalHome() {
        val homes = HomeMode.otherHomes(this)
        if (homes.isEmpty()) { NexusUi.note(this, "No other home screen found"); return }
        val current = HomeMode.normalHome(this)
        NexusUi.panel(this, "Your normal home screen", "Where NEXUS takes you when you close it.",
            homes.map { h -> NexusUi.Option(h.first, value = if (h.second == current) "✓" else null) { HomeMode.setNormalHome(this, h.second); homeAppSettings() } },
            cancel = "Back", back = { homeAppSettings() })
    }

    /**
     * Sets the phone's home-screen wallpaper to NEXUS's deep blue, so the split second Android shows
     * its own screens (like recent apps) looks like NEXUS instead of the old home screen.
     */
    private fun askWallpaper() {
        NexusUi.panel(this, "Match wallpaper to NEXUS?",
            "Your phone briefly shows its wallpaper when Android opens its own screens (like the square button). " +
                "This sets your wallpaper to NEXUS's deep blue so those moments look like NEXUS too.\n\n" +
                "You can pick a different wallpaper any time in your phone's wallpaper settings.",
            listOf(NexusUi.Option("Home screen only", primary = true) { setNexusWallpaper(lock = false) },
                NexusUi.Option("Home and lock screen") { setNexusWallpaper(lock = true) }), cancel = "Back", back = { homeScreenSettings() })
    }

    /** Something went wrong inside the Recent Apps helper (NEXUS kept running): show the details to copy. */
    private fun reportProblem() {
        val f = App.reportFile(this)
        val problems = try { if (f.exists()) f.readText() else "" } catch (_: Exception) { "" }
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "?" }
        val text = "NEXUS $version, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n" +
            "Lock screen: " + (if (LockActivity.enabled(this)) "ON" else "OFF") + ", helper: " + (if (helperRunning()) "running" else "not running") +
            ", home: " + (if (HomeMode.isDefault(this)) "NEXUS" else "other") + "\n\n" +
            (if (problems.isNotBlank()) "PROBLEMS\n$problems\n" else "No problems noted.\n\n") +
            "LOCK SCREEN LOG (newest last)\n" + LockTrace.text(this).takeLast(5000)
        val opts = ArrayList<NexusUi.Option>()
        opts.add(NexusUi.Option("Copy the details", primary = true) {
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("NEXUS problem", text))
            NexusUi.note(this, "Copied. Paste it into your message.")
        })
        if (problems.isNotBlank()) opts.add(NexusUi.Option("Clear noted problems") { f.delete(); NexusUi.note(this, "Noted problems cleared") })
        NexusUi.panel(this, "Report a problem", "If something isn't working (for example the lock screen), copy these details " +
            "and include them when you report it. They only list what NEXUS did and when; nothing personal.", opts, cancel = "Back", back = { helpSettings() })
    }

    /** NEXUS lock screen: explanation and on/off. */
    private fun lockSettings() {
        val on = LockActivity.enabled(this)
        val helper = Recents.serviceOn(this)
        val access = NexusNotifications.granted(this)
        val back = { lockSettings() }
        val opts = ArrayList<NexusUi.Option>()
        if (!helper) opts.add(NexusUi.Option("Turn on the Recent Apps helper first", primary = true, more = true) { openAppsSettings() })
        opts.add(NexusUi.Option("NEXUS lock screen", value = onOff(on), primary = helper && !on) {
            prefs.edit().putBoolean("lockScreen", !on).apply()
            NexusAccessibility.instance?.refreshCover()
            lockSettings()
            NexusUi.note(this, if (!on) "NEXUS lock screen on. Turn your screen off and on to see it." else "NEXUS lock screen off", long = !on)
        })
        opts.add(NexusUi.Option.header("Look"))
        opts.add(NexusUi.Option("Background", value = LockActivity.background(this).let { k -> if (k == "home") "Home style" else LockActivity.BACKGROUNDS.first { it.first == k }.second }, more = true) {
            chooseLockBackground()
        })
        val music = LockActivity.musicOn(this)
        if (access) opts.add(NexusUi.Option("Music playing", value = onOff(music), sub = "Album art, play, pause and skip") {
            prefs.edit().putBoolean("lockMusic", !music).apply()
            NexusNotifications.refresh()
            lockSettings()
        })
        opts.add(NexusUi.Option.header("Notifications"))
        if (!access) opts.add(NexusUi.Option("Show notifications and music", value = "Allow access", more = true) { askNotificationAccess(back = back) })
        else {
            val mode = NexusNotifications.mode(this)
            val name = when (mode) { "content" -> "All content"; "private" -> "Hide sensitive"; else -> "Off" }
            opts.add(NexusUi.Option("Notifications", value = name, sub = "Tap one to open it, swipe it sideways to clear it") {
                NexusNotifications.setMode(this, when (mode) { "content" -> "private"; "private" -> "off"; else -> "content" })
                lockSettings()
            })
            opts.add(NexusUi.Option("Send a test notification") { sendTestNotification() })
        }
        opts.add(NexusUi.Option.header("Timing"))
        val off = LockActivity.offAfterSec(this)
        opts.add(NexusUi.Option("Screen turns off after", value = if (off > 0) "$off seconds" else "Phone's timeout") {
            prefs.edit().putInt("lockOffSec", when (off) { 8 -> 15; 15 -> 30; 30 -> 0; else -> 8 }).apply()
            lockSettings()
        })
        val toHome = LockActivity.unlockToHome(this)
        opts.add(NexusUi.Option("After unlocking", value = if (toHome) "NEXUS home" else "Where you were") {
            prefs.edit().putBoolean("unlockToHome", !toHome).apply()
            lockSettings()
        })
        opts.add(NexusUi.Option("About the lock screen", more = true) {
            info("About the lock screen",
                "When your screen turns on, NEXUS shows its own lock screen (clock, date, battery) on top of your phone's. " +
                "Swipe up and your phone's normal PIN, pattern or fingerprint unlock appears, so your phone stays just as secure. " +
                "It never covers calls or alarms, and the camera is still on the phone's lock screen underneath. " +
                "Left alone, it fades out and the screen turns off.\n\n" +
                "Notifications follow the same privacy rules as your phone's lock screen: apps set to stay off the lock screen " +
                "never appear, and with Hide sensitive, private notifications only show the app's name. Tap one, unlock, and it " +
                "opens; swipe one sideways to clear it.\n\n" +
                "Music playing: what's on in Apple Music (or any music app) shows with its album art; play, pause and skip work " +
                "without unlocking, and tapping the song unlocks and opens it.\n\nNothing is stored or sent anywhere.", back)
        })
        NexusUi.panel(this, "Lock screen", "Sits on top of your phone's own lock screen: your PIN, pattern or fingerprint still unlocks it.",
            opts, cancel = "Back", back = { homeSettings() })
    }

    /** A page that only explains something, with Back. */
    private fun info(title: String, text: String, back: () -> Unit) =
        NexusUi.panel(this, title, text, emptyList(), cancel = "Back", back = back)

    /** Settings → Lock screen → Background: one of NEXUS's, or a photo of your own (picked with the phone's photo picker). */
    private fun chooseLockBackground() {
        val cur = LockActivity.background(this)
        val hasPhoto = LockActivity.photoFile(this).exists()
        val opts = ArrayList<NexusUi.Option>()
        val keys = ArrayList<String>()
        fun mark(k: String) { for ((j, o) in opts.withIndex()) if (keys[j] != "pick") o.setValue(if (keys[j] == k) "✓" else "") }
        for ((k, name) in LockActivity.BACKGROUNDS) {
            if (k == "photo" && !hasPhoto) continue
            keys.add(k)
            opts.add(NexusUi.Option(name, value = if (k == cur) "✓" else "") { LockActivity.setBackground(this, k); mark(k) })
        }
        keys.add("pick")
        opts.add(NexusUi.Option(if (hasPhoto) "Pick a different photo…" else "Pick a photo…", more = true) { NexusUi.dismissAll(this); pickLockPhoto() })
        NexusUi.panel(this, "Lock screen background",
            "Turn your screen off and on to see it. A photo stays on your phone only, softly darkened behind the clock so " +
                "everything reads.", opts, cancel = "Back", onSelect = false, back = { lockSettings() })
    }

    /** The phone's own photo picker (no permission needed: NEXUS only gets the one photo you pick). */
    private fun pickLockPhoto() {
        val i = if (android.os.Build.VERSION.SDK_INT >= 33) Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*")
                else Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        try { startActivityForResult(i, REQ_LOCK_PHOTO) }
        catch (_: Exception) {
            try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_LOCK_PHOTO) }
            catch (_: Exception) { NexusUi.note(this, "Couldn't open your photos") }
        }
    }

    /** Keeps a screen-sized copy of the picked photo (the right way up) for the lock screen. */
    private fun saveLockPhoto(uri: android.net.Uri) {
        val app = applicationContext
        val dm = resources.displayMetrics
        val longSide = max(dm.widthPixels, dm.heightPixels).coerceAtLeast(1280)
        NexusUi.note(this, "Setting your lock screen photo…")
        Bg.thread {
            val ok = try {
                // How big it is, then read it at about screen size
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                app.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= longSide) sample *= 2
                var bmp = app.contentResolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: throw IllegalStateException("unreadable")
                // Turned the way the camera held it
                val turn = try {
                    app.contentResolver.openInputStream(uri)?.use { s ->
                        when (android.media.ExifInterface(s).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                            6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
                        }
                    } ?: 0f
                } catch (_: Exception) { 0f }
                if (turn != 0f) bmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(turn) }, true)
                val f = LockActivity.photoFile(app)
                java.io.FileOutputStream(f).use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
                true
            } catch (_: Throwable) { false }
            runOnUiThread {
                if (ok) { LockActivity.setBackground(app, "photo"); NexusUi.note(this, "Lock screen photo set. Turn your screen off and on to see it", long = true); chooseLockBackground() }
                else NexusUi.note(this, "That photo couldn't be used")
            }
        }.start()
    }

    /** Shows (or hides) the Back / Home / Recent buttons in the chosen order, and makes room for them. */
    private fun applyNavBar() {
        val o = NavBar.order(this)
        val on = o != "off"
        navBar.arrange(o)
        navBar.visibility = if (on) android.view.View.VISIBLE else android.view.View.GONE
        // Same height as the phone's own button bar, so the buttons sit in the same place here and in your apps
        val px = NavBar.heightPx(this)
        if (navBar.layoutParams.height != px) navBar.layoutParams = navBar.layoutParams.apply { height = px }
        val inset = if (on) px.toFloat() else 0f
        hub.navInset = inset
        drawer.setBottomInset(inset.toInt())
        // Hidden during the start-up show, then they fade in
        if (on && hub.booting) {
            navBar.alpha = 0f
            val check = object : Runnable { override fun run() {
                if (isDestroyed) return
                if (hub.booting) window.decorView.postDelayed(this, 250) else navBar.animate().alpha(1f).setDuration(400).start()
            } }
            window.decorView.postDelayed(check, 250)
        } else navBar.alpha = 1f
    }

    /** A NEXUS notification to try the lock screen and status bar with. It arrives after 5 seconds. */
    private fun sendTestNotification() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
            return
        }
        val nm = getSystemService(android.app.NotificationManager::class.java) ?: return
        try {
            nm.createNotificationChannel(android.app.NotificationChannel(NexusNotifications.TEST_CHANNEL, "NEXUS test notifications",
                android.app.NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A test notification, sent from NEXUS settings"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            })
        } catch (_: Exception) {}
        NexusUi.note(this, "A test notification arrives in 5 seconds. Turn your screen off now to see it on the NEXUS lock screen.", long = true)
        val app = applicationContext
        android.os.Handler(mainLooper).postDelayed({
            try {
                val open = android.app.PendingIntent.getActivity(app, 7, app.packageManager.getLaunchIntentForPackage(app.packageName),
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
                val n = android.app.Notification.Builder(app, NexusNotifications.TEST_CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_nexus)
                    .setContentTitle("NEXUS test notification")
                    .setContentText("This is how your notifications look on the NEXUS lock screen. Tap it to open NEXUS.")
                    .setVisibility(android.app.Notification.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .build()
                app.getSystemService(android.app.NotificationManager::class.java)?.notify(4242, n)
            } catch (_: Exception) {}
        }, 5000)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_NOTIFY) return
        if (grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) sendTestNotification()
        else NexusUi.note(this, "NEXUS needs permission to send notifications for the test")
    }

    /** Says what to do on Android's Notification access page before going there (it can't be explained once you're there). */
    private fun askNotificationAccess(back: () -> Unit = { lockSettings() }) {
        NexusUi.panel(this, "Notification access",
            "With access, your newest notifications show as boxes at the top of the home screen, NEXUS's status bar shows " +
                "which apps have notifications, and the NEXUS lock screen can show them if you use it. Nothing is stored or sent anywhere.\n\n" +
                "On the next screen, switch on NEXUS notifications, then come back.\n\n" +
                "If Android says \"Restricted setting\", open NEXUS's App info below, tap ⋮ at the top right, choose " +
                "Allow restricted settings, then try again.",
            listOf(NexusUi.Option("Continue", primary = true) { openNotificationAccess() },
                NexusUi.Option("Open App info") { openAppInfo() }),
            cancel = "Back", back = back)
    }

    /** Android's Notification access page for NEXUS (where it can be allowed or taken away). */
    private fun openNotificationAccess() {
        val cn = android.content.ComponentName(this, NexusNotifications::class.java).flattenToString()
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30)
                startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, cn))
            else startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Exception) {
            try { startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (_: Exception) {}
        }
    }

    private fun setNexusWallpaper(lock: Boolean) {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(720); val h = dm.heightPixels.coerceAtLeast(1280)
        Bg.thread {
            val ok = try {
                val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(b)
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(Color.rgb(3, 6, 18), Color.rgb(8, 16, 42), Color.rgb(2, 4, 12)), null, android.graphics.Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
                val step = 40 * dm.density
                p.strokeWidth = 1f; p.color = Color.argb(14, 140, 190, 255)
                var x = 0f; while (x < w) { c.drawLine(x, 0f, x, h.toFloat(), p); x += step }
                var y = 0f; while (y < h) { c.drawLine(0f, y, w.toFloat(), y, p); y += step }
                p.shader = android.graphics.RadialGradient(w / 2f, h * 0.45f, w * 0.9f, intArrayOf(Color.argb(70, 40, 90, 220), Color.TRANSPARENT), null, android.graphics.Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
                val wm = android.app.WallpaperManager.getInstance(this)
                val which = android.app.WallpaperManager.FLAG_SYSTEM or (if (lock) android.app.WallpaperManager.FLAG_LOCK else 0)
                if (android.os.Build.VERSION.SDK_INT >= 24) wm.setBitmap(b, null, true, which) else wm.setBitmap(b)
                b.recycle()
                true
            } catch (_: Exception) { false }
            runOnUiThread { NexusUi.note(this, if (ok) "Wallpaper set" else "Couldn't set the wallpaper") }
        }.start()
    }

    private fun onOff(b: Boolean) = if (b) "On" else "Off"

    /** The gear: NEXUS settings, in a few plain sections (each opens its own page; Back returns here). */
    private fun homeSettings() {
        val isHome = HomeMode.isDefault(this)
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" }
        val helper = when {
            Recents.serviceOn(this) && helperRunning() -> "On"
            Recents.serviceOn(this) -> "Stopped"
            else -> "Off"
        }
        val back = { homeSettings() }
        NexusUi.panel(this, "Settings", "NEXUS $version", listOfNotNull(
            if (!isHome) NexusUi.Option("Make NEXUS my home screen", primary = true) { openHomeSettings() } else null,
            NexusUi.Option.header("Home screen"),
            NexusUi.Option("Home style", value = styleName(), more = true) { chooseHomeStyle(back = back) },
            NexusUi.Option("Spinning objects", value = ObjectDesign.summary(), more = true) { objectSettings() },
            NexusUi.Option("Performance", value = if (prefs.getBoolean("reducedMotion", true)) "Balanced" else "Full effects", more = true) { performanceSettings() },
            NexusUi.Option("Layout & wallpaper", more = true) { homeScreenSettings() },
            NexusUi.Option("App order", value = if (alphabetical()) "A–Z" else "Your own") { toggleAlphabetical(back = back) },
            NexusUi.Option("Notifications", value = notifSummary(), more = true) { notificationSettings(back = back) },
            NexusUi.Option.header("Sound"),
            NexusUi.Option("Sounds & music", value = soundSummary(), more = true) { soundSettings() },
            NexusUi.Option.header("Phone"),
            NexusUi.Option("Home app", value = homeAppName(), more = true) { homeAppSettings() },
            NexusUi.Option("Lock screen", value = onOff(LockActivity.enabled(this)), more = true) { lockSettings() },
            NexusUi.Option("Recent Apps helper", value = helper, more = true) { openAppsSettings() },
            NexusUi.Option("Buttons in apps", value = onOff(NexusAccessibility.appButtonsOn(this)), more = true) { buttonSettings() },
            NexusUi.Option.header("More"),
            NexusUi.Option("Help & guide", more = true) { helpSettings() },
            NexusUi.Option("Device info & tests", more = true) { openSystem() },
            NexusUi.Option("Close NEXUS", danger = true) { askClose() }
        ), cancel = "Done")
    }

    /** Settings → Performance: tune the home screen for smooth everyday use. */
    private fun performanceSettings() {
        val reduced = prefs.getBoolean("reducedMotion", true)
        NexusUi.panel(this, "Performance",
            "Balanced mode limits decorative background animation while keeping app launches, scrolling and touch feedback responsive.",
            listOf(
                NexusUi.Option("Balanced (recommended)", value = if (reduced) "✓" else "") {
                    prefs.edit().putBoolean("reducedMotion", true).apply()
                    hub.reducedMotion = true
                    performanceSettings()
                },
                NexusUi.Option("Full effects", value = if (!reduced) "✓" else "") {
                    prefs.edit().putBoolean("reducedMotion", false).apply()
                    hub.reducedMotion = false
                    performanceSettings()
                }
            ), cancel = "Back", back = { homeSettings() })
    }
    /** Settings → Layout & wallpaper (the style itself is Settings → Home style). */
    private fun homeScreenSettings() {
        val isHome = HomeMode.isDefault(this)
        NexusUi.panel(this, "Layout & wallpaper", null, listOfNotNull(
            if (isHome) null else NexusUi.Option("Make NEXUS my home screen", primary = true) { openHomeSettings() },
            NexusUi.Option("Style", value = styleName(), more = true) { chooseHomeStyle() },
            if (homeStyle() != "tiles") null else NexusUi.Option("Grid size", value = prefs.getString("grid", "4x6")!!.replace("x", " × "), more = true) { chooseGrid() },
            NexusUi.Option("Match wallpaper to NEXUS", more = true, sub = "Sets your phone's wallpaper to NEXUS's") { askWallpaper() },
            if (hub.games.isEmpty()) null else NexusUi.Option("Remove all apps from home screen", danger = true) { askClearHome() }
        ), cancel = "Back", back = { homeSettings() })
    }

    /** What NEXUS shows of your notifications on the home screen, in a word or two (for the Settings lists). */
    private fun notifSummary(): String {
        if (!NexusNotifications.granted(this)) return "Allow access"
        val boxes = NexusNotifications.boxesOn(this); val icons = NexusNotifications.barOn(this)
        return when { boxes && icons -> "Boxes & icons"; boxes -> "Boxes"; icons -> "Icons"; else -> "Off" }
    }

    /** Settings → Notifications: the boxes at the top of the home screen and the icons in the status bar. */
    private fun notificationSettings(back: () -> Unit) {
        if (!NexusNotifications.granted(this)) { askNotificationAccess(back = back); return }
        val boxes = NexusNotifications.boxesOn(this); val icons = NexusNotifications.barOn(this)
        val here = { notificationSettings(back) }
        NexusUi.panel(this, "Notifications", "Only shown while your phone is unlocked. Nothing is stored or sent anywhere.",
            listOf(
                NexusUi.Option("Boxes on the home screen", value = onOff(boxes), sub = "Newest at the top; tap to open, swipe sideways to clear") {
                    NexusNotifications.setBoxesOn(this, !boxes); hub.notifBoxes = !boxes; here()
                },
                NexusUi.Option("Icons in the status bar", value = onOff(icons), sub = "Which apps have notifications") {
                    NexusNotifications.setBarOn(this, !icons); hub.notifIcons = !icons; here()
                },
                NexusUi.Option("About notifications", more = true) {
                    info("About notifications",
                        "Boxes: your notifications at the top of the home screen, newest first. Swipe up and down on them to scroll " +
                        "through, tap one to open it, swipe it sideways to clear it. They scroll away with your apps.\n\n" +
                        "Icons: which apps have notifications, in NEXUS's status bar.\n\n" +
                        "Swiping down from the top (or tapping the status bar) brings your phone's notification panel. " +
                        "The NEXUS lock screen's notifications are set in Settings → Lock screen.", here)
                }
            ), cancel = "Back", back = back)
    }

    /** Settings → Buttons in apps. */
    private fun buttonSettings() {
        NexusUi.panel(this, "Buttons in apps",
            "NEXUS's Back, Home and Recent buttons in place of the phone's own while you use your apps. They need the phone's " +
                "3-button navigation, and step aside for full-screen videos and games, the lock screen and TalkBack.",
            listOf(
                NexusUi.Option("Buttons in apps", value = onOff(NexusAccessibility.appButtonsOn(this))) { toggleAppButtons() },
                NexusUi.Option("Button order", value = NavBar.name(NavBar.order(this)), sub = "Also for NEXUS's own screens") {
                    NavBar.setOrder(this, NavBar.next(NavBar.order(this))); applyNavBar()
                    NexusAccessibility.instance?.refreshAppButtons(); buttonSettings()
                }
            ), cancel = "Back", back = { homeSettings() })
    }

    /** Settings: the sounds in a word or two. */
    private fun soundSummary(): String {
        val music = Ambience.enabled(this)
        return when {
            Sfx.on && music -> Ambience.styleName(this)
            music -> Ambience.styleName(this) + ", no clicks"
            Sfx.on -> "Clicks only"
            else -> "Off"
        }
    }

    /** Settings → Sounds & music: each sound picked from a list (tap to hear it), and how loud. */
    private fun soundSettings() {
        val menu = Sfx.on; val music = Ambience.enabled(this)
        fun click(id: String) = SoundBank.name(SoundBank.CLICK_IDS, SoundBank.CLICK_NAMES, id)
        NexusUi.panel(this, "Sounds & music", "Tap a sound to choose it; you'll hear each one as you pick it.", listOfNotNull(
            NexusUi.Option.header("Menu sounds"),
            NexusUi.Option("Menu sounds", value = onOff(menu)) { Sfx.setOn(this, !menu); soundSettings() },
            if (!menu) null else NexusUi.Option("Scrolling", value = click(Sfx.scrollId), more = true) { chooseSound(Sfx.SCROLL) },
            if (!menu) null else NexusUi.Option("Tapping", value = click(Sfx.tapId), more = true) { chooseSound(Sfx.TAP) },
            if (!menu) null else NexusUi.Option("Opening an app", value = SoundBank.name(SoundBank.OPEN_IDS, SoundBank.OPEN_NAMES, Sfx.openId), more = true) { chooseSound(Sfx.OPEN) },
            if (!menu) null else NexusUi.Option("Volume", value = Sfx.dots(Sfx.volume), more = true) { chooseVolume(music = false) },
            NexusUi.Option.header("Home screen music"),
            NexusUi.Option("Music", value = if (music) Ambience.styleName(this) else "Off", more = true) { chooseMusic() },
            if (!music) null else NexusUi.Option("Volume", value = Sfx.dots(Ambience.volume(this)), more = true) { chooseVolume(music = true) }
        ), cancel = "Back", back = { homeSettings() })
    }

    /** Picking the scrolling, tapping or opening sound: each plays as it's tapped, and the panel stays open. */
    private fun chooseSound(kind: Int) {
        val open = kind == Sfx.OPEN
        val ids = if (open) SoundBank.OPEN_IDS else SoundBank.CLICK_IDS
        val names = if (open) SoundBank.OPEN_NAMES else SoundBank.CLICK_NAMES
        val title = when (kind) { Sfx.SCROLL -> "Scrolling sound"; Sfx.TAP -> "Tapping sound"; else -> "Opening an app" }
        val opts = ArrayList<NexusUi.Option>()
        for (i in ids.indices) opts.add(NexusUi.Option(names[i], value = if (ids[i] == Sfx.choice(kind)) "✓" else "", sound = false) {
            Sfx.setChoice(this, kind, ids[i])
            if (ids[i] != "off") sfx.preview(kind, ids[i])
            for ((j, o) in opts.withIndex()) o.setValue(if (j == i) "✓" else "")
        })
        NexusUi.panel(this, title, "Tap one to hear it. The one with ✓ is in use.", opts,
            cancel = "Back", onSelect = false, back = { soundSettings() })
    }

    /** Picking the home screen music (or none): it switches as you tap, so you hear it at once. */
    private fun chooseMusic() {
        val ids = SoundBank.BG_IDS.toList() + "off"
        val names = SoundBank.BG_NAMES.toList() + "Off"
        fun cur() = if (Ambience.enabled(this)) Ambience.style(this) else "off"
        val opts = ArrayList<NexusUi.Option>()
        for (i in ids.indices) opts.add(NexusUi.Option(names[i], value = if (ids[i] == cur()) "✓" else "", sound = false) {
            if (ids[i] == "off") { Ambience.setEnabled(this, false); ambience.stop() }
            else {
                val was = Ambience.enabled(this)
                Ambience.setEnabled(this, true); Ambience.setStyle(this, ids[i])
                ambience.restyle(); if (!was) ambience.start()
            }
            for ((j, o) in opts.withIndex()) o.setValue(if (j == i) "✓" else "")
        })
        NexusUi.panel(this, "Home screen music",
            "Plays softly while you're on the home screen, on your media volume, and pauses for music, videos, calls and " +
                "alarms. Tap one to hear it.", opts, cancel = "Back", onSelect = false, back = { soundSettings() })
    }

    /** How loud the menu sounds (or the music) are: five steps, heard as you tap. */
    private fun chooseVolume(music: Boolean) {
        val now = if (music) Ambience.volume(this) else Sfx.volume
        val opts = ArrayList<NexusUi.Option>()
        for (i in Sfx.LEVELS.indices) {
            val v = Sfx.LEVELS[i]
            opts.add(NexusUi.Option(Sfx.LEVEL_NAMES[i], value = Sfx.dots(v) + if (i == Sfx.level(now)) "  ✓" else "     ", sound = false) {
                if (music) { Ambience.setVolume(this, v); ambience.refreshVolume() }
                else { Sfx.setVolume(this, v); sfx.preview(Sfx.TAP, Sfx.tapId.takeIf { it != "off" } ?: "glass", v) }
                for ((j, o) in opts.withIndex()) o.setValue(Sfx.dots(Sfx.LEVELS[j]) + if (j == i) "  ✓" else "     ")
            })
        }
        NexusUi.panel(this, if (music) "Music volume" else "Menu sounds volume",
            "Of your phone's media volume. Tap one to hear it.", opts, cancel = "Back", onSelect = false, back = { soundSettings() })
    }


    /** Settings → Help. */
    private fun helpSettings() {
        NexusUi.panel(this, "Help & guide", null, listOf(
            NexusUi.Option("How it works", more = true, sub = "Everything NEXUS does, in short") { howItWorks() },
            NexusUi.Option("Guided tour", more = true, sub = "The welcome steps again") { showTutorial() },
            NexusUi.Option("Report a problem", more = true, sub = "Details to copy and send") { reportProblem() }
        ), cancel = "Back", back = { homeSettings() })
    }

    private fun howItWorks() {
        NexusUi.panel(this, "How it works",
            "• While NEXUS is open, Home brings you back to NEXUS. Pressing Home on NEXUS goes back to the top of the list.\n" +
                "• Tap an app once to choose it, and again to open it. Hold an app for its shortcuts, App info, Remove and Uninstall; hold and drag to move it.\n" +
                "• Tap ALL APPS to see every app. Type to search; Enter opens the top match.\n" +
                "• Tap ADD APP to add apps to NEXUS: tick as many as you like, then tap ADD.\n" +
                "• Swipe down from the top (or tap the top bar) for your phone's notification panel. With Notification access, the top bar shows which apps have notifications and the newest show as boxes at the top of the home screen: tap to open, swipe sideways to clear (Settings → Notifications).\n" +
                "• Settings → Home style: List (one app per line), Data grid (glass blocks with spinning icons), Archive (3D blocks in a gray room), Dashboard (big sliding panels), Desktop (icons and a taskbar) or Tiles. Settings → App order: A–Z or your own.\n" +
                "• Settings → Sounds & music: pick the scrolling, tapping and opening sounds and the home screen music, and how loud each is.\n" +
                "• Recent Apps (the square button, once the helper is on): tap a card to switch to that app, swipe it up to close the app, or tap beside the cards to go home. With no apps open, it takes you to the home screen. Android only lets its own recent apps screen fully close apps, so NEXUS opens that screen behind Recent Apps and presses Close for you, right away (switch this off under Recent Apps helper).\n" +
                "• Buttons in apps: NEXUS's Back, Home and Recent buttons in place of the phone's own (needs 3-button navigation).\n" +
                "• Settings → Spinning objects: the shape and material of the objects that turn behind Settings and above the List home screen. Object Studio has 29 shapes and 12 materials (one, or a mix), colours, twist and stretch, arrangements (a ring, two rings, a spiral, drifting or a centerpiece), glow, sparkle and float, ready-made themes, shapes you draw yourself, and saved designs.\n" +
                "• Settings → Home app → Close NEXUS for now: Home goes to your phone's own home screen until you open NEXUS again from its icon.\n\n" +
                "To stop using NEXUS as your home screen, choose Settings → Home app → Switch, and pick your phone's own home screen on the next screen. (Your phone's Settings → Apps → Default apps → Home app does the same.)",
            emptyList(), cancel = "Back", back = { helpSettings() })
    }

    /** The home screen's style: "ps2" (the List style), "grid" (the data grid), "archive", "dash" (Dashboard), "desk" (Desktop) or "tiles". */
    private fun homeStyle(): String = prefs.getString("homeStyle", "ps2").let { if (it != null && it in listOf("grid", "tiles", "archive", "dash", "desk", "terminal")) it else "ps2" }

    private fun styleName(s: String = homeStyle()) = when (s) {
        "grid" -> "Data grid"; "tiles" -> "Tiles"; "archive" -> "Archive"; "dash" -> "Dashboard"; "desk" -> "Desktop"; "terminal" -> "Terminal"; else -> "List"
    }

    /** How the home screen draws each style (the dashboard scrolls like the list; the archive and desktop tap like the data grid). */
    private fun styleFlags(s: String) {
        hub.objectsOnHome = prefs.getBoolean("objHome", true)
        hub.ps2Menu = s == "ps2" || s == "dash" || s == "terminal"
        hub.dataGrid = s == "grid" || s == "archive" || s == "desk"
        hub.archive = s == "archive"; hub.dashboard = s == "dash"; hub.desktop = s == "desk"; hub.terminal = s == "terminal"
    }

    /**
     * The sounds made for a style (the dashboard's airy blips and swoosh and its bright music; the desktop's clicks,
     * ding and soft chords), switched on with it. Null: the style keeps whatever sounds are chosen.
     */
    private fun styleSounds(s: String): Array<String>? = when (s) {
        "dash" -> arrayOf("airy", "airy", "swoosh", "dash")
        "desk" -> arrayOf("soft", "mouse", "ding", "desk")
        else -> null
    }

    /** Settings → Home style: the list, the data grid, the archive or tiles (switches as you tap). */
    /**
     * Settings → Home style: a strip of picture cards along the bottom of the screen, with the home screen in plain
     * view above it, so each style shows the moment it's tapped.
     */
    private fun chooseHomeStyle(back: () -> Unit = { homeScreenSettings() }) {
        val keys = listOf("ps2", "grid", "archive", "dash", "desk", "tiles", "terminal")
        val about = mapOf(
            "ps2" to "One app per line",
            "grid" to "Glass blocks",
            "archive" to "3D blocks, gray room",
            "dash" to "Big sliding panels",
            "desk" to "Icons and a taskbar",
            "tiles" to "Tiles in sizes you pick",
            "terminal" to "Green phosphor command console")
        NexusUi.sheet(this, "Home style", listOf(NexusUi.Tab("Styles", {
            keys.map { k -> NexusUi.Card(styleName(k), about[k], picture = { iv -> iv.setImageBitmap(stylePicture(k)) }, chosen = { homeStyle() == k }) {
                if (homeStyle() != k) applyHomeStyle(k)
            } }
        })), done = back)
    }

    /** A little picture of a home style (its background and the shape of its layout), for the Home style cards. */
    private val stylePics = HashMap<String, android.graphics.Bitmap>()
    private fun stylePicture(k: String): android.graphics.Bitmap = stylePics.getOrPut(k) {
        val d = resources.displayMetrics.density
        val w = (40 * d); val h = (56 * d)
        val b = android.graphics.Bitmap.createBitmap(w.toInt(), h.toInt(), android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        c.clipPath(android.graphics.Path().apply { addRoundRect(android.graphics.RectF(0f, 0f, w, h), 6 * d, 6 * d, android.graphics.Path.Direction.CW) })
        StyleBackdrop.draw(c, w, h, d, when (k) { "archive" -> "archive"; "dash" -> "dash"; "desk" -> "desk"; else -> "nexus" })
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val r = android.graphics.RectF()
        fun box(l: Float, t: Float, rr: Float, bb: Float, col: Int, rad: Float = 2f) { p.color = col; r.set(l * w, t * h, rr * w, bb * h); c.drawRoundRect(r, rad * d, rad * d, p) }
        val glass = Color.argb(90, 150, 200, 255); val lit = Color.argb(200, 170, 215, 255)
        when (k) {
            "ps2" -> for (i in 0 until 5) box(0.14f, 0.24f + i * 0.12f, 0.86f, 0.31f + i * 0.12f, if (i == 2) lit else glass)
            "grid" -> for (y in 0 until 3) for (x in 0 until 3) box(0.12f + x * 0.27f, 0.22f + y * 0.2f, 0.32f + x * 0.27f, 0.36f + y * 0.2f, if (x == 1 && y == 1) lit else glass)
            "archive" -> for (y in 0 until 2) for (x in 0 until 2) {
                val l = 0.18f + x * 0.38f; val t = 0.3f + y * 0.26f
                box(l, t, l + 0.26f, t + 0.16f, Color.argb(220, 150, 156, 166), 1f)
                box(l + 0.04f, t - 0.05f, l + 0.3f, t, Color.argb(220, 200, 205, 214), 1f)
            }
            "dash" -> { box(0.1f, 0.2f, 0.9f, 0.48f, Color.argb(200, 150, 220, 130), 4f); box(0.1f, 0.54f, 0.9f, 0.8f, Color.argb(110, 210, 240, 220), 4f) }
            "desk" -> { for (y in 0 until 3) for (x in 0 until 3) box(0.14f + x * 0.26f, 0.14f + y * 0.2f, 0.3f + x * 0.26f, 0.26f + y * 0.2f, Color.argb(200, 220, 235, 255), 2.5f)
                box(0f, 0.9f, 1f, 1f, Color.argb(200, 10, 20, 40), 0f) }
            "terminal" -> {
                box(0.08f, 0.12f, 0.92f, 0.88f, Color.rgb(1, 8, 4), 1f)
                for (i in 0 until 5) box(0.14f, 0.22f + i * 0.11f, 0.86f, 0.27f + i * 0.11f, if (i == 1) Color.rgb(25, 170, 85) else Color.rgb(8, 72, 38), 0f)
            }
            else -> { box(0.1f, 0.2f, 0.9f, 0.4f, glass, 3f); box(0.1f, 0.44f, 0.48f, 0.66f, lit, 3f); box(0.52f, 0.44f, 0.9f, 0.66f, glass, 3f); box(0.1f, 0.7f, 0.9f, 0.85f, glass, 3f) }
        }
        b
    }

    private fun applyHomeStyle(s: String) {
        prefs.edit().putString("homeStyle", s).apply()
        styleFlags(s)
        hub.styleChanged()
        // Its own sounds come with it (they can still be changed in Sounds & music)
        styleSounds(s)?.let { set ->
            Sfx.setChoice(this, Sfx.SCROLL, set[0]); Sfx.setChoice(this, Sfx.TAP, set[1]); Sfx.setChoice(this, Sfx.OPEN, set[2])
            if (Ambience.style(this) != set[3]) { Ambience.setStyle(this, set[3]); if (Ambience.enabled(this)) ambience.restyle() }
            sfx.preview(Sfx.OPEN, set[2])
            NexusUi.note(this, styleName(s) + " sounds on. Change them any time in Sounds & music")
        }
    }

    /** NEXUS buttons in all apps: on or off. It needs the helper, and the phone's 3-button navigation. */
    private fun toggleAppButtons() {
        if (NexusAccessibility.appButtonsOn(this)) { NexusAccessibility.setAppButtons(this, false); buttonSettings(); return }
        if (!Recents.serviceOn(this) || !helperRunning()) {
            NexusUi.panel(this, "NEXUS buttons in all apps",
                "This uses NEXUS's helper (the one behind Recent Apps). Turn the helper on first, then switch this on here.",
                listOf(NexusUi.Option("Turn on helper", primary = true) { openAccessibility() }), cancel = "Back", back = { buttonSettings() })
            return
        }
        if (NavBar.order(this) == "off") { NavBar.setOrder(this, "brh"); applyNavBar() }
        NexusAccessibility.setAppButtons(this, true)
        buttonSettings()
        NexusUi.note(this,
            if (NexusAccessibility.threeButtonNav(this)) "NEXUS's buttons now take the place of the phone's in your apps"
            else "Your phone uses gesture navigation: NEXUS's buttons appear in your apps once it's set to 3-button navigation (in the phone's Settings, search \"navigation\")",
            long = true)
    }

    private fun hideBars() {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        try {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(android.view.WindowInsets.Type.systemBars())
                it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } catch (_: Exception) {}
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
        // Back in front: the home screen only rests if something really covers it (never left paused by mistake)
        if (hasFocus && ::hub.isInitialized && hub.covered && !hub.stillCovered()) {
            hub.covered = false
            LockTrace.log(this, "home screen was marked covered with nothing over it: carried on")
        }
        // (The notification shade came down over NEXUS, or went away: its status row comes back once the phone's is gone)
        if (::hub.isInitialized) hub.focusChanged(hasFocus)
    }

    override fun onStop() {
        super.onStop()
        // Left for an app (e.g. a notification was opened): NEXUS's status row and buttons are simply there next time
        if (::hub.isInitialized) hub.phoneBarsGone()
    }

    /** A still picture of this screen as it stands (null if it wouldn't match what comes back: All Apps open etc). */
    private fun stillPicture(): android.graphics.Bitmap? {
        if (isDestroyed || !::hub.isInitialized || hub.booting || drawer.isOpen || tutorial.visibility == android.view.View.VISIBLE) return null
        val b = hub.still() ?: return null
        if (navBar.visibility == android.view.View.VISIBLE && navBar.height > 0)
            NavBar.drawPicture(android.graphics.Canvas(b), b.width.toFloat(), b.height.toFloat(), NavBar.order(this),
                resources.displayMetrics.density, navBar.height.toFloat())
        return b
    }

    override fun onDestroy() {
        if (home?.get() === this) home = null
        try { getSystemService(android.content.pm.LauncherApps::class.java)?.unregisterCallback(appsChanged) } catch (_: Exception) {}
        window.decorView.removeCallbacks(reloadApps)
        if (NexusUi.onPanels != null && home?.get() == null) NexusUi.onPanels = null
        ambience.release()
        super.onDestroy()
        sfx.release()
    }

    /** An app was installed, updated or removed: refresh the tiles, All Apps and Recent Apps' names and icons. */
    private val reloadApps = Runnable {
        if (isFinishing || isDestroyed) return@Runnable
        drawer.load()
        addCountdownTileOnce()
        if (::hub.isInitialized) refresh()
        loadCountdown()
    }

    /** Reads your countdown from the Countdown app (in the background), for its live tile. */
    private fun loadCountdown() {
        Bg.thread {
            val info = CountdownLink.read(applicationContext)
            runOnUiThread { if (::hub.isInitialized) hub.countdown = info }
        }.start()
    }

    /**
     * A newly installed NEXUS starts with an empty home screen: nothing is placed on it for you (NEXUS's own games
     * and the Countdown included, even if they're installed), and nothing comes back from an old NEXUS's backup
     * either. Add what you want with ADD APP. A NEXUS that's being updated keeps its list as it is, unless nobody
     * ever put anything on it themselves (only NEXUS did). Decided once per install: the mark is kept where
     * Android's backups don't go, so a reinstall starts empty again.
     */
    private fun startEmptyOnce() {
        try {
            // (Second mark: lists Android brought back from another phone's NEXUS backup before NEXUS stopped being
            // backed up are cleared once too)
            val mark = java.io.File(noBackupFilesDir, "home_started")
            val mark2 = java.io.File(noBackupFilesDir, "home_started2")
            if (mark.exists() && mark2.exists()) return
            mark.createNewFile(); mark2.createNewFile()
            val pi = packageManager.getPackageInfo(packageName, 0)
            val newInstall = pi.firstInstallTime == pi.lastUpdateTime
            val untouched = !prefs.contains("order") && customPkgs().all { it == CountdownLink.PKG }
            val recent = System.currentTimeMillis() - pi.firstInstallTime < 14L * 24 * 60 * 60 * 1000
            val fresh = newInstall || untouched || recent
            if (fresh) {
                clearHomeList()
                LockTrace.log(this, "home screen: starts empty (" + when {
                    newInstall -> "new install"; untouched -> "nothing added yet"; else -> "installed recently: list from a backup cleared"
                } + ")")
            }
            // Starting settings: someone new to NEXUS gets the quiet, hands-off ones (no background sound, the phone's
            // own buttons in apps) and turns the rest on in Settings. A NEXUS already in use keeps what it had.
            val e = prefs.edit()
            for (key in listOf("ambience", "appButtons")) if (fresh || !prefs.contains(key)) e.putBoolean(key, !fresh)
            e.apply()
            NexusAccessibility.instance?.refreshAppButtons()
        } catch (_: Exception) {}
    }

    /** Takes every app off the home screen (they stay on the phone); ADD APP puts back the ones wanted. */
    private fun clearHomeList() {
        prefs.edit().remove("custom").remove("order")
            .putString("hiddenGames", builtIn.joinToString(",") { it.pkg })
            .putBoolean("countdownTileAdded", true).apply()
        entries.clear()
    }

    /** Settings → Home screen → Remove all apps: asks first. */
    private fun askClearHome() {
        NexusUi.panel(this, "Remove all apps?",
            "This takes every app off NEXUS's home screen. The apps stay on your phone, and you can add the ones you " +
                "want back with ADD APP.", listOf(
                NexusUi.Option("Remove all", danger = true) {
                    clearHomeList(); refresh()
                    NexusUi.note(this, "Home screen cleared. Tap ADD APP to add apps")
                }
            ), cancel = "Back", back = { homeScreenSettings() })
    }

    /** The first time NEXUS finds the Countdown app, it gets a tile (just once: remove it like any other tile). */
    private fun addCountdownTileOnce() {
        if (prefs.getBoolean("countdownTileAdded", false)) return
        if (packageManager.getLaunchIntentForPackage(CountdownLink.PKG) == null) return
        val custom = customPkgs()
        val edit = prefs.edit().putBoolean("countdownTileAdded", true)
        if (CountdownLink.PKG !in custom) edit.putString("custom", (custom + CountdownLink.PKG).joinToString(","))
        edit.apply()
    }
    private val appsChanged = object : android.content.pm.LauncherApps.Callback() {
        private fun changed(pkgs: Array<out String>?) {
            pkgs?.forEach { AppCache.forget(it); forgetApp(it) }
            window.decorView.removeCallbacks(reloadApps)
            window.decorView.postDelayed(reloadApps, 400)
        }
        override fun onPackageAdded(packageName: String, user: android.os.UserHandle) = changed(arrayOf(packageName))
        override fun onPackageRemoved(packageName: String, user: android.os.UserHandle) {
            // Really uninstalled (Android reports updates separately): forget it in Recent Apps too
            if (user == android.os.Process.myUserHandle()) {
                Recents.remove(this@MainActivity, packageName)
                // and its saved picture goes too
                try { NexusAccessibility.snapFile(this@MainActivity, packageName).delete() } catch (_: Exception) {}
            }
            changed(arrayOf(packageName))
        }
        override fun onPackageChanged(packageName: String, user: android.os.UserHandle) = changed(arrayOf(packageName))
        override fun onPackagesAvailable(packageNames: Array<out String>, user: android.os.UserHandle, replacing: Boolean) = changed(packageNames)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: android.os.UserHandle, replacing: Boolean) = changed(packageNames)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isHomeIntent(intent) && intent?.getBooleanExtra("fromApp", false) != true) {
            // Home pressed: NEXUS mode on = stay in / come back to NEXUS; off = normal home screen
            if (!HomeMode.isOn(this) && HomeMode.goNormalHome(this)) return
            leftForApp = android.os.SystemClock.uptimeMillis() - pausedAt > 700
            // The list glides back to the top only when Home is pressed while you're looking at the home screen
            // itself. Coming home after closing apps, or from Recent Apps (NEXUS's or the phone's), it stays where
            // you left it. (Asked before Recent Apps is put away just below.)
            val onHome = !leftForApp && pausedAt - resumedAt > 300 && !NexusAccessibility.homeCoveredRecently()
            // Home pressed from an app: apps swiped away in Recent Apps earlier get closed fully now
            NexusAccessibility.hideRecents()
            if (leftForApp) NexusAccessibility.closeWhenHome()
            goHome(onScreen = onHome)
            // Back from an app with the phone's own Home button: the home screen shows at once on NEXUS's cover
            // while the phone's slide back plays underneath (already done if NEXUS's own Home button was used)
            // (A cross-fade into a picture of this screen when there is one, rather than a dip into the dark)
            if (leftForApp && !NexusAccessibility.busyClosing && !NexusAccessibility.veiling)
                NexusAccessibility.instance?.let { it.fadeFor(NexusAccessibility.FADE_HOME, it.homePicture(), 60L) }
            return
        }
        // Opened from its icon or back from one of the apps
        if (intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true && shouldAskHomeAgain()) askHomeAgainSoon()
        else HomeMode.setOn(this, true)
        leftForApp = true // brought back from one of the apps
    }

    /** Android has finished animating this screen into place (e.g. after Home): NEXUS's picture of it can make way. */
    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        NexusAccessibility.instance?.homeSettled()
    }

    /** Android is short of memory while NEXUS is in the background: let go of the tile pictures (read again on return). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && ::hub.isInitialized) hub.releasePictures()
    }

    override fun onResume() {
        super.onResume()
        resumedAt = android.os.SystemClock.uptimeMillis()
        // (No fade-in while NEXUS closes apps under its cover: the cover is already showing this screen)
        if (::hub.isInitialized) { refresh(); hub.resumed(leftForApp && !NexusAccessibility.busyClosing && !NexusAccessibility.veiling && !NexusAccessibility.recentsShowing) }
        loadCountdown()
        leftForApp = false
        hideBars()
        // The helper may have measured the phone's own button bar since: match it
        if (::navBar.isInitialized && navBar.visibility == android.view.View.VISIBLE && navBar.layoutParams.height != NavBar.heightPx(this)) applyNavBar()
        ambience.start()
        // Back from Android's Home app setting without switching: say how it's done (once)
        if (switchingHomeAt != 0L) {
            if (System.currentTimeMillis() - switchingHomeAt < 15 * 60_000L && HomeMode.isDefault(this))
                window.decorView.postDelayed({ if (!isFinishing) NexusUi.note(this, "NEXUS is still your Home app. To switch, choose ${phoneHomeLabel()} in that setting.", long = true) }, 500)
            switchingHomeAt = 0L
        }
        // If Android has stopped the helper, the NEXUS lock screen and Recent Apps can't work: say so, once
        window.decorView.removeCallbacks(checkHelper)
        window.decorView.postDelayed(checkHelper, 2500)
    }

    /** Is the Recent Apps helper actually running (not just switched on)? */
    private fun helperRunning(): Boolean {
        if (NexusAccessibility.running) return true
        return try {
            val am = getSystemService(android.view.accessibility.AccessibilityManager::class.java)
            am?.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.any { it.resolveInfo?.serviceInfo?.packageName == packageName } == true
        } catch (_: Exception) { false }
    }

    private val checkHelper = Runnable {
        if (helperWarned || isFinishing || !hasWindowFocus()) return@Runnable
        val needed = LockActivity.enabled(this) || prefs.getBoolean("replaceRecents", true)
        if (needed && Recents.serviceOn(this) && !helperRunning()) {
            helperWarned = true
            NexusUi.panel(this, "The Recent Apps helper stopped",
                "Android has stopped NEXUS's helper, so the NEXUS lock screen and Recent Apps can't show until it's back on.\n\n" +
                    "Tap Fix it, choose NEXUS Recent Apps, switch it off and back on, and tap Allow.",
                listOf(NexusUi.Option("Fix it", primary = true) { openAccessibility() }), cancel = "Not now")
        } else if (!prefs.getBoolean("appButtonsOffered", false) && !NexusAccessibility.appButtonsOn(this) && helperRunning() &&
            HomeMode.isDefault(this) && NexusAccessibility.threeButtonNav(this) && NavBar.order(this) != "off" &&
            !hub.booting && tutorial.visibility != android.view.View.VISIBLE) {
            // New: offered once (it's up to you; it can be changed any time in NEXUS settings)
            prefs.edit().putBoolean("appButtonsOffered", true).apply()
            NexusUi.panel(this, "NEXUS buttons in your apps",
                "NEXUS's Back, Home and Recent buttons can take the place of the phone's own while you use any app, so they look the same everywhere.\n\n" +
                    "They step aside for full-screen videos and games, the lock screen and TalkBack. You can change this any time in NEXUS settings.",
                listOf(NexusUi.Option("Turn on", primary = true) {
                    NexusAccessibility.setAppButtons(this, true)
                    NexusUi.note(this, "NEXUS's buttons now take the place of the phone's in your apps")
                }), cancel = "Not now")
        }
    }

    companion object {
        private var home: java.lang.ref.WeakReference<MainActivity>? = null

        /**
         * Back to the plain home screen while NEXUS itself is on screen (Home in Recent Apps opened over NEXUS, or
         * Recent with no apps open): panels, All apps and Phone settings close, as the Home button does.
         */
        fun showHome() {
            SystemActivity.closeIfOpen()
            StudioActivity.closeIfOpen()
            val m = home?.get() ?: return
            if (!m.isDestroyed) m.goHome(onScreen = false)
        }

        /** NEXUS Recent Apps, from a NEXUS screen (the Recent button). */
        fun openRecents(a: Activity) {
            // In NEXUS's own layer: at once, nothing for Android to open
            if (NexusAccessibility.showRecents()) return
            // No apps open (and the helper is on, so the list is up to date): the home screen, which says so
            if (Recents.serviceOn(a) && !SwitcherView.anyOpen(a)) {
                showHome()
                HubView.noteNothingOpen()
                @Suppress("DEPRECATION") a.window.decorView.announceForAccessibility("No open apps")
                return
            }
            NexusAccessibility.instance?.fadeFor(NexusAccessibility.FADE_RECENTS, null, 90L)
            // (Under NEXUS's fade, with no slide of the phone's own: the cards glide in as the fade lifts)
            a.startActivity(Intent(a, SwitcherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION), Transitions.app(a.window.decorView, solidSplash = true))
        }
        /** A still picture of the NEXUS home screen as it stands (null if not available), for the cover. */
        fun homeStill(): android.graphics.Bitmap? = try { home?.get()?.stillPicture() } catch (_: Throwable) { null }

        /** The "helper stopped" note is shown at most once each time NEXUS starts. */
        @Volatile private var helperWarned = false
        private const val REQ_HOME = 41
        private const val REQ_LOCK_PHOTO = 42
        private const val REQ_NOTIFY = 42
    }

    private fun open(g: GameEntry) {
        if (packageManager.getLaunchIntentForPackage(g.pkg) != null) {
            // Cross-fade into the app
            // The app opens out of the tile that was tapped
            val opts = if (!hub.launchRect.isEmpty) Transitions.grow(hub, hub.launchRect) else Transitions.app(hub)
            hub.launchRect.setEmpty()
            // NEXUS's own quick fade covers the opening (instead of the phone's slide-in)
            val veiled = NexusAccessibility.instance?.veilForLaunch(g.pkg, null, 90L) == true
            if (AppActions.open(this, g.pkg, null, opts)) leftForApp = true
            else if (veiled) NexusAccessibility.instance?.cancelVeil()
            return
        }
        // Uninstalled a moment ago (before NEXUS heard): say so, and it leaves the list
        NexusUi.note(this, "${g.name} isn't installed any more")
        forgetApp(g.pkg)
        refresh()
    }

    /** The start-up chime follows Menu sounds, and stays quiet while the phone is on silent or vibrate. */
    private fun chimeAllowed(): Boolean = Sfx.on &&
        (try { (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).ringerMode } catch (_: Exception) { android.media.AudioManager.RINGER_MODE_NORMAL }) ==
            android.media.AudioManager.RINGER_MODE_NORMAL

    /** A soft, airy start-up chord that swells in and fades away (generated, no sound files). */
    private fun playChime() {
        try {
            val rate = 22050
            val secs = 4.5f
            val n = (rate * secs).toInt()
            val buf = ShortArray(n)
            val notes = floatArrayOf(220f, 277.18f, 329.63f, 415.3f, 554.37f, 880f)
            val gains = floatArrayOf(0.22f, 0.18f, 0.18f, 0.14f, 0.1f, 0.05f)
            for (i in 0 until n) {
                val t = i.toFloat() / rate
                val env = min(1f, t / 1.3f) * exp(-(t / 2.2f).let { it * it }) * 1.6f
                var v = 0f
                for (k in notes.indices) {
                    val f = notes[k]
                    // Two slightly detuned voices per note for a shimmering pad
                    v += gains[k] * (sin(2 * PI * f * t).toFloat() + sin(2 * PI * f * 1.004 * t + k).toFloat()) * 0.5f
                }
                // A faint high sparkle that arrives a moment later
                v += 0.04f * sin(2 * PI * 1760.0 * t).toFloat() * min(1f, kotlin.math.max(0f, t - 0.8f)) * exp(-t * 1.2f)
                buf[i] = (v * env * 0.45f * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(n * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(buf, 0, n)
            track.play()
            Thread.sleep((secs * 1000).toLong() + 200)
            track.release()
        } catch (_: Exception) {
        }
    }
}
