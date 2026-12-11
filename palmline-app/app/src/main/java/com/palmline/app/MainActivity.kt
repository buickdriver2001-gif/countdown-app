package com.palmline.app

import android.app.Activity
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** The game's one screen: the city drawn full screen, the touch controls over it. */
class MainActivity : Activity() {
    private lateinit var glView: GLSurfaceView
    private val city = City(0x9A1A11E)
    private val game = Game(city)
    private val person = Person(
        skin = Mat.lin(0.82f, 0.62f, 0.48f), shirt = Mat.lin(0.95f, 0.95f, 0.93f), pants = Mat.lin(0.2f, 0.3f, 0.5f),
        hair = Mat.lin(0.12f, 0.08f, 0.06f), shoes = Mat.lin(0.15f, 0.15f, 0.16f))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            preserveEGLContextOnPause = true
            setRenderer(Loop())
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        root.addView(glView, FrameLayout.LayoutParams(-1, -1))
        root.addView(Hud(this, game.input), FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        fullScreen()
    }

    private fun fullScreen() {
        window.decorView.post {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) fullScreen() }
    override fun onPause() { super.onPause(); glView.onPause() }
    override fun onResume() { super.onResume(); glView.onResume() }

    private inner class Loop : GLSurfaceView.Renderer {
        private var r: Renderer? = null
        private var last = 0L
        private var avg = 0.016
        private var frames = 0
        private var sinceChange = 0.0
        private var w = 1; private var h = 1

        override fun onSurfaceCreated(unused: GL10?, config: EGLConfig?) {
            val rr = Renderer(AndroidGl()) { name -> assets.open("shaders/$name").bufferedReader().use { it.readText() } }
            rr.init(city, person)
            r = rr
            last = System.nanoTime()
        }

        override fun onSurfaceChanged(unused: GL10?, width: Int, height: Int) { w = width; h = height; r?.resize(width, height) }

        override fun onDrawFrame(unused: GL10?) {
            val rr = r ?: return
            val now = System.nanoTime()
            val dt = ((now - last) / 1e9).coerceIn(0.0, 0.1)
            last = now
            game.step(dt)
            person.pose(game.pos, game.yaw, game.speed, game.air, dt)
            rr.draw(game, person)
            // Fewer pixels if the phone can't keep up, more again when it can
            frames++; sinceChange += dt
            avg = avg * 0.95 + dt * 0.05
            if (frames > 40 && sinceChange > 2.5 && avg > 0.04 && rr.scale > 0.55f) { rr.scale -= 0.1f; rr.resize(w, h); sinceChange = 0.0 }
            else if (sinceChange > 8 && avg < 0.022 && rr.scale < 1f) { rr.scale = minOf(1f, rr.scale + 0.05f); rr.resize(w, h); sinceChange = 0.0 }
        }
    }
}
