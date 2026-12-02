// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("Fonts")

package app.naxril.fonts

import android.app.Activity
import android.app.Application
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.text.TextRunShaper
import android.os.Build
import android.util.Base64
import android.util.Log
import android.webkit.WebView
import android.widget.TextView
import app.naxril.fonts.settings.FontSettings
import app.reseam.runtime.Export
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.WeakHashMap
import kotlin.math.abs

private lateinit var app: Application
private val dataDir by lazy { app.dataDir.canonicalPath + File.separator }

@Volatile private var replacement: Replacement? = null
@Volatile private var decided = false
private val replaced = WeakHashMap<Typeface, Typeface>()

@Export fun pickFont(activity: Activity) = FontRequest.start(activity)

@Export
fun init(application: Application) {
    app = application
    Log.i(TAG, "init font=${FontSettings.font.value}")
}

@Export(name = "paintTypeface") fun setTypeface(paint: Paint, typeface: Typeface?): Typeface? = paint.setTypeface(typeface(typeface))

@Export(name = "viewTypeface") fun setTypeface(view: TextView, typeface: Typeface?) = view.setTypeface(typeface(typeface))

@Export(name = "viewTypefaceStyle") fun setTypeface(view: TextView, typeface: Typeface?, style: Int) = view.setTypeface(typeface(typeface), style)

/** The typeface to draw with instead of [typeface]: the chosen font at its weight and slant, for text fonts only. */
@Export
fun typeface(typeface: Typeface?): Typeface? {
    // Telling a text font from an icon font needs the shaped glyph's font, which Android 12 added.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return typeface
    val replacement = replacement() ?: return typeface
    val original = typeface ?: Typeface.DEFAULT
    return synchronized(replaced) {
        replaced.getOrPut(original) {
            (if (isText(original)) replacement.at(original.weight, original.isItalic) else original)
                .also { replaced[it] = it }
        }
    }
}

internal fun fontFile(): File = File(app.filesDir, "reseam/font")

/** Drops what was resolved for the old font, so text created from now on uses the new one. */
internal fun fontChanged() {
    webCss = null
    synchronized(replaced) {
        replaced.clear()
        decided = false
    }
}

/** Drops the cached face after a backup restore replaced the font file. */
@Export
fun reload() = fontChanged()

@Volatile private var webCss: String? = null

/**
 * Gives a loaded hybrid page the chosen face. WebView text is drawn by Chromium, so the Java
 * typeface hooks cannot reach it; a CSS rule is the only switch the page understands.
 */
@Export
fun onPageFinished(view: WebView?, url: String?) {
    if (view == null) return
    val css = webFontCss() ?: return
    val script = "(function(){var s=document.createElement('style');s.textContent=${JSONObject.quote(css)};" +
        "document.documentElement.appendChild(s);})();"
    runCatching { view.evaluateJavascript(script, null) }
}

private fun webFontCss(): String? {
    if (!::app.isInitialized) return null
    when (FontSettings.font.value) {
        "system" ->
            return "body,body p,body div,body span,body a,body li,body button,body input,body textarea," +
                "body h1,body h2,body h3,body h4,body h5,body h6{" +
                "font-family:system-ui,-apple-system,'Segoe UI',Roboto,sans-serif !important;}"
        "custom" -> {
            webCss?.let { return it }
            val file = fontFile().takeIf { it.exists() } ?: return null
            val bytes = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            val css =
                "@font-face{font-family:ReseamFont;font-style:normal;font-weight:100 900;" +
                    "src:url(data:application/octet-stream;base64,$bytes);}" +
                    "body,body p,body div,body span,body a,body li,body button,body input,body textarea," +
                    "body h1,body h2,body h3,body h4,body h5,body h6{" +
                    "font-family:ReseamFont !important;}"
            webCss = css
            return css
        }
        else -> return null
    }
}

private fun replacement(): Replacement? {
    if (!::app.isInitialized) return null
    if (decided) return replacement
    return synchronized(replaced) {
        if (!decided) {
            replacement = when (FontSettings.font.value) {
                "system" -> Replacement { Typeface.DEFAULT }
                "custom" -> fontFile().takeIf { it.exists() }?.let(::custom)
                else -> null
            }
            decided = true
        }
        replacement
    }
}

/**
 * The custom font as base64 for the settings backup. Only the bytes are portable: a content URI or
 * a path from the picker can lose its permission on restore and cannot be read again.
 */
@Export
fun fontBackup(): String? {
    if (!::app.isInitialized) return null
    val file = fontFile()
    if (!file.exists()) return null
    return runCatching { Base64.encodeToString(file.readBytes(), Base64.NO_WRAP) }.getOrNull()
}

/** Writes a font from a backup, or removes it when [base64] is null. */
@Export
fun restoreFont(base64: String?) {
    if (!::app.isInitialized) return
    val file = fontFile()
    if (base64.isNullOrBlank()) {
        file.delete()
    } else {
        runCatching {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            file.parentFile?.mkdirs()
            file.outputStream().use { it.write(bytes) }
        }.onFailure { Log.w(TAG, "Could not restore custom font", it) }
    }
    fontChanged()
}

/** Stores the bytes the system picker just handed over; no path is kept in settings. */
internal fun saveFont(bytes: ByteArray): Boolean {
    if (!::app.isInitialized) return false
    return runCatching {
        val file = fontFile()
        file.parentFile?.mkdirs()
        file.outputStream().use { it.write(bytes) }
        fontChanged()
        true
    }
        .onFailure { Log.w(TAG, "Could not save custom font", it) }
        .getOrDefault(false)
}

private fun custom(file: File): Replacement =
    if (FontData(map(file), 0).weightAxis) {
        Replacement { weight -> Typeface.Builder(file).setFontVariationSettings("'wght' $weight").setWeight(weight).build() }
    } else {
        val font = Typeface.Builder(file).build()
        Replacement { font }
    }

private fun map(file: File) = RandomAccessFile(file, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }

/** The chosen font at each weight and slant, built from [base], which may already carry the weight. */
private class Replacement(private val base: (Int) -> Typeface) {
    private val styles = HashMap<Int, Typeface>()

    fun at(weight: Int, italic: Boolean): Typeface =
        synchronized(styles) { styles.getOrPut(weight * 2 + if (italic) 1 else 0) { Typeface.create(base(weight), weight, italic) } }
}

private fun isText(typeface: Typeface): Boolean {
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

private const val TAG = "ReseamFonts"
private const val PROBE_SIZE = 100f
private const val METRIC_TOLERANCE = 0.01f
