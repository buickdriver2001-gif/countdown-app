package com.gamehub.app

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * First-run guide (shown once; replay it from ⚙ → Tutorial). Explains NEXUS, sets it as Home,
 * turns on Recent Apps, and explains how to go back to the phone's original launcher.
 */
@SuppressLint("ViewConstructor")
class TutorialView(private val a: Activity, private val sfx: Sfx, private val actions: Actions) : FrameLayout(a) {

    interface Actions {
        fun setHome()
        fun appInfo()
        fun accessibility()
        fun notificationAccess()
        fun done()
    }

    private class Page(val step: String, val title: String, val body: String, val buttons: List<Pair<String, () -> Unit>> = emptyList())

    private val d = resources.displayMetrics.density
    private val terminal: Boolean get() = NexusUi.terminal(a)
    private val accent: Int get() = if (terminal) Color.rgb(92, 235, 125) else NexusUi.BLUE
    private val primaryText: Int get() = if (terminal) Color.rgb(180, 255, 194) else NexusUi.TEXT
    private val mutedText: Int get() = if (terminal) Color.rgb(66, 160, 86) else NexusUi.MUTED
    private val pages = listOf(
        Page("01", "Welcome to NEXUS",
            "NEXUS is a new home screen for your phone: your favourite apps and games in one place, with a look of its own.\n\nThis quick guide takes about a minute."),
        Page("02", "Your apps",
            "• Tap an app once to choose it, then tap it again to open it.\n• Hold an app and drag it to move it.\n• Hold an app without moving it for its shortcuts, App info, Remove and Uninstall (and its tile size, with the Tiles style).\n• Tap ADD APP at the bottom, tick as many apps as you like, then tap ADD.\n\nIn Settings (the gear):\n• Home style: List (one app per line), Data grid (glass blocks with spinning icons), Archive (3D blocks in a gray room), Dashboard (big sliding panels), Desktop (icons and a taskbar) or Tiles.\n• Spinning objects: the shape and material of the objects that turn behind Settings. Object Studio has many more shapes, themes and arrangements, and lets you draw your own.\n• App order: A–Z, or your own order (kept while A–Z is on)."),
        Page("03", "All apps",
            "Tap ALL APPS at the bottom to see every app on your phone. Search at the top; games are listed first; hold an app for more options.\n\nSettings → System has live battery, memory, storage and temperature, device details, hardware tests (screen, touch, vibration, speaker), a flashlight and shortcuts to the phone's own settings."),
        Page("04", "Notifications",
            "• NEXUS's top bar shows the icons of apps with notifications.\n• Your newest notifications show as boxes at the top of the home screen. Tap one to open it, swipe it sideways to clear it, swipe up and down on them when there are more. They scroll away with your apps.\n\nThese need Notification access: tap the button below and switch on NEXUS notifications. They only show while your phone is unlocked, and nothing is stored or sent anywhere. Settings → Notifications turns the boxes and icons on or off.",
            listOf("Allow notification access" to { actions.notificationAccess() })),
        Page("05", "Make NEXUS your home",
            "So pressing Home takes you to NEXUS:\n\n1. Tap the button below.\n2. Choose NEXUS as your Home app.\n\nNEXUS stays your home until you close it (see step 08).",
            listOf("Set NEXUS as Home" to { actions.setHome() })),
        Page("06", "Recent apps (square button)",
            "Your recent apps as NEXUS cards: press the square button. Tap a card to switch to that app; swipe a card up to close the app; tap beside the cards to go home.\n\nTo turn it on:\n1. Tap Turn on helper, choose NEXUS Recent Apps and switch it on.\n2. If Android says \"Restricted setting\", tap Allow restricted settings below, then tap ⋮ at the top right and choose Allow restricted settings. (Newer Android asks this for apps installed from a download.)\n3. Tap Turn on helper again and switch it on.\n\nThe helper notices which apps you open so they appear in Recent Apps. It never takes pictures of your screen (cards are made from each app's icon), and nothing is ever sent anywhere. You can skip this step; everything else works without it.",
            listOf("Turn on helper" to { actions.accessibility() }, "Allow restricted settings" to { actions.appInfo() })),
        Page("07", "NEXUS lock screen (optional)",
            "Settings → Lock screen shows NEXUS's own clock screen whenever your screen turns on.\n\nSwipe up and your phone's normal PIN, pattern or fingerprint unlock appears, so your phone stays just as secure. It never covers calls or alarms. Needs the Recent Apps helper from step 06."),
        Page("08", "Closing NEXUS & going back",
            "• To use your normal home screen for a while: open Settings (the gear) in NEXUS, then Home app → Close NEXUS for now. Open NEXUS from its icon when you want it back.\n\n• To stop using NEXUS as your home screen: Settings → Home app → Switch, then choose your phone's own home screen on the next screen. NEXUS stays installed and opens from its icon. (Your phone's Settings → Apps → Default apps → Home app does the same.)",
            listOf("Open Home app settings" to { actions.setHome() })),
        Page("09", "You're all set",
            "You can see this guide again any time in Settings → Help → Tutorial.\n\nEnjoy NEXUS.")
    )
    private var page = 0

    private val stepView = TextView(a)
    private val titleView = TextView(a)
    private val bodyView = TextView(a)
    private val buttonBox = LinearLayout(a)
    private lateinit var panelView: LinearLayout
    private lateinit var dividerView: View
    private val dots = LinearLayout(a)
    private val back = TextView(a)
    private val next = TextView(a)

