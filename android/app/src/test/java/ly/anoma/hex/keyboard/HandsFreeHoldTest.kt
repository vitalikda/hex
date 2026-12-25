package ly.anoma.hex.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsFreeHoldTest {
    @Test fun releaseOnTheTargetKeepsRecordingAndReleaseOnTheKeyDoesNot() {
        val target = handsFreeTarget(280, 160, 4, 20, 316, 100, 40, 6)!!
        assertEquals(HandsFreeTarget(216, 114, 100, 40), target)
        assertTrue(target.contains(290f, 120f))
        assertFalse(target.contains(280f, 170f))
        assertFalse(target.contains(280f, 154f))
    }

    @Test fun leftKeyMovesTheTargetInsideTheDisplay() {
        assertEquals(HandsFreeTarget(12, 94, 100, 40), handsFreeTarget(30, 140, 12, 20, 320, 100, 40, 6))
    }

    @Test fun noRoomAboveDoesNotOfferTheTarget() {
        assertNull(handsFreeTarget(280, 50, 4, 20, 316, 100, 40, 6))
    }
}
