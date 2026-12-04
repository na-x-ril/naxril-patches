// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.feed

import app.reseam.patch.Type
import app.reseam.patch.after
import app.reseam.patch.appEntry
import app.reseam.patch.before
import app.reseam.patch.dex.AccessFlags
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.methodTarget
import app.reseam.patch.methods
import app.reseam.patch.patch
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.onAction
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.AWEME
import app.naxril.patches.tiktok.core.FEED_ITEM_LIST
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.feed.bindings.FeedFilter
import app.naxril.tiktok.feed.bindings.FeedRangeDialog
import app.naxril.tiktok.settings.FeedFilterSettings
import app.naxril.tiktok.settings.TikTokStrings

/**
 * Removes ads, survey cards, LIVE items, drama videos and out-of-range videos from the feed page,
 * matching the onlynazril Feed filter: each part has its own switch, ads are on by default and the
 * rest are off.
 *
 * The toggles and ranges are registered with the extension, which applies them at the page entry,
 * the insert callback and the shared model. Ads also answer three of the app's own gates, so the
 * mid-feed unit, the profile ad fetch and the cold-boot splash never reach the feed.
 */
val feedFilter =
    patch(TikTokPatchStrings.filterFeed) {
        description(TikTokPatchStrings.filterFeedDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Feed,
                TikTokStrings.sectionFeedFilter,
                FeedFilterSettings.hideAds,
                FeedFilterSettings.hideSurvey,
                FeedFilterSettings.hideLive,
                FeedFilterSettings.hideDrama,
                FeedFilterSettings.hideShop,
                FeedFilterSettings.viewsRange,
                FeedFilterSettings.likesRange,
                FeedFilterSettings.blockOutOfRangeCache,
                // Shown in the range dialog, hidden on the page by the host's stored layout.
                FeedFilterSettings.minViews,
                FeedFilterSettings.maxViews,
                FeedFilterSettings.minLikes,
                FeedFilterSettings.maxLikes,
            ),
        )

        execute {
            // The full filter must run at the home page's own entry. The fetch return fires for
            // only some paths; a page that reaches the presenter without it kept out-of-range
            // videos on screen. Other presenters never pass this hook.
            homePageEntry.before { call(FeedFilter.filterPage, param(0)) }
            feedItemsSet.before { call(FeedFilter.filterGenericSet, param(0)) }
            feedItemsClone.after { call(FeedFilter.filterGenericClone, result) }

            // An ad can reach the panel through DataLayerAbility without touching a page. The
            // insert callback and the survey-card shortcut are those two paths.
            insertCallback.before {
                val source = param(1)
                val list = param(2)
                list.assign(call(FeedFilter.filterInsertList, source, list))
            }
            surveyInsert.before {
                whenTrue(call(FeedFilter.isSurveyEnabled)) { returnVoid() }
            }

            feedApi.all
                .also { check(it.isNotEmpty()) { "No For You feed loaders" } }
                .forEach { it.after { FeedFilter.filter(result) } }
            fetchFeedList.after { FeedFilter.filter(result) }
            followingItems.after { returnValue(FeedFilter.filterFollowing(result)) }
            friendsPage.after { FeedFilter.filterFriends(result) }
            searchPage.after { FeedFilter.filterSearch(thisObject) }

            // The cold-cache entry downloads a feed video to disk. Refuse it there, before bytes
            // are written; deleting after the fact only hides a file TikTok already made.
            videoCache.before {
                whenFalse(call(FeedFilter.shouldCacheLocally, param(1))) { returnVoid() }
            }

            // Register the toggles and ranges the card filters read, with the extension.
            appEntry {
                FeedFilter.registerToggle(string("ADS"), string(FeedFilterSettings.hideAds.key), bool(FeedFilterSettings.hideAds.default))
                FeedFilter.registerToggle(string("SURVEY"), string(FeedFilterSettings.hideSurvey.key), bool(FeedFilterSettings.hideSurvey.default))
                FeedFilter.registerToggle(string("LIVE"), string(FeedFilterSettings.hideLive.key), bool(FeedFilterSettings.hideLive.default))
                FeedFilter.registerToggle(string("DRAMA"), string(FeedFilterSettings.hideDrama.key), bool(FeedFilterSettings.hideDrama.default))
                FeedFilter.registerToggle(string("SHOP"), string(FeedFilterSettings.hideShop.key), bool(FeedFilterSettings.hideShop.default))
                FeedFilter.registerToggle(string("BLOCK_CACHE"), string(FeedFilterSettings.blockOutOfRangeCache.key), bool(FeedFilterSettings.blockOutOfRangeCache.default))
                FeedFilter.registerRange(
                    string("VIEWS"),
                    string(FeedFilterSettings.minViews.key), string(FeedFilterSettings.maxViews.key),
                    string(FeedFilterSettings.minViews.default), string(FeedFilterSettings.maxViews.default),
                )
                FeedFilter.registerRange(
                    string("LIKES"),
                    string(FeedFilterSettings.minLikes.key), string(FeedFilterSettings.maxLikes.key),
                    string(FeedFilterSettings.minLikes.default), string(FeedFilterSettings.maxLikes.default),
                )
            }

            onAction(FeedFilterSettings.viewsRange) {
                call(
                    FeedRangeDialog.views,
                    activity,
                    string(FeedFilterSettings.minViews.key),
                    string(FeedFilterSettings.maxViews.key),
                    string(FeedFilterSettings.minViews.default),
                    string(FeedFilterSettings.maxViews.default),
                )
            }
            onAction(FeedFilterSettings.likesRange) {
                call(
                    FeedRangeDialog.likes,
                    activity,
                    string(FeedFilterSettings.minLikes.key),
                    string(FeedFilterSettings.maxLikes.key),
                    string(FeedFilterSettings.minLikes.default),
                    string(FeedFilterSettings.maxLikes.default),
                )
            }

            // The three ad paths that never reach the page or the shared model.
            gate(FeedFilterSettings.hideAds) {
                midFeedAd.alwaysReturnNull()
                profileFeedAdFetch.alwaysReturn()
                splashAdsEnabled.alwaysReturn(false)
            }
        }
    }

