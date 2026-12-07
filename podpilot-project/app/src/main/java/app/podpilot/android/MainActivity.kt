package app.podpilot.android

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** Main PodPilot screen. Designed for a phone-sized layout and no external UI libraries. */
class MainActivity : Activity(), AapController.Listener {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var serviceReceiverRegistered = false
    private var scanCallback: ScanCallback? = null
    private var scanTimeout: Runnable? = null
    private var selectedDevice: BluetoothDevice? = null
    private var latestSnapshot: AirPodsSnapshot? = null
    private var controlsConnected = false

    private lateinit var scanButton: Button
    private lateinit var connectButton: Button
    private lateinit var deviceTitle: TextView
    private lateinit var deviceSubtitle: TextView
    private lateinit var batteryText: TextView
    private lateinit var wearText: TextView
    private lateinit var statusText: TextView
    private lateinit var modeText: TextView
    private lateinit var featureButtons: List<Button>
    private lateinit var adaptiveSeekBar: SeekBar
    private lateinit var adaptiveValue: TextView
    private lateinit var controlsHint: TextView
    private lateinit var modeButtons: List<Button>

    private val serviceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != PodPilotService.ACTION_EVENT) return
            when (intent.getStringExtra(PodPilotService.EXTRA_EVENT)) {
                PodPilotService.EVENT_STATUS -> onStatus(intent.getStringExtra(PodPilotService.EXTRA_MESSAGE) ?: "")
                PodPilotService.EVENT_STATE -> {
                    controlsConnected = intent.getBooleanExtra(PodPilotService.EXTRA_CONNECTED, false)
                    runOnUiThread {
                        connectButton.text = if (controlsConnected) "Steuerung trennen" else "Steuerung verbinden"
                        connectButton.isEnabled = controlsConnected || isSelectedDevicePaired()
                        connectButton.alpha = if (connectButton.isEnabled) 1f else 0.5f
                        setControlsEnabled(controlsConnected)
                    }
                }
                PodPilotService.EVENT_MODE -> onModeConfirmed(intent.getIntExtra(PodPilotService.EXTRA_VALUE, 0))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 14, 27)
        window.navigationBarColor = Color.rgb(9, 14, 27)
        window.decorView.systemUiVisibility = 0

        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bluetoothAdapter = manager?.adapter
        buildUi()
        setControlsEnabled(false)
        createNotificationChannel()
        requestNotificationPermissionIfNeeded()
        refreshBluetoothState()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "PodPilot-Gerätehinweise",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Hinweise zu gefundenen AirPods und Verbindungsstatus."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    private fun showDeviceNotification(title: String, message: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .build()

        getSystemService(NotificationManager::class.java).notify(DEVICE_NOTIFICATION_ID, notification)
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(9, 14, 27))
            isFillViewport = true
            fitsSystemWindows = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
        }
        scroll.addView(content)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(18))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(62), dp(62)))
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        heading.addView(text("PodPilot", 26f, WHITE, true))
        heading.addView(text("AIRPODS CONTROL FOR ANDROID", 10f, CYAN, true).apply {
            letterSpacing = 0.12f
            setPadding(0, dp(3), 0, 0)
        })
        header.addView(heading)
        content.addView(header)

        val deviceCard = card(content, "DEINE AIRPODS")
        deviceTitle = text("Noch keine AirPods gefunden", 18f, WHITE, true)
        deviceSubtitle = text("Öffne das Case in der Nähe und starte die Suche.", 13f, MUTED)
        batteryText = text("Links  —     Rechts  —     Case  —", 13f, LIGHT)
        wearText = text("Ohrerkennung: noch keine Daten", 12f, MUTED)
        deviceCard.addView(deviceTitle)
        deviceCard.addView(deviceSubtitle, spaced(6))
        deviceCard.addView(batteryText, spaced(16))
        deviceCard.addView(wearText, spaced(5))
        val deviceButtons = horizontalRow()
        scanButton = button("AirPods suchen", true) { requestBluetoothPermissionsThenScan() }
        connectButton = button("Steuerung verbinden", false) { connectOrDisconnect() }.apply {
            isEnabled = false
            alpha = 0.5f
        }
        deviceButtons.addView(scanButton, weighted())
        deviceButtons.addView(connectButton, weighted(start = dp(8)))
        deviceCard.addView(deviceButtons, spaced(16))

        val modeCard = card(content, "GERÄUSCHSTEUERUNG")
        modeText = text("Zuletzt bestätigt: —", 14f, MUTED)
        modeCard.addView(modeText)
        val rowOne = horizontalRow()
        val off = button("Aus", false) { sendMode(1) }
        val anc = button("ANC", true) { sendMode(2) }
        rowOne.addView(off, weighted())
        rowOne.addView(anc, weighted(start = dp(8)))
        val rowTwo = horizontalRow().apply { setPadding(0, dp(8), 0, 0) }
        val transparency = button("Transparenz", false) { sendMode(3) }
        val adaptive = button("Adaptiv", false) { sendMode(4) }
        rowTwo.addView(transparency, weighted())
        rowTwo.addView(adaptive, weighted(start = dp(8)))
        modeButtons = listOf(off, anc, transparency, adaptive)
        modeCard.addView(rowOne, spaced(14))
        modeCard.addView(rowTwo)
        controlsHint = text("Die Gerätesteuerungen werden erst nach erfolgreicher AAP-Verbindung freigeschaltet.", 12f, MUTED)
        modeCard.addView(controlsHint, spaced(12))

        val settingsCard = card(content, "WEITERE STEUERUNGEN")
        settingsCard.addView(text("Konversationserkennung", 14f, LIGHT, true))
        val conversationRow = horizontalRow()
        val conversationOn = button("Aktivieren", false) {
            PodPilotService.send(this, PodPilotService.ACTION_CONVERSATION) { putExtra(PodPilotService.EXTRA_ENABLED, true) }
        }
        val conversationOff = button("Deaktivieren", false) {
            PodPilotService.send(this, PodPilotService.ACTION_CONVERSATION) { putExtra(PodPilotService.EXTRA_ENABLED, false) }
        }
        conversationRow.addView(conversationOn, weighted())
        conversationRow.addView(conversationOff, weighted(start = dp(8)))
        settingsCard.addView(conversationRow, spaced(8))

        settingsCard.addView(text("Ohrerkennung in den AirPods", 14f, LIGHT, true), spaced(14))
        val earRow = horizontalRow()
        val earOn = button("Aktivieren", false) {
            PodPilotService.send(this, PodPilotService.ACTION_EAR) { putExtra(PodPilotService.EXTRA_ENABLED, true) }
        }
        val earOff = button("Deaktivieren", false) {
            PodPilotService.send(this, PodPilotService.ACTION_EAR) { putExtra(PodPilotService.EXTRA_ENABLED, false) }
        }
        earRow.addView(earOn, weighted())
        earRow.addView(earOff, weighted(start = dp(8)))
        settingsCard.addView(earRow, spaced(8))
        featureButtons = listOf(conversationOn, conversationOff, earOn, earOff)
        settingsCard.addView(text("Adaptive Audio – Geräuschstärke", 13f, LIGHT, true), spaced(15))
        settingsCard.addView(text("Der aktuelle AirPods-Wert wird nicht ausgelesen. Beim Loslassen wird die gewählte Position gesendet.", 11f, MUTED), spaced(4))
        val sliderRow = horizontalRow()
        adaptiveSeekBar = SeekBar(this).apply {
            max = 100
            progress = 50
            isEnabled = false
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    adaptiveValue.text = "$progress %"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    PodPilotService.send(this@MainActivity, PodPilotService.ACTION_ADAPTIVE) { putExtra(PodPilotService.EXTRA_VALUE, progress) }
                }
            })
        }
        adaptiveValue = text("50 %", 13f, CYAN, true).apply { gravity = Gravity.CENTER_VERTICAL }
        sliderRow.addView(adaptiveSeekBar, LinearLayout.LayoutParams(0, dp(42), 1f))
        sliderRow.addView(adaptiveValue, LinearLayout.LayoutParams(dp(48), dp(42)))
        settingsCard.addView(sliderRow, spaced(2))
        settingsCard.addView(button("Stiel-Druck: ANC / Transparenz / Adaptiv", false) {
            PodPilotService.send(this, PodPilotService.ACTION_CYCLE)
        }, spaced(12))

        val statusCard = card(content, "VERBINDUNG & DIAGNOSE")
        statusText = text("Bluetooth wird geprüft …", 13f, LIGHT)
        statusCard.addView(statusText)
        statusCard.addView(text(
            "PodPilot unterscheidet zwischen einem gesendeten Befehl und einer bestätigten Änderung. " +
                "Wenn Android den AAP-Kanal nicht bereitstellt, bleiben die Gerätesteuerungen gesperrt.",
            12f, MUTED,
        ), spaced(10))

        val limitsCard = card(content, "WAS ANDROID NICHT ERSETZEN KANN")
        limitsCard.addView(text(
            "Siri AI und Apples Live-Übersetzung benötigen Apple Intelligence und ein kompatibles iPhone. " +
                "Apples Find-My-Netzwerk und die vollständige Apple-3D-Audio-Integration lassen sich von " +
                "dieser Android-App nicht nachbilden.",
            12f, MUTED,
        ))
        limitsCard.addView(text(
            "PodPilot ist ein unabhängiges Community-Projekt und steht in keiner Verbindung zu Apple oder Samsung.",
            11f, MUTED,
        ), spaced(10))
        content.addView(text("PODPILOT  •  VERSION 1.0", 10f, MUTED, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
            letterSpacing = 0.12f
        })

        setContentView(scroll)
    }

    private fun card(parent: LinearLayout, title: String): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(CARD, dp(18))
        }
        container.addView(text(title, 10f, CYAN, true).apply {
            letterSpacing = 0.12f
            setPadding(0, 0, 0, dp(12))
        })
        parent.addView(container, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(12) })
        return container
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            includeFontPadding = true
        }

    private fun button(label: String, primary: Boolean, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            minHeight = dp(46)
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setTextColor(if (primary) DARK else LIGHT)
            background = rounded(if (primary) CYAN else BUTTON, dp(14))
            stateListAnimator = null
            setOnClickListener { action() }
        }

    private fun horizontalRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun weighted(start: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, dp(46), 1f).apply { if (start > 0) marginStart = start }

    private fun spaced(top: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(top) }

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun refreshBluetoothState() {
        val adapter = bluetoothAdapter
        when {
            controlsConnected -> statusText.text = "AAP-Steuerkanal ist aktiv."
            adapter == null -> statusText.text = "Dieses Gerät besitzt keinen Bluetooth-Adapter."
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED ->
                statusText.text = "Erteile PodPilot Bluetooth-Zugriff, um den Gerätestatus zu prüfen."
            !adapter.isEnabled -> statusText.text = "Bluetooth ist ausgeschaltet. Aktiviere Bluetooth und starte die Suche."
            else -> statusText.text = "Bluetooth ist eingeschaltet. Suche nach AirPods über BLE."
        }
    }

    private fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun hasPermissions(): Boolean = requiredPermissions().all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestBluetoothPermissionsThenScan() {
        if (!hasPermissions()) {
            requestPermissions(requiredPermissions(), REQUEST_BLUETOOTH)
            return
        }
        startBleScan()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BLUETOOTH) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                startBleScan()
            } else {
                statusText.text = "Bluetooth-Berechtigung wurde nicht erteilt. Ohne sie kann PodPilot nicht suchen."
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        if (controlsConnected) {
            statusText.text = "Trenne zuerst den aktiven AAP-Steuerkanal, bevor du erneut suchst."
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null) {
            statusText.text = "Bluetooth-Adapter nicht gefunden."
            return
        }
        if (!adapter.isEnabled) {
            statusText.text = "Bluetooth ist ausgeschaltet. Öffne die Bluetooth-Einstellungen."
            runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            statusText.text = "Der BLE-Scanner ist auf diesem Gerät nicht verfügbar."
            return
        }
        stopBleScan()
        selectedDevice = null
        latestSnapshot = null
        deviceTitle.text = "Suche nach AirPods …"
        deviceSubtitle.text = "Halte das Ladecase in der Nähe und öffne den Deckel."
        batteryText.text = "Links  —     Rechts  —     Case  —"
        wearText.text = "Ohrerkennung: warte auf BLE-Daten"
        connectButton.isEnabled = false
        connectButton.alpha = 0.5f
        scanButton.text = "Suche läuft …"
        statusText.text = "BLE-Suche läuft für bis zu 12 Sekunden."

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val payload = result.scanRecord?.getManufacturerSpecificData(AppleBeaconDecoder.APPLE_COMPANY_ID)
                    ?: return
                val snapshot = AppleBeaconDecoder.decode(payload) ?: return
                runOnUiThread {
                    selectedDevice = result.device
                    latestSnapshot = snapshot
                    updateDeviceCard(result.device, snapshot, result.rssi)
                    showDeviceNotification(
                        "AirPods in der Nähe gefunden",
                        "PodPilot hat ${if (snapshot.modelId == AppleBeaconDecoder.AIRPODS_5_MODEL_ID) "AirPods 5" else "Apple-Audiozubehör"} erkannt.",
                    )
                }
            }

            override fun onScanFailed(errorCode: Int) {
                runOnUiThread {
                    statusText.text = "BLE-Suche fehlgeschlagen (Code $errorCode)."
                    stopBleScan()
                }
            }
        }
        scanCallback = callback
        try {
            val filter = ScanFilter.Builder()
                .setManufacturerData(
                    AppleBeaconDecoder.APPLE_COMPANY_ID,
                    byteArrayOf(0x07),
                    byteArrayOf(0xFF.toByte()),
                )
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(listOf(filter), settings, callback)
                scanTimeout = Runnable {
                stopBleScan()
                if (selectedDevice == null) {
                    deviceTitle.text = "Keine passenden AirPods gefunden"
                    deviceSubtitle.text = "Prüfe, ob das Case geöffnet ist und die AirPods in Bluetooth gekoppelt sind."
                    statusText.text = "Suche beendet. Du kannst es erneut versuchen."
                } else {
                    statusText.text = "AirPods gefunden. Für Einstellungen jetzt den Steuerkanal verbinden."
                }
            }.also { mainHandler.postDelayed(it, 12_000L) }
        } catch (e: SecurityException) {
            statusText.text = "Bluetooth-Zugriff verweigert: ${e.message ?: "Berechtigung fehlt"}"
            scanButton.text = "AirPods suchen"
        } catch (e: Exception) {
            statusText.text = "BLE-Suche konnte nicht gestartet werden: ${e.message ?: "unbekannter Fehler"}"
            scanButton.text = "AirPods suchen"
        }
    }

    @SuppressLint("MissingPermission")
    private fun updateDeviceCard(device: BluetoothDevice, snapshot: AirPodsSnapshot, rssi: Int) {
        val modelLabel = if (snapshot.modelId == AppleBeaconDecoder.AIRPODS_5_MODEL_ID) {
            "AirPods 5"
        } else {
            "Apple-Audiozubehör · Modell 0x${snapshot.modelId.toString(16).uppercase()}"
        }
        val paired = device.bondState == BluetoothDevice.BOND_BONDED
        deviceTitle.text = modelLabel
        deviceSubtitle.text = (device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth-Gerät") +
            if (paired) " · gekoppelt · RSSI $rssi dBm" else " · noch nicht gekoppelt · RSSI $rssi dBm"
        batteryText.text = "Links  ${batteryLabel(snapshot.leftPercent, snapshot.leftCharging)}     " +
            "Rechts  ${batteryLabel(snapshot.rightPercent, snapshot.rightCharging)}     " +
            "Case  ${batteryLabel(snapshot.casePercent, snapshot.caseCharging)}"
        wearText.text = "Links: ${wearLabel(snapshot.leftWearState)}  ·  Rechts: ${wearLabel(snapshot.rightWearState)}"
        connectButton.isEnabled = paired || controlsConnected
        connectButton.alpha = if (connectButton.isEnabled) 1f else 0.5f
        if (!paired) statusText.text = "AirPods erkannt, aber noch nicht gekoppelt. Kopple sie in den Android-Bluetooth-Einstellungen."
        else statusText.text = "AirPods erkannt. Tippe auf „Steuerung verbinden“."
    }

    private fun batteryLabel(percent: Int?, charging: Boolean): String {
        if (percent == null) return "—"
        return "$percent%" + if (charging) " ⚡" else ""
    }

    private fun wearLabel(state: WearState): String = when (state) {
        WearState.IN_EAR -> "im Ohr"
        WearState.OUT_OF_EAR -> "außerhalb"
        WearState.IN_CASE -> "im Case"
        WearState.UNKNOWN -> "unbekannt"
    }

    @SuppressLint("MissingPermission")
    private fun connectOrDisconnect() {
        if (controlsConnected) {
            PodPilotService.send(this, PodPilotService.ACTION_DISCONNECT)
            controlsConnected = false
            connectButton.text = "Steuerung verbinden"
            statusText.text = "Steuerkanal getrennt."
            setControlsEnabled(false)
            return
        }
        val device = selectedDevice
        if (device == null) {
            statusText.text = "Bitte zuerst AirPods suchen."
            return
        }
        if (!hasPermissions()) {
            requestBluetoothPermissionsThenScan()
            return
        }
        connectButton.isEnabled = false
        connectButton.text = "Verbinde …"
        statusText.text = "Öffne den AAP-Steuerkanal. Das kann einige Sekunden dauern."
        PodPilotService.send(this, PodPilotService.ACTION_CONNECT) { putExtra(PodPilotService.EXTRA_DEVICE, device) }
    }

    private fun sendMode(mode: Int) {
        if (!controlsConnected) {
            Toast.makeText(this, "Bitte zuerst den Steuerkanal verbinden.", Toast.LENGTH_SHORT).show()
            return
        }
        PodPilotService.send(this, PodPilotService.ACTION_MODE) { putExtra(PodPilotService.EXTRA_VALUE, mode) }
    }

    private fun setControlsEnabled(enabled: Boolean) {
        featureButtons.forEach { it.isEnabled = enabled }
        adaptiveSeekBar.isEnabled = enabled
        modeButtons.forEach { it.isEnabled = enabled }
    }

    override fun onStatus(message: String) {
        runOnUiThread {
            statusText.text = message
            val ended = message.contains("nicht verfügbar", ignoreCase = true) ||
                message.contains("unterbrochen", ignoreCase = true) ||
                message.contains("geschlossen", ignoreCase = true) ||
                message.contains("fehlgeschlagen", ignoreCase = true) ||
                message.contains("Berechtigung fehlt", ignoreCase = true)
            if (ended && !controlsConnected) {
                connectButton.text = "Erneut verbinden"
                val paired = isSelectedDevicePaired()
                connectButton.isEnabled = paired
                connectButton.alpha = if (paired) 1f else 0.5f
                setControlsEnabled(false)
            } else if (message.startsWith("Die AirPods haben den Steuerkanal geschlossen") ||
                message.startsWith("Steuerkanal unterbrochen") ||
                message.startsWith("Senden fehlgeschlagen")) {
                controlsConnected = false
                connectButton.text = "Erneut verbinden"
                val paired = isSelectedDevicePaired()
                connectButton.isEnabled = paired
                connectButton.alpha = if (paired) 1f else 0.5f
                setControlsEnabled(false)
            }
        }
    }


    @SuppressLint("MissingPermission")
    private fun isSelectedDevicePaired(): Boolean = try {
        selectedDevice?.bondState == BluetoothDevice.BOND_BONDED
    } catch (_: SecurityException) {
        false
    }

    override fun onConnected() {
        runOnUiThread {
            controlsConnected = true
            connectButton.text = "Steuerung trennen"
            connectButton.isEnabled = true
            connectButton.alpha = 1f
            setControlsEnabled(true)
            controlsHint.text = "Steuerkanal aktiv. Befehle werden erst nach Rückmeldung als bestätigt angezeigt."
        }
    }

    override fun onModeConfirmed(mode: Int) {
        runOnUiThread {
            val label = when (mode) {
                1 -> "Aus"
                2 -> "ANC"
                3 -> "Transparenz"
                4 -> "Adaptiv"
                else -> "Unbekannt"
            }
            modeText.text = "Von den AirPods bestätigt: $label"
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(PodPilotService.ACTION_EVENT)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(serviceReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else {
            @Suppress("DEPRECATION")
            registerReceiver(serviceReceiver, filter)
        }
        serviceReceiverRegistered = true
        controlsConnected = getSharedPreferences(PodPilotService.PREFS_NAME, MODE_PRIVATE)
            .getBoolean(PodPilotService.KEY_CONNECTED, false)
        if (::connectButton.isInitialized) {
            connectButton.text = if (controlsConnected) "Steuerung trennen" else "Steuerung verbinden"
            setControlsEnabled(controlsConnected)
        }
    }

    override fun onStop() {
        if (serviceReceiverRegistered) {
            unregisterReceiver(serviceReceiver)
            serviceReceiverRegistered = false
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshBluetoothState()
    }

    private fun stopBleScan() {
        scanTimeout?.let(mainHandler::removeCallbacks)
        scanTimeout = null
        val callback = scanCallback ?: return
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(callback)
        } catch (_: Exception) {
            // Scanner may already have stopped or permission may have been revoked.
        }
        scanCallback = null
        if (::scanButton.isInitialized) scanButton.text = "Erneut suchen"
    }

    override fun onDestroy() {
        stopBleScan()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_BLUETOOTH = 410
        private const val REQUEST_NOTIFICATIONS = 411
        private const val NOTIFICATION_CHANNEL_ID = "podpilot_device_status"
        private const val DEVICE_NOTIFICATION_ID = 1001
        private val DARK = Color.rgb(9, 14, 27)
        private val CARD = Color.rgb(19, 28, 47)
        private val BUTTON = Color.rgb(33, 45, 68)
        private val WHITE = Color.rgb(244, 249, 255)
        private val LIGHT = Color.rgb(216, 228, 242)
        private val MUTED = Color.rgb(143, 160, 183)
        private val CYAN = Color.rgb(50, 216, 238)
    }
}
