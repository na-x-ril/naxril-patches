// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.playback

import app.reseam.patch.Type
import app.reseam.patch.after
import app.reseam.patch.before
import app.reseam.patch.dex.fieldRef
import app.reseam.patch.method
import app.reseam.patch.methods
import app.reseam.patch.patch
import app.reseam.patch.points
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.playback.bindings.ResumePlayback
import app.naxril.tiktok.settings.ResumePlaybackSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val CONTROLLER =
    "Lcom/ss/android/ugc/aweme/feed/controller/PlayerController;"
private const val CONTINUE_CONFIG =
    "Lcom/ss/android/ugc/aweme/feed/experiment/FeedPlayProgressContinueConfig;"
private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

val resumePlayback =
    patch(TikTokPatchStrings.resumePlayback) {
        description(TikTokPatchStrings.resumePlaybackDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Feed,
                TikTokStrings.sectionResume,
                ResumePlaybackSettings.resumePlayback,
                ResumePlaybackSettings.resumeStartSeconds,
                ResumePlaybackSettings.resumeEndSeconds,
            ),
        )

        execute {
            continueGate.before {
                whenTrue(call(ResumePlayback.shouldEnableContinue)) {
                    returnValue(
                        callStatic(
                            "java.lang.Boolean",
                            "valueOf",
                            "(Z)Ljava/lang/Boolean;",
                            bool(true),
                        )
                    )
                }
            }

            resumePosition.before { call(ResumePlayback.onResumeRequest, param(0)) }
            resumePosition
                .points {
                    invokeInterface {
                        owner("java/util/List")
                        name("contains")
                        params(Type.Object)
                        returns(Type.Boolean)
                    }
                }
                .all
                .firstOrNull()
                ?.next { resultOf(Type.Boolean) }
                ?.captureAs("allowed", Type.Boolean)
                ?.after {
                    capture("allowed")
                        .assign(call(ResumePlayback.allowResumeInThisFeed, capture("allowed")))
                }

            progress.before {
                call(ResumePlayback.onProgress, thisObject, param(0), param(1), param(2))
            }
            completed.all.forEach { method ->
                method.before { call(ResumePlayback.onCompleted, thisObject, param(0)) }
            }
        }
    }

private val continueGate =
    method("continueGate") {
        name("invoke")
        params()
        returns(Type.Object)
        custom {
            instructions.any {
                it.fieldRef?.definingClass == CONTINUE_CONFIG && it.fieldRef?.name == "enable"
            }
        }
    }

private val resumePosition =
    method("resumePosition") {
        returns(Type.Long)
        custom {
            parameterTypes.firstOrNull() == AWEME &&
                instructions.any {
                    it.fieldRef?.definingClass == CONTINUE_CONFIG &&
                        it.fieldRef?.name == "event_type_list"
                }
        }
    }

private val progress =
    method("progress") {
        name("onPlayProgressChange")
        params(Type.String, Type.Long, Type.Long)
        returns(Type.Void)
        custom { owner == CONTROLLER }
    }

private val completed =
    methods("completed") {
        name("onPlayCompleted")
        returns(Type.Void)
        custom {
            owner == CONTROLLER &&
                (parameterTypes == listOf(Type.String) ||
                    parameterTypes == listOf(Type.String, Type.Int))
        }
    }
