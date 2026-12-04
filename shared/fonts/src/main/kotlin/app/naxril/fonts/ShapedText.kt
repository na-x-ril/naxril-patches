// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.fonts

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.text.TextRunShaper
import kotlin.math.abs

/**
 * Tells a text font from an icon font on Android 12 and newer, where the platform can name the
 * font that actually shaped a glyph. Kept apart so Android 11 and older never load the classes.
 */
internal object ShapedText {
    fun isText(typeface: Typeface, dataDir: String): Boolean {
        val paint = Paint().apply {
            this.typeface = typeface
            textSize = PROBE_SIZE
        }
        val glyphs = TextRunShaper.shapeTextRun("a", 0, 1, 0, 1, 0f, 0f, false, paint)
        if (glyphs.glyphCount() != 1) return false
        val font = glyphs.getFont(0)
        // Fonts the app downloads into its storage style content, such as the text creators put on videos.
        if (font.file?.canonicalPath?.startsWith(dataDir) == true) return false
        // A font without Latin letters, such as an icon font, draws "a" from a fallback font with other metrics.
        return ownFont(paint, font) && FontData(font.buffer, font.ttcIndex).isText
    }

    private fun ownFont(paint: Paint, font: Font): Boolean {
        val own = paint.fontMetrics
        val shaped = Paint.FontMetrics().also { font.getMetrics(paint, it) }
        return abs(own.ascent - shaped.ascent) < METRIC_TOLERANCE && abs(own.descent - shaped.descent) < METRIC_TOLERANCE
    }

    private const val PROBE_SIZE = 100f
    private const val METRIC_TOLERANCE = 0.01f
}
