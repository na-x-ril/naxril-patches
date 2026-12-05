// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("ContactsGuard")

package app.naxril.tiktok.interaction

import android.app.Activity
import android.app.Fragment
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.fragment.app.Fragment as AndroidXFragment
import app.naxril.tiktok.settings.PrivacySettings
import app.reseam.runtime.Export

private const val READ_CONTACTS = "android.permission.READ_CONTACTS"
private const val WRITE_CONTACTS = "android.permission.WRITE_CONTACTS"

private fun contactsBlocked(permission: String): Boolean =
    PrivacySettings.removeContactsPopup.value &&
        (permission == READ_CONTACTS || permission == WRITE_CONTACTS)

private fun granted(count: Int) = IntArray(count) { PackageManager.PERMISSION_GRANTED }

private fun hasContacts(permissions: Array<String>) = permissions.any(::contactsBlocked)

private fun withoutContacts(permissions: Array<String>) = permissions.filterNot(::contactsBlocked)

/** Answers "granted" to contact permission checks, so the app never starts an onboarding flow. */
@Export
fun checkPermission(context: Context, permission: String, pid: Int, uid: Int): Int =
    if (contactsBlocked(permission)) PackageManager.PERMISSION_GRANTED
    else context.checkPermission(permission, pid, uid)

/** Same check through the support-lib and platform helpers. */
@Export
fun checkSelfPermission(context: Context, permission: String): Int =
    if (contactsBlocked(permission)) PackageManager.PERMISSION_GRANTED
    else context.checkSelfPermission(permission)

/** A contact permission has no rationale to show once its dialogs are off. */
@Export
fun shouldShowRationale(activity: Activity, permission: String): Boolean =
    if (contactsBlocked(permission)) false
    else activity.shouldShowRequestPermissionRationale(permission)

/** Same rationale check on a support fragment. */
@Export
fun fragmentShouldShowRationale(fragment: AndroidXFragment, permission: String): Boolean =
    if (contactsBlocked(permission)) false
    else fragment.shouldShowRequestPermissionRationale(permission)

/**
 * Drops contact permissions from a request. A contacts-only request completes at once with a
 * granted result, so no system dialog appears and no callback is left waiting.
 */
@Export
fun requestPermissions(activity: Activity, permissions: Array<String>, requestCode: Int) {
    if (!PrivacySettings.removeContactsPopup.value || !hasContacts(permissions)) {
        activity.requestPermissions(permissions, requestCode)
        return
    }
    val remaining = withoutContacts(permissions)
    if (remaining.isEmpty()) {
        deliverResult {
            activity.onRequestPermissionsResult(requestCode, permissions, granted(permissions.size))
        }
    } else {
        activity.requestPermissions(remaining.toTypedArray(), requestCode)
    }
}

/** Same request filter on a support fragment. */
@Export
fun fragmentRequestPermissions(
    fragment: AndroidXFragment,
    permissions: Array<String>,
    requestCode: Int,
) {
    if (!PrivacySettings.removeContactsPopup.value || !hasContacts(permissions)) {
        fragment.requestPermissions(permissions, requestCode)
        return
    }
    val remaining = withoutContacts(permissions)
    if (remaining.isEmpty()) {
        deliverResult {
            fragment.onRequestPermissionsResult(requestCode, permissions, granted(permissions.size))
        }
    } else {
        fragment.requestPermissions(remaining.toTypedArray(), requestCode)
    }
}

/** Same request filter on a platform fragment. */
@Export
fun legacyFragmentRequestPermissions(
    fragment: Fragment,
    permissions: Array<String>,
    requestCode: Int,
) {
    if (!PrivacySettings.removeContactsPopup.value || !hasContacts(permissions)) {
        fragment.requestPermissions(permissions, requestCode)
        return
    }
    val remaining = withoutContacts(permissions)
    if (remaining.isEmpty()) {
        deliverResult {
            fragment.onRequestPermissionsResult(requestCode, permissions, granted(permissions.size))
        }
    } else {
        fragment.requestPermissions(remaining.toTypedArray(), requestCode)
    }
}

/**
 * Calls a permission callback on the next main-loop turn. A suspend based flow registers its
 * continuation after requestPermissions returns; completing it inside the call leaves the
 * continuation null and crashes the relation-auth pipeline.
 */
private fun deliverResult(callback: () -> Unit) {
    Handler(Looper.getMainLooper()).post {
        runCatching(callback).onFailure {
        }
    }
}
