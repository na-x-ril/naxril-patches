// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later
//
// Derived from HushFeed's StreakMessenger.java and AutoStreak.java,
// Copyright 2026 Hushfeed contributors, GPL-3.0.

@file:JvmName("StreakMessenger")

package app.naxril.tiktok.streak

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.naxril.bundle.Logger
import app.reseam.runtime.Export
import org.json.JSONObject
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val SERVICE_MANAGER = "com.ss.android.ugc.aweme.framework.services.ServiceManager"
private const val IM_SERVICE = "com.ss.android.ugc.aweme.im.service.IIMService"
private const val IM_START_TASK =
    "com.ss.android.ugc.aweme.im.service.provider.IMService\$IdleTask"
private const val IM_PROXY = "com.ss.android.ugc.aweme.im.IMProxyImpl"
private const val QUICK_REPLY_RECEIVER =
    "com.ss.android.ugc.aweme.im.sdk.notification.PushQuickActionReceiver"
private const val REPLY_EXTRA = "reply_content_str"

private const val ACCOUNT_WAIT_MILLIS = 15_000L
private const val KICK_AFTER_MILLIS = 5_000L
private const val POLL_MILLIS = 400L
private const val SETTLE_MILLIS = 8_000L

@Volatile internal var startedHere = false

internal class UnconfirmedDelivery(cause: Throwable) :
    Exception("TikTok ran the reply, but its dispatch outcome is unknown", cause)

internal class CancelledDelivery : Exception("The streak send was cancelled")

/**
 * Whether TikTok's messaging can take a message now. The patch replaces this body with the quick
 * reply receiver's own sender lookup; the two parameters only reserve registers for that code.
 */
@Suppress("UNUSED_PARAMETER")
@Export
fun messagingReady(core: Any?, chat: Any?): Boolean = false

/** A chat to message: its TikTok conversation id and the account it belongs to. */
internal data class Contact(val uid: String, val name: String?)

/** A message contact for the recipient picker: handle, nickname, avatar url, mutual-follow flag. */
internal data class MessageContact(
    val handle: String,
    val nickname: String?,
    val avatarUrl: String?,
    val mutual: Boolean,
)

/** Starts TikTok's IM service, creating it on first use. */
internal fun startMessaging(): Any? =
    try {
        val managerClass = Class.forName(SERVICE_MANAGER)
        val manager = managerClass.getMethod("get").invoke(null)
        managerClass
            .getMethod("getService", Class::class.java)
            .invoke(manager, Class.forName(IM_SERVICE))
    } catch (error: Throwable) {
        Logger.info(error) { "Streak: IM service unavailable" }
        null
    }

/**
 * Sets messaging up the way a launch does when this process has no launch. A launch hands the IM
 * service a host proxy through IMProxyImpl; initIM starts the SDK. Without it the quick reply
 * drops a message silently.
 */
internal fun initializeMessaging(service: Any?) {
    if (service == null) return
    try {
        val serviceType = Class.forName(IM_SERVICE)
        val proxy = AtomicReference<Any?>()
        val catcher =
            Proxy.newProxyInstance(serviceType.classLoader, arrayOf(serviceType)) { _, method, args ->
                if (method.name == "initialize" && args?.size == 1) proxy.set(args[0])
                defaultValue(method.returnType)
            }
        val handOver = Class.forName(IM_PROXY).getDeclaredConstructor().newInstance()
        for (method in handOver.javaClass.declaredMethods) {
            if (method.parameterTypes.size != 1 || Modifier.isStatic(method.modifiers)) continue
            if (method.parameterTypes[0] != serviceType) continue
            method.isAccessible = true
            method.invoke(handOver, catcher)
            break
        }
        val host = proxy.get()
        if (host == null) {
            Logger.info { "Streak: IMProxyImpl handed over no proxy" }
            return
        }
        for (method in service.javaClass.methods) {
            if (method.name != "initIM" || method.parameterCount != 1) continue
            if (!method.parameterTypes[0].isInstance(host)) continue
            method.invoke(service, host)
            Logger.info { "Streak: messaging initialized" }
            return
        }
        Logger.info { "Streak: initIM not found" }
    } catch (error: Throwable) {
        Logger.info(error) { "Streak: messaging initialization failed" }
    }
}

