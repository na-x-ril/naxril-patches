// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.bundle

import app.reseam.runtime.Reseam
import app.reseam.runtime.ReseamBundle

object ReseamPatches {
    const val NAME = "naxril"

    /** The flags this bundle records and overrides, kept apart from the engine's own store. */
    const val FLAGS_PREFS = "naxril_flags"

    fun bundle(): ReseamBundle = Reseam.bundle(NAME)
}
