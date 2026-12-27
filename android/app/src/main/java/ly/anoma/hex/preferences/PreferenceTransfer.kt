package ly.anoma.hex.preferences

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HeldDeleteWords
import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.keyboard.HoldSpace
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.Style
import ly.anoma.hex.typing.TypingPreferences
import org.json.JSONArray
import org.json.JSONObject

internal object PreferenceTransfer {
    private const val LIMIT = 65536
    private class Field(
        val label: Int,
        val read: (TypingPreferences, SpeechPreferences) -> Any?,
        val accepts: (Any?) -> Boolean,
    )

    private fun typing(
        key: String, label: Int, accepts: (Any?) -> Boolean = { it is Boolean },
        read: (TypingPreferences) -> Any?,
    ) = "typing.$key" to Field(label, { prefs, _ -> read(prefs) }, accepts)

    private fun speech(
        key: String, label: Int, accepts: (Any?) -> Boolean = { it is Boolean },
        read: (SpeechPreferences) -> Any?,
    ) = "speech.$key" to Field(label, { _, prefs -> read(prefs) }, accepts)

    // Add a setting here only when importing it can safely use PortableStore and the existing change handlers.
    // Keys after the group prefix are the PortableStore keys used by the preference getters and setters.
    private val fields = linkedMapOf(
        typing(TypingPreferences.LAYOUT, R.string.settings_keyboard_layout,
            { it == null || (it is String && Spoken.matching(it) != null) }) { it.layout?.layoutCode },
        typing(TypingPreferences.QUICK_LAYOUTS, R.string.transfer_quick_layouts, ::validQuickLayouts) {
            it.quickLayouts.map(Spoken::layoutCode)
        },
        typing(TypingPreferences.QUICK_LAYOUT_SWIPE, R.string.space_swipe_layouts) { it.quickLayoutSwipe },
        typing(TypingPreferences.RUSSIAN_SWIPE, R.string.russian_swipe) { it.russianSwipe },
        typing(TypingPreferences.ARABIC_LAYOUT, R.string.arabic_layout) { it.arabicLayout },
        typing(TypingPreferences.KOREAN_LAYOUT, R.string.korean_layout) { it.koreanLayout },
        typing(TypingPreferences.HEIGHT, R.string.settings_keyboard_height,
            { value -> KeyboardHeight.entries.any { it.key == value } }) { it.height.key },
        typing("autoCapitalize", R.string.settings_auto_capitalisation) { it.autoCapitalize },
        typing("autocorrect", R.string.settings_autocorrect) { it.autocorrect },
        typing("spatial", R.string.settings_spatial) { it.spatial },
        typing("swipe", R.string.settings_swipe) { it.swipe },
        typing(TypingPreferences.SUGGEST_SWEAR_WORDS, R.string.settings_swear_words) { it.suggestSwearWords },
        typing("popups", R.string.settings_popups) { it.popups },
        typing("haptics", R.string.settings_haptics) { it.haptics },
        typing("letterSymbols", R.string.letter_symbols) { it.letterSymbols },
        typing(TypingPreferences.NUMBER_ROW, R.string.number_row) { it.numberRow },
        typing(TypingPreferences.LOCAL_CURRENCY, R.string.local_currency) { it.localCurrency },
        typing(TypingPreferences.EMOJI_SUGGESTIONS, R.string.emoji_suggestions) { it.emojiSuggestions },
        typing(TypingPreferences.EMOJI_SEARCH, R.string.emoji_search) { it.emojiSearch },
        typing(TypingPreferences.KEYBOARD_TOOLS, R.string.keyboard_tools) { it.keyboardTools },
        typing(TypingPreferences.ENTER_HOLD_QUICK_ACTIONS, R.string.enter_hold_quick_actions) { it.enterHoldQuickActions },
        typing(TypingPreferences.HIDE_IDLE_ACTIONS, R.string.hide_idle_actions) { it.hideIdleActions },
        typing(TypingPreferences.SMART_QUOTES, R.string.smart_quotes) { it.smartQuotes },
        typing("capitalizeSelectedText", R.string.capitalize_selected_text) { it.capitalizeSelectedText },
        typing(TypingPreferences.LETTER_HOLD_EDITING, R.string.letter_hold_editing) { it.letterHoldEditing },
        typing(TypingPreferences.SWIPE_DELETE_LETTERS, R.string.swipe_delete_letters) { it.swipeDeleteLetters },
        typing(TypingPreferences.DELETE_WORDS, R.string.delete_words) { it.deleteWords },
        typing(TypingPreferences.DELETE_WORDS_DELAY, R.string.delete_words_delay,
            { it is Int && it == HeldDeleteWords.clampDelay(it) }) { it.deleteWordsDelay },
        typing(TypingPreferences.DELETE_WORDS_SPEEDUP, R.string.delete_words_speedup,
            { it is Int && it == HeldDeleteWords.clampSpeedup(it) }) { it.deleteWordsSpeedup },
        typing(TypingPreferences.HOLD_DELAY, R.string.hold_delay,
            { value -> HoldDelay.entries.any { it.key == value } }) { it.holdDelay.key },
        typing(TypingPreferences.HOLD_DELAY_CUSTOM, R.string.hold_delay_custom,
            { it is Int && it == HoldDelay.clampCustom(it) }) { it.holdDelayCustom },
        typing(TypingPreferences.HOLD_SPACE, R.string.hold_space,
            { value -> HoldSpace.entries.any { it.key == value } }) { it.holdSpace.key },
        typing(TypingPreferences.MARKS_TAKE_FIX_SPACE, R.string.marks_take_fix_space) { it.marksTakeFixSpace },
        typing(TypingPreferences.MARKS_KEEP_SPACE, R.string.marks_keep_space) { it.marksKeepSpace },
        typing(TypingPreferences.HOLD_CLICK, R.string.hold_click) { it.holdClick },
        typing(TypingPreferences.CLOSING_QUOTE_TAKES_SPACE, R.string.closing_quote_takes_space) { it.closingQuoteTakesSpace },
        typing(TypingPreferences.SWIFTKEY_LAYOUT, R.string.swiftkey_layout) { it.swiftKeyLayout },
        typing(TypingPreferences.COMPACT_GERMAN, R.string.compact_german) { it.compactGerman },
        typing(TypingPreferences.LEARN_WORDS, R.string.learn_words) { it.learnWords },
        typing(TypingPreferences.ADAPTIVE_TOUCH, R.string.adaptive_touch) { it.adaptiveTouch },
        typing(TypingPreferences.TEST_KEYBOARD_ON_HOME, R.string.test_keyboard_on_home) { it.testKeyboardOnHome },
        speech("spoken", R.string.settings_dictation_language,
            { it == null || (it is String && DictationLanguage.matching(it) != null) }) { it.language?.code },
        speech("style", R.string.settings_style, { value -> Style.entries.any { it.name == value } }) { it.style.name },
        speech("clean", R.string.settings_clean) { it.clean },
        speech("lowercase", R.string.dictation_lowercase) { it.lowercase },
        speech("endWithPeriod", R.string.dictation_end_with_period) { it.endWithPeriod },
        speech("formatLists", R.string.dictation_format_lists) { it.formatLists },
        speech("spokenPunctuation", R.string.dictation_spoken_punctuation) { it.spokenPunctuation },
        speech("listenForLanguage", R.string.listen_for_language) { it.listenForLanguage },
        speech("learnFixes", R.string.learn_fixes) { it.learnFixes },
    )

