package io.github.moiseszeleny.tecladobt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSyncTest {
    private val latam = Layout.LATAM

    /** Reproduce en una "tablet" simulada los cambios sucesivos del cuadro de texto. */
    private fun tablet(vararg states: String): String {
        var synced = ""
        val screen = StringBuilder()
        for (s in states) {
            val clean = TextSync.clean(s, latam).text
            val edit = TextSync.diff(synced, clean)
            screen.setLength(screen.length - edit.backspaces)
            screen.append(edit.insert)
            synced = clean
        }
        return screen.toString()
    }

    @Test fun typingSendsOnlyTheNewLetter() =
        assertEquals(TextSync.Edit(0, "a"), TextSync.diff("hol", "hola"))

    @Test fun autocorrectionRewritesFromTheFirstDifference() {
        assertEquals(TextSync.Edit(3, "ola"), TextSync.diff("hila", "hola"))
        assertEquals("¿Cómo estás?", tablet("¿", "¿Cimo", "¿Cómo ", "¿Cómo estas", "¿Cómo estás?"))
    }

    @Test fun editingInTheMiddleKeepsTheTabletEqual() =
        assertEquals("uno y dos", tablet("uno dos", "uno y dos"))

    @Test fun emojiIsSkippedAndDeletingItErasesNothing() {
        val clean = TextSync.clean("hola 😀", latam)
        assertEquals("hola ", clean.text)
        assertTrue(clean.dropped)
        assertEquals("hola ", tablet("hola ", "hola 😀", "hola "))
    }

    @Test fun typographicCharactersAreReplaced() {
        val clean = TextSync.clean("“a”… –", latam)
        assertEquals("\"a\"... -", clean.text)
        assertFalse(clean.dropped)
    }

    @Test fun decomposedAccentsAreComposed() =
        assertEquals("á", TextSync.clean("a\u0301", latam).text)

    @Test fun strokesDeleteFirstThenTypeAndNewlineIsEnter() = assertEquals(
        listOf(Stroke(Usage.BACKSPACE), Stroke(0x04), Stroke(Usage.ENTER)),
        TextSync.strokes(TextSync.Edit(1, "a\n"), latam),
    )
}
