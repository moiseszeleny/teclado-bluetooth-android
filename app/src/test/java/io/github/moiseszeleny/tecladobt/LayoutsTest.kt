package io.github.moiseszeleny.tecladobt

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LayoutsTest {
    @Test fun lettersAndDigits() {
        for (l in Layout.entries) {
            assertEquals(listOf(Stroke(0x04)), l.strokes('a'))
            assertEquals(listOf(Stroke(0x1D, Mod.SHIFT)), l.strokes('Z'))
            assertEquals(listOf(Stroke(0x1E)), l.strokes('1'))
            assertEquals(listOf(Stroke(0x27)), l.strokes('0'))
        }
    }

    @Test fun everyAsciiCharacterIsTypeable() {
        for (l in Layout.entries) for (c in ' '..'~') assertNotNull("$l $c", l.strokes(c))
    }

    @Test fun spanishCharacters() {
        for (l in listOf(Layout.LATAM, Layout.SPAIN)) {
            for (c in "ñÑáéíóúÁÉÍÓÚüÜ¿¡") assertNotNull("$l $c", l.strokes(c))
            assertEquals(listOf(Stroke(0x33)), l.strokes('ñ'))
        }
        assertEquals(listOf(Stroke(0x2F), Stroke(0x04)), Layout.LATAM.strokes('á'))
        assertEquals(listOf(Stroke(0x34), Stroke(0x04)), Layout.SPAIN.strokes('á'))
        assertNull(Layout.US.strokes('ñ'))
        for (c in "~^`") assertEquals(Stroke(Usage.SPACE), Layout.LATAM.strokes(c)?.last())
    }

    @Test fun strokesAreUniquePerCharacter() {
        for (l in Layout.entries) {
            val seen = HashMap<List<Stroke>, Char>()
            for (c in ' '..'ÿ') l.strokes(c)?.let { s ->
                assertNull("$l: $c y ${seen[s]} comparten pulsación", seen.put(s, c))
            }
        }
    }

    @Test fun mouseReportIsClampedAndSigned() {
        assertArrayEquals(byteArrayOf(1, 127, -127, -1), HidReports.mouse(1, 500, -500, -1))
    }

    /** Recorre el descriptor: colecciones equilibradas y tamaños iguales a los informes. */
    @Test fun descriptorMatchesReports() {
        val d = HidReports.DESCRIPTOR.map { it.toInt() and 0xFF }
        val bits = HashMap<Int, Int>()
        var i = 0; var size = 0; var count = 0; var id = 0; var depth = 0
        while (i < d.size) {
            val n = d[i] and 3
            val v = if (n > 0) d[i + 1] else 0
            when (d[i] and 0xFC) {
                0x74 -> size = v
                0x94 -> count = v
                0x84 -> id = v
                0x80 -> bits.merge(id, size * count, Int::plus)
                0xA0 -> depth++
                0xC0 -> depth--
            }
            i += 1 + n
        }
        assertEquals(0, depth)
        assertEquals(HidReports.keyboard(0, 0).size * 8, bits[HidReports.KEYBOARD_ID])
        assertEquals(HidReports.mouse(0, 0, 0, 0).size * 8, bits[HidReports.MOUSE_ID])
    }
}
