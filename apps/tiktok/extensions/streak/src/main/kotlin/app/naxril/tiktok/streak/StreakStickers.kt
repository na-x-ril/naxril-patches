// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("StreakStickers")

package app.naxril.tiktok.streak

import android.app.Activity
import android.content.Context
import app.reseam.runtime.Export

@Export fun textMode(): Boolean = true

@Export fun stickerMode(): Boolean = false

@Export fun hasSticker(context: Context): Boolean = false

@Export fun title(context: Context): String? = null

@Export fun pick(activity: Activity) {}

internal fun send(context: Context, conversationId: String) {
    error("Sticker unavailable")
}
