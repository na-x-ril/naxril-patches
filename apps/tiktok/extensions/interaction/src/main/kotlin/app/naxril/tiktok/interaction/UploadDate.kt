// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("UploadDate")

package app.naxril.tiktok.interaction

import android.content.Context
import android.os.Build
import android.text.format.DateUtils
import android.util.TypedValue
import app.naxril.bundle.Logger
import app.naxril.bundle.ReseamPatches
import app.naxril.tiktok.settings.FeedSettings
import app.reseam.runtime.ChoiceValue
import app.reseam.runtime.Export
import app.reseam.runtime.TextValue
import app.reseam.runtime.ToggleValue
import com.ss.android.ugc.aweme.feed.model.Aweme
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private val postTime = ToggleValue(ReseamPatches.NAME, FeedSettings.postTime.key, FeedSettings.postTime.default)
private val compact = ToggleValue(ReseamPatches.NAME, FeedSettings.compactTime.key, FeedSettings.compactTime.default)
private val dateFormat = ChoiceValue(ReseamPatches.NAME, FeedSettings.dateFormat.key, FeedSettings.dateFormat.default)
private val datePattern = TextValue(ReseamPatches.NAME, FeedSettings.customDatePattern.key, FeedSettings.customDatePattern.default)
private val clock = ToggleValue(ReseamPatches.NAME, FeedSettings.hourInDates.key, FeedSettings.hourInDates.default)
private val regionMode = ChoiceValue(ReseamPatches.NAME, FeedSettings.regionMode.key, FeedSettings.regionMode.default)

private const val SEPARATOR = " · "
private const val MINUTE = 60_000L
private const val HOUR = 60L * MINUTE
private const val DAY = 24L * HOUR

/** TikTok stores the post time in seconds; anything smaller is not epoch millis. */
private const val SECONDS_LIMIT = 100_000_000_000L

/** A trailing `· XX`, whether TikTok or this extension put it there. */
private val REGION_SUFFIX = Regex("\\s*·\\s*[A-Z]{2,4}$")

/** The region after the time, honouring the Off / Code / Name choice. */
@Export
fun region(region: String?): String? {
    val code = region?.takeIf { it.isNotBlank() } ?: return null
    return when (regionMode.value) {
        "code" -> code.uppercase(Locale.ROOT)
        "name" -> appLocale().let { locale ->
            runCatching { Locale("", code.uppercase(Locale.ROOT)).getDisplayCountry(locale) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: code.uppercase(Locale.ROOT)
        }
        else -> null
    }
}

private var localeContext: Context? = null

/** The app's current locale, including TikTok's in-app language, not the system default. */
private fun appLocale(): Locale {
    val context =
        localeContext
            ?: runCatching {
                    Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication")
                        .invoke(null) as? Context
                }
                .getOrNull()
                ?.also { localeContext = it }
    val configuration = context?.resources?.configuration ?: return Locale.getDefault()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !configuration.locales.isEmpty) {
        return configuration.locales[0]
    }
    @Suppress("DEPRECATION")
    return configuration.locale ?: Locale.getDefault()
}

/** The feed header's time line: the post time, then the region when it is on. */
@Export
fun postTime(text: String?, aweme: Aweme?): String? {
    if (!FeedSettings.handleFeed.value) return null
    val base =
        if (!postTime.value) {
            // Off means TikTok's own time goes as well; only the region may remain.
            null
        } else {
            aweme?.createTime?.takeIf { it > 0 }?.let(::ageText)
                ?: text?.takeIf { it.isNotBlank() }
        }
    val result = headerTime(base, aweme?.region)
    if (debug < DEBUG_LIMIT) {
        debug++
        Logger.info {
            "post time: on=${postTime.value} created=${aweme?.createTime} " +
                "region=${aweme?.region} text=$text result=$result"
        }
    }
    return result
}

/** The feed's view path: current native text in, the line to show or null to hide the view. */
@Export
fun feedTime(aweme: Aweme?, current: String?): String? {
    if (!FeedSettings.handleFeed.value) return current
    val base =
        if (!postTime.value) {
            null
        } else {
            aweme?.createTime?.takeIf { it > 0 }?.let(::ageText)
                ?: current?.takeIf { it.isNotBlank() }
        }
    return headerTime(base, aweme?.region).takeIf { it.isNotEmpty() }
}

/** The feed's own line: a leading dot, then the time, then the region. */
private fun headerTime(base: String?, region: String?): String {
    val time = base?.trim()?.takeIf { it.isNotEmpty() }
    val country = region(region)
    return when {
        time == null && country == null -> ""
        time == null -> "· $country"
        country == null -> "· $time"
        else -> "· $time · $country"
    }
}

