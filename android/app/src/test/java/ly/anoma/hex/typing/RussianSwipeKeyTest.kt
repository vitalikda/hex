package ly.anoma.hex.typing

import org.junit.Assert.assertEquals
import org.junit.Test

class RussianSwipeKeyTest {
    @Test fun hiddenLettersShareKeysButShortIStaysDistinct() {
        assertEquals('е', russianSwipeKey('ё'))
        assertEquals('ь', russianSwipeKey('ъ'))
        assertEquals('й', russianSwipeKey('Й'))
        assertEquals('и', russianSwipeKey('и'))
    }
}
