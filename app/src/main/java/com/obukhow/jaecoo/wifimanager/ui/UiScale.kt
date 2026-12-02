package com.obukhow.jaecoo.wifimanager.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Scales Wi‑Fi Manager UI on large / low-density head units (same idea as JePlay InterfaceSize).
 *
 * Preference [KEY_UI_SCALE_PERCENT]:
 * - [AUTO] — grow until shortest side ≈ [AUTO_SMALLEST_WIDTH_DP]
 * - 100 / 125 / 150 / 175 / 200 — fixed percent of system density
 */
object UiScale {
    const val AUTO = 0
    /** Default for Desay HU: ~1.5× system density (texts/controls readable from the seat). */
    const val DEFAULT_PERCENT = 150
    val CHOICES = listOf(AUTO, 100, 125, 150, 175, 200)

    /** Auto target: HU layouts that report a huge tablet width look tiny otherwise. */
    private const val AUTO_SMALLEST_WIDTH_DP = 720
    private const val PREFS = "com.obukhow.jaecoo.wifimanager.ui_config"
    private const val KEY_UI_SCALE_PERCENT = "ui_scale_percent"
    /** Legacy float multiplier (1.0 = 100%). Migrated once into [KEY_UI_SCALE_PERCENT]. */
    private const val KEY_UI_SCALE_LEGACY = "ui_scale"

    fun preference(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_UI_SCALE_PERCENT)) {
            return prefs.getInt(KEY_UI_SCALE_PERCENT, DEFAULT_PERCENT).takeIf { it in CHOICES } ?: DEFAULT_PERCENT
        }
        if (prefs.contains(KEY_UI_SCALE_LEGACY)) {
            val legacy = prefs.getFloat(KEY_UI_SCALE_LEGACY, 1f).coerceIn(0.5f, 2f)
            val percent = (legacy * 100f).roundToInt().let { raw ->
                CHOICES.filter { it != AUTO }.minByOrNull { abs(it - raw) } ?: DEFAULT_PERCENT
            }
            prefs.edit().putInt(KEY_UI_SCALE_PERCENT, percent).remove(KEY_UI_SCALE_LEGACY).apply()
            return percent
        }
        // HU is viewed from farther than a phone — default larger than system 100%.
        return DEFAULT_PERCENT
    }

    fun save(context: Context, choice: Int) {
        require(choice in CHOICES)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_UI_SCALE_PERCENT, choice)
            .remove(KEY_UI_SCALE_LEGACY)
            .apply()
    }

    fun scale(choice: Int, smallestWidthDp: Int): Float = when {
        choice != AUTO -> choice / 100f
        smallestWidthDp <= 0 -> 1.5f
        smallestWidthDp <= AUTO_SMALLEST_WIDTH_DP -> 1f
        else -> (smallestWidthDp.toFloat() / AUTO_SMALLEST_WIDTH_DP).coerceIn(1f, 2f)
    }

    fun override(base: Configuration, choice: Int): Configuration? {
        val factor = scale(choice, base.smallestScreenWidthDp)
        if (abs(factor - 1f) < 0.001f) return null
        return Configuration(base).apply {
            densityDpi = (base.densityDpi * factor).roundToInt().coerceAtLeast(120)
            screenWidthDp = (base.screenWidthDp / factor).roundToInt().coerceAtLeast(1)
            screenHeightDp = (base.screenHeightDp / factor).roundToInt().coerceAtLeast(1)
            smallestScreenWidthDp = (base.smallestScreenWidthDp / factor).roundToInt().coerceAtLeast(1)
        }
    }

    /** Density-only override for attachBaseContext (window size stays live). */
    fun contextOverride(scaled: Configuration): Configuration = Configuration().apply {
        densityDpi = scaled.densityDpi
    }

    fun attach(activity: ContextThemeWrapper, base: Context): Configuration? =
        override(base.resources.configuration, preference(base))?.also {
            activity.applyOverrideConfiguration(contextOverride(it))
        }

    /**
     * Some HU frameworks reset density after the override — write it back into live metrics.
     * @return true if metrics were corrected
     */
    fun enforce(resources: Resources, override: Configuration): Boolean {
        val metrics = resources.displayMetrics
        val configuration = resources.configuration
        if (metrics.densityDpi == override.densityDpi &&
            configuration.densityDpi == override.densityDpi &&
            configuration.screenWidthDp == override.screenWidthDp &&
            configuration.screenHeightDp == override.screenHeightDp &&
            configuration.smallestScreenWidthDp == override.smallestScreenWidthDp
        ) {
            return false
        }
        val fontRatio = if (metrics.density > 0f) metrics.scaledDensity / metrics.density else 1f
        metrics.densityDpi = override.densityDpi
        metrics.density = override.densityDpi / DisplayMetrics.DENSITY_DEFAULT.toFloat()
        metrics.scaledDensity = metrics.density * fontRatio
        configuration.densityDpi = override.densityDpi
        configuration.screenWidthDp = override.screenWidthDp
        configuration.screenHeightDp = override.screenHeightDp
        configuration.smallestScreenWidthDp = override.smallestScreenWidthDp
        return true
    }
}
