package ly.anoma.hex.keyboard

import ly.anoma.hex.speech.Spoken
import org.junit.Assert.assertEquals
import org.junit.Test

class RussianHoldSymbolsTest {
    private fun page(numberRow: Boolean = false, swift: Boolean = false) =
        KeyboardPage(Spoken.Russian, symbols = false, more = false, shifted = false, locked = false,
            enter = EnterKey(null, 0), numberRow = numberRow, currency = '€', swiftKey = swift)

    private fun holds(key: Char, page: KeyboardPage, symbolsOnLetters: Boolean = true): List<String> {
        val lower = key.lowercaseChar()
        val row = page.lines.indexOfFirst { lower in it }
        val column = page.lines[row].indexOf(lower)
        return LetterFeedback.holds(key, page.letterLayout, page.hint(row, column), symbolsOnLetters,
            topRow = row == 0, currency = page.currency, swiftKey = page.swiftKey)
    }

    @Test fun commonSymbolsAreAvailableInBothStyles() {
        assertEquals(listOf("@"), holds('Ф', page()))
        assertEquals(listOf("#"), holds('ы', page()))
        assertEquals(listOf("\""), holds('ч', page()))
        assertEquals(listOf("\""), holds('с', page(swift = true), symbolsOnLetters = false))
        assertEquals(listOf("?"), holds('б', page()))
        assertEquals(listOf("?"), holds('б', page(swift = true)))
        assertEquals(listOf("№"), holds('х', page()))
        assertEquals(listOf("«"), holds('ж', page()))
        assertEquals(listOf("»"), holds('э', page()))
        assertEquals(listOf("€"), holds('в', page()))
        assertEquals(listOf("€"), holds('ч', page(swift = true)))
        assertEquals(emptyList<String>(), holds('ф', page(), symbolsOnLetters = false))
    }

    @Test fun digitAndRussianLetterVariantsStayAccessible() {
        assertEquals(listOf("5", "Е", "Ё"), holds('Е', page(swift = true)))
        assertEquals(listOf("%"), holds('й', page(numberRow = true)))
        assertEquals(listOf("е", "ё", "["), holds('е', page(numberRow = true)))
        assertEquals(listOf("е", "ё", "["), holds('е', page(numberRow = true, swift = true)))
        assertEquals(listOf("ь", "ъ"), holds('ь', page(swift = true)))
        assertEquals(listOf("Ь", "Ъ"), holds('Ь', page()))
    }
}
