// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("StreakRecipientPicker")

package app.naxril.tiktok.streak

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsetsController
import android.widget.BaseAdapter
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import app.naxril.bundle.Logger
import app.naxril.bundle.ReseamPatches
import app.naxril.bundle.openHttp
import app.naxril.bundle.postToMainThread
import app.naxril.tiktok.settings.StreakSettings
import app.naxril.tiktok.settings.TikTokStrings
import app.reseam.runtime.Export
import app.reseam.runtime.ui.Tokens
import app.reseam.runtime.ui.Ui
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val SEARCH_DELAY_MS = 180L
private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")
private val picking = AtomicBoolean()
private val avatarImages = Executors.newFixedThreadPool(4)

/**
 * The recipient picker: a full-screen list of message contacts, modelled on the feature-flags
 * screen. Tapping a row toggles it; the top-bar back action and Save both persist the selection.
 */
@Export
fun pickRecipients(activity: Activity) {
    if (!picking.compareAndSet(false, true)) return
    Thread(
        {
            val context = activity.applicationContext
            val self =
                boundOwner(context)
                    ?: awaitSignedIn(SystemClock.elapsedRealtime() + 15_000L)
            val contacts =
                if (self == null) {
                    emptyList()
                } else {
                    runCatching { messageContacts(context, self) }
                        .onFailure { Logger.warn(it) { "Streak: recipient picker load failed" } }
                        .getOrDefault(emptyList())
                }
            postToMainThread {
                picking.set(false)
                if (!activity.isFinishing) {
                    val ui = runCatching { ReseamPatches.bundle().ui(activity) }.getOrNull()
                    if (ui != null) RecipientDialog(activity, ui, contacts).show()
                }
            }
        },
        "naxril-streak-recipient-picker",
    ).start()
}

