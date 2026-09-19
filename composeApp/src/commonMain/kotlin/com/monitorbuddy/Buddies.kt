package com.monitorbuddy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val FUR = Color(0xFFF5A623)
private val FUR_DARK = Color(0xFFD98B2B)
private val CREAM = Color(0xFFFFE9C9)
private val PINK = Color(0xFFF48FB1)
private val INK = Color(0xFF2B2B2B)

/**
 * A chunky cat. Tap it and it smashes the glass around itself, drag it anywhere,
 * double-tap for full rage. [posPx] is the top-left corner in px; dragging just
 * reports deltas — the caller moves it (state on desktop, so no window juggling).
 *
 * The cat sleeps when idle: its animation loop only requests frames while it is
 * awake (recently touched, talking, or wiggling), so an idle cat costs zero redraws.
 */
@Composable
fun Cat(
    posPx: Offset,
    modifier: Modifier = Modifier,
    onTap: () -> Unit = {},
    onDoubleTap: () -> Unit = {},
    onDrag: (Offset) -> Unit = {},
) {
    var phase by remember { mutableFloatStateOf(0f) }
    var sinceBlink by remember { mutableFloatStateOf(0f) }
    var blinkGap by remember { mutableFloatStateOf(3f) }
    var happy by remember { mutableFloatStateOf(0f) }
    var wiggle by remember { mutableFloatStateOf(0f) }
    var bubble by remember { mutableStateOf<String?>(null) }
    var bubbleT by remember { mutableFloatStateOf(0f) }
    var awakeUntil by remember { mutableStateOf(nowMs() + 4500L) }

    LaunchedEffect(Unit) {
        bubble = "psst — click me to punch the screen 👊"
        bubbleT = 5f
    }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            if (nowMs() < awakeUntil || bubble != null || happy > 0f || wiggle > 0f) {
                withFrameNanos { now ->
                    val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                    last = now
                    phase += dt
                    sinceBlink += dt
                    if (sinceBlink >= blinkGap + 0.15f) {
                        sinceBlink = 0f
                        blinkGap = Random.nextFloat() * 3f + 2.5f
                    }
                    if (happy > 0f) happy -= dt
                    if (wiggle > 0f) wiggle -= dt
                    if (bubbleT > 0f) {
                        bubbleT -= dt
                        if (bubbleT <= 0f) bubble = null
                    }
                }
            } else {
                last = 0L
                delay(180)
            }
        }
    }

    fun wake() {
        awakeUntil = nowMs() + 3000L
    }

    Box(
        modifier.offset { IntOffset(posPx.x.roundToInt(), posPx.y.roundToInt()) },
        contentAlignment = Alignment.TopCenter,
    ) {
        Canvas(
            Modifier
                .size(150.dp, 160.dp)
                .graphicsLayer {
                    rotationZ = if (wiggle > 0f) sin(phase * 30f) * 6f * (wiggle / 0.6f) else 0f
                    val b = 1f + 0.02f * sin(phase * 2.2f)
                    scaleX = b
                    scaleY = b
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            wake()
                            happy = 1.2f
                            wiggle = 0.6f
                            bubble = MEOWS.random()
                            bubbleT = 1.5f
                            onTap()
                        },
                        onDoubleTap = {
                            wake()
                            bubble = "OK OK — full rage!! 😤"
                            bubbleT = 2f
                            onDoubleTap()
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures(onDragStart = { wake() }) { ch, amt ->
                        ch.consume()
                        wake()
                        onDrag(amt)
                        if (happy <= 0f) {
                            happy = 1f
                            bubble = "Purrrr…"
                            bubbleT = 1.2f
                        }
                    }
                }
        ) {
            drawCat(phase, sinceBlink < 0.15f, happy > 0f)
        }
        if (bubble != null) {
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(12.dp),
                shadowElevation = 2.dp,
                modifier = Modifier.align(Alignment.TopCenter).offset(y = (-28).dp),
            ) {
                Text(bubble!!, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 13.sp)
            }
        }
    }
}

