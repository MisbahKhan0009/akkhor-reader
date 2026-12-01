package dev.akkhor.reader.data.covers

import kotlin.math.pow

/**
 * Cover tints (docs/phases/A2.md, "Covers"), free of Android so they run
 * in JVM tests. Colours are ARGB ints.
 */
object CoverTint {
    /** White text needs at least this contrast on the tint (WCAG AA). */
    const val MIN_CONTRAST = 4.5

    /**
     * The average colour of the lower third of a [width] x [height] image
     * in [pixels] (row by row), darkened until white text reads on it.
     */
    fun fromPixels(pixels: IntArray, width: Int, height: Int): Int {
        require(width > 0 && height > 0 && pixels.size >= width * height) { "pixels do not match the size" }
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0L
        val top = height * 2 / 3
        // Every second pixel each way is plenty for an average.
        for (y in top until height step 2) {
            val row = y * width
            for (x in 0 until width step 2) {
                val c = pixels[row + x]
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
                n++
            }
        }
        if (n == 0L) return readable(0xFF333333.toInt())
        return readable(argb((r / n).toInt(), (g / n).toInt(), (b / n).toInt()))
    }

    /** A tint for a book without a cover, from a hash of its title: the same title, the same tint. */
    fun fromTitle(title: String): Int {
        var h = 0x811C9DC5.toInt()
        for (ch in title) {
            h = h xor ch.code
            h *= 0x01000193
        }
        val hue = ((h ushr 8) % 360).toFloat()
        return readable(hsl(hue, 0.42f, 0.38f))
    }

    /** [color] darkened in small steps until white text has [MIN_CONTRAST] on it. */
    fun readable(color: Int): Int {
        var r = (color shr 16) and 0xFF
        var g = (color shr 8) and 0xFF
        var b = color and 0xFF
        var c = argb(r, g, b)
        var guard = 0
        while (contrastWithWhite(c) < MIN_CONTRAST && guard++ < 64) {
            r = (r * 0.92).toInt()
            g = (g * 0.92).toInt()
            b = (b * 0.92).toInt()
            c = argb(r, g, b)
        }
        return c
    }

    fun contrastWithWhite(color: Int): Double = 1.05 / (luminance(color) + 0.05)

    fun luminance(color: Int): Double {
        fun ch(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch((color shr 16) and 0xFF) + 0.7152 * ch((color shr 8) and 0xFF) + 0.0722 * ch(color and 0xFF)
    }

    private fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private fun hsl(h: Float, s: Float, l: Float): Int {
        val c = (1 - kotlin.math.abs(2 * l - 1)) * s
        val x = c * (1 - kotlin.math.abs((h / 60f) % 2 - 1))
        val m = l - c / 2
        val (r, g, b) = when {
            h < 60 -> Triple(c, x, 0f)
            h < 120 -> Triple(x, c, 0f)
            h < 180 -> Triple(0f, c, x)
            h < 240 -> Triple(0f, x, c)
            h < 300 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return argb(((r + m) * 255).toInt(), ((g + m) * 255).toInt(), ((b + m) * 255).toInt())
    }
}
