import com.wanderstar.app.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Renders each mood of the music to a WAV and prints its loudness, to check it plays and never clips
fun main() {
    val rate = 22050
    val m = Music(rate)
    val all = ArrayList<Float>()
    for ((mood, secs) in listOf(0 to 40, 1 to 40, 2 to 30, 0 to 15)) {
        m.mood = mood
        var peak = 0f; var sum = 0.0; var bad = 0
        val n = rate * secs
        for (i in 0 until n) {
            val v = m.next()
            if (v.isNaN() || v.isInfinite()) bad++
            peak = maxOf(peak, kotlin.math.abs(v)); sum += v * v
            all.add(v)
        }
        println("mood $mood: peak ${"%.3f".format(peak)}, rms ${"%.4f".format(kotlin.math.sqrt(sum / n))}, bad $bad")
    }
    val bb = ByteBuffer.allocate(44 + all.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    bb.put("RIFF".toByteArray()).putInt(36 + all.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(all.size * 2)
    for (v in all) bb.putShort(((v / (1f + kotlin.math.abs(v))) * 26000f).toInt().coerceIn(-32767, 32767).toShort())
    File("/tmp/ws/music.wav").writeBytes(bb.array())
}
