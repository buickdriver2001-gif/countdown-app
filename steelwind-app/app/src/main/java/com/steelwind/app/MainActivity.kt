package com.steelwind.app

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
import java.util.Locale

class MainActivity : Activity(), GameView.Listener {

    private lateinit var game: GameView
    private lateinit var save: Save
    private var audio: Sound? = null
    private val d by lazy { resources.displayMetrics.density }
    private fun dp(v: Float) = (v * d).toInt()

    private lateinit var titlePanel: View
    private lateinit var settingsPanel: View
    private lateinit var howPanel: View
    private lateinit var practicePanel: View
    private lateinit var pausePanel: View
    private lateinit var resultPanel: View
    private lateinit var trainedPanel: View
    private var shown: View? = null
    private var returnTo: View? = null

    private lateinit var titleStats: TextView
    private lateinit var pauseSkip: View
    private lateinit var pauseRestart: TextView
    private lateinit var pausePractice: TextView
    private lateinit var pauseFightRen: View
    private lateinit var resultFight: TextView
    private lateinit var resultTitle: TextView
    private lateinit var resultSub: TextView
    private lateinit var resultStats: TextView

    private val warm = 0xFFF2E6DA.toInt()
    private val soft = 0xFFC9BDB4.toInt()
    private val gold = 0xFFF2C66A.toInt()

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
        game.painter.hints = save.hints
        game.painter.effects = save.effects

        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF1B1830.toInt())
        root.addView(game, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        titlePanel = buildTitle().also { root.addView(it) }
        settingsPanel = buildSettings().also { root.addView(it) }
        howPanel = buildHow().also { root.addView(it) }
        practicePanel = buildPractice().also { root.addView(it) }
        pausePanel = buildPause().also { root.addView(it) }
        resultPanel = buildResult().also { root.addView(it) }
        trainedPanel = buildTrained().also { root.addView(it) }
        setContentView(root)
        hideStatusBar()
        LaunchFade.attach(this, "STEELWIND")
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
        if (game.mode != GameView.Mode.TITLE && !game.paused && shown == null) pauseGame()
        game.running = false
        audio?.music(-1)
    }

    override fun onDestroy() {
        super.onDestroy()
        audio?.release()
        audio = null
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!::game.isInitialized) return
        // (Pulling down the notifications mid-fight pauses it, so nothing lands while you look)
        if (!hasFocus && game.mode != GameView.Mode.TITLE && !game.paused && shown == null) pauseGame()
        if (hasFocus) hideStatusBar()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!::game.isInitialized) {
            @Suppress("DEPRECATION") super.onBackPressed()
            return
        }
        when (shown) {
            settingsPanel, howPanel, practicePanel -> show(returnTo ?: titlePanel)
            pausePanel -> resumeGame()
            resultPanel, trainedPanel -> toTitle()
            titlePanel -> @Suppress("DEPRECATION") super.onBackPressed()
            else -> if (game.mode != GameView.Mode.TITLE) pauseGame() else show(titlePanel)
        }
    }

    /** Only the status bar is hidden (a swipe brings it back); the navigation buttons always stay. */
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

    /** The calm piece in the menus, drums in a fight; none while other music (or a video) is playing. */
    private fun updateMusic() {
        val a = audio ?: return
        if (!save.music) { a.music(-1); return }
        val want = if (game.mode == GameView.Mode.TITLE || shown === titlePanel) 0 else 1
        if (!a.musicPlaying && otherMediaPlaying()) { a.music(-1); return }
        a.music(want)
    }

    private fun otherMediaPlaying(): Boolean = try {
        val am = getSystemService(AudioManager::class.java)
        am != null && am.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA }
    } catch (_: Exception) {
        false
    }

    // ------------------------------------------------------------------ fights

    /** A fight: the opening scene first (unless it's turned off in Settings), the music starting over with it. */
    private fun fight() {
        save.attempts = save.attempts + 1
        val intro = !save.skipIntro
        game.startFight(intro)
        show(null)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        updateMusic()
        audio?.restartFight(intro)
    }

    /** "Watch it done": a master plays the whole fight, explaining as it goes (it doesn't count as an attempt). */
    private fun demo() {
        val intro = !save.skipIntro
        game.startDemo(intro)
        show(null)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        updateMusic()
        audio?.restartFight(intro)
    }

    /** The practice room: Ren uses only [move], again and again, and nothing she does hurts (it isn't an attempt). */
    private fun practice(move: Int) {
        game.startPractice(move)
        show(null)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        updateMusic()
    }

    private fun training() {
        game.startTraining()
        show(null)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        updateMusic()
    }

    private fun pauseGame() {
        if (game.mode == GameView.Mode.TITLE) return
        // (Once the fight is decided there's nothing to pause: the result comes up in a moment)
        val dd = game.duel
        val fighting = game.mode == GameView.Mode.FIGHT || game.mode == GameView.Mode.DEMO
        if (fighting && (dd.p.state == Duel.P_DEAD || dd.won)) return
        game.paused = true
        val training = game.mode == GameView.Mode.TRAINING
        val practising = game.mode == GameView.Mode.PRACTICE
        pauseSkip.visibility = if (training) View.VISIBLE else View.GONE
        pauseRestart.text = when (game.mode) {
            GameView.Mode.TRAINING -> "Restart training"
            GameView.Mode.DEMO -> "Watch from the start"
            GameView.Mode.PRACTICE -> "Restart this move"
            else -> "Restart the fight"
        }
        pauseRestart.contentDescription = pauseRestart.text
        pausePractice.text = if (practising) "Practice another move" else "Practice a move"
        pausePractice.contentDescription = pausePractice.text
        pauseFightRen.visibility = if (practising) View.VISIBLE else View.GONE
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
        updateMusic()
    }

    override fun onPauseRequested() = pauseGame()

    override fun onFightOver(d: Duel) {
        val watching = game.mode == GameView.Mode.DEMO
        if (isFinishing || game.mode != GameView.Mode.FIGHT && !watching) return
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // (The panel has its own title: the game's banner behind it would show through twice)
        game.painter.showHud = false
        val secs = d.time
        resultFight.text = if (watching) "Fight Ren" else "Fight again"
        resultFight.contentDescription = resultFight.text
        if (watching) {
            // (Watching doesn't count toward your record)
            resultTitle.text = if (d.won) "WARDEN FELLED" else "DEFEATED"
            resultTitle.setTextColor(if (d.won) gold else 0xFFE0283A.toInt())
            resultSub.text = if (d.won) "That's how it's done. Your turn." else "Even a master can fall."
        } else if (d.won) {
            save.wins = save.wins + 1
            val best = save.bestTime
            val record = best <= 0f || secs < best
            if (record) save.bestTime = secs
            resultTitle.text = "WARDEN FELLED"
            resultTitle.setTextColor(gold)
            resultSub.text = if (record && best > 0f) "A new best time" else "The pass is yours"
        } else {
            resultTitle.text = "DEFEATED"
            resultTitle.setTextColor(0xFFE0283A.toInt())
            resultSub.text = when {
                d.lives < 2 -> "You took one of her lives. She has one left."
                d.b.posture > d.b.postureMax * 0.6f -> "Her posture was close to breaking."
                else -> "Deflect her blows to break her posture."
            }
        }
        resultStats.text = String.format(
            Locale.US, "Time %d:%02d   ·   Deflects %d   ·   Blows landed %d   ·   Hits taken %d",
            secs.toInt() / 60, secs.toInt() % 60, d.deflects, d.hitsLanded, d.hitsTaken
        )
        show(resultPanel)
    }

    override fun onTrainingDone() {
        if (isFinishing) return
        save.trainingDone = true
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        game.painter.showHud = false
        game.paused = true
        show(trainedPanel)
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

    private fun text(s: CharSequence, sp: Float, color: Int = warm, serif: Boolean = false) = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        typeface = if (serif) Typeface.create(Typeface.SERIF, Typeface.NORMAL) else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun box(fill: Int, edge: Int, radius: Float = 14f) = GradientDrawable().apply {
        cornerRadius = radius * d
        setColor(fill)
        setStroke(dp(1f).coerceAtLeast(1), edge)
    }

    private fun pressable(primary: Boolean) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), box(0xE6703048.toInt(), 0xFFF2C66A.toInt()))
        addState(intArrayOf(), if (primary) box(0xD9561A2A.toInt(), 0xFFE0A070.toInt()) else box(0xC71A1424.toInt(), 0x80C9A08C.toInt()))
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit) = text(label, 16f).apply {
        gravity = Gravity.CENTER
        minHeight = dp(44f)
        setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
        background = pressable(primary)
        isClickable = true
        isFocusable = true
        contentDescription = label
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6f)
        }
    }

    private fun card(body: String): View = text(body, 14f, 0xFFE6DCD4.toInt()).apply {
        setLineSpacing(dp(3f).toFloat(), 1f)
        background = box(0xB31A1424.toInt(), 0x55C9A08C)
        setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8f)
        }
    }

    private fun heading(s: String, color: Int = warm) = text(s, 26f, color, serif = true).apply {
        letterSpacing = 0.15f
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun columnWidth() = minOf(resources.displayMetrics.widthPixels - dp(32f), dp(440f))

    /**
     * A menu over the game. Only its own buttons do anything (tapping around them does nothing), and with a
     * [back] action its Back button stays pinned at the bottom, outside the scrolling part.
     */
    private fun panel(alpha: Int, back: (() -> Unit)?, build: (LinearLayout) -> Unit): FrameLayout {
        val frame = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setBackgroundColor(Color.argb(alpha, 12, 8, 18))
        }
        val width = columnWidth()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4f), dp(16f), dp(4f), dp(10f))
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
            val bar = FrameLayout(this).apply { setPadding(0, dp(2f), 0, dp(10f)) }
            bar.addView(
                button("Back") { back() },
                FrameLayout.LayoutParams(width - dp(8f), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL)
            )
            outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        frame.addView(outer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return frame
    }

    private fun show(p: View?) {
        for (v in listOf(titlePanel, settingsPanel, howPanel, practicePanel, pausePanel, resultPanel, trainedPanel)) {
            v.visibility = if (v === p) View.VISIBLE else View.GONE
        }
        shown = p
        if (p === titlePanel) refreshTitle()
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
        // Left: the name; right: the buttons (the scene shows through in the middle)
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(32f), dp(24f), dp(16f), dp(16f))
        }
        left.addView(text("STEELWIND", 38f, warm, serif = true).apply {
            letterSpacing = 0.25f
            setShadowLayer(16f * d, 0f, 0f, 0xAA000000.toInt())
        })
        left.addView(text("A duel on the mountain pass", 14f, soft, serif = true).apply { letterSpacing = 0.1f })
        titleStats = text("", 13f, soft).apply { setPadding(0, dp(10f), 0, 0) }
        left.addView(titleStats)
        frame.addView(left, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(12f), dp(28f), dp(14f))
        }
        col.addView(button("Fight Ren", primary = true) { fight() })
        col.addView(button("Training") { training() })
        col.addView(button("Watch it done") { demo() })
        col.addView(button("How to play") { openFrom(titlePanel, howPanel) })
        col.addView(button("Settings") { openFrom(titlePanel, settingsPanel) })
        if (HubLink.installed(this)) col.addView(button("Back to NEXUS") { HubLink.open(this) })
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(col)
        }
        frame.addView(scroll, FrameLayout.LayoutParams(dp(260f), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.BOTTOM))
        return frame
    }

    private fun refreshTitle() {
        if (!::titleStats.isInitialized) return
        val wins = save.wins
        val best = save.bestTime
        titleStats.text = when {
            wins > 0 -> String.format(Locale.US, "Won %d of %d   ·   Best %d:%02d", wins, save.attempts, best.toInt() / 60, best.toInt() % 60)
            save.attempts > 0 -> "Attempts: ${save.attempts}"
            !save.trainingDone -> "New here? Start with Training."
            else -> ""
        }
    }

    // ------------------------------------------------------------------ settings and how to play

    private fun buildSettings(): View = panel(225, { show(returnTo ?: titlePanel) }) { col ->
        col.addView(heading("Settings"))
        col.addView(switchRow("Sound effects", null, save.sound) { on ->
            save.sound = on
            audio?.effectsOn = on
        })
        col.addView(switchRow("Music", "Stays off while other music or a video is playing", save.music) { on ->
            save.music = on
            if (on) audio?.music(if (game.mode == GameView.Mode.TITLE) 0 else 1) else audio?.music(-1)
        })
        col.addView(switchRow("Vibration", null, save.vibration) { on ->
            save.vibration = on
            Haptics.enabled = on
            if (on) Haptics.play(this, Haptics.Kind.DEFLECT)
        })
        col.addView(switchRow("Skip the opening scene", "Go straight into the fight (a tap also skips it)", save.skipIntro) { on ->
            save.skipIntro = on
        })
        col.addView(switchRow("Danger hints", "A word under the red warning: JUMP, STEP IN or DODGE", save.hints) { on ->
            save.hints = on
            game.painter.hints = on
        })
        col.addView(switchRow("Screen shake and flashes", "Turn off for a calmer screen", save.effects) { on ->
            save.effects = on
            game.painter.effects = on
        })
    }

    private fun switchRow(label: String, about: String?, initial: Boolean, changed: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pressable(false)
            setPadding(dp(14f), dp(8f), dp(10f), dp(8f))
            minimumHeight = dp(52f)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8f)
            }
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(label, 15f))
        if (about != null) left.addView(text(about, 12f, soft))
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

    private fun buildHow(): View = panel(230, { show(returnTo ?: titlePanel) }) { col ->
        col.addView(heading("How to play"))
        col.addView(card("Move with the stick on the left (it appears where your thumb lands). On the right: GUARD, ATTACK, DODGE and JUMP. HEAL drinks from your gourd (three times a fight)."))
        col.addView(card("Deflect: tap GUARD just as her blade lands. No harm to you, and her posture cracks. Holding GUARD only blocks, and every block wears down your own posture."))
        col.addView(card("Posture: the bar under her health. Deflects fill it; it drains back when she isn't pressed, faster while she is unhurt. When it fills, she's open: ATTACK for the finishing strike."))
        col.addView(card("Red warning: a blow you can't guard or deflect. Only the right move answers it, and the warning shows which (that button glows red too). A circle with the JUMP arrow: a low sweep, JUMP (a dodge won't clear it; then ATTACK in the air to stamp down on her). A diamond with arrows pointing at her: a thrust, DODGE toward her just before it lands. A square with arrows pointing away: a grab, DODGE away (or jump)."))
        col.addView(card("Stormfall: she leaps high and hangs in the air, lightning gathering on her blade for three seconds. The warning is gold, with GUARD's icon: HOLD GUARD and keep holding it until she lands. Nothing else saves you, not a deflect, a dodge or a jump."))
        col.addView(card("She has more than thirty techniques and never fights the same way twice: cuts and combinations to deflect, thrusts, sweeps and grabs with red warnings, leaps, blades of wind, and Stormfall. She has two lives; after the first finishing strike she rises in a storm stance, faster, with more of them."))
        col.addView(card("Practice: pause during a fight and choose \"Practice a move\". Pick any of her techniques and she uses only that one, again and again, and nothing she does can hurt you."))
        col.addView(card("Attack when she's open: after a deflected heavy blow, after you step on her thrust, or when she pauses. Strike too often and she'll deflect you and answer at once."))
        col.addView(card("Tapping GUARD over and over makes deflecting harder. Watch her blade, and tap once."))
        col.addView(card("Stuck? \"Watch it done\" on the title screen shows a master fighting Ren from start to finish: what she does, and what to press and when."))
        col.addView(card("If you fall, you can rise again once a fight (with half your health), or give up. Fall a second time and the fight is lost."))
    }

    // ------------------------------------------------------------------ pause, result, training done

    private fun buildPause(): View = panel(200, null) { col ->
        col.addView(heading("Paused"))
        col.addView(button("Keep going", primary = true) { resumeGame() })
        pauseSkip = button("Skip this lesson") {
            resumeGame()
            game.skipLesson()
        }
        col.addView(pauseSkip)
        pauseRestart = button("Restart the fight") {
            // (Practice has nothing to lose: it starts over at once)
            if (game.mode == GameView.Mode.PRACTICE) {
                practice(game.practiceMove)
                return@button
            }
            confirm("Start again?", "This fight starts over from the beginning.", "Start again") {
                when (game.mode) {
                    GameView.Mode.TRAINING -> training()
                    GameView.Mode.DEMO -> demo()
                    else -> fight()
                }
            }
        }
        col.addView(pauseRestart)
        pausePractice = button("Practice a move") { openFrom(pausePanel, practicePanel) }
        col.addView(pausePractice)
        pauseFightRen = button("Fight Ren") {
            confirm("Fight Ren?", "Leave the practice room for the real fight.", "Fight") { fight() }
        }
        col.addView(pauseFightRen)
        col.addView(button("How to play") { openFrom(pausePanel, howPanel) })
        col.addView(button("Settings") { openFrom(pausePanel, settingsPanel) })
        col.addView(button("Quit to title") {
            confirm("Leave the fight?", "Back to the title screen.", "Leave") { toTitle() }
        })
    }

    /**
     * The practice room's list: every one of Ren's techniques, in three groups (Stormfall first, then the red
     * warnings, then the blows to deflect), two to a row. Choosing one starts her on it at once.
     */
    private fun buildPractice(): View = panel(230, { show(returnTo ?: pausePanel) }) { col ->
        col.addView(heading("Practice"))
        col.addView(text("Ren uses only the move you pick, again and again. Nothing she does can hurt you here.", 13f, soft).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4f), 0, dp(2f))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val deflect = ArrayList<Int>()
        val red = ArrayList<Int>()
        val special = ArrayList<Int>()
        for (m in 0 until Duel.MOVES) {
            if (m == Duel.M_BACKSTEP) continue
            val kinds = Duel.MOVE[m].strikes.map { it.kind }
            when {
                kinds.contains(Duel.HOLD) -> special.add(m)
                kinds.any { Duel.perilous(it) } -> red.add(m)
                else -> deflect.add(m)
            }
        }
        fun group(title: String, about: String, moves: List<Int>) {
            col.addView(text(title, 13f, gold).apply {
                letterSpacing = 0.12f
                setPadding(dp(2f), dp(14f), 0, 0)
            })
            col.addView(text(about, 12f, soft).apply { setPadding(dp(2f), 0, 0, dp(2f)) })
            var i = 0
            while (i < moves.size) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (k in 0..1) {
                    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (k == 0) marginEnd = dp(3f) else marginStart = dp(3f)
                        topMargin = dp(6f)
                    }
                    if (i + k < moves.size) {
                        val m = moves[i + k]
                        val name = Duel.MOVE[m].name.removePrefix("Red warning: ").replaceFirstChar { it.uppercase() }
                        row.addView(button(name) { practice(m) }.apply { textSize = 14f }, lp)
                    } else {
                        row.addView(View(this), lp)
                    }
                }
                col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                i += 2
            }
        }
        group("SPECIAL", "Hold GUARD until she lands", special)
        group("RED WARNINGS", "Jump the sweeps, dodge into the thrusts, dodge away from the grabs", red)
        group("DEFLECT", "Tap GUARD as each blow lands", deflect)
    }

    private fun buildResult(): View = panel(200, null) { col ->
        resultTitle = heading("")
        resultTitle.textSize = 32f
        col.addView(resultTitle)
        resultSub = text("", 15f, soft, serif = true).apply { gravity = Gravity.CENTER }
        col.addView(resultSub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        resultStats = text("", 13f, soft).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8f), 0, dp(6f))
        }
        col.addView(resultStats, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        resultFight = button("Fight again", primary = true) { fight() }
        col.addView(resultFight)
        col.addView(button("Training") { training() })
        col.addView(button("Title screen") { toTitle() })
    }

    private fun buildTrained(): View = panel(200, null) { col ->
        col.addView(heading("Training complete", gold))
        col.addView(text("Deflect, jump the sweep, step into the thrust, dodge the grab, and finish her. Ren is waiting at the pass.", 14f, soft).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6f), 0, dp(6f))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(button("Fight Ren", primary = true) { fight() })
        col.addView(button("Train again") { training() })
        col.addView(button("Title screen") { toTitle() })
    }
}