private class RecipientDialog(
    private val activity: Activity,
    private val ui: Ui,
    contacts: List<MessageContact>,
) {
    private val dialog = Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar)
    private val handler = Handler(Looper.getMainLooper())
    private val entries =
        contacts
            .mapNotNull { contact ->
                handleOf(contact.handle)?.let {
                    Entry(it, contact.nickname, contact.avatarUrl, contact.mutual)
                }
            }
            .distinctBy { it.handle }
    private val selected = recipients().toMutableSet()
    private var filtered: List<Entry> = entries
    private var query = ""
    private var friendOnly = false

    private lateinit var adapter: Adapter
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private lateinit var status: TextView
    private lateinit var chips: LinearLayout

    private val filter = Runnable { applyFilter() }

    @Suppress("DEPRECATION")
    fun show() {
        val root =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(ui.colors.surface)
                fitsSystemWindows = true
            }
        root.addView(
            ui.topBar(TikTokStrings.streakRecipientsPickTitle) { save() },
            matchWidth(),
        )
        val search = ui.searchBar(TikTokStrings.streakRecipientsPickSearchHint)
        search.onQueryChange {
            query = it
            handler.removeCallbacks(filter)
            handler.postDelayed(filter, SEARCH_DELAY_MS)
        }
        root.addView(
            search,
            matchWidth().apply {
                leftMargin = ui.px(16f)
                rightMargin = ui.px(16f)
                bottomMargin = ui.px(8f)
            },
        )
        chips =
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                clipToPadding = false
                setPadding(ui.px(16f), 0, ui.px(16f), 0)
            }
        root.addView(
            HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(chips)
            },
            matchWidth().apply { bottomMargin = ui.px(8f) },
        )
        status = ui.text("", ui.type.labelMedium, ui.colors.onSurfaceVariant)
        val save = ui.button(TikTokStrings.streakRecipientsPickSave) { save() }.apply {
            minHeight = ui.px(32f)
            minimumHeight = ui.px(32f)
        }
        val statusRow =
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.px(20f), 0, ui.px(8f), ui.px(6f))
                addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(
                    save,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        root.addView(statusRow, matchWidth())
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnDismissListener { handler.removeCallbacks(filter) }
        adapter = Adapter()
        list =
            ListView(activity).apply {
                this.adapter = this@RecipientDialog.adapter
                divider = ColorDrawable(android.graphics.Color.TRANSPARENT)
                dividerHeight = ui.px(Tokens.SPACE_XS.toFloat())
                setBackgroundColor(ui.colors.surface)
                setPadding(
                    ui.px(Tokens.SPACE_LG.toFloat()),
                    ui.px(Tokens.SPACE_XS.toFloat()),
                    ui.px(Tokens.SPACE_LG.toFloat()),
                    ui.px(Tokens.SPACE_XXL.toFloat()),
                )
                clipToPadding = false
                setOnItemClickListener { _, _, position, _ ->
                    filtered.getOrNull(position)?.let { toggle(it) }
                }
            }
        empty =
            ui.text("", ui.type.bodyMedium, ui.colors.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setPadding(ui.px(32f), ui.px(48f), ui.px(32f), ui.px(32f))
                visibility = View.GONE
            }
        list.emptyView = empty
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnDismissListener { handler.removeCallbacks(filter) }
        dialog.window?.let { window ->
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.setBackgroundDrawable(ColorDrawable(ui.colors.surface))
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            window.statusBarColor = ui.colors.surface
            window.navigationBarColor = ui.colors.surface
            val light = !ui.theme.dark
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val appearance =
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                window.insetsController?.setSystemBarsAppearance(
                    if (light) appearance else 0,
                    appearance,
                )
            } else {
                val decor = window.decorView
                val flags =
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                val visibility = decor.systemUiVisibility
                decor.systemUiVisibility = if (light) visibility or flags else visibility and flags.inv()
            }
        }
        renderChips()
        applyFilter()
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }

    private fun applyFilter() {
        val tokens = tokens(query)
        val matching =
            entries.filter { entry ->
                (!friendOnly || entry.mutual) && tokens.all { entry.search.contains(it) }
            }
        filtered = ranked(query, matching)
        adapter.notifyDataSetChanged()
        status.text =
            String.format(Locale.getDefault(), TikTokStrings.streakRecipientsPickSelected, selected.size)
        empty.text =
            when {
                entries.isEmpty() -> TikTokStrings.streakRecipientsPickEmpty
                filtered.isEmpty() -> TikTokStrings.streakRecipientsPickNoMatch
                else -> ""
            }
    }

    private fun renderChips() {
        chips.removeAllViews()
        addChip(TikTokStrings.streakRecipientsPickChipAll, !friendOnly) { friendOnly = false }
        addChip(TikTokStrings.streakRecipientsPickChipFriends, friendOnly) { friendOnly = true }
    }

    private fun addChip(label: String, selected: Boolean, onClick: () -> Unit) {
        val radius = 999f
        val chip =
            ui.text(
                label,
                ui.type.labelLarge,
                if (selected) ui.colors.onPrimary else ui.colors.onSurfaceVariant,
            ).apply {
                gravity = Gravity.CENTER
                minimumHeight = ui.px(32f)
                setPadding(ui.px(12f), 0, ui.px(12f), 0)
                background =
                    ui.ripple(
                        ui.shape(
                            if (selected) ui.colors.primary else ui.colors.surfaceContainerHigh,
                            radius,
                        ),
                        radius,
                        radius,
                        if (selected) ui.colors.onPrimary else ui.colors.onSurface,
                    )
                setOnClickListener {
                    onClick()
                    renderChips()
                    applyFilter()
                }
            }
        chips.addView(
            chip,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = ui.px(8f) },
        )
    }

    private fun ranked(value: String, values: List<Entry>): List<Entry> {
        val normalized = normalize(value)
        if (normalized.isEmpty()) return values
        val first = normalized.substringBefore(' ')
        return values.sortedWith(
            compareBy<Entry> { entry ->
                when {
                    entry.handleSearch.startsWith(normalized) -> 0
                    entry.nicknameSearch.startsWith(normalized) -> 0
                    entry.handleSearch.startsWith(first) -> 1
                    entry.nicknameSearch.startsWith(first) -> 1
                    else -> 2
                }
            }.thenBy { it.handle },
        )
    }

    private fun toggle(entry: Entry) {
        if (!selected.add(entry.handle)) selected.remove(entry.handle)
        adapter.notifyDataSetChanged()
        status.text =
            String.format(Locale.getDefault(), TikTokStrings.streakRecipientsPickSelected, selected.size)
    }

    private fun save() {
        val chosen = entries.filter { it.handle in selected }.map { it.handle }
        StreakSettings.streakRecipients.value = chosen.joinToString(", ")
        ReseamPatches.bundle().refreshRows()
        dialog.dismiss()
    }

    private fun tokens(value: String): List<String> =
        normalize(value).split(' ').filter { it.isNotEmpty() }

    private fun matchWidth() =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = filtered.size

        override fun getItem(position: Int): Entry = filtered[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, recycled: View?, parent: ViewGroup?): View {
            val row = recycled as? LinearLayout ?: buildRow()
            val holder = row.tag as Holder
            val entry = filtered[position]
            val nickname = entry.nickname?.takeIf { it.isNotBlank() }
            holder.title.text = nickname ?: "@${entry.handle}"
            holder.supporting.text = if (nickname == null) "" else "@${entry.handle}"
            holder.supporting.visibility = if (nickname == null) View.GONE else View.VISIBLE
            val checked = entry.handle in selected
            holder.check.text = if (checked) "✓" else ""
            holder.check.setTextColor(
                if (checked) ui.colors.onPrimary else ui.colors.onSurfaceVariant,
            )
            holder.check.background =
                ui.shape(if (checked) ui.colors.primary else ui.colors.surfaceContainerHigh, 999f)
            loadAvatar(activity, entry.avatarUrl, holder.avatar)
            shape(row, position == 0, position == filtered.lastIndex)
            return row
        }
    }

    private fun buildRow(): LinearLayout {
        val avatar =
            ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = ui.shape(ui.colors.surfaceContainerHigh, 999f)
                outlineProvider =
                    object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setOval(0, 0, view.width, view.height)
                        }
                    }
                clipToOutline = true
                layoutParams =
                    LinearLayout.LayoutParams(ui.px(40f), ui.px(40f)).apply {
                        marginEnd = ui.px(12f)
                    }
            }
        val title = ui.text("", ui.type.titleMedium, ui.colors.onSurface)
        val supporting = ui.text("", ui.type.bodyMedium, ui.colors.onSurfaceVariant)
        val texts =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(title)
                addView(supporting)
            }
        val check =
            ui.text("", ui.type.labelLarge, ui.colors.onSurfaceVariant).apply {
                textSize = 18f
                gravity = Gravity.CENTER
                layoutParams =
                    LinearLayout.LayoutParams(ui.px(28f), ui.px(28f)).apply { marginStart = ui.px(12f) }
            }
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.px(16f), ui.px(12f), ui.px(16f), ui.px(12f))
            addView(avatar)
            addView(
                texts,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(check)
            tag = Holder(avatar, title, supporting, check)
        }
    }

    private fun shape(row: View, first: Boolean, last: Boolean) {
        val top = (if (first) Tokens.RADIUS_LG else Tokens.RADIUS_SM).toFloat()
        val bottom = (if (last) Tokens.RADIUS_LG else Tokens.RADIUS_SM).toFloat()
        row.background =
            ui.ripple(
                ui.shape(ui.colors.surfaceContainer, top, bottom),
                top,
                bottom,
                ui.colors.onSurface,
            )
    }

    private class Holder(
        val avatar: ImageView,
        val title: TextView,
        val supporting: TextView,
        val check: TextView,
    )

    private class Entry(
        val handle: String,
        val nickname: String?,
        val avatarUrl: String?,
        val mutual: Boolean,
    ) {
        val handleSearch: String = normalize(handle)
        val nicknameSearch: String = normalize(nickname.orEmpty())
        val search: String = normalize("$handle ${nickname.orEmpty()}")
    }
}

