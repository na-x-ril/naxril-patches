// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.appearance

import app.naxril.fonts.settings.FontStrings
import app.reseam.patch.settings.section
import app.naxril.patches.fonts.customFontFor
import app.naxril.patches.fonts.fontSettings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings

val customFont = customFontFor(TIKTOK_PACKAGES, tiktokSettings, section(TikTokSettingsPages.ContentAndAppearance, FontStrings.sectionText, *fontSettings))
