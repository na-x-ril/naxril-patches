// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("MentionText")

package app.naxril.tiktok.interaction

import app.reseam.runtime.Export

/**
 * The name a mention is inserted with, before the comment composer puts its own "@" in front.
 *
 * The handle stamp returns "@handle" for display, and the composer takes that name, prepends
 * another "@" and inserts it: the mention read "@@handle". Removing the leading "@" here leaves the
 * composer's single one. A name the stamp did not touch has none to remove and is returned
 * unchanged.
 */
@Export
fun withoutLeadingAt(name: String?): String? {
    if (name == null) return null
    var start = 0
    while (start < name.length && name[start] == '@') start++
    return if (start == 0) name else name.substring(start)
}