/** Loads [url] into a recycled row's avatar, ignoring results for rows that were rebound. */
private fun loadAvatar(context: Context, url: String?, view: ImageView) {
    view.setImageDrawable(null)
    if (url.isNullOrBlank()) {
        view.tag = null
        return
    }
    view.tag = url
    val cache = File(context.cacheDir, "streak-avatars").apply { mkdirs() }
    val file = File(cache, Integer.toHexString(url.hashCode()))
    avatarImages.execute {
        val bytes =
            runCatching {
                if (file.isFile) {
                    file.readBytes()
                } else {
                    val downloaded =
                        openHttp(url) {
                            connectTimeout = 8_000
                            readTimeout = 8_000
                            inputStream.use { it.readBytes() }
                        }
                    if (downloaded.isNotEmpty()) {
                        val temp = File(cache, "${file.name}.tmp")
                        temp.writeBytes(downloaded)
                        temp.renameTo(file)
                    }
                    downloaded
                }
            }
                .getOrDefault(ByteArray(0))
        val bitmap =
            if (bytes.isEmpty()) null else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        if (bitmap != null) {
            view.post { if (view.tag == url) view.setImageBitmap(bitmap) }
        }
    }
}

private fun normalize(value: String): String =
    value.lowercase(Locale.ROOT).replace(SEPARATORS, " ").trim()
