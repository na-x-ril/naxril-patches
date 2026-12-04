// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.interaction

import app.reseam.patch.Type
import app.reseam.patch.after
import app.reseam.patch.field
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.AWEME
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.settings.FeedSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val VIDEO_CONTROL = "com.ss.android.ugc.aweme.feed.model.VideoControl"
private const val SHOWN = 1
private const val VISIBLE = 0

val alwaysShowSeekBar =
    patch(TikTokPatchStrings.alwaysShowSeekBar) {
        description(TikTokPatchStrings.alwaysShowSeekBarDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Feed,
                TikTokStrings.sectionVideo,
                FeedSettings.alwaysShowSeekBar,
            ),
        )

        execute {
            // The feed seek bar shows only when the server marks a video both draggable and
            // visible; force both flags on every video and make the bar's style visible.
            val flags =
                listOf("draftProgressBar", "showProgressBar").map(klass(VIDEO_CONTROL)::field)
            gate(FeedSettings.alwaysShowSeekBar) {
                videoControl.after {
                    whenNotNull(result) { flags.forEach { result.set(it, int(SHOWN)) } }
                }
                seekBarStyle.alwaysReturn(VISIBLE)
            }
        }
    }

private val videoControl = klass(AWEME).method("getVideoControl") { returns(VIDEO_CONTROL) }

// Picks the bar's style while a video plays: visible from 30 seconds, otherwise transparent until
// touched.
private val seekBarStyle =
    method("seekBarStyle") {
        inClass(
            klass("seekBarController") { strings("can not show seekbar, state: 2, can not drag") }
        )
        params(Type.Boolean)
        returns(Type.Int)
        literals(30, 502)
    }
