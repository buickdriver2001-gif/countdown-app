package com.gamehub.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The NEXUS lock screen. It sits ON TOP of the phone's real lock screen (which still protects the phone):
 * swipe up to bring up the phone's own PIN / pattern / fingerprint unlock, then you land in NEXUS.
 */
class LockActivity : Activity() {

    private lateinit var view: LockView
    /** What's playing in a music app (shown on the lock screen unless switched off in Settings). */
    lateinit var music: NowPlaying
    /** The swipe up asked Android to unlock, and it hasn't answered yet. */
    private var unlockAsked = false

    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            // Unlocked another way (fingerprint, face, or opening a notification): go straight on
            // (If the swipe up asked for the unlock, it counts as that, whichever arrives first)
            if (i.action == Intent.ACTION_USER_PRESENT) afterUnlock(byNexus = unlockAsked)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        alive = true
        LockTrace.log(this, "  lock screen created")
        if (android.os.Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        else @Suppress("DEPRECATION") window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        // Full screen from the very first frame: the lock screen always fills the whole screen (camera cut-out
        // included) and the phone's status bar and buttons are hidden before it's ever drawn. So nothing shows
        // and then disappears, and nothing moves (it used to start smaller, under the bars, then jump down
        // when they went away).
        if (android.os.Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        view = LockView(this)
        music = NowPlaying(this) { view.postInvalidate() }
        // A black layer on top, see-through until the lock screen is left alone (then it fades it out)
        shade = View(this).apply { setBackgroundColor(Color.BLACK); alpha = 0f }
        setContentView(android.widget.FrameLayout(this).apply { addView(view); addView(shade) })
        // The lock screen paints the whole screen itself: no need to paint the window under it too
        window.setBackgroundDrawable(null)
        hideBars()
        val f = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(unlocked, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(unlocked, f)
    }

    override fun onResume() {
        super.onResume()
        hideBars()
        LockTrace.log(this, "  lock screen in front: phoneLocked=" + getSystemService(KeyguardManager::class.java)?.isKeyguardLocked +
            " screenOn=" + getSystemService(android.os.PowerManager::class.java)?.isInteractive)
        // While the screen is off the phone may take a moment to lock: stay ready rather than closing early
        if (!stillNeeded()) return
        showing = true
        inFront = true; NexusAccessibility.instance?.updateLockStrip()
        // Left alone, it fades out and the screen turns off (a fresh count each time it comes on)
        resetShade()
        lastUse = android.os.SystemClock.uptimeMillis(); seenItems = NexusNotifications.items; sleepFailed = false
        view.removeCallbacks(idleCheck); view.postDelayed(idleCheck, 250)
        NexusNotifications.refresh()
        if (musicOn(this) && NexusNotifications.granted(this)) music.start() else music.stop()
        view.restart()
        // The screen is on: hand the wake-up cover a picture of this lock screen right away, so it shows
        // the moment the screen lights up instead of black while Android finishes handing over the screen
        if (getSystemService(android.os.PowerManager::class.java)?.isInteractive == true) {
            val pic = view.renderPreview()
            if (pic != null && NexusAccessibility.instance?.lockPreview(pic) == true) view.previewShown()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        LockTrace.log(this, "  lock screen focus=" + hasFocus)
        focused = hasFocus
        if (hasFocus) { hideBars(); stillNeeded() }
        NexusAccessibility.instance?.updateLockStrip()
    }

    /** No status bar and no phone buttons on the lock screen (a swipe from the edge still peeks at them). */
    private fun hideBars() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                window.insetsController?.let {
                    it.hide(android.view.WindowInsets.Type.systemBars())
                    it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            }
        } catch (_: Exception) {}
    }

    /**
     * Steps aside only if the screen is ON and the phone is NOT locked (e.g. woken again within
     * a few seconds of turning it off). Returns true if the lock screen should stay.
     */
    private fun stillNeeded(): Boolean {
        val km = getSystemService(KeyguardManager::class.java)
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (km?.isKeyguardLocked != true && pm?.isInteractive == true) {
            LockTrace.log(this, "  lock screen closed itself: the phone isn't locked")
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
            return false
        }
        return true
    }

    override fun onPause() {
        super.onPause()
        view.removeCallbacks(idleCheck)
        inFront = false; NexusAccessibility.instance?.updateLockStrip()
    }

    override fun onStop() {
        super.onStop()
        music.stop()
        resetShade()
        showing = false
        LockTrace.log(this, "  lock screen hidden")
    }

    override fun onDestroy() {
        alive = false
        LockTrace.log(this, "  lock screen closed")
        try { unregisterReceiver(unlocked) } catch (_: Exception) {}
        super.onDestroy()
    }

    // ---- Left alone: fade out and turn the screen off, like the phone's own lock screen does. (Shown over the
    // phone's lock screen, the NEXUS lock screen would otherwise stay on for the phone's full screen timeout.)
    // Only while it's really being looked at: lit, in front, and not in the middle of unlocking or opening a
    // notification. Any touch or button press, or a new notification, starts the count again.

    private lateinit var shade: View
    private var lastUse = 0L
    private var fading = false
    /** Turning the screen off didn't work (helper not running): don't keep trying until it's touched again. */
    private var sleepFailed = false
    private var seenItems: Any? = null
    private val idleCheck = object : Runnable {
        override fun run() { try { checkIdle() } catch (_: Exception) {}; view.postDelayed(this, 250) }
    }

    private fun checkIdle() {
        val now = android.os.SystemClock.uptimeMillis()
        val items = NexusNotifications.items
        if (items !== seenItems) { seenItems = items; lastUse = now; if (fading) unfade() }
        val timeout = offAfterSec(this) * 1000L
        if (timeout <= 0 || sleepFailed || !watching()) { lastUse = now; if (fading) unfade(); return }
        if (!fading && now - lastUse >= timeout - FADE_MS) {
            fading = true
            shade.animate().cancel()
            shade.animate().alpha(1f).setDuration(FADE_MS).setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                .withEndAction { if (fading) sleepNow() }.start()
        }
    }

    /** Is the lock screen lit, in front and simply being looked at? */
    private fun watching(): Boolean =
        showing && !isFinishing && !unlockAsked && pendingOpen == null && !pendingMusic && hasWindowFocus() &&
            getSystemService(android.os.PowerManager::class.java)?.isInteractive == true &&
            window.decorView.display?.state == android.view.Display.STATE_ON

    private fun sleepNow() {
        if (!watching()) { unfade(); return }
        if (NexusAccessibility.instance?.sleepScreen() == true) {
            LockTrace.log(this, "  left alone for ${offAfterSec(this)}s: faded out and turned the screen off")
        } else {
            LockTrace.log(this, "  left alone, but the screen couldn't be turned off (the helper isn't running): it stays on")
            sleepFailed = true; unfade()
        }
    }

    private fun unfade() {
        fading = false
        shade.animate().cancel()
        shade.animate().alpha(0f).setDuration(160).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    private fun resetShade() {
        if (!::shade.isInitialized) return
        fading = false; shade.animate().cancel(); shade.alpha = 0f
    }

    private fun noteUse() { lastUse = android.os.SystemClock.uptimeMillis(); sleepFailed = false; if (fading) unfade() }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { noteUse(); return super.dispatchTouchEvent(ev) }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean { noteUse(); return super.dispatchKeyEvent(event) }

    /** Back does nothing here: this is a lock screen. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {}

    /** A notification tapped on the lock screen: it opens once the phone has been unlocked. */
    private var pendingOpen: NexusNotifications.Item? = null

    fun openNotification(item: NexusNotifications.Item) {
        pendingOpen = item
        requestUnlock()
    }

    /** The song tapped on the lock screen: the music app opens once the phone has been unlocked. */
    private var pendingMusic = false
    private var musicIntent: android.app.PendingIntent? = null
    private var musicPkg: String? = null

    fun openMusic() {
        pendingMusic = true; musicIntent = music.sessionActivity(); musicPkg = music.info?.pkg
        requestUnlock()
    }

    private fun sendMusic() {
        val pi = musicIntent
        var ok = false
        if (pi != null) ok = try {
            val opts = if (android.os.Build.VERSION.SDK_INT >= 34)
                @Suppress("DEPRECATION") android.app.ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
            else null
            pi.send(this, 0, null, null, null, null, opts); true
        } catch (_: Exception) { false }
        if (!ok) musicPkg?.let { p ->
            try { AppActions.launchIntent(this, p)?.let { startActivity(it) } } catch (_: Exception) {}
        }
        musicIntent = null; musicPkg = null
    }

    /** Opens what a notification leads to (as if it had been tapped in the notification shade). */
    private fun sendNotification(item: NexusNotifications.Item) {
        val pi = item.intent
        var ok = false
        if (pi != null) {
            ok = try {
                val opts = if (android.os.Build.VERSION.SDK_INT >= 34)
                    @Suppress("DEPRECATION") android.app.ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
                else null
                pi.send(this, 0, null, null, null, null, opts); true
            } catch (_: Exception) { false }
        }
        if (!ok) {
            // No way in from the notification itself: just open the app
            try { AppActions.launchIntent(this, item.pkg)?.let { startActivity(it) } } catch (_: Exception) {}
        }
        if (item.autoCancel) NexusNotifications.dismiss(item.key)
    }

    /** Swipe up: ask the phone to unlock (its own secure PIN / pattern / fingerprint screen). */
    fun requestUnlock() {
        val km = getSystemService(KeyguardManager::class.java) ?: return finish()
        if (!km.isKeyguardLocked) { afterUnlock(byNexus = true); return }
        unlockAsked = true
        askingUnlock = true; NexusAccessibility.instance?.updateLockStrip()
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { askingUnlock = false; afterUnlock(byNexus = true) }
            override fun onDismissCancelled() { unlockAsked = false; askingUnlock = false; pendingOpen = null; pendingMusic = false; view.reset(); NexusAccessibility.instance?.updateLockStrip() }
            override fun onDismissError() { unlockAsked = false; askingUnlock = false; pendingOpen = null; pendingMusic = false; view.reset(); NexusAccessibility.instance?.updateLockStrip() }
        })
    }

