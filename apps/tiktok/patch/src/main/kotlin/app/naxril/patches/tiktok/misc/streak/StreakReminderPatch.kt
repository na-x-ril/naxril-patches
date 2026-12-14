// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.misc.streak

import app.reseam.patch.Type
import app.reseam.patch.appEntry
import app.reseam.patch.before
import app.reseam.patch.dex.Method
import app.reseam.patch.dex.Opcode
import app.reseam.patch.dex.fieldRef
import app.reseam.patch.dex.methodRef
import app.reseam.patch.dex.opcode
import app.reseam.patch.dex.parameterTypes
import app.reseam.patch.dex.returnType
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.settings.enabledWhile
import app.reseam.patch.settings.onAction
import app.reseam.patch.settings.onChange
import app.reseam.patch.settings.onEnabled
import app.reseam.patch.settings.onSummary
import app.reseam.patch.settings.onValidate
import app.reseam.patch.settings.section
import app.reseam.patch.settings.stored
import app.reseam.patch.types.FieldRef
import app.reseam.patch.types.MethodRef
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.settings.StreakSettings
import app.naxril.tiktok.settings.TikTokStrings
import app.naxril.tiktok.streak.bindings.StreakMessenger
import app.naxril.tiktok.streak.bindings.StreakRecipientPicker
import app.naxril.tiktok.streak.bindings.StreakReminder
import app.naxril.tiktok.streak.bindings.StreakStickers

private const val RECEIVER = "app.naxril.tiktok.streak.StreakReceiver"
private const val SEND_SERVICE = "app.naxril.tiktok.streak.StreakSendService"
private const val QUICK_REPLY_RECEIVER =
    "Lcom/ss/android/ugc/aweme/im/sdk/notification/PushQuickActionReceiver;"
private const val IM_CORE_PROXY =
    "Lcom/bytedance/ies/im/core/api/proxy/IIMCoreProxyService;"

private data class ReadyLookup(
    val core: MethodRef,
    val business: FieldRef,
    val chat: MethodRef,
    val sender: MethodRef,
)

val streakReminder =
    patch(TikTokPatchStrings.streakReminder) {
        description(TikTokPatchStrings.streakReminderDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            stored(StreakSettings.streakTime),
            section(
                TikTokSettingsPages.Misc,
                TikTokStrings.sectionStreak,
                StreakSettings.streakReminder,
                StreakSettings.streakRecipients,
                StreakSettings.streakRecipientPick,
                StreakSettings.streakPickTime,
                StreakSettings.streakDelivery,
                StreakSettings.streakMessageType,
                StreakSettings.streakMessage,
                StreakSettings.streakStickerPick,
                StreakSettings.streakSendNow,
                StreakSettings.streakResetState,
                StreakSettings.streakNotificationSettings,
            ),
        )

        execute {
            manifest.edit {
                val declared =
                    findByTag("uses-permission").mapNotNull { it["android:name"] }.toSet()
                mapOf(
                        "android.permission.RECEIVE_BOOT_COMPLETED" to null,
                        "android.permission.SCHEDULE_EXACT_ALARM" to "32",
                        "android.permission.USE_EXACT_ALARM" to null,
                        "android.permission.FOREGROUND_SERVICE" to null,
                        "android.permission.FOREGROUND_SERVICE_DATA_SYNC" to null,
                    )
                    .forEach { (name, maxSdk) ->
                        if (name in declared) return@forEach
                        val permission =
                            createElement("uses-permission").apply {
                                this["android:name"] = name
                                if (maxSdk != null) this["android:maxSdkVersion"] = maxSdk
                            }
                        root.insertBefore(permission, root.children.first())
                    }

                val application = findByTag("application").singleOrNull()
                    ?: error("Streak reminder: the manifest has no application")
                if (findByTag("receiver").none { it["android:name"] == RECEIVER }) {
                    val receiver =
                        createElement("receiver").apply {
                            this["android:name"] = RECEIVER
                            this["android:enabled"] = "false"
                            this["android:exported"] = "false"
                        }
                    val filter = createElement("intent-filter")
                    listOf(
                        "android.intent.action.BOOT_COMPLETED",
                        "android.intent.action.MY_PACKAGE_REPLACED",
                        "android.intent.action.TIME_SET",
                        "android.intent.action.TIMEZONE_CHANGED",
                    ).forEach { action ->
                        filter.appendChild(
                            createElement("action").apply { this["android:name"] = action }
                        )
                    }
                    receiver.appendChild(filter)
                    application.appendChild(receiver)
                }
                if (findByTag("service").none { it["android:name"] == SEND_SERVICE }) {
                    val service =
                        createElement("service").apply {
                            this["android:name"] = SEND_SERVICE
                            this["android:exported"] = "false"
                            this["android:foregroundServiceType"] = "dataSync"
                        }
                    application.appendChild(service)
                }
            }

            val lookup =
                readyLookupIn(quickReplySend.method).getOrElse {
                    error("Streak reminder: the quick reply changed, ${it.message}")
                }
            StreakMessenger.messagingReady.implement {
                val core = callStatic(lookup.core.definingClass, lookup.core.name, lookup.core.proto)
                whenNotNull(core) {
                    val chat =
                        core.callInterface(
                            lookup.chat.definingClass,
                            lookup.chat.name,
                            lookup.chat.proto,
                            staticField(lookup.business),
                        )
                    whenNotNull(chat) {
                        val sender =
                            chat.callInterface(
                                lookup.sender.definingClass,
                                lookup.sender.name,
                                lookup.sender.proto,
                            )
                        whenNotNull(sender) { returnTrue() }
                    }
                }
                returnFalse()
            }

            appEntry { StreakReminder.onAppEntry(application) }

            onResume.before { call(StreakReminder.onAppVisible, thisObject) }

            enabledWhile(StreakSettings.streakRecipients, StreakSettings.streakReminder)
            enabledWhile(StreakSettings.streakRecipientPick, StreakSettings.streakReminder)
            enabledWhile(StreakSettings.streakPickTime, StreakSettings.streakReminder)
            enabledWhile(StreakSettings.streakDelivery, StreakSettings.streakReminder)
            enabledWhile(StreakSettings.streakMessageType, StreakSettings.streakReminder)
            enabledWhile(StreakSettings.streakMessage, StreakSettings.streakReminder)
            enabledWhile(StreakSettings.streakStickerPick, StreakSettings.streakReminder)
            onEnabled(StreakSettings.streakMessage) { returnValue(StreakStickers.textMode()) }
            onEnabled(StreakSettings.streakStickerPick) { returnValue(StreakStickers.stickerMode()) }

            onSummary(StreakSettings.streakReminder) {
                returnValue(StreakReminder.status(context))
            }
            onSummary(StreakSettings.streakPickTime) {
                returnValue(StreakReminder.timeText())
            }
            onSummary(StreakSettings.streakStickerPick) {
                returnValue(StreakStickers.title(context))
            }
            onValidate(StreakSettings.streakRecipients) {
                returnValue(StreakReminder.problemWithRecipients(value))
            }
            onChange(StreakSettings.streakReminder) {
                StreakReminder.settingsChanged(activity)
            }
            onChange(StreakSettings.streakTime) {
                StreakReminder.timeChanged(activity)
            }
            onChange(StreakSettings.streakMessageType) {
                StreakReminder.messageTypeChanged(activity)
            }
            onAction(StreakSettings.streakPickTime) {
                StreakReminder.pickTime(activity)
            }
            onAction(StreakSettings.streakRecipientPick) {
                StreakRecipientPicker.pickRecipients(activity)
            }
            onAction(StreakSettings.streakStickerPick) {
                StreakStickers.pick(activity)
            }
            onAction(StreakSettings.streakSendNow) {
                StreakReminder.sendNow(activity)
            }
            onAction(StreakSettings.streakResetState) {
                StreakReminder.resetState(activity)
            }
            onAction(StreakSettings.streakNotificationSettings) {
                StreakReminder.openNotificationSettings(activity)
            }
        }
    }

