package com.obukhow.jaecoo.wifimanager.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import androidx.core.widget.ImageViewCompat
import com.obukhow.jaecoo.wifimanager.ui.theme.AppPalette
import kotlin.math.roundToInt

enum class ButtonKind { PRIMARY, SECONDARY, DANGER }

object Widgets {
    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()

    fun rounded(fill: Int, stroke: Int, radiusDp: Float, density: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radiusDp * density
            setStroke((1 * density).roundToInt().coerceAtLeast(1), stroke)
        }

    fun stylePillButton(
        button: Button,
        kind: ButtonKind,
        palette: AppPalette,
    ) {
        button.isAllCaps = false
        button.stateListAnimator = null
        button.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        button.minHeight = dp(button.context, 56)
        button.setPadding(dp(button.context, 20), dp(button.context, 14), dp(button.context, 20), dp(button.context, 14))

        val density = button.resources.displayMetrics.density
        val (fill, text, stroke) = when (kind) {
            ButtonKind.PRIMARY -> Triple(palette.accent, palette.onAccent, palette.accent)
            ButtonKind.SECONDARY -> Triple(palette.button, palette.primaryText, palette.outline)
            ButtonKind.DANGER -> Triple(palette.danger, Color.WHITE, palette.danger)
        }
        val height = if (button.height > 0) button.height else button.minHeight
        val radius = minOf(24f * density, height * 20f / 56)
        button.setTextColor(text)
        button.background = RippleDrawable(
            ColorStateList.valueOf(palette.ripple),
            GradientDrawable().apply {
                setColor(fill)
                cornerRadius = radius
                setStroke((1 * density).roundToInt().coerceAtLeast(1), stroke)
            },
            null,
        )
        button.foreground = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_focused),
                GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = radius
                    setStroke((3 * density).roundToInt(), palette.focusRing)
                },
            )
        }
    }

    fun applyLargeSwitch(switch: Switch, palette: AppPalette) {
        val density = switch.resources.displayMetrics.density
        fun px(value: Int) = (value * density).roundToInt()
        val thumbInset = px(3)
        switch.thumbDrawable = InsetDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setSize(px(28), px(28))
                setColor(Color.WHITE)
            },
            thumbInset,
        )
        switch.trackDrawable = GradientDrawable().apply {
            cornerRadius = px(17).toFloat()
            setSize(px(60), px(34))
            setColor(Color.WHITE)
            alpha = (0.3f * 255).roundToInt()
        }
        switch.switchMinWidth = px(60)
        switch.showText = false
        switch.thumbTintList = ColorStateList(
            arrayOf(
                intArrayOf(-android.R.attr.state_enabled),
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(),
            ),
            intArrayOf(
                ColorUtils.setAlphaComponent(palette.secondaryText, 0x61),
                palette.accent,
                palette.secondaryText,
            ),
        )
        switch.trackTintList = ColorStateList(
            arrayOf(
                intArrayOf(-android.R.attr.state_enabled),
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(),
            ),
            intArrayOf(
                ColorUtils.setAlphaComponent(palette.trackOff, 0x61),
                palette.accentTrack,
                palette.trackOff,
            ),
        )
    }

    fun sectionTitle(context: Context, text: String, palette: AppPalette): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 14f
            setTextColor(palette.accent)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.04f
            setPadding(0, dp(context, 8), 0, dp(context, 10))
        }

    fun bodyText(context: Context, text: String, palette: AppPalette, sizeSp: Float = 16f): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(palette.primaryText)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }

    fun mutedText(context: Context, text: String, palette: AppPalette, sizeSp: Float = 14f): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(palette.secondaryText)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }

    fun card(
        context: Context,
        palette: AppPalette,
        interactive: Boolean = false,
    ): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val density = resources.displayMetrics.density
            val radius = 16f * density
            val resting = rounded(palette.surface, palette.outline, 16f, density)
            background = if (interactive) {
                isClickable = true
                isFocusable = true
                val pressedFill = ColorUtils.blendARGB(palette.surface, Color.WHITE, 0.10f)
                val pressedStroke = ColorUtils.blendARGB(palette.outline, Color.WHITE, 0.18f)
                val pressed = rounded(pressedFill, pressedStroke, 16f, density)
                val states = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_pressed), pressed)
                    addState(intArrayOf(android.R.attr.state_focused), pressed)
                    addState(intArrayOf(), resting)
                }
                RippleDrawable(
                    ColorStateList.valueOf(palette.ripple),
                    states,
                    GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = radius
                    },
                )
            } else {
                resting
            }
            setPadding(dp(context, 20), dp(context, 18), dp(context, 20), dp(context, 18))
        }

    fun matchWidth(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        )

    fun centeredEmpty(context: Context, message: String, palette: AppPalette): TextView =
        TextView(context).apply {
            text = message
            textSize = 16f
            setTextColor(palette.secondaryText)
            gravity = Gravity.CENTER
            setPadding(dp(context, 16), dp(context, 28), dp(context, 16), dp(context, 28))
        }

    fun loadingState(context: Context, message: String, palette: AppPalette): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 16), dp(context, 36), dp(context, 16), dp(context, 36))
            addView(
                ProgressBar(context).apply {
                    isIndeterminate = true
                    indeterminateTintList = ColorStateList.valueOf(palette.accent)
                },
                LinearLayout.LayoutParams(dp(context, 36), dp(context, 36)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(context, 14)
                },
            )
            addView(
                TextView(context).apply {
                    text = message
                    textSize = 16f
                    setTextColor(palette.secondaryText)
                    gravity = Gravity.CENTER
                },
                matchWidth(),
            )
        }

    /**
     * Icon + title (+ optional subtitle) for empty / off states on the HU.
     */
    fun emptyState(
        context: Context,
        @DrawableRes iconRes: Int,
        title: String,
        palette: AppPalette,
        subtitle: String? = null,
        iconSizeDp: Int = 56,
    ): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 24), dp(context, 36), dp(context, 24), dp(context, 36))
            addView(
                ImageView(context).apply {
                    setImageResource(iconRes)
                    ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(palette.secondaryText))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(dp(context, iconSizeDp), dp(context, iconSizeDp)).apply {
                    bottomMargin = dp(context, 16)
                    gravity = Gravity.CENTER_HORIZONTAL
                },
            )
            addView(
                TextView(context).apply {
                    text = title
                    textSize = 18f
                    setTextColor(palette.primaryText)
                    gravity = Gravity.CENTER
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                },
                matchWidth(),
            )
            if (!subtitle.isNullOrBlank()) {
                addView(
                    TextView(context).apply {
                        text = subtitle
                        textSize = 15f
                        setTextColor(palette.secondaryText)
                        gravity = Gravity.CENTER
                        setPadding(0, dp(context, 8), 0, 0)
                    },
                    matchWidth(),
                )
            }
        }
}
