import com.wanderstar.app.*
import java.awt.image.BufferedImage
fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        fun paintDust(g: Int): java.awt.image.BufferedImage {
            val w = 480; val h = 300
            val n = Noise(Rng.mix(0xD057L, g.toLong()))
            val r = Rng(Rng.mix(0xC010L, g.toLong()))
            // Two colours of glowing gas for this galaxy, bright strands through it and dark lanes of dust
            val pal = arrayOf(floatArrayOf(0.15f, 0.55f, 0.85f), floatArrayOf(0.7f, 0.22f, 0.75f), floatArrayOf(0.95f, 0.45f, 0.15f), floatArrayOf(0.2f, 0.75f, 0.55f), floatArrayOf(0.3f, 0.32f, 0.95f), floatArrayOf(0.9f, 0.25f, 0.35f))
            val ia = r.int(pal.size); val a = pal[ia]; val b = pal[(ia + 1 + r.int(pal.size - 1)) % pal.size]
            val px = IntArray(w * h)
            for (yy in 0 until h) for (xx in 0 until w) {
                val fx = xx / 150f; val fy = yy / 150f
                // Swirl the coordinates so the clouds flow rather than blot
                val wx = fx + 0.8f * n.fbm(fx * 0.8f, fy * 0.8f, 11f, 3f)
                val wy = fy + 0.8f * n.fbm(fx * 0.8f + 5f, fy * 0.8f, 13f, 3f)
                val c1 = n.fbm(wx, wy, 0.5f, 5f) * 0.5f + 0.5f
                val c2 = n.fbm(wx * 1.6f + 9f, wy * 1.6f, 3.1f, 4f) * 0.5f + 0.5f
                val ridge = 1f - kotlin.math.abs(n.fbm(wx * 2.2f + 2f, wy * 2.2f, 7.7f, 4f))
                val strand = ridge * ridge * ridge * ridge * ridge * ridge
                val lane = n.fbm(wx * 3f + 3f, wy * 3f + 7f, 6f, 3f) * 0.5f + 0.5f
                val k1 = ((c1 - 0.42f) * 2.2f).coerceIn(0f, 1f)
                val k2 = ((c2 - 0.48f) * 2.2f).coerceIn(0f, 1f)
                val dark = 1f - 0.75f * ((lane - 0.55f) * 3.5f).coerceIn(0f, 1f)
                val glow = (k1 + k2) * 0.5f
                val st = strand * (0.25f + glow) * 0.9f
                var rr = (a[0] * k1 + b[0] * k2 + st * 0.9f) * dark
                var gg = (a[1] * k1 + b[1] * k2 + st * 0.85f) * dark
                var bb = (a[2] * k1 + b[2] * k2 + st * 0.95f) * dark
                // Faraway stars, a few to a patch
                if (r.f() < 0.0025f) { val s = 0.35f + r.f() * 0.65f; rr += s; gg += s; bb += s * 1.1f }
                px[yy * w + xx] = rgb((rr * 150 + 3).toInt().coerceIn(0, 255), (gg * 150 + 5).toInt().coerceIn(0, 255), (bb * 150 + 12).toInt().coerceIn(0, 255))
            }
                val bi = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); bi.setRGB(0, 0, w, h, px, 0, w); return bi
}
fun main() { for (g in listOf(0, 1, 144)) { val t0 = System.nanoTime(); val im = paintDust(g); println("dust $g: ${(System.nanoTime()-t0)/1000000} ms"); javax.imageio.ImageIO.write(im, "png", java.io.File("/tmp/ws/shots/dust$g.png")) } }
