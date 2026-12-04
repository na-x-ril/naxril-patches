// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.profile

import app.reseam.patch.Type
import app.reseam.patch.classTarget
import app.reseam.patch.dex.AccessFlags
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.settings.ContentSettings
import app.naxril.tiktok.settings.TikTokStrings

val profileBackground =
    patch(TikTokPatchStrings.profileBackground) {
        description(TikTokPatchStrings.profileBackgroundDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.ContentAndAppearance,
                TikTokStrings.sectionProfileBackground,
                ContentSettings.profileBackground,
            ),
        )

        execute {
            gate(ContentSettings.profileBackground) { profileBgGate.alwaysReturn(true) }
        }
    }

// The allow-list key names the class that answers the background gate; the accessor is its
// static no-argument method returning the AB snapshot.
private val profileBgAccessor =
    method("profileBgAccessor") {
        flags(AccessFlags.STATIC)
        params()
        strings("profile_bg_in_allow_list")
        custom { returnType.startsWith("L") }
    }

private val profileBgHolder =
    classTarget("profileBgHolder") {
        bytecode.findClass(profileBgAccessor.method.owner)
            ?: error("The profile background gate holder is missing")
    }

// The class's one (boolean) -> boolean method is the gate every profile component asks.
private val profileBgGate =
    method("profileBgGate") {
        params(Type.Boolean)
        returns(Type.Boolean)
        custom { owner == profileBgHolder.classDef.descriptor }
    }
