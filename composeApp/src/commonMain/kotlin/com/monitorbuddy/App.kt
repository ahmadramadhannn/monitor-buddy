package com.monitorbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import monitor_buddy.composeapp.generated.resources.Res
import monitor_buddy.composeapp.generated.resources.noto_color_emoji
import org.jetbrains.compose.resources.Font

enum class Tool(val emoji: String, val label: String) {
    PUNCH("👊", "Punch"),
    MOP("🧹", "Sapu"),
    WATER("💧", "Water"),
    PAINT("🎨", "Paint"),
}

private val NAGS = listOf(
    "Quack! Back to work 🦆",
    "YouTube will still be there after 6pm.",
    "That bug won't fix itself, chief.",
    "👊 the screen, then get back to it!",
    "Sapu the distractions away!",
)

val MEOWS = listOf("Meow~", "Mrrp!", "Purrrr…", "Nyaa!")

/** Render emoji with the bundled emoji font, everything else with the default font. */
internal fun emojiAnnotated(text: String, emojiFont: FontFamily): AnnotatedString {
    val b = AnnotatedString.Builder()
    var plainStart = 0
    var i = 0
    while (i < text.length) {
        val c = text[i]
        val emojiStart = c.isHighSurrogate() || c.code == 0xFE0F || c.code in 0x2600..0x27BF
        if (emojiStart) {
            if (plainStart < i) b.append(text.substring(plainStart, i))
            var end = i + 1
            if (c.isHighSurrogate() && end < text.length && text[end].isLowSurrogate()) end++
            if (end < text.length && text[end].code == 0xFE0F) end++
            b.pushStyle(SpanStyle(fontFamily = emojiFont))
            b.append(text.substring(i, end))
            b.pop()
            i = end
            plainStart = end
        } else i++
    }
    if (plainStart < text.length) b.append(text.substring(plainStart))
    return b.toAnnotatedString()
}

private const val FIRST_NAG_MS = 2 * 60_000L      // first nag after 2 min
private const val NAG_INTERVAL_MS = 25 * 60_000L  // then every 25 min
private const val NAG_SHOW_MS = 20_000L           // nag stays for 20 s

/**
 * Shared state for the whole buddy system. On desktop one instance drives
 * three windows (cat, vent overlay, duck popup); on web a single window.
 */
class BuddyState {
    val screen = ScreenState()
    var tool by mutableStateOf(Tool.PUNCH)
    var venting by mutableStateOf(false)
    var duckVisible by mutableStateOf(false)
    var duckMsg by mutableStateOf(NAGS.first())
    var nagEpoch by mutableIntStateOf(0)
    private var lastPaint by mutableStateOf<Offset?>(null)

    fun act(p: Offset, tap: Boolean) {
        when (tool) {
            Tool.PUNCH -> if (tap) screen.punch(p)
            Tool.WATER -> screen.water(p, !tap)
            Tool.PAINT -> {
                val lp = lastPaint
                if (tap || lp == null || ScreenState.d(lp, p) > 14f) {
                    screen.paint(p)
                    lastPaint = p
                }
            }
            Tool.MOP -> if (screen.clean(p, 60f) > 0) screen.sparkleAt(p, 3)
        }
    }

    fun startVent() {
        if (duckVisible) { duckVisible = false; nagEpoch++ }
        venting = true
    }

    fun stopVent() { venting = false }

    fun dismissDuck() {
        duckVisible = false
        nagEpoch++
    }
}

/** Drives effect physics. Only one window per BuddyState should run this with active=true. */
@Composable
fun FrameLoop(state: BuddyState, active: Boolean = true) {
    if (!active) return
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) state.screen.update(((now - last) / 1e9f).coerceAtMost(0.05f), state.screen.area)
                last = now
            }
        }
    }
}

/** Schedules the duck: first nag after 2 min, then every 25 min, visible for 20 s. */
@Composable
fun NagTimer(state: BuddyState) {
    LaunchedEffect(state.nagEpoch) {
        delay(if (state.nagEpoch == 0) FIRST_NAG_MS else NAG_INTERVAL_MS)
        state.duckMsg = NAGS.random()
        state.duckVisible = true
    }
    LaunchedEffect(state.duckVisible) {
        if (state.duckVisible) {
            delay(NAG_SHOW_MS)
            state.dismissDuck()
        }
    }
}

