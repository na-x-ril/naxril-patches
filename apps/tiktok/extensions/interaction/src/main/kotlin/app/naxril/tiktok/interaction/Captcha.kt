// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("Captcha")

package app.naxril.tiktok.interaction

import android.app.Activity
import app.reseam.runtime.Export
import app.naxril.tiktok.settings.PrivacySettings
import java.util.Locale
import org.json.JSONObject

private const val ACCOUNT_ACTIVITY_PREFIX = "com.ss.android.ugc.aweme.account."

@Export
fun shouldHideCaptchaPopup(activity: Activity?, riskInfo: String?): Boolean =
    decide(activity, riskInfo)

@Export
fun shouldHideLegacyCaptchaPopup(activity: Activity?, errorCode: Int): Boolean =
    decide(activity, null)

@Export
fun shouldHideTuringPopup(activity: Activity?, callback: Any?): Boolean {
    if (!decide(activity, turingRiskInfo())) return false
    dismissTuring(callback)
    return true
}

private fun decide(activity: Activity?, detail: String?): Boolean {
    if (!PrivacySettings.hideCaptcha.value) return false
    return !isAccountVerification(activity, detail)
}

private fun isAccountVerification(activity: Activity?, detail: String?): Boolean {
    if (activity?.javaClass?.name?.startsWith(ACCOUNT_ACTIVITY_PREFIX) == true) return true
    val route = activity?.intent?.dataString
    return isAccountRoute(route) || isAccountRoute(detail)
}

private fun isAccountRoute(value: String?): Boolean {
    if (value == null) return false
    val normalized = value.lowercase(Locale.ROOT)
    return normalized == "login" ||
        normalized == "passport" ||
        normalized == "sms" ||
        normalized == "twice_verify" ||
        normalized.contains("/passport/") ||
        normalized.contains("/login/") ||
        normalized.contains("\"passport\"") ||
        normalized.contains("\"login\"")
}

private fun turingRiskInfo(): String? =
    try {
        val turing = Class.forName("com.tts.oecverify.BdTuring")
        val instance = turing.getMethod("getInstance").invoke(null) ?: return null
        val config = instance.javaClass.getMethod("getConfig").invoke(instance) ?: return null
        config.javaClass.getMethod("getRiskInfo").invoke(config) as? String
    } catch (_: Throwable) {
        null
    }

private fun dismissTuring(callback: Any?) {
    if (callback == null) return
    try {
        callback.javaClass
            .getMethod("onFail", Int::class.javaPrimitiveType, JSONObject::class.java)
            .invoke(callback, 3, null)
    } catch (_: Throwable) {
        // The callback moved; leaving it alone is safer than crashing.
    }
}
