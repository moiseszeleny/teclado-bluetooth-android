package io.github.moiseszeleny.tecladobt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

/** Vibración breve al pulsar una tecla; no hace nada si está desactivada en la app. */
private val LocalKeyVibration = staticCompositionLocalOf<() -> Unit> { {} }

private fun vibrate(vibrator: Vibrator?) {
    val effect = VibrationEffect.createOneShot(25, 255)
    if (Build.VERSION.SDK_INT >= 33) {
        // Sin uso declarado puede contar como respuesta táctil, que el sistema permite apagar;
        // aquí manda el interruptor de la app.
        vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
    } else {
        vibrator?.vibrate(effect)
    }
}

@Composable
fun App(
    hid: HidController,
    granted: Boolean,
    devices: List<BluetoothDevice>,
    onGrant: () -> Unit,
    onEnable: () -> Unit,
    onDiscoverable: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ajustes", Context.MODE_PRIVATE) }
    val vibrator = remember { context.getSystemService(Vibrator::class.java) }
    var vibration by remember { mutableStateOf(prefs.getBoolean("vibration", true)) }
    var speed by remember { mutableIntStateOf(prefs.getInt("speed", 2)) }
    var layout by remember {
        mutableStateOf(Layout.entries.find { it.name == prefs.getString("layout", null) } ?: Layout.LATAM)
    }
    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding().padding(6.dp)) {
                if (granted && hid.status == Status.CONNECTED) {
                    CompositionLocalProvider(
                        LocalKeyVibration provides { if (vibration) vibrate(vibrator) },
                    ) {
                        Remote(hid, layout, speed) {
                            speed = speed % MAX_SPEED + 1
                            prefs.edit().putInt("speed", speed).apply()
                        }
                    }
                } else {
                    Setup(hid, granted, devices, layout, {
                        layout = it
                        prefs.edit().putString("layout", it.name).apply()
                    }, vibration, {
                        vibration = it
                        if (it) vibrate(vibrator)
                        prefs.edit().putBoolean("vibration", it).apply()
                    }, onGrant, onEnable, onDiscoverable)
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun Setup(
    hid: HidController,
    granted: Boolean,
    devices: List<BluetoothDevice>,
    layout: Layout,
    onLayout: (Layout) -> Unit,
    vibration: Boolean,
    onVibration: (Boolean) -> Unit,
    onGrant: () -> Unit,
    onEnable: () -> Unit,
    onDiscoverable: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Teclado Bluetooth", style = MaterialTheme.typography.headlineSmall)
        if (!granted) {
            Text("La app necesita el permiso de dispositivos cercanos para conectarse a la tablet. " +
                "Si el botón no hace nada, actívalo en Ajustes → Aplicaciones.")
            Button(onClick = onGrant) { Text("Dar permiso") }
            return@Column
        }
        when (hid.status) {
            Status.OFF -> {
                Text("Bluetooth está apagado o el servicio no está listo.")
                Button(onClick = onEnable) { Text("Activar Bluetooth") }
                return@Column
            }
            Status.UNSUPPORTED -> {
                Text("Este celular no permite usarse como teclado Bluetooth, " +
                    "u otra app ya está usando esa función. Cierra otras apps de teclado Bluetooth y vuelve a abrir esta.")
                return@Column
            }
            Status.STARTING -> Text("Preparando el teclado…")
            Status.CONNECTING -> Text("Conectando…")
            else -> Text("Listo para conectar.")
        }

        Text("Primera vez", style = MaterialTheme.typography.titleMedium)
        Text("1. Si ya estaban emparejados, olvida el emparejamiento en los dos dispositivos.\n" +
            "2. Pulsa «Hacer visible».\n" +
            "3. En la tablet, abre Ajustes → Bluetooth y elige este celular, sin cerrar esta app.")
        Button(onClick = onDiscoverable, enabled = hid.status == Status.READY) { Text("Hacer visible") }

        if (devices.isNotEmpty()) {
            Text("Ya emparejados", style = MaterialTheme.typography.titleMedium)
            devices.forEach { d ->
                OutlinedButton(
                    onClick = { hid.connect(d) },
                    enabled = hid.status == Status.READY,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(d.name ?: d.address) }
            }
        }

        Text("Distribución", style = MaterialTheme.typography.titleMedium)
        Text("Debe coincidir con la del teclado físico en los ajustes de la tablet. " +
            "Si al pulsar ñ sale «;», la tablet está en inglés.")
        Layout.entries.forEach { l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = l == layout, onClick = { onLayout(l) })
                Text(l.title)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Vibrar al teclear", Modifier.weight(1f))
            Switch(checked = vibration, onCheckedChange = onVibration)
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun Remote(hid: HidController, layout: Layout, speed: Int, onSpeed: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(hid.host?.name ?: "Conectado", Modifier.weight(1f).padding(start = 8.dp), maxLines = 1)
            TextButton(onClick = onSpeed) { Text("Cursor ×$speed") }
            TextButton(onClick = hid::disconnect) { Text("Desconectar") }
        }
        if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            Row(Modifier.weight(1f)) {
                Keyboard(hid, layout, Modifier.weight(2f).fillMaxHeight())
                Touchpad(hid, speed, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Touchpad(hid, speed, Modifier.weight(1f).fillMaxWidth())
            Keyboard(hid, layout, Modifier.weight(1.1f).fillMaxWidth())
        }
    }
}

private const val POINTER_SPEED = 1.6f // unidades de ratón por dp con velocidad ×1
private const val MAX_SPEED = 5
private const val TAP_MS = 220L
private const val SCROLL_DP = 18f // dp por paso de rueda

/** Un dedo mueve, toque = clic; dos dedos desplazan, toque con dos = clic derecho. */
@Composable
private fun Touchpad(hid: HidController, speed: Int, modifier: Modifier) {
    val gain by rememberUpdatedState(speed * POINTER_SPEED)
    Column(modifier.padding(3.dp)) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .pointerInput(hid) {
                    awaitEachGesture {
                        val first = awaitFirstDown()
                        var last = first.uptimeMillis
                        var fingers = 1
                        var travelled = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            last = event.changes.maxOf { it.uptimeMillis }
                            val down = event.changes.filter { it.pressed }
                            if (down.isEmpty()) break
                            fingers = maxOf(fingers, down.size)
                            val delta = down.map { it.positionChange() }
                                .reduce { a, b -> a + b } / down.size.toFloat()
                            travelled += delta.getDistance()
                            event.changes.forEach { it.consume() }
                            // Hasta superar el umbral puede ser un toque: no mover el cursor
                            if (travelled < viewConfiguration.touchSlop / 2) continue
                            if (down.size >= 2) {
                                hid.scroll(delta.y / density / SCROLL_DP)
                            } else if (fingers == 1) {
                                hid.move(delta.x / density * gain, delta.y / density * gain)
                            }
                        }
                        if (last - first.uptimeMillis < TAP_MS && travelled < viewConfiguration.touchSlop) {
                            hid.click(if (fingers >= 2) HidController.RIGHT else HidController.LEFT)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("Touchpad", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
        }
        Row(Modifier.fillMaxWidth().height(44.dp)) {
            MouseButton(hid, HidController.LEFT, "Izquierdo", Modifier.weight(1f))
            MouseButton(hid, HidController.RIGHT, "Derecho", Modifier.weight(1f))
        }
    }
}

/** Sigue pulsado mientras el dedo esté encima, para poder arrastrar con otro dedo. */
@Composable
private fun MouseButton(hid: HidController, mask: Int, label: String, modifier: Modifier) {
    val vibrate by rememberUpdatedState(LocalKeyVibration.current)
    var pressed by remember { mutableStateOf(false) }
    KeyBox(label, pressed, modifier.pointerInput(hid, mask) {
        awaitEachGesture {
            awaitFirstDown().consume()
            pressed = true
            vibrate()
            hid.button(mask, true)
            try {
                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            } finally {
                pressed = false
                hid.button(mask, false)
            }
        }
    })
}

private val LETTERS = listOf("1234567890", "qwertyuiop", "asdfghjklñ", "zxcvbnm")
private val SYMBOLS = listOf("!\"#$%&/()=", "@+-*_~^`|\\", "[]{}<>:;'°", "¿?¡!ü·€")
private const val PLAIN = "aeiou"
private const val ACCENTED = "áéíóú"

@Composable
private fun Keyboard(hid: HidController, layout: Layout, modifier: Modifier) {
    var symbols by remember { mutableStateOf(false) }
    var mods by remember { mutableIntStateOf(0) } // se sueltan tras la siguiente tecla

    fun press(strokes: List<Stroke>) {
        hid.type(strokes, mods)
        mods = 0
    }

    @Composable
    fun RowScope.special(label: String, usage: Int, weight: Float = 1f, repeat: Boolean = false) =
        Key(label, Modifier.weight(weight), repeat = repeat) { press(listOf(Stroke(usage))) }

    @Composable
    fun RowScope.modifierKey(label: String, mask: Int, weight: Float = 1f) =
        Key(label, Modifier.weight(weight), active = mods and mask != 0) { mods = mods xor mask }

    @Composable
    fun RowScope.char(base: Char) {
        val shift = mods and Mod.SHIFT != 0 && base.isLetter()
        val c = if (shift) base.uppercaseChar() else base
        val strokes = layout.strokes(c)
        val accent = PLAIN.indexOf(base).takeIf { it >= 0 }
            ?.let { ACCENTED[it] }?.let { if (shift) it.uppercaseChar() else it }
        val accentStrokes = accent?.let { layout.strokes(it) }
        // El carácter ya incluye Shift: solo se añaden Ctrl y Alt
        fun send(s: List<Stroke>) {
            hid.type(s, mods and Mod.SHIFT.inv())
            mods = 0
        }
        Key(
            c.toString(),
            Modifier.weight(1f),
            enabled = strokes != null,
            onLong = accentStrokes?.let { { send(it) } },
            longLabel = accent?.toString(),
        ) { strokes?.let { send(it) } }
    }

    val row = Modifier.fillMaxWidth()
    Column(modifier) {
        Row(row.weight(1f)) {
            special("Esc", Usage.ESC)
            special("Tab", Usage.TAB)
            modifierKey("Ctrl", Mod.CTRL)
            modifierKey("Alt", Mod.ALT)
            special("←", Usage.LEFT, repeat = true)
            special("↑", Usage.UP, repeat = true)
            special("↓", Usage.DOWN, repeat = true)
            special("→", Usage.RIGHT, repeat = true)
        }
        val rows = if (symbols) SYMBOLS else LETTERS
        rows.dropLast(1).forEach { line ->
            Row(row.weight(1f)) { line.forEach { c -> key(c) { char(c) } } }
        }
        Row(row.weight(1f)) {
            modifierKey("⇧", Mod.SHIFT, 1.5f)
            rows.last().forEach { c -> key(c) { char(c) } }
            special("⌫", Usage.BACKSPACE, 1.5f, repeat = true)
        }
        Row(row.weight(1f)) {
            Key(if (symbols) "ABC" else "?#", Modifier.weight(1.5f)) { symbols = !symbols }
            if (symbols) {
                special("Ini", Usage.HOME)
                special("Fin", Usage.END)
                special("Supr", Usage.DELETE, 1.2f, repeat = true)
            }
            char(',')
            special("espacio", Usage.SPACE, if (symbols) 2f else 4f, repeat = true)
            char('.')
            special("⏎", Usage.ENTER, 1.5f)
        }
    }
}

private const val LONG_MS = 400L
private const val REPEAT_MS = 45L

/** Con [repeat] se repite al mantener; con [onLong] mantener ejecuta la acción alternativa. */
@Composable
private fun Key(
    label: String,
    modifier: Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    repeat: Boolean = false,
    onLong: (() -> Unit)? = null,
    longLabel: String? = null,
    onPress: () -> Unit,
) {
    val vibrate by rememberUpdatedState(LocalKeyVibration.current)
    var pressed by remember { mutableStateOf(false) }
    var showLong by remember { mutableStateOf(false) }
    val press by rememberUpdatedState(onPress)
    val long by rememberUpdatedState(onLong)
    KeyBox(label, active || pressed, modifier.pointerInput(enabled, repeat) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            pressed = false
            awaitFirstDown().consume()
            showLong = false
            pressed = true
            vibrate()
            // Las teclas sin acción larga se envían al tocar, no al soltar
            val alternative = long
            if (alternative == null) press()
            if (!repeat && alternative == null) {
                waitForUpOrCancellation()
                pressed = false
                return@awaitEachGesture
            }
            var wait = LONG_MS
            while (true) {
                try {
                    val up = withTimeout(wait) { waitForUpOrCancellation() }
                    if (alternative != null && up != null) press()
                    break
                } catch (_: PointerEventTimeoutCancellationException) {
                    if (alternative != null) {
                        showLong = true
                        alternative()
                        vibrate()
                        waitForUpOrCancellation()
                        break
                    }
                    press()
                    wait = REPEAT_MS
                }
            }
            pressed = false
        }
    }, enabled, preview = (longLabel.takeIf { showLong } ?: label).takeIf { pressed && it.length == 1 })
}

/** Si [preview] no es null, se muestra ampliado por encima del dedo. */
@Composable
private fun KeyBox(
    label: String,
    active: Boolean,
    modifier: Modifier,
    enabled: Boolean = true,
    preview: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxHeight().zIndex(if (preview != null) 1f else 0f)) {
        Box(
            Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(8.dp))
                .background(if (active) colors.primary else colors.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = (if (active) colors.onPrimary else colors.onSecondaryContainer)
                    .copy(alpha = if (enabled) 1f else 0.3f),
                fontSize = if (label.length > 2) 12.sp else 18.sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
        if (preview != null) {
            Box(
                Modifier.fillMaxSize().offset(y = -maxHeight).clip(RoundedCornerShape(8.dp))
                    .background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(preview, color = colors.onPrimary, fontSize = 28.sp, maxLines = 1)
            }
        }
    }
}
