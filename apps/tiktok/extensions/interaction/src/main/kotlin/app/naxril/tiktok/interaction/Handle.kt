// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("Handle")

package app.naxril.tiktok.interaction

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import android.widget.Toast
import app.reseam.runtime.Export
import app.naxril.bundle.Logger
import app.naxril.tiktok.settings.FeedSettings
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private const val NAME_TAG = 0x7f0f9995
private const val HANDLE_TAG = 0x7f0f9993
private const val TARGET_TAG = 0x7f0f9999
private const val BASE_TAG = 0x7f0f9998
private const val SIZE_TAG = 0x7f0f9997
private const val WATCHED_TAG = 0x7f0f9996
private const val NORMALIZE_TAG = 0x7f0f9994
private const val MAX_RETRY_FRAMES = 12
private val TIME_VIEW_IDS =
    listOf("tv_post_time", "tv_create_time", "time", "tvTime", "tv_time", "tv_date")

private val COMMENT_SURFACES =
    arrayOf(
        "com.ss.android.ugc.aweme.comment",
        "commentv2",
        "com.ss.android.ugc.now.interaction.assem.Comment",
    )

private val FEED_SURFACES =
    arrayOf(
        "videoauthorinfo",
        "FeedBaseViewModel",
        "VideoItemParams",
    )

private val OTHER_SURFACES =
    arrayOf(
        "com.ss.android.ugc.aweme.search",
        "com.ss.android.ugc.aweme.discover",
        "com.ss.android.ugc.aweme.share",
    )

private val authorRoots = WeakHashMap<Any, View>()
private val feedTimeViews = WeakHashMap<Any, WeakReference<TextView>>()
private val names = ArrayList<WeakReference<View>>()
private val userRegions = ConcurrentHashMap<String, String>()
private val currentSurface = ThreadLocal<String?>()
private var suppressCellGesture = false
private var downX = 0f
private var downY = 0f

@Export fun enterFeed() = currentSurface.set("feed")

@Export fun leaveFeed() = currentSurface.remove()

@Export fun enterComments() = currentSurface.set("comments")

@Export fun leaveComments() = currentSurface.remove()

/** The author's @handle on the surfaces that render one. */
@Export
fun displayName(user: Any?): String? {
    if (user == null || !FeedSettings.handleNames.value) return null
    val uid = stringOf(user, "getUid", "uid")
    val unique = stringOf(user, "getUniqueId", "uniqueId")
    if (!uid.isNullOrEmpty()) {
        regionOf(user)?.let { userRegions[uid] = it }
        if (!unique.isNullOrEmpty()) UserIndex.learnUser(uid, unique)
    }
    val surface = surface() ?: return null
    if (!surfaceEnabled(surface)) return null

    // A reply's second name is drawn from a stand-in user with no uid. Resolve it through the
    // comment bound on this thread instead of guessing from a nickname two accounts can share.
    val raw =
        if (uid.isNullOrEmpty()) {
            val nickname = nicknameOf(user) ?: return null
            UserIndex.handleOfReply(nickname) ?: return null
        } else {
            unique ?: return null
        }
    // Some payloads carry a leading "@"; strip every one and add exactly one back.
    val stamp = raw.trim().trimStart('@').trim()
    if (stamp.isEmpty()) return null
    val result = "@$stamp"
    logHandle("surface=$surface unique='$raw' return='$result'")
    return result
}

/**
 * The name on a reply line, which TikTok writes straight from `Comment.replyToNickName` instead of
 * routing through `User.getNickname()`. Stamp it by the uid the comment carries; leave the name
 * TikTok drew when the handle cannot be proven.
 */
@Export
fun replyName(comment: Any?, raw: String?): String? {
    if (raw.isNullOrBlank() || !FeedSettings.handleNames.value) return raw
    val surface = surface() ?: return raw
    if (!surfaceEnabled(surface)) return raw
    val uid = stringOf(comment, "getReplyToUserId", "replyToUserId")
    val parentCid = stringOf(comment, "getReplyToReplyCommentId", "replyToReplyId")
    UserIndex.rememberReply(raw, uid, parentCid)
    val handle = UserIndex.handleOfReply(raw) ?: return raw
    val stamp = handle.trim().trimStart('@').trim()
    if (stamp.isEmpty()) return raw
    val result = "@$stamp"
    logHandle("surface=$surface reply='$raw' return='$result'")
    return result
}