/** Runs TikTok's IM start task, which a launch queues behind its first screen. */
internal fun kickMessaging(context: Context) {
    try {
        val task = Class.forName(IM_START_TASK)
        val start = task.getConstructor(Long::class.javaPrimitiveType).newInstance(0L)
        task.getMethod("run", Context::class.java).invoke(start, context)
        Logger.info { "Streak: ran the IM start task" }
    } catch (error: Throwable) {
        Logger.info(error) { "Streak: IM start task unavailable" }
    }
}

/** Waits a little for the account a process started by a receiver is still loading. */
internal fun awaitSignedIn(deadline: Long): String? {
    val until = minOf(deadline, SystemClock.elapsedRealtime() + ACCOUNT_WAIT_MILLIS)
    while (true) {
        signedInUid()?.let { return it }
        if (SystemClock.elapsedRealtime() >= until) return null
        SystemClock.sleep(POLL_MILLIS)
    }
}

/** Waits until the quick reply can take a message, kicking the start task once if it is slow. */
internal fun awaitReady(context: Context, deadline: Long): Boolean {
    val started = SystemClock.elapsedRealtime()
    var kicked = false
    while (true) {
        if (isReady()) return true
        val now = SystemClock.elapsedRealtime()
        if (now >= deadline) return false
        if (!kicked && now - started >= KICK_AFTER_MILLIS) {
            kicked = true
            // The start task is TikTok code with no timeout of its own; never block the send
            // worker on it. Polling continues until the deadline either way.
            Thread({ kickMessaging(context) }, "naxril-streak-kick").start()
        }
        SystemClock.sleep(POLL_MILLIS)
    }
}

/** Prepares messaging for a send. Safe to call when the app was already running. */
internal fun prepareMessaging(context: Context, deadline: Long, cold: Boolean): Boolean {
    val service = startMessaging()
    if (!startedHere && (cold || !isReady())) {
        startedHere = true
        // Init is TikTok code that can block indefinitely in a cold process; keep it off the send
        // worker so the deadline in awaitReady always bounds the attempt.
        Thread(
            {
                initializeMessaging(service)
                kickMessaging(context)
            },
            "naxril-streak-init",
        ).start()
    }
    return awaitReady(context, deadline)
}

private fun isReady(): Boolean =
    try {
        messagingReady(null, null)
    } catch (_: Throwable) {
        false
    }

/** The chat id a one-to-one conversation uses: the two uids, the smaller first. */
internal fun conversationId(self: String, peer: String): String {
    val selfFirst =
        if (self.length != peer.length) self.length < peer.length else self < peer
    return "0:1:" + if (selfFirst) "$self:$peer" else "$peer:$self"
}

/** Looks the handle up in the signed-in account's message contact database. */
internal fun findContact(context: Context, selfUid: String, handle: String): Contact? {
    val file = context.getDatabasePath("db_im_contact-$selfUid")
    if (!file.isFile) return null
    var database: SQLiteDatabase? = null
    return try {
        database =
            SQLiteDatabase.openDatabase(
                file.path,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            )
        database
            .rawQuery(
                "SELECT UID, NICK_NAME FROM IM_USER_BASE_INFO " +
                    "WHERE UNIQUE_ID = ? COLLATE NOCASE LIMIT 1",
                arrayOf(handle),
            )
            .use { row: Cursor ->
                if (!row.moveToFirst()) return null
                val uid = row.getString(0)
                if (uid.isNullOrEmpty()) null else Contact(uid, row.getString(1))
            }
    } catch (error: RuntimeException) {
        Logger.info(error) { "Streak: contacts unreadable" }
        null
    } finally {
        database?.close()
    }
}

internal fun conversationFor(context: Context, selfUid: String, handle: String): String? =
    findContact(context, selfUid, handle)?.let { conversationId(selfUid, it.uid) }

