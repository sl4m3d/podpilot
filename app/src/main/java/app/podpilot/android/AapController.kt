package app.podpilot.android

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.Build
import android.os.ParcelUuid
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Owns one Apple Accessory Protocol (AAP) L2CAP session.
 *
 * AAP is reverse-engineered and is not guaranteed to be available on every Android
 * Bluetooth stack. Connection failures are reported to the UI; they must never be
 * treated as a successful ANC change.
 */
internal class AapController(private val adapter: BluetoothAdapter) {
    interface Listener {
        fun onStatus(message: String)
        fun onConnected()
        fun onModeConfirmed(mode: Int)
    }

    private val executor: ExecutorService = Executors.newCachedThreadPool()
    private val writeLock = Any()

    @Volatile private var activeSocket: BluetoothSocket? = null
    @Volatile private var closed = false

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice, listener: Listener) {
        executor.execute {
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    throw IOException("AAP-Steuerung benötigt Android 10 oder neuer.")
                }
                if (device.bondState != BluetoothDevice.BOND_BONDED) {
                    throw IOException("Bitte die AirPods zuerst in den Android-Bluetooth-Einstellungen koppeln.")
                }
                closed = false
                listener.onStatus("AirPods-Steuerkanal wird geöffnet …")
                val socket = createAapSocket(device)
                activeSocket = socket
                socket.connect()

                synchronized(writeLock) {
                    val out = socket.outputStream
                    out.write(AapProtocol.handshake)
                    AapProtocol.notificationFrames.forEach { frame -> out.write(frame) }
                    out.write(AapProtocol.initExtended)
                    out.flush()
                }
                listener.onConnected()
                listener.onStatus("Steuerkanal geöffnet. Warte auf Rückmeldungen der AirPods …")
                readLoop(socket, listener)
            } catch (e: SecurityException) {
                listener.onStatus("Bluetooth-Berechtigung fehlt: ${e.message ?: "Zugriff verweigert"}")
                closeSocket()
            } catch (e: Exception) {
                val message = e.cause?.message ?: e.message ?: e.javaClass.simpleName
                listener.onStatus("Steuerkanal nicht verfügbar: $message")
                closeSocket()
            }
        }
    }

    fun setListeningMode(mode: Int, listener: Listener) = send(AapProtocol.listeningMode(mode), listener)

    fun setConversationalAwareness(enabled: Boolean, listener: Listener) =
        send(AapProtocol.conversationalAwareness(enabled), listener)

    fun setEarDetection(enabled: Boolean, listener: Listener) =
        send(AapProtocol.earDetection(enabled), listener)

    fun setAdaptiveStrength(percent: Int, listener: Listener) =
        send(AapProtocol.adaptiveNoiseStrength(percent), listener)

    fun setListeningModeCycle(listener: Listener) =
        send(AapProtocol.listeningModeCycle(), listener)

    private fun send(packet: ByteArray, listener: Listener) {
        executor.execute {
            val socket = activeSocket
            if (socket == null || !socket.isConnected || closed) {
                listener.onStatus("Nicht verbunden. Bitte zuerst die AirPods-Steuerung verbinden.")
                return@execute
            }
            try {
                synchronized(writeLock) {
                    socket.outputStream.write(packet)
                    socket.outputStream.flush()
                }
                listener.onStatus("Befehl gesendet. Die tatsächliche Änderung wird erst nach AirPods-Rückmeldung bestätigt.")
            } catch (e: Exception) {
                listener.onStatus("Senden fehlgeschlagen: ${e.message ?: "Bluetooth-Fehler"}")
                closeSocket()
            }
        }
    }

    private fun readLoop(socket: BluetoothSocket, listener: Listener) {
        val buffer = ByteArray(2048)
        try {
            while (!closed && socket.isConnected) {
                val count = socket.inputStream.read(buffer)
                if (count <= 0) break
                val frame = buffer.copyOf(count)
                AapProtocol.confirmedListeningMode(frame)?.let(listener::onModeConfirmed)
            }
            if (!closed) listener.onStatus("Die AirPods haben den Steuerkanal geschlossen.")
        } catch (e: IOException) {
            if (!closed) listener.onStatus("Steuerkanal unterbrochen: ${e.message ?: "Verbindung beendet"}")
        } finally {
            closeSocket()
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAapSocket(device: BluetoothDevice): BluetoothSocket {
        // Android API 36+ exposes BluetoothSocketSettings. Resolve it by reflection so
        // this APK remains installable on Android versions whose SDK lacks the class.
        tryPublicSocketSettings(device)?.let { return it }

        // Older Android builds do not expose the public socket-settings API. The
        // Bluetooth stack's hidden BR/EDR L2CAP factory is the compatibility fallback.
        try {
            HiddenApiBypass.addHiddenApiExemptions("Landroid/bluetooth/")
            val method = BluetoothDevice::class.java.getDeclaredMethod(
                "createInsecureL2capSocket",
                Int::class.javaPrimitiveType,
            )
            method.isAccessible = true
            return method.invoke(device, AapProtocol.PSM) as BluetoothSocket
        } catch (e: InvocationTargetException) {
            throw (e.targetException as? IOException)
                ?: IOException("Interner Bluetooth-L2CAP-Aufruf ist fehlgeschlagen.", e.targetException)
        } catch (e: NoSuchMethodException) {
            // Some Android branches expose neither route above but still retain the
            // older BluetoothSocket constructor. Try it as a final compatibility path.
            return tryLegacySocketConstructor(device, e)
        } catch (e: SecurityException) {
            throw IOException("Android hat den Bluetooth-Zugriff blockiert: ${e.message}", e)
        } catch (e: ReflectiveOperationException) {
            throw IOException("Der interne L2CAP-Socket konnte nicht erstellt werden: ${e.message}", e)
        }
    }

    private fun tryPublicSocketSettings(device: BluetoothDevice): BluetoothSocket? {
        return try {
            val settingsClass = Class.forName("android.bluetooth.BluetoothSocketSettings")
            val builderClass = Class.forName("android.bluetooth.BluetoothSocketSettings\$Builder")
            val builder = builderClass.getDeclaredConstructor().newInstance()
            val intType = Int::class.javaPrimitiveType!!
            val boolType = Boolean::class.javaPrimitiveType!!
            builderClass.getMethod("setSocketType", intType).invoke(builder, 3)
            builderClass.getMethod("setL2capPsm", intType).invoke(builder, AapProtocol.PSM)
            builderClass.getMethod("setAuthenticationRequired", boolType).invoke(builder, false)
            builderClass.getMethod("setEncryptionRequired", boolType).invoke(builder, false)
            val settings = builderClass.getMethod("build").invoke(builder)
            val create = BluetoothDevice::class.java.getMethod("createUsingSocketSettings", settingsClass)
            create.invoke(device, settings) as BluetoothSocket
        } catch (_: ClassNotFoundException) {
            null
        } catch (e: InvocationTargetException) {
            val cause = e.targetException
            if (cause is SecurityException) throw cause
            null
        } catch (_: NoSuchMethodException) {
            null
        } catch (e: ReflectiveOperationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryLegacySocketConstructor(device: BluetoothDevice, original: Exception): BluetoothSocket {
        HiddenApiBypass.addHiddenApiExemptions(
            "Landroid/bluetooth/BluetoothSocket;",
            "Landroid/bluetooth/BluetoothDevice;",
        )
        val intType = Int::class.javaPrimitiveType!!
        val boolType = Boolean::class.javaPrimitiveType!!
        val uuid = ParcelUuid.fromString(AapProtocol.SERVICE_UUID)
        val candidates = listOf(
            Triple(
                arrayOf<Class<*>>(BluetoothAdapter::class.java, BluetoothDevice::class.java, intType, boolType, boolType, intType, ParcelUuid::class.java),
                arrayOf<Any>(adapter, device, 3, true, true, AapProtocol.PSM, uuid),
                "adapter-device",
            ),
            Triple(
                arrayOf<Class<*>>(BluetoothDevice::class.java, intType, boolType, boolType, intType, ParcelUuid::class.java),
                arrayOf<Any>(device, 3, true, true, AapProtocol.PSM, uuid),
                "device-auth-encrypt",
            ),
            Triple(
                arrayOf<Class<*>>(BluetoothDevice::class.java, intType, intType, boolType, boolType, intType, ParcelUuid::class.java),
                arrayOf<Any>(device, 3, 1, true, true, AapProtocol.PSM, uuid),
                "device-fd-auth-encrypt",
            ),
        )
        var lastFailure: Throwable? = original
        for ((types, args, _) in candidates) {
            try {
                val constructor = BluetoothSocket::class.java.getDeclaredConstructor(*types)
                constructor.isAccessible = true
                return constructor.newInstance(*args) as BluetoothSocket
            } catch (e: NoSuchMethodException) {
                lastFailure = e
            } catch (e: InvocationTargetException) {
                throw (e.targetException as? IOException)
                    ?: IOException("Legacy L2CAP-Socket konnte nicht erstellt werden.", e.targetException)
            } catch (e: ReflectiveOperationException) {
                lastFailure = e
            }
        }
        throw IOException("Keine unterstützte Android-L2CAP-Schnittstelle gefunden: ${lastFailure?.message}", lastFailure)
    }

    fun disconnect() {
        closed = true
        closeSocket()
    }

    private fun closeSocket() {
        closed = true
        try {
            activeSocket?.close()
        } catch (_: Exception) {
            // Closing an already disconnected Bluetooth socket is harmless.
        }
        activeSocket = null
    }
}
