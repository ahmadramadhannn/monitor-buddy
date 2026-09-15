package com.monitorbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

val WATER_BLUE = Color(0xCC5FB8E8)
val WET_BLUE = Color(0xFF9CC8E8)
val PAINT_COLORS = listOf(
    Color(0xFFE53935), Color(0xFF8E24AA), Color(0xFF1E88E5),
    Color(0xFFFDD835), Color(0xFF43A047), Color(0xFFFB8C00),
)

/** Anything that lives on the glass. Add new "things" by implementing this. */
sealed interface Effect {
    var dead: Boolean
    fun update(dt: Float, size: Size) {}
}

/** Radial glass cracks from a punch. */
class Crack(val origin: Offset, val branches: List<List<Offset>>) : Effect {
    override var dead = false
}

class Droplet(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    val r: Float, val color: Color,
) : Effect {
    override var dead = false
    var landed = false
    override fun update(dt: Float, size: Size) {
        vy += 1500f * dt
        x += vx * dt
        y += vy * dt
        if (y >= size.height - r) landed = true
        if (landed || x < -60f || x > size.width + 60f) dead = true
    }
}

class WetSpot(var x: Float, var y: Float, val r: Float, val color: Color = WET_BLUE) : Effect {
    var alpha = 0.35f
    override var dead = false
    override fun update(dt: Float, size: Size) {
        alpha -= 0.03f * dt
        if (alpha <= 0f) dead = true
    }
}

class PaintSplat(var x: Float, var y: Float, val r: Float, val color: Color, val blobs: List<Offset>) : Effect {
    override var dead = false
}

class Sparkle(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float) : Effect {
    override var dead = false
    val max = life
    override fun update(dt: Float, size: Size) {
        x += vx * dt
        y += vy * dt
        vx *= 0.96f
        vy *= 0.96f
        life -= dt
        if (life <= 0f) dead = true
    }
}

class ScreenState {
    val effects = mutableStateListOf<Effect>()
    var area by mutableStateOf(Size(960f, 560f))
    var shake by mutableStateOf(Offset.Zero)
    private var shakeT = 0f

    fun update(dt: Float, size: Size) {
        for (e in effects) e.update(dt, size)
        var i = 0
        while (i < effects.size) {
            val e = effects[i]
            if (e.dead) {
                if (e is Droplet && e.landed) {
                    effects += WetSpot(e.x, size.height - 3f, e.r * 2.4f, e.color.copy(alpha = 0.30f))
                }
                effects.removeAt(i)
            } else i++
        }
        if (shakeT > 0f) {
            shakeT -= dt
            val m = 12f * (shakeT / 0.3f)
            shake = Offset(Random.nextFloat() * m - m / 2f, Random.nextFloat() * m - m / 2f)
        } else shake = Offset.Zero
    }

    fun punch(pos: Offset) {
        effects += makeCrack(pos)
        shakeT = 0.3f
        repeat(7) {
            effects += Sparkle(pos.x, pos.y, Random.nextFloat() * 260f - 130f, Random.nextFloat() * 260f - 130f, 0.4f)
        }
    }

    fun sparkleAt(pos: Offset, n: Int) {
        repeat(n) {
            effects += Sparkle(pos.x, pos.y, Random.nextFloat() * 160f - 80f, Random.nextFloat() * 160f - 80f, 0.5f)
        }
    }

    fun water(pos: Offset, dragging: Boolean) {
        val n = if (dragging) 2 else 8
        repeat(n) {
            effects += Droplet(
                pos.x, pos.y,
                Random.nextFloat() * 150f - 75f,
                Random.nextFloat() * 160f - 160f,
                Random.nextFloat() * 2.5f + 2f,
                WATER_BLUE,
            )
        }
    }

