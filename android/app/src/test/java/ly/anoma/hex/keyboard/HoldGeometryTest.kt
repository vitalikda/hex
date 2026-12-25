package ly.anoma.hex.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldGeometryTest {
    @Test fun strictActionHitRejectsPaddingAndUnevenRowGaps() {
        val geometry = HoldGeometry(listOf(3, 1), 10, 20, 30, 40, 3, 0, true)
        assertNull(geometry.strictHit(11f, 25f))
        assertNull(geometry.strictHit(20f, 30f))
        assertEquals(1 to 0, geometry.strictHit(75f, 30f))
        assertEquals(0 to 0, geometry.strictHit(14f, 65f))
        assertNull(geometry.strictHit(103f, 65f))
        assertNull(geometry.strictHit(75f, 103f))
    }

    @Test fun wrappingCapsWideMenusAndStillUsesAvailableWidth() {
        assertEquals(true, shouldWrapHold(9, 500, 36))
        assertEquals(false, shouldWrapHold(5, 180, 36))
        assertEquals(true, shouldWrapHold(5, 179, 36))
        assertEquals(false, shouldWrapHold(1, 10, 36))
    }

    @Test fun tenChoicesSplitWithDefaultRowNearestAndKeepsLeadingItems() {
        val choices = LetterFeedback.holds('a', "fr", null)
        assertEquals(10, choices.size)
        val layout = holdRows(listOf(choices), default = 0, wrap = true, reverse = false)
        assertEquals(listOf(choices.take(5), choices.drop(5)), layout.rows)
        assertEquals(0, layout.defaultIndex)
        assertFalse(layout.alignRight)
    }

    @Test fun defaultInFarHalfMovesThatRowNearAndRemapsIndex() {
        val choices = (0..9).toList()
        val layout = holdRows(listOf(choices), default = 7, wrap = true, reverse = false)
        assertEquals(listOf(choices.drop(5), choices.take(5)), layout.rows)
        assertEquals(2, layout.defaultIndex)
    }

    @Test fun manyChoicesUseBalancedRowsOfAtMostFive() {
        for ((count, sizes) in listOf(11 to listOf(4, 4, 3), 9 to listOf(5, 4), 6 to listOf(3, 3))) {
            val choices = (0 until count).toList()
            val layout = holdRows(listOf(choices), default = 0, wrap = true, reverse = false)
            assertEquals(sizes, layout.rows.map { it.size })
            assertTrue(layout.rows.all { it.size <= 5 })
            assertEquals(choices, layout.rows.flatten())
        }
    }

    @Test fun rightEdgeDefaultMovesItsBalancedRowNearAndRemapsIndex() {
        val choices = (0..10).toList()
        val layout = holdRows(listOf(choices), default = 10, wrap = true, reverse = false)
        assertEquals(listOf(listOf(8, 9, 10), listOf(0, 1, 2, 3), listOf(4, 5, 6, 7)), layout.rows)
        assertEquals(2, layout.defaultIndex)
    }

    @Test fun reversedAutomaticRowsReverseReadingAndRightAlign() {
        val choices = (0..9).toList()
        val layout = holdRows(listOf(choices), default = 7, wrap = true, reverse = true)
        assertEquals(listOf(listOf(9, 8, 7, 6, 5), listOf(4, 3, 2, 1, 0)), layout.rows)
        assertEquals(2, layout.defaultIndex)
        assertTrue(layout.alignRight)
    }

    @Test fun explicitRowsAndUnwrappedSingleRowsKeepOrderAndDefault() {
        val explicit = listOf(listOf("."), listOf(",", "?", "!"))
        assertEquals(HoldRows(explicit, 0, false), holdRows(explicit, 0, true, true))
        val single = listOf((0..9).toList())
        assertEquals(listOf(single.single()), holdRows(single, 8, false, false).rows)
    }

    @Test fun geometryHitsEveryCellCenterAndExactRowBoundary() {
        val g = holdGeometry(listOf(5, 5), 2, 500, 400, 250, 300, 48, 48, 8, 4, 8)!!
        for (row in g.lengths.indices) for (index in 0 until g.lengths[row]) {
            val x = g.rowLeft(row) + (index + .5f) * g.cell
            val y = g.top + g.pad + (g.lengths.size - row - .5f) * g.rowHeight
            assertEquals(row to index, g.hit(x, y))
        }
        val boundary = g.top + g.pad + g.rowHeight
        assertEquals(0, g.hit((g.rowLeft(0) + 1).toFloat(), boundary.toFloat()).first)
    }

    @Test fun unevenTailClampsToLastCellAndRightAlignmentUsesActualRowWidth() {
        val g = holdGeometry(listOf(5, 3), 1, 500, 400, 250, 300, 40, 40, 8, 4, 8, true)!!
        assertTrue(g.rowLeft(1) > g.rowLeft(0))
        val x = (g.rowLeft(1) + 3 * g.cell + 100).toFloat()
        val y = g.top + g.pad + .5f * g.rowHeight
        assertEquals(1 to 2, g.hit(x, y))
    }

    @Test fun leadingEditAndSymbolSurviveWithTheEditSelected() {
        val action = LetterFeedback.Choice.Edit(LetterHoldAction.SELECT_ALL)
        val letters = LetterFeedback.holds('a', "es", null, symbolsOnLetters = true)
        val choices = listOf(action) + letters.map { LetterFeedback.Choice.Character(it) }
        val layout = holdRows(listOf(choices), default = 0, wrap = true, reverse = true)
        assertEquals(action, layout.rows.first()[layout.defaultIndex])
        assertEquals(LetterFeedback.Choice.Character("@"), layout.rows.first()[layout.defaultIndex - 1])
        assertEquals(choices, layout.rows.flatMap { it.asReversed() })
    }

    @Test fun topRowMenuExtendsAboveHostAndHitTestingFollowsIt() {
        val g = holdGeometry(listOf(5, 4), 0, 320, 240, 70, 7, 36, 36, 3, 4, 2, minTop = -200)!!
        assertTrue(g.top < 0)
        assertEquals(5, g.top + g.height)
        val x = g.rowLeft(1) + g.cell * 1.5f
        val y = g.top + g.pad + g.rowHeight * .5f
        assertEquals(1 to 1, g.hit(x, y))
    }

    @Test fun popupClampsToVisibleDisplayTopWithLimitedOverhead() {
        val g = holdGeometry(listOf(5, 4), 0, 320, 240, 70, 7, 36, 36, 3, 4, 2, minTop = -20)!!
        assertEquals(-20, g.top)
        assertEquals(36, g.rowHeight)
    }

    @Test fun crampedHostReducesRowsAndCellsToFit() {
        val g = holdGeometry(listOf(5, 4), 0, 19, 12, 20, 0, 30, 36, 3, 4, 2, true)!!
        assertEquals(0, g.top)
        assertTrue(g.left >= 0 && g.left + g.width <= 19)
        assertTrue(g.height <= 12)
        assertTrue(g.cell > 0 && g.rowHeight > 0)
        assertEquals(1 to 0, g.hit(-100f, -100f))
        assertEquals(0 to 4, g.hit(100f, 100f))
    }

    @Test fun tooSmallHostAndInvalidRowsHaveNoGeometry() {
        assertNull(holdGeometry(listOf(5, 3), 0, 4, 100, 2, 50, 40, 40, 8, 4, 8))
        assertNull(holdGeometry(listOf(5, 3), 0, 100, 1, 50, 50, 40, 40, 8, 4, 8))
        assertNull(holdGeometry(listOf(0, 3), 0, 100, 100, 50, 50, 40, 40, 8, 4, 8))
    }
}
