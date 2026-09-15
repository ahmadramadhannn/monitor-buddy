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
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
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

@Composable
fun App(alwaysOnTop: Boolean, onToggleTop: (Boolean) -> Unit) {
    val state = remember { ScreenState() }
    var tool by remember { mutableStateOf(Tool.PUNCH) }
    val lastPaint = remember { mutableStateOf<Offset?>(null) }
    val emojiFont = FontFamily(Font(Res.font.noto_color_emoji))

    var duckVisible by remember { mutableStateOf(false) }
    var duckMsg by remember { mutableStateOf(NAGS.first()) }
    var nagEpoch by remember { mutableIntStateOf(0) }

    // main frame loop
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) state.update(((now - last) / 1e9f).coerceAtMost(0.05f), state.area)
                last = now
            }
        }
    }

    // nag duck timer
    LaunchedEffect(nagEpoch) {
        delay(if (nagEpoch == 0) FIRST_NAG_MS else NAG_INTERVAL_MS)
        duckMsg = NAGS.random()
        duckVisible = true
    }
    LaunchedEffect(duckVisible) {
        if (duckVisible) {
            delay(NAG_SHOW_MS)
            duckVisible = false
            nagEpoch++
        }
    }

    val act: (Offset, Boolean) -> Unit = { p, tap ->
        when (tool) {
            Tool.PUNCH -> if (tap) state.punch(p)
            Tool.WATER -> state.water(p, !tap)
            Tool.PAINT -> {
                val lp = lastPaint.value
                if (tap || lp == null || ScreenState.d(lp, p) > 14f) {
                    state.paint(p)
                    lastPaint.value = p
                }
            }
            Tool.MOP -> if (state.clean(p, 60f) > 0) state.sparkleAt(p, 3)
        }
    }

    Column(
        Modifier.fillMaxSize()
            .graphicsLayer {
                translationX = state.shake.x
                translationY = state.shake.y
            }
    ) {
        Toolbar(tool, { tool = it }, { state.cleanAll() }, alwaysOnTop, onToggleTop, emojiFont)
        Box(Modifier.fillMaxSize()) {
            Canvas(
                Modifier.fillMaxSize()
                    .onSizeChanged { state.area = Size(it.width.toFloat(), it.height.toFloat()) }
                    .pointerInput(tool) { detectTapGestures { p -> act(p, true) } }
                    .pointerInput(tool) {
                        detectDragGestures(
                            onDragStart = { p -> act(p, false) },
                            onDrag = { ch, _ ->
                                ch.consume()
                                act(ch.position, false)
                            },
                        )
                    }
            ) {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFE9F1F7), Color(0xFFCFE0EE))))
                for (e in state.effects) drawEffect(e)
            }

            Text(
                emojiAnnotated("tip: 👊 punch  •  🧹 sapu to clean  •  💧 water  •  🎨 paint  •  pet the cat", emojiFont),
                Modifier.align(Alignment.BottomStart).padding(12.dp),
                fontSize = 12.sp,
                color = Color(0x66000000),
            )

            Cat(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp))

            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ReminderDuck(duckVisible, duckMsg, emojiFont) {
                    duckVisible = false
                    nagEpoch++
                }
            }
        }
    }
}

@Composable
private fun Toolbar(
    current: Tool,
    onTool: (Tool) -> Unit,
    onCleanAll: () -> Unit,
    alwaysOnTop: Boolean,
    onToggleTop: (Boolean) -> Unit,
    emojiFont: FontFamily,
) {
    Surface(color = Color(0xFFF7FAFD), shadowElevation = 4.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (t in Tool.entries) {
                val selected = t == current
                Surface(
                    onClick = { onTool(t) },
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
            TextButton(onClick = onCleanAll) { Text(emojiAnnotated("✨ Clean all", emojiFont)) }
            Spacer(Modifier.weight(1f))
            Checkbox(checked = alwaysOnTop, onCheckedChange = onToggleTop)
            Text("Always on top", fontSize = 12.sp)
        }
    }
}
