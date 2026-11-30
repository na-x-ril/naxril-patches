// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.bundle

import android.app.Activity
import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import app.reseam.runtime.ui.Tokens
import app.reseam.runtime.ui.Ui

/**
 * A dialog surface in the app's settings style: header, body, and an action row. Actions close the
 * dialog before they run, like the runtime's own dialogs.
 */
class DialogSurface(private val activity: Activity, private val ui: Ui) {
    private var title: CharSequence? = null
    private var message: CharSequence? = null
    private var content: View? = null
    private var actions: List<DialogButton> = emptyList()

    fun title(value: CharSequence?): DialogSurface = apply { title = value }

    fun message(value: CharSequence?): DialogSurface = apply { message = value }

    fun content(view: View?): DialogSurface = apply { content = view }

    fun actions(vararg buttons: DialogButton): DialogSurface = apply {
        actions = buttons.toList()
    }

    fun show(): Dialog {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val padding = ui.px(Tokens.SPACE_XXL.toFloat())
        val container =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = ui.shape(ui.colors.surfaceContainerHigh, Tokens.RADIUS_XL.toFloat())
                setPadding(0, padding, 0, padding)
            }

        if (title != null || message != null) {
            val header =
                LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(padding, 0, padding, 0)
                }
            title?.let {
                header.addView(ui.text(it, ui.type.headlineSmall, ui.colors.onSurface))
            }
            message?.let {
                header.addView(
                    ui.text(it, ui.type.bodyMedium, ui.colors.onSurfaceVariant).apply {
                        setPadding(
                            0,
                            if (title != null) ui.px(Tokens.SPACE_LG.toFloat()) else 0,
                            0,
                            0,
                        )
                    },
                )
            }
            container.addView(header, matchWidth())
        }

        content?.let {
            container.addView(
                it,
                matchWidth().apply {
                    leftMargin = padding
                    rightMargin = padding
                    topMargin = ui.px(Tokens.SPACE_LG.toFloat())
                },
            )
        }

        if (actions.isNotEmpty()) {
            val buttons =
                dialogButtonRow(
                    activity,
                    ui,
                    *actions
                        .map { action ->
                            DialogButton(
                                action.label,
                                action.minWidthDp,
                                action.horizontalPaddingDp,
                            ) {
                                dialog.dismiss()
                                action.onClick()
                            }
                        }
                        .toTypedArray(),
                )
            buttons.setPadding(
                padding,
                ui.px(Tokens.SPACE_LG.toFloat()),
                padding - ui.px(Tokens.SPACE_MD.toFloat()),
                0,
            )
            container.addView(buttons, matchWidth())
        }

        dialog.setContentView(container)
        dialog.window?.let { window ->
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
        dialog.show()
        return dialog
    }

    private fun matchWidth() =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
}

fun dialogSurface(activity: Activity, ui: Ui): DialogSurface = DialogSurface(activity, ui)

/** Two fields side by side, with one gap between them. */
fun dialogFieldRow(activity: Activity, ui: Ui, first: View, second: View): LinearLayout =
    LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        val gap = ui.px(12f)
        addView(
            first,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = gap
            },
        )
        addView(second, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
