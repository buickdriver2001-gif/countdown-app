package com.gamehub.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** One app icon on the phone (an app can have more than one, each its own [component]). */
class AppItem(val label: String, val pkg: String, val isGame: Boolean, val component: android.content.ComponentName? = null,
              /** Changes when the app is updated (so its new icon is picked up). */ val stamp: String = "") { var icon: Drawable? = null }

/**
 * Full-screen app drawer in NEXUS style: search, Games first, then every app A–Z in a grid.
 * In "add" mode, tapping an app adds it to NEXUS instead of opening it.
 */
@SuppressLint("ViewConstructor")
class AppDrawer(private val a: Activity, private val sfx: Sfx,
                private val onOpen: (AppItem) -> Unit, private val onAdd: (List<AppItem>) -> Unit,
                private val inNexus: (String) -> Boolean) : FrameLayout(a) {

    private val d = resources.displayMetrics.density
    private val terminal: Boolean get() = NexusUi.terminal(a)
    private val accent: Int get() = if (terminal) Color.rgb(92, 235, 125) else NexusUi.BLUE
    private val primaryText: Int get() = if (terminal) Color.rgb(180, 255, 194) else NexusUi.TEXT
    private val mutedText: Int get() = if (terminal) Color.rgb(66, 160, 86) else NexusUi.MUTED
    private val terminalMono get() = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
    private var apps: List<AppItem> = emptyList()
    private var addMode = false
    /** Apps ticked for adding (by package). */
    private val picked = LinkedHashSet<String>()
    private val addBar = TextView(a)
    /** Cells currently on screen, by package (an app can appear twice: Games and All apps). */
    /** An app's place in the list (some apps have two icons): its box, its tick, its picture, as last shown. */
    private class Cell(val box: LinearLayout, val tick: TextView, val icon: ImageView) { var shown = "" }
    private val cells = HashMap<String, MutableList<Cell>>()
    /** "Tap apps to select them, then tap Add." (shown only when adding apps to NEXUS) */
    private var hintView: View? = null
    private var builtKey = ""
    private var quiet = false
    // (Room at the end of the list for the "Add N apps" bar, so the last row can always be scrolled clear of it)
    private val grid = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding((14 * d).toInt(), 0, (14 * d).toInt(), (96 * d).toInt()) }
    private val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(0, (40 * d).toInt(), 0, 0) }

    /**
     * Room at the bottom for NEXUS's Back / Home / Recent buttons: the list stops just above them (with a soft fade
     * at its bottom edge), so no app is ever half under the buttons' see-through strip, looking darkened.
     */
    fun setBottomInset(px: Int) {
        col.setPadding(0, (40 * d).toInt(), 0, px)
        // (The "Add N apps" bar floats just above the buttons)
        (addBar.layoutParams as? LayoutParams)?.let { it.bottomMargin = (28 * d).toInt() + px; addBar.layoutParams = it }
    }
    private val title = TextView(a)
    private val modeButton = TextView(a)
    private val statusLine = TextView(a)
    private val search = EditText(a)
    var isOpen = false
        private set
    /** Lets NEXUS pause its animated background while the drawer covers it. */
    var onVisible: (Boolean) -> Unit = {}

    init {
        // (Hidden, but kept laid out, so opening it is only a matter of showing it: no pause to work it all out)
        visibility = INVISIBLE
        isClickable = true
        isFocusable = true
        // Solid deep blue backdrop (nothing behind shows through), with a faint grid on top
        background = if (terminal) Color.BLACK.let { android.graphics.drawable.ColorDrawable(it) } else android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(4, 8, 24), Color.rgb(8, 16, 42), Color.rgb(2, 4, 12)))
        elevation = 30 * d
        // (No shadow: it covers the whole screen, so there's nothing for one to fall on, and it costs every frame)
        outlineProvider = null
        addView(object : View(a) {
            val p = Paint()
            override fun onDraw(c: Canvas) {
                p.color = if (terminal) Color.argb(22, 50, 205, 90) else Color.argb(14, 140, 190, 255); p.strokeWidth = 1f
                var x = 0f; while (x < width) { c.drawLine(x, 0f, x, height.toFloat(), p); x += 40 * d }
                var y = 0f; while (y < height) { c.drawLine(0f, y, width.toFloat(), y, p); y += 40 * d }
            }
        })
        // Header: title and close
        val head = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding((22 * d).toInt(), 0, (12 * d).toInt(), 0) }
        title.apply { setTextColor(primaryText); textSize = 20f; letterSpacing = if (terminal) 0.12f else 0.3f; typeface = if (terminal) terminalMono else NexusUi.light }
        head.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        modeButton.apply {
            text = "ADD APP"; setTextColor(accent); textSize = 11f; letterSpacing = 0.08f; typeface = if (terminal) terminalMono else NexusUi.light
            gravity = Gravity.CENTER; setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
            background = NexusUi.glass(d, 6f, terminal = terminal)
            setOnClickListener {
                sfx.tick()
                addMode = !addMode
                picked.clear()
                updateBar()
                refreshAll()
                fill()
            }
        }
        head.addView(modeButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (40 * d).toInt()).apply { rightMargin = (4 * d).toInt() })
        head.addView(TextView(a).apply {
            text = "✕"; setTextColor(mutedText); textSize = 20f; gravity = Gravity.CENTER
            setOnClickListener { sfx.tick(); close() }
        }, LinearLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt()))
        col.addView(head)
        statusLine.apply {
            text = "SYS://APP_INDEX  •  READY"
            setTextColor(mutedText); textSize = 9f; letterSpacing = 0.08f
            typeface = if (terminal) terminalMono else NexusUi.light
            setPadding((22 * d).toInt(), (2 * d).toInt(), (18 * d).toInt(), (5 * d).toInt())
        }
        col.addView(statusLine)
        // Search
        search.apply {
            hint = if (terminal) "grep  app-name..." else "Search apps"; setSingleLine(); setTextColor(primaryText); setHintTextColor(mutedText)
            textSize = 15f; typeface = if (terminal) terminalMono else NexusUi.light; background = NexusUi.glass(d, 6f, terminal = terminal)
            setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ ->
                // Enter / Go on the keyboard opens the first match
                val q = text.toString().trim().lowercase()
                val first = if (q.isEmpty() || addMode) null else apps.firstOrNull { it.label.lowercase().startsWith(q) } ?: apps.firstOrNull { it.label.lowercase().contains(q) }
                if (first != null) { sfx.open(); onOpen(first) }
                true
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { if (!quiet) fill() }
            })
        }
        col.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = (18 * d).toInt(); rightMargin = (18 * d).toInt(); topMargin = (8 * d).toInt(); bottomMargin = (8 * d).toInt()
        })
        col.addView(ScrollView(a).apply {
            isVerticalScrollBarEnabled = false; addView(grid)
            isVerticalFadingEdgeEnabled = true; setFadingEdgeLength((28 * d).toInt())
        },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(col)
        // Floating "Add N apps" bar for multi-select
        addBar.apply {
            setTextColor(if (terminal) primaryText else Color.WHITE); textSize = 15f; letterSpacing = 0.2f; typeface = NexusUi.light
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 26 * d
                colors = if (terminal) intArrayOf(Color.rgb(0, 50, 18), Color.rgb(0, 20, 6)) else intArrayOf(Color.rgb(70, 130, 245), Color.rgb(40, 85, 200))
                setStroke((1 * d).toInt().coerceAtLeast(1), if (terminal) accent else Color.argb(200, 190, 220, 255))
            }
            elevation = 8 * d
            visibility = GONE
            setOnClickListener {
                val items = apps.filter { it.pkg in picked }
                if (items.isEmpty()) return@setOnClickListener
                sfx.confirm(); onAdd(items); close()
            }
        }
        addView(addBar, LayoutParams((240 * d).toInt(), (52 * d).toInt(), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = (28 * d).toInt() })
        if (terminal) addView(TerminalFx.Overlay(a), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private var loadedAt = 0L
    /** The icon that was just tapped (so the app can open out of it). */
    var lastTapped: View? = null
    /** Each load gets a number, so a slow older load can never overwrite a newer one. */
    private var loadGen = 0
    /** Goes up whenever a fresh list arrives (names or icons may have changed even if the count didn't). */
    private var appsVersion = 0
    private var appsSig: Int? = null

    /** Reads every app icon on the phone, the way launchers do (in the background; icons too). */
    fun load() {
        val gen = ++loadGen
        Bg.thread {
            val list = try { readLauncherApps() } catch (_: Exception) { null } ?: try { readByIntent() } catch (_: Exception) { null }
            val sig = list?.joinToString("\n") { "${it.component}|${it.label}|${it.stamp}" }?.hashCode()
            post {
                if (gen != loadGen || list == null) return@post
                loadedAt = android.os.SystemClock.uptimeMillis()
                // Nothing changed: keep the list as it is (no rebuilding while you're looking at it)
                if (sig == appsSig && apps.isNotEmpty()) return@post
                appsSig = sig
                apps = list; appsVersion++
                if (isOpen) fill()
                // Build the list ahead of time (a little each frame) so All Apps opens instantly
                else { removeCallbacks(prebuild); postDelayed(prebuild, 1500) }
            }
        }.start()
    }

    /** A–Z the way the phone's language sorts names (a new one per load: it isn't safe to share between threads). */
    private fun byName(): Comparator<AppItem> { val col = java.text.Collator.getInstance(); return Comparator { x, y -> col.compare(x.label, y.label) } }

    /** Android's launcher list: every icon (some apps have two), each with its own name and icon. */
    private fun readLauncherApps(): List<AppItem>? {
        val la = a.getSystemService(android.content.pm.LauncherApps::class.java) ?: return null
        return la.getActivityList(null, android.os.Process.myUserHandle())
            .filter { it.componentName.packageName != a.packageName }
            .distinctBy { it.componentName }
            .map { info ->
                AppItem(info.label.toString().trim().ifEmpty { info.componentName.packageName }, info.componentName.packageName,
                    info.applicationInfo.category == ApplicationInfo.CATEGORY_GAME, info.componentName, info.applicationInfo.sourceDir ?: "").also {
                    it.icon = try { info.getIcon(0) } catch (_: Exception) { null }
                }
            }
            .sortedWith(byName())
    }

    /** Fallback: ask the package manager. */
    private fun readByIntent(): List<AppItem> {
        val pm = a.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .filter { it.activityInfo.packageName != a.packageName }
            .distinctBy { it.activityInfo.packageName to it.activityInfo.name }
            .map { r ->
                val ai = r.activityInfo
                AppItem(r.loadLabel(pm).toString().trim(), ai.packageName, ai.applicationInfo.category == ApplicationInfo.CATEGORY_GAME,
                    android.content.ComponentName(ai.packageName, ai.name), ai.applicationInfo.sourceDir ?: "").also { it.icon = try { r.loadIcon(pm) } catch (_: Exception) { null } }
            }
            .sortedWith(byName())
    }

    private fun applyTheme() {
        background = if (terminal) android.graphics.drawable.ColorDrawable(Color.BLACK) else
            android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(4, 8, 24), Color.rgb(8, 16, 42), Color.rgb(2, 4, 12)))
        addBar.setTextColor(if (terminal) primaryText else Color.WHITE)
        addBar.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 26 * d
            colors = if (terminal) intArrayOf(Color.rgb(0, 50, 18), Color.rgb(0, 20, 6)) else intArrayOf(Color.rgb(70, 130, 245), Color.rgb(40, 85, 200))
            setStroke((1 * d).toInt().coerceAtLeast(1), if (terminal) accent else Color.argb(200, 190, 220, 255))
        }
        statusLine.setTextColor(mutedText)
        statusLine.typeface = if (terminal) terminalMono else NexusUi.light
        title.setTextColor(primaryText)
        title.typeface = if (terminal) terminalMono else NexusUi.light
        title.letterSpacing = if (terminal) 0.12f else 0.3f
        modeButton.setTextColor(accent)
        modeButton.typeface = if (terminal) terminalMono else NexusUi.light
        modeButton.background = NexusUi.glass(d, 6f, terminal = terminal)
        search.setTextColor(primaryText)
        search.setHintTextColor(mutedText)
        search.typeface = if (terminal) terminalMono else NexusUi.light
        search.hint = if (terminal) "grep  app-name..." else "Search apps"
        search.background = NexusUi.glass(d, 6f, terminal = terminal)
        refreshAll()
        invalidate()
    }

    fun open(add: Boolean, preselect: String? = null) {
        applyTheme()
        addMode = add
        picked.clear(); preselect?.let { picked.add(it) }
        title.text = if (terminal) (if (add) "ADD TO NEXUS // SELECT" else "APP INDEX // ALL APPS") else if (add) "ADD TO NEXUS" else "ALL APPS"
        updateBar()
        quiet = true; if (search.text.isNotEmpty()) search.setText(""); quiet = false
        // Only rebuild the list if the apps themselves changed (rare: it's kept up to date in the background);
        // switching between All apps and Add to NEXUS just changes the ticks in place
        if (key() != builtKey) fill() else refreshAll()
        (grid.parent as? ScrollView)?.scrollTo(0, 0)
        isOpen = true
        onVisible(true)
        // It slides up and settles in, smoothly: laid out first (one frame, while still clear), then animated on
        // the next frame, with the rows below the screen waiting until it's in place
        holdRowsUntil = android.os.SystemClock.uptimeMillis() + OPEN_MS + 60
        animate().cancel()
        visibility = VISIBLE
        alpha = 0f; translationY = 28 * d; scaleX = 0.975f; scaleY = 0.975f
        postOnAnimation {
            if (!isOpen) return@postOnAnimation
            animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(OPEN_MS)
                .setInterpolator(android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).withLayer().start()
        }
        // Refresh the list if it's empty or a while old (in case an app was installed or updated meanwhile): after
        // the slide, so it never interrupts it
        if (apps.isEmpty()) load()
        else if (android.os.SystemClock.uptimeMillis() - loadedAt > 60_000) postDelayed({ if (isOpen) load() }, OPEN_MS + 120)
    }

    /** Builds All Apps in the background (a couple of rows per frame) while it is closed. */
    private val prebuild = Runnable {
        if (isOpen || apps.isEmpty()) return@Runnable
        addMode = false; picked.clear()
        quiet = true; if (search.text.isNotEmpty()) search.setText(""); quiet = false
        if (key() != builtKey) fill(firstRows = 0, perFrame = 2)
    }

    private fun key() = "${search.text}|$appsVersion|${apps.count { inNexus(it.pkg) }}"

    /** Updates one app's tick, highlight and picture without rebuilding the list (only what's changed). */
    private fun refreshCell(pkg: String) {
        val sel = pkg in picked
        val added = inNexus(pkg)
        val state = "$addMode|$sel|$added"
        for (cv in cells[pkg] ?: return) {
            if (cv.shown == state) continue
            cv.shown = state
            cv.box.background = if (sel) NexusUi.glass(d, 8f, strong = true, terminal = terminal) else android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), NexusUi.glass(d, 8f, strong = true, terminal = terminal))
            }
            cv.tick.visibility = if (addMode) View.VISIBLE else View.GONE
            cv.tick.text = if (sel || added) "✓" else ""
            (cv.tick.background as? android.graphics.drawable.GradientDrawable)?.setColor(when { added -> Color.rgb(0, 50, 18); sel -> if (terminal) Color.rgb(0, 125, 38) else Color.rgb(60, 120, 230); else -> Color.argb(120, 0, 0, 0) })
            cv.icon.alpha = if (addMode && added) 0.45f else 1f
        }
    }

    /** Every app's tick and highlight brought up to date (switching between All apps and Add to NEXUS). */
    private fun refreshAll() {
        hintView?.visibility = if (addMode) View.VISIBLE else View.GONE
        for (pkg in cells.keys) refreshCell(pkg)
    }

    /** [animate] = false when it isn't on screen anyway (e.g. Home pressed while in an app). */
    fun close(animate: Boolean = true) {
        if (!isOpen) return
        isOpen = false
        (a.getSystemService(Activity.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(search.windowToken, 0)
        onVisible(false)
        animate().cancel()
        // (Anything that changed while it was open, like apps added, is put right in the background, ready for next time)
        removeCallbacks(prebuild); postDelayed(prebuild, 900)
        if (!animate) { visibility = INVISIBLE; return }
        animate().alpha(0f).translationY(20 * d).scaleX(0.985f).scaleY(0.985f).setDuration(190)
            .setInterpolator(android.view.animation.PathInterpolator(0.3f, 0f, 0.8f, 0.15f)).withLayer().withEndAction { if (!isOpen) visibility = INVISIBLE }.start()
    }

    private fun updateBar() {
        val n = picked.size
        addBar.text = if (n == 1) "ADD 1 APP" else "ADD $n APPS"
        addBar.visibility = if (addMode && n > 0) VISIBLE else GONE
        title.text = if (terminal) {
            if (addMode) "ADD TO NEXUS // ${n.toString().padStart(2, '0')} SELECTED" else "APP INDEX // ALL APPS"
        } else if (addMode) (if (n > 0) "ADD TO NEXUS · $n SELECTED" else "ADD TO NEXUS") else "ALL APPS"
        modeButton.text = if (addMode) "CANCEL" else "ADD APP"
        statusLine.text = if (terminal) "SYS://APP_INDEX  •  ${apps.size.toString().padStart(3, '0')} DETECTED  •  ${picked.size.toString().padStart(2, '0')} SELECTED" else ""
        modeButton.setTextColor(accent)
        modeButton.background = NexusUi.glass(d, 6f, terminal = terminal)
    }

    // The list is built a few rows at a time: what's on screen first, the rest over the next frames,
    // so opening All Apps (and typing a search) never stalls the animation
    private val queue = ArrayDeque<() -> View>()
    private var rowsPerFrame = 3
    /** While All apps is sliding in, the rest of the list waits (so the slide never stutters); it's off screen anyway. */
    private var holdRowsUntil = 0L
    /** How long All apps takes to slide in. */
    private val OPEN_MS = 300L

    private val drain = object : Runnable {
        override fun run() {
            val wait = holdRowsUntil - android.os.SystemClock.uptimeMillis()
            if (wait > 0) { grid.postDelayed({ grid.postOnAnimation(this) }, wait); return }
            var n = 0
            while (queue.isNotEmpty() && n < rowsPerFrame) { grid.addView(queue.removeFirst()()); n++ }
            if (queue.isNotEmpty()) grid.postOnAnimation(this)
        }
    }

    private fun fill(firstRows: Int = 7, perFrame: Int = 3) {
        // Rebuilding while it's open (e.g. after adding an app): build down to where you are at once,
        // so the list doesn't jump back to the top
        val sv = grid.parent as? ScrollView
        val upTo = if (isOpen && sv != null) ((sv.scrollY + sv.height) / (80 * d)).toInt() + 3 else 0
        val first = maxOf(firstRows, upTo)
        grid.removeCallbacks(drain)
        queue.clear()
        grid.removeAllViews()
        cells.clear()
        builtKey = key()
        val q = search.text.toString().trim().lowercase()
        val shown = apps.filter { q.isEmpty() || it.label.lowercase().contains(q) }
        if (apps.isEmpty()) { grid.addView(section("LOADING…")); return }
        if (shown.isEmpty()) { grid.addView(section("NO MATCHES")); return }
        grid.addView(TextView(a).apply {
            text = if (terminal) "SELECT TARGETS  /  CONFIRM BELOW" else "Tap apps to select them, then tap Add."; setTextColor(mutedText); textSize = 12f; typeface = if (terminal) terminalMono else NexusUi.light
            setPadding((6 * d).toInt(), (6 * d).toInt(), 0, 0)
            visibility = if (addMode) View.VISIBLE else View.GONE
        }.also { hintView = it })
        val games = shown.filter { it.isGame }
        if (games.isNotEmpty() && q.isEmpty()) { queue.addLast { section("GAMES") }; addRows(games) }
        val head = if (q.isEmpty()) "ALL APPS" else "RESULTS"
        queue.addLast { section(head) }
        addRows(shown)
        var n = 0
        while (queue.isNotEmpty() && n < first) { grid.addView(queue.removeFirst()()); n++ }
        rowsPerFrame = perFrame
        if (queue.isNotEmpty()) grid.postOnAnimation(drain)
    }

    private fun section(t: String) = TextView(a).apply {
        text = if (terminal) ">> $t <<" else t; setTextColor(accent); textSize = 11f; letterSpacing = 0.3f; typeface = if (terminal) terminalMono else NexusUi.light
        setPadding((6 * d).toInt(), (16 * d).toInt(), 0, (6 * d).toInt())
    }

    private fun addRows(list: List<AppItem>) {
        val perRow = 4
        var i = 0
        while (i < list.size) {
            val start = i
            queue.addLast {
                LinearLayout(a).apply {
                    orientation = LinearLayout.HORIZONTAL
                    for (k in 0 until perRow) {
                        val item = list.getOrNull(start + k)
                        addView(if (item != null) cell(item) else View(a), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    }
                }
            }
            i += perRow
        }
    }

    private fun cell(item: AppItem): View {
        val added = inNexus(item.pkg)
        val sel = item.pkg in picked
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding((4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt())
            isClickable = true
            background = if (sel) NexusUi.glass(d, 8f, strong = true, terminal = terminal) else android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), NexusUi.glass(d, 8f, strong = true))
            }
        }
        val iconFrame = FrameLayout(a)
        val iconView = ImageView(a).apply { setImageDrawable(item.icon); alpha = if (addMode && added) 0.45f else 1f }
        iconFrame.addView(iconView, FrameLayout.LayoutParams((52 * d).toInt(), (52 * d).toInt()))
        // (Every app has its tick, shown only when adding apps to NEXUS)
        val tickView = TextView(a).apply { visibility = if (addMode) View.VISIBLE else View.GONE }
        iconFrame.addView(tickView.apply {
            // Tick circle: filled when picked, grey when already in NEXUS, empty outline otherwise
            text = if (sel || added) "✓" else ""; setTextColor(Color.WHITE); textSize = 12f; gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(when { added -> Color.rgb(0, 50, 18); sel -> if (terminal) Color.rgb(0, 125, 38) else Color.rgb(60, 120, 230); else -> Color.argb(120, 0, 0, 0) })
                setStroke((1.5f * d).toInt(), if (terminal) Color.argb(230, 75, 235, 115) else Color.argb(220, 200, 225, 255))
            }
        }, FrameLayout.LayoutParams((22 * d).toInt(), (22 * d).toInt(), Gravity.END or Gravity.TOP))
        box.addView(iconFrame, LinearLayout.LayoutParams((52 * d).toInt(), (52 * d).toInt()))
        cells.getOrPut(item.pkg) { ArrayList() }.add(Cell(box, tickView, iconView).also { it.shown = "$addMode|$sel|$added" })
        box.addView(TextView(a).apply {
            text = if (terminal) item.label.uppercase() else item.label; setTextColor(primaryText); textSize = 11.5f; typeface = if (terminal) terminalMono else NexusUi.light
            gravity = Gravity.CENTER; maxLines = 2; setPadding(0, (6 * d).toInt(), 0, 0)
        })
        box.setOnClickListener {
            if (addMode) {
                if (added) { NexusUi.note(a, "${item.label} is already in NEXUS"); return@setOnClickListener }
                sfx.tick()
                if (!picked.add(item.pkg)) picked.remove(item.pkg)
                updateBar(); refreshCell(item.pkg)
                box.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            } else { sfx.open(); lastTapped = box; onOpen(item) }
        }
        box.setOnLongClickListener {
            sfx.tick()
            val opts = ArrayList<NexusUi.Option>()
            if (!addMode) opts.addAll(AppActions.shortcutOptions(a, item.pkg))
            if (!added) opts.add(NexusUi.Option("Add to NEXUS", primary = true) { onAdd(listOf(item)); fill() })
            if (!added && !addMode) opts.add(NexusUi.Option("Select multiple to add") { open(add = true, preselect = item.pkg) })
            opts.add(NexusUi.Option("Open") { onOpen(item) })
            opts.add(AppActions.infoOption(a, item.pkg))
            AppActions.uninstallOption(a, item.pkg)?.let { opts.add(it) }
            NexusUi.panel(a, item.label, null, opts)
            true
        }
        return box
    }
}
