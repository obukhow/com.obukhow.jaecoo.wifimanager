package com.obukhow.jaecoo.wifimanager.wifi

import android.net.wifi.ScanResult
import android.net.wifi.WifiConfiguration

data class WifiNetworkItem(
    val ssid: String,
    val detail: String,
    val scanResult: ScanResult? = null,
    val configuration: WifiConfiguration? = null,
    val connected: Boolean = false,
    val needsPassword: Boolean = false,
    val connectable: Boolean = true,
    val secured: Boolean = false,
    val inRange: Boolean = true,
    val signalBars: Int = 0,
)

data class WifiSnapshot(
    val wifiEnabled: Boolean,
    val connected: WifiNetworkItem?,
    val available: List<WifiNetworkItem>,
    val saved: List<WifiNetworkItem>,
    val savedOutOfRange: List<WifiNetworkItem>,
)

data class WifiEnableResult(
    val code: String,
    val message: String,
    val success: Boolean,
)

class CancelledException : RuntimeException()
