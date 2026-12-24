package ly.anoma.hex.keyboard

import ly.anoma.hex.R

internal enum class LetterHoldAction(val labelRes: Int, val iconRes: Int) {
    UNDO(R.string.letter_hold_undo, R.drawable.ic_undo),
    REDO(R.string.letter_hold_redo, R.drawable.ic_redo),
    SELECT_ALL(R.string.letter_hold_select_all, R.drawable.ic_select_all),
    COPY_SELECTION(R.string.letter_hold_copy_selection, R.drawable.ic_copy),
    CUT_SELECTION(R.string.letter_hold_cut_selection, R.drawable.ic_cut),
    PASTE(R.string.letter_hold_paste, R.drawable.ic_paste);

    companion object {
        fun forPosition(row: Int, column: Int): LetterHoldAction? = when (row to column) {
            0 to 5 -> REDO
            1 to 0 -> SELECT_ALL
            2 to 0 -> UNDO
            2 to 1 -> CUT_SELECTION
            2 to 2 -> COPY_SELECTION
            2 to 3 -> PASTE
            else -> null
        }
    }
}
