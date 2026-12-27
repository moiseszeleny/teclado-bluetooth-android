package io.github.moiseszeleny.tecladobt

import java.text.Normalizer

/**
 * Lleva a la tablet lo que cambia en un cuadro de texto del celular. La tablet solo recibe
 * teclas, así que una corrección se hace borrando desde el final y volviendo a escribir.
 */
object TextSync {
    /** [text] contiene solo caracteres que la distribución puede escribir; [dropped] avisa si faltó alguno. */
    data class Clean(val text: String, val dropped: Boolean)

    data class Edit(val backspaces: Int, val insert: String)

    private val REPLACEMENTS = mapOf(
        '“' to "\"", '”' to "\"", '‘' to "'", '’' to "'", '–' to "-", '—' to "-",
        '…' to "...", '\u00A0' to " ", '\u202F' to " ", '\t' to " ",
    )

    fun clean(raw: String, layout: Layout): Clean {
        var dropped = false
        val text = buildString {
            for (c in Normalizer.normalize(raw, Normalizer.Form.NFC)) {
                if (c == '\n' || layout.strokes(c) != null) {
                    append(c)
                } else {
                    REPLACEMENTS[c]?.let { append(it) } ?: run { dropped = true }
                }
            }
        }
        return Clean(text, dropped)
    }

    fun diff(old: String, new: String): Edit {
        val keep = old.commonPrefixWith(new).length
        return Edit(old.length - keep, new.substring(keep))
    }

    fun strokes(edit: Edit, layout: Layout): List<Stroke> =
        List(edit.backspaces) { Stroke(Usage.BACKSPACE) } + edit.insert.flatMap {
            if (it == '\n') listOf(Stroke(Usage.ENTER)) else layout.strokes(it).orEmpty()
        }
}
