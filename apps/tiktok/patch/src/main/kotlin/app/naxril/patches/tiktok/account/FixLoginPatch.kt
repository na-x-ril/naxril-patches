// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.account

import app.reseam.patch.Type
import app.reseam.patch.alwaysReturn
import app.reseam.patch.classTarget
import app.reseam.patch.field
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.patch
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES

private const val REDIRECT_ACTIVITY = "net.openid.appauth.RedirectUriReceiverActivity"
private val GOOGLE_REDIRECT_SCHEMES =
    listOf(
        "com.googleusercontent.apps.1096011445005-hq09eeljhg5u0ilbnces8uru7p3t6s4k",
        "com.googleusercontent.apps.1096011445005-qqsj3hcu9s53dv6pbdrl6vs8ls649v01",
    )

// Google Play services and the Facebook app both check TikTok's signing certificate and refuse
// sign-in for any certificate but TikTok's own. The browser fallback does not see the certificate.
val fixLogin =
    patch(TikTokPatchStrings.fixLogin) {
        description(TikTokPatchStrings.fixLoginDescription)
        compatibleWith(*TIKTOK_PACKAGES)

        execute {
            googlePlayServicesAvailable.alwaysReturn(false)
            facebookAppAllowed.alwaysReturn(false)
            facebookAppTokenAllowed.alwaysReturn(false)

            manifest.edit {
                val activity = findByAttribute("android:name", REDIRECT_ACTIVITY).firstOrNull()
                val filter = activity?.children?.firstOrNull { it.tag == "intent-filter" } ?: return@edit
                val existing =
                    filter.children
                        .filter { it.tag == "data" }
                        .mapNotNull { it["android:scheme"] }
                        .toSet()
                GOOGLE_REDIRECT_SCHEMES.filterNot { it in existing }.forEach { scheme ->
                    filter.appendChild(
                        createElement("data").apply { this["android:scheme"] = scheme }
                    )
                }
            }
        }
    }

private val googlePlayServicesAvailable =
    klass("com.bytedance.lobby.google.GoogleAuth").method("isAvailable") {
        returns(Type.Boolean)
    }

private val loginRequestBehavior =
    klass("com.facebook.login.LoginClient\$Request").field("loginBehavior")

private val facebookLoginBehavior =
    classTarget("facebookLoginBehavior") {
        bytecode.findClass(loginRequestBehavior.type)
            ?: error("The Facebook login behavior is missing")
    }

private val facebookAppAllowed =
    facebookLoginBehavior.method("allowsKatanaAuth") { returns(Type.Boolean) }

private val facebookAppTokenAllowed =
    facebookLoginBehavior.method("allowsGetTokenAuth") { returns(Type.Boolean) }
