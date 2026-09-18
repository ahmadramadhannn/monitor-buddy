package com.monitorbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import monitor_buddy.composeapp.generated.resources.Res
import monitor_buddy.composeapp.generated.resources.noto_color_emoji
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.decodeToImageBitmap

fun main() = application {
    val state = remember { BuddyState() }
    val emojiFont = FontFamily(Font(Res.font.noto_color_emoji))
    val quit: () -> Unit = { exitApplication() }

    // ── System tray: quick vent toggle + quit ──────────────────────────────
    if (java.awt.SystemTray.isSupported()) {
        Tray(
            icon = rememberCatTrayIcon(),
            tooltip = "MonitorBuddy",
            menu = {
                Item("😤 Vent — punch the screen") { state.startVent() }
                Item("✅ Done venting") { state.stopVent() }
                Separator()
                Item("Quit") { quit() }
            },
        )
    }

    // ── Vent overlay: transparent fullscreen glass over the whole screen ───
    if (state.venting) {
        Window(
            onCloseRequest = { state.stopVent() },
            state = rememberWindowState(placement = WindowPlacement.Fullscreen),
            undecorated = true,
            transparent = true,
            resizable = false,
            alwaysOnTop = true,
            onKeyEvent = { e ->
                if (e.key == Key.Escape) { state.stopVent(); true } else false
            },
        ) {
            // hide the system arrow — the tool emoji becomes the cursor
            LaunchedEffect(Unit) {
                val blank = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
                window.setCursor(Toolkit.getDefaultToolkit().createCustomCursor(blank, Point(0, 0), "blank"))
            }
            OverlayContent(state, emojiFont) { state.stopVent() }
        }
    }

    // ── Duck popup: nags you back to work, never steals keyboard focus ─────
    Window(
        onCloseRequest = { state.dismissDuck() },
        visible = state.duckVisible,
        state = rememberWindowState(width = 460.dp, height = 260.dp, position = WindowPosition.Aligned(Alignment.TopCenter)),
        undecorated = true,
        transparent = true,
        resizable = false,
        focusable = false,
        alwaysOnTop = true,
    ) {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { state.dismissDuck() } },
            contentAlignment = Alignment.TopCenter,
        ) {
            ReminderDuck(state.duckVisible, state.duckMsg, emojiFont) { state.dismissDuck() }
        }
    }

    // ── The buddy: cat + tool chips living on your actual desktop ──────────
    Window(
        onCloseRequest = quit,
        title = "MonitorBuddy",
        visible = !state.venting,
        state = rememberWindowState(width = 250.dp, height = 340.dp, position = WindowPosition.Aligned(Alignment.BottomEnd)),
        undecorated = true,
        transparent = true,
        resizable = false,
        focusable = false,
        alwaysOnTop = true,
    ) {
        val win = window
        var grab by remember { mutableStateOf<Point?>(null) }

        // screen-coordinate deltas: moving the window can't cancel the drag
        fun moveWindowToPointer() {
            val cur = java.awt.MouseInfo.getPointerInfo()?.location
            val g = grab
            if (cur != null && g != null) {
                win.setLocation(win.x + (cur.x - g.x), win.y + (cur.y - g.y))
                grab = cur
            }
        }

        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { grab = java.awt.MouseInfo.getPointerInfo()?.location },
                        onDragEnd = { grab = null },
                        onDragCancel = { grab = null },
                    ) { ch, _ ->
                        ch.consume()
                        moveWindowToPointer()
                    }
                }
        ) {
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                // tools right on the buddy — pick one and vent mode opens with it
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (t in Tool.entries) {
                        MiniChip(emojiFont, t.emoji, null) {
                            state.tool = t
                            state.startVent()
                        }
                    }
                }
                MiniChip(emojiFont, "✕", null) { quit() }
            }
            Cat(
                Modifier.align(Alignment.BottomCenter),
                onVentRequest = { state.startVent() },
                onDragStart = { grab = java.awt.MouseInfo.getPointerInfo()?.location },
                onDragDelta = { moveWindowToPointer() },
            )
        }
    }
}

@Composable
private fun MiniChip(
    emojiFont: FontFamily,
    emoji: String,
    label: String?,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = Color(0x66FFFFFF),
        border = BorderStroke(1.dp, Color(0x33000000)),
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(emojiAnnotated(emoji, emojiFont), fontSize = 13.sp)
            if (label != null) Text(label, fontSize = 11.sp, color = Color(0xFF445A6A))
        }
    }
}

/** Tiny cat face drawn programmatically — tray icon without shipping an asset. */
@Composable
private fun rememberCatTrayIcon(): Painter = remember {
    val img = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
    val g = img.createGraphics()
    g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
    g.color = java.awt.Color(0xF5A623)
    // ears
    g.fillPolygon(intArrayOf(8, 12, 18), intArrayOf(12, 2, 9), 3)
    g.fillPolygon(intArrayOf(24, 20, 14), intArrayOf(12, 2, 9), 3)
    // head
    g.fillOval(7, 8, 18, 17)
    // eyes + nose
    g.color = java.awt.Color(0x2B2B2B)
    g.fillOval(12, 14, 3, 3)
    g.fillOval(19, 14, 3, 3)
    g.color = java.awt.Color(0xF48FB1)
    g.fillOval(15, 19, 2, 2)
    g.dispose()
    val png = java.io.ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
    BitmapPainter(png.decodeToImageBitmap())
}
