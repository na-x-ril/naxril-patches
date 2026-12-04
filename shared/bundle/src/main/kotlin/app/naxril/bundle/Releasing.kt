// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.bundle

inline fun <T, R> T.useReleasing(release: T.() -> Unit, action: (T) -> R): R =
    try {
        action(this)
    } finally {
        release()
    }
