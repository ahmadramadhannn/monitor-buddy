package com.monitorbuddy

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import monitor_buddy.composeapp.generated.resources.Res
import monitor_buddy.composeapp.generated.resources.noto_color_emoji
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas as SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font as SkiaFont
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.TextLine

fun main() = application {
    val state = remember { BuddyState() }
    val emojiFont = FontFamily(Font(Res.font.noto_color_emoji))
    val quit: () -> Unit = { exitApplication() }

    // ── System tray: rage toggle, clean-up, quit ───────────────────────────
    if (java.awt.SystemTray.isSupported()) {
        Tray(
            icon = rememberCatTrayIcon(),
            tooltip = "MonitorBuddy",
            menu = {
                Item("😤 Punch anywhere") { state.startRage() }
                Item("✅ Done — back to normal") { state.stopRage() }
                Item("✨ Clean everything") { state.screen.cleanAll() }
                Separator()
                Item("Quit") { quit() }
            },
        )
    }

    // ── ONE window: a fullscreen transparent layer painted onto the screen ─
    // Its input is SHAPED to the interactive rects (cat, dock, duck, marks),
    // so clicks everywhere else fall straight through to the desktop below.
    // No vent mode, no separate canvas — the app lives inside the screen.
    //
    // Geometry: WindowPlacement.Maximized is UNRELIABLE on X11 WMs (xfwm4
    // refuses to maximize an undecorated, non-resizable, non-focusable window
    // — it just floats at its default size, clipping everything). So we size
    // the window to the EXACT monitor bounds via AWT ourselves — panels
    // included, no WM workarea semantics involved.
    val screenBounds = remember {
        try {
            GraphicsEnvironment.getLocalGraphicsEnvironment()
                .defaultScreenDevice.defaultConfiguration.bounds
        } catch (_: Throwable) {
            java.awt.Rectangle(0, 0, 1280, 720)
        }
    }
    val awtScale = remember {
        try {
            GraphicsEnvironment.getLocalGraphicsEnvironment()
                .defaultScreenDevice.defaultConfiguration
                .defaultTransform.scaleX.toFloat().takeIf { it >= 0.5f } ?: 1f
        } catch (_: Throwable) {
            1f
        }
    }
    Window(
        onCloseRequest = quit,
        title = "MonitorBuddy",
        state = rememberWindowState(
            position = WindowPosition.Absolute(
                (screenBounds.x / awtScale).dp,
                (screenBounds.y / awtScale).dp,
            ),
            size = DpSize(
                (screenBounds.width / awtScale).dp,
                (screenBounds.height / awtScale).dp,
            ),
        ),
        undecorated = true,
        transparent = true,
        resizable = false,
        focusable = false,
        alwaysOnTop = true,
    ) {
        val win = window
        val shaping = remember { mutableStateOf(true) }

        // Authority over geometry + translucency:
        //  - exact monitor bounds in raw pixels (dp↔px conversions above are
        //    only the first guess; this corrects any scaling mismatch),
        //  - the documented AWT per-pixel-translucency recipe: the window
        //    background MUST be a fully transparent color, otherwise some
        //    platforms paint an opaque veil behind our effects.
        LaunchedEffect(Unit) {
            win.background = java.awt.Color(0, 0, 0, 0)
            win.setLocation(screenBounds.x, screenBounds.y)
            win.setSize(screenBounds.width, screenBounds.height)
            win.toFront()
        }

        // Apply the input shape whenever the clickable set changes. Rects are
        // in Compose px; scale them to AWT px so HiDPI display scaling can
        // never desync the shape from what is actually drawn.
        LaunchedEffect(state) {
            snapshotFlow {
                ShapeKey(
                    state.shapeVersion,
                    state.screen.interactiveVersion,
                    state.duckVisible,
                    state.rage,
                    state.sized,
                )
            }.collect {
                if (win.width <= 1 || win.height <= 1) return@collect
                val area = state.screen.area
                val sx = if (area.width > 1f) win.width.toFloat() / area.width else 1f
                val sy = if (area.height > 1f) win.height.toFloat() / area.height else 1f
                val rects = state.shapeRects().map { r ->
                    Rect(r.left * sx, r.top * sy, r.right * sx, r.bottom * sy)
                }
                applyShape(win, rects, shaping)
            }
        }

        // The tool emoji IS the cursor (rendered with the bundled emoji font).
        LaunchedEffect(state.tool) {
            cursorForTool(state.tool)?.let { win.cursor = it }
        }

        ScreenScene(state, emojiFont, drawBackground = false, carriedCursor = false, onQuit = quit)
    }
}

