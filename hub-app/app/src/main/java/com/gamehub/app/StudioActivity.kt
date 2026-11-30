package com.gamehub.app

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Object Studio (Settings → Spinning objects): design NEXUS's spinning objects. A big live preview at the top (one
 * object to spin with a finger, or the whole scene as it will look), and under it a row of tabs:
 *  - Shapes: 29 shapes in groups (crystals, magic, treasure, battle, games, nature & space), one or a mix of them
 *  - Material: twelve materials, one or a mix
 *  - Colour: as the material comes, or one of twelve colours
 *  - Shape tools: twist and stretch, and drawing your own (turned round like pottery, or cut out flat)
 *  - Scene: how they're arranged, how many, how big and how fast
 *  - Effects: glow, sparkle and float
 *  - Themes: ready-made looks
 *  - Saved: designs you've kept, to go back to
 * Every change is kept at once and shows everywhere straight away.
 */
class StudioActivity : Activity() {

    companion object {
        private var live: java.lang.ref.WeakReference<StudioActivity>? = null
        /** Home pressed while the Studio is open: it closes, as NEXUS's other screens do. */
        fun closeIfOpen() {
            val s = live?.get() ?: return
            if (!s.isFinishing && !s.isDestroyed) { s.finish(); @Suppress("DEPRECATION") s.overridePendingTransition(0, R.anim.nexus_exit) }
        }
        private val HUES = listOf(-1f, 0f, 22f, 45f, 62f, 95f, 140f, 172f, 196f, 220f, 250f, 280f, 318f)
        private val HUE_NAMES = listOf("As it comes", "Red", "Orange", "Amber", "Yellow", "Lime", "Green", "Teal", "Cyan", "Blue", "Indigo", "Purple", "Pink")
    }

    private val d by lazy { resources.displayMetrics.density }
    private val sfx by lazy { Sfx() }
    private val solo by lazy { Crystals(applicationContext) }
    private val scene by lazy { Crystals(applicationContext) }
    private var dsn = ObjectDesign.current
    private lateinit var preview: PreviewView
    private lateinit var summary: TextView
    private lateinit var content: FrameLayout
    private lateinit var tabStrip: LinearLayout
    private var tab = "shapes"
    private var group = "all"
    /** "one": one object, big, to spin with a finger; "scene": the whole scene as it will look. */
    private var mode = "one"
    private val tabViews = HashMap<String, View>()
    /** Each part of the screen's way of showing what's chosen now. */
    private val refreshers = ArrayList<() -> Unit>()

    // ---- Small pictures of shapes and materials (made in the background, once each: see ObjectThumbs)

    private val thumbPx by lazy { (64 * d).toInt() }

    private fun thumbInto(iv: ImageView, shape: String, mat: String, dd: ObjectDesign.Design = dsn) = ObjectThumbs.into(iv, shape, mat, dd, thumbPx)

