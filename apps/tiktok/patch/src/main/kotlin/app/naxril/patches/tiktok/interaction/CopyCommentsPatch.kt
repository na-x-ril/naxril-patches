// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.interaction

import app.reseam.patch.Type
import app.reseam.patch.after
import app.reseam.patch.before
import app.reseam.patch.dex.AccessFlags
import app.reseam.patch.dex.methodRef
import app.reseam.patch.method
import app.reseam.patch.methods
import app.reseam.patch.patch
import app.reseam.patch.points
import app.reseam.patch.reserveLocal
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.interaction.bindings.CommentCopy
import app.naxril.tiktok.settings.ContentSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val COMMENT = "Lcom/ss/android/ugc/aweme/comment/model/Comment;"
private const val CLIP_DATA = "Landroid/content/ClipData;"
private const val CERT = "Lcom/bytedance/bpea/basics/Cert;"

val copyComments =
    patch(TikTokPatchStrings.copyCommentsWithoutUsername) {
        description(TikTokPatchStrings.copyCommentsWithoutUsernameDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.ContentAndAppearance,
                TikTokStrings.sectionComments,
                ContentSettings.copyCommentsWithoutUsername,
            ),
        )

        execute {
            clipBuilder.before {
                param(0).assign(call(CommentCopy.copiedPrefix, param(0)))
            }

            // The second route joins the name and the comment before handing one string to a
            // plain clipboard helper. Replace that string with the comment's own text.
            val helper = clipboardHelper.method
            commentCopyCalls.all.forEach { target ->
                val textLocal = target.reserveLocal("commentText", Type.String)
                target
                    .points {
                        invokeVirtual {
                            owner(COMMENT)
                            name("getText")
                            params()
                            returns(Type.String)
                        }
                    }
                    .forEach {
                        next { resultOf(Type.String) }
                            .captureAs("commentText", Type.String)
                            .after { local(textLocal).assign(capture("commentText")) }
                    }

                val helperCalls =
                    if (helper.isStatic) {
                        target.points {
                            invokeStatic {
                                owner(helper.owner)
                                name(helper.name)
                                params(*helper.parameterTypes.toTypedArray())
                                returns(helper.returnType)
                            }
                        }
                    } else {
                        target.points {
                            invokeVirtual {
                                owner(helper.owner)
                                name(helper.name)
                                params(*helper.parameterTypes.toTypedArray())
                                returns(helper.returnType)
                            }
                        }
                    }
                helperCalls.forEach {
                    captureArgumentAs("copied", 1).before {
                        capture("copied").assign(
                            call(
                                CommentCopy.sanitizeCopiedCommentText,
                                capture("copied"),
                                local(textLocal),
                            )
                        )
                    }
                }
            }
        }
    }

// The comment sheet's Copy builds its ClipData through this static builder: the name prefix, the
// text and its emoji spans apart, with TikTok's own "copy_label" on the result.
private val clipBuilder =
    method("clipBuilder") {
        returns("Landroid/content/ClipData;")
        params(Type.String, Type.String, Type.List)
        flags(AccessFlags.STATIC)
        strings("copy_label")
        custom {
            instructions.any {
                it.methodRef?.definingClass == "Landroid/content/ClipData;" &&
                    it.methodRef?.name == "newPlainText"
            }
        }
    }

// The plain-text clipboard helper every other copy route calls.
private val clipboardHelper =
    method("clipboardHelper") {
        returns(Type.Void)
        params(Type.String, Type.String, Type.Context, CERT)
        custom {
            instructions.any {
                it.methodRef?.definingClass == CLIP_DATA && it.methodRef?.name == "newPlainText"
            }
        }
    }

// The menu methods that join the comment's name and text and hand the result to that helper.
private val commentCopyCalls =
    methods("commentCopyCalls") {
        calls(clipboardHelper)
        custom {
            instructions.any { it.methodRef?.definingClass == COMMENT && it.methodRef?.name == "getText" } &&
                instructions.any {
                    it.methodRef?.definingClass == COMMENT && it.methodRef?.name == "getUser"
                }
        }
    }
