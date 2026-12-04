// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.misc

import app.reseam.patch.Type
import app.reseam.patch.before
import app.reseam.patch.dex.AccessFlags
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.points
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.interaction.bindings.Translation
import app.naxril.tiktok.settings.PrivacySettings
import app.naxril.tiktok.settings.TikTokStrings

private const val READ_CONTACTS = "android.permission.READ_CONTACTS"
private const val CONTACTS_DIALOG = "follow_your_friends_dialog"
private const val POPUP_MANAGER = "Lcom/bytedance/poplayer/core/PopupManager;"
private const val RELATION_AUTH_DIALOG =
    "Lcom/ss/android/ugc/aweme/relation/auth/pipeline/common/RelationAuthDialogControl;"

/**
 * TikTok's shared permission check. The friends onboarding calls it with READ_CONTACTS and only
 * shows the contacts dialog when the answer is false.
 */
private val permissionCheck =
    method("contactsPermissionCheck") {
        name("LJI")
        params("Landroid/app/Activity;", Type.String, Type.Boolean)
        returns(Type.Boolean)
        flags(AccessFlags.STATIC)
    }

/**
 * TikTok's "is this platform already authorized?" answer. Returning true for CONTACT keeps the
 * relation-auth pipeline from scheduling the contacts "open settings" dialog at all.
 */
private val contactAuthState =
    method("contactAuthState") {
        name("LIZ")
        paramCount(1)
        returns(Type.Boolean)
        flags(AccessFlags.STATIC)
        accesses { name("CONTACT") }
    }

/**
 * The cold-start relation-auth dialog builder. Its second parameter is the platform enum
 * (CONTACT / FACEBOOK / ...), so it is the last place the contacts sheet can be stopped.
 */
private val relationAuthDialog =
    method("relationAuthDialog") {
        inClass(klass(RELATION_AUTH_DIALOG))
        // R8 names this entry LJ on musically 48.0.2 and LJIIIIZZ on trill 46.9.3.
        paramCount(5)
        returns(Type.Object)
    }

/** The method that actually opens the contacts onboarding sheet; only its name moves between builds. */
private val contactsDialogHost =
    method("contactsDialogHost") {
        params(Type.Int, "Lkotlin/Pair;")
        returns(Type.Void)
        strings(CONTACTS_DIALOG)
    }

val removeContactsPopup =
    patch(TikTokPatchStrings.removeContactsPopup) {
        description(TikTokPatchStrings.removeContactsPopupDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Privacy,
                TikTokStrings.sectionContacts,
                PrivacySettings.removeContactsPopup,
            ),
        )

        execute {
            gate(PrivacySettings.removeContactsPopup) {
                permissionCheck.before {
                    whenEqual(param(1), string(READ_CONTACTS)) {
                        returnValue(bool(true))
                    }
                }
                contactAuthState.before {
                    whenTrue(call(Translation.shouldSkipContactAuth, param(0))) {
                        returnTrue()
                    }
                }
                relationAuthDialog.before {
                    whenTrue(call(Translation.shouldSkipContactAuth, param(1))) {
                        returnNull()
                    }
                }
            }

            // Second guard, on the call that actually shows the sheet. Rather than trusting the
            // permission check alone, the exact dialog key is filtered at its PopupManager call.
            contactsDialogHost
                .points {
                    invokeStatic {
                        owner(POPUP_MANAGER)
                        name("LJIJI")
                        hasParam(Type.String)
                    }
                }
                .forEach {
                    captureArgumentAs("dialogKey", 1, Type.String).before {
                        whenTrue(call(Translation.shouldSkipContactsDialog, capture("dialogKey"))) {
                            returnVoid()
                        }
                    }
                }
        }
    }