    /** [byNexus]: unlocked by swiping up on the NEXUS lock screen (rather than from the notification shade etc.). */
    private fun afterUnlock(byNexus: Boolean) {
        askingUnlock = false
        if (isFinishing) return
        // The song was tapped here: open the music app
        if (pendingMusic) {
            pendingMusic = false
            LockTrace.log(this, "  unlocked: opening the music app")
            sendMusic()
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
            return
        }
        // A notification was tapped here: open it (not the NEXUS home screen)
        pendingOpen?.let { item ->
            pendingOpen = null
            LockTrace.log(this, "  unlocked: opening a notification from ${item.app}")
            sendNotification(item)
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
            return
        }
        // Unlocked while the lock screen wasn't the window in use (the notification shade was down, or a
        // notification was tapped): an app is opening, so NEXUS gets out of the way instead of landing on top of it
        val appOpening = !byNexus && !hasWindowFocus()
        LockTrace.log(this, "  unlocked" + if (appOpening) " from the notification shade: letting the app open" else "")
        if (appOpening) {
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
            return
        }
        // Back to where you were, as on the phone's own lock screen: the lock screen just steps away, showing
        // the app you were using (or the NEXUS home screen, if that's where you were). Or, if set that way,
        // always the NEXUS home screen.
        if (unlockToHome(this) && HomeMode.isOn(this) && HomeMode.isDefault(this)) {
            val i = packageManager.getLaunchIntentForPackage(packageName)
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("fromApp", true)
                startActivity(i, Transitions.app(window.decorView))
            }
        }
        LockTrace.log(this, "  unlocked: " + if (unlockToHome(this)) "to the NEXUS home screen" else "back to where you were")
        // NEXUS's quick fade while the screen you were on comes back underneath
        if (!unlockToHome(this)) NexusAccessibility.instance?.fadeFor(NexusAccessibility.FADE_NEXT, null, 90L)
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, R.anim.nexus_exit)
    }

    companion object {
        /** True while the NEXUS lock screen is on screen. */
        @Volatile var showing = false
        /** In front and running (between onResume and onPause). */
        @Volatile var inFront = false
        /** The phone's own unlock screen (PIN / pattern) has been asked for. */
        @Volatile var askingUnlock = false
        /** The NEXUS lock screen is in front with focus (not under the phone's PIN screen, say). */
        @Volatile var focused = false

        /**
         * True while the NEXUS lock screen exists at all (even if something else, such as an alarm,
         * the camera or a call, is in front of it). Used so NEXUS never pushes itself over those.
         */
        @Volatile var alive = false

        /** How long the lock screen takes to fade up once it's on screen (seconds). */
        const val INTRO_LEN = 0.42f

        /** The fade at the end, before the screen turns off (milliseconds). */
        const val FADE_MS = 800L

        /** After unlocking: always the NEXUS home screen (true), or back to where you were (false, the default). */
        fun unlockToHome(c: Context) = c.getSharedPreferences("hub", Context.MODE_PRIVATE).getBoolean("unlockToHome", false)

        /** Seconds left alone before it fades out and the screen turns off (0 = the phone's own screen timeout). */
        /** Settings → Lock screen → Background: one of [BACKGROUNDS] ("photo": the person's own, see [photoFile]). */
        fun background(c: Context): String = c.getSharedPreferences("hub", Context.MODE_PRIVATE).getString("lockBg", "home")
            ?.takeIf { k -> BACKGROUNDS.any { it.first == k } } ?: "home"
        fun setBackground(c: Context, k: String) = c.getSharedPreferences("hub", Context.MODE_PRIVATE).edit().putString("lockBg", k).apply()
        val BACKGROUNDS = listOf("home" to "Same as home screen", "world" to "NEXUS world", "gray" to "Gray room", "midnight" to "Midnight", "aurora" to "Aurora",
            "ember" to "Ember", "black" to "Black", "photo" to "Your photo")
        /** The photo picked for the lock screen (kept only on the phone, made screen-sized). */
        fun photoFile(c: Context) = java.io.File(c.filesDir, "lock_photo.jpg")

        /** Settings → Lock screen → Music: what's playing shows on the lock screen. */
        fun musicOn(c: Context) = c.getSharedPreferences("hub", Context.MODE_PRIVATE).getBoolean("lockMusic", true)
        fun offAfterSec(c: Context) = c.getSharedPreferences("hub", Context.MODE_PRIVATE).getInt("lockOffSec", 8)

        /** Whether the NEXUS lock screen is switched on (off unless the user turns it on). */
        fun enabled(c: Context) = c.getSharedPreferences("hub", Context.MODE_PRIVATE).getBoolean("lockScreen", false)
    }
}

