package app.podpilot.android

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/** Owns the AAP socket independently of the Activity and keeps it alive as a foreground service. */
class PodPilotService : Service(), AapController.Listener {
    private var controller: AapController? = null
    private var connected = false
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        manager.adapter?.let { controller = AapController(it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val device = getBluetoothDevice(requireNotNull(intent)) ?: run {
                    broadcastStatus("Kein Bluetooth-Gerät für die Verbindung übergeben.")
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                ) {
                    broadcastStatus("Bluetooth-Verbindungsberechtigung fehlt.")
                    stopSelf()
                    return START_NOT_STICKY
                }
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_DEVICE, device.address).apply()
                startAsForeground("Verbinde mit ${safeDeviceName(device)} …")
                acquireWakeLock()
                broadcastStatus("Hintergrunddienst aktiv. Öffne den AirPods-Steuerkanal …")
                val activeController = controller
                if (activeController == null) {
                    broadcastStatus("Bluetooth-Adapter nicht verfügbar.")
                    releaseWakeLock()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else activeController.connect(device, this)
            }
            ACTION_DISCONNECT -> {
                controller?.disconnect()
                connected = false
                releaseWakeLock()
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(KEY_DEVICE).putBoolean(KEY_CONNECTED, false).apply()
                broadcastState(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_MODE -> controller?.setListeningMode(requireNotNull(intent).getIntExtra(EXTRA_VALUE, 2), this)
            ACTION_CONVERSATION -> controller?.setConversationalAwareness(requireNotNull(intent).getBooleanExtra(EXTRA_ENABLED, true), this)
            ACTION_EAR -> controller?.setEarDetection(requireNotNull(intent).getBooleanExtra(EXTRA_ENABLED, true), this)
            ACTION_ADAPTIVE -> controller?.setAdaptiveStrength(requireNotNull(intent).getIntExtra(EXTRA_VALUE, 50), this)
            ACTION_CYCLE -> controller?.setListeningModeCycle(this)
            ACTION_QUERY -> broadcastState(connected)
        }
        if (intent == null) {
            val address = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_DEVICE, null)
            if (!address.isNullOrBlank()) {
                startAsForeground("Stelle AirPods-Hintergrundverbindung wieder her …")
                try {
                    val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                    val device = adapter?.getRemoteDevice(address)
                    if (device != null) controller?.connect(device, this)
                } catch (e: Exception) {
                    broadcastStatus("Automatische Wiederverbindung nicht möglich: ${e.message ?: "Bluetooth nicht verfügbar"}")
                }
            }
        }
        return START_STICKY
    }

    private fun startAsForeground(text: String) {
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(text: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder.setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("PodPilot läuft im Hintergrund")
            .setContentText(text)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "PodPilot Hintergrunddienst", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Zeigt an, wenn PodPilot die AirPods-Steuerverbindung im Hintergrund hält."
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PodPilot::AAPConnection").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseWakeLock() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) { }
        wakeLock = null
    }

    private fun updateForeground(text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, buildNotification(text), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else startForeground(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onStatus(message: String) {
        broadcastStatus(message)
        if (connected) updateForeground(message)
        if (message.contains("geschlossen", true) || message.contains("unterbrochen", true) ||
            message.contains("fehlgeschlagen", true) || message.contains("nicht verfügbar", true) ||
            message.contains("Berechtigung fehlt", true)) {
            connected = false
            releaseWakeLock()
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_CONNECTED, false).apply()
            broadcastState(false)
        }
    }

    override fun onConnected() {
        connected = true
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_CONNECTED, true).apply()
        acquireWakeLock()
        updateForeground("AirPods-Steuerverbindung aktiv")
        broadcastState(true)
    }

    override fun onModeConfirmed(mode: Int) {
        val intent = Intent(ACTION_EVENT).setPackage(packageName)
            .putExtra(EXTRA_EVENT, EVENT_MODE).putExtra(EXTRA_VALUE, mode)
        sendBroadcast(intent)
    }

    private fun broadcastStatus(message: String) {
        sendBroadcast(Intent(ACTION_EVENT).setPackage(packageName)
            .putExtra(EXTRA_EVENT, EVENT_STATUS).putExtra(EXTRA_MESSAGE, message))
    }

    private fun broadcastState(value: Boolean) {
        sendBroadcast(Intent(ACTION_EVENT).setPackage(packageName)
            .putExtra(EXTRA_EVENT, EVENT_STATE).putExtra(EXTRA_CONNECTED, value))
    }

    @Suppress("DEPRECATION")
    private fun getBluetoothDevice(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_DEVICE, BluetoothDevice::class.java)
        else intent.getParcelableExtra(EXTRA_DEVICE)

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String = try { device.name ?: "AirPods" } catch (_: Exception) { "AirPods" }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseWakeLock()
        controller?.disconnect()
        controller = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_EVENT = "app.podpilot.android.SERVICE_EVENT"
        const val ACTION_CONNECT = "app.podpilot.android.CONNECT"
        const val ACTION_DISCONNECT = "app.podpilot.android.DISCONNECT"
        const val ACTION_MODE = "app.podpilot.android.MODE"
        const val ACTION_CONVERSATION = "app.podpilot.android.CONVERSATION"
        const val ACTION_EAR = "app.podpilot.android.EAR"
        const val ACTION_ADAPTIVE = "app.podpilot.android.ADAPTIVE"
        const val ACTION_CYCLE = "app.podpilot.android.CYCLE"
        const val ACTION_QUERY = "app.podpilot.android.QUERY"
        const val EXTRA_DEVICE = "device"
        const val EXTRA_EVENT = "event"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_CONNECTED = "connected"
        const val EXTRA_VALUE = "value"
        const val EXTRA_ENABLED = "enabled"
        const val EVENT_STATUS = "status"
        const val EVENT_STATE = "state"
        const val EVENT_MODE = "mode"
        private const val CHANNEL_ID = "podpilot_foreground_service"
        private const val NOTIFICATION_ID = 2001
        private const val PREFS = PREFS_NAME
        private const val KEY_DEVICE = "last_device_address"
        const val KEY_CONNECTED = "connected"
        const val PREFS_NAME = "podpilot_background"

        fun send(context: Context, action: String, extras: Intent.() -> Unit = {}) {
            val intent = Intent(context, PodPilotService::class.java).setAction(action).apply(extras)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && action == ACTION_CONNECT) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }
}