/** Adds the post date and region to a comment time view and makes its name copyable. */
@Export
fun decorateComment(comment: Any?, view: TextView?) {
    if (comment == null || view == null) return
    if (!FeedSettings.handleComments.value) {
        stripTime(view)
        return
    }
    val author = methodOf(comment, "getAuthor")
    val nickname = nicknameOf(author)
    val handle = stringOf(author, "getUniqueId", "uniqueId")
    // Collected before any switch is asked: a reply name can only be resolved to a handle if the
    // comment that carries it was seen at bind time, whether or not a time or region is drawn.
    UserIndex.rememberComment(
        stringOf(comment, "getCid", "cid"),
        stringOf(author, "getUid", "uid"),
        nickname,
        handle,
    )
    UserIndex.rememberReply(
        fieldStringOf(comment, "replyToNickName"),
        stringOf(comment, "getReplyToUserId", "replyToUserId"),
        stringOf(comment, "getReplyToReplyCommentId", "replyToReplyId"),
    )
    val created = longOf(comment, "getCreateTime", "createTime") ?: 0
    val region = stringOf(comment, "getRegion", "regionCode") ?: regionOf(author)
    renderTime(view, created, region)
    if (FeedSettings.copyHandle.value) {
        // `view` is the comment's time view. The name is a sibling, so climb to the row root and
        // find it there. A comment writes its time before its name, so one pre-draw retry covers
        // the first bind.
        attachNear(view, handle, nickname)
    }
}

/** Adds the poll's date to its time view. */
@Export
fun decoratePoll(poll: Any?, view: TextView?) {
    if (poll == null || view == null) return
    if (!FeedSettings.handleComments.value) {
        stripTime(view)
        return
    }
    val created = longOf(poll, "getCreateTime", "createTime") ?: 0
    val creator = idOf(poll, "getCreatorId", "creatorId")
    renderTime(view, created, creator?.let(userRegions::get))
}

/** Remembers the feed author header's root view; its bind re-applies the copy listener. */
@Export
fun rememberAuthorRoot(owner: Any?, view: View?) {
    if (owner != null && view != null) authorRoots[owner] = view
}

/** Captures the header's own time view once, and installs the re-assert watcher. */
@Export
fun rememberFeedTime(owner: Any?, root: View?, id: Int) {
    if (owner == null || root == null) return
    val resolved = if (id != 0) id else resolveTimeId(root)
    if (resolved == 0) {
        logFeed("no post-time id")
        return
    }
    val time = root.findViewById<View>(resolved) as? TextView
    if (time == null) {
        logFeed("id $resolved is not a TextView in this header")
        return
    }
    feedTimeViews[owner] = WeakReference(time)
    if (time.getTag(WATCHED_TAG) != null) return
    time.setTag(WATCHED_TAG, true)
    time.addTextChangedListener(
        object : TextWatcher {
            private var writing = false

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(editable: Editable?) {
                if (writing) return
                val target = time.getTag(TARGET_TAG) as? String ?: return
                val current = editable?.toString().orEmpty()
                if (target == current) return
                writing = true
                try {
                    time.text = target
                    time.visibility = View.VISIBLE
                } finally {
                    writing = false
                }
            }
        },
    )
}

/** Writes the header line for the item this bind is drawing. */
@Export
fun applyFeedTime(owner: Any?, aweme: Any?) {
    if (owner == null || aweme == null) return
    val time = feedTimeViews[owner]?.get()
    if (time == null) {
        logFeed("bind without a captured time view")
        return
    }
    val target = feedTime(aweme as? com.ss.android.ugc.aweme.feed.model.Aweme, time.text?.toString())
    logFeed("bind target='$target' current='${time.text}'")
    if (target == null) {
        time.setTag(TARGET_TAG, null)
        if (time.text.isNotEmpty()) time.text = ""
        time.visibility = View.GONE
        return
    }
    time.setTag(TARGET_TAG, target)
    if (target != time.text.toString()) time.text = target
    time.visibility = View.VISIBLE
}

private var handleLogs = 0

private fun logHandle(message: String) {
    if (handleLogs++ >= 12) return
    Logger.info { "handle: $message" }
}

private var feedTimeLogs = 0

private fun logFeed(message: String) {
    if (feedTimeLogs++ >= 8) return
    Logger.info { "feed time: $message" }
}

private fun resolveTimeId(root: View): Int {
    val context = root.context ?: return 0
    for (name in TIME_VIEW_IDS) {
        val id = context.resources.getIdentifier(name, "id", context.packageName)
        if (id != 0) return id
    }
    return 0
}

