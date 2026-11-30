// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("CommentCopy")

package app.naxril.tiktok.interaction

import app.reseam.runtime.Export
import app.naxril.tiktok.settings.ContentSettings

/** The name prefix TikTok puts before a copied comment; blank while the switch says so. */
@Export
fun copiedPrefix(prefix: String?): String? =
    if (ContentSettings.copyCommentsWithoutUsername.value) "" else prefix

/** The string a plain clipboard helper was about to copy; the comment's own text wins. */
@Export
fun sanitizeCopiedCommentText(copiedText: String?, commentText: String?): String? =
    if (ContentSettings.copyCommentsWithoutUsername.value) commentText ?: copiedText else copiedText
