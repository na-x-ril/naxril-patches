// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("ResumePlayback")

package app.naxril.tiktok.playback

import app.reseam.runtime.Export
import app.naxril.tiktok.settings.ResumePlaybackSettings
import java.util.LinkedHashSet

private const val MAX_COMPLETED = 32

private val completed = LinkedHashSet<String>()

@Volatile private var requestAid: String? = null

@Export
fun shouldEnableContinue(): Boolean = ResumePlaybackSettings.resumePlayback.value

@Export
fun onResumeRequest(aweme: Any?) {
    requestAid = stringOf(aweme, "getAid", "aid")
}

@Export
fun allowResumeInThisFeed(appAllows: Boolean): Boolean {
    if (!ResumePlaybackSettings.resumePlayback.value) return appAllows
    val aid = requestAid ?: return true
    return synchronized(completed) { !completed.contains(aid) }
}

@Export
fun onProgress(controller: Any?, sourceId: String?, positionMs: Long, durationMs: Long) {
    if (!ResumePlaybackSettings.resumePlayback.value) return
    if (durationMs <= 0 || positionMs < 0) return
    val aid = aid(controller, sourceId) ?: return
    val start = seconds(ResumePlaybackSettings.resumeStartSeconds.value) * 1000L
    val end = seconds(ResumePlaybackSettings.resumeEndSeconds.value) * 1000L
    val skip = positionMs >= durationMs || positionMs < start || durationMs - positionMs < end
    synchronized(completed) {
        if (skip) markCompleted(aid) else completed.remove(aid)
    }
}

@Export
fun onCompleted(controller: Any?, sourceId: String?) {
    if (!ResumePlaybackSettings.resumePlayback.value) return
    val aid = aid(controller, sourceId) ?: return
    synchronized(completed) { markCompleted(aid) }
}

private fun seconds(value: String): Long = value.trim().toLongOrNull()?.coerceAtLeast(0) ?: 4

private fun aid(controller: Any?, sourceId: String?): String? {
    if (!sourceId.isNullOrEmpty()) return sourceId
    return fieldOf(controller, "mCurrentAid") as? String
}

private fun markCompleted(aid: String) {
    completed.remove(aid)
    completed.add(aid)
    while (completed.size > MAX_COMPLETED) {
        val iterator = completed.iterator()
        if (!iterator.hasNext()) return
        iterator.next()
        iterator.remove()
    }
}

private fun stringOf(value: Any?, vararg names: String): String? {
    if (value == null) return null
    for (name in names) {
        try {
            val result = value.javaClass.getMethod(name).invoke(value)
            if (result is String && result.isNotEmpty()) return result
        } catch (_: Throwable) {
        }
    }
    return null
}

private fun fieldOf(value: Any?, name: String): Any? {
    if (value == null) return null
    return try {
        val field = value.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.get(value)
    } catch (_: Throwable) {
        null
    }
}