private var debug = 0
private const val DEBUG_LIMIT = 8

/** The author's @handle, for the name slot above the post time. */
@Export
fun handle(aweme: Aweme?): String? = aweme?.let(::authorHandle)

/**
 * A comment or poll time line. With post time on the comment's own create time is the source,
 * exactly as in the feed; with it off TikTok's text stays and only the region is appended.
 */
@Export
fun commentTime(createTime: Long, current: String?, region: String?): String? {
    val base = current?.replace(REGION_SUFFIX, "")?.trim()?.takeIf { it.isNotEmpty() }
    val time = if (FeedSettings.postTime.value && createTime > 0) ageText(createTime) else base
    val country = region(region)
    return listOfNotNull(time, country).joinToString(SEPARATOR).takeIf { it.isNotBlank() }
}

private fun authorHandle(aweme: Aweme): String? =
    try {
        val author = aweme.javaClass.getMethod("getAuthor").invoke(aweme) ?: return null
        val uniqueId = author.javaClass.getMethod("getUniqueId").invoke(author) as? String
        uniqueId?.takeIf { it.isNotBlank() }?.let { "@$it" }
    } catch (_: Throwable) {
        null
    }

/** The age text: TikTok's own shapes for English and Indonesian, CLDR otherwise. */
private fun ageText(createTime: Long): String {
    val millis = if (createTime < SECONDS_LIMIT) createTime * 1000L else createTime
    val delta = System.currentTimeMillis() - millis
    val locale = appLocale()
    val language = locale.language
    if (language == "in" || language == "id") {
        if (delta < MINUTE) return "baru saja"
        if (delta < HOUR) return unit(delta / MINUTE, "mnt", "lalu", compact.value)
        if (delta < DAY) return unit(delta / HOUR, "j", "lalu", compact.value)
        val days = delta / DAY
        if (days <= 7) return unit(days, "h", "lalu", compact.value)
        if (days < 28) return unit(days / 7, "mgg", "lalu", compact.value)
        return date(millis, locale)
    }
    if (language == "en") {
        if (delta < MINUTE) return "now"
        if (delta < HOUR) return unit(delta / MINUTE, "m", "ago", compact.value)
        if (delta < DAY) return unit(delta / HOUR, "h", "ago", compact.value)
        val days = delta / DAY
        if (days <= 7) return unit(days, "d", "ago", compact.value)
        if (days < 28) return unit(days / 7, "w", "ago", compact.value)
        return date(millis, locale)
    }
    if (delta >= 28 * DAY) return date(millis, locale)
    return platformAge(delta, compact.value)
}

private fun unit(value: Long, unit: String, suffix: String, compact: Boolean): String =
    if (compact) "$value$unit $suffix" else "$value $unit $suffix"

/** The aging text Android itself localizes, for a language without a hand-tuned formatter. */
private fun platformAge(delta: Long, compact: Boolean): String {
    val now = System.currentTimeMillis()
    val then = now - delta
    val resolution = if (delta < MINUTE) DateUtils.SECOND_IN_MILLIS else DateUtils.MINUTE_IN_MILLIS
    val text = DateUtils.getRelativeTimeSpanString(then, now, resolution, DateUtils.FORMAT_ABBREV_RELATIVE)
    val age = text?.toString().orEmpty()
    return if (compact) age.replace(Regex("(?<=\\d)[\\s\\u00A0\\u202F]+(?=\\S{1,2}(?:\\s|$))"), "") else age
}

/** A date through the chosen format, the locale's skeleton, or the user's own pattern. */
private fun date(millis: Long, locale: Locale): String {
    val value = Date(millis)
    val pattern =
        when (dateFormat.value) {
            "custom" -> datePattern.value.trim().takeIf { it.isNotEmpty() }
            "auto" -> null
            else -> dateFormat.value
        }
    val day =
        try {
            if (pattern != null) SimpleDateFormat(pattern, locale).format(value) else automaticDate(millis, locale, value)
        } catch (_: IllegalArgumentException) {
            automaticDate(millis, locale, value)
        }
    if (!clock.value) return day
    return day + ", " + DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(value)
}

/** The locale's own month-and-day skeleton, with the year once the instant is another year. */
private fun automaticDate(millis: Long, locale: Locale, value: Date): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    val skeleton = if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR)) "MMMd" else "yMMMd"
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
    return SimpleDateFormat(pattern, locale).format(value)
}
