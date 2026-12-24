package ly.anoma.hex.keyboard

import ly.anoma.hex.keyboard.LetterFeedback.Choice
import org.junit.Assert.assertEquals
import org.junit.Test

class LetterHoldChoicesTest {
    @Test fun editFollowsTheUsualDefault() {
        assertEquals(
            listOf(listOf(Choice.Character("6"), Choice.Edit(LetterHoldAction.REDO), Choice.Character("y"))),
            LetterFeedback.holdChoices(listOf(listOf("6", "y")), 0, LetterHoldAction.REDO, "y"),
        )
    }

    @Test fun editOnlyKeysKeepThePressedLetterAsDefault() {
        assertEquals(
            listOf(listOf(Choice.Character("Ф"), Choice.Edit(LetterHoldAction.SELECT_ALL))),
            LetterFeedback.holdChoices(listOf(emptyList()), 0, LetterHoldAction.SELECT_ALL, "Ф"),
        )
    }
}
