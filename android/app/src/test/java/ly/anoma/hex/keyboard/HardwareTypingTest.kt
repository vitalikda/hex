package ly.anoma.hex.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.io.File
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.typingLayout
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.Suggestion
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Labs › Keyboard › Hardware keyboard: a physical keyboard's letters go through the word model as composing text, so
 * the strip offers the spelling's fix and space or a mark puts it in, Backspace takes back a correction (or a letter
 * still composing), and a password, terminal, email, URL or no-suggestion field keeps its keys exactly as they were. */
class HardwareTypingTest {
    /** An editor with a real composing region, as Android's InputConnection keeps one: [compose] replaces it whole,
     * [commit] and [finishComposing] end it, and every delete stays inside the text. */
    private class ComposingEditor(initial: String = "", cursor: Int = initial.length) : KeyboardTextTarget {
        val text = StringBuilder(initial)
        var cursorStart = cursor
        var cursorEnd = cursor
        var composingStart = -1
        var composingEnd = -1
        /** Each composing text set, in order. */
        val composed = ArrayList<String>()
        var finishes = 0
        override val connected = true

        override fun before(length: Int) = text.substring(0, cursorStart).takeLast(length)
        override fun after(length: Int) = text.substring(cursorEnd, minOf(text.length, cursorEnd + length))
        override fun selected() = if (cursorStart == cursorEnd) ""
            else text.substring(minOf(cursorStart, cursorEnd), maxOf(cursorStart, cursorEnd))
        override fun capsMode(mask: Int) = mask

        override fun commit(value: String): Boolean {
            val lo = if (composingStart >= 0) composingStart else minOf(cursorStart, cursorEnd)
            val hi = if (composingStart >= 0) composingEnd else maxOf(cursorStart, cursorEnd)
            text.replace(lo, hi, value)
            cursorStart = lo + value.length; cursorEnd = cursorStart
            clear()
            return true
        }

        override fun compose(value: String): Boolean {
            val lo = if (composingStart >= 0) composingStart else minOf(cursorStart, cursorEnd)
            val hi = if (composingStart >= 0) composingEnd else maxOf(cursorStart, cursorEnd)
            text.replace(lo, hi, value)
            composingStart = lo; composingEnd = lo + value.length
            cursorStart = composingEnd; cursorEnd = composingEnd
            composed.add(value)
            return true
        }

        override fun finishComposing() { finishes++; clear() }

        override fun deleteBefore(length: Int): Boolean {
            val lo = (cursorStart - length).coerceAtLeast(0)
            text.delete(lo, cursorStart)
            cursorStart = lo; cursorEnd = lo
            if (composingStart >= 0) if (composingStart >= lo) clear() else composingEnd = minOf(composingEnd, lo)
            return true
        }

        override fun deleteCodePointsBefore(count: Int): Boolean {
            var idx = cursorStart
            repeat(count) { if (idx > 0) idx = Character.offsetByCodePoints(text, idx, -1) }
            text.delete(idx, cursorStart)
            cursorStart = idx; cursorEnd = idx
            if (composingStart >= 0) if (composingStart >= idx) clear() else composingEnd = minOf(composingEnd, idx)
            return true
        }

        override fun beginBatch() {}
        override fun endBatch() {}
        override fun setSelection(start: Int, end: Int): Boolean {
            cursorStart = start.coerceIn(0, text.length); cursorEnd = end.coerceIn(0, text.length)
            return true
        }
        override fun performEditorAction(id: Int) = true
        override fun defaultEditorAction() = true
        override fun sendKey(code: Int) {}

        private fun clear() { composingStart = -1; composingEnd = -1 }
    }

    private class RecordingSurface : KeyboardSurface {
        var lastShown: List<Suggestion?> = emptyList()
        var page: KeyboardPage? = null
        override fun showPage(page: KeyboardPage) { this.page = page }
        override fun shown(slots: List<Suggestion?>) { lastShown = slots }
        override fun undoDictation(shown: Boolean) {}
    }

    private companion object {
        val model: TypingModel by lazy { TypingModel.file(File("src/main/assets/typing/en.hextm"), "en") }
    }

    private class Harness(inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                          initial: String = "", cursor: Int = initial.length, initialLayout: Spoken = Spoken.English,
                          private val failRussianModel: Boolean = false) {
        var layout = initialLayout
        val editor = ComposingEditor(initial, cursor)
        val surface = RecordingSurface()
        val preferences = TypingPreferences(MemoryTypingPreferences())
        var russianLoads = 0
        var swipeNotices = 0
        val engine = KeyboardEngine(
            target = editor,
            feedback = preferences,
            layoutLanguage = { layout },
            typingLanguage = { typingLayout(layout, DictationLanguage.English)?.layoutCode },
            loadDecoder = { code ->
                if (code == "ru") {
                    russianLoads++
                    if (failRussianModel) throw java.io.IOException("Missing test asset")
                }
                SpatialDecoder(if (code == "en") model else TypingModel.file(File("src/main/assets/typing/$code.hextm"), code))
            },
            swipeUnavailable = { swipeNotices++ },
            clock = { 1_000L },
            main = null,
        ).also {
            it.surface = surface
            val info = EditorInfo().apply {
                this.inputType = inputType
                initialSelStart = cursor
                initialSelEnd = cursor
            }
            it.startInput(info)
            it.configureTyping()
        }

        fun type(word: String) { for (c in word) assertTrue("$c", engine.hardwareLetter(c.toString())) }
    }

