package com.monitorbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.time.TimeSource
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

/** Monotonic milliseconds since boot — works on JVM and wasmJs. */
private val BOOT = TimeSource.Monotonic.markNow()
internal fun nowMs(): Long = BOOT.elapsedNow().inWholeMilliseconds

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
 * Shared state for the whole buddy system. Everything lives on ONE surface:
 * the cat, its toolbox dock, the nag duck and the marks (cracks/paint) are all
 * painted directly onto the screen. There is no "vent mode" any more —
 * punching spreads cracks wherever they already are, and rage mode (😤)
 * makes the whole screen catch punches at once.
 */
class BuddyState {
    val screen = ScreenState()
    var tool by mutableStateOf(Tool.PUNCH)
    var rage by mutableStateOf(false)
    var rageFlashAt by mutableStateOf(-1e9f)  // seconds, compared against [clock]
    var clock by mutableStateOf(0f)           // seconds; only advances while animating

    var catPos by mutableStateOf(Offset(240f, 320f))  // px, top-left of the cat visual
    var density by mutableStateOf(1f)
    var dockChips by mutableStateOf(6)
    var sized by mutableStateOf(false)

    /** Bumped whenever the cat/window/dock layout changes (drives the input shape). */
    var shapeVersion by mutableIntStateOf(0)

    var duckVisible by mutableStateOf(false)
    var duckMsg by mutableStateOf(NAGS.first())
    var nagEpoch by mutableIntStateOf(0)
    private var lastPaint by mutableStateOf<Offset?>(null)

    val catW get() = 150f * density
    val catH get() = 160f * density
    val chipPx get() = 44f * density
    val dockH get() = dockChips * (chipPx + 9f * density) + 6f * density

    fun onWindowSize(px: IntSize, density: Float) {
        this.density = density
        screen.area = Size(px.width.toFloat(), px.height.toFloat())
        if (!sized) {
            sized = true
            catPos = Offset(
                px.width - catW - 24f * density,
                px.height - catH - 20f * density,
            )
        }
        clampCat()
        shapeVersion++
    }

    private fun clampCat() {
        val w = screen.area.width
        val h = screen.area.height
        if (w <= 0f || h <= 0f) return
        catPos = Offset(
            catPos.x.coerceIn(8f, (w - catW - 8f).coerceAtLeast(8f)),
            catPos.y.coerceIn(8f, (h - catH - 8f).coerceAtLeast(8f)),
        )
    }

    fun moveCat(delta: Offset) {
        catPos += delta
        clampCat()
        shapeVersion++
    }

    fun toggleRage() {
        if (rage) stopRage() else startRage()
    }

    fun startRage() {
        rage = true
        rageFlashAt = clock
    }

    fun stopRage() {
        rage = false
    }

    /** The cat smashes the glass around itself. */
    fun catPunch() {
        val rnd = kotlin.random.Random
        repeat(2) {
            val d = Offset(rnd.nextFloat() * 130f - 65f, rnd.nextFloat() * 110f - 40f)
            screen.punch(catPos + Offset(catW / 2f, catH / 2f) + d)
        }
    }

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

    fun dismissDuck() {
        duckVisible = false
        nagEpoch++
    }

    /** True while anything is animating — lets the frame loop idle at zero cost. */
    fun needsFrames(): Boolean =
        screen.hasTransient() || clock - rageFlashAt in 0f..1.9f

    /**
     * The regions of the screen that should catch the mouse. Everything else
     * is click-through (the desktop below stays fully usable). In rage mode
     * the entire screen catches punches.
     */
    fun shapeRects(): List<Rect> {
        val w = screen.area.width
        val h = screen.area.height
        if (w <= 1f || h <= 1f) return emptyList()
        if (rage) return listOf(Rect(0f, 0f, w, h))
        val out = ArrayList<Rect>(8)
        out += screen.interactiveBounds()                       // cracks + paint marks
        out += Rect(                                            // cat + speech bubble headroom
            catPos.x - 10f, catPos.y - 56f * density,
            catW + 20f, catH + 66f * density,
        )
        val dockX = (catPos.x - chipPx - 14f * density).coerceAtLeast(6f)
        val dockY = (catPos.y + catH - dockH).coerceAtLeast(6f)
        out += Rect(dockX - 8f, dockY - 8f, chipPx + 16f, dockH + 16f)   // toolbox dock
        if (duckVisible) {                                      // nag duck, top-center
            val dw = minOf(560f, w)
            out += Rect((w - dw) / 2f, 4f, dw, 250f)
        }
        return out
    }
}