/** Every message contact, excluding the signed-in account itself. */
internal fun messageContacts(context: Context, selfUid: String): List<MessageContact> {
    val file = context.getDatabasePath("db_im_contact-$selfUid")
    if (!file.isFile) return emptyList()
    var database: SQLiteDatabase? = null
    return try {
        database =
            SQLiteDatabase.openDatabase(
                file.path,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            )
        database
            .rawQuery(
                "SELECT UNIQUE_ID, NICK_NAME, AVATAR_THUMB, FOLLOW_STATUS, FOLLOWER_STATUS " +
                    "FROM IM_USER_BASE_INFO " +
                    "WHERE UNIQUE_ID IS NOT NULL AND UNIQUE_ID != '' AND UID != ? " +
                    "ORDER BY (NICK_NAME IS NULL OR NICK_NAME = ''), " +
                    "NICK_NAME COLLATE NOCASE, UNIQUE_ID COLLATE NOCASE LIMIT 1000",
                arrayOf(selfUid),
            )
            .use { row: Cursor ->
                val contacts = mutableListOf<MessageContact>()
                while (row.moveToNext()) {
                    val handle = row.getString(0)
                    if (!handle.isNullOrBlank()) {
                        contacts +=
                            MessageContact(
                                handle,
                                row.getString(1),
                                avatarUrl(row.getString(2)),
                                row.getInt(3) == 2 && row.getInt(4) == 1,
                            )
                    }
                }
                contacts
            }
    } catch (error: RuntimeException) {
        Logger.info(error) { "Streak: contact list unreadable" }
        emptyList()
    } finally {
        database?.close()
    }
}

/** The first http url in an avatar column's JSON, or null when it carries none. */
private fun avatarUrl(raw: String?): String? =
    runCatching {
        if (raw.isNullOrBlank()) {
            null
        } else {
            val list = JSONObject(raw).optJSONArray("url_list") ?: return@runCatching null
            (0 until list.length())
                .mapNotNull { list.optString(it).takeIf { url -> url.startsWith("http") } }
                .firstOrNull()
        }
    }.getOrNull()

/** Hands one message to TikTok's notification quick reply, called on the main thread. */
internal fun deliver(
    context: Context,
    conversationId: String,
    text: String,
    before: () -> Unit,
    waitMillis: Long,
) {
    if (waitMillis <= 0) throw IllegalStateException("No time left for the hand-off")
    val receiver =
        Class.forName(QUICK_REPLY_RECEIVER).getDeclaredConstructor().newInstance() as BroadcastReceiver
    val intent =
        Intent()
            .setClassName(context.packageName, QUICK_REPLY_RECEIVER)
            .putExtra(REPLY_EXTRA, replyLink(conversationId, text))
    val done = CountDownLatch(1)
    val failure = AtomicReference<Throwable>()
    val claimed = AtomicBoolean()
    val invoked = AtomicBoolean()
    Handler(Looper.getMainLooper()).post {
        if (!claimed.compareAndSet(false, true)) return@post
        try {
            before()
            invoked.set(true)
            receiver.onReceive(context, intent)
        } catch (error: Throwable) {
            failure.set(error)
        } finally {
            done.countDown()
        }
    }
    if (!done.await(waitMillis, TimeUnit.MILLISECONDS)) {
        if (claimed.compareAndSet(false, true)) {
            throw IllegalStateException("The main thread didn't take the message")
        }
        done.await()
    }
    val thrown = failure.get()
    if (thrown != null && invoked.get()) throw UnconfirmedDelivery(thrown)
    if (thrown is CancelledDelivery) throw thrown
    if (thrown != null) throw IllegalStateException(thrown)
}

internal fun settleAfterHandOff() = SystemClock.sleep(SETTLE_MILLIS)

private fun replyLink(conversationId: String, text: String): String =
    Uri.Builder()
        .scheme("sslocal")
        .authority("reply")
        .appendQueryParameter("conv_id", conversationId)
        .appendQueryParameter("reply_text", text)
        .build()
        .toString()

private fun defaultValue(type: Class<*>): Any? {
    if (!type.isPrimitive || type == Void.TYPE) return null
    return when (type) {
        java.lang.Boolean.TYPE -> false
        java.lang.Character.TYPE -> '\u0000'
        java.lang.Long.TYPE -> 0L
        java.lang.Float.TYPE -> 0f
        java.lang.Double.TYPE -> 0.0
        java.lang.Byte.TYPE -> 0.toByte()
        java.lang.Short.TYPE -> 0.toShort()
        else -> 0
    }
}
