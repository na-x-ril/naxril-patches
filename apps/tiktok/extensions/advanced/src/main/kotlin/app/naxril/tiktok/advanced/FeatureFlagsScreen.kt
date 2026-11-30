// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("FeatureFlagsScreen")

package app.naxril.tiktok.advanced

import android.app.Activity
import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import app.naxril.bundle.ReseamPatches
import app.reseam.runtime.Export
import app.reseam.runtime.ui.ListItem
import app.reseam.runtime.ui.Tokens
import app.reseam.runtime.ui.Ui
import java.util.Locale

private const val SEARCH_DELAY_MS = 180L
private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

/**
 * The feature-flag picker. Rows are recycled by a [ListView], so opening the screen does not build
 * one view per flag. The search is ours: debounced, and it matches every word instead of the one
 * substring Reseam's [app.reseam.runtime.ui.ListScreen] looks for.
 */
@Export
fun openFlagsScreen(activity: Activity) {
    val ui = runCatching { ReseamPatches.bundle().ui(activity) }.getOrNull() ?: return
    FlagsDialog(activity, ui).show()
}

private class FlagsDialog(private val activity: Activity, private val ui: Ui) {
    private val dialog = Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar)
    private val handler = Handler(Looper.getMainLooper())
    private val entries = load()
    private val types = entries.map { it.type }.distinct().sorted()
    private var filtered = entries
    private var query = ""
    private var typeFilter: String? = null
    private var onlyOverridden = false

    private lateinit var adapter: Adapter
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private lateinit var status: TextView
    private lateinit var reset: TextView
    private lateinit var chips: LinearLayout

    private val filter =
        Runnable {
            applyFilter()
        }

    @Suppress("DEPRECATION")
    fun show() {
        val root =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(ui.colors.surface)
                fitsSystemWindows = true
            }
        root.addView(ui.topBar("Feature flags") { dialog.dismiss() }, matchWidth())
        val search = ui.searchBar(searchHint())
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
        status = ui.text("", ui.type.labelMedium, ui.colors.onSurfaceVariant)
        reset = ui.button("Reset all") { confirmReset() }.apply {
            minHeight = ui.px(32f)
            minimumHeight = ui.px(32f)
        }
        val statusRow =
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(ui.px(20f), 0, ui.px(8f), ui.px(6f))
                addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(reset, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        chips =
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                clipToPadding = false
                setPadding(ui.px(16f), 0, ui.px(16f), 0)
            }
        renderChips()
        root.addView(
            HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(chips)
            },
            matchWidth().apply { bottomMargin = ui.px(8f) },
        )
        root.addView(statusRow, matchWidth())
        adapter = Adapter()
        list =
            ListView(activity).apply {
                this.adapter = this@FlagsDialog.adapter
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
                    filtered.getOrNull(position)?.let(::edit)
                }
            }
        empty =
            ui.text("", ui.type.bodyMedium, ui.colors.onSurfaceVariant).apply {
                gravity = android.view.Gravity.CENTER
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
                @Suppress("DEPRECATION")
                val decor = window.decorView
                val flags =
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                @Suppress("DEPRECATION")
                val visibility = decor.systemUiVisibility
                @Suppress("DEPRECATION")
                decor.systemUiVisibility = if (light) visibility or flags else visibility and flags.inv()
            }
        }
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
                (typeFilter == null || entry.type == typeFilter) &&
                    (!onlyOverridden || entry.override != null) &&
                    tokens.all { entry.search.contains(it) }
            }
        filtered = ranked(query, matching)
        adapter.notifyDataSetChanged()
        val filteredByHand = tokens.isNotEmpty() || typeFilter != null || onlyOverridden
        status.text =
            if (!filteredByHand) "${entries.size} flags"
            else "${filtered.size} of ${entries.size} flags"
        val hasOverrides = entries.any { it.override != null }
        reset.isEnabled = hasOverrides
        reset.alpha = if (hasOverrides) 1f else Tokens.DISABLED
        empty.text =
            when {
                entries.isEmpty() -> "No flags recorded yet.\nBrowse TikTok for a moment, then come back."
                filtered.isEmpty() -> "No flags match the current filters."
                else -> ""
            }
    }

    private fun ranked(value: String, values: List<Entry>): List<Entry> {
        val normalized = normalize(value)
        if (normalized.isEmpty()) return values
        val first = normalized.substringBefore(' ')
        return values.sortedWith(
            compareBy<Entry> { entry ->
                when {
                    entry.keySearch.startsWith(normalized) -> 0
                    entry.keySearch.startsWith(first) -> 1
                    else -> 2
                }
            }.thenBy { it.key },
        )
    }

    private fun renderChips() {
        chips.removeAllViews()
        addChip("All", typeFilter == null && !onlyOverridden) {
            typeFilter = null
            onlyOverridden = false
        }
        types.forEach { type ->
            addChip(type, typeFilter == type) {
                typeFilter = if (typeFilter == type) null else type
            }
        }
        addChip("Overridden", onlyOverridden) { onlyOverridden = !onlyOverridden }
    }

    private fun addChip(label: String, selected: Boolean, onClick: () -> Unit) {
        val radius = 999f
        val chip =
            ui.text(
                label,
                ui.type.labelLarge,
                if (selected) ui.colors.onPrimary else ui.colors.onSurfaceVariant,
            ).apply {
                gravity = android.view.Gravity.CENTER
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

    private fun edit(entry: Entry) {
        val edit = Dialog(activity)
        edit.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val padding = ui.px(Tokens.SPACE_XXL.toFloat())
        val container =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = ui.shape(ui.colors.surfaceContainerHigh, Tokens.RADIUS_XL.toFloat())
                setPadding(0, padding, 0, padding)
            }
        val header =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(padding, 0, padding, 0)
            }
        header.addView(
            ui.text(entry.key, ui.type.headlineSmall, ui.colors.onSurface),
            matchWidth(),
        )
        header.addView(
            ui.text(entry.details(), ui.type.bodyMedium, ui.colors.onSurfaceVariant).apply {
                setPadding(0, ui.px(Tokens.SPACE_LG.toFloat()), 0, 0)
            },
            matchWidth(),
        )
        container.addView(header, matchWidth())
        val input = ui.textField("Value").text(entry.override ?: entry.default)
        container.addView(
            input,
            matchWidth().apply {
                leftMargin = padding
                rightMargin = padding
                topMargin = ui.px(Tokens.SPACE_LG.toFloat())
            },
        )
        val buttons =
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
                setPadding(padding, ui.px(Tokens.SPACE_LG.toFloat()), padding - ui.px(12f), 0)
            }
        buttons.addView(
            actionButton("Cancel") { edit.dismiss() },
            buttonParams(1f, buttons.childCount),
        )
        if (entry.override != null) {
            buttons.addView(
                actionButton("Remove") {
                    removeOverride(entry.key)
                    entry.override = null
                    update(entry)
                    edit.dismiss()
                },
                buttonParams(1f, buttons.childCount),
            )
        }
        buttons.addView(
            actionButton("Set") {
                setOverride(entry.key, input.text)
                entry.override = input.text
                update(entry)
                edit.dismiss()
            },
            buttonParams(1.15f, buttons.childCount),
        )
        container.addView(buttons, matchWidth())
        edit.setContentView(container)
        edit.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(0))
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(Tokens.SCRIM)
            val width =
                (activity.resources.displayMetrics.widthPixels -
                        2 * ui.px((Tokens.SPACE_XXXL + Tokens.SPACE_SM).toFloat()))
                    .coerceAtMost(ui.px(Tokens.DIALOG_MAX_WIDTH.toFloat()))
                    .coerceAtLeast(ui.px(Tokens.DIALOG_MIN_WIDTH.toFloat()))
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        edit.show()
    }

    private fun confirmReset() {
        val count = entries.count { it.override != null }
        if (count == 0) return
        ui.dialog()
            .title("Reset all overrides")
            .message("Remove $count flag overrides?")
            .dismissAction("Cancel")
            .action("Reset") {
                clearOverrides()
                entries.forEach {
                    it.override = null
                    it.search = it.searchText()
                }
                applyFilter()
            }
            .show()
    }

    private fun update(entry: Entry) {
        entry.search = entry.searchText()
        applyFilter()
    }

    private fun actionButton(label: String, onClick: () -> Unit) =
        ui.button(label) { onClick() }

    private fun buttonParams(weight: Float, index: Int) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
            if (index > 0) marginStart = ui.px(Tokens.SPACE_SM.toFloat())
        }

    private fun searchHint() =
        if (entries.isEmpty()) "Search flags" else "Search ${entries.size} flags"

    private fun load(): List<Entry> {
        val overrides = overridden()
        return seenFlags()
            .toSortedMap()
            .map { (key, value) -> Entry(key, value, overrides[key]) }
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
            val row = recycled as? ListItem ?: ui.listItem(null)
            val entry = filtered[position]
            row.title(entry.key)
            row.supporting(entry.supporting())
            row.onClick { edit(entry) }
            shape(row, position == 0, position == filtered.lastIndex)
            return row
        }
    }

    private fun shape(row: ListItem, first: Boolean, last: Boolean) {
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

    private class Entry(
        val key: String,
        raw: String,
        var override: String?,
    ) {
        val type: String = raw.substringBefore('|', "null")
        val default: String = raw.substringAfter('|', raw)
        val keySearch: String = normalize(key)
        var search: String = searchText()

        fun supporting(): String =
            buildString {
                append(type).append(" · default ").append(default)
                append(" · overridden ").append(override ?: "-")
            }

        fun details(): String =
            buildString {
                append("Type: ").append(type)
                append("\nDefault: ").append(default)
                append("\nOverridden: ").append(override ?: "-")
            }

        fun searchText(): String = normalize("$key $type $default ${override.orEmpty()}")
    }
}

private fun normalize(value: String): String =
    value.lowercase(Locale.ROOT).replace(SEPARATORS, " ").trim()
