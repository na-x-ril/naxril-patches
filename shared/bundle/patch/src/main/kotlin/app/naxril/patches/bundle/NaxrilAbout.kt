// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.bundle

import app.naxril.bundle.settings.BundleStrings
import app.reseam.patch.settings.About
import app.reseam.patch.settings.Link
import app.reseam.patch.settings.Vector
import app.reseam.patch.settings.Verbatim

private const val GITHUB = "https://github.com/na-x-ril/naxril-patches"

val naxrilAbout =
    About(
        links = emptyList(),
        actions = listOf(
            Link(
                Verbatim("GitHub"),
                GITHUB,
                vector("/socials/github.svg"),
            ),
            Link(
                BundleStrings.bundleRequestPatch,
                "$GITHUB/issues",
                Vector.lucide("message-square"),
            ),
        ),
    )
