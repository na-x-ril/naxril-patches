// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.interaction

import app.reseam.patch.Type
import app.reseam.patch.after
import app.reseam.patch.before
import app.reseam.patch.dex.fieldRef
import app.reseam.patch.dex.methodRef
import app.reseam.patch.dex.parameterTypes
import app.reseam.patch.dex.returnType
import app.reseam.patch.dex.stringValue
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.methods
import app.reseam.patch.methodTarget
import app.reseam.patch.patch
import app.reseam.patch.points
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.interaction.bindings.Handle
import app.naxril.tiktok.interaction.bindings.MentionText
import app.naxril.tiktok.interaction.bindings.UploadDate
import app.naxril.tiktok.settings.FeedSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val USER = "Lcom/ss/android/ugc/aweme/profile/model/User;"
private const val COMMENT = "Lcom/ss/android/ugc/aweme/comment/model/Comment;"
private const val POLL_INFO = "Lcom/ss/android/ugc/aweme/comment/model/PollInfo;"
private const val POLL_CELL = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/PollCell;"
private const val BASE_COMMENT_CELL =
    "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/BaseCommentCell;"
private const val RELATION_ASSEM =
    "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;"
private const val CELL_ROOT = "Lcom/ss/android/ugc/aweme/feed/VideoViewCellRootView;"
private const val TEXT_VIEW = "Landroid/widget/TextView;"
private const val MOTION_EVENT = "Landroid/view/MotionEvent;"
private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

val handleDetails =
    patch(TikTokPatchStrings.handleDetails) {
        description(TikTokPatchStrings.handleDetailsDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Feed,
                TikTokStrings.sectionName,
                FeedSettings.handleNames,
                FeedSettings.handleFeed,
                FeedSettings.handleComments,
                FeedSettings.copyHandle,
            ),
            section(
                TikTokSettingsPages.Feed,
                TikTokStrings.sectionRegion,
                FeedSettings.regionMode,
                FeedSettings.postTime,
                FeedSettings.compactTime,
                FeedSettings.dateFormat,
                FeedSettings.customDatePattern,
                FeedSettings.hourInDates,
            ),
        )

        execute {
            // @handle instead of the nickname on comments, search and share.
            userNickname.before {
                val name = call(Handle.displayName, thisObject)
                whenNotNull(name) { returnValue(name) }
            }

            // Comment time: after the cell writes its own time text, append date and region and
            // make the name copyable. The comment is re-read from the cell at the write site.
            val getter =
                commentDate.method.instructions
                    .firstOrNull { it.methodRef?.returnType == COMMENT }
                    ?.methodRef
            if (getter != null) {
                commentDate
                    .points {
                        invokeVirtual {
                            owner(TEXT_VIEW)
                            name("setText")
                            params(Type.CharSequence)
                            returns(Type.Void)
                        }
                    }
                    .forEach {
                        captureArgumentAs("commentView", 0).after {
                            val comment =
                                thisObject.callVirtual(
                                    getter.definingClass,
                                    getter.name,
                                    getter.proto,
                                )
                            call(Handle.decorateComment, comment, capture("commentView"))
                        }
                    }
            }

            // Poll time: the poll is the method's first parameter.
            pollDate
                .points {
                    invokeVirtual {
                        owner(TEXT_VIEW)
                        name("setText")
                        params(Type.CharSequence)
                        returns(Type.Void)
                    }
                }
                .forEach {
                    captureArgumentAs("pollView", 0).after {
                        call(Handle.decoratePoll, param(0), capture("pollView"))
                    }
                }

            // The feed header's root view and per-item bind: handle copy and the time view. The
            // header's constructor text is overwritten by its view-model state, so the time is
            // written on the view itself after each bind, as the source does.
            val timeViewId =
                listOf("tv_post_time", "tv_create_time", "time", "tvTime", "tv_time", "tv_date")
                    .firstNotNullOfOrNull { resources.id("id", it)?.toInt() }
                    ?: 0
            authorRoot.after {
                call(Handle.rememberAuthorRoot, thisObject, param(0))
                call(Handle.rememberFeedTime, thisObject, param(0), int(timeViewId))
            }
            authorItem.before { call(Handle.enterFeed) }
            authorItem.after {
                call(Handle.applyFeedTime, thisObject, param(0))
                call(Handle.decorateFeed, thisObject, param(0))
                call(Handle.leaveFeed)
            }

            // The comment bind marks its surface once, so the name renderer never walks the
            // stack for every comment cell.
            commentBind.all.forEach { bind ->
                bind.before { call(Handle.enterComments) }
                bind.after { call(Handle.leaveComments) }
            }

            // TikTok writes a reply's `@name > @name` line straight from Comment.replyToNickName,
            // bypassing User.getNickname(). Stamp that getter too, or the reply keeps the nickname.
            getReplyToNickName.after {
                returnValue(call(Handle.replyName, thisObject, result))
            }

            // A mention is built from the stamped name and then prefixed with the app's own "@". The
            // stamp already carries one, so drop it here and let the composer put back the single
            // "@": without this the inserted mention reads "@@handle".
            mentionInsert.before {
                val name = param(1)
                name.assign(call(MentionText.withoutLeadingAt, name))
            }

            // A hold that starts on a name must not start the feed cell's 2x speed-up.
            val cellClass = bytecode.findClass(CELL_ROOT) ?: error("The feed cell root is missing")
            val superClass = cellClass.superclass ?: error("The feed cell root has no superclass")
            cellTouch.before {
                whenTrue(call(Handle.blocksCellGesture, thisObject, param(0))) {
                    returnValue(
                        thisObject.callSuper(
                            superClass,
                            "dispatchTouchEvent",
                            "(Landroid/view/MotionEvent;)Z",
                            param(0),
                        )
                    )
                }
            }

        }
    }

