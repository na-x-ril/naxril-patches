// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.download

import app.reseam.patch.Type
import app.reseam.patch.dex.Opcode
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.methods
import app.reseam.patch.patch
import app.reseam.patch.point
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.AWEME
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.download.bindings.DownloadPermission
import app.naxril.tiktok.download.bindings.DownloadQuality
import app.naxril.tiktok.settings.DownloadSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val URL_MODEL = "com.ss.android.ugc.aweme.base.model.UrlModel"
private const val ACL_COMMON_SHARE = "com.ss.android.ugc.aweme.feed.model.ACLCommonShare"

val downloads =
    patch(TikTokPatchStrings.downloads) {
        description(TikTokPatchStrings.downloadsDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Download,
                TikTokStrings.sectionDownload,
                DownloadSettings.removeWatermark,
                DownloadSettings.downloadAnyPost,
                DownloadSettings.bestQuality,
            ),
        )

        execute {
            val sourceUrl =
                cleanSource
                    .point {
                        opcode(Opcode.IPUT_OBJECT)
                        field { type(URL_MODEL) }
                    }
                    .field("sourceUrl")
            gate(DownloadSettings.removeWatermark) {
                watermarkedSource.before {
                    thisObject.call(cleanSource, param(0), bool(true))
                    whenNotNull(thisObject.field(sourceUrl)) { returnVoid() }
                }
                imageWatermarks.all
                    .also {
                        check(it.size == 4) {
                            "Expected four image watermark steps, found ${it.size}"
                        }
                    }
                    .forEach { it.alwaysReturn() }
                downloadPermission.after { returnValue(DownloadPermission.untranscoded(result)) }
            }
            gate(DownloadSettings.downloadAnyPost) {
                downloadPermission.after { returnValue(DownloadPermission.allow(result)) }
                preventDownload.alwaysReturn(false)
            }
            gate(DownloadSettings.bestQuality) {
                downloadAddress.after {
                    returnValue(call(DownloadQuality.bestQuality, thisObject, result))
                }
            }
        }
    }

private val cleanSource =
    method("cleanSource") {
        strings("tag_no_water")
        params(AWEME, Type.Boolean)
        returns(Type.Void)
    }

private val watermarkedSource =
    method("watermarkedSource") {
        inClass(klass(cleanSource.owner))
        params(AWEME)
        returns(Type.Void)
    }

private val imageWatermarks =
    klass("com.ss.android.ugc.aweme.watermark.WaterMarkServiceImpl").methods("imageWatermarks") {
        returns(Type.Void)
        custom { name.startsWith("add") && name.endsWith("ToImage") }
    }

private val downloadPermission =
    klass("com.ss.android.ugc.aweme.feed.model.AwemeACLShare").method("getDownloadGeneral") {
        returns(ACL_COMMON_SHARE)
    }

private val preventDownload = klass(AWEME).method("isPreventDownload") { returns(Type.Boolean) }

private val downloadAddress =
    klass("com.ss.android.ugc.aweme.feed.model.Video").method("getDownloadAddr") {
        returns(URL_MODEL)
    }