private val quickReplySend =
    method("quickReplySend") {
        inClass(klass(QUICK_REPLY_RECEIVER))
        strings("conv_id", "reply_text")
    }

/**
 * The quick reply's own sender lookup: the IM core, the chat business on it, and that business's
 * sender. The extension's readiness check gets this same path, so it asks what the receiver asks.
 */
private fun readyLookupIn(method: Method): Result<ReadyLookup> {
    val instructions = method.instructions
    val business =
        instructions.firstNotNullOfOrNull { instruction ->
            instruction.takeIf { it.opcode == Opcode.SGET_OBJECT }
                ?.fieldRef
                ?.takeIf { it.name == "TIKTOK_SOCIAL_IM" }
        } ?: return Result.failure(IllegalStateException("no TIKTOK_SOCIAL_IM read"))
    val chats =
        instructions.withIndex().filter { (_, instruction) ->
            instruction.opcode == Opcode.INVOKE_INTERFACE &&
                instruction.methodRef?.let {
                    it.definingClass == IM_CORE_PROXY &&
                        it.parameterTypes == listOf(business.fieldType) &&
                        it.returnType.startsWith("L")
                } == true
        }
    if (chats.size != 1) {
        return Result.failure(IllegalStateException("${chats.size} chat lookups on the IM core"))
    }
    val (chatIndex, chatCall) = chats.single()
    val chat = chatCall.methodRef!!
    val core =
        instructions.subList(0, chatIndex).lastOrNull { instruction ->
            instruction.opcode == Opcode.INVOKE_STATIC &&
                instruction.methodRef?.let {
                    it.parameterTypes.isEmpty() && it.returnType == IM_CORE_PROXY
                } == true
        }?.methodRef
            ?: return Result.failure(IllegalStateException("no IM core getter before the chat lookup"))
    val sender =
        instructions.subList(chatIndex + 1, minOf(instructions.size, chatIndex + 6)).firstOrNull {
            instruction ->
            instruction.opcode == Opcode.INVOKE_INTERFACE &&
                instruction.methodRef?.let {
                    it.definingClass == chat.returnType &&
                        it.parameterTypes.isEmpty() &&
                        it.returnType.startsWith("L")
                } == true
        }?.methodRef
            ?: return Result.failure(IllegalStateException("no sender asked for after the chat lookup"))
    return Result.success(ReadyLookup(core, business, chat, sender))
}

private val baseActivity = klass("com.bytedance.ies.foundation.activity.BaseActivity")

private val onResume =
    baseActivity.method("onResume") {
        params()
        returns(Type.Void)
    }
