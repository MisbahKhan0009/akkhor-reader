package dev.akkhor.reader.data.covers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils

/**
 * The cover of a book that has none (docs/design/design-answers.md): one
 * of six inks, the title in the phone's serif in its own script, a short
 * rule, the author, the format, and a thin frame. Drawn off the main
 * thread, once, at the size of the other covers.
 */
object PlaceholderCover {
    private const val W = Covers.WIDTH.toFloat()
    private const val H = Covers.HEIGHT.toFloat()
    private const val TEXT = 0xFFF3EEE4.toInt()
    private const val SIDE = W * 0.1f
    private const val RULE = H * 0.62f
    private const val FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG

    private val serif: Typeface by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(Typeface.SERIF, 600, false) else Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }

    /**
     * [card] is for a Library card, whose label under the author names the
     * format already and whose corners are rounder.
     */
    fun draw(title: String, author: String?, format: String, card: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(Covers.WIDTH, Covers.HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(CoverTint.fromTitle(title))

        val inset = W * 0.05f
        // On a card the frame follows its 22 dp corners.
        val round = W * if (card) 0.082f else 0.01f
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = faded(0.22f)
        }
        canvas.drawRoundRect(inset, inset, W - inset, H - inset, round, round, line)

        val indic = title.any { it in '\u0900'..'\u09FF' }
        val top = H * 0.16f
        val size = whole(title, W * if (indic) 0.13f else 0.125f)
        // Four lines, or as many as end above the rule.
        val name = (4 downTo 1).asSequence()
            .map { layout(title, size, if (indic) 1.45f else 1.2f, 1f, it) }
            .first { it.lineCount == 1 || top + it.height < RULE - H * 0.02f }
        canvas.place(name, top)

        canvas.drawRect(SIDE, RULE, SIDE + W * 0.14f, RULE + 3f, Paint().apply { color = TEXT })
        if (!author.isNullOrBlank()) canvas.place(layout(author, W * 0.064f, 1.35f, 0.86f, if (card) 1 else 2), RULE + H * 0.03f)
        if (!card) {
            val small = layout(format.uppercase(), W * 0.055f, 1.2f, 0.86f, 1, spacing = 0.08f)
            canvas.place(small, H - inset - W * 0.05f - small.height)
        }
        return bitmap
    }

    /** [size], or as much smaller, down to two thirds, as keeps the longest word on one line. */
    private fun whole(title: String, size: Float): Float {
        // Measured again at every size: a phone may round the letters' widths, so they do not shrink evenly.
        val paint = TextPaint(FLAGS).apply { typeface = serif }
        val words = title.split(' ')
        var s = size
        while (s > size * 0.67f) {
            paint.textSize = s
            if (words.all { paint.measureText(it) <= (W - 2 * SIDE) * 0.98f }) break
            s *= 0.97f
        }
        return s
    }

    private fun faded(alpha: Float): Int = (TEXT and 0xFFFFFF) or ((alpha * 255).toInt() shl 24)

    private fun layout(text: String, size: Float, lineHeight: Float, alpha: Float, lines: Int, spacing: Float = 0f): StaticLayout {
        val paint = TextPaint(FLAGS).apply {
            typeface = serif
            textSize = size
            color = faded(alpha)
            letterSpacing = spacing
        }
        val own = paint.fontMetrics.let { it.descent - it.ascent }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, (W - 2 * SIDE).toInt())
            .setLineSpacing(size * lineHeight - own, 1f)
            .setIncludePad(false)
            .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }

    private fun Canvas.place(text: StaticLayout, y: Float) {
        save()
        translate(SIDE, y)
        text.draw(this)
        restore()
    }
}