    init {
        isClickable = true
        elevation = 40 * d
        setBackgroundColor(if (terminal) Color.argb(245, 0, 8, 2) else Color.argb(235, 2, 4, 14))
        val panel = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = NexusUi.glass(d, 12f, strong = true, terminal = terminal)
            setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (18 * d).toInt())
        }
        panelView = panel
        stepView.apply { setTextColor(accent); textSize = 12f; letterSpacing = 0.4f; typeface = NexusUi.light }
        titleView.apply { setTextColor(primaryText); textSize = 22f; letterSpacing = 0.12f; typeface = NexusUi.light; setPadding(0, (6 * d).toInt(), 0, (12 * d).toInt()) }
        bodyView.apply { setTextColor(mutedText); textSize = 15f; typeface = NexusUi.light; setLineSpacing(0f, 1.25f) }
        panel.addView(stepView)
        panel.addView(titleView)
        dividerView = View(a).apply { setBackgroundColor(if (terminal) Color.argb(190, 48, 180, 78) else Color.argb(150, 140, 190, 255)) }
        panel.addView(dividerView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * d).toInt().coerceAtLeast(1)).apply { bottomMargin = (14 * d).toInt() })
        panel.addView(ScrollView(a).apply { addView(bodyView) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        buttonBox.orientation = LinearLayout.VERTICAL
        panel.addView(buttonBox)
        dots.apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, (16 * d).toInt(), 0, (10 * d).toInt()) }
        panel.addView(dots)
        val nav = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        back.apply { setTextColor(NexusUi.MUTED); textSize = 14f; letterSpacing = 0.2f; typeface = NexusUi.light; setPadding((8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt())
            setOnClickListener { if (page > 0) { sfx.tick(); page--; show() } else { sfx.tick(); actions.done() } } }
        next.apply { setTextColor(Color.WHITE); textSize = 14f; letterSpacing = 0.25f; typeface = NexusUi.light; gravity = Gravity.CENTER
            background = GradientDrawable().apply { cornerRadius = 22 * d; colors = if (terminal) intArrayOf(Color.rgb(0, 75, 25), Color.rgb(0, 28, 8)) else intArrayOf(Color.rgb(70, 130, 245), Color.rgb(40, 85, 200))
                setStroke((1 * d).toInt().coerceAtLeast(1), if (terminal) accent else Color.argb(180, 190, 220, 255)) }
            setPadding((22 * d).toInt(), (12 * d).toInt(), (22 * d).toInt(), (12 * d).toInt())
            setOnClickListener { sfx.confirm(); if (page < pages.size - 1) { page++; show() } else actions.done() } }
        nav.addView(back)
        nav.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        nav.addView(next)
        panel.addView(nav)
        val m = (18 * d).toInt()
        addView(panel, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { setMargins(m, (48 * d).toInt(), m, (36 * d).toInt()) })
        if (terminal) addView(TerminalFx.Overlay(a), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        show()
    }

    private fun show() {
        panelView.background = NexusUi.glass(d, 12f, strong = true, terminal = terminal)
        setBackgroundColor(if (terminal) Color.argb(245, 0, 8, 2) else Color.argb(235, 2, 4, 14))
        stepView.setTextColor(accent); titleView.setTextColor(primaryText); bodyView.setTextColor(mutedText); back.setTextColor(mutedText)
        dividerView.setBackgroundColor(if (terminal) Color.argb(190, 48, 180, 78) else Color.argb(150, 140, 190, 255))
        next.setTextColor(Color.WHITE)
        next.background = GradientDrawable().apply { cornerRadius = 22 * d; colors = if (terminal) intArrayOf(Color.rgb(0, 75, 25), Color.rgb(0, 28, 8)) else intArrayOf(Color.rgb(70, 130, 245), Color.rgb(40, 85, 200)); setStroke((1 * d).toInt().coerceAtLeast(1), if (terminal) accent else Color.argb(180, 190, 220, 255)) }
        val p = pages[page]
        stepView.text = "STEP ${p.step} / 0${pages.size}"
        titleView.text = p.title.uppercase()
        bodyView.text = p.body
        buttonBox.removeAllViews()
        for ((label, act) in p.buttons) buttonBox.addView(TextView(a).apply {
            text = label; setTextColor(NexusUi.TEXT); textSize = 15f; typeface = NexusUi.light; letterSpacing = 0.06f
            gravity = Gravity.CENTER; minHeight = (48 * d).toInt(); background = NexusUi.glass(d, 8f, strong = true, terminal = terminal)
            setOnClickListener { sfx.confirm(); act() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * d).toInt() }
        })
        dots.removeAllViews()
        for (i in pages.indices) dots.addView(View(a).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (i == page) { if (terminal) Color.rgb(90, 245, 125) else Color.rgb(170, 210, 255) } else { if (terminal) Color.argb(70, 45, 155, 70) else Color.argb(80, 140, 190, 255) }) }
        }, LinearLayout.LayoutParams((if (i == page) 9 else 6) * d.toInt(), (if (i == page) 9 else 6) * d.toInt()).apply { leftMargin = (4 * d).toInt(); rightMargin = (4 * d).toInt() })
        back.text = if (page == 0) "SKIP" else "BACK"
        next.text = if (page == pages.size - 1) "START" else "NEXT"
        alpha = 0.6f; animate().alpha(1f).setDuration(180).start()
    }

    /** Replay from the start. */
    fun restart() { page = 0; show() }
}