    private fun validQuickLayouts(value: Any?): Boolean {
        if (value !is List<*> || value.size !in 2..4) return false
        val layouts = value.map { Spoken.matching(it as? String) ?: return false }
        return layouts.distinct().size == layouts.size
    }

    enum class Skip { Unknown, Invalid, Unavailable, Unchanged }
    data class Preview(val changes: Map<String, Any?>, val skipped: Map<String, Skip>)

    fun label(key: String): Int? = fields[key]?.label

    fun snapshot(context: Context): Map<String, Any?> {
        val typing = TypingPreferences(context)
        val speech = SpeechPreferences(context)
        return fields.mapValues { (_, field) -> field.read(typing, speech) }
    }

    fun encode(context: Context): ByteArray {
        val prefs = JSONObject()
        snapshot(context).forEach { (key, value) -> prefs.put(key, when (value) {
            null -> JSONObject.NULL
            is List<*> -> JSONArray(value)
            else -> value
        }) }
        return JSONObject().put("version", 1).put("preferences", prefs).toString(2).toByteArray(StandardCharsets.UTF_8)
    }

    private fun readValue(reader: JsonReader, depth: Int = 0): Any? {
        require(depth <= 8)
        return when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                val result = linkedMapOf<String, Any?>()
                reader.beginObject()
                while (reader.hasNext()) {
                    val key = reader.nextName()
                    require(!result.containsKey(key))
                    result[key] = readValue(reader, depth + 1)
                }
                reader.endObject(); result
            }
            JsonToken.BEGIN_ARRAY -> {
                val result = mutableListOf<Any?>()
                reader.beginArray()
                while (reader.hasNext()) result.add(readValue(reader, depth + 1))
                reader.endArray(); result
            }
            JsonToken.STRING -> reader.nextString()
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.NULL -> { reader.nextNull(); null }
            JsonToken.NUMBER -> reader.nextString().let { NumberValue(it) }
            else -> error("Invalid JSON")
        }
    }
    private data class NumberValue(val text: String)

    fun parse(input: InputStream, context: Context): Preview {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= LIMIT)
            output.write(buffer, 0, count)
        }
        val bytes = output.toByteArray()
        val decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val root = JsonReader(InputStreamReader(bytes.inputStream(), decoder)).use { reader ->
            reader.isLenient = false
            val value = readValue(reader)
            require(reader.peek() == JsonToken.END_DOCUMENT)
            value as? Map<*, *> ?: error("Invalid document")
        }
        require(root["version"] == NumberValue("1"))
        val prefs = root["preferences"] as? Map<*, *> ?: error("Missing preferences")
        return preview(prefs, snapshot(context))
    }

    internal fun preview(prefs: Map<*, *>, current: Map<String, Any?>): Preview {
        val changes = linkedMapOf<String, Any?>()
        val skipped = linkedMapOf<String, Skip>()
        prefs.forEach { (rawKey, rawValue) ->
            val key = rawKey as? String ?: error("Invalid key")
            val field = fields[key]
            if (field == null) { skipped[key] = Skip.Unknown; return@forEach }
            // Keep an unrepresentable number distinct from JSON null (Automatic).
            val value = if (rawValue is NumberValue) rawValue.text.toIntOrNull() ?: rawValue else rawValue
            if (!field.accepts(value)) { skipped[key] = Skip.Invalid; return@forEach }
            val canonical = when (key) {
                "typing.layout" -> Spoken.matching(value as String?)?.layoutCode
                "speech.spoken" -> DictationLanguage.matching(value as String?)?.code
                "typing.quickLayouts" -> (value as List<*>).map { Spoken.matching(it as String)!!.layoutCode }
                else -> value
            }
            if (current[key] == canonical) { skipped[key] = Skip.Unchanged; return@forEach }
            changes[key] = if (canonical is List<*>) canonical.joinToString(",") else canonical
        }
        val available = Spoken.available(
            (changes["typing.arabicLayout"] as? Boolean) ?: (current["typing.arabicLayout"] as Boolean),
            (changes["typing.koreanLayout"] as? Boolean) ?: (current["typing.koreanLayout"] as Boolean))
        listOf("typing.layout", "typing.quickLayouts").forEach { key ->
            val value = changes[key]
            val codes = when (value) { is String -> value.split(','); else -> emptyList() }
            if (codes.any { Spoken.matching(it) !in available }) {
                changes.remove(key)
                skipped[key] = Skip.Unavailable
            }
        }
        return Preview(changes, skipped)
    }
}