/** Installs the handle-copy listener on the feed header's name view. */
@Export
fun decorateFeed(owner: Any?, aweme: Any?) {
    if (owner == null || aweme == null || !FeedSettings.handleFeed.value || !FeedSettings.copyHandle.value) return
    val root = authorRoots[owner] ?: return
    val author = methodOf(aweme, "getAuthor")
    val uid = stringOf(author, "getUid", "uid")
    regionOf(author)?.let { if (!uid.isNullOrEmpty()) userRegions[uid] = it }
    val handle = stringOf(author, "getUniqueId", "uniqueId")
    val nickname = stringOf(author, "getNickname", "nickname")
    if (!attachName(root, handle, nickname)) retry(root, handle, nickname)
}

/** Keeps a touch that starts on a handle away from the feed cell's long-press speed-up. */
@Export
fun blocksCellGesture(root: View?, event: MotionEvent?): Boolean {
    if (event == null) return false
    val action = event.actionMasked
    if (action == MotionEvent.ACTION_DOWN) {
        suppressCellGesture = false
        // The name this cell owns, not the last one bound anywhere: a hold near the edge of a
        // neighbouring cell's name must not block this cell's gesture.
        val name = findTagged(root)?.takeIf { it.isShown } ?: visibleName()
        if (name != null && name.isShown) {
            val location = IntArray(2)
            name.getLocationOnScreen(location)
            val pad = (24f * name.resources.displayMetrics.density).toInt()
            if (event.rawX >= location[0] - pad &&
                event.rawX < location[0] + name.width + pad &&
                event.rawY >= location[1] - pad &&
                event.rawY < location[1] + name.height + pad
            ) {
                suppressCellGesture = true
                downX = event.rawX
                downY = event.rawY
            }
        }
    } else if (suppressCellGesture && action == MotionEvent.ACTION_MOVE) {
        val slop = findTagged(root)?.let { ViewConfiguration.get(it.context).scaledTouchSlop } ?: 0
        if (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop) {
            suppressCellGesture = false
        }
    }
    val blocked = suppressCellGesture
    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        suppressCellGesture = false
    }
    return blocked
}

/** The name this cell root owns: the one that carries the hold listener. */
private fun findTagged(view: View?): View? {
    if (view == null) return null
    if (view.getTag(NAME_TAG) != null) return view
    if (view !is ViewGroup) return null
    for (index in 0 until view.childCount) {
        findTagged(view.getChildAt(index))?.let { return it }
    }
    return null
}

private fun surface(): String? {
    currentSurface.get()?.let { return it }
    // The bind entry points set the marker. The walk stays only for paths outside those binds.
    val stack = Thread.currentThread().stackTrace
    var other = false
    for (frame in stack.take(16)) {
        val name = frame.className ?: continue
        if (COMMENT_SURFACES.any { name.contains(it) }) return "comments"
        if (FEED_SURFACES.any { name.contains(it) }) return "feed"
        if (OTHER_SURFACES.any { name.contains(it) }) other = true
    }
    return if (other) "other" else null
}

private fun surfaceEnabled(surface: String?): Boolean =
    when (surface) {
        "comments" -> FeedSettings.handleComments.value
        "feed", "other" -> FeedSettings.handleFeed.value
        else -> false
    }

/** Replaces a comment or poll time with this bundle's own line, keeping the base for a later strip. */
private fun renderTime(view: TextView, created: Long, region: String?) {
    val current = view.text?.toString().orEmpty()
    val base =
        if (view.getTag(TARGET_TAG) == current) {
            view.getTag(BASE_TAG) as? String ?: current
        } else {
            current
        }
    val target = commentTime(created, base, region)
    if (target == null || target == base) {
        if (current != base) view.text = base
        view.setTag(TARGET_TAG, null)
        view.setTag(BASE_TAG, null)
        return
    }
    if (target == current) return
    view.setTag(BASE_TAG, base)
    view.setTag(TARGET_TAG, target)
    enlarge(view)
    view.text = target
}

private fun stripTime(view: TextView) {
    val current = view.text?.toString().orEmpty()
    val base = view.getTag(BASE_TAG) as? String ?: current
    if (current != base) view.text = base
    view.setTag(TARGET_TAG, null)
    view.setTag(BASE_TAG, null)
    restoreSize(view)
}

