// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.core

import app.reseam.patch.CompatiblePackage
import app.reseam.patch.invoke

const val TIKTOK_PACKAGE = "com.zhiliaoapp.musically"
const val TIKTOK_TRILL_PACKAGE = "com.ss.android.ugc.trill"

// Pinned: TikTok renames its obfuscated members every release, so only versions whose targets were
// read are listed. Trill is TikTok's Asian build; 46.9.3 is the version checked for it.
val TIKTOK: CompatiblePackage =
    CompatiblePackage(
        TIKTOK_PACKAGE,
        listOf("48.0.3", "48.0.4", "48.1.2", "48.1.3"),
    )
val TIKTOK_TRILL: CompatiblePackage = TIKTOK_TRILL_PACKAGE("46.9.3")
val TIKTOK_PACKAGES = arrayOf(TIKTOK, TIKTOK_TRILL)

const val AWEME = "com.ss.android.ugc.aweme.feed.model.Aweme"
const val FEED_ITEM_LIST = "com.ss.android.ugc.aweme.feed.model.FeedItemList"
const val VIDEO_ITEM_PARAMS = "com.ss.android.ugc.aweme.feed.model.VideoItemParams"
const val FEED_AVATAR = "com.ss.android.ugc.aweme.feed.assem.avatar"
