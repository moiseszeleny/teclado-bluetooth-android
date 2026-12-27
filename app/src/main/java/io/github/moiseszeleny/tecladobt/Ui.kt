package io.github.moiseszeleny.tecladobt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.SharedPreferences
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Preferencias observables que se guardan al cambiarlas. */
private class Settings(private val prefs: SharedPreferences) {
    private val layoutState = mutableStateOf(
        Layout.entries.find { it.name == prefs.getString("layout", null) } ?: Layout.LATAM,
    )
    private val vibrationState = mutableStateOf(prefs.getBoolean("vibration", true))
    private val speedState = mutableIntStateOf(prefs.getInt("speed", 2).coerceIn(1, MAX_SPEED))
    private val guideState = mutableStateOf(!prefs.getBoolean("guide_done", false))

    var layout: Layout
        get() = layoutState.value
        set(v) { layoutState.value = v; prefs.edit().putString("layout", v.name).apply() }
    var vibration: Boolean
        get() = vibrationState.value
        set(v) { vibrationState.value = v; prefs.edit().putBoolean("vibration", v).apply() }
    var speed: Int
        get() = speedState.intValue
        set(v) { speedState.intValue = v; prefs.edit().putInt("speed", v).apply() }
    var showGuide: Boolean
        get() = guideState.value
        set(v) { guideState.value = v; prefs.edit().putBoolean("guide_done", !v).apply() }
}

/** Lo que las pantallas pueden pedirle a la actividad. */
class SystemActions(val grant: () -> Unit, val enable: () -> Unit, val discoverable: () -> Unit)

@Composable
fun App(hid: HidController, granted: Boolean, devices: List<BluetoothDevice>, actions: SystemActions) {
    val context = LocalContext.current
    val settings = remember {
        Settings(context.getSharedPreferences(HidController.PREFS, Context.MODE_PRIVATE))
    }
    val vibrator = remember { context.getSystemService(Vibrator::class.java) }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding().padding(6.dp)) {
                when {
                    settings.showGuide -> Guide(hid, granted, settings, actions)
                    showSettings -> {
                        BackHandler { showSettings = false }
                        SettingsScreen(
                            settings,
                            onVibration = { settings.vibration = it; if (it) vibrate(vibrator) },
                            onGuide = { showSettings = false; settings.showGuide = true },
                            onClose = { showSettings = false },
                        )
                    }
                    granted && hid.status == Status.CONNECTED -> CompositionLocalProvider(
                        LocalKeyVibration provides { if (settings.vibration) vibrate(vibrator) },
                    ) {
                        Remote(hid, settings.layout, settings.speed) { showSettings = true }
                    }
                    else -> Connect(hid, granted, devices, actions) { showSettings = true }
                }
            }
        }
    }
}

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

/** Estado de la conexión con el botón que lo resuelve. Devuelve true si ya se puede conectar. */
@SuppressLint("MissingPermission")
@Composable
private fun ConnectionStatus(hid: HidController, granted: Boolean, actions: SystemActions): Boolean {
    if (!granted) {
        Text("La app necesita el permiso de dispositivos cercanos para conectarse a la tablet. " +
            "Si el botón no hace nada, actívalo en Ajustes → Aplicaciones.")
        Button(onClick = actions.grant) { Text("Dar permiso") }
        return false
    }
    when (hid.status) {
        Status.OFF -> {
            Text("Bluetooth está apagado o el servicio no está listo.")
            Button(onClick = actions.enable) { Text("Activar Bluetooth") }
        }
        Status.UNSUPPORTED -> Text("Este celular no permite usarse como teclado Bluetooth, " +
            "u otra app ya está usando esa función. Cierra otras apps de teclado Bluetooth y vuelve a abrir esta.")
        Status.STARTING -> Text("Preparando el teclado…")
        Status.CONNECTING -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Conectando…", Modifier.weight(1f))
            TextButton(onClick = hid::cancelConnect) { Text("Cancelar") }
        }
        Status.READY -> Text("Listo para conectar.")
        Status.CONNECTED -> Text("✓ Conectado a ${hid.host?.name ?: "la tablet"}")
    }
    return hid.status == Status.READY
}

@SuppressLint("MissingPermission")
@Composable
private fun Connect(
    hid: HidController,
    granted: Boolean,
    devices: List<BluetoothDevice>,
    actions: SystemActions,
    onSettings: () -> Unit,
) = Page {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Teclado Bluetooth", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        TextButton(onClick = onSettings) { Text("Ajustes") }
    }
    val ready = ConnectionStatus(hid, granted, actions)
    if (granted && devices.isNotEmpty()) {
        Text("Ya emparejados", style = MaterialTheme.typography.titleMedium)
        devices.forEach { d ->
            OutlinedButton(
                onClick = { hid.connect(d) },
                enabled = ready,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(d.name ?: d.address) }
        }
    }
    if (granted) {
        Text("Conectar otro equipo", style = MaterialTheme.typography.titleMedium)
        Text("Pulsa «Hacer visible» y elige este celular en los ajustes de Bluetooth del otro equipo.")
        Button(onClick = actions.discoverable, enabled = ready) { Text("Hacer visible") }
    }
}