private val commentBind =
    klass(BASE_COMMENT_CELL).methods("commentBind") {
        name("onBindItemView")
        returns(Type.Void)
    }

private val userNickname =
    method("userNickname") {
        name("getNickname")
        params()
        returns(Type.String)
        custom { owner == USER }
    }

private val getReplyToNickName =
    klass(COMMENT).method("getReplyToNickName") {
        params()
        returns(Type.String)
    }

private val authorRoot =
    method("authorRoot") {
        name("onViewCreated")
        params(Type.View)
        returns(Type.Void)
        custom { owner == RELATION_ASSEM }
    }

private val cellTouch =
    method("cellTouch") {
        name("dispatchTouchEvent")
        params(MOTION_EVENT)
        returns(Type.Boolean)
        custom { owner == CELL_ROOT }
    }

// The comment composer's mention insert: (int, name, uid, secUid[, tako]) -> boolean. The name it
// inserts is appended to a literal "@" by the method itself, and it builds a MentionSpan, which
// together pin it. Trill 46.9.3 drops the trailing boolean, so both shapes are accepted.
private val mentionInsert =
    method("mentionInsert") {
        returns(Type.Boolean)
        custom {
            val shapes =
                setOf(
                    listOf("I", "Ljava/lang/String;", "Ljava/lang/String;", "Ljava/lang/String;"),
                    listOf(
                        "I",
                        "Ljava/lang/String;",
                        "Ljava/lang/String;",
                        "Ljava/lang/String;",
                        "Z",
                    ),
                )
            parameterTypes.map { it.toString() } in shapes &&
                instructions.any { it.stringValue == "@" } &&
                instructions.any {
                    it.methodRef?.definingClass == MENTION_SPAN && it.methodRef?.name == "<init>"
                }
        }
    }

private const val MENTION_SPAN = "Lcom/ss/android/ugc/aweme/comment/widgets/MentionSpan;"

private val commentDate =
    methodTarget("commentDate") {
        val holder = bytecode.findClass(BASE_COMMENT_CELL)
            ?: error("The comment cell is missing")
        holder.methods.firstOrNull { method ->
            method.returnType == Type.Void &&
                method.instructions.any {
                    it.methodRef?.name == "getCreateTime" &&
                        (it.methodRef?.returnType == "I" || it.methodRef?.returnType == "J")
                } &&
                method.instructions.any {
                    it.methodRef?.definingClass == TEXT_VIEW && it.methodRef?.name == "setText"
                }
        } ?: error("The comment time bind was not found")
    }

private val pollDate =
    methodTarget("pollDate") {
        val holder = bytecode.findClass(POLL_CELL) ?: error("The poll cell is missing")
        holder.methods.firstOrNull { method ->
            method.returnType == Type.Void &&
                method.parameterTypes == listOf(POLL_INFO) &&
                method.instructions.any {
                    it.fieldRef?.definingClass == POLL_INFO && it.fieldRef?.name == "createTime"
                } &&
                method.instructions.any {
                    it.methodRef?.definingClass == TEXT_VIEW && it.methodRef?.name == "setText"
                }
        } ?: error("The poll time bind was not found")
    }

private val authorItem =
    methodTarget("authorItem") {
        val holder = bytecode.findClass(RELATION_ASSEM)
            ?: error("The author info component is missing")
        holder.methods.firstOrNull { method ->
            method.returnType == Type.Void &&
                method.parameterTypes == listOf(AWEME) &&
                method.instructions.any {
                    it.methodRef?.definingClass == RELATION_ASSEM &&
                        it.methodRef?.returnType == "V" &&
                        it.methodRef?.parameterTypes == listOf(AWEME)
                }
        } ?: error("The author item bind was not found")
    }