private fun DrawScope.drawCat(phase: Float, blinking: Boolean, happy: Boolean) {
    val u = size.width / 150f
    val cx = size.width / 2f
    val h = size.height

    // tail
    val sway = sin(phase * 1.8f) * 12f * u
    val tailBase = Offset(cx + 44f * u, h - 46f * u)
    val tail = Path().apply {
        moveTo(tailBase.x, tailBase.y)
        quadraticBezierTo(tailBase.x + 34f * u, tailBase.y - 46f * u + sway, tailBase.x + 22f * u + sway * 0.5f, tailBase.y - 88f * u)
    }
    drawPath(tail, FUR, style = Stroke(width = 9f * u, cap = StrokeCap.Round))
    drawCircle(FUR_DARK, 5f * u, Offset(tailBase.x + 22f * u + sway * 0.5f, tailBase.y - 88f * u))

    // body + belly + paws
    drawOval(FUR, Offset(cx - 52f * u, h - 82f * u), Size(104f * u, 78f * u))
    drawOval(CREAM, Offset(cx - 30f * u, h - 58f * u), Size(60f * u, 52f * u))
    drawOval(CREAM, Offset(cx - 44f * u, h - 14f * u), Size(26f * u, 15f * u))
    drawOval(CREAM, Offset(cx + 18f * u, h - 14f * u), Size(26f * u, 15f * u))

    // head + ears
    drawCircle(FUR, 34f * u, Offset(cx, 62f * u))
    fun tri(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, c: Color) {
        drawPath(Path().apply { moveTo(x1, y1); lineTo(x2, y2); lineTo(x3, y3); close() }, c)
    }
    tri(cx - 30f * u, 42f * u, cx - 24f * u, 8f * u, cx - 2f * u, 30f * u, FUR)
    tri(cx + 30f * u, 42f * u, cx + 24f * u, 8f * u, cx + 2f * u, 30f * u, FUR)
    tri(cx - 26f * u, 38f * u, cx - 22f * u, 16f * u, cx - 8f * u, 30f * u, PINK)
    tri(cx + 26f * u, 38f * u, cx + 22f * u, 16f * u, cx + 8f * u, 30f * u, PINK)

    // head stripes
    for (i in -1..1) {
        drawLine(FUR_DARK, Offset(cx + i * 9f * u, 28f * u), Offset(cx + i * 12f * u, 40f * u), 4f * u, cap = StrokeCap.Round)
    }

    // eyes
    val eyeY = 58f * u
    val ex = 13f * u
    when {
        happy -> {
            drawArc(INK, 180f, 180f, false, topLeft = Offset(cx - ex - 6f * u, eyeY - 6f * u), size = Size(12f * u, 12f * u), style = Stroke(3f * u, cap = StrokeCap.Round))
            drawArc(INK, 180f, 180f, false, topLeft = Offset(cx + ex - 6f * u, eyeY - 6f * u), size = Size(12f * u, 12f * u), style = Stroke(3f * u, cap = StrokeCap.Round))
        }
        blinking -> {
            drawLine(INK, Offset(cx - ex - 4f * u, eyeY), Offset(cx - ex + 4f * u, eyeY), 2.5f * u, cap = StrokeCap.Round)
            drawLine(INK, Offset(cx + ex - 4f * u, eyeY), Offset(cx + ex + 4f * u, eyeY), 2.5f * u, cap = StrokeCap.Round)
        }
        else -> {
            drawCircle(INK, 3.2f * u, Offset(cx - ex, eyeY))
            drawCircle(INK, 3.2f * u, Offset(cx + ex, eyeY))
            drawCircle(Color.White, 1f * u, Offset(cx - ex - 1f * u, eyeY - 1f * u))
            drawCircle(Color.White, 1f * u, Offset(cx + ex - 1f * u, eyeY - 1f * u))
        }
    }

    // nose + mouth
    drawCircle(PINK, 2.6f * u, Offset(cx, 66f * u))
    drawArc(INK, 20f, 140f, false, topLeft = Offset(cx - 8f * u, 65f * u), size = Size(8f * u, 6f * u), style = Stroke(1.5f * u))
    drawArc(INK, 20f, 140f, false, topLeft = Offset(cx, 65f * u), size = Size(8f * u, 6f * u), style = Stroke(1.5f * u))

    // whiskers
    for (i in 0..2) {
        drawLine(Color(0x88000000), Offset(cx - 24f * u, (60f + i * 5f) * u), Offset(cx - 52f * u, (56f + i * 7f) * u), 1.2f * u)
        drawLine(Color(0x88000000), Offset(cx + 24f * u, (60f + i * 5f) * u), Offset(cx + 52f * u, (56f + i * 7f) * u), 1.2f * u)
    }
}

/** The nag duck. Pops up, wiggles, tells you to get back to work. Click to dismiss. */
@Composable
fun ReminderDuck(visible: Boolean, message: String, emojiFont: FontFamily, onDismiss: () -> Unit) {
    AnimatedVisibility(
        visible,
        enter = slideInVertically { it / 3 } + fadeIn(),
        exit = slideOutVertically { it / 3 } + fadeOut(),
    ) {
        val rot = rememberInfiniteTransition(label = "duck").animateFloat(
            initialValue = -4f,
            targetValue = 4f,
            animationSpec = infiniteRepeatable(tween(350, easing = LinearEasing), RepeatMode.Reverse),
            label = "rot",
        ).value
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.pointerInput(Unit) { detectTapGestures { onDismiss() } },
        ) {
            Surface(color = Color.White, shape = RoundedCornerShape(12.dp), shadowElevation = 4.dp) {
                Text(
                    emojiAnnotated(message, emojiFont),
                    Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Canvas(Modifier.size(110.dp, 92.dp).graphicsLayer { rotationZ = rot }) { drawDuck() }
        }
    }
}

private fun DrawScope.drawDuck() {
    val u = size.width / 110f
    // feet
    drawLine(Color(0xFFFB8C00), Offset(46f * u, 90f * u), Offset(46f * u, 76f * u), 3f * u, cap = StrokeCap.Round)
    drawLine(Color(0xFFFB8C00), Offset(64f * u, 90f * u), Offset(64f * u, 76f * u), 3f * u, cap = StrokeCap.Round)
    // body + wing
    drawCircle(Color(0xFFFFD54F), 28f * u, Offset(55f * u, 58f * u))
    drawOval(Color(0xFFF9A825), Offset(32f * u, 50f * u), Size(34f * u, 20f * u))
    // head + beak + eye
    drawCircle(Color(0xFFFFD54F), 18f * u, Offset(48f * u, 28f * u))
    drawPath(
        Path().apply {
            moveTo(62f * u, 26f * u)
            lineTo(84f * u, 32f * u)
            lineTo(62f * u, 38f * u)
            close()
        },
        Color(0xFFFB8C00),
    )
    drawCircle(Color(0xFF2B2B2B), 2.6f * u, Offset(52f * u, 24f * u))
}
