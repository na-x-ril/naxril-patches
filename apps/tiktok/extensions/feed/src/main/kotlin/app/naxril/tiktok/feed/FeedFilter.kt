// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("FeedFilter")

package app.naxril.tiktok.feed

import app.naxril.bundle.ReseamPatches
import app.reseam.runtime.Export
import app.reseam.runtime.TextValue
import app.reseam.runtime.ToggleValue
import com.ss.android.ugc.aweme.feed.model.FeedItemList
import com.ss.android.ugc.aweme.follow.presenter.FollowFeed
import com.ss.android.ugc.aweme.friendstab.api.FriendsFeedResponse
import com.ss.android.ugc.aweme.search.pages.result.topsearch.core.model.SearchMixFeedList
import java.lang.reflect.Method
import java.util.*
import java.util.concurrent.ConcurrentHashMap

// ── onlynazril additions: IFilter interface ──
/** One reason a feed item is kept out of the page. */
interface IFilter {
    /** Whether this item should be dropped from the page. */
    fun shouldRemove(item: Any?): Boolean
    /** What was dropped and why, for the tally line. */
    fun reason(item: Any?): String
}

// ── AdsFilter ──
/** Ads: isAd, isSoftAd, isWithPromotionalMusic, awemeRawAd. */
object AdsFilter : IFilter {
    override fun shouldRemove(item: Any?): Boolean {
        if (item == null) return false
        return isTrue(reflectProp(item, "isAd", "isAd")) ||
            isTrue(reflectProp(item, "isSoftAd", "isSoftAd")) ||
            isTrue(reflectProp(item, "isWithPromotionalMusic", "isWithPromotionalMusic")) ||
            reflectProp(item, "getAwemeRawAd", "awemeRawAd") != null
    }
    override fun reason(item: Any?): String = "ad"
    private fun isTrue(value: Any?): Boolean = java.lang.Boolean.TRUE == value
}

// ── LiveFilter ──
/** LIVE via the app's own AwemeSaaSExtKt.isLive(Aweme), resolved once. */
object LiveFilter : IFilter {
    private var isLiveMethod: Method? = null
    private var resolved = false

    override fun shouldRemove(item: Any?): Boolean {
        if (item == null) return false
        val method = getMethod() ?: return false
        return try {
            java.lang.Boolean.TRUE == method.invoke(null, item)
        } catch (ignored: Throwable) {
            false
        }
    }

    private fun getMethod(): Method? {
        if (resolved) return isLiveMethod
        synchronized(this) {
            if (resolved) return isLiveMethod
            resolved = true
            try {
                val type = Class.forName("com.ss.android.ugc.aweme.feed.model.AwemeSaaSExtKt")
                for (candidate in type.declaredMethods) {
                    if (candidate.name == "isLive" && candidate.parameterCount == 1) {
                        candidate.isAccessible = true
                        isLiveMethod = candidate
                        break
                    }
                }
            } catch (ignored: Throwable) {}
        }
        return isLiveMethod
    }

    override fun reason(item: Any?): String = "live"
}

// ── DramaFilter ──
/** Mini-drama and series via PaidContentInfo. */
object DramaFilter : IFilter {
    override fun shouldRemove(item: Any?): Boolean {
        if (item == null) return false
        val paid = reflectProp(item, "getMPaidContentInfo", "mPaidContentInfo")
        if (paid == null) return false
        return nonEmpty(reflectProp(paid, "getMiniDramaInfo", "miniDramaInfo")) ||
            reflectProp(paid, "getMiniDramaCardInfo", "miniDramaCardInfo") != null ||
            reflectProp(paid, "getPaidContentMiniDramaInfo", "paidContentMiniDramaInfo") != null ||
            nonEmpty(reflectProp(paid, "getEpisodeNumber", "episodeNumber")) ||
            java.lang.Boolean.TRUE == reflectProp(paid, "isLimitedFreeShortDrama", "isLimitedFreeShortDrama")
    }
    override fun reason(item: Any?): String = "drama"
    private fun nonEmpty(value: Any?): Boolean = value is String && value.isNotEmpty()
}

// ── ShopFilter ──
/** TikTok Shop posts: the shop-ad placeholder in the share URL and LIVE rooms selling goods. */
object ShopFilter : IFilter {
    private const val SHOP_INFO = "placeholder_product_id"
    private val ROOM_GOODS_FLAGS =
        arrayOf("hasCommerceGoods", "existedCommerceGoods", "hasTtlsGoods", "existedTtlsGoods")

