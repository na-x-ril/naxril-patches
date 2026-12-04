// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.misc

import app.reseam.patch.Type
import app.reseam.patch.after
import app.reseam.patch.alwaysReturn
import app.reseam.patch.dex.AccessFlags
import app.reseam.patch.dex.methodRef
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.interaction.bindings.Translation
import app.naxril.tiktok.settings.ContentSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val COMMENT_TRANSLATION_KEY = "key_is_comment_translation_on"
private const val COMMENT_ITEM_LIST = "Lcom/ss/android/ugc/aweme/comment/model/CommentItemList;"
private const val MULTI_TRANSLATION_BODY =
    "Lcom/ss/android/ugc/aweme/comment/translation/MultiTranslationBody;"

/**
 * The getter TikTok asks before it auto-translates a comment. R8 renames the owning class between
 * musically and trill, but keeps this method name, key, and signature on both.
 */
private val commentTranslationGate =
    method("commentTranslationGate") {
        name("LIZLLL")
        params()
        returns(Type.Boolean)
        strings(COMMENT_TRANSLATION_KEY)
    }

/** TikTok's own batch translator entry: `(List<Comment>, context, boolean) -> void`. */
private val commentBatchStart =
    method("commentBatchStart") {
        name("LJ")
        paramCount(3)
        param(0, "Ljava/util/List;")
        returns(Type.Void)
        flags(AccessFlags.STATIC)
        custom { instructions.any { it.methodRef?.definingClass == MULTI_TRANSLATION_BODY } }
    }

/** The method TikTok calls with the parsed comment list; its name changes between builds. */
private val commentListLoaded =
    method("commentListLoaded") {
        returns(Type.Void)
        param(0, COMMENT_ITEM_LIST)
        accesses {
            owner(COMMENT_ITEM_LIST)
            name("lazySplitItemsParseTask")
        }
        accesses {
            owner(COMMENT_ITEM_LIST)
            name("items")
        }
    }

val alwaysTranslateComments =
    patch(TikTokPatchStrings.alwaysTranslateComments) {
        description(TikTokPatchStrings.alwaysTranslateCommentsDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.ContentAndAppearance,
                TikTokStrings.sectionComments,
                ContentSettings.alwaysTranslateComments,
            ),
        )

        execute {
            gate(ContentSettings.alwaysTranslateComments) {
                commentTranslationGate.alwaysReturn(true)
                commentListLoaded.after {
                    call(
                        Translation.translateLoadedComments,
                        param(0),
                        string(commentBatchStart.owner),
                        string(commentBatchStart.name),
                    )
                }
            }
        }
    }
