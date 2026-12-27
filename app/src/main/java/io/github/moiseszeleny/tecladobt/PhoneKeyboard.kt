package io.github.moiseszeleny.tecladobt

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

// Con el cuadro vacío, el teclado no avisa al pulsar borrar. Este espacio inicial da algo que borrar.
private const val SENTINEL = " "

private fun field(content: String) =
    TextFieldValue(SENTINEL + content, TextRange(SENTINEL.length + content.length))

/** Escribe con el teclado habitual del celular y reproduce cada cambio en la tablet. */
@Composable
fun PhoneKeyboard(hid: HidController, layout: Layout, modifier: Modifier) {
    var value by remember { mutableStateOf(field("")) }
    var synced by remember { mutableStateOf("") } // lo que la tablet ya tiene de este cuadro
    var mods by remember { mutableIntStateOf(0) }
    var dropped by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun restart() {
        synced = ""
        value = field("")
    }

    fun onChange(new: TextFieldValue) {
        if (new.text.isEmpty() && synced.isEmpty()) {
            hid.type(listOf(Stroke(Usage.BACKSPACE)), mods)
            mods = 0
            restart()
            return
        }
        val hasSentinel = new.text.startsWith(SENTINEL)
        val content = new.text.removePrefix(SENTINEL)
        val clean = TextSync.clean(content, layout)
        val edit = TextSync.diff(synced, clean.text)
        dropped = clean.dropped
        if (mods != 0 && edit.insert.isNotEmpty()) {
            // Atajo: en minúscula, porque la mayúscula automática añadiría un Shift no pedido
            val key = TextSync.Edit(0, edit.insert.take(1).lowercase())
            hid.type(TextSync.strokes(key, layout), mods)
            mods = 0
            restart()
            return
        }
        val strokes = TextSync.strokes(edit, layout)
        if (strokes.isNotEmpty()) hid.type(strokes)
        if ('\n' in clean.text) {
            restart() // tras Enter la tablet pudo enviar el mensaje o cambiar de campo
        } else {
            synced = clean.text
            value = if (hasSentinel) new else field(content)
        }
    }

    // Tras un clic o una flecha, corregir lo anterior borraría en el lugar equivocado
    LaunchedEffect(hid.caretMoves) { restart() }
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }

    Column(modifier) {
        ControlRow(hid, mods, { mods = it }, Modifier.fillMaxWidth().height(44.dp), shift = true)
        if (dropped) {
            Text(
                "Los emojis y algunos símbolos no se pueden enviar",
                Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = ::onChange,
            modifier = Modifier.fillMaxWidth().padding(2.dp).focusRequester(focus),
            maxLines = 2,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}
