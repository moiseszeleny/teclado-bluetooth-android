package io.github.moiseszeleny.tecladobt

/** Una pulsación: código HID de la tecla más los modificadores. */
data class Stroke(val usage: Int, val mods: Int = 0)

object Mod {
    const val CTRL = 0x01
    const val SHIFT = 0x02
    const val ALT = 0x04
    const val ALTGR = 0x40
}

object Usage {
    const val ENTER = 0x28
    const val ESC = 0x29
    const val BACKSPACE = 0x2A
    const val TAB = 0x2B
    const val SPACE = 0x2C
    const val HOME = 0x4A
    const val DELETE = 0x4C
    const val END = 0x4D
    const val RIGHT = 0x4F
    const val LEFT = 0x50
    const val DOWN = 0x51
    const val UP = 0x52
}

/**
 * Un teclado HID envía posiciones de teclas, no caracteres: la tablet las traduce
 * según su distribución de teclado físico. La elegida aquí debe ser la misma.
 */
enum class Layout(val title: String, private val table: Map<Char, List<Stroke>>) {
    LATAM("Español (Latinoamérica)", latam()),
    SPAIN("Español (España)", spain()),
    US("Inglés (EE. UU.)", us());

    /** Pulsaciones que producen [c], o null si esta distribución no lo tiene. */
    fun strokes(c: Char): List<Stroke>? = table[c]
}

private class Builder {
    val map = HashMap<Char, List<Stroke>>()

    init {
        for (i in 0 until 26) {
            map['a' + i] = listOf(Stroke(0x04 + i))
            map['A' + i] = listOf(Stroke(0x04 + i, Mod.SHIFT))
        }
        for (i in 1..9) map['0' + i] = listOf(Stroke(0x1D + i))
        map['0'] = listOf(Stroke(0x27))
        map[' '] = listOf(Stroke(Usage.SPACE))
    }

    /** Asigna los caracteres base, Shift y AltGr de una tecla; un espacio significa "ninguno". */
    fun key(usage: Int, chars: String) {
        val mods = intArrayOf(0, Mod.SHIFT, Mod.ALTGR)
        chars.forEachIndexed { i, c -> if (c != ' ') map[c] = listOf(Stroke(usage, mods[i])) }
    }

    /** Fila de símbolos con Shift sobre 1..9 y 0. */
    fun digits(shifted: String) = shifted.forEachIndexed { i, c -> key(0x1E + i, " $c") }

    /** Compone letras acentuadas con una tecla muerta. */
    fun dead(accent: Stroke, plain: String, accented: String) =
        plain.forEachIndexed { i, c -> map[accented[i]] = listOf(accent) + map.getValue(c) }
}

private fun latam() = Builder().apply {
    digits("!\"#$%&/()=")
    key(0x35, "|°¬")
    key(0x14, "  @") // AltGr+Q
    key(0x2D, "'?\\")
    key(0x2E, "¿¡")
    key(0x30, "+*")
    key(0x33, "ñÑ")
    key(0x34, "{[")
    key(0x31, "}]")
    // Con AltGr son teclas muertas en Android: el espacio evita que se combinen con lo siguiente
    map['~'] = listOf(Stroke(0x30, Mod.ALTGR), Stroke(Usage.SPACE))
    map['^'] = listOf(Stroke(0x34, Mod.ALTGR), Stroke(Usage.SPACE))
    map['`'] = listOf(Stroke(0x31, Mod.ALTGR), Stroke(Usage.SPACE))
    key(0x64, "<>")
    key(0x36, ",;")
    key(0x37, ".:")
    key(0x38, "-_")
    dead(Stroke(0x2F), "aeiouAEIOU", "áéíóúÁÉÍÓÚ")
    dead(Stroke(0x2F, Mod.SHIFT), "uU", "üÜ")
}.map

private fun spain() = Builder().apply {
    digits("!\"·$%&/()=")
    key(0x35, "ºª\\")
    key(0x1E, "  |")
    key(0x1F, "  @")
    key(0x20, "  #")
    key(0x21, "  ~")
    key(0x22, "  €")
    key(0x23, "  ¬")
    key(0x2D, "'?")
    key(0x2E, "¡¿")
    key(0x2F, "  [")
    key(0x30, "+*]")
    key(0x33, "ñÑ")
    key(0x34, "  {")
    key(0x31, "çÇ}")
    key(0x64, "<>")
    key(0x36, ",;")
    key(0x37, ".:")
    key(0x38, "-_")
    // ` y ^ son teclas muertas: con un espacio detrás producen el símbolo suelto
    map['`'] = listOf(Stroke(0x2F), Stroke(Usage.SPACE))
    map['^'] = listOf(Stroke(0x2F, Mod.SHIFT), Stroke(Usage.SPACE))
    dead(Stroke(0x34), "aeiouAEIOU", "áéíóúÁÉÍÓÚ")
    dead(Stroke(0x34, Mod.SHIFT), "uU", "üÜ")
}.map

private fun us() = Builder().apply {
    digits("!@#$%^&*()")
    key(0x35, "`~")
    key(0x2D, "-_")
    key(0x2E, "=+")
    key(0x2F, "[{")
    key(0x30, "]}")
    key(0x31, "\\|")
    key(0x33, ";:")
    key(0x34, "'\"")
    key(0x36, ",<")
    key(0x37, ".>")
    key(0x38, "/?")
}.map
