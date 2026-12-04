// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.interaction

import app.reseam.patch.CodeScope
import app.reseam.patch.Type
import app.reseam.patch.ValueRef
import app.reseam.patch.before
import app.reseam.patch.method
import app.reseam.patch.methods
import app.reseam.patch.patch
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.interaction.bindings.Captcha
import app.naxril.tiktok.settings.PrivacySettings
import app.naxril.tiktok.settings.TikTokStrings

private const val SEC_API = "Lcom/ss/android/ugc/aweme/sec/SecApiImpl;"
private const val LIVE_HOST = "Lcom/ss/android/ugc/aweme/live/livehostimpl/LiveHostUser;"
private const val TURING = "Lcom/tts/oecverify/BdTuring;"
private const val TURING_CALLBACK = "Lcom/tts/oecverify/BdTuringCallback;"

val hideCaptcha =
    patch(TikTokPatchStrings.hideCaptcha) {
        description(TikTokPatchStrings.hideCaptchaDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Privacy,
                TikTokStrings.sectionCaptcha,
                PrivacySettings.hideCaptcha,
            ),
        )

        execute {
            val secCallbackType = secCaptchaV2.method.parameterTypes[2]
            val secCallbackIsInterface = bytecode.findClass(secCallbackType)?.isInterface == true
            val legacyCallbackType = secCaptchaLegacy.method.parameterTypes[2]
            val legacyCallbackIsInterface =
                bytecode.findClass(legacyCallbackType)?.isInterface == true
            val liveCallbackType = liveCaptcha.method.parameterTypes[2]
            val liveCallbackIsInterface = bytecode.findClass(liveCallbackType)?.isInterface == true

            secCaptchaV2.before {
                whenTrue(call(Captcha.shouldHideCaptchaPopup, param(0), param(1))) {
                    dismiss(param(2), secCallbackType, secCallbackIsInterface, "LIZJ")
                    returnVoid()
                }
            }
            secCaptchaLegacy.before {
                whenTrue(call(Captcha.shouldHideLegacyCaptchaPopup, param(0), param(1))) {
                    dismiss(param(2), legacyCallbackType, legacyCallbackIsInterface, "LIZJ")
                    returnVoid()
                }
            }
            liveCaptcha.before {
                whenTrue(call(Captcha.shouldHideCaptchaPopup, param(0), param(1))) {
                    dismiss(param(2), liveCallbackType, liveCallbackIsInterface, "LIZIZ")
                    returnVoid()
                }
            }
            turingDialogs.all.forEach { dialog ->
                dialog.before {
                    whenTrue(call(Captcha.shouldHideTuringPopup, param(0), param(2))) {
                        returnVoid()
                    }
                }
            }
        }
    }

private val secCaptchaV2 =
    method("secCaptchaV2") {
        name("popCaptchaV2")
        paramCount(5)
        returns(Type.Void)
        stringsStartingWith("popCaptchaV2 - riskInfo =")
        custom { owner == SEC_API }
    }

private val secCaptchaLegacy =
    method("secCaptchaLegacy") {
        name("popCaptcha")
        paramCount(3)
        returns(Type.Void)
        stringsStartingWith("popCaptcha - errorcode =")
        custom { owner == SEC_API }
    }

private val liveCaptcha =
    method("liveCaptcha") {
        name("popCaptchaV2")
        paramCount(4)
        returns(Type.Void)
        custom {
            owner == LIVE_HOST &&
                parameterTypes[0] == "Landroid/app/Activity;" &&
                parameterTypes[1] == "Ljava/lang/String;" &&
                parameterTypes[3] == "Landroidx/fragment/app/Fragment;"
        }
    }

private val turingDialogs =
    methods("turingDialogs") {
        name("showVerifyDialog")
        paramCount(3)
        returns(Type.Void)
        custom {
            owner == TURING &&
                parameterTypes[0] == "Landroid/app/Activity;" &&
                parameterTypes[2] == TURING_CALLBACK
        }
    }

/** Tells the puzzle callback the dialog is over, when the app supplied one. */
private fun CodeScope.dismiss(
    callback: ValueRef,
    type: String,
    isInterface: Boolean,
    name: String,
) {
    whenNotNull(callback) {
        if (isInterface) {
            callback.callInterface(type, name, "()V")
        } else {
            callback.callVirtual(type, name, "()V")
        }
    }
}