/** Drives effect physics. Only one scene per BuddyState should run this with active=true. */
@Composable
fun FrameLoop(state: BuddyState, active: Boolean = true) {
    if (!active) return
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            if (state.needsFrames()) {
                withFrameNanos { now ->
                    val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                    last = now
                    state.clock = now / 1e9f
                    state.screen.update(dt, state.screen.area)
                }
            } else {
                last = 0L
                delay(160)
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

/**
 * The whole app, painted onto one surface. On desktop this fills a transparent
 * always-on-top window whose input is shaped to the interactive rects, so it
 * truly lives inside the screen. On web it fills the browser canvas.
 */
@Composable
fun ScreenScene(
    state: BuddyState,
    emojiFont: FontFamily,
    drawBackground: Boolean,
    carriedCursor: Boolean,
    onQuit: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    var cursorPos by remember { mutableStateOf<Offset?>(null) }
    remember(onQuit != null) { state.dockChips = if (onQuit != null) 7 else 6; Unit }

    Box(
        modifier.fillMaxSize()
            .onSizeChanged { state.onWindowSize(it, density) }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        cursorPos = e.changes.firstOrNull()?.position
                        if (e.type == PointerEventType.Exit) cursorPos = null
                    }
                }
            }
            .graphicsLayer {
                translationX = state.screen.shake.x
                translationY = state.screen.shake.y
            }
    ) {
        // ── glass + marks + rage flash ──
        Canvas(
            Modifier.fillMaxSize()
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
            if (drawBackground) {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFE9F1F7), Color(0xFFCFE0EE))))
            }
            for (e in state.screen.effects) drawEffect(e)
            val f = state.clock - state.rageFlashAt
            if (state.rage && f in 0f..1.8f) {
                val a = ((1.8f - f) / 1.8f).coerceIn(0f, 1f) * 0.22f
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color(0x00FF5252), Color(0x88FF5252)),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = max(size.width, size.height) * 0.75f,
                    ),
                    alpha = a,
                )
            }
        }

        // ── the nag duck ──
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            ReminderDuck(state.duckVisible, state.duckMsg, emojiFont) { state.dismissDuck() }
        }

        // ── the buddy cat ──
        Cat(
            posPx = state.catPos,
            onTap = { state.catPunch() },
            onDoubleTap = { state.toggleRage() },
            onDrag = { state.moveCat(it) },
            modifier = Modifier.align(Alignment.TopStart),
        )

        // ── the toolbox dock, docked to the cat ──
        Dock(
            state, emojiFont, onQuit,
            Modifier
                .align(Alignment.TopStart)
                .offset {
                    IntOffset(
                        (state.catPos.x - state.chipPx - 14f * state.density).roundToInt(),
                        (state.catPos.y + state.catH - state.dockH)
                            .roundToInt()
                            .coerceAtLeast((6f * state.density).roundToInt()),
                    )
                },
        )

        // ── rage exit chip ──
        if (state.rage) {
            Surface(
                onClick = { state.stopRage() },
                shape = RoundedCornerShape(12.dp),
                color = Color(0xE6FFFFFF),
                shadowElevation = 4.dp,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
            ) {
                Text(
                    emojiAnnotated("✅ done", emojiFont),
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    fontSize = 13.sp,
                )
            }
        }

        if (drawBackground) {
            Text(
                emojiAnnotated("tip: 👊 punch  •  🧹 sapu  •  💧 water  •  🎨 paint  •  tap the cat 😼", emojiFont),
                Modifier.align(Alignment.BottomStart).padding(10.dp),
                fontSize = 12.sp,
                color = Color(0x66000000),
            )
        }

        if (carriedCursor) {
            CarriedCursor(state.tool.emoji, emojiFont, cursorPos, centered = false, Modifier.fillMaxSize())
        }
    }
}

/** Vertical toolbox docked next to the cat — tools work in every state, no modes. */
@Composable
private fun Dock(
    state: BuddyState,
    emojiFont: FontFamily,
    onQuit: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        for (t in Tool.entries) {
            DockChip(emojiFont, t.emoji, t == state.tool) { state.tool = t }
        }
        DockChip(emojiFont, "✨", false) { state.screen.cleanAll() }
        DockChip(emojiFont, if (state.rage) "✅" else "😤", state.rage) { state.toggleRage() }
        if (onQuit != null) DockChip(emojiFont, "✕", false) { onQuit() }
    }
}

@Composable
private fun DockChip(
    emojiFont: FontFamily,
    emoji: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) Color(0xCCFFFFFF) else Color(0x40FFFFFF),
        border = BorderStroke(1.dp, if (selected) Color(0x55000000) else Color(0x22000000)),
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Text(emojiAnnotated(emoji, emojiFont), fontSize = 20.sp)
        }
    }
}

/** The tool emoji follows the pointer — the software cursor used on the web. */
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
    ScreenScene(
        state, emojiFont,
        drawBackground = true,
        carriedCursor = true,
        modifier = Modifier.fillMaxSize(),
    )
}
