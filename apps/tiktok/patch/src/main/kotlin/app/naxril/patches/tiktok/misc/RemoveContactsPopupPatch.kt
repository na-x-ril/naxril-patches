// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.misc

import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.interaction.bindings.ContactsGuard
import app.naxril.tiktok.interaction.bindings.Translation
import app.naxril.tiktok.settings.PrivacySettings
import app.naxril.tiktok.settings.TikTokStrings
import app.reseam.patch.ExtMethod
import app.reseam.patch.PatchRuntime
import app.reseam.patch.Type
import app.reseam.patch.before
import app.reseam.patch.dex.AccessFlags
import app.reseam.patch.methods
import app.reseam.patch.patch
import app.reseam.patch.points
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.section
import app.reseam.patch.skipWhen
import app.reseam.patch.types.MethodRef

private const val READ_CONTACTS = "android.permission.READ_CONTACTS"
private const val CONTACTS_DIALOG = "follow_your_friends_dialog"
private const val FACEBOOK_EMAIL_DIALOG = "access_facebook_email_dialog"
private const val POPUP_MANAGER = "Lcom/bytedance/poplayer/core/PopupManager;"

private const val STRING = "Ljava/lang/String;"
private const val STRING_ARRAY = "[Ljava/lang/String;"
private const val CONTEXT = "android/content/Context"
private const val CONTEXT_WRAPPER = "android/content/ContextWrapper"
private const val ACTIVITY = "android/app/Activity"
private const val FRAGMENT = "android/app/Fragment"
private const val ANDROIDX_FRAGMENT = "androidx/fragment/app/Fragment"
private const val ACTIVITY_DESCRIPTOR = "Landroid/app/Activity;"

/**
 * Every TikTok permission gate that loads READ_CONTACTS and answers with a boolean. Matching by
 * shape, not by R8 name, keeps the guard working across builds.
 */
private val permissionChecks =
    methods("contactsPermissionChecks") {
        params(ACTIVITY_DESCRIPTOR, Type.String, Type.Boolean)
        returns(Type.Boolean)
        flags(AccessFlags.STATIC)
        strings(READ_CONTACTS)
    }

/** Every "is this relation platform authorized?" answer that mentions CONTACT. */
private val contactAuthStates =
    methods("contactAuthStates") {
        paramCount(1)
        returns(Type.Boolean)
        flags(AccessFlags.STATIC)
        accesses { name("CONTACT") }
    }

/** The cold-start relation-auth dialog builders; the platform enum is their second parameter. */
private val relationAuthDialogs =
    methods("relationAuthDialogs") {
        paramCount(5)
        returns(Type.Object)
        strings(FACEBOOK_EMAIL_DIALOG)
    }

/** Every PopupManager call that can show a keyed dialog, checked at the key itself. */
private val popupDialogCallers =
    methods("contactsDialogPopupCallers") {
        calls {
            owner(POPUP_MANAGER)
            paramCount(3)
            hasParam(Type.String)
            returns(Type.Void)
        }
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
            // Block at the platform boundary: every permission check, request, and rationale call
            // in the app now goes through the guard, whatever R8 names the surrounding methods.
            val redirected =
                listOf(
                    redirect(CONTEXT, "checkPermission", "(${STRING}II)I", ContactsGuard.checkPermission),
                    redirect(CONTEXT_WRAPPER, "checkPermission", "(${STRING}II)I", ContactsGuard.checkPermission),
                    redirect(CONTEXT, "checkSelfPermission", "($STRING)I", ContactsGuard.checkSelfPermission),
                    redirect(CONTEXT_WRAPPER, "checkSelfPermission", "($STRING)I", ContactsGuard.checkSelfPermission),
                    redirect(ACTIVITY, "checkSelfPermission", "($STRING)I", ContactsGuard.checkSelfPermission),
                    redirect(
                        "androidx/core/content/ContextCompat",
                        "checkSelfPermission",
                        "(L$CONTEXT;$STRING)I",
                        ContactsGuard.checkSelfPermission,
                    ),
                    redirect(
                        "androidx/core/app/ActivityCompat",
                        "checkSelfPermission",
                        "(L$CONTEXT;$STRING)I",
                        ContactsGuard.checkSelfPermission,
                    ),
                    redirect(
                        ACTIVITY,
                        "shouldShowRequestPermissionRationale",
                        "($STRING)Z",
                        ContactsGuard.shouldShowRationale,
                    ),
                    redirect(
                        "androidx/core/app/ActivityCompat",
                        "shouldShowRequestPermissionRationale",
                        "(L$ACTIVITY;$STRING)Z",
                        ContactsGuard.shouldShowRationale,
                    ),
                    redirect(
                        ANDROIDX_FRAGMENT,
                        "shouldShowRequestPermissionRationale",
                        "($STRING)Z",
                        ContactsGuard.fragmentShouldShowRationale,
                    ),
                    redirect(ACTIVITY, "requestPermissions", "(${STRING_ARRAY}I)V", ContactsGuard.requestPermissions),
                    redirect(
                        "androidx/core/app/ActivityCompat",
                        "requestPermissions",
                        "(L$ACTIVITY;${STRING_ARRAY}I)V",
                        ContactsGuard.requestPermissions,
                    ),
                    redirect(
                        ANDROIDX_FRAGMENT,
                        "requestPermissions",
                        "(${STRING_ARRAY}I)V",
                        ContactsGuard.fragmentRequestPermissions,
                    ),
                    redirect(
                        "androidx/core/app/FragmentCompat",
                        "requestPermissions",
                        "(L$ANDROIDX_FRAGMENT;${STRING_ARRAY}I)V",
                        ContactsGuard.fragmentRequestPermissions,
                    ),
                    redirect(
                        FRAGMENT,
                        "requestPermissions",
                        "(${STRING_ARRAY}I)V",
                        ContactsGuard.legacyFragmentRequestPermissions,
                    ),
                ).sum()

            // In-app guards stay as a second layer: they stop the dialog before it reaches any of
            // the platform calls above, and they cover flows that bypass the permission APIs.
            gate(PrivacySettings.removeContactsPopup) {
                permissionChecks.forEach {
                    before {
                        whenEqual(param(1), string(READ_CONTACTS)) {
                            returnValue(bool(true))
                        }
                    }
                }
                contactAuthStates.forEach {
                    before {
                        whenTrue(call(Translation.shouldSkipContactAuth, param(0))) {
                            returnTrue()
                        }
                    }
                }
                relationAuthDialogs.forEach {
                    before {
                        whenTrue(call(Translation.shouldSkipContactAuth, param(1))) {
                            returnNull()
                        }
                    }
                }
            }

            // The sheet is shown from more than one place. Filter every PopupManager call by its
            // key, not just the one method that happens to contain the key string.
            popupDialogCallers
                .points {
                    invokeStatic {
                        owner(POPUP_MANAGER)
                        paramCount(3)
                        hasParam(Type.String)
                        returns(Type.Void)
                    }
                }
                .forEach {
                    captureArgumentAs("dialogKey", 1, Type.String).skipWhen {
                        call(Translation.shouldSkipContactsDialog, capture("dialogKey"))
                    }
                }

            log.info("Guarded contacts permission at $redirected call sites")
        }
    }

private fun PatchRuntime.redirect(owner: String, name: String, proto: String, to: ExtMethod): Int =
    bytecode.redirectCalls(MethodRef("L$owner;", name, proto), to)
