package com.obukhow.jaecoo.wifimanager.wifi

import android.content.Context
import android.provider.Settings

/** Prefs / Global gates that keep SoftAP recovery from fighting the driver or OEM. */
object WifiMonitorPrefs {
    private const val PREFS = "wifi_monitor"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_SUPPRESSED_BY_USER = "auto_enable_suppressed_by_user"
    private const val KEY_SUPPRESSED_FOR_SLEEP = "auto_enable_suppressed_for_sleep"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isMonitoringEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    fun setMonitoringEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun isSuppressedByUser(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SUPPRESSED_BY_USER, false)

    fun setSuppressedByUser(context: Context, suppressed: Boolean) {
        prefs(context).edit().putBoolean(KEY_SUPPRESSED_BY_USER, suppressed).apply()
    }

    fun isSuppressedForSleep(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SUPPRESSED_FOR_SLEEP, false)

    fun setSuppressedForSleep(context: Context, suppressed: Boolean) {
        prefs(context).edit().putBoolean(KEY_SUPPRESSED_FOR_SLEEP, suppressed).commit()
    }

    /** OEM flag: when non-zero, system itself restores Wi‑Fi — helper should stay out. */
    fun isOemWifiRestoreActive(context: Context): Boolean = try {
        Settings.Global.getInt(context.contentResolver, "wifi_restore_saved_on", 0) != 0
    } catch (_: Exception) {
        false
    }

    fun shouldAutoEnable(context: Context): Boolean =
        isMonitoringEnabled(context) &&
            !isSuppressedByUser(context) &&
            !isSuppressedForSleep(context) &&
            !isOemWifiRestoreActive(context)
}
