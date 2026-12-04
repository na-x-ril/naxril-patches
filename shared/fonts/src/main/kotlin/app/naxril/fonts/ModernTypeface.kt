// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.fonts

import android.graphics.Typeface
import java.io.File

/**
 * Typeface calls Android 8 added. Kept apart so Android 7 never loads the classes behind them.
 */
internal object ModernTypeface {
    fun variable(file: File): (Int) -> Typeface =
        { weight -> Typeface.Builder(file).setFontVariationSettings("'wght' $weight").setWeight(weight).build() }

    fun static(file: File): Typeface = Typeface.Builder(file).build()

    fun weight(typeface: Typeface): Int = typeface.weight

    fun withStyle(base: Typeface, weight: Int, italic: Boolean): Typeface =
        Typeface.create(base, weight, italic)
}
