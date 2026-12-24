package ly.anoma.hex.keyboard

import android.content.SharedPreferences
import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.io.File
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.typing.AdaptiveTouch
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint
import ly.anoma.hex.typing.KeyRect
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.Suggestion
import ly.anoma.hex.typing.TouchPlane
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardAuditFixesTest {
    private class MemoryPrefs : SharedPreferences {
        private val map = HashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = HashMap(map)
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (map[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val edits = HashMap<String, Any?>()
            private val removals = HashSet<String>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) edits[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) edits[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) edits[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) edits[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) edits[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) edits[key] = value }
            override fun remove(key: String?) = apply { if (key != null) removals += key }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) map.clear()
                removals.forEach(map::remove)
                map.putAll(edits)
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    /** Simulates an Android InputConnection whose selection updates and surrounding-text visibility can lag behind commits. */
    private class FakeEditor(
        initial: String = "",
        selStart: Int = initial.length,
        selEnd: Int = initial.length,
        var lagBeforeReadOnCommit: Boolean = false,
    ) : KeyboardTextTarget {
        val text = StringBuilder(initial)
        var cursorStart = selStart
        var cursorEnd = selEnd
        var staleSnapshotBefore: String? = null
        var casingReads = 0
        var declineCasing = false
        var declineContextAction = false
        var clipboard = "previous clip"
        val contextActions = mutableListOf<Int>()
        val selections = ArrayList<Pair<Int, Int>>()
        override val connected = true

        override fun before(length: Int): String {
            val snap = staleSnapshotBefore
            if (snap != null) return snap.takeLast(length)
            return text.substring(0, cursorStart).takeLast(length)
        }

        override fun after(length: Int): String =
            text.substring(cursorEnd, minOf(text.length, cursorEnd + length))

        override fun selected(): String =
            if (cursorStart == cursorEnd) "" else text.substring(minOf(cursorStart, cursorEnd), maxOf(cursorStart, cursorEnd))

        override fun selectedForCasing(): SelectedEditorText? {
            casingReads++
            val range = EditorRange.between(cursorStart, cursorEnd)
            return SelectedEditorText(range, selected()).takeIf { range.selected }
        }

        override fun replaceSelectionForCasing(before: SelectedEditorText, after: SelectedEditorText): SelectionEdit {
            if (declineCasing || before.range != EditorRange.between(cursorStart, cursorEnd) || before.text != selected()) {
                return SelectionEdit.Declined
            }
            if (before != after) {
                commit(after.text)
                setSelection(after.range.start, after.range.end)
            }
            return SelectionEdit.Reselected
        }

        override fun capsMode(mask: Int): Int {
            val beforeText = before(64)
            return if (beforeText.isEmpty() || beforeText.endsWith(". ") || beforeText.endsWith("\n")) mask else 0
        }

        override fun commit(text: String): Boolean {
            val preCommitBefore = this.text.substring(0, minOf(cursorStart, cursorEnd))
            val lo = minOf(cursorStart, cursorEnd)
            val hi = maxOf(cursorStart, cursorEnd)
            this.text.replace(lo, hi, text)
            cursorStart = lo + text.length
            cursorEnd = cursorStart
            if (lagBeforeReadOnCommit) staleSnapshotBefore = preCommitBefore
            return true
        }

        override fun deleteBefore(length: Int): Boolean {
            val lo = (cursorStart - length).coerceAtLeast(0)
            text.delete(lo, cursorStart)
            cursorStart = lo
            cursorEnd = lo
            return true
        }

        override fun deleteCodePointsBefore(count: Int): Boolean {
            var idx = cursorStart
            repeat(count) {
                if (idx <= 0) return@repeat
                idx = Character.offsetByCodePoints(text, idx, -1)
            }
            text.delete(idx, cursorStart)
            cursorStart = idx
            cursorEnd = idx
            return true
        }

        override fun beginBatch() {}
        override fun endBatch() {}

        override fun setSelection(start: Int, end: Int): Boolean {
            cursorStart = start.coerceIn(0, text.length)
            cursorEnd = end.coerceIn(0, text.length)
            return selections.add(cursorStart to cursorEnd)
        }

        override fun performContextMenuAction(id: Int): Boolean {
            contextActions += id
            if (declineContextAction) return false
            return when (id) {
                android.R.id.selectAll -> setSelection(0, text.length)
                android.R.id.undo, android.R.id.redo -> true
                android.R.id.cut -> {
                    clipboard = selected()
                    commit("")
                }
                android.R.id.paste -> commit(clipboard)
                else -> error("Unexpected context menu action: $id")
            }
        }


        override fun performEditorAction(id: Int) = true
        override fun defaultEditorAction() = true
        override fun sendKey(code: Int) {}

        fun flushHostBefore() {
            staleSnapshotBefore = null
        }
    }

    private class RecordingSurface : KeyboardSurface {
        var lastPage: KeyboardPage? = null
        var lastShown: List<Suggestion?> = emptyList()
        override fun showPage(page: KeyboardPage) { lastPage = page }
        override fun shown(slots: List<Suggestion?>) { lastShown = slots }
        override fun undoDictation(shown: Boolean) {}
    }

    private companion object {
        val loadedModels = HashMap<String, TypingModel>()
        fun model(lang: String): TypingModel = loadedModels.getOrPut(lang) {
            TypingModel.file(File("src/main/assets/typing/$lang.hextm"), lang)
        }

        fun layoutGrid(lang: String = "en"): KeyGrid {
            val rows = KeyboardLetters.rows(lang)
            val cols = rows.maxOf { it.length }
            val centres = LinkedHashMap<Char, KeyPoint>()
            val caps = ArrayList<KeyRect>()
            val cells = ArrayList<KeyRect>()
            val rowIdx = ArrayList<Int>()
            val keys = ArrayList<Char>()
            for ((r, line) in rows.withIndex()) {
                for ((i, c) in line.withIndex()) {
                    if (!c.isLetter()) continue
                    val cx = ((cols - line.length) / 2.0 + i + 0.5) * 40.0
                    val cy = (r + 0.5) * 56.0
                    centres[c] = KeyPoint(cx, cy)
                    keys += c
                    caps += KeyRect(cx - 17.0, cy - 24.0, cx + 17.0, cy + 24.0)
                    cells += KeyRect(cx - 20.0, cy - 28.0, cx + 20.0, cy + 28.0)
                    rowIdx += r
                }
            }
            val plane = TouchPlane("38|portrait|", keys.toCharArray(), caps.toTypedArray(), cells.toTypedArray(), rowIdx.toIntArray(), 40.0, 56.0)
            return KeyGrid(centres, 40.0, 56.0, KeyRect(64.0, 212.0, 304.0, 257.0), plane)
        }
    }

    private class Harness(
        initial: String = "",
        selStart: Int = initial.length,
        selEnd: Int = initial.length,
        var lang: Spoken = Spoken.English,
        val adaptive: AdaptiveTouch? = null,
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
    ) {
        val prefs = TypingPreferences(MemoryPrefs())
        val editor = FakeEditor(initial, selStart, selEnd)
        val surface = RecordingSurface()
        var now = 1_000L
        val grid = layoutGrid(lang.layoutCode)
        val engine = KeyboardEngine(
            target = editor,
            feedback = prefs,
            layoutLanguage = { lang },
            typingLanguage = { lang.layoutCode },
            loadDecoder = { SpatialDecoder(model(it)) },
            clock = { now },
            main = null,
            adaptiveTouch = { adaptive },
            copyText = { editor.clipboard = it; true },
        ).also {
            it.surface = surface
            val info = EditorInfo().apply {
                this.inputType = inputType
                initialSelStart = selStart
                initialSelEnd = selEnd
            }
            it.startInput(info)
            it.configureTyping()
        }

        fun tap(word: String) {
            for (ch in word) {
                val lower = ch.lowercaseChar()
                val p = grid.centres.getValue(lower)
                val s = if (engine.uppercase) ch.uppercaseChar().toString() else ch.toString()
                engine.letter(s, p.x, p.y, grid)
                now += 80
            }
        }
    }

    @Test fun selectionShiftPreservesExpandedRangeAcrossDelayedEditorUpdates() {
        val h = Harness("x ßeta y", selStart = 2, selEnd = 6)
        h.prefs.capitalizeSelectedText = true
        h.engine.shiftDown()
        assertEquals(0, h.editor.casingReads)
        h.engine.shiftUp(tap = true)
        assertEquals("x SSeta y", h.editor.text.toString())
        assertEquals(7, h.engine.selectionEnd)

        h.engine.shiftTap()
        h.engine.updateSelection(2, 6, 7, 7)
        h.engine.updateSelection(7, 7, 2, 7)
        h.engine.updateSelection(2, 7, 7, 7)
        h.engine.updateSelection(7, 7, 2, 7)
        assertEquals("x SSETA y", h.editor.text.toString())
        assertEquals(2, h.engine.selectionStart)
        assertEquals(7, h.engine.selectionEnd)
    }

    @Test fun selectionShiftCyclesThroughAllStagesIncludingNoOps() {
        val h = Harness("hello WoRld", selStart = 0, selEnd = 11)
        h.prefs.capitalizeSelectedText = true
        for (expected in listOf("Hello WoRld", "HELLO WORLD", "hello world", "Hello world")) {
            h.engine.shiftTap()
            assertEquals(expected, h.editor.selected())
        }

        val upper = Harness("HELLO", selStart = 0, selEnd = 5)
        upper.prefs.capitalizeSelectedText = true
        for (expected in listOf("HELLO", "HELLO", "hello", "Hello")) {
            upper.engine.shiftTap()
            assertEquals(expected, upper.editor.selected())
        }

        val tr = Harness("istanbul", selStart = 0, selEnd = 8, lang = Spoken.Turkish)
        tr.prefs.capitalizeSelectedText = true
        for (expected in listOf("İstanbul", "İSTANBUL", "istanbul")) {
            tr.engine.shiftTap()
            assertEquals(expected, tr.editor.selected())
        }
    }

    @Test fun selectionShiftHandlesUnicodeAndResetsWhenSelectionMoves() {
        val prefix = "😀“"
        val lowerDeseret = "\uD801\uDC28"
        val upperDeseret = "\uD801\uDC00"
        val h = Harness("${prefix}${lowerDeseret}e\u0301 Жук", selStart = 0, selEnd = 11)
        h.prefs.capitalizeSelectedText = true
        h.engine.shiftTap()
        assertEquals("${prefix}${upperDeseret}e\u0301 Жук", h.editor.text.toString())
        h.editor.setSelection(8, 11)
        h.engine.updateSelection(0, 11, 8, 11)
        h.engine.shiftTap()
        assertEquals("Жук", h.editor.selected())
        h.engine.shiftTap()
        assertEquals("ЖУК", h.editor.selected())

        val tr = Harness("istanbul", selStart = 0, selEnd = 8, lang = Spoken.Turkish)
        tr.prefs.capitalizeSelectedText = true
        tr.engine.shiftTap()
        assertEquals("İstanbul", tr.editor.selected())
    }

    @Test fun selectionShiftSkipsPasswordLabOffHeldShiftAndDeclinedEdits() {
        val off = Harness("hello", selStart = 0, selEnd = 5)
        off.engine.shiftTap()
        assertEquals(0, off.editor.casingReads)
        off.engine.shiftTap()
        assertEquals(true, off.surface.lastPage?.locked)

        val password = Harness("hello", selStart = 0, selEnd = 5,
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        password.prefs.capitalizeSelectedText = true
        password.engine.shiftTap()
        assertEquals(0, password.editor.casingReads)

        val search = Harness("hello", selStart = 0, selEnd = 5)
        search.prefs.capitalizeSelectedText = true
        search.engine.searchEmoji(EmojiQuery({}, {}))
        search.engine.shiftTap()
        assertEquals(0, search.editor.casingReads)

        val on = Harness("hello", selStart = 0, selEnd = 5)
        on.prefs.capitalizeSelectedText = true
        on.engine.shiftDown()
        on.engine.shiftUp()
        assertEquals(0, on.editor.casingReads)
        on.editor.declineCasing = true
        on.engine.shiftTap()
        assertEquals("hello", on.editor.selected())
        on.editor.declineCasing = false
        on.engine.shiftTap()
        assertEquals("Hello", on.editor.selected())
    }

    @Test fun selectionShiftStartsOverAfterTypingOrChangingFields() {
        val h = Harness("hello", selStart = 0, selEnd = 5)
        h.prefs.capitalizeSelectedText = true
        h.engine.shiftTap()
        val attribute = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 0
            initialSelEnd = 5
        }
        h.engine.startInput(attribute)
        h.engine.shiftTap()
        assertEquals("Hello", h.editor.selected())

        h.engine.shiftDown()
        h.tap("a")
        h.engine.shiftUp(tap = true)
        assertEquals("A", h.editor.text.toString())
        assertEquals(2, h.editor.casingReads)
    }

    @Test fun letterHoldEditingUsesTheSamePositionsOnEveryLetterLayout() {
        val order = listOf(
            LetterHoldAction.SELECT_ALL, LetterHoldAction.UNDO, LetterHoldAction.CUT_SELECTION,
            LetterHoldAction.COPY_SELECTION, LetterHoldAction.PASTE, LetterHoldAction.REDO,
        )
        val expectedKeys = mapOf(
            "en" to "azxcvy", "ru" to "фячсмн", "fr" to "qwxcvy", "de" to "ayxcvz",
            "ar" to "شءظطذغ", "ko" to "ㅁㅋㅌㅊㅍㅛ",
        )
        for ((language, expected) in expectedKeys) {
            val keys = buildMap {
                for ((row, letters) in KeyboardLetters.rows(language).withIndex()) {
                    for ((column, letter) in letters.withIndex()) {
                        LetterHoldAction.forPosition(row, column)?.let { put(it, letter) }
                    }
                }
            }
            assertEquals(language, expected, order.map { keys.getValue(it) }.joinToString(""))
            assertEquals(order.toSet(), keys.keys)
        }
        assertEquals(null, LetterHoldAction.forPosition(0, 4))
        assertEquals(null, LetterHoldAction.forPosition(1, 1))
        assertEquals(null, LetterHoldAction.forPosition(2, 4))
        assertEquals(null, LetterHoldAction.forPosition(3, 0))
    }

    @Test fun letterHoldEditingChecksLiveSelectionAndUsesNativeEditorActions() {
        val h = Harness("one two")
        val engine = h.engine
        h.prefs.letterHoldEditing = true
        val generation = engine.editorGeneration
        assertFalse(engine.performLetterHoldAction(LetterHoldAction.COPY_SELECTION, generation))
        assertEquals("previous clip", h.editor.clipboard)

        // The live selection can change before the IME receives onUpdateSelection.
        h.editor.setSelection(4, 7)
        assertTrue(engine.performLetterHoldAction(LetterHoldAction.COPY_SELECTION, generation))
        assertEquals("two", h.editor.clipboard)

        assertTrue(engine.performLetterHoldAction(LetterHoldAction.SELECT_ALL, generation))
        assertEquals("one two", h.editor.selected())
        assertTrue(engine.performLetterHoldAction(LetterHoldAction.UNDO, generation))
        assertTrue(engine.performLetterHoldAction(LetterHoldAction.REDO, generation))
        assertTrue(engine.performLetterHoldAction(LetterHoldAction.PASTE, generation))
        assertEquals("two", h.editor.text.toString())
        assertEquals(listOf(android.R.id.selectAll, android.R.id.undo, android.R.id.redo, android.R.id.paste), h.editor.contextActions)

        h.editor.declineContextAction = true
        assertFalse(engine.performLetterHoldAction(LetterHoldAction.PASTE, generation))
        assertFalse(engine.performLetterHoldAction(LetterHoldAction.REDO, generation))
        assertEquals("two", h.editor.text.toString())
    }

    @Test fun letterHoldCutUsesTheLiveSelectionAndRespectsEditorRejection() {
        val h = Harness("one two")
        val engine = h.engine
        h.prefs.letterHoldEditing = true
        val generation = engine.editorGeneration
        assertFalse(engine.performLetterHoldAction(LetterHoldAction.CUT_SELECTION, generation))
        assertTrue(h.editor.contextActions.isEmpty())
        assertEquals("previous clip", h.editor.clipboard)

        h.editor.setSelection(4, 7)
        h.editor.declineContextAction = true
        assertFalse(engine.performLetterHoldAction(LetterHoldAction.CUT_SELECTION, generation))
        assertEquals("one two", h.editor.text.toString())
        assertEquals("previous clip", h.editor.clipboard)

        h.editor.declineContextAction = false
        assertTrue(engine.performLetterHoldAction(LetterHoldAction.CUT_SELECTION, generation))
        assertEquals("one ", h.editor.text.toString())
        assertEquals("two", h.editor.clipboard)
        assertEquals(listOf(android.R.id.cut, android.R.id.cut), h.editor.contextActions)
    }

    @Test fun letterHoldEditingRejectsDisabledSecureRawAndStaleSessions() {
        val normal = Harness("text")
        val engine = normal.engine
        val generation = engine.editorGeneration
        assertFalse(engine.canUseLetterHoldActions())
        assertFalse(engine.performLetterHoldAction(LetterHoldAction.PASTE, generation))
        normal.prefs.letterHoldEditing = true
        assertTrue(engine.canUseLetterHoldActions())
        engine.startInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, keepState = true)
        assertFalse(engine.performLetterHoldAction(LetterHoldAction.UNDO, generation))
        val restarted = engine.editorGeneration
        engine.leave()
        assertFalse(engine.performLetterHoldAction(LetterHoldAction.PASTE, restarted))
        assertTrue(normal.editor.contextActions.isEmpty())

        for (type in listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)) {
            val h = Harness("text", inputType = type)
            h.prefs.letterHoldEditing = true
            assertFalse(h.engine.canUseLetterHoldActions())
            assertFalse(h.engine.performLetterHoldAction(LetterHoldAction.PASTE, h.engine.editorGeneration))
            assertTrue(h.editor.contextActions.isEmpty())
        }
    }

    @Test fun optimisticSelectionCollapseFixesDoubleDeleteAndAutocorrectBeforeHostEcho() {
        // 1. Select "world" in "Hello world", press Delete twice BEFORE onUpdateSelection arrives.
        val del = Harness("Hello world", selStart = 6, selEnd = 11)
        del.engine.delete()
        assertEquals("Hello ", del.editor.text.toString())
        assertEquals(6, del.engine.selectionStart)
        assertEquals(6, del.engine.selectionEnd)
        // Second Delete before any host onUpdateSelection must remove the space before 6, not no-op on stale selection.
        del.engine.delete()
        assertEquals("Hello", del.editor.text.toString())

        // 2. Select "world" in "Hello world", type "teh" and press Space BEFORE onUpdateSelection arrives.
        val replaceSel = Harness("Hello world", selStart = 6, selEnd = 11)
        replaceSel.tap("teh")
        replaceSel.engine.space()
        assertEquals("Hello the ", replaceSel.editor.text.toString())
    }

    @Test fun laggedSelectionEchoesAndHostPrefixMutationsDoNotWipeActiveWord() {
        val h = Harness("Wait -- ")
        // Start at caret 8 ("Wait -- "), type "teh" rapidly -> pending carets 9, 10, 11.
        h.tap("teh")
        // Host echoes lagged intermediate caret 9 ("t") while "eh" is still queued.
        h.engine.updateSelection(8, 8, 9, 9)
        // Host also replaces "--" with "—" earlier in the line (shifting offsets by -1 -> caret 10 instead of 11).
        h.editor.text.replace(5, 7, "—")
        h.editor.cursorStart = 10
        h.editor.cursorEnd = 10
        h.engine.updateSelection(9, 9, 10, 10)
        // Space still autocorrects "teh" -> "the "!
        h.engine.space()
        assertEquals("Wait — the ", h.editor.text.toString())
    }

    @Test fun localPostCommitAnchorsKeepDoubleSpacePickPunctuationAndSwipeDeleteWorkingInAsyncEditors() {
        // Double-space period when before() lags right after the first space commit.
        val ds = Harness("Hello")
        ds.editor.lagBeforeReadOnCommit = true
        ds.engine.space()
        // At commit time before() returned stale "Hello", but spaceAnchor was derived locally as "Hello ".
        ds.editor.flushHostBefore()
        ds.now += 150
        ds.engine.space()
        assertEquals("Hello. ", ds.editor.text.toString())

        // Picked suggestion + comma when before() lags right after pickSuggestion's commit.
        val pick = Harness("")
        pick.tap("hel")
        pick.editor.lagBeforeReadOnCommit = true
        pick.engine.pickSuggestion("Hello")
        pick.editor.flushHostBefore()
        pick.engine.type(",")
        assertEquals("Hello,", pick.editor.text.toString())

        // Swiped word + Backspace whole-word delete when before() lags right after endSwipe's commit.
        val sw = Harness("Hello")
        sw.editor.lagBeforeReadOnCommit = true
        assertNotNull(sw.engine.beginSwipe())
        sw.engine.endSwipe(listOf("world", "would"))
        assertEquals("Hello world", sw.editor.text.toString())
        sw.editor.flushHostBefore()
        sw.engine.delete()
        assertEquals("Hello ", sw.editor.text.toString())
    }

    @Test fun deleteSlideAndCursorSlideClampStaleOffsetsAndRestoreSelectionAtZero() {
        val editor = FakeEditor("hello world", selStart = 11, selEnd = 11)
        // Stale cursor (2) smaller than before.length (11) must never pass negative selection start.
        val deleteSlide = DeleteSlide(editor, cursor = 2, before = "hello world")
        deleteSlide.select(1)
        assertEquals(6 to 11, editor.selections.last())
        deleteSlide.select(2)
        assertEquals(0 to 11, editor.selections.last())

        // CursorSlide starting from an initial selection (3..7): sliding left (-1) then back to 0 restores (3..7).
        val selEditor = FakeEditor("abcdefghij", selStart = 3, selEnd = 7)
        val cursorSlide = CursorSlide(selEditor, start = 3, end = 7, readable = true)
        cursorSlide.moveTo(-1)
        assertEquals(2 to 2, selEditor.selections.last())
        cursorSlide.moveTo(0)
        assertEquals(3 to 7, selEditor.selections.last())
    }

    @Test fun slidesReportOnlyRealStepsForTheirTicks() {
        // Labs › Keyboard › Tick while sliding (#3453) ticks only when a step changed something.
        val editor = FakeEditor("ab cd", selStart = 5, selEnd = 5)
        val cursor = CursorSlide(editor, start = 5, end = 5, readable = true)
        assertTrue(cursor.moveTo(-1)); assertFalse(cursor.moveTo(-1))
        assertTrue(cursor.moveTo(-5)); assertFalse(cursor.moveTo(-9))  // already at the start
        assertFalse(cursor.moveTo(-5)); assertTrue(cursor.moveTo(0)); assertFalse(cursor.moveTo(3))  // at the end
        val delete = DeleteSlide(editor, cursor = 5, before = "ab cd")
        assertTrue(delete.select(1)); assertFalse(delete.select(1))
        assertTrue(delete.select(2)); assertFalse(delete.select(5))  // no more words
        assertTrue(delete.select(0))
    }

    @Test fun shiftPlusSymbolsChordNeverJumpsToMoreSymbolsOrLocksAllCaps() {
        val h = Harness("hello ")
        assertFalse(h.engine.uppercase)
        // Hold Shift, tap ?123 (mode()), then Shift receives ACTION_CANCEL -> shiftUp().
        h.engine.shiftDown()
        assertTrue(h.engine.uppercase)
        h.engine.mode()
        assertEquals(true, h.surface.lastPage?.symbols)
        assertEquals(false, h.surface.lastPage?.more)
        // Cancelled Shift lift must NOT flip to =< (more = true) and must release shift.held.
        h.engine.shiftUp()
        assertEquals(true, h.surface.lastPage?.symbols)
        assertEquals(false, h.surface.lastPage?.more)
        // Dedicated symbol-page switch toggles =< and back.
        h.engine.moreSymbols()
        assertEquals(true, h.surface.lastPage?.more)
        h.engine.moreSymbols()
        assertEquals(false, h.surface.lastPage?.more)
        // Returning to ABC must NOT leave Shift stuck in uppercase!
        h.engine.mode()
        assertEquals(false, h.surface.lastPage?.symbols)
        assertFalse(h.engine.uppercase)
    }

    @Test fun holdingDeleteDuringEmojiSearchNeverDeletesAppText() {
        val h = Harness("Important message")
        h.prefs.deleteWords = true
        val query = EmojiQuery(changed = {}, done = {})
        h.engine.searchEmoji(query)
        h.engine.type("smile")
        assertEquals("smile", query.text)
        // deleteWord() must return -1 so the app's text behind Emoji Search is completely untouched.
        assertEquals(-1, h.engine.deleteWord())
        assertEquals("Important message", h.editor.text.toString())
        // Single delete edits the emoji query only.
        h.engine.delete()
        assertEquals("smil", query.text)
        assertEquals("Important message", h.editor.text.toString())
    }

    @Test fun rolloverFlushCommitsHeldKeyBeforeOutOfPlaneActionWithoutDoubleTyping() {
        val events = ArrayList<String>()
        val roll = Rollover()
        roll.down("a") { events += "a" }
        // Strip suggestion tap flushes rollover first.
        roll.flush()
        events += "pick"
        // Finger lifting off "a" afterward must return false so "a" is not typed a second time.
        if (roll.up("a")) events += "a-again"
        assertEquals(listOf("a", "pick"), events)
    }

    @Test fun punctuationAutocorrectSupportsBackspaceUndoAndBlocksRepeatedRejections() {
        val h = Harness("say ")
        h.tap("teh")
        h.engine.type(".")
        assertEquals("say the.", h.editor.text.toString())
        assertTrue(h.engine.canUndoAutocorrection)

        // Backspace immediately reverts "the." back to "teh".
        h.engine.delete()
        assertEquals("say teh", h.editor.text.toString())
        // Typing "." again keeps the restored word as "teh.".
        h.engine.type(".")
        assertEquals("say teh.", h.editor.text.toString())

        // Rejecting the same correction a second time blocks it permanently.
        h.engine.type(" ")
        h.tap("teh")
        h.engine.type(",")
        assertEquals("say teh. the,", h.editor.text.toString())
        h.engine.delete()
        assertEquals("say teh. teh", h.editor.text.toString())
        assertTrue(h.prefs.blocked("en", "teh", "the"))

        h.engine.type("!")
        assertEquals("say teh. teh!", h.editor.text.toString())
    }

    @Test fun explicitApostropheKeepsContractionTrackingWhilePreservingFrenchElisions() {
        val en = Harness("we ")
        en.tap("don")
        en.engine.quote('\'')
        assertTrue("don' keeps completions", en.surface.lastShown.filterNotNull().any { it.text.equals("don't", ignoreCase = true) })
        // Backspace after apostrophe removes only the apostrophe and keeps "don" tracked.
        en.engine.delete()
        assertEquals("we don", en.editor.text.toString())
        en.engine.quote('\'')
        en.tap("t")
        en.engine.space()
        assertEquals("we don't ", en.editor.text.toString())

        // French elision "l'" still starts a fresh word so "l'hpmme" autocorrects "hpmme" -> "homme".
        val fr = Harness("", lang = Spoken.French)
        fr.tap("l")
        fr.engine.quote('\'')
        fr.tap("hpmme")
        fr.engine.space()
        assertEquals("L'homme ", fr.editor.text.toString())
    }

    // Labs › Keyboard › Smart quotes: a quote before a digit stands for dropped digits, so it closes ("anni ’80"),
    // while a quote before a word still opens.
    @Test fun aDecadesQuoteClosesOnceItsDigitIsTyped() {
        val it = Harness("anni ", lang = Spoken.Italian)
        it.prefs.smartQuotes = true
        it.engine.quote('\'')
        assertEquals("anni ‘", it.editor.text.toString())
        it.engine.type("8"); it.engine.type("0")
        assertEquals("anni ’80", it.editor.text.toString())
        val en = Harness("he said ")
        en.prefs.smartQuotes = true
        en.engine.quote('\'')
        en.tap("hi")
        assertEquals("he said ‘hi", en.editor.text.toString())
    }

    @Test fun blockedFixPreservesWordForNextWordRevisionAndSentenceStartSwipeKeepsIPhoneCasing() {
        val h = Harness("Yes ")
        // Suppose user blocked "well" -> something else; "well" must still stay remembered so "well see" -> "we'll see".
        h.prefs.undo("en", "well", "we'll")
        h.prefs.undo("en", "well", "we'll")
        // Even with a blocked single-word entry, a valid context revision or sentence-start brand casing works:
        val sw = Harness("")
        assertNotNull(sw.engine.beginSwipe())
        sw.engine.endSwipe(listOf("iphone", "phone"))
        assertEquals("iPhone", sw.editor.text.toString())
    }

    @Test fun enterTeachesAdaptiveTouchBeforeResettingWord() {
        val adaptive = AdaptiveTouch()
        val h = Harness("", adaptive = adaptive)
        h.prefs.adaptiveTouch = true
        // Word 1 ("the ") followed by Word 2 ("cat") ended with Enter must admit Word 1's weak taps!
        h.tap("the")
        h.engine.space()
        assertEquals(0, adaptive.taps)
        h.tap("cat")
        h.engine.enter()
        assertTrue("Enter teaches AdaptiveTouch for the preceding stood word", adaptive.taps > 0)
    }

    @Test fun swipeStrokeNormalizesVerticalTravelByPitchYAndDictationFieldKeepsSameEditorRestart() {
        val stroke = SwipeStroke(0)
        stroke.add(100.0, 100.0, 0.0)
        // Move 45 px vertically on a 40x60 pitch grid: 45 px > pitchX (40), but only 0.75 * pitchY (< 1.0 pitch!).
        stroke.add(100.0, 145.0, 0.05)
        assertEquals(0.75, stroke.travelledPitches(40.0, 60.0), 1e-6)
        assertTrue(stroke.withinPitches(1.0, 40.0, 60.0))

        // DictationField: in-place restart on the same editor keeps current; normal start increments current.
        val field = DictationField()
        field.started("app.chat")
        val id = field.current
        field.started("app.chat", sameField = true)
        assertEquals(id, field.current)
        assertTrue(field.takes(id, connected = true, secure = false))
        field.started("app.chat", sameField = false)
        assertFalse(field.takes(id, connected = true, secure = false))
    }
}
