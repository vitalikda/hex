package ly.anoma.hex.preferences

import ly.anoma.hex.preferences.PreferenceTransfer.Skip
import org.junit.Assert.assertEquals
import org.junit.Test

class PreferenceTransferTest {
    private val current = mapOf(
        "typing.arabicLayout" to false,
        "typing.koreanLayout" to false,
        "typing.layout" to "en",
        "typing.quickLayouts" to listOf("en", "ru"),
        "typing.quickLayoutSwipe" to true,
        "typing.keyboardHeight" to "normal",
        "typing.deleteWordsDelay" to 400,
        "typing.deleteWordsSpeedup" to 20,
        "typing.holdDelayCustom" to 500,
        "typing.swiftKeyLayout" to true,
        "speech.spoken" to "es",
    )

    @Test fun automaticOffAndOrderedLayoutsAreIncludedAsChanges() {
        val preview = PreferenceTransfer.preview(mapOf(
            "speech.spoken" to null,
            "typing.quickLayoutSwipe" to false,
            "typing.quickLayouts" to listOf("ru", "en", "no"),
        ), current)

        assertEquals(mapOf(
            "speech.spoken" to null,
            "typing.quickLayoutSwipe" to false,
            "typing.quickLayouts" to "ru,en,nb",
        ), preview.changes)
        assertEquals(emptyMap<String, Skip>(), preview.skipped)
    }

    @Test fun availabilityUsesTheProposedSwitchesRegardlessOfFileOrder() {
        val preview = PreferenceTransfer.preview(linkedMapOf(
            "typing.layout" to "ar",
            "typing.quickLayouts" to listOf("en", "ko"),
            "typing.arabicLayout" to true,
        ), current)

        assertEquals(mapOf("typing.layout" to "ar", "typing.arabicLayout" to true), preview.changes)
        assertEquals(mapOf("typing.quickLayouts" to Skip.Unavailable), preview.skipped)
    }

    @Test fun excludedInvalidAndUnchangedFieldsHaveNoWrites() {
        val preview = PreferenceTransfer.preview(mapOf(
            "speech.fastEnglish" to true,
            "speech.vocabularyTerms" to "private",
            "typing.preferenceTransfer" to true,
            "typing.quickLayouts" to listOf("no", "nb"),
            "speech.clean" to "false",
            "typing.layout" to "en",
        ), current)

        assertEquals(emptyMap<String, Any?>(), preview.changes)
        assertEquals(mapOf(
            "speech.fastEnglish" to Skip.Unknown,
            "speech.vocabularyTerms" to Skip.Unknown,
            "typing.preferenceTransfer" to Skip.Unknown,
            "typing.quickLayouts" to Skip.Invalid,
            "speech.clean" to Skip.Invalid,
            "typing.layout" to Skip.Unchanged,
        ), preview.skipped)
    }

    @Test fun acceptsNumericPresetAndForkBooleansIncludingExplicitFalse() {
        val preview = PreferenceTransfer.preview(mapOf(
            "typing.keyboardHeight" to "tall",
            "typing.deleteWordsDelay" to 600,
            "typing.deleteWordsSpeedup" to 25,
            "typing.holdDelay" to "custom",
            "typing.holdDelayCustom" to 350,
            "typing.holdSpace" to "languages",
            "typing.capitalizeSelectedText" to true,
            "typing.letterHoldEditing" to true,
            "typing.enterHoldQuickActions" to true,
            "typing.hideIdleActions" to true,
            "typing.swiftKeyLayout" to false,
            "speech.style" to "Casual",
            "speech.clean" to false,
        ), current)

        assertEquals(mapOf(
            "typing.keyboardHeight" to "tall",
            "typing.deleteWordsDelay" to 600,
            "typing.deleteWordsSpeedup" to 25,
            "typing.holdDelay" to "custom",
            "typing.holdDelayCustom" to 350,
            "typing.holdSpace" to "languages",
            "typing.capitalizeSelectedText" to true,
            "typing.letterHoldEditing" to true,
            "typing.enterHoldQuickActions" to true,
            "typing.hideIdleActions" to true,
            "typing.swiftKeyLayout" to false,
            "speech.style" to "Casual",
            "speech.clean" to false,
        ), preview.changes)
        assertEquals(emptyMap<String, Skip>(), preview.skipped)
    }

    @Test fun missingFieldsInOlderFilesAreIgnored() {
        val preview = PreferenceTransfer.preview(mapOf("speech.clean" to false), current)
        assertEquals(mapOf("speech.clean" to false), preview.changes)
        assertEquals(emptyMap<String, Skip>(), preview.skipped)
    }

    @Test fun rejectsOutOfRangeAndMalformedNumbersAndSkipsExcludedSwitches() {
        val preview = PreferenceTransfer.preview(mapOf(
            "typing.deleteWordsDelay" to 100,
            "typing.deleteWordsSpeedup" to 99,
            "typing.holdDelayCustom" to "500",
            "typing.holdDelay" to 500,
            "typing.keyboardHeight" to "huge",
            "typing.voiceOnly" to true,
            "typing.clipboardHistory" to false,
            "typing.preferenceTransfer" to false,
            "speech.fastEnglish" to true,
        ), current)

        assertEquals(emptyMap<String, Any?>(), preview.changes)
        assertEquals(mapOf(
            "typing.deleteWordsDelay" to Skip.Invalid,
            "typing.deleteWordsSpeedup" to Skip.Invalid,
            "typing.holdDelayCustom" to Skip.Invalid,
            "typing.holdDelay" to Skip.Invalid,
            "typing.keyboardHeight" to Skip.Invalid,
            "typing.voiceOnly" to Skip.Unknown,
            "typing.clipboardHistory" to Skip.Unknown,
            "typing.preferenceTransfer" to Skip.Unknown,
            "speech.fastEnglish" to Skip.Unknown,
        ), preview.skipped)
    }
}