/** One step above the row's own size, as the source does, kept so a recycled row is not doubled. */
private fun enlarge(view: TextView) {
    val base = (view.getTag(SIZE_TAG) as? Float) ?: view.textSize.also { view.setTag(SIZE_TAG, it) }
    val step =
        runCatching {
                TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    1f,
                    view.resources.displayMetrics,
                )
            }
            .getOrDefault(0f)
    val target = base + step
    if (abs(view.textSize - target) > 0.5f) view.setTextSize(TypedValue.COMPLEX_UNIT_PX, target)
}

private fun restoreSize(view: TextView) {
    val base = view.getTag(SIZE_TAG) as? Float ?: return
    if (abs(view.textSize - base) > 0.5f) view.setTextSize(TypedValue.COMPLEX_UNIT_PX, base)
    view.setTag(SIZE_TAG, null)
}

private fun attachNear(anchor: View, handle: String?, nickname: String?) {
    val root = itemRoot(anchor)
    if (!attachName(root, handle, nickname)) retry(root, handle, nickname)
}

private fun attachName(root: View, handle: String?, nickname: String?): Boolean {
    val name = findName(root, handle, nickname) ?: findName(root, null, nickname)
    if (name == null) {
        // The recycled header no longer matches the bound author. Clear every stale tag under it so
        // a long-press cannot copy the previous post's handle.
        clearNameTags(root)
        return false
    }
    // TikTok clears ellipsize for short names; a long @handle then loses its tail with no marker.
    // setSingleLine also turns off line breaking, so a dot in the handle cannot push the rest onto
    // a hidden second line and leave "official" followed by blank space.
    name.setSingleLine(true)
    name.ellipsize = TextUtils.TruncateAt.END
    if (!handle.isNullOrBlank()) {
        name.setTag(HANDLE_TAG, handle.removePrefix("@").removeSuffix("…").trim())
    } else {
        name.setTag(HANDLE_TAG, null)
    }
    val existing = name.text?.toString()
    if (existing != null && existing.startsWith("@@")) {
        var fixed: String = existing
        while (fixed.startsWith("@@")) fixed = fixed.substring(1)
        name.text = fixed
    }
    if (name.getTag(NORMALIZE_TAG) == null) {
        name.setTag(NORMALIZE_TAG, true)
        name.addTextChangedListener(
            object : TextWatcher {
                private var writing = false

                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

                override fun afterTextChanged(editable: Editable?) {
                    if (writing) return
                    val text = editable?.toString() ?: return
                    if (!text.startsWith("@@")) return
                    var fixed = text
                    while (fixed.startsWith("@@")) fixed = fixed.substring(1)
                    writing = true
                    try {
                        name.text = fixed
                    } finally {
                        writing = false
                    }
                }
            },
        )
    }
    if (name.getTag(NAME_TAG) != null) return true
    name.setTag(NAME_TAG, true)
    name.setOnLongClickListener {
        val stored = it.getTag(HANDLE_TAG) as? String
        if (stored.isNullOrBlank()) {
            false
        } else {
            copyHandle(it.context, stored)
            true
        }
    }
    synchronized(names) {
        names.add(WeakReference(name))
        if (names.size > 12) names.removeAt(0)
    }
    return true
}

private fun retry(root: View, handle: String?, nickname: String?) {
    val frames = intArrayOf(0)
    val observer = root.viewTreeObserver
    val listener =
        object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (attachName(root, handle, nickname) || ++frames[0] >= MAX_RETRY_FRAMES) {
                    if (observer.isAlive) observer.removeOnPreDrawListener(this)
                }
                return true
            }
        }
    if (observer.isAlive) observer.addOnPreDrawListener(listener)
}

/** The row a comment's time view belongs to: everything below the list's RecyclerView. */
private fun itemRoot(view: View): View {
    var current = view
    for (depth in 0 until 16) {
        val parent = current.parent as? View ?: break
        if (parent.javaClass.name.contains("RecyclerView")) break
        current = parent
    }
    return current
}

private fun clearNameTags(root: View) {
    if (root.getTag(NAME_TAG) != null) {
        root.setTag(NAME_TAG, null)
        root.setTag(HANDLE_TAG, null)
    }
    if (root !is ViewGroup) return
    for (index in 0 until root.childCount) clearNameTags(root.getChildAt(index))
}

private fun findName(root: View, handle: String?, nickname: String?): TextView? {
    if (root is TextView && isName(root.text?.toString().orEmpty(), handle, nickname)) return root
    if (root !is ViewGroup) return null
    for (index in 0 until root.childCount) {
        findName(root.getChildAt(index), handle, nickname)?.let { return it }
    }
    return null
}