    // ------------------------------------------------------------------ the screen

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        live = java.lang.ref.WeakReference(this)
        ObjectDesign.load(this); dsn = ObjectDesign.current
        val root = FrameLayout(this)
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.rgb(3, 6, 18), Color.rgb(8, 16, 42), Color.rgb(2, 4, 12)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // Header: back, the name, and "Surprise me"
        val head = FrameLayout(this).apply { setPadding((6 * d).toInt(), (30 * d).toInt(), (6 * d).toInt(), 0) }
        head.addView(TextView(this).apply {
            text = "OBJECT STUDIO"; setTextColor(NexusUi.TEXT); textSize = 16f; letterSpacing = 0.24f; typeface = NexusUi.light; gravity = Gravity.CENTER
            maxLines = 1
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (46 * d).toInt()).apply { leftMargin = (84 * d).toInt(); rightMargin = (84 * d).toInt() })
        head.addView(TextView(this).apply {
            text = "‹  Back"; setTextColor(NexusUi.MUTED); textSize = 15f; typeface = NexusUi.light; gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * d).toInt(), 0, (14 * d).toInt(), 0); contentDescription = "Back"
            setOnClickListener { sfx.tick(); leave() }
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (46 * d).toInt()))
        head.addView(TextView(this).apply {
            text = "Surprise"; setTextColor(Color.rgb(150, 200, 255)); textSize = 14f; typeface = NexusUi.light; gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * d).toInt(), 0, (10 * d).toInt(), 0); contentDescription = "Surprise me: a random design"
            setOnClickListener { change(ObjectDesign.surprise()); NexusUi.note(this@StudioActivity, "Something new: tap again for another") }
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (46 * d).toInt(), Gravity.END))
        col.addView(head)
        // The preview, with One / Scene in its corner
        val pv = FrameLayout(this)
        preview = PreviewView()
        pv.addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // (Stacked down the right-hand side, clear of the small copy of the screen in the middle)
        val modes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        for ((k, name) in listOf("one" to "One", "scene" to "Scene")) {
            val v = TextView(this).apply {
                text = name; textSize = 12.5f; typeface = NexusUi.light; letterSpacing = 0.06f
                setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                setOnClickListener { sfx.tick(); mode = k; refreshAll() }
            }
            modes.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = (6 * d).toInt() })
            refreshers.add { val on = mode == k; v.background = chipBg(on); v.setTextColor(if (on) Color.WHITE else NexusUi.MUTED); v.contentDescription = "$name view" + if (on) ", chosen" else "" }
        }
        pv.addView(modes, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = (6 * d).toInt(); rightMargin = (12 * d).toInt()
        })
        col.addView(pv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.33f).toInt()))
        summary = TextView(this).apply {
            setTextColor(NexusUi.MUTED); textSize = 12f; typeface = NexusUi.light; gravity = Gravity.CENTER; letterSpacing = 0.04f
            setPadding((16 * d).toInt(), 0, (16 * d).toInt(), (4 * d).toInt())
        }
        col.addView(summary)
        refreshers.add { summary.text = describe(dsn) }
        // The tabs
        tabStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding((10 * d).toInt(), 0, (10 * d).toInt(), 0) }
        val tabs = listOf("shapes" to "SHAPES", "material" to "MATERIAL", "colour" to "COLOUR", "tools" to "SHAPE TOOLS",
            "scene" to "SCENE", "effects" to "EFFECTS", "themes" to "THEMES", "saved" to "SAVED")
        for ((k, name) in tabs) {
            val v = TextView(this).apply {
                text = name; textSize = 12f; typeface = NexusUi.light; letterSpacing = 0.16f; gravity = Gravity.CENTER
                setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
                setOnClickListener { sfx.tick(); showTab(k) }
            }
            tabStrip.addView(v)
            refreshers.add {
                val on = tab == k
                v.setTextColor(if (on) Color.WHITE else NexusUi.MUTED)
                v.background = if (on) underline() else null
                v.contentDescription = name.lowercase() + " tab" + if (on) ", chosen" else ""
            }
        }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tabStrip) })
        col.addView(View(this).apply { setBackgroundColor(Color.argb(60, 140, 190, 255)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * d).toInt().coerceAtLeast(1)))
        content = FrameLayout(this)
        col.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(col)
        setContentView(root)
        showTab("shapes")
    }

    /** A soft line under the chosen tab. */
    private fun underline() = object : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 180, 255) }
        override fun draw(c: Canvas) { val b = bounds; c.drawRoundRect(b.left + 10 * d, b.bottom - 3 * d, b.right - 10 * d, b.bottom.toFloat(), 2 * d, 2 * d, p) }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun showTab(k: String) {
        tab = k
        // (Arranging the scene and its effects: the preview shows the whole scene; the rest: one object)
        if (k == "scene" || k == "effects" || k == "themes") mode = "scene" else if (k != "saved") mode = "one"
        content.removeAllViews()
        val v = tabViews.getOrPut(k) { buildTab(k) }
        (v.parent as? ViewGroup)?.removeView(v)
        content.addView(v)
        refreshAll()
    }

    private fun buildTab(k: String): View {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (36 * d).toInt()) }
        when (k) {
            "shapes" -> shapesTab(body)
            "material" -> materialTab(body)
            "colour" -> colourTab(body)
            "tools" -> toolsTab(body)
            "scene" -> sceneTab(body)
            "effects" -> effectsTab(body)
            "themes" -> themesTab(body)
            "saved" -> savedTab(body)
        }
        return ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(body) }
    }

    /** What the design is, in a line (under the preview). */
    private fun describe(x: ObjectDesign.Design): String {
        val shapes = if (x.mix) "A mix of ${x.shapes().size} shapes" else MeshBank.name(x.shape)
        val mats = if (x.mixMats) "${x.materials().size} materials" else Material.byId(x.material).name
        val layout = ObjectDesign.LAYOUTS.first { it.first == x.layout }.second
        return "$shapes  ·  $mats  ·  ${x.count} in a ${layout.lowercase()}"
    }

    /** A change: kept at once (so it shows everywhere), and the screen brought up to date. */
    private fun change(n: ObjectDesign.Design) {
        sfx.tick()
        dsn = n
        ObjectDesign.save(this, n)
        preview.rebuild()
        refreshAll()
    }

    private fun refreshAll() { refreshers.forEach { it() } }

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

    // ------------------------------------------------------------------ the tabs

    private fun shapesTab(body: LinearLayout) {
        body.addView(segment(listOf("one" to "One shape", "mix" to "A mix of shapes"), { if (dsn.mix) "mix" else "one" }) { k ->
            change(dsn.copy(mix = k == "mix"))
        })
        body.addView(note({ if (dsn.mix) "Tap shapes to put them in the mix or take them out (${dsn.shapes().size} in it now)." else "Tap a shape to use it." }))
        val groups = listOf("all" to "All") + MeshBank.GROUP_IDS.indices.map { MeshBank.GROUP_IDS[it] to MeshBank.GROUP_NAMES[it] }
        body.addView(chips(groups, { group }) { g -> sfx.tick(); group = g; refreshAll() })
        // Every shape's tile (shown or hidden by the group chosen)
        val tiles = ArrayList<Pair<String, View>>()
        val grid = grid(MeshBank.SHAPE_IDS.indices.map { i ->
            val id = MeshBank.SHAPE_IDS[i]
            tile(MeshBank.SHAPE_NAMES[i], { iv -> thumbInto(iv, id, dsn.materials()[0]) },
                chosen = { if (dsn.mix) id in dsn.mixList else dsn.shape == id },
                badge = { dsn.mix && id in dsn.mixList }) { pickShape(id) }.also { tiles.add(id to it) }
        })
        body.addView(grid)
        var shown = ""
        refreshers.add {
            if (group != shown) {
                shown = group
                for ((i, pair) in tiles.withIndex()) pair.second.visibility = if (group == "all" || MeshBank.SHAPE_GROUPS[i] == group) View.VISIBLE else View.GONE
                regrid(grid)
            }
        }
    }

    private fun pickShape(id: String) {
        if (dsn.mix) {
            val l = dsn.mixList.toMutableList()
            if (id in l) { if (l.size > 1) l.remove(id) else { NexusUi.note(this, "A mix needs at least one shape"); return } }
            else { if (l.size >= ObjectDesign.MAX_COUNT) { NexusUi.note(this, "That's the most a mix can have"); return }; l.add(id) }
            change(dsn.copy(mixList = l))
        } else {
            change(dsn.copy(shape = id))
            if (MeshBank.own(id)) NexusUi.note(this, "Draw it in Shape tools")
        }
    }

    private fun materialTab(body: LinearLayout) {
        body.addView(segment(listOf("one" to "One material", "mix" to "A mix of materials"), { if (dsn.mixMats) "mix" else "one" }) { k ->
            change(dsn.copy(mixMats = k == "mix"))
        })
        body.addView(note({ if (dsn.mixMats) "Tap materials to put them in the mix or take them out. Each object takes the next one." else "What they're made of." }))
        body.addView(grid(Material.ALL.map { m ->
            tile(m.name, { iv -> thumbInto(iv, if (dsn.mix) dsn.mixList[0] else dsn.shape, m.id) },
                chosen = { if (dsn.mixMats) m.id in dsn.mats else dsn.material == m.id },
                badge = { dsn.mixMats && m.id in dsn.mats }) {
                if (dsn.mixMats) {
                    val l = dsn.mats.toMutableList()
                    if (m.id in l) { if (l.size > 1) l.remove(m.id) else { NexusUi.note(this, "A mix needs at least one material"); return@tile } } else l.add(m.id)
                    change(dsn.copy(mats = l))
                } else change(dsn.copy(material = m.id))
            }
        }))
    }

    private fun colourTab(body: LinearLayout) {
        body.addView(label("COLOUR"))
        body.addView(note({ "Gives any material a colour of your choice (keeping how light or dark it is)." }))
        // Swatches, six to a row
        var row: LinearLayout? = null
        for ((i, hu) in HUES.withIndex()) {
            if (i == 0) {
                body.addView(chips(listOf("as" to HUE_NAMES[0]), { if (dsn.hue < 0f) "as" else "" }) { change(dsn.copy(hue = -1f)) })
                continue
            }
            if ((i - 1) % 6 == 0) { row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, (10 * d).toInt(), 0, 0) }; body.addView(row) }
            val v = View(this).apply { setOnClickListener { change(dsn.copy(hue = hu)) } }
            row!!.addView(v, LinearLayout.LayoutParams(0, (40 * d).toInt(), 1f).apply { leftMargin = (5 * d).toInt(); rightMargin = (5 * d).toInt() })
            refreshers.add {
                val on = abs(dsn.hue - hu) < 0.5f
                v.background = GradientDrawable().apply {
                    cornerRadius = 20 * d
                    setColor(Color.HSVToColor(floatArrayOf(hu, 0.72f, 0.95f)))
                    setStroke(((if (on) 3 else 1) * d).toInt().coerceAtLeast(1), if (on) Color.WHITE else Color.argb(80, 255, 255, 255))
                }
                v.contentDescription = HUE_NAMES[i] + if (on) ", chosen" else ""
            }
        }
    }

    private fun toolsTab(body: LinearLayout) {
        body.addView(label("TWIST"))
        val twists = listOf(0f to "None", 30f to "A little", 90f to "More", 180f to "A lot")
        body.addView(chips(twists.map { it.first.toString() to it.second }, { twists.minByOrNull { abs(it.first - dsn.twist) }!!.first.toString() }) { k -> change(dsn.copy(twist = k.toFloat())) })
        body.addView(label("STRETCH"))
        val stretches = listOf(0.75f to "Short", 1f to "As it comes", 1.3f to "Tall")
        body.addView(chips(stretches.map { it.first.toString() to it.second }, { stretches.minByOrNull { abs(it.first - dsn.stretch) }!!.first.toString() }) { k -> change(dsn.copy(stretch = k.toFloat())) })
        body.addView(label("YOUR OWN SHAPE"))
        body.addView(chips(listOf("custom" to "Round, like pottery", "cutout" to "Flat, cut out"), { if (!dsn.mix && MeshBank.own(dsn.shape)) dsn.shape else "" }) { k ->
            change(dsn.copy(shape = k, mix = false))
        })
        body.addView(note({
            if (dsn.mix || !MeshBank.own(dsn.shape)) "Pick one above, then draw it below."
            else if (dsn.shape == "custom") "Draw down the right-hand side: how wide it is at each height. It's turned round to make the shape."
            else "Draw down the right-hand side: how wide it is at each height. It's mirrored and cut out flat."
        }))
        body.addView(ProfileView(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (200 * d).toInt()).apply { topMargin = (4 * d).toInt() })
        body.addView(label("START FROM"))
        val presets = listOf("vase" to "Vase", "goblet" to "Goblet", "potion" to "Potion", "spindle" to "Spindle", "bell" to "Bell", "egg" to "Egg", "top" to "Spinning top")
        body.addView(chips(presets, { "" }) { id ->
            val p = when (id) {
                "goblet" -> MeshBank.GOBLET; "potion" -> MeshBank.POTION; "spindle" -> MeshBank.SPINDLE; "bell" -> MeshBank.BELL
                "egg" -> MeshBank.EGG; "top" -> MeshBank.TOP; else -> MeshBank.VASE
            }
            change(dsn.copy(profile = p.copyOf(), shape = if (MeshBank.own(dsn.shape)) dsn.shape else "custom", mix = false))
        })
        val sidesLabel = label("SIDES (ROUND SHAPES)")
        body.addView(sidesLabel)
        val sidesRow = chips(listOf(3, 4, 5, 6, 8, 12, 16, 24).map { it.toString() to (if (it >= 16) "$it, smooth" else "$it") }, { dsn.sides.toString() }) { k ->
            change(dsn.copy(sides = k.toInt()))
        }
        body.addView(sidesRow)
        refreshers.add { val v = if (dsn.shape == "cutout" && !dsn.mix) View.GONE else View.VISIBLE; sidesLabel.visibility = v; sidesRow.visibility = v }
    }

    private fun sceneTab(body: LinearLayout) {
        body.addView(label("ARRANGEMENT"))
        val about = mapOf("ring" to "Round you, as always", "double" to "Two rings turning opposite ways", "spiral" to "Rising round in a spiral",
            "drift" to "Floating about on their own", "center" to "One big one in the middle, the rest round it")
        for ((k, name) in ObjectDesign.LAYOUTS) body.addView(option(name, about[k] ?: "", { dsn.layout == k }) { change(dsn.copy(layout = k)) })
        body.addView(label("HOW MANY"))
        body.addView(chips(listOf(1, 3, 5, 7, 9, 12).map { it.toString() to it.toString() }, { dsn.count.toString() }) { k -> change(dsn.copy(count = k.toInt())) })
        body.addView(label("SIZE"))
        val sizes = listOf(0.75f to "Small", 1f to "Medium", 1.25f to "Large", 1.5f to "Huge")
        body.addView(chips(sizes.map { it.first.toString() to it.second }, { sizes.minByOrNull { abs(it.first - dsn.size) }!!.first.toString() }) { k -> change(dsn.copy(size = k.toFloat())) })
        body.addView(label("SPIN"))
        val spins = listOf(0f to "Still", 0.5f to "Slow", 1f to "Normal", 2f to "Fast")
        body.addView(chips(spins.map { it.first.toString() to it.second }, { spins.minByOrNull { abs(it.first - dsn.speed) }!!.first.toString() }) { k -> change(dsn.copy(speed = k.toFloat())) })
    }

    private fun effectsTab(body: LinearLayout) {
        body.addView(label("GLOW"))
        val glows = listOf(0f to "Off", 0.5f to "Soft", 1f to "Normal", 1.6f to "Strong")
        body.addView(chips(glows.map { it.first.toString() to it.second }, { glows.minByOrNull { abs(it.first - dsn.glow) }!!.first.toString() }) { k -> change(dsn.copy(glow = k.toFloat())) })
        body.addView(label("SPARKLE"))
        body.addView(note({ "Now and then the light glints off them (shiny materials)." }))
        body.addView(chips(listOf("on" to "On", "off" to "Off"), { if (dsn.sparkle) "on" else "off" }) { k -> change(dsn.copy(sparkle = k == "on")) })
        body.addView(label("FLOAT"))
        val bobs = listOf(0f to "Still", 1f to "Gentle", 2f to "Lively")
        body.addView(chips(bobs.map { it.first.toString() to it.second }, { bobs.minByOrNull { abs(it.first - dsn.bob) }!!.first.toString() }) { k -> change(dsn.copy(bob = k.toFloat())) })
    }

    private fun themesTab(body: LinearLayout) {
        body.addView(note({ "Ready-made looks. Pick one, then change anything you like." }))
        body.addView(grid(ObjectDesign.THEMES.map { t ->
            tile(t.name, { iv -> thumbInto(iv, t.design.shapes()[0], t.design.materials()[0], t.design) }, chosen = { ObjectDesign.same(dsn, t.design) }) {
                change(t.design)
                NexusUi.note(this, t.name + ": " + t.about)
            }
        }, cols = 3))
    }

    private fun savedTab(body: LinearLayout) {
        body.addView(option("Save this design", "Keep it, to come back to later (up to ${ObjectDesign.MAX_SAVED})", { false }, primary = true) {
            sfx.tick()
            val name = ObjectDesign.saveAs(this, dsn)
            if (name == null) NexusUi.note(this, "Saved designs are full: delete one first")
            else { NexusUi.note(this, "Saved as $name"); refillSaved() }
        })
        body.addView(note({ "Tap one to use it; hold it to delete it." }))
        savedBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(savedBox)
        refillSaved()
    }

    private var savedBox: LinearLayout? = null

    private fun refillSaved() {
        val box = savedBox ?: return
        box.removeAllViews()
        val list = ObjectDesign.savedList(this)
        if (list.isEmpty()) { box.addView(note({ "Nothing saved yet." })); refreshAll(); return }
        box.addView(grid(list.map { s ->
            tile(s.name, { iv -> thumbInto(iv, s.design.shapes()[0], s.design.materials()[0], s.design) }, chosen = { ObjectDesign.same(dsn, s.design) },
                onHold = {
                    NexusUi.panel(this, "Delete ${s.name}?", "It's only taken out of your saved designs.",
                        listOf(NexusUi.Option("Delete", danger = true) { ObjectDesign.deleteSaved(this, s.name); refillSaved() }), cancel = "Keep it")
                }) { change(s.design) }
        }, cols = 3))
        refreshAll()
    }

    // ------------------------------------------------------------------ the parts of the screen

    private fun label(s: String) = TextView(this).apply {
        text = s; setTextColor(Color.argb(200, 140, 190, 255)); textSize = 11f; letterSpacing = 0.22f; typeface = NexusUi.light
        setPadding((2 * d).toInt(), (16 * d).toInt(), 0, (6 * d).toInt())
    }

    /** A line of explanation, kept up to date. */
    private fun note(text: () -> String) = TextView(this).apply {
        setTextColor(NexusUi.MUTED); textSize = 12.5f; typeface = NexusUi.light; setLineSpacing(0f, 1.15f)
        setPadding((2 * d).toInt(), (8 * d).toInt(), 0, (2 * d).toInt())
        refreshers.add { this.text = text() }
    }

    private fun chipBg(on: Boolean) = GradientDrawable().apply {
        cornerRadius = 18 * d
        setColor(if (on) Color.argb(110, 70, 140, 255) else Color.argb(28, 255, 255, 255))
        setStroke((1 * d).toInt().coerceAtLeast(1), if (on) Color.argb(230, 150, 200, 255) else Color.argb(60, 140, 190, 255))
    }

    /** A row of choices (sideways scrolling if it's wider than the screen), the chosen one lit. */
    private fun chips(items: List<Pair<String, String>>, chosen: () -> String, pick: (String) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, (4 * d).toInt(), 0, 0) }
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
        refreshers.add {
            val c = chosen()
            for ((i, v) in views.withIndex()) {
                val on = items[i].first == c
                v.background = chipBg(on); v.setTextColor(if (on) Color.WHITE else NexusUi.TEXT)
                v.contentDescription = items[i].second + if (on) ", chosen" else ""
            }
        }
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    /** Two choices side by side, filling the width. */
    private fun segment(items: List<Pair<String, String>>, chosen: () -> String, pick: (String) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, (8 * d).toInt(), 0, 0) }
        for ((k, name) in items) {
            val v = TextView(this).apply {
                text = name; textSize = 14f; typeface = NexusUi.light; gravity = Gravity.CENTER
                setPadding(0, (10 * d).toInt(), 0, (10 * d).toInt())
                setOnClickListener { if (chosen() != k) pick(k) }
            }
            row.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = (3 * d).toInt(); rightMargin = (3 * d).toInt() })
            refreshers.add { val on = chosen() == k; v.background = chipBg(on); v.setTextColor(if (on) Color.WHITE else NexusUi.TEXT); v.contentDescription = name + if (on) ", chosen" else "" }
        }
        return row
    }

    /** A full-width choice with a line under its name (the arrangement, and saving). */
    private fun option(name: String, sub: String, chosen: () -> Boolean, primary: Boolean = false, pick: () -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
            setOnClickListener { pick() }
        }
        box.addView(TextView(this).apply { text = name; textSize = 15f; typeface = NexusUi.light; setTextColor(NexusUi.TEXT) })
        box.addView(TextView(this).apply { text = sub; textSize = 12f; typeface = NexusUi.light; setTextColor(NexusUi.MUTED); setPadding(0, (2 * d).toInt(), 0, 0) })
        refreshers.add { val on = chosen() || primary; box.background = chipBg(on).apply { cornerRadius = 12 * d }; box.contentDescription = "$name. $sub" + if (chosen()) ", chosen" else "" }
        box.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (6 * d).toInt() }
        return box
    }

    /** A tile: a small picture and a name, ringed when chosen (with a tick when it's in a mix). */
    private fun tile(name: String, picture: (ImageView) -> Unit, chosen: () -> Boolean, badge: () -> Boolean = { false },
                     onHold: (() -> Unit)? = null, pick: () -> Unit): View {
        val box = FrameLayout(this).apply {
            setPadding((4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt())
            setOnClickListener { pick() }
            if (onHold != null) setOnLongClickListener { onHold(); true }
        }
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        inner.addView(iv, LinearLayout.LayoutParams((60 * d).toInt(), (60 * d).toInt()))
        inner.addView(TextView(this).apply {
            text = name; textSize = 11.5f; typeface = NexusUi.light; setTextColor(NexusUi.TEXT); gravity = Gravity.CENTER
            maxLines = 2; setPadding(0, (2 * d).toInt(), 0, 0); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        box.addView(inner)
        val tick = TextView(this).apply {
            text = "✓"; textSize = 12f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.rgb(60, 130, 245)) }
        }
        box.addView(tick, FrameLayout.LayoutParams((20 * d).toInt(), (20 * d).toInt(), Gravity.TOP or Gravity.END))
        refreshers.add {
            val on = chosen()
            box.background = GradientDrawable().apply {
                cornerRadius = 12 * d
                setColor(if (on) Color.argb(70, 70, 140, 255) else Color.argb(18, 255, 255, 255))
                setStroke((1 * d).toInt().coerceAtLeast(1), if (on) Color.argb(230, 150, 200, 255) else Color.argb(40, 140, 190, 255))
            }
            tick.visibility = if (badge()) View.VISIBLE else View.GONE
            box.contentDescription = name + (if (badge()) ", in the mix" else if (on) ", chosen" else "")
            // (Its picture: from the ones already made, or made now in the background)
            picture(iv)
        }
        return box
    }

    /** Tiles in rows of [cols] (the hidden ones left out). */
    private fun grid(tiles: List<View>, cols: Int = 4): LinearLayout {
        val g = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, (8 * d).toInt(), 0, 0) }
        g.tag = Pair(tiles, cols)
        regrid(g)
        return g
    }

    @Suppress("UNCHECKED_CAST")
    private fun regrid(g: LinearLayout) {
        val (tiles, cols) = g.tag as Pair<List<View>, Int>
        for (i in 0 until g.childCount) (g.getChildAt(i) as? ViewGroup)?.removeAllViews()
        g.removeAllViews()
        var row: LinearLayout? = null; var n = 0
        for (t in tiles) {
            if (t.visibility == View.GONE) continue
            if (n % cols == 0) { row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; g.addView(row) }
            (t.parent as? ViewGroup)?.removeView(t)
            row!!.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins((3 * d).toInt(), (3 * d).toInt(), (3 * d).toInt(), (3 * d).toInt()) })
            n++
        }
        // (The last row's gaps kept, so the tiles there are the same size as the rest)
        if (n % cols != 0) repeat(cols - n % cols) { row?.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { setMargins((3 * d).toInt(), 0, (3 * d).toInt(), 0) }) }
    }

    // ------------------------------------------------------------------ the live preview

    /** One object, big, turning (drag to spin it); or the whole scene as it will look. */
    @SuppressLint("ViewConstructor")
    private inner class PreviewView : View(this@StudioActivity) {
        private var lastNs = 0L
        private var spin = 0f
        private var vel = 0f
        private var lastX = 0f
        private var lastT = 0L
        private var dragging = false
        private var nextAt = 0L
        private var turnIdx = 0
        private var mesh: MeshBank.Mesh = MeshBank.build(dsn.shape, dsn.profile, dsn.sides, dsn.twist, dsn.stretch)
        private var mat: Material = Material.byId(dsn.material).tinted(dsn.hue)
        private val floor = Paint(Paint.ANTI_ALIAS_FLAG)
        private val floorR = RectF()
        private val frameR = RectF()
        private val framePath = Path()
        private val frameEdge = Paint(Paint.ANTI_ALIAS_FLAG)
        private var frameBg: Bitmap? = null
        private var frameKind = ""
        private var floorShader: RadialGradient? = null
        private var floorW = 0f

        /** The design changed: the object made again (a mix shows each of its shapes in turn). */
        fun rebuild() {
            val shapes = dsn.shapes(); val mats = dsn.materials()
            val id = shapes[turnIdx % shapes.size]
            mesh = try { MeshBank.build(id, dsn.profile, dsn.sides, dsn.twist, dsn.stretch) } catch (_: Throwable) { MeshBank.build("crystal", null, 16) }
            mat = Material.byId(mats[turnIdx % mats.size]).tinted(dsn.hue)
        }

        override fun onDraw(c: Canvas) {
            val now = System.nanoTime()
            val dt = if (lastNs == 0L) 0f else min(0.05f, (now - lastNs) / 1e9f)
            lastNs = now
            val w = width.toFloat(); val h = height.toFloat()
            if (mode == "scene") {
                // A small copy of the phone's screen (its shape, and the home style's background), with the objects
                // drawn exactly as they will be on it: what you see here is what the home screen shows
                val sw = resources.displayMetrics.widthPixels.toFloat(); val shh = resources.displayMetrics.heightPixels.toFloat()
                var fh = h * 0.94f; var fw = fh * sw / shh
                if (fw > w * 0.92f) { fw = w * 0.92f; fh = fw * shh / sw }
                val left = (w - fw) / 2; val top = (h - fh) / 2
                frameR.set(left, top, left + fw, top + fh)
                val kind = StyleBackdrop.kind(context)
                val bg = frameBg
                if (bg == null || bg.width != fw.toInt() || bg.height != fh.toInt() || frameKind != kind) {
                    bg?.recycle(); frameKind = kind
                    frameBg = StyleBackdrop.bitmap(fw.toInt().coerceAtLeast(1), fh.toInt().coerceAtLeast(1), d * fw / sw, kind)
                }
                framePath.reset(); framePath.addRoundRect(frameR, 14 * d, 14 * d, Path.Direction.CW)
                c.save(); c.clipPath(framePath)
                frameBg?.let { c.drawBitmap(it, left, top, null) }
                c.translate(left, top)
                scene.draw(c, fw.toInt(), fh.toInt(), dt, 1f)
                c.restore()
                frameEdge.style = Paint.Style.STROKE; frameEdge.strokeWidth = 1.5f * d; frameEdge.color = Color.argb(140, 150, 200, 255)
                c.drawRoundRect(frameR, 14 * d, 14 * d, frameEdge)
            } else {
                val base = 0.6f * max(0.15f, dsn.speed)
                if (!dragging) { vel += (base - vel) * min(1f, dt * 1.5f); spin += vel * dt }
                // A mix: each of its shapes (and materials) in turn
                if ((dsn.mix && dsn.shapes().size > 1) || (dsn.mixMats && dsn.materials().size > 1)) {
                    val ms = SystemClock.uptimeMillis()
                    if (ms >= nextAt) { if (nextAt != 0L) { turnIdx++; rebuild() }; nextAt = ms + 2200 }
                }
                if (floorShader == null || floorW != w) {
                    floorW = w
                    floorShader = RadialGradient(w / 2, h * 0.88f, w * 0.34f, intArrayOf(Color.argb(70, 120, 170, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                }
                floor.shader = floorShader
                floorR.set(w * 0.16f, h * 0.8f, w * 0.84f, h * 0.96f)
                c.drawOval(floorR, floor)
                val unit = min(w, h) * 0.17f * (0.8f + 0.2f * dsn.size)
                solo.drawOne(c, mesh, mat, w / 2, h * 0.47f, unit, spin, 0.16f, dt, dsn.glow, dsn.sparkle)
            }
            postInvalidateOnAnimation()
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (mode != "one") return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dragging = true; lastX = e.x; lastT = e.eventTime; parent?.requestDisallowInterceptTouchEvent(true) }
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

        init { refreshers.add { invalidate() } }

        private fun pad() = 14 * d

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            box.set(0f, 0f, w, h)
            p.style = Paint.Style.FILL; p.shader = null; p.color = Color.argb(26, 255, 255, 255)
            c.drawRoundRect(box, 14 * d, 14 * d, p)
            val prof = work ?: dsn.profile
            val rows = prof.size
            val top = pad(); val bottom = h - pad(); val cx = w / 2; val half = w / 2 - pad()
            p.style = Paint.Style.STROKE; p.strokeWidth = 1 * d; p.color = Color.argb(70, 140, 190, 255)
            var y = top
            while (y < bottom) { c.drawLine(cx, y, cx, min(bottom, y + 6 * d), p); y += 12 * d }
            path.reset()
            for (i in 0 until rows) { val yy = top + (bottom - top) * i / (rows - 1); val x = cx + prof[i] * half; if (i == 0) path.moveTo(cx, yy); path.lineTo(x, yy) }
            path.lineTo(cx, bottom)
            for (i in rows - 1 downTo 0) { val yy = top + (bottom - top) * i / (rows - 1); path.lineTo(cx - prof[i] * half, yy) }
            path.close()
            p.style = Paint.Style.FILL; p.color = Color.argb(60, 90, 150, 255); c.drawPath(path, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d; p.color = Color.argb(220, 160, 205, 255); c.drawPath(path, p)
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
                    val row = Math.round((e.y - top) / (bottom - top) * (rows - 1)).coerceIn(0, rows - 1)
                    val r = (abs(e.x - cx) / half).coerceIn(0.05f, 1f)
                    if (lastRow >= 0 && lastRow != row && e.actionMasked == MotionEvent.ACTION_MOVE) {
                        val from = prof[lastRow]
                        val step = if (row > lastRow) 1 else -1
                        var i = lastRow + step
                        while (i != row) { prof[i] = from + (r - from) * (i - lastRow).toFloat() / (row - lastRow); i += step }
                    }
                    prof[row] = r; lastRow = row
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    lastRow = -1
                    val done = prof.copyOf(); work = null
                    // Drawing makes it your own shape (round, unless the flat one was chosen)
                    change(dsn.copy(profile = done, shape = if (MeshBank.own(dsn.shape)) dsn.shape else "custom", mix = false))
                }
            }
            return true
        }
    }
}