/** The glass. [drawBackground]=false renders transparently — for the see-through overlay. */
@Composable
fun EffectsSurface(
    state: BuddyState,
    drawBackground: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier
            .onSizeChanged { state.screen.area = Size(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(state.tool) { detectTapGestures { p -> state.act(p, true) } }
            .pointerInput(state.tool) {
                detectDragGestures(
                    onDragStart = { p -> state.act(p, false) },
                    onDrag = { ch, _ ->
                        ch.consume()
                        state.act(ch.position, false)
                    },
                )
            }
    ) {
        if (drawBackground) drawRect(Brush.verticalGradient(listOf(Color(0xFFE9F1F7), Color(0xFFCFE0EE))))
        for (e in state.screen.effects) drawEffect(e)
    }
}

/** Compact floating HUD for the fullscreen vent overlay. */
@Composable
private fun MiniToolbar(
    state: BuddyState,
    emojiFont: FontFamily,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color(0xCCF7FAFD),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (t in Tool.entries) {
                val selected = t == state.tool
                Surface(
                    onClick = { state.tool = t },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) Color(0xFFD8E9FF) else Color.Transparent,
                ) {
                    Text(
                        emojiAnnotated(t.emoji, emojiFont),
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        fontSize = 18.sp,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            TextButton(onClick = { state.screen.cleanAll() }) {
                Text(emojiAnnotated("✨", emojiFont), fontSize = 16.sp)
            }
            TextButton(onClick = onDone) {
                Text(emojiAnnotated("✅ Done", emojiFont), fontSize = 13.sp)
            }
        }
    }
}

/** Fullscreen see-through vent mode content: glass everywhere, HUD on top, cat keeps you company. */
@Composable
fun OverlayContent(state: BuddyState, emojiFont: FontFamily, onDone: () -> Unit) {
    var cursor by remember { mutableStateOf<Offset?>(null) }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        cursor = e.changes.firstOrNull()?.position
                        if (e.type == PointerEventType.Exit) cursor = null
                    }
                }
            }
            .graphicsLayer {
                translationX = state.screen.shake.x
                translationY = state.screen.shake.y
            }
    ) {
        EffectsSurface(state, drawBackground = false, Modifier.fillMaxSize())
        Text(
            emojiAnnotated("punch anywhere on the glass  •  Esc to get back to work", emojiFont),
            Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            fontSize = 12.sp,
            color = Color(0x66000000),
        )
        Cat(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp))
        MiniToolbar(state, emojiFont, onDone, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
        // the tool emoji IS the cursor here (system arrow is hidden by the window)
        CarriedCursor(state.tool.emoji, emojiFont, cursor, centered = true, Modifier.fillMaxSize())
    }
}

/** The tool emoji follows the pointer — becomes the cursor when [centered]. */
@Composable
private fun CarriedCursor(
    emoji: String,
    emojiFont: FontFamily,
    pos: Offset?,
    centered: Boolean,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val layout = remember(emoji, emojiFont) {
        textMeasurer.measure(emojiAnnotated(emoji, emojiFont), TextStyle(fontSize = 26.sp))
    }
    Canvas(modifier) {
        if (pos != null) {
            val topLeft = if (centered) {
                Offset(pos.x - layout.size.width / 2f, pos.y - layout.size.height / 2f)
            } else {
                Offset(pos.x + 16f, pos.y + 12f)
            }
            drawText(layout, topLeft = topLeft)
        }
    }
}

/** Standalone windowed app — what the web (wasm) build runs. */
@Composable
fun App() {
    val state = remember { BuddyState() }
    val emojiFont = FontFamily(Font(Res.font.noto_color_emoji))
    FrameLoop(state)
    NagTimer(state)
    var cursor by remember { mutableStateOf<Offset?>(null) }

    Column(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        cursor = e.changes.firstOrNull()?.position
                        if (e.type == PointerEventType.Exit) cursor = null
                    }
                }
            }
            .graphicsLayer {
                translationX = state.screen.shake.x
                translationY = state.screen.shake.y
            }
    ) {
        Toolbar(state, emojiFont)
        Box(Modifier.fillMaxSize()) {
            EffectsSurface(state, drawBackground = true, Modifier.fillMaxSize())

            Text(
                emojiAnnotated("tip: 👊 punch  •  🧹 sapu to clean  •  💧 water  •  🎨 paint  •  pet the cat", emojiFont),
                Modifier.align(Alignment.BottomStart).padding(12.dp),
                fontSize = 12.sp,
                color = Color(0x66000000),
            )

            Cat(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp))

            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ReminderDuck(state.duckVisible, state.duckMsg, emojiFont) { state.dismissDuck() }
            }

            CarriedCursor(state.tool.emoji, emojiFont, cursor, centered = false, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Toolbar(state: BuddyState, emojiFont: FontFamily) {
    Surface(color = Color(0xFFF7FAFD), shadowElevation = 4.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (t in Tool.entries) {
                val selected = t == state.tool
                Surface(
                    onClick = { state.tool = t },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) Color(0xFFD8E9FF) else Color.Transparent,
                    border = if (selected) null else BorderStroke(1.dp, Color(0x22000000)),
                ) {
                    Column(
                        Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(emojiAnnotated(t.emoji, emojiFont), fontSize = 20.sp)
                        Text(t.label, fontSize = 10.sp, color = Color(0xFF445A6A))
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { state.screen.cleanAll() }) { Text(emojiAnnotated("✨ Clean all", emojiFont)) }
            Spacer(Modifier.weight(1f))
            Text(
                emojiAnnotated("double-click the cat to vent 😤", emojiFont),
                fontSize = 12.sp,
                color = Color(0xFF445A6A),
            )
        }
    }
}
