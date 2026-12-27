package io.github.moiseszeleny.tecladobt

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class Status { OFF, STARTING, UNSUPPORTED, READY, CONNECTING, CONNECTED }

/**
 * Registra el celular como teclado y ratón Bluetooth y envía los informes.
 * La actividad pide los permisos antes de llamar a [start].
 */
@SuppressLint("MissingPermission")
class HidController(app: Application) : AndroidViewModel(app) {
    var status by mutableStateOf(Status.OFF)
        private set
    var host by mutableStateOf<BluetoothDevice?>(null)
        private set

    /** Cambia cuando el cursor de texto de la tablet pudo moverse: lo ya escrito no se puede corregir. */
    var caretMoves by mutableIntStateOf(0)
        private set

    fun caretMoved() { caretMoves++ }

    private val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
    private val main = Handler(Looper.getMainLooper())
    private val sender = Executors.newSingleThreadScheduledExecutor()

    @Volatile private var hid: BluetoothHidDevice? = null
    private var registered = false
    private var requestingProxy = false

    // Reconexión con el último equipo: una vez por cada vuelta a la app, salvo si el usuario desconectó
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var wantReconnect = false
    private var userDisconnected = false
    private var connectingTo: BluetoothDevice? = null
    private val connectTimeout = Runnable { cancelConnect() }

    // Movimiento pendiente: se acumula para que el cursor no se retrase si el enlace va lento
    private val lock = Any()
    private var dx = 0f
    private var dy = 0f
    private var wheel = 0f
    private var buttons = 0
    private val flushQueued = AtomicBoolean(false)

    val bluetoothOn: Boolean get() = adapter?.isEnabled == true
    /** Nombre con el que la tablet ve este celular. */
    val localName: String? get() = runCatching { adapter?.name }.getOrNull()

    fun bonded(): List<BluetoothDevice> =
        adapter?.bondedDevices.orEmpty().sortedBy { it.name ?: it.address }

    /** La app vuelve a primer plano: reconecta en cuanto el registro esté listo. */
    fun onForeground() {
        wantReconnect = !userDisconnected
        if (status == Status.READY) reconnect()
    }

    private fun reconnect() {
        if (!wantReconnect) return
        wantReconnect = false
        val last = prefs.getString(LAST_DEVICE, null) ?: return
        bonded().find { it.address == last }?.let { connect(it) }
    }

    /** Idempotente. Android anula el registro en segundo plano, así que se llama en cada onStart. */
    fun start() {
        val adapter = adapter
        if (adapter == null) { status = Status.UNSUPPORTED; return }
        if (!adapter.isEnabled) { reset(); return }
        if (registered || requestingProxy) return
        status = Status.STARTING
        val proxy = hid
        if (proxy != null) { register(proxy); return }
        requestingProxy = adapter.getProfileProxy(getApplication(), profileListener, BluetoothProfile.HID_DEVICE)
        if (!requestingProxy) status = Status.UNSUPPORTED
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            main.post {
                requestingProxy = false
                hid = proxy as BluetoothHidDevice
                register(proxy)
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            main.post { hid = null; reset() }
        }
    }

