package com.starwake.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity(), GameView.Listener {

    private lateinit var game: GameView
    private lateinit var save: Save
    private var audio: Sound? = null
    private val d by lazy { resources.displayMetrics.density }
    private fun dp(v: Float) = (v * d).toInt()

    private lateinit var titlePanel: View
    private lateinit var hangarPanel: View
    private lateinit var settingsPanel: View
    private lateinit var howPanel: View
    private lateinit var pausePanel: View
    private lateinit var overPanel: View
    private var shown: View? = null
    private var returnTo: View? = null
    /** True once the current run's score and shards have been added to the totals. */
    private var banked = true

    private lateinit var titleStats: TextView
    private lateinit var hangarShards: TextView
    private val hangarRows = ArrayList<() -> Unit>()
    private lateinit var overScore: TextView
    private lateinit var overDetail: TextView
    private lateinit var overBest: TextView

    private val cyan = 0xFF4DE8FF.toInt()
    private val soft = 0xFFB9C6E4.toInt()
    private val mint = 0xFF5CFFD0.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (App.crashFile(this).exists()) {
            startActivity(Intent(this, CrashActivity::class.java))
            finish()
            return
        }
        save = Save(this)
        Haptics.enabled = save.vibration
        val a = Sound(this)
        a.effectsOn = save.sound
        a.load()
        audio = a

        game = GameView(this, this)
        game.audio = a
        game.effects = save.effects

        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF050A1E.toInt())
        root.addView(game, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        titlePanel = buildTitle().also { root.addView(it) }
        hangarPanel = buildHangar().also { root.addView(it) }
        settingsPanel = buildSettings().also { root.addView(it) }
        howPanel = buildHow().also { root.addView(it) }
        pausePanel = buildPause().also { root.addView(it) }
        overPanel = buildOver().also { root.addView(it) }
        setContentView(root)
        hideStatusBar()
        LaunchFade.attach(this, "STARWAKE")
        show(titlePanel)
    }

    override fun onResume() {
        super.onResume()
        if (!::game.isInitialized) return
        hideStatusBar()
        game.running = true
        updateMusic()
    }

    override fun onPause() {
        super.onPause()
        if (!::game.isInitialized) return
        if (game.mode == GameView.Mode.PLAYING && !game.paused) pauseGame()
        game.running = false
        audio?.music(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        audio?.release()
        audio = null
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!::game.isInitialized) return
        // (Pulling down the notifications mid-fight pauses the game, so nothing hits you while you look)
        if (!hasFocus && game.mode == GameView.Mode.PLAYING && !game.paused) pauseGame()
        if (hasFocus) hideStatusBar()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!::game.isInitialized) {
            @Suppress("DEPRECATION") super.onBackPressed()
            return
        }
        when (shown) {
            hangarPanel, settingsPanel, howPanel -> show(returnTo ?: titlePanel)
            pausePanel -> resumeGame()
            overPanel -> toTitle()
            titlePanel -> @Suppress("DEPRECATION") super.onBackPressed()
            else -> if (game.mode == GameView.Mode.PLAYING) pauseGame() else show(titlePanel)
        }
    }

    /** Only the status bar is hidden (a swipe down brings it back); the navigation buttons always stay. */
    private fun hideStatusBar() {
        if (Build.VERSION.SDK_INT >= 30) {
            val c = window.insetsController ?: return
            c.hide(WindowInsets.Type.statusBars())
            c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
    }

    /** Starwake's music plays unless it's turned off, or something else (your own music, a video) is already playing. */
    private fun updateMusic() {
        val a = audio ?: return
        if (!save.music) {
            a.music(false)
            return
        }
        if (a.musicPlaying) return
        a.music(!otherMediaPlaying())
    }

    private fun otherMediaPlaying(): Boolean = try {
        val am = getSystemService(AudioManager::class.java)
        am != null && am.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA }
    } catch (_: Exception) {
        false
    }

    // ------------------------------------------------------------------ playing

    private fun play() {
        game.newRun(save, showTips = !save.tipsSeen)
        banked = false
        show(null)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun pauseGame() {
        if (game.mode != GameView.Mode.PLAYING) return
        game.paused = true
        show(pausePanel)
    }

    private fun resumeGame() {
        show(null)
        game.paused = false
    }

    private fun toTitle() {
        game.toTitle()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        show(titlePanel)
    }

    override fun onPauseRequested() = pauseGame()

    /** Adds the run's shards and score to what's saved (once per run). Returns true for a new best score. */
    private fun bank(w: World): Boolean {
        if (banked) return false
        banked = true
        save.shards = save.shards + w.shardsRun
        val best = w.score > save.best
        if (best) save.best = w.score
        if (w.wave > save.bestWave) save.bestWave = w.wave
        save.tipsSeen = true
        return best
    }

    override fun onGameOver(w: World) {
        val best = bank(w)
        if (isFinishing || game.mode != GameView.Mode.OVER) return
        overScore.text = String.format(Locale.US, "%,d", w.score)
        val bosses = when (w.bossesBeaten) {
            0 -> ""
            1 -> "  ·  1 boss beaten"
            else -> "  ·  ${w.bossesBeaten} bosses beaten"
        }
        overDetail.text = "Reached wave ${w.wave}$bosses\n◆ ${w.shardsRun} shards collected  (you have ${save.shards})"
        overBest.text = if (best) "New best score!" else String.format(Locale.US, "Best: %,d", save.best)
        overBest.setTextColor(if (best) 0xFFFFD84D.toInt() else soft)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        show(overPanel)
    }

    private fun confirm(title: String, message: String, yes: String, action: () -> Unit) {
        if (isFinishing) return
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(yes) { _, _ -> action() }
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
    }

    // ------------------------------------------------------------------ building blocks

    private fun text(s: CharSequence, sp: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    }

    private fun box(fill: Int, edge: Int, radius: Float = 16f) = GradientDrawable().apply {
        cornerRadius = radius * d
        setColor(fill)
        setStroke(dp(1f).coerceAtLeast(1), edge)
    }

    private fun pressable(primary: Boolean) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), box(0xE6206A94.toInt(), 0xFF9AF2FF.toInt()))
        addState(
            intArrayOf(),
            if (primary) box(0xD912496B.toInt(), cyan) else box(0xC70E1A30.toInt(), 0x804D7FBF.toInt())
        )
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit) = text(label, 17f, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(54f)
        setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
        background = pressable(primary)
        isClickable = true
        isFocusable = true
        contentDescription = label
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10f)
        }
    }

    private fun card(body: String): View = text(body, 15f, 0xFFDCE6FF.toInt()).apply {
        setLineSpacing(dp(3f).toFloat(), 1f)
        background = box(0xB30E1A30.toInt(), 0x554D7FBF)
        setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10f)
        }
    }

    private fun heading(s: String) = text(s, 30f, bold = true).apply {
        letterSpacing = 0.12f
        setPadding(0, 0, 0, dp(4f))
    }

    private fun columnWidth() = minOf(resources.displayMetrics.widthPixels, dp(460f))

    /**
     * A full-screen menu over the game. Only its own buttons do anything (tapping around them does nothing), and
     * when it has a [back] action, its Back button stays pinned at the bottom, outside the scrolling part.
     */
    private fun panel(alpha: Int, back: (() -> Unit)?, build: (LinearLayout) -> Unit): FrameLayout {
        val frame = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(alpha, 4, 8, 22), Color.argb(minOf(255, alpha + 30), 2, 3, 12))
            )
        }
        val width = columnWidth()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22f), dp(30f), dp(22f), dp(16f))
        }
        build(col)
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(FrameLayout(this@MainActivity).apply {
                addView(col, FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            })
        }
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (back != null) {
            val bar = FrameLayout(this).apply { setPadding(0, dp(4f), 0, dp(16f)) }
            bar.addView(
                button("Back") { back() },
                FrameLayout.LayoutParams(width - dp(44f), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL)
            )
            outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        frame.addView(outer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return frame
    }

    private fun show(p: View?) {
        for (v in listOf(titlePanel, hangarPanel, settingsPanel, howPanel, pausePanel, overPanel)) {
            v.visibility = if (v === p) View.VISIBLE else View.GONE
        }
        shown = p
        if (p === titlePanel) refreshTitle()
        if (p === hangarPanel) refreshHangar()
    }

    private fun openFrom(from: View, p: View) {
        returnTo = from
        show(p)
    }

    // ------------------------------------------------------------------ title

    private fun buildTitle(): View {
        val frame = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }
        val width = columnWidth()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22f), dp(56f), dp(22f), dp(20f))
        }
        val logo = text("STARWAKE", 40f, 0xFFE6FCFF.toInt(), bold = true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.28f
            setShadowLayer(18f * d, 0f, 0f, cyan)
        }
        col.addView(logo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(text("A space shooter", 14f, soft).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.2f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // (Room in the middle for the ship)
        col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        titleStats = text("", 14f, soft).apply { gravity = Gravity.CENTER }
        col.addView(titleStats, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(140f)
        })
        col.addView(button("Play", primary = true) { play() })
        col.addView(button("Hangar") { openFrom(titlePanel, hangarPanel) })
        col.addView(button("How to play") { openFrom(titlePanel, howPanel) })
        col.addView(button("Settings") { openFrom(titlePanel, settingsPanel) })
        if (HubLink.installed(this)) col.addView(button("Back to NEXUS") { HubLink.open(this) })
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(FrameLayout(this@MainActivity).apply {
                addView(col, FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL))
            })
        }
        frame.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return frame
    }

    private fun refreshTitle() {
        if (!::titleStats.isInitialized) return
        val parts = ArrayList<String>()
        if (save.best > 0) parts.add(String.format(Locale.US, "Best %,d", save.best))
        if (save.bestWave > 0) parts.add("Wave ${save.bestWave}")
        parts.add("◆ ${save.shards}")
        titleStats.text = parts.joinToString("   ·   ")
    }

    // ------------------------------------------------------------------ hangar

    private fun buildHangar(): View = panel(235, { show(returnTo ?: titlePanel) }) { col ->
        col.addView(heading("Hangar"))
        hangarShards = text("", 17f, mint, bold = true)
        col.addView(hangarShards)
        col.addView(text("Upgrades last for every run. Collect shards from destroyed enemies to buy them.", 14f, soft).apply {
            setPadding(0, dp(4f), 0, dp(4f))
        })
        for (u in Upgrade.values()) col.addView(upgradeRow(u))
    }

    private fun upgradeRow(u: Upgrade): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = box(0xB30E1A30.toInt(), 0x554D7FBF)
            setPadding(dp(16f), dp(12f), dp(12f), dp(12f))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10f)
            }
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(u.title, 17f, bold = true))
        left.addView(text(u.about, 13f, soft))
        val pips = text("", 14f, cyan).apply { letterSpacing = 0.15f; setPadding(0, dp(4f), 0, 0) }
        left.addView(pips)
        row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val buy = text("", 15f, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(46f)
            minWidth = dp(92f)
            setPadding(dp(10f), 0, dp(10f), 0)
            isClickable = true
            isFocusable = true
        }
        row.addView(buy, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(10f)
        })
        val refresh: () -> Unit = {
            val level = save.level(u)
            val cost = save.cost(u)
            pips.text = "●".repeat(level) + "○".repeat(u.max - level)
            pips.contentDescription = "Level $level of ${u.max}"
            if (cost < 0) {
                buy.text = "MAX"
                buy.background = box(0x33FFFFFF, 0x33FFFFFF)
                buy.alpha = 0.7f
                buy.contentDescription = "${u.title} is fully upgraded"
            } else {
                val can = save.shards >= cost
                buy.text = "◆ $cost"
                buy.background = pressable(can)
                buy.alpha = if (can) 1f else 0.5f
                buy.contentDescription = "Buy ${u.title} level ${level + 1} for $cost shards"
            }
        }
        buy.setOnClickListener {
            val cost = save.cost(u)
            if (cost < 0) return@setOnClickListener
            if (save.shards < cost) {
                Toast.makeText(this, "You need ${cost - save.shards} more shards", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            save.shards = save.shards - cost
            save.setLevel(u, save.level(u) + 1)
            Haptics.play(this, Haptics.Kind.POWER)
            audio?.play(World.S_POWER, 0.6f, 1f)
            refreshHangar()
        }
        hangarRows.add(refresh)
        return row
    }

    private fun refreshHangar() {
        if (!::hangarShards.isInitialized) return
        hangarShards.text = "◆ ${save.shards} shards"
        for (r in hangarRows) r()
    }

    // ------------------------------------------------------------------ settings

    private fun buildSettings(): View = panel(235, { show(returnTo ?: titlePanel) }) { col ->
        col.addView(heading("Settings"))
        col.addView(switchRow("Sound effects", null, save.sound) { on ->
            save.sound = on
            audio?.effectsOn = on
        })
        col.addView(switchRow("Music", "Stays off while other music or a video is playing", save.music) { on ->
            save.music = on
            audio?.music(on)
        })
        col.addView(switchRow("Vibration", null, save.vibration) { on ->
            save.vibration = on
            Haptics.enabled = on
            if (on) Haptics.play(this, Haptics.Kind.TICK)
        })
        col.addView(switchRow("Screen shake and flashes", "Turn off for a calmer screen", save.effects) { on ->
            save.effects = on
            game.effects = on
        })
    }

    private fun switchRow(label: String, about: String?, initial: Boolean, changed: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pressable(false)
            setPadding(dp(16f), dp(12f), dp(12f), dp(12f))
            minimumHeight = dp(58f)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10f)
            }
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(label, 17f, bold = true))
        if (about != null) left.addView(text(about, 13f, soft))
        row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(this).apply {
            isChecked = initial
            contentDescription = label
        }
        sw.setOnCheckedChangeListener { _, on -> changed(on) }
        row.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.setOnClickListener { sw.isChecked = !sw.isChecked }
        return row
    }

    // ------------------------------------------------------------------ how to play

    private fun buildHow(): View = panel(235, { show(returnTo ?: titlePanel) }) { col ->
        col.addView(heading("How to play"))
        col.addView(card("Drag anywhere on the screen to fly. Your ship moves the way your finger moves, so your finger never hides it. It fires on its own."))
        col.addView(card("Only the small white dot in the middle of your ship can be hit, so you can slip between bullets."))
        col.addView(card("Tap the red bomb button (bottom right) to wipe out every enemy bullet and hit every enemy hard. You start with one; the Hangar gives you more."))
        col.addView(card("Power-ups:\n• Orange arrows: one more gun (up to five)\n• Green plus: repairs one hull point\n• Red: one more bomb\n• Blue: a laser for 6 seconds\n• Purple: pulls every shard to you for 10 seconds"))
        col.addView(card("A hit costs one hull point and one gun. Lose all your hull and the run ends."))
        col.addView(card("Destroy enemies quickly, one after another, to build a score multiplier up to ×10."))
        col.addView(card("Every fifth wave is a boss: The Warden, The Hive and The Prism. Red lines show where The Prism's lasers are about to strike."))
        col.addView(card("Spend shards in the Hangar on faster fire, stronger shots, more hull, a stronger magnet and more bombs."))
    }

    // ------------------------------------------------------------------ pause and game over

    private fun buildPause(): View = panel(215, null) { col ->
        col.addView(heading("Paused"))
        col.addView(button("Keep playing", primary = true) { resumeGame() })
        col.addView(button("Restart") {
            confirm("Restart this run?", "You keep the shards you've collected so far.", "Restart") {
                game.world?.let { bank(it) }
                play()
            }
        })
        col.addView(button("How to play") { openFrom(pausePanel, howPanel) })
        col.addView(button("Settings") { openFrom(pausePanel, settingsPanel) })
        col.addView(button("Quit to title") {
            confirm("Quit this run?", "You keep the shards you've collected so far.", "Quit") {
                game.world?.let { bank(it) }
                toTitle()
            }
        })
    }

    private fun buildOver(): View = panel(225, null) { col ->
        col.addView(text("SHIP DESTROYED", 15f, 0xFFFF4D5E.toInt(), bold = true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.3f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        overScore = text("", 44f, bold = true).apply { gravity = Gravity.CENTER }
        col.addView(overScore, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        overBest = text("", 15f, soft, bold = true).apply { gravity = Gravity.CENTER }
        col.addView(overBest, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        overDetail = text("", 14f, soft).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dp(3f).toFloat(), 1f)
            setPadding(0, dp(10f), 0, dp(8f))
        }
        col.addView(overDetail, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(button("Play again", primary = true) { play() })
        col.addView(button("Hangar") { openFrom(overPanel, hangarPanel) })
        col.addView(button("Title screen") { toTitle() })
    }
}
