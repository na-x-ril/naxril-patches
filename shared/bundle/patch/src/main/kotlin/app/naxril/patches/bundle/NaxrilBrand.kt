// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.bundle

import app.reseam.patch.settings.Brand
import app.reseam.patch.settings.Color
import app.reseam.patch.settings.ColorScheme
import app.reseam.patch.settings.Font
import app.reseam.patch.settings.Logo
import app.reseam.patch.settings.TextStyle
import app.reseam.patch.settings.Typography
import app.reseam.patch.settings.Vector

/**
 * The naxril palette: the monochrome AMOLED set the onlynazril tweaks screen uses, mapped onto the
 * Reseam colour slots, with a matching light scheme for system light mode.
 *
 * | onlynazril token            | slot                | dark    | light   |
 * |-----------------------------|---------------------|---------|---------|
 * | BACKGROUND                  | surface             | #000000 | #FFFFFF |
 * | SURFACE                     | surfaceContainerLow | #0B0B0B | #F7F7F7 |
 * | SURFACE_PRESSED             | surfaceContainer    | #191919 | #EFEFEF |
 * | HAIRLINE                    | outlineVariant      | #1C1C1C | #D8D8D8 |
 * | TEXT_PRIMARY                | onSurface           | #F5F5F5 | #111111 |
 * | TEXT_SECONDARY              | onSurfaceVariant    | #9A9A9A | #5A5A5A |
 * | ACCENT / TRACK_ON           | primary             | #FFFFFF | #111111 |
 * | THUMB_OFF                   | outline             | #8A8A8A | #8A8A8A |
 * | TEXT_DANGER                 | error               | #FF5252 | #B3261E |
 *
 * The switch draws its thumb from `outline` and its off track from `surfaceContainerHighest`, so
 * `outline` must stay distinct from that track or the thumb vanishes on an off switch.
 */
private val naxrilScheme =
    ColorScheme(
        primary = Color.hex("#FFFFFF"),
        onPrimary = Color.hex("#000000"),
        primaryContainer = Color.hex("#1C1C1C"),
        onPrimaryContainer = Color.hex("#F5F5F5"),
        secondaryContainer = Color.hex("#191919"),
        onSecondaryContainer = Color.hex("#F5F5F5"),
        surface = Color.hex("#000000"),
        surfaceContainerLow = Color.hex("#0B0B0B"),
        surfaceContainer = Color.hex("#191919"),
        surfaceContainerHigh = Color.hex("#232323"),
        surfaceContainerHighest = Color.hex("#2A2A2A"),
        onSurface = Color.hex("#F5F5F5"),
        onSurfaceVariant = Color.hex("#9A9A9A"),
        outline = Color.hex("#8A8A8A"),
        outlineVariant = Color.hex("#1C1C1C"),
        error = Color.hex("#FF5252"),
        onError = Color.hex("#000000"),
        errorContainer = Color.hex("#3A1414"),
        onErrorContainer = Color.hex("#FFDAD7"),
        scrim = Color.hex("#000000"),
    )

private val naxrilLightScheme =
    ColorScheme(
        primary = Color.hex("#111111"),
        onPrimary = Color.hex("#FFFFFF"),
        primaryContainer = Color.hex("#E4E4E4"),
        onPrimaryContainer = Color.hex("#111111"),
        secondaryContainer = Color.hex("#ECECEC"),
        onSecondaryContainer = Color.hex("#111111"),
        surface = Color.hex("#FFFFFF"),
        surfaceContainerLow = Color.hex("#F7F7F7"),
        surfaceContainer = Color.hex("#EFEFEF"),
        surfaceContainerHigh = Color.hex("#E7E7E7"),
        surfaceContainerHighest = Color.hex("#DEDEDE"),
        onSurface = Color.hex("#111111"),
        onSurfaceVariant = Color.hex("#5A5A5A"),
        outline = Color.hex("#8A8A8A"),
        outlineVariant = Color.hex("#D8D8D8"),
        error = Color.hex("#B3261E"),
        onError = Color.hex("#FFFFFF"),
        errorContainer = Color.hex("#F9DEDC"),
        onErrorContainer = Color.hex("#410E0B"),
        scrim = Color.hex("#000000"),
    )

/** Row title 18sp, summary 13sp and section label 13sp, as on the onlynazril screen. */
val naxrilBrand =
    Brand(
        name = "naxril",
        light = naxrilLightScheme,
        dark = naxrilScheme,
        logo = Logo(light = vector("/brand/logo-light.svg"), dark = vector("/brand/logo-dark.svg")),
        font = Font(resource("/brand/InterVariable.ttf").readBytes()),
        typography =
            Typography(
                headlineSmall = TextStyle(size = 24f, lineHeight = 32f, weight = 600, tracking = -0.48f),
                titleLarge = TextStyle(size = 22f, lineHeight = 28f, weight = 600, tracking = -0.22f),
                titleMedium = TextStyle(size = 18f, lineHeight = 26f, weight = 600),
                bodyLarge = TextStyle(size = 16f, lineHeight = 24f, weight = 400),
                bodyMedium = TextStyle(size = 13f, lineHeight = 18f, weight = 400),
                labelLarge = TextStyle(size = 14f, lineHeight = 20f, weight = 500),
                labelMedium = TextStyle(size = 13f, lineHeight = 18f, weight = 500),
            ),
    )

private object Files

internal fun resource(path: String) =
    Files::class.java.getResource(path) ?: error("$path is missing from the bundle's patch jar")

internal fun vector(path: String) = Vector.svg(resource(path).readText())
