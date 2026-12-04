// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("Translation")

package app.naxril.tiktok.interaction

import app.reseam.runtime.Export
import app.naxril.tiktok.settings.ContentSettings
import app.naxril.tiktok.settings.PrivacySettings

/** Blocks the exact dialog key TikTok uses for the contacts onboarding sheet. */
@Export
fun shouldSkipContactsDialog(key: String?): Boolean =
    PrivacySettings.removeContactsPopup.value && key == "follow_your_friends_dialog"

/** True for TikTok's CONTACT platform, which drives its "open settings" contacts dialog. */
@Export
fun shouldSkipContactAuth(platform: Any?): Boolean =
    PrivacySettings.removeContactsPopup.value &&
        platform is Enum<*> &&
        platform.name == "CONTACT"

/**
 * Sends a freshly loaded comment list through TikTok's own batch translator.
 *
 * [response] is the `CommentItemList` TikTok just parsed. [batchOwner] and [batchName] are read at
 * patch time because R8 renames the manager class and its method between musically and trill; the
 * method shape is `(List, context, boolean)` and the context may be null.
 */
@Export
fun translateLoadedComments(
    response: Any?,
    batchOwner: String?,
    batchName: String?,
) {
    if (!ContentSettings.alwaysTranslateComments.value) return
    if (response == null || batchOwner == null || batchName == null) return
    try {
        val comments = commentItems(response) ?: return
        if (comments.isEmpty()) return
        val binaryName =
            batchOwner.removePrefix("L").removeSuffix(";").replace('/', '.')
        val owner = Class.forName(binaryName)
        val batch =
            owner.declaredMethods.first { method ->
                method.name == batchName &&
                    method.parameterTypes.size == 3 &&
                    java.util.List::class.java.isAssignableFrom(method.parameterTypes[0])
            }
        batch.isAccessible = true
        batch.invoke(null, comments, null, false)
    } catch (_: Throwable) {
        // A renamed member leaves TikTok's own list untouched. Never break the comment sheet.
    }
}

private fun commentItems(response: Any): List<*>? {
    var type: Class<*>? = response.javaClass
    while (type != null) {
        val field =
            type.declaredFields.firstOrNull { field ->
                field.name == "items" && java.util.List::class.java.isAssignableFrom(field.type)
            }
        if (field != null) {
            field.isAccessible = true
            return field.get(response) as? List<*>
        }
        type = type.superclass
    }
    return null
}
