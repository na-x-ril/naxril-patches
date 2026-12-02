// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.tiktok.interaction

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The handle behind a reply line, resolved by account id and checked against the parent comment.
 *
 * A reply reference (`@name > @name`) draws its second name from a stand-in user with no uid, whose
 * uniqueId reads back as the nickname. The comment being bound carries `replyToUserId` and the
 * parent's cid, so the handle is looked up by uid and both the name and a bound parent are checks.
 * A name is never a key: guessed handles are worse than the name TikTok drew.
 */
internal object UserIndex {
    private const val MAX_ENTRIES = 512

    private val handleByUid = ConcurrentHashMap<String, String>()
    private val nicknameByUid = ConcurrentHashMap<String, String>()
    private val uidByCid = ConcurrentHashMap<String, String>()
    private val nicknameByCid = ConcurrentHashMap<String, String>()
    private val handleByCid = ConcurrentHashMap<String, String>()

    private data class Reply(val uid: String, val nickname: String?, val parentCid: String?)

    /** The reply the current thread is binding. */
    private val currentReply = ThreadLocal<Reply?>()

    /** Records a bound comment, so a later reply can be checked against it by cid. */
    fun rememberComment(cid: String?, uid: String?, nickname: String?, handle: String?) {
        if (cid.isNullOrEmpty()) return
        if (!uid.isNullOrEmpty()) putBounded(uidByCid, cid, uid)
        if (!nickname.isNullOrBlank()) putBounded(nicknameByCid, cid, nickname.trim())
        if (handle != null) putBounded(handleByCid, cid, handle)
    }

    /** Called with every comment as it binds; an empty uid clears the marker. */
    fun rememberReply(nickname: String?, uid: String?, parentCid: String?) {
        if (uid.isNullOrEmpty()) {
            currentReply.remove()
            return
        }
        currentReply.set(Reply(uid, nickname, parentCid))
        if (!nickname.isNullOrBlank()) putBounded(nicknameByUid, uid, nickname.trim())
    }

    /** Called with every real user, the ones a payload fills in completely. */
    fun learnUser(uid: String?, handle: String?) {
        if (uid.isNullOrEmpty() || handle == null) return
        putBounded(handleByUid, uid, handle)
    }

    /** The handle behind the reply being bound, or null when it cannot be proven. */
    fun handleOfReply(nickname: String?): String? {
        val reply = currentReply.get() ?: return null
        val uidHandle = handleByUid[reply.uid]
        val parentCid = reply.parentCid
        if (!parentCid.isNullOrEmpty()) {
            val parentUid = uidByCid[parentCid]
            if (parentUid != null && parentUid != reply.uid) return null
            val parentName = nicknameByCid[parentCid]
            if (parentName != null && nickname != null &&
                normalize(parentName) != normalize(nickname)
            ) {
                return null
            }
            val parentHandle = handleByCid[parentCid]
            if (parentHandle != null && uidHandle != null && parentHandle != uidHandle) return null
            if (uidHandle == null && parentHandle != null) {
                return checked(parentHandle, nickname, reply.uid)
            }
        }
        return checked(uidHandle, nickname, reply.uid)
    }

    /** Whether the reply name currently drawn disagrees with the uid it belongs to. */
    fun replyNameDisagrees(nickname: String?): Boolean {
        val reply = currentReply.get() ?: return false
        if (nickname == null) return false
        val learned = nicknameByUid[reply.uid] ?: return false
        return normalize(learned) != normalize(nickname)
    }

    private fun checked(handle: String?, nickname: String?, uid: String): String? {
        if (handle == null) return null
        val learned = nicknameByUid[uid]
        if (learned != null && nickname != null && normalize(learned) != normalize(nickname)) {
            return null
        }
        return handle
    }

    private fun putBounded(map: ConcurrentHashMap<String, String>, key: String, value: String) {
        if (map.size >= MAX_ENTRIES) map.clear()
        map[key] = value
    }

    private fun normalize(text: String): String = text.trim().lowercase(Locale.ROOT)
}
