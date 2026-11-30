// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.bundle

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import app.reseam.runtime.ui.Ui

/** One action in a [dialogButtonRow]. */
class DialogButton(
    val label: String,
    val minWidthDp: Float = 68f,
    val horizontalPaddingDp: Float = 8f,
    val onClick: () -> Unit,
)

/**
 * A dialog's action row in the Reseam button style, with a smaller inner padding than the runtime
 * uses. Buttons stay at 40 dp and capsule shaped. A row that cannot fit stacks instead of clipping.
 */
fun dialogButtonRow(activity: Activity, ui: Ui, vararg buttons: DialogButton): LinearLayout =
    DialogButtonRow(activity, ui, buttons.toList())

private class DialogButtonRow(
    activity: Activity,
    private val ui: Ui,
    buttons: List<DialogButton>,
) : LinearLayout(activity) {
    private val gap = ui.px(8f)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        buttons.forEachIndexed { index, spec ->
            val button =
                ui.button(spec.label) { spec.onClick() }.apply {
                    setPadding(
                        ui.px(spec.horizontalPaddingDp),
                        0,
                        ui.px(spec.horizontalPaddingDp),
                        0,
                    )
                    minWidth = ui.px(spec.minWidthDp)
                }
            addView(
                button,
                LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    .apply { if (index > 0) marginStart = gap },
            )
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available = MeasureSpec.getSize(widthMeasureSpec) - paddingStart - paddingEnd
        var natural = gap * (childCount - 1).coerceAtLeast(0)
        for (index in 0 until childCount) {
            getChildAt(index).measure(
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            )
            natural += getChildAt(index).measuredWidth
        }

        val horizontal = natural <= available
        orientation = if (horizontal) HORIZONTAL else VERTICAL
        for (index in 0 until childCount) {
            val params = getChildAt(index).layoutParams as LayoutParams
            params.width =
                if (horizontal) ViewGroup.LayoutParams.WRAP_CONTENT
                else ViewGroup.LayoutParams.MATCH_PARENT
            params.marginStart = if (horizontal && index > 0) gap else 0
            params.topMargin = if (!horizontal && index > 0) gap else 0
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
