// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.tiktok.settings

import app.reseam.patch.settings.Choice
import app.reseam.patch.settings.SettingsGroup
import app.reseam.patch.settings.TakesEffect
import app.reseam.patch.settings.Vector
import app.reseam.patch.settings.Verbatim
import app.reseam.patch.settings.action
import app.reseam.patch.settings.choice
import app.reseam.patch.settings.text
import app.reseam.patch.settings.toggle

object FeedSettings : SettingsGroup(TikTokStrings) {
    // Name
    val handleNames by toggle(default = true, icon = Vector.lucide("at-sign"))
    val handleFeed by toggle(default = true, icon = Vector.lucide("clapperboard"))
    val handleComments by toggle(default = false, icon = Vector.lucide("message-square"))
    val copyHandle by toggle(default = true, icon = Vector.lucide("clipboard"))

    // Name: region and post time
    val regionMode by
        choice(
            default = "code",
            choices =
                listOf(
                    Choice("off", TikTokStrings.regionModeOff),
                    Choice("code", TikTokStrings.regionModeCode),
                    Choice("name", TikTokStrings.regionModeName),
                ),
            icon = Vector.lucide("globe"),
        )
    val postTime by toggle(default = false, icon = Vector.lucide("clock"))
    val compactTime by toggle(default = true, icon = Vector.lucide("timer"))
    val dateFormat by
        choice(
            default = "auto",
            choices =
                listOf(
                    Choice("auto", TikTokStrings.dateFormatAuto),
                    Choice("yyyy-MM-dd", Verbatim("yyyy-MM-dd")),
                    Choice("dd/MM/yyyy", Verbatim("dd/MM/yyyy")),
                    Choice("custom", TikTokStrings.dateFormatCustom),
                ),
            icon = Vector.lucide("calendar-clock"),
        )
    val customDatePattern by text(default = "", icon = Vector.lucide("text-cursor-input"))
    val hourInDates by toggle(default = true, icon = Vector.lucide("clock-alert"))

    // Pause
    val pauseImageSearch by toggle(default = true, icon = Vector.lucide("image-off"))

    // Search
    val hideVideoSearchBar by toggle(default = true, icon = Vector.lucide("search-x"))

    // Speed up
    val speedUpOnly by toggle(default = true, icon = Vector.lucide("fast-forward"))

    // Video
    val alwaysShowSeekBar by toggle(default = true, icon = Vector.lucide("sliders-horizontal"))
}

object TweaksSettings : SettingsGroup(TikTokStrings) {
    val profileAvatarLeft by toggle(default = true, icon = Vector.lucide("panel-left"))
    val seamlessSearch by toggle(default = true, icon = Vector.lucide("sparkles"))
    val autoLoadComments by toggle(default = true, icon = Vector.lucide("message-square"))
    val commentLoadThreshold by text(default = "20", icon = Vector.lucide("hash"))
    val threeTimesSpeed by toggle(default = true, icon = Vector.lucide("gauge"))
    val lockLongPressSpeed by toggle(default = true, icon = Vector.lucide("lock"))
    val longPressSpeedUp by toggle(default = true, icon = Vector.lucide("rabbit"))
    val takoQuickMention by toggle(default = true, icon = Vector.lucide("bot"))
    val followButtonInset by toggle(default = true, icon = Vector.lucide("mouse-pointer-click"))
    val minimalDetailAnimation by toggle(default = true, icon = Vector.lucide("scan-eye"))
}

object FeedFilterSettings : SettingsGroup(TikTokStrings) {
    val hideAds by toggle(default = true, icon = Vector.lucide("megaphone-off"))
    val hideSurvey by toggle(default = false, icon = Vector.lucide("file-x"))
    val hideLive by toggle(default = false, icon = Vector.lucide("radio"))
    val hideDrama by toggle(default = false, icon = Vector.lucide("video-off"))
    val hideShop by toggle(default = false, icon = Vector.lucide("shopping-bag"))
    val minViews by text(default = "", icon = Vector.lucide("eye"))
    val maxViews by text(default = "", icon = Vector.lucide("eye-off"))
    val minLikes by text(default = "", icon = Vector.lucide("trending-up"))
    val maxLikes by text(default = "", icon = Vector.lucide("trending-down"))
    val viewsRange by action(icon = Vector.lucide("eye"))
    val likesRange by action(icon = Vector.lucide("trending-up"))
    val blockOutOfRangeCache by toggle(default = true, icon = Vector.lucide("database-zap"))
}

