// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.misc

import app.reseam.patch.Type
import app.reseam.patch.alwaysReturn
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.settings.PrivacySettings
import app.naxril.tiktok.settings.TikTokStrings

// The two gates are on the concrete service on musically 48.0.2 and trill 46.9.3. The interface
// declares the same names, but it has no body, so the owner check keeps the patch on the service.
private const val MANDATORY_LOGIN_SERVICE =
    "Lcom/ss/android/ugc/aweme/services/MandatoryLoginService;"

val disableLoginRequirement =
    patch(TikTokPatchStrings.disableLoginRequirement) {
        description(TikTokPatchStrings.disableLoginRequirementDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Privacy,
                TikTokStrings.sectionLogin,
                PrivacySettings.disableLoginRequirement,
            ),
        )

        execute {
            gate(PrivacySettings.disableLoginRequirement) {
                listOf(enableForcedLogin, shouldShowForcedLogin).forEach { it.alwaysReturn(false) }
            }
        }
    }

private fun forcedLoginGate(name: String) =
    method("forcedLogin$name") {
        name(name)
        params(Type.Boolean)
        returns(Type.Boolean)
        custom { owner == MANDATORY_LOGIN_SERVICE }
    }

private val enableForcedLogin = forcedLoginGate("enableForcedLogin")
private val shouldShowForcedLogin = forcedLoginGate("shouldShowForcedLogin")
