package com.obukhow.jaecoo.wifimanager

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.setPadding
import com.obukhow.jaecoo.wifimanager.repair.WifiMonitorService
import com.obukhow.jaecoo.wifimanager.ui.ButtonKind
import com.obukhow.jaecoo.wifimanager.ui.UiScale
import com.obukhow.jaecoo.wifimanager.ui.Widgets
import com.obukhow.jaecoo.wifimanager.ui.theme.AppPalette
import com.obukhow.jaecoo.wifimanager.wifi.CancelledException
import com.obukhow.jaecoo.wifimanager.wifi.WifiController
import com.obukhow.jaecoo.wifimanager.wifi.WifiMonitorPrefs
import com.obukhow.jaecoo.wifimanager.wifi.WifiNetworkItem
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class WifiManagerActivity : AppCompatActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)

    private lateinit var controller: WifiController
    private lateinit var palette: AppPalette

    private lateinit var root: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var wifiSwitch: Switch
    private lateinit var availableSection: LinearLayout
    private lateinit var savedSection: LinearLayout
    private lateinit var outOfRangeSection: LinearLayout
    private lateinit var connectedCard: LinearLayout
    private lateinit var connectedSectionTitle: TextView
    private lateinit var listsContent: LinearLayout
    private lateinit var listsScroll: ScrollView
    private lateinit var wifiOffPanel: LinearLayout

    private var receiverRegistered = false
    private var scanRetry = 0
    private var connecting = false
    private var connectingSsid: String? = null
    private var scanning = false
    private var suppressSwitchCallback = false
    private val connectGeneration = AtomicInteger(0)
    private var uiScaleOverride: Configuration? = null

    private val scanRetryDelays = longArrayOf(2500, 4000, 6000)

    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> {
                    scanning = false
                    refreshUiAsync()
                }
                WifiManager.WIFI_STATE_CHANGED_ACTION,
                WifiManager.NETWORK_STATE_CHANGED_ACTION,
                -> refreshUiAsync()
            }
        }
    }

    private val scanRetryRunnable = object : Runnable {
        override fun run() {
            if (cancelled.get() || !controller.isWifiEnabled()) {
                scanning = false
                return
            }
            requestScan(showErrors = false)
            if (scanRetry < scanRetryDelays.size) {
                mainHandler.postDelayed(this, scanRetryDelays[scanRetry])
                scanRetry++
            } else if (scanning) {
                scanning = false
                refreshUiAsync()
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        uiScaleOverride = UiScale.attach(this, newBase)
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        uiScaleOverride?.let { UiScale.enforce(resources, it) }
        cancelled.set(false)
        controller = WifiController(this, cancelled)
        palette = AppPalette.of(night = true)

        window.statusBarColor = palette.background
        window.navigationBarColor = palette.background

        setContentView(buildUi())
        refreshUiAsync()
        startService(Intent(this, WifiMonitorService::class.java).setAction(WifiMonitorService.ACTION_ENSURE))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        uiScaleOverride?.let { UiScale.enforce(resources, it) }
    }

    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            }
            ContextCompat.registerReceiver(this, wifiReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        refreshUiAsync()
        if (controller.isWifiEnabled()) startScanLoop()
    }

    override fun onStop() {
        mainHandler.removeCallbacks(scanRetryRunnable)
        scanRetry = 0
        if (receiverRegistered) {
            unregisterReceiver(wifiReceiver)
            receiverRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        cancelled.set(true)
        mainHandler.removeCallbacksAndMessages(null)
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION) {
            refreshUiAsync()
            if (controller.isWifiEnabled()) startScanLoop()
        }
    }

    private fun buildUi(): View {
        val gap = Widgets.dp(this, 20)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.background)
            setPadding(Widgets.dp(this@WifiManagerActivity, 24))
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titles.addView(
            TextView(this).apply {
                text = getString(R.string.screen_title)
                textSize = 28f
                setTextColor(palette.primaryText)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            },
        )
        titles.addView(
            Widgets.mutedText(this, getString(R.string.screen_subtitle), palette, 14f).apply {
                setPadding(0, Widgets.dp(this@WifiManagerActivity, 4), 0, 0)
            },
        )
        titleRow.addView(titles)
        root.addView(
            titleRow,
            LinearLayout.LayoutParams(Widgets.matchWidth()).apply {
                bottomMargin = Widgets.dp(this@WifiManagerActivity, 18)
            },
        )

        val columns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }

        // Left ~30%: Wi‑Fi toggle + current network
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.3f).apply {
                marginEnd = gap / 2
            }
        }

        val controlCard = Widgets.card(this, palette)
        val controlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val controlTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        controlTexts.addView(
            TextView(this).apply {
                text = getString(R.string.wifi_control_title)
                textSize = 18f
                setTextColor(palette.primaryText)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            },
        )
        statusText = Widgets.mutedText(this, "", palette, 13f).apply {
            setPadding(0, Widgets.dp(this@WifiManagerActivity, 4), Widgets.dp(this@WifiManagerActivity, 8), 0)
        }
        controlTexts.addView(statusText)
        wifiSwitch = Switch(this).apply {
            Widgets.applyLargeSwitch(this, palette)
            setOnCheckedChangeListener { _, checked ->
                if (suppressSwitchCallback) return@setOnCheckedChangeListener
                toggleWifi(checked)
            }
        }
        controlRow.addView(controlTexts)
        controlRow.addView(wifiSwitch)
        controlCard.addView(controlRow, Widgets.matchWidth())

        val refreshBtn = android.widget.Button(this).apply {
            text = getString(R.string.refresh_button)
            Widgets.stylePillButton(this, ButtonKind.SECONDARY, palette)
            setOnClickListener {
                startScanLoop()
                requestScan(showErrors = true)
            }
        }
        controlCard.addView(
            refreshBtn,
            LinearLayout.LayoutParams(Widgets.matchWidth()).apply {
                topMargin = Widgets.dp(this@WifiManagerActivity, 14)
            },
        )
        left.addView(
            controlCard,
            LinearLayout.LayoutParams(Widgets.matchWidth()).apply {
                bottomMargin = gap
            },
        )

        connectedSectionTitle = Widgets.sectionTitle(this, getString(R.string.connected_now), palette)
        left.addView(connectedSectionTitle)
        connectedCard = Widgets.card(this, palette)
        left.addView(
            connectedCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )

        // Right ~70%: scrollable network lists
        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.7f).apply {
                marginStart = gap / 2
            }
        }
        listsScroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT,
            )
        }
        listsContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        listsContent.addView(Widgets.sectionTitle(this, getString(R.string.available_networks), palette))
        availableSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listsContent.addView(availableSection, Widgets.matchWidth())

        listsContent.addView(Widgets.sectionTitle(this, getString(R.string.saved_networks), palette))
        savedSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listsContent.addView(savedSection, Widgets.matchWidth())

        listsContent.addView(Widgets.sectionTitle(this, getString(R.string.unavailable_saved_networks), palette))
        outOfRangeSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listsContent.addView(outOfRangeSection, Widgets.matchWidth())

        wifiOffPanel = Widgets.card(this, palette).apply {
            visibility = View.GONE
            addView(
                Widgets.emptyState(
                    this@WifiManagerActivity,
                    R.drawable.ic_wifi_off,
                    getString(R.string.wifi_disabled),
                    palette,
                    subtitle = getString(R.string.wifi_off_enable_to_see_networks),
                    iconSizeDp = 64,
                ),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        listsScroll.addView(listsContent, Widgets.matchWidth())
        right.addView(
            wifiOffPanel,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        right.addView(listsScroll)

        columns.addView(left)
        columns.addView(right)
        root.addView(columns)
        return root
    }

    private fun refreshUiAsync() {
        if (cancelled.get()) return
        worker.execute {
            val snapshot = try {
                controller.buildSnapshot()
            } catch (_: CancelledException) {
                return@execute
            } catch (_: Exception) {
                return@execute
            }
            runOnUiThread {
                if (cancelled.get()) return@runOnUiThread
                bindSnapshot(snapshot.wifiEnabled, snapshot.connected, snapshot.available, snapshot.saved, snapshot.savedOutOfRange)
            }
        }
    }

    private fun bindSnapshot(
        enabled: Boolean,
        connected: WifiNetworkItem?,
        available: List<WifiNetworkItem>,
        saved: List<WifiNetworkItem>,
        outOfRange: List<WifiNetworkItem>,
    ) {
        suppressSwitchCallback = true
        wifiSwitch.isChecked = enabled
        suppressSwitchCallback = false

        statusText.text = when {
            connecting -> getString(R.string.connection_in_progress)
            !enabled && WifiMonitorPrefs.isSuppressedByUser(this) ->
                getString(R.string.wifi_auto_enable_suppressed)
            !enabled -> getString(R.string.wifi_disabled)
            !controller.hasLocationPermission() -> getString(R.string.need_location_permission)
            !controller.isLocationEnabled() -> getString(R.string.enable_location)
            connected != null -> connected.detail.ifBlank { getString(R.string.connected_to, connected.ssid) }
            scanning -> getString(R.string.wifi_on_searching)
            else -> getString(R.string.select_network_to_connect)
        }

        connectedSectionTitle.visibility = if (connected != null) View.VISIBLE else View.GONE
        connectedSectionTitle.text = getString(R.string.connected_now)

        connectedCard.removeAllViews()
        if (connected != null) {
            connectedCard.addView(networkRow(connected))
        } else if (!enabled) {
            connectedCard.addView(
                Widgets.emptyState(
                    this,
                    R.drawable.ic_wifi_off,
                    getString(R.string.wifi_disabled),
                    palette,
                    iconSizeDp = 40,
                ),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        } else {
            connectedCard.addView(
                Widgets.centeredEmpty(this, getString(R.string.select_network_to_connect), palette),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        listsScroll.visibility = if (enabled) View.VISIBLE else View.GONE
        wifiOffPanel.visibility = if (enabled) View.GONE else View.VISIBLE

        if (!enabled) return

        fillSection(
            availableSection,
            available,
            emptyMessage = getString(R.string.new_networks_not_found),
            showForget = false,
            showLoading = scanning && available.isEmpty(),
        )
        fillSection(savedSection, saved, emptyMessage = getString(R.string.saved_networks_not_found), showForget = true)
        fillSection(outOfRangeSection, outOfRange, emptyMessage = getString(R.string.saved_networks_not_found), showForget = true)
    }

    private fun fillSection(
        container: LinearLayout,
        items: List<WifiNetworkItem>,
        emptyMessage: String,
        showForget: Boolean,
        showLoading: Boolean = false,
    ) {
        container.removeAllViews()
        if (items.isEmpty()) {
            container.addView(
                if (showLoading) {
                    Widgets.loadingState(this, getString(R.string.wifi_on_searching), palette)
                } else {
                    Widgets.centeredEmpty(this, emptyMessage, palette)
                },
                Widgets.matchWidth(),
            )
            return
        }
        items.forEachIndexed { index, item ->
            val connectingThis = connecting && connectingSsid == item.ssid
            val canConnect = item.connectable && !item.connected && !connecting
            val card = Widgets.card(this, palette, interactive = canConnect)
            // Touches on text/icons must hit the card so press/ripple and click both work.
            card.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            card.addView(
                networkRow(
                    item,
                    connectingThis = connectingThis,
                    dimmed = connecting && !connectingThis && !item.connected,
                ),
            )
            if (canConnect) {
                card.setOnClickListener { onConnectClicked(item) }
            } else {
                card.isClickable = false
                card.isFocusable = false
            }
            if (!connecting && item.configuration != null) {
                card.setOnLongClickListener {
                    confirmForget(item)
                    true
                }
            }
            if (connecting && !connectingThis) {
                card.alpha = 0.45f
            }
            container.addView(
                card,
                LinearLayout.LayoutParams(Widgets.matchWidth()).apply {
                    bottomMargin = Widgets.dp(this@WifiManagerActivity, 10)
                    if (index == 0) topMargin = 0
                },
            )
        }
    }

    private fun networkRow(
        item: WifiNetworkItem,
        connectingThis: Boolean = false,
        dimmed: Boolean = false,
    ): LinearLayout {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Do not steal clicks from the parent card.
            isClickable = false
            isFocusable = false
            isLongClickable = false
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = false
            isFocusable = false
        }
        val signal = ImageView(this).apply {
            setImageResource(signalIcon(item.signalBars))
            imageTintList = android.content.res.ColorStateList.valueOf(
                when {
                    item.connected -> palette.success
                    connectingThis -> palette.accent
                    else -> palette.accent
                },
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(
                Widgets.dp(this@WifiManagerActivity, 28),
                Widgets.dp(this@WifiManagerActivity, 28),
            ).apply { marginEnd = Widgets.dp(this@WifiManagerActivity, 12) }
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            isClickable = false
            isFocusable = false
        }
        texts.addView(
            TextView(this).apply {
                text = item.ssid
                textSize = 18f
                setTextColor(if (dimmed) palette.secondaryText else palette.primaryText)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                isClickable = false
                isFocusable = false
                // Avoid TextView highlight/selection stealing press feedback from the card.
                setTextIsSelectable(false)
            },
        )
        texts.addView(
            Widgets.mutedText(
                this,
                if (connectingThis) getString(R.string.connection_in_progress) else item.detail,
                palette,
                13f,
            ).apply {
                setPadding(0, Widgets.dp(this@WifiManagerActivity, 4), 0, 0)
                isClickable = false
                isFocusable = false
            },
        )
        header.addView(signal)
        header.addView(texts)
        if (connectingThis) {
            header.addView(
                ProgressBar(this).apply {
                    isIndeterminate = true
                    indeterminateTintList = android.content.res.ColorStateList.valueOf(palette.accent)
                },
                LinearLayout.LayoutParams(
                    Widgets.dp(this@WifiManagerActivity, 28),
                    Widgets.dp(this@WifiManagerActivity, 28),
                ),
            )
        } else if (item.secured) {
            header.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_lock)
                    imageTintList = android.content.res.ColorStateList.valueOf(palette.secondaryText)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    layoutParams = LinearLayout.LayoutParams(
                        Widgets.dp(this@WifiManagerActivity, 20),
                        Widgets.dp(this@WifiManagerActivity, 20),
                    )
                },
            )
        }
        column.addView(header, Widgets.matchWidth())
        return column
    }

    private fun signalIcon(bars: Int): Int = when (bars.coerceIn(0, 4)) {
        4 -> R.drawable.ic_wifi_signal_3
        3 -> R.drawable.ic_wifi_signal_2
        2 -> R.drawable.ic_wifi_signal_1
        1 -> R.drawable.ic_wifi_signal_0
        else -> R.drawable.ic_wifi
    }

    private fun onConnectClicked(item: WifiNetworkItem) {
        if (connecting) return
        if (!item.connectable) {
            Toast.makeText(this, R.string.unsupported_security, Toast.LENGTH_SHORT).show()
            return
        }
        val cfg = item.configuration
        if (cfg != null && !item.needsPassword) {
            connectExisting(cfg.networkId, item.ssid)
            return
        }
        val scan = item.scanResult
        if (scan == null) {
            Toast.makeText(this, R.string.connection_failed, Toast.LENGTH_SHORT).show()
            return
        }
        if (!item.secured) {
            connectScan(scan.SSID, null)
            return
        }
        askPassword(item.ssid) { password -> connectScan(scan.SSID, password) }
    }

    private fun askPassword(ssid: String, onSave: (String) -> Unit) {
        val density = resources.displayMetrics.density
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                Widgets.dp(this@WifiManagerActivity, 24),
                Widgets.dp(this@WifiManagerActivity, 12),
                Widgets.dp(this@WifiManagerActivity, 24),
                Widgets.dp(this@WifiManagerActivity, 4),
            )
        }
        val input = EditText(this).apply {
            hint = getString(R.string.password)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(palette.primaryText)
            setHintTextColor(palette.secondaryText)
            background = GradientDrawable().apply {
                setColor(palette.button)
                cornerRadius = 12f * density
                setStroke((1 * density).toInt().coerceAtLeast(1), palette.outline)
            }
            setPadding(
                Widgets.dp(this@WifiManagerActivity, 14),
                Widgets.dp(this@WifiManagerActivity, 12),
                Widgets.dp(this@WifiManagerActivity, 14),
                Widgets.dp(this@WifiManagerActivity, 12),
            )
        }
        val show = CheckBox(this).apply {
            text = getString(R.string.show_password)
            setTextColor(palette.secondaryText)
            setOnCheckedChangeListener { _, checked ->
                input.inputType = if (checked) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                input.setSelection(input.text?.length ?: 0)
            }
        }
        container.addView(input, Widgets.matchWidth())
        container.addView(
            show,
            LinearLayout.LayoutParams(Widgets.matchWidth()).apply {
                topMargin = Widgets.dp(this@WifiManagerActivity, 8)
            },
        )

        AlertDialog.Builder(this, R.style.Theme_WifiManager_Dialog)
            .setTitle(getString(R.string.connect_to, ssid))
            .setView(container)
            .setPositiveButton(R.string.save_and_connect) { _, _ ->
                onSave(input.text?.toString().orEmpty())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmForget(item: WifiNetworkItem) {
        val networkId = item.configuration?.networkId ?: return
        AlertDialog.Builder(this, R.style.Theme_WifiManager_Dialog)
            .setTitle(R.string.forget_network_confirmation_title)
            .setMessage(getString(R.string.forget_network_confirmation_message, item.ssid))
            .setPositiveButton(R.string.forget_network) { _, _ ->
                statusText.text = getString(R.string.forgetting_network)
                worker.execute {
                    val ok = try {
                        controller.forget(networkId)
                    } catch (_: Exception) {
                        false
                    }
                    runOnUiThread {
                        if (!ok) Toast.makeText(this, R.string.forget_network_failed, Toast.LENGTH_SHORT).show()
                        refreshUiAsync()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun beginConnecting(ssid: String) {
        connecting = true
        connectingSsid = ssid
        statusText.text = getString(R.string.connection_in_progress)
        // Rebuild lists immediately: spinner on target row, other rows dimmed / not clickable.
        refreshUiAsync()
    }

    private fun endConnecting() {
        connecting = false
        connectingSsid = null
    }

    private fun connectExisting(networkId: Int, ssid: String) {
        val generation = connectGeneration.incrementAndGet()
        beginConnecting(ssid)
        worker.execute {
            val accepted = try {
                controller.enableExisting(networkId)
            } catch (_: Exception) {
                false
            }
            val ok = accepted && try {
                controller.waitUntilConnected(ssid)
            } catch (_: CancelledException) {
                return@execute
            } catch (_: Exception) {
                false
            }
            runOnUiThread {
                if (generation != connectGeneration.get()) return@runOnUiThread
                endConnecting()
                if (!ok) {
                    Toast.makeText(this, R.string.connection_failed, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, getString(R.string.connected_to, ssid), Toast.LENGTH_SHORT).show()
                }
                refreshUiAsync()
            }
        }
    }

    private fun connectScan(ssid: String, password: String?) {
        val generation = connectGeneration.incrementAndGet()
        beginConnecting(ssid)
        worker.execute {
            val scan = controller.scanResults().firstOrNull { it.SSID == ssid }
            val accepted = if (scan != null) {
                try {
                    controller.connect(scan, password)
                } catch (_: Exception) {
                    false
                }
            } else {
                false
            }
            val ok = accepted && try {
                controller.waitUntilConnected(ssid)
            } catch (_: CancelledException) {
                return@execute
            } catch (_: Exception) {
                false
            }
            runOnUiThread {
                if (generation != connectGeneration.get()) return@runOnUiThread
                endConnecting()
                if (!ok) {
                    Toast.makeText(this, R.string.connection_failed, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, getString(R.string.connected_to, ssid), Toast.LENGTH_SHORT).show()
                }
                refreshUiAsync()
            }
        }
    }

    private fun toggleWifi(enable: Boolean) {
        statusText.text = getString(if (enable) R.string.wifi_enabling else R.string.wifi_disabling)
        // Manual OFF must stop SoftAP auto-recovery from flipping Wi‑Fi back on.
        WifiMonitorPrefs.setSuppressedByUser(this, suppressed = !enable)
        if (enable) {
            WifiMonitorPrefs.setSuppressedForSleep(this, false)
        }
        worker.execute {
            val resultMessage = try {
                if (enable) {
                    val result = controller.enableWifiWithHotspotDance()
                    result.code to result.message
                } else {
                    val ok = controller.disableWifiWithHotspotDance()
                    (if (ok) "SUCCESS" else "FAIL") to ""
                }
            } catch (_: CancelledException) {
                return@execute
            } catch (_: Exception) {
                "FAIL" to ""
            }
            runOnUiThread {
                val (code, _) = resultMessage
                when (code) {
                    "SUCCESS", "ALREADY_ENABLED", "HOTSPOT_RESTORE_UNSUPPORTED", "HOTSPOT_RESTORE_FAILED" -> {
                        if (enable) {
                            ensureLocationThenScan()
                        }
                    }
                    "HOTSPOT_STOP_FAILED" -> Toast.makeText(this, R.string.wifi_hotspot_stop_failed, Toast.LENGTH_LONG).show()
                    "HOTSPOT_STATE_UNKNOWN" -> Toast.makeText(this, R.string.wifi_hotspot_unknown, Toast.LENGTH_LONG).show()
                    else -> if (code != "SUCCESS") {
                        Toast.makeText(this, R.string.wifi_toggle_failed, Toast.LENGTH_SHORT).show()
                    }
                }
                if (code == "HOTSPOT_RESTORE_FAILED") {
                    Toast.makeText(this, R.string.wifi_hotspot_restore_failed, Toast.LENGTH_LONG).show()
                }
                if (code == "HOTSPOT_RESTORE_UNSUPPORTED") {
                    Toast.makeText(this, R.string.wifi_hotspot_restore_unsupported, Toast.LENGTH_LONG).show()
                }
                refreshUiAsync()
            }
        }
    }

    private fun ensureLocationThenScan() {
        if (!controller.hasLocationPermission()) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOCATION,
            )
            return
        }
        if (!controller.isLocationEnabled()) {
            if (!controller.tryEnableLocation() && !controller.isLocationEnabled()) {
                statusText.text = getString(R.string.enable_location)
                return
            }
        }
        startScanLoop()
        requestScan(showErrors = false)
    }

    private fun startScanLoop() {
        mainHandler.removeCallbacks(scanRetryRunnable)
        scanRetry = 0
        if (controller.isWifiEnabled()) {
            scanning = true
            refreshUiAsync()
            mainHandler.post(scanRetryRunnable)
        }
    }

    private fun requestScan(showErrors: Boolean) {
        if (!controller.hasLocationPermission()) {
            scanning = false
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOCATION,
            )
            return
        }
        if (!controller.isLocationEnabled()) {
            if (!controller.tryEnableLocation()) {
                scanning = false
                if (showErrors) statusText.text = getString(R.string.enable_location)
                return
            }
        }
        val ok = controller.startScan()
        if (!ok && showErrors) {
            statusText.text = getString(R.string.scan_rejected)
        }
        // Also refresh from last results immediately.
        refreshUiAsync()
        mainHandler.postDelayed({ refreshUiAsync() }, 3000)
    }

    companion object {
        private const val REQ_LOCATION = 100
    }
}