    override fun shouldRemove(item: Any?): Boolean {
        if (item == null) return false
        val url = reflectProp(item, "getShareUrl", "shareUrl")
        if (url is String && url.contains(SHOP_INFO)) return true
        if (java.lang.Boolean.TRUE == readField(item, "isLiveHasProduct")) return true
        return rooms(item).any { roomSells(it) }
    }

    override fun reason(item: Any?): String = "shop"

    private fun rooms(item: Any): List<Any> {
        val result = ArrayList<Any>()
        add(result, readField(item, "newLiveRoomData"))
        add(result, readField(item, "cachedLiveRoomStruct"))
        add(result, readField(item, "room"))
        var cell = reflectProp(item, "getRoomFeedCellStruct", "mRoomFeedCellStruct")
        if (cell == null) cell = readField(item, "mRoomFeedCellStruct")
        add(result, readField(cell, "newLiveRoomData"))
        add(result, readField(cell, "room"))
        return result
    }

    private fun add(rooms: MutableList<Any>, room: Any?) {
        if (room != null && !rooms.contains(room)) rooms.add(room)
    }

    private fun roomSells(room: Any?): Boolean {
        if (room == null) return false
        if (ROOM_GOODS_FLAGS.any { java.lang.Boolean.TRUE == readField(room, it) }) return true
        val products = readField(readField(room, "fypCommerceStruct"), "productNum")
        return (products as? Number)?.toLong()?.let { it > 0 } == true
    }
}

/** Reads a declared field anywhere in the object's class hierarchy. */
private fun readField(obj: Any?, name: String): Any? {
    var type: Class<*>? = obj?.javaClass ?: return null
    while (type != null && type != Any::class.java) {
        try {
            val field = type.getDeclaredField(name)
            field.isAccessible = true
            return field.get(obj)
        } catch (_: NoSuchFieldException) {
            type = type.superclass
        } catch (_: Throwable) {
            return null
        }
    }
    return null
}

// ── ViewCountFilter ──
class ViewCountFilter(private val range: LongArray) : IFilter {
    override fun shouldRemove(item: Any?): Boolean = Counts.outside(item, "getPlayCount", "playCount", range)
    override fun reason(item: Any?): String = "views=${Counts.of(item, "getPlayCount", "playCount")}"
}

// ── LikeCountFilter ──
class LikeCountFilter(private val range: LongArray) : IFilter {
    override fun shouldRemove(item: Any?): Boolean = Counts.outside(item, "getDiggCount", "diggCount", range)
    override fun reason(item: Any?): String = "likes=${Counts.of(item, "getDiggCount", "diggCount")}"
}

// ── Counts helper ──
object Counts {
    /** The item's counter, or -1 when the statistics or the count cannot be read. */
    fun of(item: Any?, getter: String, field: String): Long {
        if (item == null) return -1L
        val statistics = reflectProp(item, "getStatistics", "statistics")
        if (statistics == null) return -1L
        var count = asLong(reflectProp(statistics, getter, field))
        return if (count < 0) -1L else count
    }

    /** Whether the item's counter is unknown, or known and outside [min, max]. */
    fun outside(item: Any?, getter: String, field: String, range: LongArray): Boolean {
        val count = of(item, getter, field)
        return count < 0 || count < range[0] || count > range[1]
    }

    private fun asLong(value: Any?): Long = if (value is Number) value.toLong() else -1L
}

// ── AdFreeList ──
/**
 * A list's item storage, with ads refused at insertion.
 * An ad can be added straight into the pager's own ArrayList without a setter,
 * fetch or insert callback. Replacing the field at construction makes every path
 * share one refusal. Ads only: LIVE, drama and out-of-range items are not refused here.
 */
open class AdFreeList(source: Collection<Any?>?) : ArrayList<Any?>() {
    init {
        if (source != null) {
            for (item in source) {
                if (!shouldRefuse(item)) super.add(item)
            }
        }
    }

    override fun add(item: Any?): Boolean {
        if (shouldRefuse(item)) {
            logRefusedItem(item)
            return false
        }
        return super.add(item)
    }

    override fun add(index: Int, item: Any?) {
        if (shouldRefuse(item)) {
            logRefusedItem(item)
            return
        }
        super.add(index, item)
    }