    @Test fun russianSwipeOffersAlternativesWithoutStartingTapTyping() {
        val h = Harness(inputType = InputType.TYPE_CLASS_TEXT, initial = "Привет", initialLayout = Spoken.Russian)
        assertFalse(h.preferences.russianSwipe)
        assertNull(h.engine.beginSwipe())
        assertEquals(1, h.swipeNotices)
        h.preferences.russianSwipe = true
        assertTrue(h.engine.swipes)
        assertEquals(0, h.russianLoads)
        val swipe = checkNotNull(h.engine.beginSwipe())
        assertEquals("привет", swipe.previous)
        h.engine.swipePreview(listOf("все"))
        assertTrue(h.surface.lastShown.any { it?.text == "все" })
        h.engine.endSwipe(listOf("все", "всё"))
        assertEquals("Привет все", h.editor.text.toString())
        h.engine.pickSuggestion("всё")
        assertEquals("Привет всё", h.editor.text.toString())
        h.engine.delete()
        assertEquals("Привет ", h.editor.text.toString())
        h.engine.pickSuggestion("всё")
        assertEquals("Привет всё", h.editor.text.toString())
        h.engine.type("ё")
        assertEquals("Привет всё ё", h.editor.text.toString())
        assertTrue(h.surface.lastShown.all { it == null })
        assertFalse(h.engine.hardwareTyping)
        assertEquals(1, h.russianLoads)
    }

