package ly.anoma.hex.keyboard

import android.inputmethodservice.InputMethodService
import android.view.inputmethod.InputConnection

/** Everything the keyboard engine may read from or do to the editor. The IME passes its live
 * InputConnection; a test can pass a fake. Each call reaches the field focused at that moment. */
internal interface KeyboardTextTarget {
    val connected: Boolean
    fun before(length: Int): String?
    fun after(length: Int): String?
    fun selected(): String?
    fun selectedForCasing(): SelectedEditorText? = null
    fun replaceSelectionForCasing(before: SelectedEditorText, after: SelectedEditorText): SelectionEdit =
        SelectionEdit.Declined
    fun capsMode(mask: Int): Int
    fun commit(text: String): Boolean
    /** Sets [text] as the editor's composing text, to be replaced whole by a later [commit] or finished as text
     * ([finishComposing]). A target that keeps no composing region (a fake, a terminal) commits it instead. */
    fun compose(text: String): Boolean = commit(text)
    /** The composing text is done: the editor keeps it as its own text (Labs › Keyboard › Hardware keyboard). */
    fun finishComposing() {}
    fun deleteBefore(length: Int): Boolean
    fun deleteCodePointsBefore(count: Int): Boolean
    fun beginBatch()
    fun endBatch()
    fun setSelection(start: Int, end: Int): Boolean
    fun performContextMenuAction(id: Int): Boolean = false
    fun performEditorAction(id: Int): Boolean
    fun defaultEditorAction(): Boolean
    fun sendKey(code: Int)
}

/** The current editor's InputConnection, looked up on every call: it changes with each field. */
internal class InputConnectionTarget(private val ime: InputMethodService) : KeyboardTextTarget {
    private val ic get() = ime.currentInputConnection
    override val connected get() = ic != null
    override fun before(length: Int) = ic?.getTextBeforeCursor(length, 0)?.toString()
    override fun after(length: Int) = ic?.getTextAfterCursor(length, 0)?.toString()
    override fun selected() = ic?.getSelectedText(0)?.toString()
    override fun selectedForCasing() = ic?.selectionForCasing()

    override fun replaceSelectionForCasing(before: SelectedEditorText, after: SelectedEditorText): SelectionEdit {
        val connection = ic ?: return SelectionEdit.Declined
        connection.beginBatchEdit()
        val result = try {
            // Verify both the absolute range and its contents before committing. An unreconciled composing
            // region could cause commitText to replace text outside the selection.
            if (!connection.finishComposingText() || connection.selectionForCasing() != before) {
                return SelectionEdit.Declined
            }
            val start = before.range.start
            // A remote InputConnection can report successful delivery even when the editor rejected
            // setSelection. Probe inside the selection and read back both moves before changing text.
            if (!connection.setSelection(start, start)) return SelectionEdit.Declined
            val caret = connection.selectionForCasing()?.range
            val restored = connection.setSelection(start, before.range.end)
            if (caret != EditorRange(start, start) || !restored || connection.selectionForCasing() != before) {
                return SelectionEdit.Declined
            }
            if (before == after) return SelectionEdit.Reselected
            if (!connection.commitText(after.text, 1)) return SelectionEdit.Declined
            // A filter may reject or reshape committed text. Reselect only the expected insertion.
            val inserted = connection.getSurroundingText(after.text.length, 0, 0)
            inserted != null && inserted.offset == after.range.start &&
                inserted.selectionStart == after.text.length && inserted.selectionEnd == after.text.length &&
                inserted.text.toString() == after.text &&
                connection.setSelection(after.range.start, after.range.end)
        } finally {
            connection.endBatchEdit()
        }
        return if (result && connection.selectionForCasing() == after) SelectionEdit.Reselected else SelectionEdit.Changed
    }

    private fun InputConnection.selectionForCasing(): SelectedEditorText? {
        val surrounding = getSurroundingText(0, 0, 0) ?: return null
        val relative = EditorRange.between(surrounding.selectionStart, surrounding.selectionEnd)
        val offset = surrounding.offset
        if (relative.start < 0 || relative.end > surrounding.text.length ||
            offset < 0 || offset > Int.MAX_VALUE - relative.end
        ) return null
        val range = EditorRange(relative.start + offset, relative.end + offset)
        return SelectedEditorText(range, surrounding.text.subSequence(relative.start, relative.end).toString())
    }
    override fun capsMode(mask: Int) = ic?.getCursorCapsMode(mask) ?: 0
    override fun commit(text: String) = ic?.commitText(text, 1) ?: false
    // The word a physical keyboard is typing (Labs › Keyboard › Hardware keyboard), replaced whole each letter.
    override fun compose(text: String) = ic?.setComposingText(text, 1) ?: false
    override fun finishComposing() { ic?.finishComposingText() }
    override fun deleteBefore(length: Int) = ic?.deleteSurroundingText(length, 0) ?: false
    override fun deleteCodePointsBefore(count: Int) = ic?.deleteSurroundingTextInCodePoints(count, 0) ?: false
    override fun beginBatch() { ic?.beginBatchEdit() }
    override fun endBatch() { ic?.endBatchEdit() }
    override fun setSelection(start: Int, end: Int) = ic?.setSelection(start, end) ?: false
    override fun performContextMenuAction(id: Int) = ic?.performContextMenuAction(id) ?: false
    override fun performEditorAction(id: Int) = ic?.performEditorAction(id) ?: false
    override fun defaultEditorAction() = ime.sendDefaultEditorAction(true)
    override fun sendKey(code: Int) = ime.sendDownUpKeyEvents(code)
}
