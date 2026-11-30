// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("FeedRangeDialog")

package app.naxril.tiktok.feed

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import app.naxril.bundle.DialogButton
import app.naxril.bundle.ReseamPatches
import app.naxril.bundle.dialogFieldRow
import app.naxril.bundle.dialogSurface
import app.reseam.runtime.Export
import app.reseam.runtime.TextValue

/** Opens the two-field min/max dialog the source uses, for the view-count range. */
@Export
fun views(
    activity: Activity,
    minKey: String,
    maxKey: String,
    minDefault: String,
    maxDefault: String,
) = edit(activity, "Views", minKey, maxKey, minDefault, maxDefault)

/** Opens the two-field min/max dialog for the digg-count range. */
@Export
fun likes(
    activity: Activity,
    minKey: String,
    maxKey: String,
    minDefault: String,
    maxDefault: String,
) = edit(activity, "Likes", minKey, maxKey, minDefault, maxDefault)

private fun edit(
    activity: Activity,
    label: String,
    minKey: String,
    maxKey: String,
    minDefault: String,
    maxDefault: String,
) {
    val minValue = TextValue(ReseamPatches.NAME, minKey, minDefault)
    val maxValue = TextValue(ReseamPatches.NAME, maxKey, maxDefault)
    val ui = runCatching { ReseamPatches.bundle().ui(activity) }.getOrNull()
    if (ui != null) {
        val min = ui.textField("Min").text(minValue.value)
        val max = ui.textField("Max").text(maxValue.value)
        min.field.inputType = InputType.TYPE_CLASS_NUMBER
        max.field.inputType = InputType.TYPE_CLASS_NUMBER
        dialogSurface(activity, ui)
            .title("$label range")
            .message("Empty leaves that bound off.")
            .content(dialogFieldRow(activity, ui, min, max))
            .actions(
                DialogButton("Cancel") {},
                DialogButton("Set", 76f, 12f) {
                    apply(minValue, maxValue, min.text, max.text)
                },
            )
            .show()
        return
    }

    val min = field(activity, "Min", minValue.value)
    val max = field(activity, "Max", maxValue.value)
    val gap = (12 * activity.resources.displayMetrics.density).toInt()
    val row = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(
            min,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = gap
            },
        )
        addView(max, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }
    AlertDialog.Builder(activity)
        .setTitle("$label range")
        .setMessage("Empty leaves that bound off.")
        .setView(row)
        .setPositiveButton("Set") { _, _ -> apply(minValue, maxValue, min.text.toString(), max.text.toString()) }
        .setNegativeButton("Cancel", null)
        .show()
}

private fun apply(minValue: TextValue, maxValue: TextValue, minText: String, maxText: String) {
    val low = number(minText)
    val high = number(maxText)
    if (low.isNotEmpty() && high.isNotEmpty() && low.toLong() > high.toLong()) {
        minValue.value = high
        maxValue.value = low
    } else {
        minValue.value = low
        maxValue.value = high
    }
}

private fun field(activity: Activity, hint: String, value: String): EditText =
    EditText(activity).apply {
        this.hint = hint
        setText(value)
        setSelection(text.length)
        inputType = InputType.TYPE_CLASS_NUMBER
        textSize = 16f
    }

private fun number(value: String): String = value.trim().takeIf { it.toLongOrNull() != null }.orEmpty()
