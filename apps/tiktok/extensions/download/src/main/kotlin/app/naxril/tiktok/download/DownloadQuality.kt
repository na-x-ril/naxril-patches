// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("DownloadQuality")

package app.naxril.tiktok.download

import app.reseam.runtime.Export
import app.naxril.tiktok.settings.DownloadSettings

/**
 * Replaces the address TikTok hands out for a save with the best playback variant the item carries.
 *
 * The variant's quality class is read before its bitrate: the bitrate field is not trustworthy on
 * every build, while the gear name is filled for every variant (`original_1080_0`,
 * `adapt_lower_720_1`). Every list the model exposes is pooled, because they are not the same list.
 */
@Export
fun bestQuality(video: Any?, original: Any?): Any? {
    if (video == null || !DownloadSettings.bestQuality.value) return original
    return try {
        bestAddress(video) ?: original
    } catch (_: Throwable) {
        original
    }
}

private fun bestAddress(video: Any): Any? {
    val variants = ArrayList<Any>()
    collect(variants, property(video, "rawBitRate"))
    collect(variants, property(video, "bitRate"))
    collect(variants, property(property(video, "playAddr"), "bitRate"))
    if (variants.isEmpty()) return null

    var best: Any? = null
    var bestScore = -1L
    for (variant in variants) {
        val address = property(variant, "playAddr") ?: continue
        val gear = property(variant, "gearName")?.toString().orEmpty()
        val quality = qualityOf(variant, gear)
        val rate = (property(variant, "bitRate") as? Number)?.toLong() ?: 0L
        val score = scoreOf(gear, quality, rate)
        if (score <= bestScore) continue
        bestScore = score
        best = address
    }
    return best
}

private fun collect(into: MutableList<Any>, value: Any?) {
    if (value is Iterable<*>) value.filterNotNullTo(into)
}

/** `original_*` first, then the higher quality class, then the higher bitrate. */
private fun scoreOf(gear: String, quality: Int, rate: Long): Long {
    val original = if (gear.startsWith("original")) 1_000_000_000L else 0L
    return original + quality.toLong() * 1_000_000L + (rate.coerceAtLeast(0L) / 1000L)
}

/** The variant's quality class: its own height or width, or the largest number in its gear name. */
private fun qualityOf(variant: Any, gear: String): Int {
    val height = (property(variant, "videoHeight") as? Number)?.toInt() ?: 0
    if (height > 0) return height
    val width = (property(variant, "videoWidth") as? Number)?.toInt() ?: 0
    if (width > 0) return width
    return biggestNumber(gear)
}

private fun biggestNumber(text: String): Int {
    var best = 0
    var current = 0
    for (c in text) {
        if (c in '0'..'9') {
            current = current * 10 + (c - '0')
            if (current > best) best = current
        } else {
            current = 0
        }
    }
    return best
}

/** Reads a getter or a field by its real name, the way the app model exposes it. */
private fun property(target: Any?, name: String): Any? {
    if (target == null) return null
    val getter = "get" + name.replaceFirstChar { it.uppercaseChar() }
    return runCatching { target.javaClass.getMethod(getter).invoke(target) }.getOrNull()
        ?: runCatching { target.javaClass.getField(name).get(target) }.getOrNull()
}