object ResumePlaybackSettings : SettingsGroup(TikTokStrings) {
    val resumePlayback by toggle(default = false, icon = Vector.lucide("circle-play"))
    val resumeStartSeconds by text(default = "4", icon = Vector.lucide("skip-forward"))
    val resumeEndSeconds by text(default = "4", icon = Vector.lucide("skip-back"))
}

object ContentSettings : SettingsGroup(TikTokStrings) {
    val copyCommentsWithoutUsername by toggle(default = true, icon = Vector.lucide("clipboard"))
    val alwaysTranslateComments by toggle(default = true, icon = Vector.lucide("languages"))
    val profileBackground by toggle(default = false, icon = Vector.lucide("image"))
}

object PrivacySettings : SettingsGroup(TikTokStrings) {
    val hideCaptcha by toggle(default = true, icon = Vector.lucide("shield-check"))
    val disableLoginRequirement by toggle(default = true, icon = Vector.lucide("log-out"))
    val removeContactsPopup by toggle(default = true, icon = Vector.lucide("contact-round"))
}

object DownloadSettings : SettingsGroup(TikTokStrings) {
    val removeWatermark by toggle(default = true, icon = Vector.lucide("droplet-off"))
    val downloadAnyPost by toggle(default = true, icon = Vector.lucide("download"))
    val bestQuality by toggle(default = true, icon = Vector.lucide("badge-check"))
}

object BackupSettings : SettingsGroup(TikTokStrings) {
    val backupAll by action(icon = Vector.lucide("upload"))
    val restoreAll by action(icon = Vector.lucide("download"))
    val resetSettings by action(icon = Vector.lucide("rotate-ccw"))
}

object StreakSettings : SettingsGroup(TikTokStrings) {
    val streakReminder by
        toggle(
            default = false,
            icon = Vector.lucide("flame"),
            takesEffect = TakesEffect.IMMEDIATELY,
        )
    val streakRecipients by
        text(
            default = "",
            multiline = true,
            icon = Vector.lucide("users"),
            takesEffect = TakesEffect.IMMEDIATELY,
        )
    val streakRecipientPick by action(icon = Vector.lucide("contact-round"))
    val streakTime by
        text(
            default = "12:00",
            icon = Vector.lucide("clock"),
            takesEffect = TakesEffect.IMMEDIATELY,
        )
    val streakPickTime by action(icon = Vector.lucide("clock"))
    val streakDelivery by
        choice(
            default = "auto_open",
            choices =
                listOf(
                    Choice("auto_open", TikTokStrings.streakDeliveryAutoOpen),
                    Choice("auto_full", TikTokStrings.streakDeliveryAutoFull),
                    Choice("manual", TikTokStrings.streakDeliveryManual),
                ),
            icon = Vector.lucide("send"),
            takesEffect = TakesEffect.IMMEDIATELY,
        )
    val streakMessageType by
        choice(
            default = "text",
            choices =
                listOf(
                    Choice("text", TikTokStrings.streakMessageTypeText),
                    Choice("sticker", TikTokStrings.streakMessageTypeSticker),
                ),
            icon = Vector.lucide("message-square-text"),
            takesEffect = TakesEffect.IMMEDIATELY,
        )
    val streakMessage by
        text(
            default = "🔥",
            icon = Vector.lucide("message-circle"),
            takesEffect = TakesEffect.IMMEDIATELY,
        )
    val streakStickerPick by action(icon = Vector.lucide("image"))
    val streakSendNow by action(icon = Vector.lucide("send"))
    val streakResetState by action(icon = Vector.lucide("rotate-ccw"))
    val streakNotificationSettings by action(icon = Vector.lucide("bell"))
}

object MiscSettings : SettingsGroup(TikTokStrings) {
    val keepScreenOn by toggle(default = true, icon = Vector.lucide("sun"))
    val keepRefreshRate by toggle(default = false, icon = Vector.lucide("monitor-up"))
    val refreshRate by
        choice(
            default = "default",
            choices =
                listOf(
                    Choice("default", TikTokStrings.refreshRateDefault),
                    Choice("60", Verbatim("60 fps")),
                    Choice("90", Verbatim("90 fps")),
                    Choice("120", Verbatim("120 fps")),
                ),
            icon = Vector.lucide("monitor-up"),
        )
    val openFlags by action(icon = Vector.lucide("list-filter"))
}
