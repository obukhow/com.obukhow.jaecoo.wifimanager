package com.obukhow.jaecoo.wifimanager.wifi

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.obukhow.jaecoo.wifimanager.R
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Wi-Fi scan / connect / SoftAP dance ported from DriveLabs wifihelper (legacy WifiConfiguration path).
 * Intentionally targets API 28 behaviour for Jaecoo / Desay head units.
 */
@Suppress("DEPRECATION")
class WifiController(
    context: Context,
    private val cancelled: AtomicBoolean = AtomicBoolean(false),
) {
    private val appContext = context.applicationContext
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    fun isLocationEnabled(): Boolean = try {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        lm?.isLocationEnabled == true
    } catch (_: Exception) {
        false
    }

    /** Privileged path: WRITE_SECURE_SETTINGS granted via ADB/system. */
    fun tryEnableLocation(): Boolean = try {
        Settings.Secure.putInt(appContext.contentResolver, Settings.Secure.LOCATION_MODE, 3)
        isLocationEnabled()
    } catch (_: Exception) {
        false
    }

    fun isWifiEnabled(): Boolean = try {
        wifiManager.isWifiEnabled
    } catch (_: Exception) {
        false
    }

    fun isWifiTransportActive(): Boolean = try {
        val network = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    } catch (_: Exception) {
        false
    }

    fun currentSsid(): String {
        return try {
            val raw = wifiManager.connectionInfo?.ssid
            val ssid = stripQuotes(raw)
            if (ssid == "<unknown ssid>") "" else ssid
        } catch (_: Exception) {
            ""
        }
    }

    fun connectionDetail(): String {
        return try {
            val info = wifiManager.connectionInfo ?: return ""
            if (!isWifiTransportActive()) return ""
            val parts = mutableListOf<String>()
            val ip = info.ipAddress
            if (ip != 0) {
                val text = "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"
                parts += appContext.getString(R.string.detail_ip, text)
            }
            if (info.frequency > 0) parts += bandLabel(info.frequency)
            parts += signalLabel(WifiManager.calculateSignalLevel(info.rssi, 4) + 1)
            if (info.linkSpeed > 0) {
                parts += appContext.getString(R.string.detail_link_speed, info.linkSpeed)
            }
            parts.joinToString(" · ")
        } catch (_: Exception) {
            ""
        }
    }

    fun configuredNetworks(): List<WifiConfiguration> = try {
        wifiManager.configuredNetworks ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    fun findConfigured(ssid: String): WifiConfiguration? =
        configuredNetworks().firstOrNull { stripQuotes(it.SSID) == ssid }

    fun scanResults(): List<ScanResult> {
        if (!hasLocationPermission()) return emptyList()
        return try {
            wifiManager.scanResults ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun startScan(): Boolean = try {
        wifiManager.startScan()
    } catch (_: Exception) {
        false
    }

    fun buildSnapshot(): WifiSnapshot {
        val enabled = isWifiEnabled()
        if (!enabled || !hasLocationPermission()) {
            return WifiSnapshot(enabled, null, emptyList(), emptyList(), emptyList())
        }

        val savedBySsid = LinkedHashMap<String, WifiConfiguration>()
        for (cfg in configuredNetworks()) {
            val ssid = stripQuotes(cfg.SSID)
            if (ssid.isNotBlank()) savedBySsid.putIfAbsent(ssid, cfg)
        }

        val bestScan = LinkedHashMap<String, ScanResult>()
        for (scan in scanResults()) {
            if (scan.SSID.isNullOrBlank()) continue
            val prev = bestScan[scan.SSID]
            if (prev == null || scan.level > prev.level) bestScan[scan.SSID] = scan
        }

        val activeSsid = currentSsid()
        val wifiActive = isWifiTransportActive()

        val available = bestScan.values.map { scan ->
            val caps = scan.capabilities.orEmpty()
            val secured = isSecured(caps)
            val psk = containsCapability(caps, "PSK")
            val cfg = savedBySsid[scan.SSID]
            val connected = wifiActive && activeSsid == scan.SSID
            val connectable = !(secured && !psk && cfg == null)
            val bars = WifiManager.calculateSignalLevel(scan.level, 4) + 1
            val detailParts = mutableListOf(
                signalLabel(bars),
                bandLabel(scan.frequency),
                securityLabel(caps),
            )
            if (cfg != null) detailParts += appContext.getString(R.string.detail_saved)
            if (connected) detailParts += appContext.getString(R.string.detail_connected)
            if (!connectable) detailParts += appContext.getString(R.string.detail_unsupported)
            WifiNetworkItem(
                ssid = scan.SSID,
                detail = detailParts.joinToString(" · "),
                scanResult = scan,
                configuration = cfg,
                connected = connected,
                needsPassword = secured && cfg == null,
                connectable = connectable,
                secured = secured,
                inRange = true,
                signalBars = bars,
            )
        }.sortedWith(
            compareByDescending<WifiNetworkItem> { it.connected }
                .thenByDescending { it.configuration != null }
                .thenByDescending { it.scanResult?.level ?: Int.MIN_VALUE },
        )

        val seenIds = HashSet<Int>()
        val inRangeSsids = bestScan.keys
        val saved = mutableListOf<WifiNetworkItem>()
        for (cfg in configuredNetworks()) {
            val ssid = stripQuotes(cfg.SSID)
            if (ssid.isBlank() || !seenIds.add(cfg.networkId)) continue
            val connected = wifiActive && activeSsid == ssid
            val inRange = inRangeSsids.contains(ssid)
            val detail = buildList {
                add(appContext.getString(R.string.detail_saved))
                add(
                    appContext.getString(
                        if (inRange) R.string.detail_available else R.string.detail_not_found,
                    ),
                )
                if (connected) add(appContext.getString(R.string.detail_connected))
            }.joinToString(" · ")
            saved += WifiNetworkItem(
                ssid = ssid,
                detail = detail,
                configuration = cfg,
                connected = connected,
                needsPassword = false,
                connectable = true,
                secured = !cfg.allowedKeyManagement.get(WifiConfiguration.KeyMgmt.NONE),
                inRange = inRange,
                signalBars = 0,
            )
        }
        saved.sortWith(
            compareByDescending<WifiNetworkItem> { it.connected }
                .thenBy { it.ssid.lowercase(Locale.ROOT) },
        )

        val connectedItem = when {
            wifiActive && activeSsid.isNotBlank() -> {
                val cfg = findConfigured(activeSsid)
                WifiNetworkItem(
                    ssid = activeSsid,
                    detail = connectionDetail(),
                    configuration = cfg,
                    connected = true,
                    needsPassword = false,
                    connectable = true,
                    secured = cfg?.let { !it.allowedKeyManagement.get(WifiConfiguration.KeyMgmt.NONE) } ?: false,
                    inRange = true,
                    signalBars = try {
                        WifiManager.calculateSignalLevel(wifiManager.connectionInfo.rssi, 4) + 1
                    } catch (_: Exception) {
                        0
                    },
                )
            }
            else -> null
        }

        return WifiSnapshot(
            wifiEnabled = true,
            connected = connectedItem,
            available = available.filterNot { it.connected },
            saved = saved.filter { it.inRange && !it.connected },
            savedOutOfRange = saved.filter { !it.inRange },
        )
    }

    fun connect(scan: ScanResult, password: String?): Boolean {
        if (scan.SSID.isNullOrBlank()) return false
        val existing = findConfigured(scan.SSID)
        if (existing != null && password.isNullOrBlank()) {
            return enableExisting(existing.networkId)
        }
        val caps = scan.capabilities.orEmpty()
        val secured = isSecured(caps)
        val psk = containsCapability(caps, "PSK")
        if (secured && !psk) return false
        return try {
            val config = WifiConfiguration().apply {
                SSID = "\"${scan.SSID}\""
                if (secured) {
                    allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
                    preSharedKey = "\"${password.orEmpty()}\""
                } else {
                    allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                }
                if (existing != null) networkId = existing.networkId
            }
            val netId = if (existing == null) {
                wifiManager.addNetwork(config)
            } else {
                wifiManager.updateNetwork(config)
            }
            if (netId == -1) return false
            wifiManager.saveConfiguration()
            enableExisting(netId)
        } catch (_: Exception) {
            false
        }
    }

    fun enableExisting(networkId: Int): Boolean = try {
        wifiManager.disconnect()
        val ok = wifiManager.enableNetwork(networkId, true)
        wifiManager.reconnect()
        ok
    } catch (_: Exception) {
        false
    }

    /** Poll until STA transport is up on [ssid], matching wifihelper's 15s connect wait. */
    fun waitUntilConnected(ssid: String, timeoutMs: Long = 15_000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ensureActive()
            if (isWifiTransportActive() && currentSsid() == ssid) return true
            sleep(1_000)
        }
        ensureActive()
        return isWifiTransportActive() && currentSsid() == ssid
    }

    fun forget(networkId: Int): Boolean = try {
        val removed = wifiManager.removeNetwork(networkId)
        if (removed) wifiManager.saveConfiguration()
        removed
    } catch (_: Exception) {
        false
    }

    fun enableWifiWithHotspotDance(): WifiEnableResult {
        ensureActive()
        if (isWifiEnabled()) {
            return WifiEnableResult(
                "ALREADY_ENABLED",
                appContext.getString(R.string.wifi_already_enabled),
                true,
            )
        }
        val log = mutableListOf("первая попытка без отключения раздачи")
        val first = waitForWifi(desired = true, log)
        ensureActive()
        if (first.reached) {
            return WifiEnableResult("SUCCESS", log.joinToString("; "), true)
        }
        log += "первая попытка не включила Wi-Fi; проверяем раздачу"
        val apState = isHotspotActive()
        if (apState == false) {
            return WifiEnableResult(
                if (first.accepted) "WIFI_ENABLE_TIMEOUT" else "WIFI_ENABLE_REJECTED",
                log.joinToString("; ") + "; раздача выключена, восстановительный цикл не нужен",
                false,
            )
        }
        if (apState == null) {
            return WifiEnableResult(
                "HOTSPOT_STATE_UNKNOWN",
                log.joinToString("; ") + "; состояние раздачи определить не удалось",
                false,
            )
        }
        val savedAp = getWifiApConfiguration()
        log += "раздача активна; запускаем восстановительный цикл"
        ensureActive()
        if (!stopHotspot(log)) {
            return WifiEnableResult("HOTSPOT_STOP_FAILED", log.joinToString("; "), false)
        }
        log += "повторная попытка после отключения раздачи"
        ensureActive()
        if (!waitForWifi(desired = true, log).reached) {
            log += "Wi-Fi не включился; возвращаем исходную раздачу"
            ensureActive()
            val restored = startHotspot(savedAp, log)
            return WifiEnableResult(
                if (restored) "WIFI_ENABLE_FAILED_HOTSPOT_RESTORED" else "WIFI_ENABLE_FAILED_HOTSPOT_RESTORE_FAILED",
                log.joinToString("; "),
                false,
            )
        }
        var code = "SUCCESS"
        val concurrency = if (Build.VERSION.SDK_INT >= 30) {
            try {
                wifiManager.isStaApConcurrencySupported
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
        if (concurrency) {
            ensureActive()
            if (!startHotspot(savedAp, log)) code = "HOTSPOT_RESTORE_FAILED"
        } else {
            log += "STA+AP concurrency не поддерживается; раздача оставлена выключенной"
            code = "HOTSPOT_RESTORE_UNSUPPORTED"
        }
        return WifiEnableResult(code, log.joinToString("; "), true)
    }

    fun disableWifiWithHotspotDance(): Boolean {
        ensureActive()
        if (!isWifiEnabled()) return true
        if (waitForWifi(desired = false, mutableListOf()).reached) return true
        ensureActive()
        val log = mutableListOf("обычная попытка не выключила Wi-Fi; проверяем раздачу")
        val apState = isHotspotActive()
        if (apState != true) return false
        val savedAp = getWifiApConfiguration()
        log += "раздача активна; временно отключаем её"
        ensureActive()
        if (!stopHotspot(log)) return false
        log += "повторно выключаем Wi-Fi"
        ensureActive()
        val off = waitForWifi(desired = false, log).reached
        log += if (off) "Wi-Fi выключен" else "Wi-Fi остался включён"
        log += "возвращаем исходную раздачу"
        ensureActive()
        val restored = startHotspot(savedAp, log)
        return off && restored
    }

    private data class WaitResult(val reached: Boolean, val accepted: Boolean)

    private fun waitForWifi(desired: Boolean, log: MutableList<String>): WaitResult {
        ensureActive()
        val accepted = setWifiEnabled(desired, log)
        repeat(40) {
            ensureActive()
            if (isWifiEnabled() == desired) return WaitResult(true, accepted)
            sleep(250)
        }
        ensureActive()
        return WaitResult(isWifiEnabled() == desired, accepted)
    }

    private fun setWifiEnabled(enabled: Boolean, log: MutableList<String>): Boolean {
        ensureActive()
        return try {
            val ok = wifiManager.setWifiEnabled(enabled)
            log += "setWifiEnabled($enabled)=$ok"
            ok
        } catch (e: CancelledException) {
            throw e
        } catch (e: Exception) {
            log += "setWifiEnabled: ${e.cause?.javaClass?.simpleName ?: e.javaClass.simpleName}"
            false
        }
    }

    private fun stopHotspot(log: MutableList<String>): Boolean {
        ensureActive()
        appContext.sendBroadcast(
            Intent("com.desay.systemui.set_ap_status").putExtra("ap_status", false),
        )
        log += "Desay hotspot OFF отправлен"
        try {
            ensureActive()
            connectivityManager.javaClass
                .getMethod("stopTethering", Int::class.javaPrimitiveType)
                .invoke(connectivityManager, 0)
            log += "stopTethering принят"
        } catch (e: CancelledException) {
            throw e
        } catch (e: Exception) {
            log += "stopTethering: ${rootSimpleName(e)}"
        }
        try {
            ensureActive()
            val result = wifiManager.javaClass
                .getMethod("setWifiApEnabled", WifiConfiguration::class.java, Boolean::class.javaPrimitiveType)
                .invoke(wifiManager, null, false)
            log += "setWifiApEnabled(false)=$result"
        } catch (e: CancelledException) {
            throw e
        } catch (e: Exception) {
            log += "setWifiApEnabled(false): ${rootSimpleName(e)}"
        }
        repeat(20) {
            ensureActive()
            when (isHotspotActive()) {
                false -> return true
                null -> {
                    sleep(1000)
                    log += "состояние раздачи недоступно для проверки"
                    return true
                }
                true -> sleep(250)
            }
        }
        ensureActive()
        return isHotspotActive() != true
    }

    private fun startHotspot(config: WifiConfiguration?, log: MutableList<String>): Boolean {
        ensureActive()
        appContext.sendBroadcast(
            Intent("com.desay.systemui.set_ap_status").putExtra("ap_status", true),
        )
        log += "Desay hotspot ON отправлен"
        try {
            ensureActive()
            val result = wifiManager.javaClass
                .getMethod("setWifiApEnabled", WifiConfiguration::class.java, Boolean::class.javaPrimitiveType)
                .invoke(wifiManager, config, true)
            log += "setWifiApEnabled(true)=$result"
        } catch (e: CancelledException) {
            throw e
        } catch (e: Exception) {
            log += "setWifiApEnabled(true): ${rootSimpleName(e)}"
        }
        repeat(20) {
            ensureActive()
            when (isHotspotActive()) {
                true -> return true
                null -> {
                    sleep(1000)
                    log += "восстановление раздачи отправлено, но состояние недоступно"
                    return true
                }
                false -> sleep(250)
            }
        }
        ensureActive()
        return isHotspotActive() == true
    }

    private fun getWifiApConfiguration(): WifiConfiguration? = try {
        wifiManager.javaClass.getMethod("getWifiApConfiguration").invoke(wifiManager) as? WifiConfiguration
    } catch (_: Exception) {
        null
    }

    /** @return true/false/null when reflection fails */
    private fun isHotspotActive(): Boolean? = try {
        val state = wifiManager.javaClass.getMethod("getWifiApState").invoke(wifiManager) as Int
        // 12 enabling, 13 enabled
        state == 12 || state == 13
    } catch (_: Exception) {
        null
    }

    private fun ensureActive() {
        if (Thread.currentThread().isInterrupted || cancelled.get()) throw CancelledException()
    }

    private fun sleep(ms: Long) {
        ensureActive()
        try {
            Thread.sleep(ms)
            ensureActive()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancelledException()
        }
    }

    private fun securityLabel(capabilities: String): String = when {
        !isSecured(capabilities) -> appContext.getString(R.string.detail_open)
        containsCapability(capabilities, "PSK") -> "WPA/WPA2"
        containsCapability(capabilities, "SAE") -> "WPA3"
        containsCapability(capabilities, "EAP") -> "Enterprise"
        containsCapability(capabilities, "OWE") -> "OWE"
        containsCapability(capabilities, "WEP") -> "WEP"
        else -> appContext.getString(R.string.detail_secured)
    }

    private fun bandLabel(frequency: Int): String = when {
        frequency >= 5925 -> appContext.getString(R.string.detail_band_6)
        frequency >= 4900 -> appContext.getString(R.string.detail_band_5)
        else -> appContext.getString(R.string.detail_band_24)
    }

    private fun signalLabel(bars: Int): String = when (bars) {
        4 -> appContext.getString(R.string.detail_signal_excellent)
        3 -> appContext.getString(R.string.detail_signal_good)
        2 -> appContext.getString(R.string.detail_signal_fair)
        else -> appContext.getString(R.string.detail_signal_weak)
    }

    companion object {
        fun stripQuotes(value: String?): String {
            val raw = value.orEmpty()
            return if (raw.length >= 2 && raw.startsWith('"') && raw.endsWith('"')) {
                raw.substring(1, raw.length - 1)
            } else {
                raw
            }
        }

        fun containsCapability(capabilities: String, token: String): Boolean =
            capabilities.uppercase(Locale.ROOT).contains(token.uppercase(Locale.ROOT))

        fun isSecured(capabilities: String): Boolean =
            containsCapability(capabilities, "WEP") ||
                containsCapability(capabilities, "PSK") ||
                containsCapability(capabilities, "EAP") ||
                containsCapability(capabilities, "SAE") ||
                containsCapability(capabilities, "OWE")

        private fun rootSimpleName(e: Exception): String =
            (e.cause ?: e).javaClass.simpleName
    }
}