    override fun addAll(items: Collection<Any?>): Boolean {
        if (items.isEmpty()) return false
        var changed = false
        for (item in items) {
            if (shouldRefuse(item)) {
                logRefusedItem(item)
            } else {
                super.add(item)
                changed = true
            }
        }
        return changed
    }

    override fun addAll(index: Int, items: Collection<Any?>): Boolean {
        if (items.isEmpty()) return false
        var at = index
        var changed = false
        for (item in items) {
            if (shouldRefuse(item)) {
                logRefusedItem(item)
            } else {
                super.add(at, item)
                at++
                changed = true
            }
        }
        return changed
    }

    override fun set(index: Int, item: Any?): Any? {
        if (shouldRefuse(item)) {
            logRefusedItem(item)
            return get(index)
        }
        return super.set(index, item)
    }
}

// ── FeedFilterStats ──
object FeedFilterStats {
    private var last = "no list seen this run"
    private var calls = 0
    private var dropped = 0
    private var emptied = 0
    private var pages = 0

    fun record(line: String, removedNow: Int) {
        last = line
        calls++
        dropped += removedNow
    }

    fun emptied(was: Int) {
        emptied++
        last = "page emptied ($was items filtered)"
    }

    fun page() {
        pages++
    }

    fun summary(): String {
        if (calls == 0) return last
        val tail = if (emptied == 0) "" else ", $emptied/$pages page(s) emptied"
        return "$calls call(s), $dropped dropped$tail · $last"
    }

    fun emptiedPages(): Int = emptied
    fun judgedPages(): Int = pages
}

// ── onlynazril additions: toggle/range registration ──
private val toggles = ConcurrentHashMap<String, ToggleValue>()
private val ranges = ConcurrentHashMap<String, Pair<TextValue, TextValue>>()

@Export
fun registerToggle(name: String, key: String, default: Boolean) {
    toggles[name] = ToggleValue(ReseamPatches.NAME, key, default)
}

@Export
fun registerRange(name: String, minKey: String, maxKey: String, minDefault: String, maxDefault: String) {
    ranges[name] = Pair(
        TextValue(ReseamPatches.NAME, minKey, minDefault),
        TextValue(ReseamPatches.NAME, maxKey, maxDefault)
    )
}

@Export
fun toggleEnabled(name: String): Boolean {
    return toggles[name]?.value == true
}

@Export
fun rangeValues(name: String): LongArray {
    val pair = ranges[name] ?: return longArrayOf(0, Long.MAX_VALUE)
    val min = pair.first.value.trim().toLongOrNull() ?: 0L
    val max = pair.second.value.trim().toLongOrNull() ?: Long.MAX_VALUE
    return longArrayOf(min, max)
}

// ── shouldRefuse (ads only, for AdFreeList) ──
/** Whether the item is an ad under the current ads switch. */
@Export
fun shouldRefuse(item: Any?): Boolean {
    if (item == null) return false
    if (!toggleEnabled("ADS")) return false
    return AdsFilter.shouldRemove(item)
}

@Export
fun logRefusedItem(item: Any?) {
    FeedFilterStats.record("list refused ad", 1)
}

/**
 * Whether the feed may keep a video in TikTok's local cold cache. Range rules are the only ones
 * checked here: an ad or a LIVE item is not a video file, but a video outside the count range would
 * otherwise be downloaded to disk before the page filter ever removes it from the list.
 */
@Export
fun shouldCacheLocally(item: Any?): Boolean {
    if (item == null || !toggleEnabled("BLOCK_CACHE")) return true
    val countFilters = activeFilters(adsOnly = false).filter { it is ViewCountFilter || it is LikeCountFilter }
    return countFilters.none { it.shouldRemove(item) }
}

// ── isSurveyEnabled ──
@Export
fun isSurveyEnabled(): Boolean {
    return toggleEnabled("SURVEY")
}