@SuppressLint("ViewConstructor")
class LockView(private val a: LockActivity) : View(a) {
    private val d = resources.displayMetrics.density
    private var t = 0f
    private var lastNs = 0L
    private var dragY = 0f
    private var downY = 0f
    private var dragging = false
    private var asked = false

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL) }
    /** The clock follows the phone's 12 / 24-hour setting. */
    private var timeFmt = SimpleDateFormat("h:mm", Locale.getDefault())
    private var time24: Boolean? = null
    private val dateFmt = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault())
    private val thin: Typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    private val light: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    /** The clock's blue glow, blurred once per minute rather than every frame (see TextGlow). */
    private val clockGlow by lazy { TextGlow(thin, 88 * d, 0.02f, max = 3) }
    // Clock and date text, worked out once a second rather than every frame
    private var clockSec = -1L
    private var clockText = ""
    private var dateText = ""
    private fun updateClock() {
        val now = System.currentTimeMillis()
        if (now / 1000 == clockSec) return
        clockSec = now / 1000
        val h24 = try { android.text.format.DateFormat.is24HourFormat(context) } catch (_: Exception) { false }
        if (h24 != time24) { time24 = h24; timeFmt = SimpleDateFormat(if (h24) "H:mm" else "h:mm", Locale.getDefault()) }
        val date = Date(now)
        clockText = timeFmt.format(date); dateText = dateFmt.format(date).uppercase()
    }
    // Shaders made once and placed by moving the canvas (no new objects while drawing)
    // ---- Notifications (cards under the clock; the cube moves down and shrinks a little to make room)
    private class Card(val item: NexusNotifications.Item, val head: String, val title: String, val body: String, val icon: android.graphics.drawable.Drawable?)
    private var cards: List<Card> = emptyList()
    private var cardsFrom: List<NexusNotifications.Item>? = null
    private var cardsW = -1f
    private var cardsMinute = -1L
    private val cardRects = ArrayList<RectF>()
    private val cardPool = List(4) { RectF() }
    private val cardR = RectF()
    private val tp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var cubeY = -1f
    private var cubeK = 1f
    private var downX = 0f
    private var downAt = 0L
    private var pressed = -1

    /** Builds the cards' text (shortened to fit) when the notifications, the width or the minute change. */
    private fun buildCards(w: Float) {
        val items = NexusNotifications.items
        val minute = System.currentTimeMillis() / 60_000
        if (items === cardsFrom && w == cardsW && minute == cardsMinute) return
        cardsFrom = items; cardsW = w; cardsMinute = minute
        val textW = w - 32 * d - 16 * d - 30 * d - 12 * d - 14 * d
        cards = items.map { it2 ->
            val ago = ((System.currentTimeMillis() - it2.time) / 60_000).coerceAtLeast(0)
            val whenTxt = when { ago < 1 -> "now"; ago < 60 -> "${ago}m"; ago < 24 * 60 -> "${ago / 60}h"; else -> "${ago / (24 * 60)}d" }
            tp.typeface = light; tp.letterSpacing = 0.08f; tp.textSize = 11 * d
            val head = android.text.TextUtils.ellipsize(it2.app.uppercase() + (if (it2.count > 1) "  ·  ${it2.count}" else "") + "  ·  " + whenTxt, tp, textW, android.text.TextUtils.TruncateAt.END).toString()
            tp.letterSpacing = 0.01f; tp.textSize = 14.5f * d
            val title = android.text.TextUtils.ellipsize(it2.title, tp, textW, android.text.TextUtils.TruncateAt.END).toString()
            tp.textSize = 13 * d
            val body = android.text.TextUtils.ellipsize(it2.text, tp, textW, android.text.TextUtils.TruncateAt.END).toString()
            Card(it2, head, title, body, AppCache.get(context, it2.pkg)?.icon)
        }
    }

    /** Draws the notification cards from [top]; returns where they end (or [top] if there are none). */
    private fun drawCards(c: Canvas, w: Float, top: Float, maxBottom: Float, fade0: Float, room: Float = maxBottom): Float {
        cardRects.clear()
        buildCards(w)
        // (A card swiped away stays gone while the app lets go of it)
        val now = NexusNotifications.items
        if (goneKeys.isNotEmpty()) goneKeys.retainAll(now.map { it.key }.toSet())
        val vis = if (goneKeys.isEmpty()) cards else cards.filter { it.item.key !in goneKeys }
        shownCards = vis
        advanceSwipe(w)
        if (vis.isEmpty()) return top
        val ch = 64 * d; val gap = 8 * d
        val fit = (((min(maxBottom, room) - top) + gap) / (ch + gap)).toInt().coerceIn(if (room > top + ch) 1 else 0, 4)
        val shown = min(fit, vis.size)
        var y = top
        for (i in 0 until shown) {
            val cd = vis[i]
            // Being swiped (or flying off, or springing back): it moves sideways and fades as it goes
            val off = if (cd.item.key == flyKey) flyX else if (i == swipeIdx) swipeDx else 0f
            val fade = fade0 * (1f - kotlin.math.abs(off) / w).coerceIn(0f, 1f)
            cardR.set(16 * d + off, y, w - 16 * d + off, y + ch)
            cardRects.add(cardPool[i].apply { set(cardR) })
            val press = if (pressed == i) 1.6f else 1f
            fill.color = Color.argb((min(255f, 64 * press) * fade).toInt(), 30, 60, 140)
            c.drawRoundRect(cardR, 16 * d, 16 * d, fill)
            line.strokeWidth = 1f * d; line.color = Color.argb((90 * fade).toInt(), 140, 190, 255)
            c.drawRoundRect(cardR, 16 * d, 16 * d, line)
            val ix = cardR.left + 14 * d; val isz = 30 * d; val iy = cardR.centerY() - isz / 2
            cd.icon?.let { ic -> ic.setBounds(ix.toInt(), iy.toInt(), (ix + isz).toInt(), (iy + isz).toInt()); ic.alpha = (255 * fade).toInt(); ic.draw(c); ic.alpha = 255 }
            val tx = ix + isz + 12 * d
            text.textAlign = Paint.Align.LEFT; text.typeface = light
            text.textSize = 11 * d; text.letterSpacing = 0.08f; text.color = Color.argb((150 * fade).toInt(), 170, 200, 245)
            val hasTitle = cd.title.isNotEmpty()
            val hy = if (hasTitle) cardR.top + 19 * d else cardR.top + 25 * d
            c.drawText(cd.head, tx, hy, text)
            text.letterSpacing = 0.01f
            if (hasTitle) {
                text.textSize = 14.5f * d; text.color = Color.argb((240 * fade).toInt(), 240, 245, 255)
                c.drawText(cd.title, tx, cardR.top + 38 * d, text)
                text.textSize = 13 * d; text.color = Color.argb((175 * fade).toInt(), 205, 220, 245)
                c.drawText(cd.body, tx, cardR.top + 55 * d, text)
            } else {
                text.textSize = 14 * d; text.color = Color.argb((220 * fade).toInt(), 225, 235, 255)
                c.drawText(cd.body, tx, cardR.top + 46 * d, text)
            }
            y += ch + gap
        }
        if (vis.size > shown) {
            text.textAlign = Paint.Align.CENTER; text.textSize = 11.5f * d; text.letterSpacing = 0.12f
            text.color = Color.argb((140 * fade0).toInt(), 170, 200, 245)
            c.drawText("+ ${vis.size - shown} more", w / 2, y + 10 * d, text)
            y += 18 * d
        }
        text.textAlign = Paint.Align.CENTER
        return y
    }

    // ---- Swiping a notification away: it follows the finger sideways; far enough (or flicked) and it flies off and
    // is cleared, otherwise it springs back. One the app won't let go of always springs back.
    private var frameDt = 0f
    private val goneKeys = HashSet<String>()
    private var shownCards: List<Card> = emptyList()
    private var swipeIdx = -1
    private var swipeDx = 0f
    private var swiping = false
    /** The card the finger went down on (it can be swiped once the finger moves sideways), or -1. */
    private var downCard = -1
    /** A card let go of short of flying off: it's springing back into place. */
    private var springBack = false
    private var flyKey: String? = null
    private var flyX = 0f
    private var flyDir = 0f
    private var flyItem: NexusNotifications.Item? = null
    private var swipeVel: android.view.VelocityTracker? = null

    /** Moves a card flying off or springing back on by a frame; a card that's flown off is cleared. */
    private fun advanceSwipe(w: Float) {
        val dt = frameDt
        if (flyKey != null) {
            flyX += flyDir * 2600 * d * dt
            if (kotlin.math.abs(flyX) >= w || dt == 0f && kotlin.math.abs(flyX) >= w * 0.9f) {
                flyItem?.let { NexusNotifications.swipedAway(context, it) }
                flyKey?.let { goneKeys.add(it) }
                flyKey = null; flyItem = null; flyX = 0f; swipeIdx = -1
            }
        } else if (springBack) {
            swipeDx *= kotlin.math.exp(-dt * 16f)
            if (kotlin.math.abs(swipeDx) < 0.5f * d) { swipeDx = 0f; swipeIdx = -1; springBack = false }
        }
    }

    // ---- Music: what's playing (album art, song, artist, how far in) with previous / play-pause / next. The
    // buttons work without unlocking (as on the phone's own lock screen); tapping the song unlocks, then opens it.
    private val musicR = RectF()
    private val prevR = RectF()
    private val playR = RectF()
    private val nextR = RectF()
    private val artR = RectF()
    private val artPath = android.graphics.Path()
    private val glyph = android.graphics.Path()
    private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var musicFor: NowPlaying.Info? = null
    private var musicW = -1f
    private var mHead = ""
    private var mTitle = ""
    private var mArtist = ""
    /** What the finger went down on: 0 the song, 1 previous, 2 play / pause, 3 next (or -1). */
    private var musicPressed = -1

    /** Draws the music card from [top]; returns where what comes after it starts (or [top] if nothing's playing). */
    private fun drawMusic(c: Canvas, w: Float, top: Float, fade: Float): Float {
        musicR.setEmpty(); prevR.setEmpty(); playR.setEmpty(); nextR.setEmpty()
        val m = a.music.info ?: return top
        val ch = 128 * d
        musicR.set(16 * d, top, w - 16 * d, top + ch)
        val press = if (musicPressed == 0) 1.5f else 1f
        fill.color = Color.argb((min(255f, 78 * press) * fade).toInt(), 30, 60, 140)
        c.drawRoundRect(musicR, 18 * d, 18 * d, fill)
        line.strokeWidth = 1f * d; line.color = Color.argb((110 * fade).toInt(), 140, 190, 255)
        c.drawRoundRect(musicR, 18 * d, 18 * d, line)
        // Album art (or a note, if the app has none)
        val asz = 72 * d
        artR.set(musicR.left + 14 * d, musicR.top + 14 * d, musicR.left + 14 * d + asz, musicR.top + 14 * d + asz)
        val art = m.art
        if (art != null && !art.isRecycled) {
            artPath.reset(); artPath.addRoundRect(artR, 10 * d, 10 * d, android.graphics.Path.Direction.CW)
            c.save(); c.clipPath(artPath)
            artPaint.alpha = (255 * fade).toInt().coerceIn(0, 255)
            c.drawBitmap(art, null, artR, artPaint)
            c.restore()
        } else {
            fill.color = Color.argb((90 * fade).toInt(), 60, 100, 200); c.drawRoundRect(artR, 10 * d, 10 * d, fill)
            val nx = artR.centerX(); val ny = artR.centerY()
            fill.color = Color.argb((220 * fade).toInt(), 200, 225, 255)
            c.drawCircle(nx - 6 * d, ny + 9 * d, 6 * d, fill)
            c.drawRect(nx - 1 * d, ny - 14 * d, nx + 1.5f * d, ny + 9 * d, fill)
            c.drawRect(nx - 1 * d, ny - 14 * d, nx + 10 * d, ny - 10 * d, fill)
        }
        // The words, shortened to fit (worked out when the song or the width changes)
        val tx = artR.right + 14 * d; val tw = musicR.right - 14 * d - tx
        if (m !== musicFor || w != musicW) {
            musicFor = m; musicW = w
            tp.typeface = light; tp.letterSpacing = 0.12f; tp.textSize = 10.5f * d
            mHead = android.text.TextUtils.ellipsize(m.app.uppercase() + if (m.playing) "" else "  ·  PAUSED", tp, tw, android.text.TextUtils.TruncateAt.END).toString()
            tp.letterSpacing = 0.01f; tp.textSize = 15.5f * d
            mTitle = android.text.TextUtils.ellipsize(m.title, tp, tw, android.text.TextUtils.TruncateAt.END).toString()
            tp.textSize = 13 * d
            mArtist = android.text.TextUtils.ellipsize(m.artist, tp, tw, android.text.TextUtils.TruncateAt.END).toString()
        }
        text.textAlign = Paint.Align.LEFT; text.typeface = light
        text.textSize = 10.5f * d; text.letterSpacing = 0.12f; text.color = Color.argb((150 * fade).toInt(), 170, 200, 245)
        c.drawText(mHead, tx, musicR.top + 30 * d, text)
        text.letterSpacing = 0.01f
        text.textSize = 15.5f * d; text.color = Color.argb((245 * fade).toInt(), 240, 245, 255)
        c.drawText(mTitle, tx, musicR.top + 52 * d, text)
        text.textSize = 13 * d; text.color = Color.argb((180 * fade).toInt(), 205, 220, 245)
        c.drawText(mArtist, tx, musicR.top + 71 * d, text)
        // How far into the song
        val py = musicR.top + 84 * d
        if (m.duration > 0L) {
            val k = (m.positionNow().toFloat() / m.duration).coerceIn(0f, 1f)
            line.strokeWidth = 2.5f * d
            line.color = Color.argb((50 * fade).toInt(), 200, 220, 255); c.drawLine(tx, py, tx + tw, py, line)
            line.color = Color.argb((220 * fade).toInt(), 170, 210, 255); c.drawLine(tx, py, tx + tw * k, py, line)
        }
        // Previous, play / pause, next
        val cx = tx + tw / 2; val cy = musicR.top + 106 * d; val bw = 44 * d
        playR.set(cx - bw / 2, cy - bw / 2, cx + bw / 2, cy + bw / 2)
        prevR.set(playR.left - 12 * d - bw, playR.top, playR.left - 12 * d, playR.bottom)
        nextR.set(playR.right + 12 * d, playR.top, playR.right + 12 * d + bw, playR.bottom)
        fill.color = Color.argb(((if (musicPressed == 2) 90 else 45) * fade).toInt(), 140, 190, 255)
        c.drawCircle(cx, cy, 19 * d, fill)
        val col = Color.argb((235 * fade).toInt(), 235, 242, 255)
        fill.color = col
        if (m.playing) {
            c.drawRect(cx - 6.5f * d, cy - 8 * d, cx - 2f * d, cy + 8 * d, fill)
            c.drawRect(cx + 2f * d, cy - 8 * d, cx + 6.5f * d, cy + 8 * d, fill)
        } else {
            glyph.reset(); glyph.moveTo(cx - 5 * d, cy - 9 * d); glyph.lineTo(cx + 9 * d, cy); glyph.lineTo(cx - 5 * d, cy + 9 * d); glyph.close()
            c.drawPath(glyph, fill)
        }
        for (side in 0..1) {
            val r = if (side == 0) prevR else nextR
            val bx = r.centerX(); val sg = if (side == 0) -1f else 1f
            fill.color = if (musicPressed == (if (side == 0) 1 else 3)) Color.argb((255 * fade).toInt(), 255, 255, 255) else col
            glyph.reset()
            glyph.moveTo(bx - sg * 6 * d, cy - 7 * d); glyph.lineTo(bx + sg * 4 * d, cy); glyph.lineTo(bx - sg * 6 * d, cy + 7 * d); glyph.close()
            c.drawPath(glyph, fill)
            c.drawRect(min(bx + sg * 4 * d, bx + sg * 6.5f * d), cy - 7 * d, max(bx + sg * 4 * d, bx + sg * 6.5f * d), cy + 7 * d, fill)
        }
        text.textAlign = Paint.Align.CENTER
        return musicR.bottom + 10 * d
    }

    private val glowShader = RadialGradient(0f, 0f, 1f, Color.rgb(60, 120, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private val ruleShader = LinearGradient(-1f, 0f, 1f, 0f, intArrayOf(Color.TRANSPARENT, Color.rgb(140, 190, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    private val edges = intArrayOf(0, 1, 1, 3, 3, 2, 2, 0, 4, 5, 5, 7, 7, 6, 6, 4, 0, 4, 1, 5, 2, 6, 3, 7)
    private val corners = arrayOf(floatArrayOf(-1f, 1f), floatArrayOf(1f, 1f), floatArrayOf(1f, -1f), floatArrayOf(-1f, -1f))
    private val sortedFaces = arrayOf(0, 1, 2, 3, 4, 5)
    private var bg: Bitmap? = null

    fun restart() { t = 0f; lastNs = 0L; reset(); loadFaces(); loadBackground(); notified = false; previewed = false; invalidate() }
    private var notified = false

    /**
     * The wake-up cover is already showing this lock screen (a picture of it, made the moment the screen came
     * on), so there's no fade-in here: the same frame stays put until the cover lifts, then it carries on.
     */
    private var previewed = false
    private var holdUntil = 0L
    /** Making that picture right now (no time passes, nothing else happens). */
    private var previewing = false

    /** Draws the lock screen once into a picture for the wake-up cover. */
    fun renderPreview(): Bitmap? {
        if (width <= 0 || height <= 0) return null
        return try {
            val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            previewing = true
            drawFrame(Canvas(b))
            b
        } catch (_: Throwable) { null } finally { previewing = false }
    }

    /** The cover took the picture: skip the fade-in, and hold the picture's frame until the cover lifts. */
    fun previewShown() { previewed = true; holdUntil = android.os.SystemClock.uptimeMillis() + 1500; lastNs = 0L }
    private val power = a.getSystemService(android.os.PowerManager::class.java)

    private fun litAndInFront(): Boolean {
        if (power?.isInteractive != true) return false
        if (display?.state != android.view.Display.STATE_ON) return false
        return a.hasWindowFocus()
    }
    fun reset() { dragY = 0f; dragging = false; asked = false; invalidate() }

    /**
     * Icons for the cube's faces: only the apps that are open right now (the ones in NEXUS Recent Apps,
     * newest first). Close an app there and it leaves the cube. Icons only, never what's on screen.
     */
    @Volatile private var faces: List<Bitmap> = emptyList()

    private fun loadFaces() {
        Bg.thread {
            val pm = a.packageManager
            // The apps that are open right now, newest first (the same list as Recent Apps). Each app appears once.
            val pkgs = Recents.list(a).map { it.first }.distinct()
                .filter { it != a.packageName && pm.getLaunchIntentForPackage(it) != null }
            val out = ArrayList<Bitmap>()
            val size = 256
            fun glass(): Bitmap {
                val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val c = Canvas(b)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.shader = LinearGradient(0f, 0f, 0f, size.toFloat(), Color.rgb(16, 30, 70), Color.rgb(6, 10, 26), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
                return b
            }
            for (pkg in pkgs) {
                if (out.size >= 6) break
                val icon = try { pm.getApplicationIcon(pkg) } catch (_: Exception) { null } ?: continue
                // Dark glass face with the app's icon in the middle
                val b = glass()
                icon.setBounds(size / 5, size / 5, size * 4 / 5, size * 4 / 5)
                icon.draw(Canvas(b))
                out.add(b)
            }
            // Faces without an app are plain glass (never a repeat of an app)
            val empty = glass()
            while (out.size < 6) out.add(empty)
            post { faces = out }
        }.start()
    }

    // ---- The other backgrounds (Settings → Lock screen → Background), each painted once and reused
    /** Which background, read when the lock screen comes up (Settings may have changed it). */
    private var bgKind = "home"
    /** "Same as home screen": the home style's background (see [StyleBackdrop]), read as the lock screen comes up. */
    private var homeKind = "nexus"
    private var homeBg: Bitmap? = null
    private var homeBgKind = ""
    private var plainBg: Bitmap? = null
    private var plainKind = ""
    private var photo: Bitmap? = null
    private var photoStamp = -1L
    private val photoDst = RectF()
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var scrim: LinearGradient? = null
    private var scrimH = -1f

    /** Called as the lock screen comes up: picks up a background (or photo) changed in Settings. */
    fun loadBackground() {
        bgKind = LockActivity.background(context)
        homeKind = StyleBackdrop.kind(context)
        if (bgKind != "photo") { photo?.recycle(); photo = null; photoStamp = -1L; return }
        val f = LockActivity.photoFile(context)
        val stamp = if (f.exists()) f.lastModified() else -1L
        if (stamp == photoStamp && photo != null) return
        photo?.recycle(); photo = null; photoStamp = stamp
        if (stamp < 0) return
        photo = try { android.graphics.BitmapFactory.decodeFile(f.absolutePath) } catch (_: Throwable) { null }
    }

    private fun photoBmp(): Bitmap? = photo?.takeIf { !it.isRecycled }

    /** Darker at the top (behind the clock) and the bottom, a little over the rest, so the words always read. */
    private fun scrimShader(h: Float): LinearGradient {
        scrim?.let { if (scrimH == h) return it }
        scrimH = h
        return LinearGradient(0f, 0f, 0f, h, intArrayOf(Color.argb(150, 0, 0, 0), Color.argb(80, 0, 0, 0), Color.argb(95, 0, 0, 0), Color.argb(170, 0, 0, 0)),
            floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP).also { scrim = it }
    }

    private fun plainBackdrop(kind: String): Bitmap {
        val cur = plainBg
        if (cur != null && cur.width == width && cur.height == height && plainKind == kind) return cur
        cur?.recycle()
        val w = width.toFloat(); val h = height.toFloat()
        val b = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun grad(vararg cols: Int) { p.shader = LinearGradient(0f, 0f, 0f, h, cols, null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null }
        fun light(x: Float, y: Float, r: Float, col: Int) { p.shader = RadialGradient(x, y, r, col, Color.TRANSPARENT, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null }
        when (kind) {
            "gray" -> { grad(Color.rgb(78, 82, 90), Color.rgb(56, 59, 66), Color.rgb(30, 32, 37)); light(w / 2, h * 0.3f, w * 0.95f, Color.argb(60, 235, 238, 245)) }
            "midnight" -> { grad(Color.rgb(6, 10, 30), Color.rgb(12, 22, 58), Color.rgb(3, 5, 16)); light(w * 0.7f, h * 0.2f, w * 0.8f, Color.argb(70, 90, 120, 255)) }
            "aurora" -> {
                grad(Color.rgb(4, 14, 22), Color.rgb(6, 26, 34), Color.rgb(2, 8, 12))
                light(w * 0.25f, h * 0.22f, w * 0.85f, Color.argb(90, 40, 220, 170)); light(w * 0.85f, h * 0.38f, w * 0.7f, Color.argb(70, 80, 140, 255))
            }
            "ember" -> {
                grad(Color.rgb(20, 8, 10), Color.rgb(36, 12, 14), Color.rgb(10, 4, 6))
                light(w * 0.5f, h * 0.85f, w * 0.95f, Color.argb(110, 255, 110, 50)); light(w * 0.2f, h * 0.2f, w * 0.6f, Color.argb(40, 255, 160, 90))
            }
            else -> c.drawColor(Color.BLACK)
        }
        if (kind != "black") {
            // A soft darker edge all round
            p.shader = RadialGradient(w / 2, h * 0.45f, max(w, h) * 0.78f, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(120, 0, 0, 0)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p); p.shader = null
        }
        plainBg = b; plainKind = kind
        return b
    }

    private fun backdrop(): Bitmap {
        val cur = bg
        if (cur != null && cur.width == width && cur.height == height) return cur
        cur?.recycle()
        val w = width.toFloat(); val h = height.toFloat()
        val b = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(Color.rgb(2, 4, 14), Color.rgb(7, 14, 38), Color.rgb(1, 2, 8)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p); p.shader = null
        p.strokeWidth = 1f; p.color = Color.argb(12, 140, 190, 255)
        var x = 0f; while (x < w) { c.drawLine(x, 0f, x, h, p); x += 40 * d }
        var y = 0f; while (y < h) { c.drawLine(0f, y, w, y, p); y += 40 * d }
        bg = b
        return b
    }

    // Battery info, refreshed every couple of seconds (not every frame)
    private var batLevel = -1
    private var batCharging = false
    private var batFullIn = -1L
    private var batReadAt = 0L

    private fun readBattery() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - batReadAt < 2000 && batReadAt != 0L) return
        batReadAt = now
        try {
            val bm = a.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            batLevel = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val st = a.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = st?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val plugged = (st?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            batCharging = plugged && (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
        } catch (_: Exception) {}
    }

    private fun fullInText(ms: Long): String? {
        if (ms <= 0L) return null
        val m = (ms / 60000L).toInt()
        return if (m >= 60) "Full in ${m / 60}h ${m % 60}m" else "Full in ${max(1, m)}m"
    }

    /** Draws a frame; if anything ever goes wrong while drawing, that frame is skipped and noted, never a crash. */
    override fun onDraw(c: Canvas) {
        val saved = c.saveCount
        try { drawFrame(c) } catch (t: Throwable) {
            c.restoreToCount(saved)
            if (!drawProblemNoted) { drawProblemNoted = true; App.noteProblem(context, "the lock screen", t) }
            postInvalidateOnAnimation()
        }
    }
    private var drawProblemNoted = false

    /** The world behind the lock screen (the same as behind the home screen). */
    private val world = Ps2World(context)

    private fun drawFrame(c: Canvas) {
        val now = System.nanoTime()
        // Time stands still while making the cover's picture, and while the cover still shows that picture
        val hold = previewing || (previewed && !notified && android.os.SystemClock.uptimeMillis() < holdUntil)
        val dt = if (lastNs == 0L || hold) 0f else min(0.05f, (now - lastNs) / 1e9f)
        frameDt = dt
        if (!previewing) lastNs = now
        t += dt
        val w = width.toFloat(); val h = height.toFloat()
        // Quick, eased reveal once it's on screen (ease-out: most of it shows in the first moment);
        // none when the cover already showed it
        val introK = if (previewing || previewed) 1f else min(1f, t / LockActivity.INTRO_LEN)
        val intro = 1f - (1f - introK) * (1f - introK) * (1f - introK)
        val lift = -dragY // content follows the finger up
        // The background chosen in Settings → Lock screen → Background
        val kind = bgKind
        val photo = if (kind == "photo") photoBmp() else null
        when {
            photo != null -> {
                // The photo filling the screen (cut to fit, never stretched), softly darkened so everything reads
                val sc = max(w / photo.width, h / photo.height)
                val pw = photo.width * sc; val ph = photo.height * sc
                photoDst.set((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2)
                c.drawBitmap(photo, null, photoDst, photoPaint)
                fill.shader = scrimShader(h); fill.color = Color.WHITE; c.drawRect(0f, 0f, w, h, fill); fill.shader = null
            }
            kind == "home" && homeKind != "nexus" -> {
                // The home style's own background (the gray room, the dashboard's slate, the desktop's wallpaper)
                val cur = homeBg
                val b = if (cur != null && cur.width == width && cur.height == height && homeBgKind == homeKind) cur
                        else StyleBackdrop.bitmap(width, height, d, homeKind).also { cur?.recycle(); homeBg = it; homeBgKind = homeKind }
                c.drawBitmap(b, 0f, 0f, null)
                // (On the light gray, a little shade behind the clock and the words so they read)
                if (StyleBackdrop.light(homeKind)) { fill.shader = scrimShader(h); fill.color = Color.WHITE; fill.alpha = 150; c.drawRect(0f, 0f, w, h, fill); fill.shader = null; fill.alpha = 255 }
            }
            kind == "world" || kind == "photo" || kind == "home" -> {
                c.drawBitmap(backdrop(), 0f, 0f, null)
                // The world: grey glass towers and balls of coloured light, the same as behind the home screen
                // (A little softer than it used to be: the towers' glass and edges now catch more light)
                world.draw(c, width, height, dt, intro, 0.64f, 0.78f)
            }
            else -> c.drawBitmap(plainBackdrop(kind), 0f, 0f, null)
        }
        // Lift the black wake-up cover only once the NEXUS lock screen is really what's on screen:
        // the screen is lit, and NEXUS has the focus (it doesn't while the phone's own lock screen is
        // still drawn on top). The fade-in then starts from black, so the switch is seamless.
        if (!previewing && !notified && litAndInFront()) {
            notified = true
            if (!previewed) t = 0f
            lastNs = now
            NexusAccessibility.instance?.lockReady()
        }

        val fade = (1f - dragY / (h * 0.35f)).coerceIn(0f, 1f) * intro

        updateClock()
        text.typeface = light

        // Clock, date and battery: top third, clear of everything else
        val clockY = h * 0.24f + lift * 0.5f
        text.typeface = thin
        text.textSize = 88 * d; text.letterSpacing = 0.02f
        text.color = Color.argb((255 * fade).toInt(), 240, 246, 255)
        clockGlow.draw(c, clockText, w / 2 - text.measureText(clockText) / 2, clockY, 88 * d, 16 * d, Color.argb((150 * fade).toInt(), 60, 130, 255))
        c.drawText(clockText, w / 2, clockY, text)
        text.typeface = light
        text.textSize = 15 * d; text.letterSpacing = 0.14f
        text.color = Color.argb((210 * fade).toInt(), 190, 210, 245)
        c.drawText(dateText, w / 2, clockY + 40 * d, text)
        readBattery()
        val bat = batLevel
        if (bat >= 0) {
            val charging = batCharging
            val label = when {
                charging && bat >= 100 -> "Charged"
                charging -> "Charging  ·  $bat%"
                else -> "$bat%"
            }
            text.textSize = 12 * d; text.letterSpacing = 0.15f; text.textAlign = Paint.Align.LEFT
            val labelW = text.measureText(label)
            // Battery outline + label, centred together
            val bw = 22 * d; val bh = 11 * d
            val total = bw + 3 * d + 8 * d + labelW
            val bx = w / 2 - total / 2; val byy = clockY + 62 * d
            line.strokeWidth = 1.2f * d; line.color = Color.argb((170 * fade).toInt(), 170, 200, 245)
            c.drawRoundRect(bx, byy, bx + bw, byy + bh, 2 * d, 2 * d, line)
            c.drawRect(bx + bw + 1 * d, byy + bh * 0.3f, bx + bw + 3 * d, byy + bh * 0.7f, line)
            val low = bat <= 15 && !charging
            val pulse = if (charging) 0.65f + 0.35f * sin(t * 3f) else 1f
            fill.color = when {
                charging -> Color.argb((220 * fade * pulse).toInt(), 110, 230, 150)
                low -> Color.argb((200 * fade).toInt(), 255, 120, 110)
                else -> Color.argb((190 * fade).toInt(), 170, 210, 255)
            }
            c.drawRect(bx + 2 * d, byy + 2 * d, bx + 2 * d + (bw - 4 * d) * bat / 100f, byy + bh - 2 * d, fill)
            if (charging) {
                // Lightning bolt over the battery
                bolt.reset()
                val mx = bx + bw / 2; val top = byy - 2 * d; val bot = byy + bh + 2 * d
                bolt.moveTo(mx + 2 * d, top); bolt.lineTo(mx - 3.5f * d, byy + bh * 0.55f); bolt.lineTo(mx, byy + bh * 0.55f)
                bolt.lineTo(mx - 2 * d, bot); bolt.lineTo(mx + 3.5f * d, byy + bh * 0.42f); bolt.lineTo(mx, byy + bh * 0.42f); bolt.close()
                fill.color = Color.argb((255 * fade).toInt(), 255, 255, 255)
                c.drawPath(bolt, fill)
            }
            text.color = if (charging) Color.argb((220 * fade).toInt(), 150, 235, 175) else Color.argb((170 * fade).toInt(), 170, 200, 245)
            c.drawText(label, bx + bw + 11 * d, byy + bh - 1 * d, text)
            text.textAlign = Paint.Align.CENTER
        }

        // Notifications, under the clock (only if NEXUS has notification access and you've allowed them here)
        val handleY = h - 70 * d
        val cardsTop = clockY + 92 * d + lift * 0.4f
        val musicEnd = drawMusic(c, w, cardsTop, fade)
        val cardsEnd = if (musicEnd > cardsTop) drawCards(c, w, musicEnd, max(musicEnd + 64 * d, handleY - 170 * d), fade, room = handleY - 170 * d)
                       else drawCards(c, w, cardsTop, handleY - 170 * d, fade)
        val hasCards = cardsEnd > cardsTop
        // The cube: in its usual place, or lower and a little smaller when there are notifications
        val cubeTarget = if (hasCards) (cardsEnd + handleY) / 2f - 6 * d else h * 0.6f
        val kTarget = if (hasCards) 0.72f else 1f
        if (cubeY < 0f) { cubeY = cubeTarget; cubeK = kTarget }
        val ease = min(1f, dt * 6f)
        cubeY += (cubeTarget - cubeY) * ease; cubeK += (kTarget - cubeK) * ease

        // (The world behind the lock screen fills this space: nothing else is drawn over its towers)

        // Swipe-up handle: chevrons that breathe, and a glow line
        val by = h - 70 * d + lift
        for (k in 0 until 3) {
            val ph = ((t * 1.2f - k * 0.25f) % 1f + 1f) % 1f
            val alpha = (sin(ph * Math.PI).toFloat() * 200 * fade).toInt()
            line.color = Color.argb(alpha, 200, 225, 255); line.strokeWidth = 2f * d
            val yy = by - k * 10 * d
            c.drawLine(w / 2 - 12 * d, yy + 6 * d, w / 2, yy, line); c.drawLine(w / 2, yy, w / 2 + 12 * d, yy + 6 * d, line)
        }
        c.save(); c.translate(w / 2, 0f); c.scale(w * 0.2f, 1f)
        fill.color = Color.WHITE; fill.alpha = (150 * fade).toInt(); fill.shader = ruleShader
        c.drawRect(-1f, by + 14 * d, 1f, by + 15.2f * d, fill); fill.shader = null
        c.restore()

        // Spring back when let go
        if (!dragging && dragY > 0f) dragY = max(0f, dragY - dt * h * 2.5f)
        // The bottom edge (where the phone's buttons would be) in one plain colour: the strip that hides the phone's
        // buttons is the same colour, so it can never be seen
        fill.color = NexusAccessibility.LOCK_BOTTOM
        c.drawRect(0f, h - NexusAccessibility.lockStripPx(context), w, h, fill)
        // Fade in from black
        if (intro < 1f) { fill.color = Color.argb(((1f - intro) * 255).toInt(), 0, 0, 0); c.drawRect(0f, 0f, w, h, fill) }
        // Unlocking under NEXUS's fade: hold this frame (the phone puts everything into showing your app)
        if (NexusAccessibility.coverBusy && !previewing) { removeCallbacks(resumeAfterCover); postDelayed(resumeAfterCover, 50) }
        // Untouched, nothing but the background moving: 30 frames a second (20 with battery saver), see FramePace
        else if (!previewing && !dragging && !swiping && dragY == 0f && introK >= 1f && android.os.SystemClock.uptimeMillis() - touchAt > 2000L) {
            val nowMs = android.os.SystemClock.uptimeMillis()
            if (!pacePosted || nowMs - pacePostedAt > 250L) { pacePosted = true; pacePostedAt = nowMs; FramePace.idle(this, paceFrame) }
        }
        else postInvalidateOnAnimation()
    }

    /** When the lock screen was last touched, and the paced frame waiting (one at a time). */
    private var touchAt = 0L
    private var pacePosted = false
    private var pacePostedAt = 0L
    private val paceFrame = Runnable { pacePosted = false; postInvalidateOnAnimation() }

    private val resumeAfterCover = object : Runnable {
        override fun run() { if (NexusAccessibility.coverBusy) postDelayed(this, 50) else invalidate() }
    }

    private val bolt = android.graphics.Path()
    private val px = FloatArray(8); private val py = FloatArray(8)
    private val mtx = android.graphics.Matrix()
    private val src = FloatArray(8)
    private val dst = FloatArray(8)
    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rot = FloatArray(3)

    /** Turns a cube point (±1 coordinates) the same way the cube is turned. */
    private fun turn(x: Float, y: Float, z: Float, ang: Float) {
        val ca = cos(ang); val sa = sin(ang); val cb = cos(0.5f); val sb = sin(0.5f)
        val x1 = x * ca + z * sa; val z1 = -x * sa + z * ca
        rot[0] = x1; rot[1] = y * cb - z1 * sb; rot[2] = y * sb + z1 * cb
    }

    // Each face: outward direction (n) and its "up" direction (u), so pictures sit the right way round
    private val faceDefs = arrayOf(
        floatArrayOf(0f, 0f, -1f, 0f, 1f, 0f), floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f),
        floatArrayOf(0f, 0f, 1f, 0f, 1f, 0f), floatArrayOf(-1f, 0f, 0f, 0f, 1f, 0f),
        floatArrayOf(0f, 1f, 0f, 0f, 0f, 1f), floatArrayOf(0f, -1f, 0f, 0f, 0f, -1f)
    )


    private val faceDepth = FloatArray(6)

    private fun cube(c: Canvas, cx: Float, cy: Float, s: Float, ang: Float, alpha: Float) {
        // Pictures on the faces that face you (far ones first), drawn in perspective
        val pics = faces
        if (pics.isNotEmpty()) {
            for (f in 0 until 6) { val fd = faceDefs[f]; turn(fd[0], fd[1], fd[2], ang); faceDepth[f] = rot[2] }
            // Far faces first (sorted in place: no new lists while drawing)
            for (x in 0 until 6) sortedFaces[x] = x
            for (x in 1 until 6) { val v = sortedFaces[x]; var y = x - 1; while (y >= 0 && faceDepth[sortedFaces[y]] < faceDepth[v]) { sortedFaces[y + 1] = sortedFaces[y]; y-- }; sortedFaces[y + 1] = v }
            for (f in sortedFaces) {
                if (faceDepth[f] > -0.05f) continue // facing away
                val fd = faceDefs[f]
                val nx = fd[0]; val ny = fd[1]; val nz = fd[2]; val ux = fd[3]; val uy = fd[4]; val uz = fd[5]
                // right = n × u
                val rx = ny * uz - nz * uy; val ry = nz * ux - nx * uz; val rz = nx * uy - ny * ux
                for (k in 0 until 4) {
                    val cr = corners[k]
                    turn(nx + rx * cr[0] + ux * cr[1], ny + ry * cr[0] + uy * cr[1], nz + rz * cr[0] + uz * cr[1], ang)
                    val pr = 3.2f / (3.2f + rot[2])
                    dst[k * 2] = cx + rot[0] * s * pr; dst[k * 2 + 1] = cy - rot[1] * s * pr
                }
                val bmp = pics.getOrNull(f) ?: continue
                src[0] = 0f; src[1] = 0f; src[2] = bmp.width.toFloat(); src[3] = 0f
                src[4] = bmp.width.toFloat(); src[5] = bmp.height.toFloat(); src[6] = 0f; src[7] = bmp.height.toFloat()
                mtx.setPolyToPoly(src, 0, dst, 0, 4)
                // Faces turned further away are dimmer
                facePaint.alpha = (255 * alpha * (0.45f + 0.55f * (-faceDepth[f]).coerceIn(0f, 1f))).toInt().coerceIn(0, 255)
                c.drawBitmap(bmp, mtx, facePaint)
            }
        }
        // Glowing edges
        var i = 0
        for (yy in 0..1) for (zz in 0..1) for (xx in 0..1) {
            turn((xx * 2 - 1).toFloat(), (yy * 2 - 1).toFloat(), (zz * 2 - 1).toFloat(), ang)
            val pr = 3.2f / (3.2f + rot[2])
            px[i] = cx + rot[0] * s * pr; py[i] = cy - rot[1] * s * pr
            i++
        }
        line.strokeWidth = 1.4f * d; line.color = Color.argb((255 * min(1f, alpha * 2.4f)).toInt(), 170, 210, 255)
        val e = edges
        var k = 0
        while (k < e.size) { c.drawLine(px[e[k]], py[e[k]], px[e[k + 1]], py[e[k + 1]], line); k += 2 }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        touchAt = android.os.SystemClock.uptimeMillis()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = e.y; downX = e.x; downAt = e.eventTime; dragging = true
                pressed = cardRects.indexOfFirst { it.contains(e.x, e.y) }
                musicPressed = when {
                    playR.contains(e.x, e.y) -> 2; prevR.contains(e.x, e.y) -> 1; nextR.contains(e.x, e.y) -> 3
                    musicR.contains(e.x, e.y) -> 0; else -> -1
                }
                swiping = false
                downCard = if (flyKey == null) pressed else -1
                swipeVel?.recycle(); swipeVel = android.view.VelocityTracker.obtain().also { it.addMovement(e) }
            }
            MotionEvent.ACTION_MOVE -> {
                swipeVel?.addMovement(e)
                val dx = e.x - downX; val dy = e.y - downY
                // Sideways on a notification: it's being swiped away (not the swipe up to unlock)
                if (!swiping && !asked && downCard >= 0 && flyKey == null && kotlin.math.abs(dx) > 12 * d && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.2f) {
                    swiping = true; springBack = false; swipeIdx = downCard; pressed = -1; musicPressed = -1; dragY = 0f
                }
                if (swiping) { swipeDx = dx; invalidate(); return true }
                dragY = max(0f, downY - e.y)
                if (kotlin.math.abs(dy) > 10 * d || kotlin.math.abs(dx) > 10 * d) { pressed = -1; musicPressed = -1 }
                if (!asked && dragY > height * 0.18f) { asked = true; performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); a.requestUnlock() }
            }
            MotionEvent.ACTION_UP -> {
                dragging = false
                swipeVel?.addMovement(e); swipeVel?.computeCurrentVelocity(1000)
                val vx = swipeVel?.xVelocity ?: 0f
                swipeVel?.recycle(); swipeVel = null
                if (swiping) {
                    swiping = false
                    val cd = shownCards.getOrNull(swipeIdx)
                    val far = kotlin.math.abs(swipeDx) > width * 0.3f || (kotlin.math.abs(vx) > 900 * d && vx * swipeDx > 0f)
                    if (cd != null && far) {
                        flyKey = cd.item.key; flyItem = cd.item; flyX = swipeDx; flyDir = if (swipeDx >= 0f) 1f else -1f
                        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    } else springBack = true
                    downCard = -1
                    // (Not far enough: it springs back)
                    invalidate()
                    return true
                }
                val tapped = pressed
                pressed = -1
                val mp = musicPressed
                musicPressed = -1
                val quick = e.eventTime - downAt < 600
                // The music buttons: straight away, no unlocking
                if (!asked && mp > 0 && quick) {
                    when (mp) { 1 -> a.music.previous(); 2 -> a.music.playPause(); else -> a.music.next() }
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    return true
                }
                // The song itself: unlock with the phone's own PIN / fingerprint, then the music app opens
                if (!asked && mp == 0 && quick) {
                    asked = true
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    a.openMusic()
                    return true
                }
                downCard = -1
                // A tap on a notification: unlock with the phone's own PIN / fingerprint, then it opens
                if (!asked && tapped >= 0 && quick) {
                    shownCards.getOrNull(tapped)?.let { cd ->
                        asked = true
                        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        a.openNotification(cd.item)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (swiping) springBack = true
                dragging = false; pressed = -1; musicPressed = -1; swiping = false; downCard = -1
                swipeVel?.recycle(); swipeVel = null
            }
        }
        return true
    }
}