    @Test fun russianSwipeHonorsProtectedFieldsAndRemembersModelFailure() {
        for (input in listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)) {
            val h = Harness(inputType = input, initialLayout = Spoken.Russian)
            h.preferences.russianSwipe = true
            assertNull(h.engine.beginSwipe())
            assertEquals(0, h.russianLoads)
            assertEquals(0, h.swipeNotices)
        }
        val h = Harness(initialLayout = Spoken.Russian, failRussianModel = true)
        h.preferences.russianSwipe = true
        h.preferences.swipe = false
        assertNull(h.engine.beginSwipe())
        assertEquals(0, h.russianLoads)
        h.preferences.swipe = true
        repeat(2) { assertNull(h.engine.beginSwipe()) }
        assertEquals(1, h.russianLoads)
        assertEquals(1, h.swipeNotices)
        h.engine.type("я")
        assertEquals("я", h.editor.text.toString())
    }

    @Test fun russianSwipeCannotCommitAcrossLayoutOrEditorChanges() {
        val h = Harness(initialLayout = Spoken.Russian)
        h.preferences.russianSwipe = true
        val swipe = checkNotNull(h.engine.beginSwipe())
        h.layout = Spoken.English
        h.engine.layoutChanged()
        assertFalse(h.engine.swipeCurrent(swipe))
        h.engine.endSwipe(listOf("привет"))
        assertEquals("", h.editor.text.toString())

        h.layout = Spoken.Russian
        h.engine.layoutChanged()
        val next = checkNotNull(h.engine.beginSwipe())
        h.engine.startInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        assertFalse(h.engine.swipeCurrent(next))
        h.engine.endSwipe(listOf("привет"))
        assertEquals("", h.editor.text.toString())
        assertNotNull(h.engine.beginSwipe())
    }

    @Test fun russianSwipeIgnoresAnEditorEchoButStopsAtACursorMove() {
        val h = Harness(initial = "Твои\u0306", initialLayout = Spoken.Russian)
        h.preferences.russianSwipe = true
        val swipe = checkNotNull(h.engine.beginSwipe())
        assertEquals("твой", swipe.previous)
        h.engine.updateSelection(0, 0, h.editor.cursorStart, h.editor.cursorEnd)
        assertTrue(h.engine.swipeCurrent(swipe))
        h.editor.setSelection(0, 0)
        h.engine.updateSelection(5, 5, 0, 0)
        assertFalse(h.engine.swipeCurrent(swipe))
        h.engine.endSwipe(listOf("друг"))
        assertEquals("Твои\u0306", h.editor.text.toString())
    }

    @Test fun switchingLayoutFinishesTheOldWordAndUpdatesKeysAndModel() {
        val h = Harness()
        h.type("woudl")
        assertTrue(h.surface.lastShown.any { it?.text == "would" })

        h.layout = Spoken.Russian
        h.engine.layoutChanged()
        assertEquals("woudl", h.editor.text.toString())
        assertEquals(-1, h.editor.composingStart)
        assertEquals(Spoken.Russian, h.surface.page?.language)
        assertTrue(h.surface.page?.lines?.first()?.contains('й') == true)
        assertFalse(h.engine.hardwareTyping)
        assertTrue(h.surface.lastShown.all { it == null })

        h.engine.type("я")
        h.engine.space()
        assertEquals("woudlя ", h.editor.text.toString())
        h.layout = Spoken.German
        h.engine.layoutChanged()
        assertEquals(Spoken.German, h.surface.page?.language)
        assertTrue(h.surface.page?.lines?.first()?.contains('z') == true)
        assertTrue(h.engine.hardwareTyping)
        h.type("hallo")
        assertTrue(h.surface.lastShown.any { it?.text.equals("hallo", ignoreCase = true) })
    }

    @Test fun aWordTypedOnTheKeysIsComposingAndSpacePutsItsFixIn() {
        val h = Harness()
        h.type("woudl")
        // Each letter replaced the composing region whole: "w", "wo", "wou", …
        assertEquals(listOf("w", "wo", "wou", "woud", "woudl"), h.editor.composed)
        assertEquals(0, h.editor.composingStart)
        assertEquals(5, h.editor.composingEnd)
        // The strip offers what space will put in.
        assertTrue(h.surface.lastShown.any { it?.text == "would" })
        h.engine.space()
        assertEquals("would ", h.editor.text.toString())
        assertEquals(-1, h.editor.composingStart)
        // The next word starts afresh, and is corrected on its own.
        h.type("becuase")
        h.engine.space()
        assertEquals("would because ", h.editor.text.toString())
    }

    @Test fun aMarkEndsTheWordWithItsFixToo() {
        val h = Harness()
        h.type("woudl")
        h.engine.type(",")
        assertEquals("would,", h.editor.text.toString())
        assertEquals(-1, h.editor.composingStart)
    }

    @Test fun backspaceRightAfterAFixBringsBackWhatWasTyped() {
        val h = Harness()
        h.type("woudl")
        h.engine.space()
        assertEquals("would ", h.editor.text.toString())
        h.engine.hardwareBackspace()
        assertEquals("woudl", h.editor.text.toString())
        // What was typed is offered as typed, as the keys' own Delete does.
        assertTrue(h.surface.lastShown.any { it?.text == "woudl" })
    }

    @Test fun backspaceTakesBackALetterWhileTheWordIsComposing() {
        val h = Harness()
        h.type("hel")
        h.engine.hardwareBackspace()
        assertEquals("he", h.editor.text.toString())
        assertEquals("he", h.editor.composed.last())
        assertEquals(0, h.editor.composingStart)
        h.engine.hardwareBackspace()
        h.engine.hardwareBackspace()
        assertEquals("", h.editor.text.toString())
        assertEquals(-1, h.editor.composingStart)
    }

    @Test fun knownWordsAreLeftExactlyAsTyped() {
        val h = Harness()
        h.type("hello")
        h.engine.space()
        assertEquals("hello ", h.editor.text.toString())
    }

    @Test fun enterFinishesTheWordAsTypedAndTheAppTakesTheKey() {
        val h = Harness()
        h.type("woudl")
        h.engine.hardwareFinish()
        assertEquals("woudl", h.editor.text.toString())
        assertEquals(-1, h.editor.composingStart)
        // The next space belongs to the app's line, not a correction of the finished word.
        h.engine.space()
        assertEquals("woudl ", h.editor.text.toString())
    }

    @Test fun aLetterInsideAWordHexDidNotStartIsTheApps() {
        val h = Harness(initial = "hell", cursor = 4)
        assertFalse(h.engine.hardwareLetter("o"))
        assertEquals("hell", h.editor.text.toString())
        assertTrue(h.editor.composed.isEmpty())
    }

    @Test fun digitsEndTheWordAsTyped() {
        val h = Harness()
        h.type("woudl")
        h.engine.type("1")
        assertEquals("woudl1", h.editor.text.toString())
    }

    @Test fun fieldsHexMustNotCorrectKeepTheirKeys() {
        val fields = listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_FILTER,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE,
            InputType.TYPE_NULL,
            InputType.TYPE_CLASS_NUMBER,
        )
        for (inputType in fields) {
            val h = Harness(inputType)
            assertFalse("inputType $inputType", h.engine.hardwareTyping)
            assertFalse("inputType $inputType", h.engine.hardwareLetter("a"))
            assertEquals("inputType $inputType", "", h.editor.text.toString())
        }
        // The same field with no flags does read words and corrections.
        assertTrue(Harness().engine.hardwareTyping)
    }
}