// ── Core filter: walk a list in place, removing matches ──
private fun <T> filterList(items: MutableList<T>, site: String, filters: List<IFilter>, keepSingle: Boolean) {
    if (items.isEmpty()) return

    // A single item is a deep link / current video: keep unless it is an ad.
    if (keepSingle && items.size == 1) {
        val only = items[0]
        if (only == null || !filters.any { it.shouldRemove(only) }) return
    }

    val iterator = items.iterator()
    var removed = 0
    val reasons = ArrayList<String>()
    val maxReasons = 6

    while (iterator.hasNext()) {
        val item = iterator.next()
        if (item == null) continue
        var matched = false
        for (filter in filters) {
            if (filter.shouldRemove(item)) {
                reasons.add(filter.reason(item))
                if (reasons.size > maxReasons) reasons.removeAt(maxReasons)
                iterator.remove()
                removed++
                matched = true
                break
            }
        }
    }

    if (removed > 0) {
        FeedFilterStats.record("$site items=${items.size + removed} removed=$removed dropped=$reasons", removed)
    }
}

// ── Active filter set for a page (full) or generic model (ads only) ──
private fun activeFilters(adsOnly: Boolean): List<IFilter> {
    val filters = ArrayList<IFilter>()

    if (toggleEnabled("ADS")) filters.add(AdsFilter)
    if (!adsOnly) {
        if (toggleEnabled("LIVE")) filters.add(LiveFilter)
        if (toggleEnabled("DRAMA")) filters.add(DramaFilter)
        if (toggleEnabled("SHOP")) filters.add(ShopFilter)

        val views = rangeValues("VIEWS")
        if (views[0] > 0 || views[1] < Long.MAX_VALUE) filters.add(ViewCountFilter(views))

        val likes = rangeValues("LIKES")
        if (likes[0] > 0 || likes[1] < Long.MAX_VALUE) filters.add(LikeCountFilter(likes))
    }
    return filters
}

// ── filterPage: full filter at the presenter's page entry ──
/**
 * The page, at the presenter's entry. Every page passes here: launch, scroll, refresh.
 * The full filter runs here, one-item pages included. An empty page is left empty;
 * the app already handles that.
 */
@Export
fun filterPage(page: Any?) {
    if (page == null) return
    FeedFilterStats.page()
    val items = itemsOf(page) ?: return
    val before = items.size
    val filters = activeFilters(adsOnly = false)
    if (filters.isEmpty()) return
    filterList(items, "page", filters, keepSingle = false)
    if (items.isEmpty() && before > 0) {
        FeedFilterStats.emptied(before)
    }
}

// ── filterGenericSet / filterGenericClone: ads only for the shared FeedItemList model ──
@Export
fun filterGenericSet(list: Any?) {
    if (list == null) return
    val items = itemsOf(list) ?: return
    val filters = activeFilters(adsOnly = true)
    if (filters.isEmpty()) return
    filterList(items, "generic-set", filters, keepSingle = true)
}

@Export
fun filterGenericClone(page: Any?) {
    if (page == null) return
    val items = itemsOf(page) ?: return
    val filters = activeFilters(adsOnly = true)
    if (filters.isEmpty()) return
    filterList(items, "generic-clone", filters, keepSingle = true)
}

// ── filterInsertList: panel insert callback ──
/**
 * Filters the list the feed panel is about to insert. The source tells the card filters
 * what the batch is; the item filters then remove ads and, when enabled, LIVE items.
 * Returns a copy so the caller's immutable singleton is never mutated.
 */
@Export
fun filterInsertList(source: String?, items: List<Any?>?): List<Any?> {
    if (items == null || items.isEmpty()) return items ?: emptyList()

    val survey = toggleEnabled("SURVEY") && source != null && source.contains("survey")
    val liveCard = toggleEnabled("LIVE") && source != null && source.contains("live_card")
    val dramaCard = toggleEnabled("DRAMA") && source != null && source.lowercase().contains("drama")

    if (survey || liveCard || dramaCard) {
        val dropped = if (survey) "survey" else if (liveCard) "live_card" else "drama"
        FeedFilterStats.record("insert source=$source items=${items.size} kept=0 dropped=$dropped", items.size)
        return ArrayList(0)
    }

    val filters = activeFilters(adsOnly = false).filter { it is AdsFilter || it is LiveFilter || it is DramaFilter || it is ShopFilter }
    if (filters.isEmpty()) return items

    // A single item is a deep link / current video: keep unless it is an ad.
    if (items.size == 1) {
        val only = items[0]
        if (only == null || !filters.any { it.shouldRemove(only) }) return items
    }

    val kept = ArrayList<Any?>()
    var removed = 0
    val reasons = ArrayList<String>()
    val maxReasons = 6

    for (item in items) {
        var matched = false
        for (filter in filters) {
            if (filter.shouldRemove(item)) {
                reasons.add(filter.reason(item))
                if (reasons.size > maxReasons) reasons.removeAt(maxReasons)
                removed++
                matched = true
                break
            }
        }
        if (!matched) kept.add(item)
    }

    if (removed > 0) {
        FeedFilterStats.record("insert source=$source items=${items.size} kept=${kept.size} removed=$removed dropped=$reasons", removed)
    }
    return kept
}

