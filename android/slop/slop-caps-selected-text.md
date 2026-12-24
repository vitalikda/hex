# Capitalize selected text with Shift

Add an off-by-default Android Labs option to change the capitalization of selected editor text using the on-screen Shift key.

## Behavior

- With text selected, a Shift tap uppercases the first cased letter and preserves the rest of the selection. For example, “hello World” becomes “Hello World”. A second consecutive Shift tap on the same selection uppercases the whole selection to “HELLO WORLD”. When the initial letter is already uppercase, the first tap still advances to the whole-selection action on the next tap. A third tap lowercases the whole selection to “hello world”. The next tap starts the cycle again.
- Keep the changed text selected, including when uppercasing changes its UTF-16 length. Reset the three-stage cycle when the selection or field changes, or when another key edits the text.
- Preserve regular Shift, held Shift chords, and Caps Lock when there is no eligible selection. Make the same tap behavior reachable through TalkBack. Skip the selection edit in password fields, emoji search, and editors that cannot safely provide or replace their selected text.

## Code to inspect

- [KeyPlaneView.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyPlaneView.kt) routes on-screen Shift touches and accessibility. [ShiftState.kt](../app/src/main/java/ly/anoma/hex/keyboard/ShiftState.kt) owns Shift and Caps Lock. Resolve a selection tap separately from held Shift and Caps Lock.
- [KeyboardEngine.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyboardEngine.kt) tracks editor selection, composing state, and typing suggestions. Use [KeyboardTextTarget.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyboardTextTarget.kt) for the selection edit and handle delayed Android selection callbacks so the second tap still applies to the same text. Read the selection only for an eligible tap.
- [SelectionCapitalization.kt](../app/src/main/java/ly/anoma/hex/keyboard/SelectionCapitalization.kt) tracks the three stages and uses the locale rules in [LetterCase.kt](../app/src/main/java/ly/anoma/hex/speech/LetterCase.kt). It handles leading punctuation and emoji, combining marks, supplementary letters, and uppercase expansions.

## Acceptance checks

- Select a word or a phrase and verify the three tap results, including an already-capitalized first letter, Cyrillic, punctuation, emoji, and a casing change that expands the selection.
- Check that all three taps preserve the replacement selection and that changing the selected range or switching fields resets the sequence. Exercise an editor with delayed selection callbacks and one that declines selection edits.
- Verify TalkBack, normal Shift, Caps Lock, Shift chords, password fields, emoji search, and hardware keys. With the lab off, test Shift with and without a selection.

## Apply the patch

Cherry-pick the commit titled `feat(android): capitalize selected text with Shift` onto your Android build branch. The patch was developed after the space-bar layout switch commit. If the destination checkout cannot access the commit, export it with `git format-patch -1 <commit> --stdout > /tmp/hex-selection-shift.patch`, then run `git am /tmp/hex-selection-shift.patch` in the destination.

With JDK 21 and the SDK from the [Android build instructions](../README.md#build-and-run), run `./gradlew :app:testDebugUnitTest :app:assembleDebug` from `android/`. The APK is `app/build/outputs/apk/debug/app-debug.apk`. Updating an installed copy requires the same app ID and signing key.

Open **Hex Settings › Labs › Fork features**, enable **Capitalize selected text**, and select some text in an editor. Tap the on-screen Shift key once to capitalize the first cased letter then again to uppercase the selection, then once more to lowercase it. Taps do not have to fall within the ordinary Caps Lock double-tap interval. The switch defaults to off and is included in the separate portable preferences patch.

When rebasing fork feature patches, this patch owns the shared topmost **Settings › Labs › Fork features** section. Later features should append their own UI row in their own commits and keep existing saved preference keys unchanged.

## Pitfalls for the next change

- Shift acts on touch-down for key chords and slides. Resolve selection edits only on a completed single-finger tap or an accessibility click. Keep the existing Shift and Caps Lock state for a handled selection tap. Avoid reading editor text for password fields, emoji search, key-event-only editors, held keys, and ordinary unselected typing.
- Android may return success for a remotely delivered `setSelection` even when the editor declines it. The emulator reproduced this. The implementation batches the edit, checks the live text and absolute range, verifies that the editor can move and restore the selection before committing, and confirms the inserted text before reselecting it. A disconnect or a filter can still interrupt a commit after it reaches the editor. Clear the casing state and avoid retrying that commit.
- Selection callbacks may report the intermediate caret or arrive after another tap. Keep the confirmed replacement range and text, and match delayed callbacks to the preceding replacement. An external move that exactly matches an outstanding intermediate callback can be indistinguishable until the editor reports a different range or the next tap reads back the live selection. Include actual range changes and editor switches when testing.
- The editor uses UTF-16 offsets. Uppercase the first cased code point with the active layout's locale, and compute the new selection end from the result's UTF-16 length. For example, `ßeta` becomes `SSeta`, then `SSETA`, then `sseta`. Lowercasing converts the current text and can change length again. A stock Settings search field does not expose reliable selection offsets for automated checks. A disposable native `EditText` fixture can log both endpoints and simulate a declining editor.

## Verification

- The follow-up adds JVM coverage for all three stages, no-op stages, and Turkish lowercase. The emulator results below are from the original two-stage patch.

- With Homebrew JDK 21, all 634 debug unit tests passed and Gradle assembled the debug APK. The tests exercise delayed selection updates, already-uppercase initials, Turkish and Cyrillic, leading emoji and punctuation, a combining mark, a supplementary-plane letter, selection and field changes, a held Shift chord, the lab off, passwords, emoji search, and an editor declining the edit.
- On a disposable API 37 emulator, on-screen taps produced `Hello World` then `HELLO WORLD`, and `SSeta` then `SSETA` while retaining the expanded selection. A declining editor, a password field, hardware Shift, a held Shift alone, and the lab-off case left the selection text unchanged. With a collapsed selection, double-tap Shift still locked capitals. Sliding from Shift to a letter typed the capital.
- Android accessibility `ACTION_CLICK` on Shift exercised the same click path TalkBack uses and preserved both selection endpoints after two edits. TalkBack gestures on a physical phone remain untested.
- `:app:lintDebug` reported four existing errors in `VoiceSubtype.kt`, `QuickDictation.kt`, and `HexKeyboard.kt`. The separate unit-test and APK-build command passed.