private data class ShapeKey(
    val shape: Int,
    val marks: Int,
    val duck: Boolean,
    val rage: Boolean,
    val sized: Boolean,
)

/**
 * Clips BOTH rendering and input to [rects]. Clicks outside the shape go to
 * whatever window sits below (i.e. your desktop apps). If the platform does
 * not support shaping we degrade to a compact corner window so the desktop
 * stays usable and the buddy still works.
 */
private fun applyShape(win: java.awt.Window, rects: List<Rect>, shaping: MutableState<Boolean>) {
    if (!shaping.value) return
    try {
        val area = java.awt.geom.Area()
        for (r in rects) {
            area.add(
                java.awt.geom.Area(
                    java.awt.Rectangle(
                        r.left.roundToInt(),
                        r.top.roundToInt(),
                        r.width.roundToInt().coerceAtLeast(2),
                        r.height.roundToInt().coerceAtLeast(2),
                    ),
                ),
            )
        }
        win.shape = if (area.isEmpty) null else area
    } catch (t: Throwable) {
        shaping.value = false
        try {
            win.shape = null
        } catch (_: Throwable) {}
        try {
            val b = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .defaultScreenDevice.defaultConfiguration.bounds
            (win as? java.awt.Frame)?.extendedState = java.awt.Frame.NORMAL
            win.setBounds(b.x + b.width - 310, b.y + b.height - 440, 300, 430)
        } catch (_: Throwable) {}
    }
}

// ── custom cursors: the tool emoji rendered with the bundled Noto Color Emoji ──

private val cursorCache = HashMap<String, java.awt.Cursor>()

private suspend fun cursorForTool(tool: Tool): java.awt.Cursor? {
    cursorCache[tool.emoji]?.let { return it }
    val img = renderEmojiImage(tool.emoji) ?: return null
    val cursor = Toolkit.getDefaultToolkit().createCustomCursor(img, Point(16, 16), "mb-${tool.name}")
    cursorCache[tool.emoji] = cursor
    return cursor
}

/** Renders an emoji to a 48x48 ARGB image via skia (same font the app paints with). */
private suspend fun renderEmojiImage(emoji: String): java.awt.Image? = try {
    val bytes = Res.readBytes("font/noto_color_emoji.ttf")
    val f = java.io.File.createTempFile("mb-emoji", ".ttf")
    f.writeBytes(bytes)
    f.deleteOnExit()
    val typeface = FontMgr.default.makeFromFile(f.absolutePath, 0) ?: return null
    val font = SkiaFont(typeface, 40f)
    val line = TextLine.make(emoji, font)
    val bmp = Bitmap()
    bmp.allocN32Pixels(48, 48, false)
    bmp.erase(0)
    val canvas = SkiaCanvas(bmp)
    canvas.drawTextLine(line, (48f - line.width) / 2f, (48f - line.height) / 2f - line.ascent, Paint())
    val png = Image.makeFromBitmap(bmp).encodeToData(EncodedImageFormat.PNG, 100)?.bytes ?: return null
    ImageIO.read(java.io.ByteArrayInputStream(png))
} catch (t: Throwable) {
    null
}

/** Tiny cat face drawn programmatically — tray icon without shipping an asset. */
@androidx.compose.runtime.Composable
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