private fun isName(text: String, handle: String?, nickname: String?): Boolean {
    val trimmed = text.trim()
    if (!handle.isNullOrBlank()) {
        val stamp = handle.removePrefix("@")
        val rest = trimmed.trimStart('@')
        if (!rest.startsWith(stamp)) return false
        if (rest.length == stamp.length) return true
        val next = rest[stamp.length]
        return next.isWhitespace() || next == '·' || next == '…' || next == '>' || next == '›'
    }
    if (nickname.isNullOrBlank()) return false
    val expected = nickname.trim()
    return trimmed == expected || trimmed.startsWith("$expected ")
}

private fun visibleName(): View? {
    synchronized(names) {
        for (index in names.indices.reversed()) {
            val name = names[index].get()
            if (name != null && name.isShown) return name
        }
    }
    return null
}

private fun copyHandle(context: Context?, handle: String?) {
    if (context == null || handle.isNullOrBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText("handle", handle)
    // This ROM's ClipboardService shows its own "Copied" toast for every write from a package
    // outside its whitelist. The extra is the only switch it honours, so the two toasts do not
    // stack.
    val extras = PersistableBundle()
    extras.putInt("android.content.extra.untoast", 1)
    clip.description.extras = extras
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, "Copied @$handle", Toast.LENGTH_SHORT).show()
}

private fun handleOf(text: String?): String? {
    val trimmed = text?.trim()?.removePrefix("@") ?: return null
    if (trimmed.isEmpty()) return null
    var end = trimmed.length
    for (index in trimmed.indices) {
        val char = trimmed[index]
        if (char.isWhitespace() || char == '·' || char == '…') {
            end = index
            break
        }
    }
    return trimmed.substring(0, end).takeIf { it.isNotEmpty() }
}

/** The nickname a user is known by, including payloads that only carry a field. */
private fun nicknameOf(value: Any?): String? {
    if (value == null) return null
    stringOf(value, "getNickname", "nickname")?.let { return it }
    var type: Class<*>? = value.javaClass
    while (type != null && type != Any::class.java) {
        try {
            val field = type.getDeclaredField("nickname")
            field.isAccessible = true
            val result = field.get(value)
            if (result is String && result.isNotEmpty()) return result
        } catch (_: Throwable) {
        }
        type = type.superclass
    }
    return null
}

/** A field the app does not expose through a getter, walked up the class hierarchy. */
private fun fieldStringOf(value: Any?, name: String): String? {
    if (value == null) return null
    var type: Class<*>? = value.javaClass
    while (type != null && type != Any::class.java) {
        try {
            val field = type.getDeclaredField(name)
            field.isAccessible = true
            val result = field.get(value)
            if (result is String && result.isNotEmpty()) return result
        } catch (_: Throwable) {
        }
        type = type.superclass
    }
    return null
}

private fun regionOf(value: Any?): String? =
    stringOf(value, "getRegion", "getRegionCode", "region")

private fun methodOf(value: Any?, vararg names: String): Any? {
    if (value == null) return null
    for (name in names) {
        try {
            return value.javaClass.getMethod(name).invoke(value)
        } catch (_: Throwable) {
        }
    }
    return null
}

private fun idOf(value: Any?, vararg names: String): String? {
    if (value == null) return null
    for (name in names) {
        try {
            val result = value.javaClass.getMethod(name).invoke(value)
            if (result is String && result.isNotEmpty()) return result
            if (result is Number) return result.toString()
        } catch (_: Throwable) {
        }
    }
    return null
}

private fun stringOf(value: Any?, vararg names: String): String? {
    if (value == null) return null
    for (name in names) {
        try {
            val result = value.javaClass.getMethod(name).invoke(value)
            if (result is String && result.isNotEmpty()) return result
        } catch (_: Throwable) {
        }
    }
    return null
}

private fun longOf(value: Any?, vararg names: String): Long? {
    if (value == null) return null
    for (name in names) {
        try {
            val result = value.javaClass.getMethod(name).invoke(value)
            if (result is Number) return result.toLong()
        } catch (_: Throwable) {
        }
        try {
            val field = value.javaClass.getDeclaredField(name)
            field.isAccessible = true
            val result = field.get(value)
            if (result is Number) return result.toLong()
        } catch (_: Throwable) {
        }
    }
    return null
}
