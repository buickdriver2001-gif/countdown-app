package com.gamehub.app

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView

/**
 * Small pictures of the spinning objects (a shape in a material), for Object Studio's tiles and the cards along
 * the bottom of the screen in Settings → Spinning objects. Made once each, in the background, and kept.
 */
object ObjectThumbs {
    private val thread = HandlerThread("object-thumbs").apply { start() }
    private val bg = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private var maker: Crystals? = null
    private val cache = LruCache<String, Bitmap>(140)

    private fun key(shape: String, mat: String, d: ObjectDesign.Design, px: Int) =
        "$shape|$mat|${d.hue}|${d.twist}|${d.stretch}|$px" + if (MeshBank.own(shape)) "|${d.sides}|${MeshBank.profileText(d.profile)}" else ""

    /** Puts the picture of [shape] in [mat] (as [d] colours, twists and stretches it) into [iv], [px] square. */
    fun into(iv: ImageView, shape: String, mat: String, d: ObjectDesign.Design, px: Int) {
        val k = key(shape, mat, d, px)
        iv.tag = k
        cache.get(k)?.let { iv.setImageBitmap(it); return }
        // (The old picture stays until the new one is ready)
        val app = iv.context.applicationContext
        val profile = d.profile.copyOf(); val sides = d.sides; val tw = d.twist; val st = d.stretch; val hue = d.hue
        bg.post {
            val bmp = try {
                cache.get(k) ?: (maker ?: Crystals(app).also { maker = it })
                    .thumb(MeshBank.build(shape, profile, sides, tw, st), Material.byId(mat).tinted(hue), px).also { cache.put(k, it) }
            } catch (_: Throwable) { null }
            if (bmp != null) main.post { if (iv.tag == k) iv.setImageBitmap(bmp) }
        }
    }
}
