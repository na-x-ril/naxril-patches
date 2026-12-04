// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.interaction

import app.reseam.patch.Type
import app.reseam.patch.before
import app.reseam.patch.dex.Opcode
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.points
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.interaction.bindings.SpeedOnlyTouch
import app.naxril.tiktok.settings.FeedSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val MOTION_EVENT = "Landroid/view/MotionEvent;"
private const val CELL_ROOT = "Lcom/ss/android/ugc/aweme/feed/VideoViewCellRootView;"
private const val EDGE_ASSEM =
    "com.ss.android.ugc.aweme.feed.longvideo.edgespeedup.EdgeSpeedupAssem"
private const val DIGG_ASSEM = "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem"
private const val COMMENT_ASSEM =
    "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem"
private const val DIGG_ABILITY =
    "Lcom/ss/android/ugc/feed/platform/cell/ability/VideoDiggAssemAbility;"
private const val COMMENT_ABILITY =
    "Lcom/ss/android/ugc/aweme/feed/assem/ability/IVideoCommentAbility;"

/**
 * A hold that speeds the video up no longer also likes, opens the comment sheet, reposts or opens
 * reactions.
 *
 * The feed's speed-up zone check is where the like and comment areas are refused. The patch
 * answers `true` there when the switch is on, so the 2x starts, and reports the point to the guard:
 * the gesture is then a button one. Two things follow from that mark: the button's own long press
 * is silenced, and the release is turned into a cancel, which stops the 2x and leaves no click.
 * A tap is shorter than the hold, so it still likes or opens the comments.
 */
val speedUpOnly =
    patch(TikTokPatchStrings.speedUpOnly) {
        description(TikTokPatchStrings.speedUpOnlyDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Feed,
                TikTokStrings.sectionSpeedUp,
                FeedSettings.speedUpOnly,
            ),
        )

        execute {
            // The release of a button hold is taken here, before the cell dispatches it as a click.
            cellTouch.before {
                whenTrue(call(SpeedOnlyTouch.consume, thisObject, param(0))) { returnTrue() }
            }

            // The zone check refuses the like and comment buttons through the return that follows
            // each hit test. Answer true there instead and mark the gesture for the guard.
            listOf(diggRefusal, commentRefusal).forEach { refusals ->
                refusals.all.forEach { refusal ->
                    refusal.before {
                        whenTrue(call(SpeedOnlyTouch.allowZone)) { returnTrue() }
                    }
                }
            }

            // A hold on a button must not run the button's own long press.
            diggAction.before {
                whenTrue(call(SpeedOnlyTouch.buttonZone)) { returnFalse() }
            }
            commentAction.before {
                whenTrue(call(SpeedOnlyTouch.buttonZone)) { returnVoid() }
            }
        }
    }

// The speed-up zone check: (float, float) -> boolean on the edge-speedup component.
private val edgeZone =
    method("edgeZone") {
        inClass(klass(EDGE_ASSEM))
        params(Type.Float, Type.Float)
        returns(Type.Boolean)
    }

// The refusal of the like button: the return the digg hit test answers through.
private val diggRefusal =
    edgeZone.points {
        invokeInterface {
            owner(DIGG_ABILITY)
            params(Type.Float, Type.Float)
            returns(Type.Boolean)
        }
        then(6) { opcode(Opcode.RETURN) }
    }

// The refusal of the comment button: the return the comment hit test answers through.
private val commentRefusal =
    edgeZone.points {
        invokeInterface {
            owner(COMMENT_ABILITY)
            params(Type.Float, Type.Float)
            returns(Type.Boolean)
        }
        then(6) { opcode(Opcode.RETURN) }
    }

// The like button's long press, told apart by its own log line.
private val diggAction =
    method("diggAction") {
        inClass(klass(DIGG_ASSEM))
        params(Type.View)
        returns(Type.Boolean)
        strings("filter disable long press")
    }

// The comment button's long press, told apart by the event it reports.
private val commentAction =
    method("commentAction") {
        inClass(klass(COMMENT_ASSEM))
        params()
        returns(Type.Void)
        strings("video_comment_button_long_click")
    }

private val cellTouch =
    method("cellTouch") {
        name("dispatchTouchEvent")
        params(MOTION_EVENT)
        returns(Type.Boolean)
        custom { owner == CELL_ROOT }
    }
