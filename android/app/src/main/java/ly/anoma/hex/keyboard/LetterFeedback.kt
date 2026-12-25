package ly.anoma.hex.keyboard

import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.speech.LetterCase
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Hold callouts may extend above the input window without taking focus from the editor. */
internal class LetterFeedback(private val host: ViewGroup, private val paints: KeyPaints) {
    sealed interface Choice {
        data class Character(val text: String) : Choice
        data class Edit(val action: LetterHoldAction) : Choice
        data class QuickAction(val icon: Int, val run: () -> Unit) : Choice
        data object Empty : Choice
    }

    private val context = host.context
    private fun dp(n: Int) = (context.resources.displayMetrics.density * n).roundToInt()
    private fun face(color: Int, radius: Int, border: Boolean = false) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        if (border) setStroke(dp(1), paints.popupRim)
    }
    private var panel: LinearLayout? = null
    private var popup: PopupWindow? = null
    private val detachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) { clear() }
    }
    // While a held key's list is open the keys behind it fade, as Gboard's do, so the list's edges never
    // sit against half a key.
    private val scrim = View(context).apply {
        setBackgroundColor(context.getColor(R.color.keyboard)); alpha = 0.67f
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var dimmed = false
    // The options shown, nearest the key first; a held key's options are chosen by sliding.
    private var rows: List<List<Choice>> = emptyList()
    private var row = 0
    private var index = 0
    private var geometry: HoldGeometry? = null
    private var viewportLeft = 0
    private var viewportTop = 0
    private var holding = false
    private var strict = false
    private val pad get() = dp(3)
    private val rowHeight get() = dp(36)
    val choosing get() = holding
    fun selected() = rows.getOrNull(row)?.getOrNull(index)
    fun clear() {
        popup?.dismiss(); popup = null
        panel?.let { host.overlay.remove(it) }; panel = null; rows = emptyList(); holding = false; strict = false; geometry = null
        host.removeOnAttachStateChangeListener(detachListener)
        if (dimmed) { host.overlay.remove(scrim); dimmed = false }
    }
    /** A key the keys were drawn again without, while its finger was down, has nothing to show a pop-up over. */
    private fun inHost(key: View): Boolean {
        var parent = key.parent
        while (parent != null) { if (parent === host) return true; parent = parent.parent }
        return false
    }
    /** The key's pop-up: one option shows the letter above the finger; more are a held key's list in one
     * row, the first under the finger and the rest reading away from the nearer edge. */
    fun present(key: View, options: List<String>) =
        show(key, listOf(options.map { Choice.Character(it) }), 0, options.size > 1)
    /** A held key's options in rows, the first row nearest the key, with [default] of it under the finger;
     * held with a single option, that option still types on lifting. */
    fun hold(key: View, options: List<List<String>>, default: Int = 0, ordered: Boolean = false,
             action: LetterHoldAction? = null, baseLetter: String? = null) {
        show(key, holdChoices(options, default, action, baseLetter), default, true, ordered)
    }
    fun holdActions(key: View, actions: List<List<Choice>>) {
        // Anchor the last primary slot near Enter. Optional entries must not move the other icons.
        show(key, actions, actions.first().lastIndex, true, ordered = true, strictActions = true)
    }
    /** [ordered]: a one-row list keeps its order left to right wherever the key is (SwiftKey layout's period, whose
     * flicks pick by direction), instead of reading away from the nearer edge. */
    private fun show(key: View, options: List<List<Choice>>, default: Int, hold: Boolean, ordered: Boolean = false, strictActions: Boolean = false) {
        clear()
        if (key.width <= 0 || key.height <= 0 || options.firstOrNull().isNullOrEmpty() || !inHost(key)) return
        val width = host.width - host.paddingLeft - host.paddingRight
        val height = host.height - host.paddingTop - host.paddingBottom
        viewportLeft = host.paddingLeft
        viewportTop = host.paddingTop
        val r = Rect(0, 0, key.width, key.height)
        host.offsetDescendantRectToMyCoords(key, r)
        r.offset(-viewportLeft, -viewportTop)
        val edge = dp(4)
        val auto = hold && !ordered && options.size == 1 && options[0].size > 1
        val comfortableCell = dp(36)
        val wrap = auto && shouldWrapHold(options[0].size, width - 2 * (edge + pad), comfortableCell)
        val target = when {
            !hold -> key.width + dp(6)
            wrap -> key.width.coerceIn(comfortableCell, dp(38))
            else -> key.width.coerceIn(dp(28), dp(38))
        }
        val menu = holdRows(options, default, wrap, auto && r.centerX() > width * .52)
        val screenLocation = if (hold) IntArray(2).also(host::getLocationOnScreen) else null
        val minTop = if (screenLocation != null) {
            val visible = Rect().also(host::getWindowVisibleDisplayFrame)
            minOf(0, visible.top - screenLocation[1] - viewportTop)
        } else 0
        val layout = holdGeometry(menu.rows.map { it.size }, menu.defaultIndex, width, height,
            r.centerX(), r.top, target, rowHeight, pad, edge, dp(2), menu.alignRight, minTop) ?: return
        rows = menu.rows
        geometry = layout
        holding = hold; strict = strictActions; row = 0; index = if (strict) -1 else layout.defaultIndex
        val cell = layout.cell
        val textPixels = minOf(
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, if (hold) 21f else 27f, context.resources.displayMetrics),
            cell.toFloat(), layout.rowHeight.toFloat(),
        )
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = face(paints.popup, 10, true); setPadding(layout.pad, layout.pad, layout.pad, layout.pad)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        for (line in rows.asReversed()) bar.addView(LinearLayout(context).apply {
            gravity = if (layout.alignRight) Gravity.RIGHT else Gravity.LEFT
            for (choice in line) {
                val view = when (choice) {
                    is Choice.Character -> TextView(context).apply {
                        text = choice.text; gravity = Gravity.CENTER; setTextColor(paints.ink)
                        useInter(500); includeFontPadding = false
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, textPixels)
                    }
                    Choice.Empty -> View(context)
                    is Choice.Edit, is Choice.QuickAction -> FrameLayout(context).apply {
                        val resource = when (choice) { is Choice.Edit -> choice.action.iconRes; is Choice.QuickAction -> choice.icon; else -> error("icon") }
                        val icon = ImageView(context).apply { setImageResource(resource) }
                        val size = minOf(cell, layout.rowHeight, dp(20))
                        addView(icon, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
                    }
                }
                addView(view, LinearLayout.LayoutParams(cell, -1))
            }
        }, LinearLayout.LayoutParams(-1, layout.rowHeight))
        panel = bar; highlight()
        bar.measure(View.MeasureSpec.makeMeasureSpec(layout.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(layout.height, View.MeasureSpec.EXACTLY))
        val left = viewportLeft + layout.left
        val top = viewportTop + layout.top
        bar.layout(left, top, left + layout.width, top + layout.height)
        if (hold) { scrim.layout(0, 0, host.width, host.height); host.overlay.add(scrim); dimmed = true }
        if (screenLocation != null && top < 0) {
            val window = PopupWindow(bar, layout.width, layout.height, false).apply {
                isTouchable = false
                isClippingEnabled = false
                setIsLaidOutInScreen(true)
            }
            try {
                window.showAtLocation(host, Gravity.TOP or Gravity.LEFT, screenLocation[0] + left, screenLocation[1] + top)
                popup = window
                host.addOnAttachStateChangeListener(detachListener)
            } catch (_: WindowManager.BadTokenException) {
                // The input window closed before Android could attach the callout.
                clear()
            }
        } else {
            host.overlay.add(bar)
        }
    }
    /** The finger moved to ([x], [y]) in the host's coordinates: the option under it, the nearest row's below the list. */
    fun move(x: Float, y: Float) {
        if (!holding) return
        val layout = geometry ?: return
        val hit = if (strict) layout.strictHit(x - viewportLeft, y - viewportTop) else layout.hit(x - viewportLeft, y - viewportTop)
        val (nextRow, next) = hit?.takeUnless { (r, c) -> rows[r][c] == Choice.Empty } ?: (0 to -1)
        if (row != nextRow || index != next) { row = nextRow; index = next; highlight() }
    }
    private fun highlight() {
        val bar = panel ?: return
        for ((r, line) in rows.withIndex()) {
            val cells = bar.getChildAt(rows.lastIndex - r) as LinearLayout
            for (i in line.indices) {
                val view = cells.getChildAt(i)
                val on = holding && r == row && i == index
                val ink = if (on) paints.choiceInk else paints.ink
                view.background = if (on) face(paints.choice, 7) else null
                when (view) {
                    is TextView -> view.setTextColor(ink)
                    is FrameLayout -> (view.getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(ink)
                }
            }
        }
    }
    companion object {
        internal fun holdChoices(options: List<List<String>>, default: Int, action: LetterHoldAction?,
                                 baseLetter: String?): List<List<Choice>> {
            val choices = options.map { line -> line.map { Choice.Character(it) } }
            if (action == null) return choices
            val first = choices.firstOrNull().orEmpty().ifEmpty {
                listOf(Choice.Character(baseLetter ?: return choices))
            }
            val afterDefault = default.coerceIn(first.indices) + 1
            val edited = first.take(afterDefault) + Choice.Edit(action) + first.drop(afterDefault)
            return listOf(edited) + choices.drop(1)
        }

        private val accents = mapOf('e' to "eèéêëēėę", 'a' to "aàáâäæãåā", 'i' to "iìíîïīį",
            'o' to "oôöòóœøōõ", 'u' to "uûüùúū", 'y' to "yÿ", 'n' to "nñń", 'c' to "cçćč",
            's' to "sßśš", 'z' to "zžźż", 'l' to "lł", 'ñ' to "ñn")
        /** Apple's Arabic callouts (iOS 26.5 simulator, iPhone Hex's Arabic): ا has أ إ آ, ي and ى have ئ, و has ؤ,
         * ه has ة, ء has the four seats, and ل has لا. A letter not listed holds nothing. */
        private val arabicHolds = mapOf(
            'ا' to listOf("ا", "أ", "إ", "آ"),
            'ي' to listOf("ي", "ئ"),
            'ى' to listOf("ى", "ئ"),
            'و' to listOf("و", "ؤ"),
            'ه' to listOf("ه", "ة"),
            'ء' to listOf("ء", "أ", "إ", "ؤ", "ئ"),
            'ل' to listOf("ل", "لا"),
        )
        fun options(c: Char, language: String): List<String> {
            // Türkçe's I is ı's capital and İ is i's, so a shifted key still finds its own holds.
            val lower = LetterCase.lower(c, language)
            // Labs › Keyboard › Arabic layout: the hamza seats and the forms Arabic writes a letter in, as Apple's
            // Arabic keyboard holds them (iPhone Hex's Arabic, #2433). Arabic has no capitals, and لا is a form of
            // its own rather than two letters.
            if (language == "ar") return arabicHolds[lower].orEmpty()
            val raw = when (language) {
                "es" -> when (lower) {
                    'a' -> "aáàäâãåąæāª"; 'e' -> "eéèëêęėē"; 'i' -> "iíïìîįī"; 'o' -> "oóòöôõøœōº"; 'u' -> "uúüùûū"; else -> accents[lower]
                }
                "nb" -> when (lower) {
                    'a' -> "aàáâäãā"; 'o' -> "oôöòóœōõ"; 'æ' -> "æä"; 'ø' -> "øö"; else -> accents[lower]
                }
                // Gboard's French and Italian long-press lists (Pixel 8 emulator, black box), most used first;
                // the apostrophe key holds the typographic quotes Gboard offers there.
                "fr" -> when (lower) {
                    'a' -> "aàâæáäãåāª"; 'e' -> "eéèêëēęė"; 'i' -> "iîïìíīįĩ"; 'o' -> "oôœöòóõøōº"; 'u' -> "uùûüúūũ"
                    'y' -> "yÿ"; 'c' -> "cçćč"; 'n' -> "nñ"; 's' -> "sß"; '\'' -> "'’‘‚‹›"; else -> null
                }
                "it" -> when (lower) {
                    'a' -> "aàáâäæãåāª"; 'e' -> "eèéêëęėē"; 'i' -> "iìíîïĩīį"; 'o' -> "oòóôöõøœōº"; 'u' -> "uùúûüũū"
                    'c' -> "cçčć"; 'n' -> "nñ"; 's' -> "sß"; else -> null
                }
                "de" -> when (lower) {
                    'a' -> "aàáâæãåā"; 'o' -> "oôòóœøōõ"; 'u' -> "uûùúū"; else -> accents[lower]
                }
                // Labs › Keyboard › Compact German layout: no umlaut keys, so each umlaut is its letter's first hold.
                KeyboardLetters.COMPACT_GERMAN -> when (lower) {
                    'a' -> "aäàáâæãåā"; 'o' -> "oöôòóœøōõ"; 'u' -> "uüûùúū"; else -> accents[lower]
                }
                // iPhone Hex's Portuguese long presses (KeyboardLanguage.swift), Portugal's and Brazil's
                // letters first; other letters hold nothing.
                "pt" -> when (lower) {
                    'a' -> "aáãàâäåæª"; 'e' -> "eéêèęėēë"; 'i' -> "iíîìïįī"; 'o' -> "oôóõòöœøōº"; 'u' -> "uúüùûū"
                    'c' -> "cç"; 'n' -> "nñ"; else -> null
                }
                // ЙЦУКЕН's two letters without keys of their own, held as on iPhone Hex.
                "ru" -> when (lower) { 'е' -> "её"; 'ь' -> "ьъ"; else -> null }
                // iPhone Hex's Hungarian holds (KeyboardLanguage.swift), the same on QWERTZ and QWERTY: its own
                // accent right after the base (ó ö ő on o, ú ü ű on u), then the neighbouring Latin ones. Its
                // consonants hold nothing.
                "hu", KeyboardLetters.HUNGARIAN_QWERTY -> when (lower) {
                    'a' -> "aáàâäæãåąā"; 'e' -> "eéèêëěėęē"; 'i' -> "iíîïìįī"; 'o' -> "oóöőôòõœøō"; 'u' -> "uúüűûùū"
                    else -> null
                }
                // iPhone Hex's Svenska holds (KeyboardLanguage.swift), Apple's Swedish options: each letter's own
                // accents, Ö holding Ø and Ä holding Æ, and the other consonants nothing. No danish ä on a, since
                // Swedish has ä's own key.
                "sv" -> when (lower) {
                    'a' -> "aáàâãāạæ"; 'e' -> "eêëéèēẽėęǝẹ"; 'i' -> "iïíìîĩīị"; 'o' -> "oőọȯøōôóœòõ"
                    'u' -> "uụūûúüùũů"; 'y' -> "yẏȳŷýÿỳỹẙɏ"; 't' -> "tŧțṱṯþ"; 's' -> "sßśšŝṣș"
                    'd' -> "dđðḓď"; 'g' -> "gǥǧģ"; 'k' -> "kǩḵķ"; 'l' -> "lł"; 'ö' -> "öø"; 'ä' -> "äæ"
                    'z' -> "zžʒǯ"; 'c' -> "cçčĉ"; 'n' -> "nñňṋṉŋ"
                    else -> null
                }
                // Türkçe: the circumflex first, then the other i, then loanwords' accents. ğ, ü, ş, ö and ç have
                // keys of their own, so they hold nothing and no vowel or consonant offers them again.
                "tr" -> when (lower) {
                    'a' -> "aâäàáãåæ"; 'e' -> "eêëèéə"; 'ı' -> "ıiîïìí"; 'i' -> "iîıïìí"; 'o' -> "oôœòóõø"
                    'u' -> "uûùúū"; 'c' -> "cćč"; 's' -> "sßśš"; 'n' -> "nñń"; 'y' -> "yÿ"; 'z' -> "zžźż"; 'l' -> "lł"
                    else -> null
                }
                // Ελληνικά: each vowel's tonos form, ι and υ also with the diaeresis and with both. ΐ and ΰ have no
                // capital, so a shifted key leaves them out. The consonants hold nothing (ς has its own key).
                "el" -> when (lower) {
                    'α' -> "αά"; 'ε' -> "εέ"; 'η' -> "ηή"; 'ο' -> "οό"; 'ω' -> "ωώ"
                    'ι' -> if (c.isUpperCase()) "ιίϊ" else "ιίϊΐ"
                    'υ' -> if (c.isUpperCase()) "υύϋ" else "υύϋΰ"
                    else -> null
                }
                else -> accents[lower]
            }
            return raw.orEmpty().map { (if (c.isUpperCase()) (if (it == 'ß') 'ẞ' else LetterCase.upper(it, language)) else it).toString() }
        }

        /** What a held letter offers: on row 1 its digit first, under the finger (Gboard types the digit
         * when a held q to p lifts), then its accents with the letter itself. With [symbolsOnLetters], a
         * letter with no digit to show offers its symbol first instead: Gboard's on the second and third
         * rows. On the top row, while the number row holds its digit, Gboard's set only fills in for a
         * letter with no home- or bottom-row symbol of its own. [currency] is Labs › Keyboard › Local
         * currency's symbol, which takes $'s place on d as it does on the ?123 page. With [swiftKey] (Labs ›
         * Keyboard › SwiftKey layout) the symbol is SwiftKey's instead ([swiftKeySymbol]), the digit still first. Russian keeps Е/Ё before its top-row symbol. */
        fun holds(c: Char, language: String, digit: Char?, symbolsOnLetters: Boolean = false,
                  topRow: Boolean = false, currency: Char? = null, swiftKey: Boolean = false): List<String> {
            val accents = options(c, language)
            if (digit != null) return listOf(digit.toString()) + accents
            val symbol = holdSymbol(c, language, symbolsOnLetters, topRow, currency, swiftKey) ?: return accents
            // Keep the Russian Е/Ё hold in its existing order when the separate number row frees this slot.
            return if (language == "ru" && accents.isNotEmpty()) accents + symbol.toString()
                else listOf(symbol.toString()) + accents
        }

        // Match the shared letter slots to English QWERTY, with explicit choices for the extra Russian keys.
        // Leave Ь for its existing Ъ hold.
        private val russianSymbolKeys = "йцукенгшщзфывапролдячсмит".zip("qwertyuiopasdfghjklzxcvbn").toMap()
        private val russianExtraSymbols = mapOf('х' to '№', 'ж' to '«', 'э' to '»', 'б' to '?', 'ю' to '!')

        fun holdSymbol(c: Char, language: String, symbolsOnLetters: Boolean, topRow: Boolean,
                       currency: Char?, swiftKey: Boolean): Char? {
            if (!swiftKey && !symbolsOnLetters) return null
            val key = if (language == "ru") {
                val lower = c.lowercaseChar()
                russianExtraSymbols[lower]?.let { return it }
                russianSymbolKeys[lower] ?: return null
            } else c
            return if (swiftKey) swiftKeySymbol(key, topRow, currency) else letterSymbol(key, topRow, currency)
        }

        // Gboard's symbols on the second and third letter rows, the same the ?123 page draws there, keyed
        // by letter so every layout keeps them wherever it draws that letter. A row-1 letter with none of
        // its own keeps the digit Hex already offers. Español's tenth home-row key, ñ, holds Gboard's /.
        private val letterSymbols = mapOf('a' to '@', 's' to '#', 'd' to '$', 'f' to '_', 'g' to '&',
            'h' to '-', 'j' to '+', 'k' to '(', 'l' to ')', 'ñ' to '/', 'z' to '*', 'x' to '"', 'c' to '\'',
            'v' to ':', 'b' to ';', 'n' to '!', 'm' to '?')
        // Gboard's top row, which the number row leaves without digits. Keyed by letter too, but offered
        // only while the letter is drawn on row 1, so AZERTY's q/w and QWERTZ's y keep none where their
        // layouts draw them lower. Türkçe Q draws dotless ı where QWERTY draws i, so it holds i's symbol; its
        // shifted I already finds it as i.
        private val topRowSymbols = mapOf('q' to '%', 'w' to '\\', 'e' to '|', 'r' to '=', 't' to '[',
            'y' to ']', 'u' to '<', 'i' to '>', 'ı' to '>', 'o' to '{', 'p' to '}')
        fun letterSymbol(c: Char, topRow: Boolean = false, currency: Char? = null): Char? {
            val lower = c.lowercaseChar()
            // A local currency replaces Gboard's $ on d, as it does on the ?123 page's own key.
            if (lower == 'd' && currency != null) return currency
            return letterSymbols[lower] ?: (if (topRow) topRowSymbols[lower] else null)
        }

        // Labs › Keyboard › SwiftKey layout: Microsoft SwiftKey's held symbols (English QWERTY, Android), keyed by
        // letter as Gboard's are. The top row's are offered only while the number row shows the digits; otherwise
        // row 1 keeps its digit, as SwiftKey's does.
        private val swiftKeySymbols = mapOf('a' to '@', 's' to '#', 'd' to '&', 'f' to '*', 'g' to '-',
            'h' to '+', 'j' to '=', 'k' to '(', 'l' to ')', 'z' to '_', 'x' to '$', 'c' to '"',
            'v' to '\'', 'b' to ':', 'n' to ';', 'm' to '/')
        private val swiftKeyTopRow = mapOf('q' to '%', 'w' to '^', 'e' to '~', 'r' to '|', 't' to '[',
            'y' to ']', 'u' to '<', 'i' to '>', 'ı' to '>', 'o' to '{', 'p' to '}')
        /** A letter's SwiftKey symbol; [topRow] while the letter is drawn on row 1 beside the number row. A local
         * currency takes $'s place on x, as it does on the 123 page. */
        fun swiftKeySymbol(c: Char, topRow: Boolean = false, currency: Char? = null): Char? {
            val lower = c.lowercaseChar()
            if (lower == 'x' && currency != null) return currency
            return swiftKeySymbols[lower] ?: (if (topRow) swiftKeyTopRow[lower] else null)
        }

        // Gboard's held symbols (Pixel 8 emulator, API 36, black box): the option Gboard selects first,
        // then the rest left to right. Digits offer themselves first. Each key here is drawn on one of the
        // two symbol pages, < and > as the =< page's keys beside space; ? and ! hold Spanish's ¿ and ¡,
        // which neither page has a key of its own for.
        private val symbols = mapOf('1' to "1½⅓¼⅕⅙⅐⅛⅑⅒", '2' to "2⅔⅖", '3' to "3⅗¾⅜", '4' to "4⅘", '5' to "5⅝⅚",
            '7' to "7⅞", '0' to "0∅ⁿ", '#' to "№", '$' to "¢€£₹¥₱₺", '-' to "_—–·", '+' to "±", '(' to "<[{",
            ')' to ">]}", '*' to "†★‡", '"' to "”„“«»", '\'' to "’‚‘‹›", '!' to "¡", '?' to "¿‽", '.' to "…",
            '%' to "‰℅", '^' to "↑←↓→", '=' to "≠∞≈", '<' to "≤«‹⟨", '>' to "≥⟩»›", '•' to "♪♣♠♥♦")
        /** A symbol key's held options. With a Labs local currency in [currency]'s place, that key offers the
         * $ it replaced first and the list has no duplicate of itself. العربية's ١ to ٠ also offer the Latin
         * digit they stand for, so a code or a number can still be typed in Hex's Arabic digits' layout. */
        fun symbolHolds(c: Char, currency: Char? = null): List<String> {
            arabicDigits[c]?.let { return listOf(c.toString(), it.toString()) }
            val held = if (currency != null && c == currency) "\$" + symbols.getValue('$') else symbols[c].orEmpty()
            return held.filter { it != currency }.map { it.toString() }
        }

        /** العربية's Eastern Arabic digits as the Latin ones they stand for, held second on the ?123 page. */
        private val arabicDigits = "١٢٣٤٥٦٧٨٩٠".withIndex().associate { (i, c) -> c to "1234567890"[i] }

        /** The period key's held punctuation on the letters page, as Gboard's three rows (nearest the key
         * first), with the comma under the finger. */
        val periodHolds = listOf(listOf("(", ")", "#", "!", ",", "?"), listOf("-", ":", "@", "'", "/", ";"),
            listOf("·", "_", "&", "%", "\"", "+"))
        const val PERIOD_DEFAULT = 4

        /** SwiftKey layout's held period: one row, the period under the finger. A sideways flick picks at once. */
        val swiftKeyPeriodHolds = listOf(listOf("!", ",", ".", "?"))
        const val SWIFTKEY_PERIOD_DEFAULT = 2
    }
}
