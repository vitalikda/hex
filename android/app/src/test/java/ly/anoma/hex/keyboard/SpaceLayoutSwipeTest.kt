package ly.anoma.hex.keyboard

import java.util.Locale
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.phoneLanguage
import ly.anoma.hex.typing.TypingPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceLayoutSwipeTest {
    @Test fun horizontalReleaseHasDirectionWithoutACursorDelay() {
        val swipe = SpaceLayoutSwipe(100f, 40f, slop = 8f, travel = 24f)
        assertEquals(true, swipe.direction(75f, 42f))
        assertEquals(false, swipe.direction(125f, 42f))
        assertNull(swipe.direction(140f, 78f))
        assertNull(swipe.direction(101f, 2f))
        swipe.move(103f, 41f)
        assertFalse(swipe.dragged)
        swipe.move(115f, 40f)
        assertTrue(swipe.dragged)
        assertNull(swipe.direction(115f, 40f))
    }

    @Test fun layoutSwipeSuppressesCursorMovementUntilTheHoldWins() {
        val gesture = SpaceGesture(start = 17f, step = 10f, stillSlop = 8f)
        gesture.down(100f, 40f, 0)
        assertNull(gesture.move(50f, 40f, 450, slideToCursor = false))
        assertFalse(gesture.still)
        assertFalse(gesture.sliding)
        gesture.down(100f, 40f, 500)
        gesture.move(103f, 40f, 600, slideToCursor = false)
        assertTrue(gesture.still)
        gesture.hold()
        assertEquals(1, gesture.move(116f, 43f, 900, slideToCursor = false))
        assertFalse(gesture.up())
    }

    @Test fun cyclesInSavedOrderAndKeepsTheBaseAcrossRecreation() {
        val store = MemoryTypingPreferences()
        val typing = TypingPreferences(store)
        typing.layout = Spoken.French
        assertFalse(typing.quickLayoutEnabled)
        assertEquals(listOf(Spoken.English, Spoken.Russian), typing.quickLayouts)
        assertNull(typing.cycleQuickLayout(Spoken.French, forward = true))
        typing.quickLayoutSwipe = true
        assertEquals(Spoken.English, typing.cycleQuickLayout(Spoken.French, forward = true))
        assertEquals(Spoken.Russian, typing.cycleQuickLayout(Spoken.English, forward = true))
        assertEquals(Spoken.English, typing.cycleQuickLayout(Spoken.Russian, forward = true))
        assertEquals(Spoken.Russian, typing.cycleQuickLayout(Spoken.English, forward = false))
        assertEquals(Spoken.Russian, typing.cycleQuickLayout(Spoken.French, forward = false))
        assertEquals(Spoken.Russian, TypingPreferences(store).effectivePinnedLayout)
        typing.quickLayoutSwipe = false
        assertEquals(Spoken.French, typing.effectivePinnedLayout)
        typing.quickLayoutSwipe = true
        assertEquals(Spoken.Russian, typing.effectivePinnedLayout)
    }

    @Test fun aliasesAreDeduplicatedAndDisabledLayoutsAreKeptForLater() {
        val store = MemoryTypingPreferences()
        store.edit().putString(TypingPreferences.QUICK_LAYOUTS, "no,nb,unknown,nn,ko").apply()
        val typing = TypingPreferences(store)
        assertEquals(listOf(Spoken.Norwegian, Spoken.Korean), typing.quickLayouts)
        typing.quickLayouts = typing.quickLayouts
        assertEquals("nb,ko", store.getString(TypingPreferences.QUICK_LAYOUTS, null))
        typing.quickLayoutSwipe = true
        typing.koreanLayout = true
        assertEquals(Spoken.Korean, typing.cycleQuickLayout(Spoken.Norwegian, forward = true))
        typing.koreanLayout = false
        assertFalse(typing.quickLayoutEnabled)
        assertNull(typing.activeQuickLayout)
        assertNull(typing.cycleQuickLayout(Spoken.Norwegian, forward = true))
        assertEquals("nb,ko", store.getString(TypingPreferences.QUICK_LAYOUTS, null))
        typing.koreanLayout = true
        assertEquals(Spoken.Korean, typing.activeQuickLayout)
    }

    @Test fun automaticUsesTheQuickLayoutAndExplicitLanguageTakesPrecedence() {
        val typing = TypingPreferences(MemoryTypingPreferences())
        val system = listOf(Locale.FRENCH)
        typing.quickLayoutSwipe = true
        typing.cycleQuickLayout(Spoken.English, forward = true)
        assertEquals(DictationLanguage.Russian, phoneLanguage(null, typing.effectivePinnedLayout, system).spoken)
        assertEquals(DictationLanguage.English,
            phoneLanguage(DictationLanguage.English, typing.effectivePinnedLayout, system).spoken)
        typing.koreanLayout = true
        typing.quickLayouts = listOf(Spoken.Russian, Spoken.Korean)
        typing.cycleQuickLayout(Spoken.Russian, forward = true)
        assertEquals(DictationLanguage.French, phoneLanguage(null, typing.effectivePinnedLayout, system).spoken)
    }
}
