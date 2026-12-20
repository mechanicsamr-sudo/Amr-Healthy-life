package com.amr.companion.avatar

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Phase 1 renderer: a still portrait with procedural motion. It animates
 * breathing, a slow head sway, and a state ring for every interaction state.
 * It does NOT blink or lip-sync: a still image cannot do that honestly, so
 * those capabilities are not declared.
 */
object PortraitAvatarRenderer : AvatarRenderer {
    override val id = "portrait-v1"
    override val capabilities = setOf(AvatarRenderer.Capability.STATE_ANIMATION, AvatarRenderer.Capability.IDLE_MOTION)

    private val stateColor = mapOf(
        AvatarState.IDLE to Color(0xFF8FA3BF),
        AvatarState.LISTENING to Color(0xFF3E8BFF),
        AvatarState.PROCESSING to Color(0xFF9B7BFF),
        AvatarState.THINKING to Color(0xFFC9A45C),
        AvatarState.SPEAKING to Color(0xFF30C48D),
        AvatarState.INTERRUPTED to Color(0xFFF5A524),
        AvatarState.ERROR to Color(0xFFE5484D),
    )

    @Composable
    override fun Avatar(appearance: AvatarAppearance, state: AvatarState, speechLevel: Float, modifier: Modifier) {
        val inf = rememberInfiniteTransition(label = "avatar")
        val breath by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
        val sway by inf.animateFloat(-1f, 1f, infiniteRepeatable(tween(7300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway")
        val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
        val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "spin")
        val color by animateColorAsState(stateColor.getValue(state), tween(400), label = "color")
        val level by animateFloatAsState(if (state == AvatarState.SPEAKING) speechLevel.coerceIn(0f, 1f) else 0f, tween(120), label = "level")

        val image by produceState<ImageBitmap?>(null, appearance) {
            value = (appearance as? AvatarAppearance.Portrait)?.let { p ->
                withContext(Dispatchers.IO) { decode(p.filePath) }
            }
        }

        Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
            // State ring + glow
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val glow = when (state) {
                    AvatarState.LISTENING -> 0.35f + 0.35f * pulse
                    AvatarState.SPEAKING -> 0.30f + 0.55f * level
                    AvatarState.ERROR, AvatarState.INTERRUPTED -> 0.45f
                    else -> 0.18f + 0.08f * breath
                }
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = glow), Color.Transparent), center, r), r)
                val ringR = r * 0.86f
                val w = r * 0.035f
                when (state) {
                    AvatarState.THINKING, AvatarState.PROCESSING -> {
                        drawCircle(color.copy(alpha = 0.18f), ringR, style = Stroke(w))
                        rotate(spin) {
                            drawArc(Brush.sweepGradient(listOf(Color.Transparent, color)), 0f, if (state == AvatarState.THINKING) 280f else 120f, false,
                                topLeft = Offset(center.x - ringR, center.y - ringR), size = Size(ringR * 2, ringR * 2), style = Stroke(w, cap = StrokeCap.Round))
                        }
                    }
                    AvatarState.LISTENING -> drawCircle(color.copy(alpha = 0.55f + 0.45f * pulse), ringR + w * pulse * 2, style = Stroke(w))
                    AvatarState.SPEAKING -> drawCircle(color, ringR + w * 3 * level, style = Stroke(w * (1f + level)))
                    else -> drawCircle(color.copy(alpha = 0.6f), ringR, style = Stroke(w * 0.7f))
                }
            }
            // Portrait with breathing and sway
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(28.dp)
                    .graphicsLayer {
                        val s = 1f + 0.012f * breath + 0.01f * level
                        scaleX = s; scaleY = s
                        rotationZ = 0.9f * sway
                        translationY = -3f * breath
                        translationX = 2.5f * sway
                    }
                    .clip(CircleShape),
            ) {
                val bmp = image
                if (bmp != null) {
                    Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Canvas(Modifier.fillMaxSize()) { drawPlaceholderBust(appearance.female) }
                }
            }
        }
    }

    private fun decode(path: String): ImageBitmap? = try {
        val f = File(path)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (o.outWidth / sample > 1400 || o.outHeight / sample > 1400) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    } catch (_: Exception) { null }

    /** Neutral studio-lit bust silhouette. Deliberately not a cartoon face. */
    private fun DrawScope.drawPlaceholderBust(female: Boolean) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF2A3342), Color(0xFF12161D))))
        drawCircle(Brush.radialGradient(listOf(Color(0x332E7BFF), Color.Transparent), Offset(size.width * 0.3f, size.height * 0.25f), size.width * 0.7f))
        val w = size.width; val h = size.height
        val skin = Brush.linearGradient(listOf(Color(0xFF6B7A90), Color(0xFF3A4556)), Offset(w * 0.3f, h * 0.2f), Offset(w * 0.75f, h * 0.8f))
        if (female) {
            val hair = Path().apply {
                moveTo(w * 0.30f, h * 0.70f)
                cubicTo(w * 0.22f, h * 0.40f, w * 0.30f, h * 0.15f, w * 0.50f, h * 0.15f)
                cubicTo(w * 0.70f, h * 0.15f, w * 0.78f, h * 0.40f, w * 0.70f, h * 0.70f)
                close()
            }
            drawPath(hair, Brush.verticalGradient(listOf(Color(0xFF2B2F38), Color(0xFF1A1D24))))
        }
        // shoulders
        val body = Path().apply {
            moveTo(w * 0.10f, h * 1.02f)
            cubicTo(w * 0.12f, h * 0.78f, w * 0.30f, h * 0.70f, w * 0.43f, h * 0.67f)
            lineTo(w * 0.57f, h * 0.67f)
            cubicTo(w * 0.70f, h * 0.70f, w * 0.88f, h * 0.78f, w * 0.90f, h * 1.02f)
            close()
        }
        drawPath(body, Brush.verticalGradient(listOf(Color(0xFF3B475A), Color(0xFF222A36)), h * 0.65f, h))
        // neck
        drawRect(skin, Offset(w * 0.44f, h * 0.52f), Size(w * 0.12f, h * 0.17f))
        // head
        drawOval(skin, Offset(w * 0.355f, h * 0.20f), Size(w * 0.29f, h * 0.37f))
        if (female) {
            val fringe = Path().apply {
                moveTo(w * 0.35f, h * 0.36f)
                cubicTo(w * 0.36f, h * 0.20f, w * 0.64f, h * 0.18f, w * 0.65f, h * 0.36f)
                cubicTo(w * 0.58f, h * 0.26f, w * 0.45f, h * 0.25f, w * 0.35f, h * 0.36f)
                close()
            }
            drawPath(fringe, Color(0xFF2B2F38))
        } else {
            val hair = Path().apply {
                moveTo(w * 0.36f, h * 0.33f)
                cubicTo(w * 0.36f, h * 0.17f, w * 0.64f, h * 0.17f, w * 0.64f, h * 0.33f)
                cubicTo(w * 0.58f, h * 0.24f, w * 0.42f, h * 0.24f, w * 0.36f, h * 0.33f)
                close()
            }
            drawPath(hair, Color(0xFF242830))
        }
    }
}
