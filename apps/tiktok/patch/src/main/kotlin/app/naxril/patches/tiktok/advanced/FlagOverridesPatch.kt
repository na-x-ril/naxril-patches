// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.advanced

import app.reseam.patch.Type
import app.reseam.patch.after
import app.reseam.patch.dex.AccessFlags
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.methods
import app.reseam.patch.patch
import app.reseam.patch.point
import app.reseam.patch.settings.onAction
import app.reseam.patch.settings.onValidate
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.advanced.bindings.FlagOverrides
import app.naxril.tiktok.settings.MiscSettings
import app.naxril.tiktok.settings.TikTokStrings
import app.naxril.tiktok.settings.TweaksSettings

private val OVERRIDES =
    mapOf(
        Type.Boolean to FlagOverrides.booleanOverride,
        Type.Int to FlagOverrides.intOverride,
        Type.Long to FlagOverrides.longOverride,
        Type.String to FlagOverrides.stringOverride,
    )

private val RECORDERS =
    mapOf(
        Type.Boolean to FlagOverrides.recordBoolean,
        Type.Int to FlagOverrides.recordInt,
        Type.Long to FlagOverrides.recordLong,
        Type.String to FlagOverrides.recordString,
    )

val flagOverrides =
    patch(TikTokPatchStrings.flagOverrides) {
        description(TikTokPatchStrings.flagOverridesDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Misc,
                TikTokStrings.sectionFeatureFlags,
                MiscSettings.openFlags,
            ),
            section(
                TikTokSettingsPages.Feed,
                TikTokStrings.sectionTweaks,
                TweaksSettings.profileAvatarLeft,
                TweaksSettings.seamlessSearch,
                TweaksSettings.autoLoadComments,
                TweaksSettings.commentLoadThreshold,
                TweaksSettings.threeTimesSpeed,
                TweaksSettings.lockLongPressSpeed,
                TweaksSettings.longPressSpeedUp,
                TweaksSettings.takoQuickMention,
                TweaksSettings.followButtonInset,
                TweaksSettings.minimalDetailAnimation,
            ),
        )

        execute {
            onAction(MiscSettings.openFlags) { call(FlagOverrides.open, activity) }
            onValidate(TweaksSettings.commentLoadThreshold) {
                whenFalse(call(FlagOverrides.validThreshold, value)) {
                    returnValue(string("Enter a whole number from 1 to 10000"))
                }
            }

            val getters = settingsGetters.all + experimentGetters().all
            check(getters.isNotEmpty()) { "No flag getters" }
            getters.forEach { getter ->
                val key = getter.parameterTypes.indexOf(Type.String)
                getter.after {
                    if (key >= 0) call(RECORDERS.getValue(getter.returnType), param(key), result)
                    returnValue(call(OVERRIDES.getValue(getter.returnType), param(key), result))
                }
            }
        }
    }

private val settingsGetters =
    klass("com.bytedance.ies.abmock.SettingsManager").methods("settingsGetters") {
        flags(AccessFlags.STATIC)
        param(0, Type.String)
        paramCount(2)
        custom { returnType in OVERRIDES }
    }

private fun experimentGetters() =
    klass(
            klass("com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoVM")
                .method("paramSync2StateAccept")
                .point { string("show_play_count") }
                .next { invokeVirtual { hasParam(Type.String) } }
                .callee()
                .owner
        )
        .methods("experimentGetters") {
            custom {
                !isStatic && returnType in OVERRIDES && "Ljava/lang/String;" in parameterTypes
            }
        }