    private fun register(proxy: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Teclado Bluetooth", "Teclado y touchpad", "Android",
            BluetoothHidDevice.SUBCLASS1_COMBO, HidReports.DESCRIPTOR,
        )
        if (!proxy.registerApp(sdp, null, null, { it.run() }, callback)) status = Status.UNSUPPORTED
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, isRegistered: Boolean) {
            main.post {
                registered = isRegistered
                if (!isRegistered) {
                    reset()
                } else if (status != Status.CONNECTED) {
                    status = Status.READY
                    reconnect()
                }
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            main.post {
                when (state) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        endConnecting()
                        host = device
                        status = Status.CONNECTED
                        userDisconnected = false
                        prefs.edit().putString(LAST_DEVICE, device.address).apply()
                    }
                    BluetoothProfile.STATE_CONNECTING -> if (host == null) status = Status.CONNECTING
                    BluetoothProfile.STATE_DISCONNECTED -> if (host == null || host == device) {
                        endConnecting()
                        host = null
                        synchronized(lock) { buttons = 0; dx = 0f; dy = 0f; wheel = 0f }
                        status = if (registered) Status.READY else Status.OFF
                    }
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val empty = when (id.toInt()) {
                HidReports.KEYBOARD_ID -> HidReports.keyboard(0, 0)
                HidReports.MOUSE_ID -> HidReports.mouse(0, 0, 0, 0)
                else -> null
            }
            if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && empty != null) {
                hid?.replyReport(device, type, id, empty)
            } else {
                hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
            }
        }
    }

    private fun endConnecting() {
        main.removeCallbacks(connectTimeout)
        connectingTo = null
    }

    private fun reset() {
        endConnecting()
        registered = false
        host = null
        status = Status.OFF
    }

    fun connect(device: BluetoothDevice) {
        if (hid?.connect(device) != true) return
        connectingTo = device
        status = Status.CONNECTING
        main.removeCallbacks(connectTimeout)
        main.postDelayed(connectTimeout, CONNECT_TIMEOUT_MS)
    }

    /** Abandona el intento en curso, por ejemplo si la tablet está apagada. */
    fun cancelConnect() {
        val device = connectingTo
        endConnecting()
        if (status != Status.CONNECTING) return
        device?.let { hid?.disconnect(it) }
        status = if (registered) Status.READY else Status.OFF
    }

    fun disconnect() {
        userDisconnected = true
        host?.let { hid?.disconnect(it) }
    }

    fun type(strokes: List<Stroke>, extraMods: Int = 0) {
        val target = host ?: return
        sender.execute {
            // Un texto largo (dictado, pegar) va más despacio para no saturar la cola del enlace
            val gap = if (strokes.size > 2) TEXT_GAP_MS else KEY_GAP_MS
            for (s in strokes) {
                if (host != target) return@execute
                // Pulsar y soltar van seguidos: si el enlace se detiene entre ambos, la tablet
                // cree que la tecla sigue pulsada y repite la letra.
                send(target, HidReports.KEYBOARD_ID, HidReports.keyboard(s.mods or extraMods, s.usage))
                send(target, HidReports.KEYBOARD_ID, HidReports.keyboard(0, 0))
                Thread.sleep(gap)
            }
            // Por si el enlace descarta un informe ya aceptado; es inocuo, porque cada tarea
            // termina sin teclas pulsadas.
            sender.schedule({
                send(target, HidReports.KEYBOARD_ID, HidReports.keyboard(0, 0))
            }, RELEASE_AGAIN_MS, TimeUnit.MILLISECONDS)
        }
    }

    fun move(x: Float, y: Float) {
        synchronized(lock) { dx += x; dy += y }
        queueFlush()
    }

    fun scroll(amount: Float) {
        synchronized(lock) { wheel += amount }
        queueFlush()
    }

    fun button(mask: Int, down: Boolean) {
        val target = host ?: return
        if (down) caretMoved()
        sender.execute {
            val now = synchronized(lock) {
                buttons = if (down) buttons or mask else buttons and mask.inv()
                buttons
            }
            send(target, HidReports.MOUSE_ID, HidReports.mouse(now, 0, 0, 0))
            Thread.sleep(KEY_GAP_MS)
        }
    }

    fun click(mask: Int) {
        button(mask, true)
        button(mask, false)
    }

    private fun queueFlush() {
        val target = host ?: return
        if (!flushQueued.compareAndSet(false, true)) return
        sender.execute {
            flushQueued.set(false)
            var x: Int
            var y: Int
            var w: Int
            var b: Int
            var more: Boolean
            synchronized(lock) {
                x = dx.toInt().coerceIn(-127, 127)
                y = dy.toInt().coerceIn(-127, 127)
                w = wheel.toInt().coerceIn(-127, 127)
                dx -= x; dy -= y; wheel -= w // conserva la fracción
                b = buttons
                more = dx.toInt() != 0 || dy.toInt() != 0 || wheel.toInt() != 0
            }
            if (x != 0 || y != 0 || w != 0) {
                send(target, HidReports.MOUSE_ID, HidReports.mouse(b, x, y, w))
                Thread.sleep(MOVE_GAP_MS)
            }
            if (more) queueFlush()
        }
    }

    private fun send(target: BluetoothDevice, id: Int, data: ByteArray) {
        // Si se pierde el informe de "tecla soltada", la tablet repite la letra: reintentar.
        repeat(SEND_ATTEMPTS) {
            // Un permiso revocado o Bluetooth apagado a mitad de envío no debe cerrar la app
            val sent = runCatching { hid?.sendReport(target, id, data) }.getOrNull() ?: return
            if (sent) return
            Thread.sleep(RETRY_GAP_MS)
        }
    }

    override fun onCleared() {
        endConnecting()
        sender.shutdownNow()
        hid?.let {
            runCatching { it.unregisterApp() }
            adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it)
        }
    }

    companion object {
        const val PREFS = "ajustes"
        private const val LAST_DEVICE = "last_device"
        private const val CONNECT_TIMEOUT_MS = 15_000L
        const val LEFT = 1
        const val RIGHT = 2
        private const val KEY_GAP_MS = 8L
        private const val TEXT_GAP_MS = 16L
        // Más rápido que el enlace (~11 ms por informe) solo llenaría su cola y retrasaría el cursor
        private const val MOVE_GAP_MS = 12L
        private const val RELEASE_AGAIN_MS = 50L
        private const val SEND_ATTEMPTS = 20
        private const val RETRY_GAP_MS = 5L
    }
}
