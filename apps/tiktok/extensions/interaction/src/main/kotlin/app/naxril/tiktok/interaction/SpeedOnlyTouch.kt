// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("SpeedOnlyTouch")

package app.naxril.tiktok.interaction

import android.view.MotionEvent
import android.view.View
import app.reseam.runtime.Export
import app.naxril.tiktok.settings.FeedSettings

/**
 * The feed cell's guard for a hold that starts on the like or comment button.
 *
 * TikTok's speed-up zone check refuses a down over either button. The patch turns that refusal
 * around and reports the point here, which marks the gesture as a button one. From then on the
 * button's own long press is silenced, and a release after the speed-up delay is turned into a
 * cancel: the running 2x stops and the button never clicks. A tap is shorter than that delay, so
 * it still likes or opens the comments.
 */
private const val HOLD_MS = 250L

/** Set by [allowZone]: the down is over the like or comment button. */
@Volatile private var buttonZone = false
@Volatile private var downAt = 0L

private fun enabled(): Boolean =
    try {
        FeedSettings.speedUpOnly.value
    } catch (_: Throwable) {
        // A damaged preferences file must not take a touch dispatch down with it.
        true
    }

/**
 * Called from the cell root's touch dispatch before anything else. True means the release was
 * consumed here.
 */
@Export
fun consume(root: View?, event: MotionEvent?): Boolean {
    if (root == null || event == null) return false
    if (!enabled()) return false
    when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
            buttonZone = false
            downAt = event.eventTime
            return false
        }
        MotionEvent.ACTION_CANCEL -> {
            buttonZone = false
            return false
        }
        MotionEvent.ACTION_UP -> Unit
        else -> return false
    }

    val hold = event.eventTime - downAt >= HOLD_MS
    val swallowed = buttonZone && hold
    buttonZone = false
    if (!swallowed) return false
    cancel(root, event)
    return true
}

/**
 * Asked by the speed-up zone check where it would refuse the like or comment button. With the
 * switch on the point becomes a speed-up zone and the gesture is marked, so the 2x starts there;
 * with it off the refusal stands and nothing changes.
 */
@Export
fun allowZone(): Boolean {
    if (!enabled()) return false
    buttonZone = true
    return true
}

/** Called by the button actions themselves: a long press must not fire during the hold. */
@Export
fun buttonZone(): Boolean = buttonZone

/**
 * Hands the method a cancel so a running speed-up stops and the views under the finger clear their
 * press. The real release never reaches them.
 */
private fun cancel(root: View, event: MotionEvent) {
    val cancel = MotionEvent.obtain(event)
    cancel.action = MotionEvent.ACTION_CANCEL
    try {
        root.dispatchTouchEvent(cancel)
    } catch (_: Throwable) {
        // A cell torn down mid-gesture has nothing left to cancel.
    } finally {
        cancel.recycle()
    }
}
