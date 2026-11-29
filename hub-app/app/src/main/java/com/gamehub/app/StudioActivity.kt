package com.gamehub.app

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Object Studio: design NEXUS's spinning objects (the ones behind Settings and above the List home screen). A big
 * live preview at the top (drag it to give it a spin), and under it the shape (or one of your own: draw half its
 * outline and it's turned round, like clay on a potter's wheel), what it's made of, a colour, how many, how big and
 * how fast. Every change is kept and shows straight away.
 */
class StudioActivity : Activity() {

    companion object {
        private var live: java.lang.ref.WeakReference<StudioActivity>? = null
        /** Home pressed while the Studio is open: it closes, as NEXUS's other screens do. */
        fun closeIfOpen() {
            val s = live?.get() ?: return
            if (!s.isFinishing && !s.isDestroyed) { s.finish(); @Suppress("DEPRECATION") s.overridePendingTransition(0, R.anim.nexus_exit) }
        }
    }

    private val d by lazy { resources.displayMetrics.density }
    private val sfx by lazy { Sfx() }
    private val renderer by lazy { Crystals(applicationContext) }
    private var dsn = ObjectDesign.current
    private var mesh: MeshBank.Mesh = MeshBank.build(dsn.shape, dsn.profile, dsn.sides)
    private var mat: Material = Material.byId(dsn.material).tinted(dsn.hue)
    private lateinit var preview: PreviewView
    private lateinit var custom: LinearLayout
    private lateinit var profileView: ProfileView
    /** Each row's way of showing which choice is lit. */
    private val groups = ArrayList<() -> Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        live = java.lang.ref.WeakReference(this)
        ObjectDesign.load(this); dsn = ObjectDesign.current; rebuild()
        val root = FrameLayout(this)
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.rgb(3, 6, 18), Color.rgb(8, 16, 42), Color.rgb(2, 4, 12)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // Header: back, and the name
        val head = FrameLayout(this).apply { setPadding((8 * d).toInt(), (34 * d).toInt(), (8 * d).toInt(), 0) }
        head.addView(TextView(this).apply {
            text = "OBJECT STUDIO"; setTextColor(NexusUi.TEXT); textSize = 20f; letterSpacing = 0.38f; typeface = NexusUi.light; gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * d).toInt()))
        head.addView(TextView(this).apply {
            text = "‹  Back"; setTextColor(NexusUi.MUTED); textSize = 15f; typeface = NexusUi.light; gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * d).toInt(), 0, (14 * d).toInt(), 0); contentDescription = "Back"
            setOnClickListener { sfx.tick(); leave() }
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (48 * d).toInt()))
        col.addView(head)
        // The live preview
        preview = PreviewView()
        col.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.34f).toInt()))
        col.addView(TextView(this).apply {
            text = "Drag it to give it a spin. Changes show straight away behind Settings and above the List home screen."
            setTextColor(NexusUi.MUTED); textSize = 12f; typeface = NexusUi.light; gravity = Gravity.CENTER
            setPadding((24 * d).toInt(), 0, (24 * d).toInt(), (6 * d).toInt())
        })
        // The choices
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((16 * d).toInt(), (4 * d).toInt(), (16 * d).toInt(), (40 * d).toInt()) }
        body.addView(label("SHAPE"))
        body.addView(chips(MeshBank.SHAPE_IDS.indices.map { MeshBank.SHAPE_IDS[it] to MeshBank.SHAPE_NAMES[it] } + ("mix" to "A mix of shapes"), { if (dsn.mix) "mix" else dsn.shape }) { id ->
            if (id == "mix") change(ObjectDesign.copy(dsn, mix = true)) else change(ObjectDesign.copy(dsn, shape = id, mix = false))
        })
        // Your own: draw the outline
        custom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        custom.addView(label("YOUR OWN OUTLINE"))
        custom.addView(TextView(this).apply {
            text = "Draw down the right-hand side: how wide it is at each height. It's turned round to make the shape."
            setTextColor(NexusUi.MUTED); textSize = 12f; typeface = NexusUi.light; setPadding(0, 0, 0, (6 * d).toInt())
        })
        profileView = ProfileView()
        custom.addView(profileView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (190 * d).toInt()))
        custom.addView(label("START FROM"))
        val presets = listOf("vase" to "Vase", "goblet" to "Goblet", "potion" to "Potion", "spindle" to "Spindle", "bell" to "Bell")
        custom.addView(chips(presets, { "" }) { id ->
            val p = when (id) { "goblet" -> MeshBank.GOBLET; "potion" -> MeshBank.POTION; "spindle" -> MeshBank.SPINDLE; "bell" -> MeshBank.BELL; else -> MeshBank.VASE }
            change(ObjectDesign.copy(dsn, profile = p.copyOf()))
            profileView.invalidate()
        })
        custom.addView(label("SIDES"))
        custom.addView(chips(listOf(3, 4, 5, 6, 8, 12, 16, 24).map { it.toString() to (if (it >= 16) "$it (round)" else "$it") }, { dsn.sides.toString() }) { id ->
            change(ObjectDesign.copy(dsn, sides = id.toInt()))
        })
        body.addView(custom)
        body.addView(label("MATERIAL"))
        body.addView(chips(Material.ALL.map { it.id to it.name }, { dsn.material }) { id -> change(ObjectDesign.copy(dsn, material = id)) })
        body.addView(label("COLOUR"))
        body.addView(swatches())
        body.addView(label("HOW MANY"))
        body.addView(chips(listOf("1", "3", "5", "7", "9").map { it to it }, { dsn.count.toString() }) { id ->
            change(ObjectDesign.copy(dsn, count = id.toInt()))
        })
        body.addView(label("SIZE"))
        val sizes = listOf(0.75f to "Small", 1f to "Medium", 1.25f to "Large", 1.5f to "Huge")
        body.addView(chips(sizes.map { it.first.toString() to it.second }, { sizes.minByOrNull { abs(it.first - dsn.size) }!!.first.toString() }) { id ->
            change(ObjectDesign.copy(dsn, size = id.toFloat()))
        })
        body.addView(label("SPIN"))
        val spins = listOf(0f to "Still", 0.5f to "Slow", 1f to "Normal", 2f to "Fast")
        body.addView(chips(spins.map { it.first.toString() to it.second }, { spins.minByOrNull { abs(it.first - dsn.speed) }!!.first.toString() }) { id ->
            change(ObjectDesign.copy(dsn, speed = id.toFloat()))
        })
        body.addView(TextView(this).apply {
            text = "Back to the original crystals"; setTextColor(Color.rgb(255, 170, 150)); textSize = 14f; typeface = NexusUi.light
            gravity = Gravity.CENTER; setPadding(0, (14 * d).toInt(), 0, (14 * d).toInt())
            background = chipBg(false)
            setOnClickListener {
                sfx.tick(); ObjectDesign.reset(this@StudioActivity); dsn = ObjectDesign.current; rebuild(); refreshAll()
                NexusUi.note(this@StudioActivity, "Back to the original crystals")
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (22 * d).toInt() })
        col.addView(ScrollView(this).apply { addView(body); isVerticalScrollBarEnabled = false }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(col)
        setContentView(root)
        refreshAll()
    }

    /** A change: kept at once (so it shows everywhere), and the preview made again. */
    private fun change(n: ObjectDesign.Design) {
        sfx.tick()
        dsn = n
        ObjectDesign.save(this, n)
        rebuild()
        refreshAll()
    }

    private fun rebuild() {
        val shape = if (dsn.mix) MeshBank.MIX[((SystemClock.uptimeMillis() / 2500) % MeshBank.MIX.size).toInt()] else dsn.shape
        mesh = MeshBank.build(shape, dsn.profile, dsn.sides)
        mat = Material.byId(dsn.material).tinted(dsn.hue)
    }

    private fun refreshAll() {
        groups.forEach { it() }
        if (::custom.isInitialized) custom.visibility = if (dsn.shape == "custom" && !dsn.mix) View.VISIBLE else View.GONE
        if (::profileView.isInitialized) profileView.invalidate()
    }

    private fun leave() {
        finish(); @Suppress("DEPRECATION") overridePendingTransition(0, R.anim.nexus_exit)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { leave() }

    override fun onDestroy() {
        super.onDestroy()
        sfx.release()
        if (live?.get() === this) live = null
    }

    // ------------------------------------------------------------------ the parts of the screen

    private fun label(s: String) = TextView(this).apply {
        text = s; setTextColor(Color.argb(200, 140, 190, 255)); textSize = 11f; letterSpacing = 0.22f; typeface = NexusUi.light
        setPadding((2 * d).toInt(), (16 * d).toInt(), 0, (6 * d).toInt())
    }

    private fun chipBg(on: Boolean) = GradientDrawable().apply {
        cornerRadius = 18 * d
        setColor(if (on) Color.argb(110, 70, 140, 255) else Color.argb(28, 255, 255, 255))
        setStroke((1 * d).toInt().coerceAtLeast(1), if (on) Color.argb(230, 150, 200, 255) else Color.argb(60, 140, 190, 255))
    }

    /** A row of choices (it scrolls sideways if it's wider than the screen); the chosen one lit. */
    private fun chips(items: List<Pair<String, String>>, chosen: () -> String, pick: (String) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val views = ArrayList<TextView>()
        for ((k, name) in items) {
            val v = TextView(this).apply {
                text = name; textSize = 13.5f; typeface = NexusUi.light; letterSpacing = 0.03f
                setPadding((15 * d).toInt(), (9 * d).toInt(), (15 * d).toInt(), (9 * d).toInt())
                setOnClickListener { pick(k) }
            }
            views.add(v)
            row.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = (8 * d).toInt() })
        }
        groups.add {
            val c = chosen()
            for ((i, v) in views.withIndex()) {
                val key = items[i].first
                val on = key == c
                v.background = chipBg(on); v.setTextColor(if (on) Color.WHITE else NexusUi.TEXT)
                v.contentDescription = items[i].second + if (on) ", chosen" else ""
            }
        }
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    /** Colours: as the material comes, or one of twelve, shown as coloured dots (the chosen one ringed). */
    private fun swatches(): View {
        val hues = listOf(-1f, 0f, 22f, 45f, 62f, 95f, 140f, 172f, 196f, 220f, 250f, 280f, 318f)
        val names = listOf("As it comes", "Red", "Orange", "Amber", "Yellow", "Lime", "Green", "Teal", "Cyan", "Blue", "Indigo", "Purple", "Pink")
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val views = ArrayList<TextView>()
        for ((i, hu) in hues.withIndex()) {
            val v = TextView(this).apply {
                textSize = 12.5f; typeface = NexusUi.light; gravity = Gravity.CENTER
                if (hu < 0f) { text = names[0]; setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt()) }
                setOnClickListener { change(ObjectDesign.copy(dsn, hue = hu)) }
            }
            views.add(v)
            val size = (34 * d).toInt()
            row.addView(v, if (hu < 0f) LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = (10 * d).toInt() }
                else LinearLayout.LayoutParams(size, size).apply { rightMargin = (8 * d).toInt() })
        }
        groups.add {
            for ((i, v) in views.withIndex()) {
                val hu = hues[i]
                val on = if (hu < 0f) dsn.hue < 0f else abs(dsn.hue - hu) < 0.5f
                if (hu < 0f) { v.background = chipBg(on); v.setTextColor(if (on) Color.WHITE else NexusUi.TEXT) }
                else v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.HSVToColor(floatArrayOf(hu, 0.75f, 0.95f)))
                    setStroke(((if (on) 3 else 1) * d).toInt().coerceAtLeast(1), if (on) Color.WHITE else Color.argb(90, 255, 255, 255))
                }
                v.contentDescription = names[i] + if (on) ", chosen" else ""
            }
        }
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    // ------------------------------------------------------------------ the live preview

    /** The design, big, turning: drag sideways to give it a spin (it settles back to its own pace). */
    @SuppressLint("ViewConstructor")
    private inner class PreviewView : View(this@StudioActivity) {
        private var lastNs = 0L
        private var spin = 0f
        private var vel = 0f
        private var downX = 0f
        private var lastX = 0f
        private var lastT = 0L
        private var dragging = false
        private var mixAt = 0L
        private val floor = Paint(Paint.ANTI_ALIAS_FLAG)
        private val floorR = RectF()

        override fun onDraw(c: Canvas) {
            val now = System.nanoTime()
            val dt = if (lastNs == 0L) 0f else min(0.05f, (now - lastNs) / 1e9f)
            lastNs = now
            val base = 0.6f * dsn.speed
            if (!dragging) { vel += (base - vel) * min(1f, dt * 1.5f); spin += vel * dt }
            // Mixed: the preview shows each of the shapes in turn
            if (dsn.mix && SystemClock.uptimeMillis() - mixAt > 2500) { mixAt = SystemClock.uptimeMillis(); rebuild() }
            val w = width.toFloat(); val h = height.toFloat()
            // A soft pool of light under it
            floor.shader = RadialGradient(w / 2, h * 0.86f, w * 0.36f, intArrayOf(Color.argb(70, 120, 170, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            floorR.set(w * 0.14f, h * 0.78f, w * 0.86f, h * 0.94f)
            c.drawOval(floorR, floor)
            val unit = min(w, h) * 0.16f * (0.75f + 0.25f * dsn.size)
            renderer.drawOne(c, mesh, mat, w / 2, h * 0.47f, unit, spin, 0.16f, dt)
            postInvalidateOnAnimation()
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dragging = true; downX = e.x; lastX = e.x; lastT = e.eventTime; parent?.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.x - lastX
                    spin += dx / (width * 0.18f)
                    val dtm = max(1L, e.eventTime - lastT)
                    vel = (dx / (width * 0.18f)) / (dtm / 1000f)
                    lastX = e.x; lastT = e.eventTime
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragging = false; vel = vel.coerceIn(-14f, 14f) }
            }
            return true
        }
    }

    // ------------------------------------------------------------------ drawing your own outline

    /**
     * Half an outline, drawn with a finger: how far from the middle line it is at each height (shown mirrored, so
     * it's the whole shape). Lifting the finger keeps it.
     */
    @SuppressLint("ViewConstructor")
    private inner class ProfileView : View(this@StudioActivity) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val box = RectF()
        private var lastRow = -1
        private var work: FloatArray? = null

        private fun pad() = 14 * d

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            box.set(0f, 0f, w, h)
            p.style = Paint.Style.FILL; p.shader = null; p.color = Color.argb(26, 255, 255, 255)
            c.drawRoundRect(box, 14 * d, 14 * d, p)
            val prof = work ?: dsn.profile
            val rows = prof.size
            val top = pad(); val bottom = h - pad(); val cx = w / 2; val half = w / 2 - pad()
            // The middle line
            p.style = Paint.Style.STROKE; p.strokeWidth = 1 * d; p.color = Color.argb(70, 140, 190, 255)
            var y = top
            while (y < bottom) { c.drawLine(cx, y, cx, min(bottom, y + 6 * d), p); y += 12 * d }
            // The whole shape, mirrored
            path.reset()
            for (i in 0 until rows) { val yy = top + (bottom - top) * i / (rows - 1); val x = cx + prof[i] * half; if (i == 0) path.moveTo(cx, yy) ; path.lineTo(x, yy) }
            path.lineTo(cx, bottom)
            for (i in rows - 1 downTo 0) { val yy = top + (bottom - top) * i / (rows - 1); path.lineTo(cx - prof[i] * half, yy) }
            path.close()
            p.style = Paint.Style.FILL; p.color = Color.argb(60, 90, 150, 255); c.drawPath(path, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d; p.color = Color.argb(220, 160, 205, 255); c.drawPath(path, p)
            // The points you can move (on the right)
            p.style = Paint.Style.FILL; p.color = Color.WHITE
            for (i in 0 until rows) { val yy = top + (bottom - top) * i / (rows - 1); c.drawCircle(cx + prof[i] * half, yy, 3.2f * d, p) }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val prof = work ?: dsn.profile.copyOf().also { work = it }
            val rows = prof.size
            val top = pad(); val bottom = height - pad(); val cx = width / 2f; val half = width / 2f - pad()
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val row = ((e.y - top) / (bottom - top) * (rows - 1)).let { Math.round(it) }.coerceIn(0, rows - 1)
                    val r = (abs(e.x - cx) / half).coerceIn(0.05f, 1f)
                    // (Fill in any heights skipped between this point and the last)
                    if (lastRow >= 0 && lastRow != row && e.actionMasked == MotionEvent.ACTION_MOVE) {
                        val from = prof[lastRow]
                        val step = if (row > lastRow) 1 else -1
                        var i = lastRow + step
                        while (i != row) { prof[i] = from + (r - from) * (i - lastRow).toFloat() / (row - lastRow); i += step }
                    }
                    prof[row] = r; lastRow = row
                    // The preview follows as you draw
                    mesh = MeshBank.build("custom", prof, dsn.sides)
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    lastRow = -1
                    val done = prof.copyOf(); work = null
                    dsn = ObjectDesign.copy(dsn, profile = done)
                    ObjectDesign.save(this@StudioActivity, dsn)
                    rebuild(); invalidate()
                }
            }
            return true
        }
    }
}
