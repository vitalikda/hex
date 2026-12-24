package ly.anoma.hex.keyboard

import ly.anoma.hex.speech.LetterCase

/** Android editor offsets and Kotlin string lengths both count UTF-16 code units. */
internal data class EditorRange(val start: Int, val end: Int) {
    val selected get() = start >= 0 && end > start

    companion object {
        fun between(start: Int, end: Int) = EditorRange(minOf(start, end), maxOf(start, end))
    }
}

internal data class SelectedEditorText(val range: EditorRange, val text: String) {
    fun withText(value: String) = SelectedEditorText(EditorRange(range.start, range.start + value.length), value)
}

internal enum class SelectionEdit { Declined, Changed, Reselected }

internal class SelectionCapitalization {
    private data class Replacement(val before: EditorRange, val after: EditorRange) {
        val cursor = EditorRange(after.end, after.end)
        fun reports(old: EditorRange, new: EditorRange) =
            (old == before && (new == cursor || new == after)) || (old == cursor && new == after)
    }

    private enum class Stage { Initial, Uppercase, Lowercase }

    private var lastSelection: SelectedEditorText? = null
    private var nextStage = Stage.Initial
    private val pending = ArrayDeque<Replacement>()

    fun replacement(selection: SelectedEditorText, language: String): String? {
        val text = selection.text
        val locale = LetterCase.locale(language)
        when (stage(selection)) {
            Stage.Uppercase -> return text.uppercase(locale)
            Stage.Lowercase -> return text.lowercase(locale)
            Stage.Initial -> Unit
        }
        var start = 0
        while (start < text.length) {
            val codePoint = text.codePointAt(start)
            val end = start + Character.charCount(codePoint)
            if (Character.isUpperCase(codePoint) || Character.isLowerCase(codePoint) || Character.isTitleCase(codePoint)) {
                return text.replaceRange(start, end, text.substring(start, end).uppercase(locale))
            }
            start = end
        }
        return null
    }

    private fun stage(selection: SelectedEditorText) = if (lastSelection == selection) nextStage else Stage.Initial

    fun applied(before: SelectedEditorText, after: SelectedEditorText) {
        nextStage = when (stage(before)) {
            Stage.Initial -> Stage.Uppercase
            Stage.Uppercase -> Stage.Lowercase
            Stage.Lowercase -> Stage.Initial
        }
        lastSelection = after
        if (before != after) {
            if (pending.size == Stage.entries.size) pending.removeFirst()
            pending.addLast(Replacement(before.range, after.range))
        }
    }

    /** A host can report a temporary caret at commit, or coalesce the commit and reselection. */
    fun selectionUpdate(old: EditorRange, new: EditorRange): Boolean {
        val match = pending.indexOfFirst { it.reports(old, new) }
        if (match >= 0) {
            repeat(match) { pending.removeFirst() }
            if (new == pending.first().after) pending.removeFirst()
            return true
        }
        if (old != new) reset()
        return false
    }

    fun reset() {
        lastSelection = null
        nextStage = Stage.Initial
        pending.clear()
    }
}