@Composable
private fun LayoutChoice(settings: Settings) = Column {
    Layout.entries.forEach { l ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                selected = l == settings.layout,
                role = Role.RadioButton,
                onClick = { settings.layout = l },
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = l == settings.layout, onClick = null)
            Text(l.title, Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
private fun SettingsScreen(
    settings: Settings,
    onVibration: (Boolean) -> Unit,
    onGuide: () -> Unit,
    onClose: () -> Unit,
) = Page {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Ajustes", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        TextButton(onClick = onClose) { Text("Listo") }
    }
    Text("Velocidad del cursor: ×${settings.speed}", style = MaterialTheme.typography.titleMedium)
    Slider(
        value = settings.speed.toFloat(),
        onValueChange = { settings.speed = Math.round(it) },
        valueRange = 1f..MAX_SPEED.toFloat(),
        steps = MAX_SPEED - 2,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Vibrar al teclear", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked = settings.vibration, onCheckedChange = onVibration)
    }
    Text("Distribución", style = MaterialTheme.typography.titleMedium)
    Text("Debe coincidir con la del teclado físico en los ajustes de la tablet. " +
        "Si al pulsar ñ sale «;», la tablet está en inglés.")
    LayoutChoice(settings)
    OutlinedButton(onClick = onGuide) { Text("Ver la guía") }
}

private const val GUIDE_STEPS = 4

@Composable
private fun Guide(hid: HidController, granted: Boolean, settings: Settings, actions: SystemActions) {
    var step by rememberSaveable { mutableIntStateOf(1) }
    val finish = { settings.showGuide = false }
    BackHandler { if (step > 1) step-- else finish() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Paso $step de $GUIDE_STEPS", Modifier.weight(1f))
            TextButton(onClick = finish) { Text("Omitir") }
        }
        Box(Modifier.weight(1f)) {
            // Cada paso empieza arriba, sin heredar el desplazamiento del anterior
            key(step) {
                Page {
                    when (step) {
                        1 -> {
                            GuideTitle("Tu celular, como teclado")
                            Text("Escribe y mueve el cursor de tu tablet desde este celular, por Bluetooth. " +
                                "En la tablet no hay que instalar nada.")
                            ConnectionStatus(hid, granted, actions)
                        }
                        2 -> {
                            GuideTitle("Conecta la tablet")
                            Text("1. Si ya estaban emparejados pero nunca los has usado con esta app, " +
                                "olvida el emparejamiento en los dos.\n" +
                                "2. Pulsa «Hacer visible».\n" +
                                "3. En la tablet, abre Ajustes → Bluetooth y elige este celular, sin cerrar esta app.")
                            val ready = ConnectionStatus(hid, granted, actions)
                            Button(onClick = actions.discoverable, enabled = ready) { Text("Hacer visible") }
                        }
                        3 -> {
                            GuideTitle("Elige el mismo idioma en los dos")
                            Text("Con el celular conectado, busca «Teclado físico» en los ajustes de la tablet " +
                                "y elige la misma distribución que aquí:")
                            LayoutChoice(settings)
                            val sample = if (settings.layout == Layout.US) "@ [ ] ?" else "ñ á ¿ @"
                            Text("Para comprobarlo, abre una nota en la tablet y pulsa el botón. " +
                                "Debe aparecer exactamente: $sample")
                            Button(
                                onClick = { hid.type(sample.flatMap { settings.layout.strokes(it).orEmpty() }) },
                                enabled = hid.status == Status.CONNECTED,
                            ) { Text("Escribir la prueba") }
                        }
                        else -> {
                            GuideTitle("Todo listo")
                            Text("• Un dedo mueve el cursor y un toque hace clic.\n" +
                                "• Dos dedos desplazan; un toque con dos es clic derecho.\n" +
                                "• Mantén pulsada una vocal para ponerle acento.\n" +
                                "• Ctrl, Alt y ⇧ se aplican a la tecla siguiente.\n" +
                                "• Deja la app en pantalla: Android corta la conexión en segundo plano. " +
                                "Al volver, se reconecta sola.")
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { step-- }, enabled = step > 1) { Text("Atrás") }
            Button(onClick = { if (step < GUIDE_STEPS) step++ else finish() }) {
                Text(if (step < GUIDE_STEPS) "Siguiente" else "Empezar")
            }
        }
    }
}

@Composable
private fun GuideTitle(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall)