// ── wrapStorage: replace a storage's live list with AdFreeList ──
/**
 * Replaces a storage's live list with an AdFreeList built from it.
 * The storage keeps its items in an ArrayList that the ad SDK can add to directly;
 * the field is replaced at construction so a direct add is refused.
 */
@Export
fun wrapStorage(store: Any?) {
    if (store == null) return
    var wrapped = false
    var type: Class<*>? = store.javaClass
    while (type != null && type != Any::class.java) {
        for (field in type.declaredFields) {
            if (!java.util.ArrayList::class.java.isAssignableFrom(field.type)) continue
            try {
                field.isAccessible = true
                val value = field.get(store)
                if (!(value is List<*>) || value is AdFreeList) continue
                field.set(store, AdFreeList(value))
                wrapped = true
                FeedFilterStats.record("storage list wrapped field=${type.simpleName}.${field.name} size=${(value as List<*>).size}", 0)
            } catch (ignored: Throwable) {
                // skipped
            }
        }
        type = type.superclass
    }
    if (!wrapped) {
        FeedFilterStats.record("storage list not wrapped for ${store.javaClass.name}", 0)
    }
}

// ── Existing filter functions (kept, updated) ──
@Export
fun filter(list: FeedItemList?) {
    if (list == null) return
    val items = list.items
    if (items == null) return
    val mutable = items.toMutableList()
    val filters = activeFilters(adsOnly = false)
    if (filters.isEmpty()) return
    filterList(mutable, "feed-api", filters, keepSingle = false)
    list.items = mutable
    if (toggleEnabled("ADS")) list.preloadAds = null
}

/** Removes hidden posts in place: the following feed returns the list it keeps appending to. */
@Export
fun filterFollowing(items: MutableList<FollowFeed?>?): MutableList<FollowFeed?>? {
    if (items == null) return null
    // The presenter keeps appending from another thread, so removeAll's iterator can see the
    // list shrink between hasNext() and next(). Walk backwards with a fresh bounds check.
    var index = items.size - 1
    while (index >= 0) {
        try {
            if (index < items.size && hidden(items[index]?.aweme)) items.removeAt(index)
        } catch (_: IndexOutOfBoundsException) {
            // A concurrent append or trim moved the range; the next pass will catch the rest.
        }
        index--
    }
    return items
}

@Export
fun filterFriends(page: FriendsFeedResponse?) {
    page ?: return
    page.friendFeedData = page.friendFeedData?.filterNot { hidden(it?.aweme) }
}

/** Removes hidden posts and, with ads hidden, ad cards from a search results page. */
@Export
fun filterSearch(page: SearchMixFeedList?) {
    page ?: return
    val hideAds = toggleEnabled("ADS")
    page.mItems =
        page.mItems?.filterNot { hidden(it?.aweme) || (hideAds && it?.aiAdCard != null) }
}

/** Whether the page's active rules drop this item. */
private fun hidden(item: Any?): Boolean {
    if (item == null) return false
    return activeFilters(adsOnly = false).any { it.shouldRemove(item) }
}

// ── Reflection helpers ──
private fun reflectProp(obj: Any?, getter: String, field: String): Any? {
    if (obj == null) return null
    try {
        val m = obj.javaClass.getMethod(getter)
        m.isAccessible = true
        return m.invoke(obj)
    } catch (ignored: Throwable) {}
    try {
        val f = obj.javaClass.getDeclaredField(field)
        f.isAccessible = true
        return f.get(obj)
    } catch (ignored: Throwable) {}
    return null
}

/** The item list a hook was handed: the list itself, or the page's own items. */
private fun itemsOf(value: Any?): MutableList<Any?>? {
    if (value == null) return null
    if (value is MutableList<*>) return value as MutableList<Any?>
    if (value is List<*>) return value.toMutableList()
    val items = reflectProp(value, "getItems", "items")
    return if (items is MutableList<*>) items as MutableList<Any?> else null
}
