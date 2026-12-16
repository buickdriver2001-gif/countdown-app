package com.rideordie.sidekick.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.rideordie.sidekick.Mood

/** The sidekick's "face": a glowing orb that breathes, listens, thinks and talks. */
@Composable
fun Orb(mood: Mood, level: Float, modifier: Modifier = Modifier) {
    val base by animateColorAsState(
        when (mood) {
            Mood.IDLE -> Palette.Teal
            Mood.WAITING -> Palette.Teal.copy(alpha = 0.85f)
            Mood.LISTENING -> Palette.Pink
            Mood.THINKING -> Palette.Violet
            Mood.LOOKING -> Palette.Sun
            Mood.SPEAKING -> Palette.Sun
        },
        tween(400), label = "orbColor",
    )
    val t = rememberInfiniteTransition(label = "orb")
    val breath by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (mood == Mood.SPEAKING) 420 else 2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath",
    )
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "spin")
    val heard by animateFloatAsState(if (mood == Mood.LISTENING) level else 0f, tween(90), label = "level")

    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val pulse = when (mood) {
            Mood.LISTENING -> 0.78f + heard * 0.2f
            Mood.SPEAKING -> 0.8f + breath * 0.12f
            Mood.WAITING -> 0.74f + breath * 0.04f
            else -> 0.76f + breath * 0.06f
        }
        // Glow
        drawCircle(
            Brush.radialGradient(listOf(base.copy(alpha = 0.55f), base.copy(alpha = 0.12f), Color.Transparent), c, r),
            r, c,
        )
        // Body
        val body = r * pulse * 0.82f
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.95f), base, base.copy(alpha = 0.9f), Palette.Night),
                c + Offset(-body * 0.3f, -body * 0.35f), body * 1.6f,
            ),
            body, c,
        )
        // Thinking and looking: a turning arc
        if (mood == Mood.THINKING || mood == Mood.LOOKING) {
            val ring = r * 0.92f
            drawArc(
                base, spin, 110f, false,
                topLeft = Offset(c.x - ring, c.y - ring), size = Size(ring * 2, ring * 2),
                style = Stroke(width = r * 0.06f, cap = StrokeCap.Round),
            )
        }
        // Waiting for "hey partner": a faint ring
        if (mood == Mood.WAITING) {
            drawCircle(base.copy(alpha = 0.25f + breath * 0.2f), r * 0.95f, c, style = Stroke(width = r * 0.025f))
        }
    }
}