/**
 * The home presenter's page entry. Hooking the shared base class filtered every presenter in the
 * app, so the class is identified by the pager model's own four methods and the page entry is its
 * `handleData(Object)` bridge.
 */
private val homePageEntry =
    methodTarget("homePageEntry") {
        val owners =
            methods("pagerModels") {
                name("getListCount")
                returns(Type.Int)
                params()
            }.all.map { it.owner }.distinct()
        val pagerMethods = listOf("getItems", "getListCount", "insertItemList", "setItems")
        val home =
            owners.firstNotNullOfOrNull { owner ->
                val holder = bytecode.findClass(owner) ?: return@firstNotNullOfOrNull null
                val names = holder.methods.map { it.name }.toSet()
                if (!names.containsAll(pagerMethods)) return@firstNotNullOfOrNull null
                holder.methods.firstOrNull {
                    it.name == "handleData" &&
                        it.parameterTypes == listOf(Type.Object) &&
                        it.instructions.isNotEmpty()
                }
            } ?: error("The home feed page entry was not found")
        home
    }

private val feedItemList = klass("com.ss.android.ugc.aweme.feed.model.FeedItemList")
private val feedItemsSet =
    feedItemList.methods("feedItemsSet") {
        name("setItems")
        params(Type.List)
        returns(Type.Void)
    }.single()
private val feedItemsClone =
    feedItemList.methods("feedItemsClone") {
        name("clone")
        params()
        returns(FEED_ITEM_LIST)
    }.single()

private val feedPanel =
    klass("com.ss.android.ugc.aweme.feed.panel.BaseListFragmentPanel")
private val insertCallback =
    feedPanel.methods("feedInsert") {
        params(Type.Int, Type.String, Type.List)
        returns(Type.Void)
    }.single()
private val surveyInsert =
    feedPanel.methods("surveyInsert") {
        params(Type.Int, AWEME)
        returns(Type.Void)
        strings("survey_card")
    }.single()

/**
 * The feed's cold-cache entry: downloads an Aweme's video into the app's local storage. The last
 * parameter is an obfuscated callback whose name differs between musically and trill, so only its
 * position is fixed.
 */
private val videoCache =
    klass("com.ss.android.ugc.aweme.coldcache.VideoCacheImpl").method("cacheVideo") {
        name("LIZ")
        param(0, AWEME)
        param(1, Type.String)
        paramCount(3)
        returns(Type.Void)
    }

private val feedApi =
    klass("com.ss.android.ugc.aweme.feed.api.FeedApi").methods("feedApi") {
        returns(FEED_ITEM_LIST)
    }

private val fetchFeedList =
    klass("com.ss.android.ugc.aweme.feed.FeedApiService").method("fetchFeedList") {
        returns(FEED_ITEM_LIST)
    }

private const val FRIENDS_FEED_RESPONSE =
    "com.ss.android.ugc.aweme.friendstab.api.FriendsFeedResponse"

private val friendsPage =
    method("friendsPage") {
        flags(AccessFlags.STATIC)
        calls { name("getFriendsFeedListEnhance") }
        returns(FRIENDS_FEED_RESPONSE)
    }

private val searchPage =
    klass("com.ss.android.ugc.aweme.search.pages.result.topsearch.core.model.SearchMixFeedList")
        .method("setRequestId")

private val followingItems =
    klass("com.ss.android.ugc.aweme.follow.presenter.FollowFeedList").method("getItems") {
        returns(Type.List)
    }

private val midFeedAd =
    klass("com.ss.android.ugc.aweme.commercialize.feed.assem.midad.MidAdResponse").method(
        "getAweme"
    ) {
        returns(AWEME)
    }

// Launches every request for ads inserted between a profile's videos, on opening the feed and on
// loading more.
private val profileFeedAdFetch =
    method("profileFeedAdFetch") {
        inClass(klass("profileFeedAds") { strings("don't insert: author is empty.") })
        // musically 48.0.2 and trill 46.9.3 give this entry different parameters; the log string
        // inside the method is the stable anchor on both.
        strings("don't insert: author is empty.")
        returns(Type.Void)
    }

// TikTok's own switch for the full-screen ad at app start, which then continues as the first post.
private val splashAdsEnabled =
    method("splashAdsEnabled") {
        strings("ab_repo_cold_boot", "splash_ad_enable")
        flags(AccessFlags.STATIC)
        params()
        returns(Type.Boolean)
    }