    fun paint(pos: Offset) {
        val c = PAINT_COLORS.random()
        val r = Random.nextFloat() * 7f + 9f
        val blobs = List(Random.nextInt(3, 7)) {
            val a = Random.nextFloat() * 2f * PI.toFloat()
            val d = r * (0.5f + Random.nextFloat())
            Offset(cos(a) * d, sin(a) * d)
        }
        effects += PaintSplat(pos.x, pos.y, r, c, blobs)
        if (Random.nextFloat() < 0.5f) {
            effects += Droplet(pos.x, pos.y + r, 0f, 30f, 2.5f, c)
        }
    }

    /** Mop: remove everything near [pos]. Returns how much got cleaned. */
    fun clean(pos: Offset, radius: Float): Int {
        var n = 0
        var i = 0
        while (i < effects.size) {
            val e = effects[i]
            val hit = when (e) {
                is WetSpot -> d(pos, Offset(e.x, e.y)) < radius + e.r
                is PaintSplat -> d(pos, Offset(e.x, e.y)) < radius + e.r
                is Droplet -> d(pos, Offset(e.x, e.y)) < radius + e.r
                is Crack -> d(pos, e.origin) < radius + 40f
                is Sparkle -> false
            }
            if (hit) {
                effects.removeAt(i); n++
            } else i++
        }
        return n
    }

    fun cleanAll() {
        effects.clear()
        repeat(24) {
            effects += Sparkle(
                Random.nextFloat() * area.width,
                Random.nextFloat() * area.height * 0.7f,
                Random.nextFloat() * 60f - 30f,
                Random.nextFloat() * 120f + 40f,
                0.8f,
            )
        }
    }

    private fun makeCrack(origin: Offset): Crack {
        val n = Random.nextInt(5, 9)
        val branches = mutableListOf<List<Offset>>()
        repeat(n) { i ->
            var angle = 2f * PI.toFloat() * i / n + Random.nextFloat() * 0.5f
            var x = origin.x
            var y = origin.y
            val pts = mutableListOf(origin)
            repeat(Random.nextInt(3, 7)) {
                angle += Random.nextFloat() - 0.5f
                val len = Random.nextFloat() * 18f + 12f
                x += cos(angle) * len
                y += sin(angle) * len
                pts += Offset(x, y)
            }
            branches += pts
        }
        return Crack(origin, branches)
    }

    companion object {
        fun d(a: Offset, b: Offset) = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()
    }
}

fun DrawScope.drawEffect(e: Effect) {
    when (e) {
        is Crack -> {
            for (b in e.branches) {
                for (i in 0 until b.size - 1) {
                    val w = 3.2f * (1f - i.toFloat() / b.size) + 0.6f
                    drawLine(Color(0xD0101418), b[i], b[i + 1], w)
                    drawLine(Color(0x30FFFFFF), b[i] + Offset(1.5f, 1.5f), b[i + 1] + Offset(1.5f, 1.5f), w * 0.5f)
                }
            }
            drawCircle(Color(0xD0101418), 5f, e.origin)
        }
        is Droplet -> {
            drawCircle(e.color, e.r, Offset(e.x, e.y))
            drawCircle(Color(0x90FFFFFF), e.r * 0.35f, Offset(e.x - e.r * 0.3f, e.y - e.r * 0.35f))
        }
        is WetSpot -> drawCircle(e.color.copy(alpha = e.alpha), e.r, Offset(e.x, e.y))
        is PaintSplat -> {
            val o = Offset(e.x, e.y)
            drawCircle(e.color, e.r, o)
            for (b in e.blobs) drawCircle(e.color, e.r * 0.45f, o + b)
        }
        is Sparkle -> {
            val a = (e.life / e.max).coerceIn(0f, 1f)
            val col = Color(0xFFFFD54F).copy(alpha = a)
            val s = 3f + 4f * a
            drawLine(col, Offset(e.x - s, e.y), Offset(e.x + s, e.y), 2f)
            drawLine(col, Offset(e.x, e.y - s), Offset(e.x, e.y + s), 2f)
        }
    }
}
