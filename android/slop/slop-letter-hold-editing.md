# Letter-hold editing shortcuts

This off-by-default Android lab assigns editing shortcuts to fixed positions on the letter rows. Positions count from the leftmost letter key, including on Arabic, and use English QWERTY as the reference. Number rows, Shift, and Delete do not count.

| Action | Position | English QWERTY | Russian ЙЦУКЕН | French AZERTY | German QWERTZ |
| --- | --- | --- | --- | --- | --- |
| Select all | Home row, first key | A | Ф | Q | A |
| Undo | Bottom letter row, first key | Z | Я | W | Y |
| Cut selection | Bottom letter row, second key | X | Ч | X | X |
| Copy selection | Bottom letter row, third key | C | С | C | C |
| Paste | Bottom letter row, fourth key | V | М | V | V |
| Redo | Top letter row, sixth key | Y | Н | Y | Z |

See the editing roadmap [#2689](https://github.com/anomalyco/hex/issues/2689) and the bottom-row secondary-key discussion [#4071](https://github.com/anomalyco/hex/issues/4071).

## Behavior

- In an eligible text editor, place the editing action immediately after the regular default choice in reading order. Lift without moving to enter the regular default. Slide to the action icon to edit. If a key has no character alternatives, show the base letter first. A tap still types the letter. Show a recognizable action icon or localized label and give TalkBack a named action and access to the character alternatives.
- Cut and Copy act only on the selection. With nothing selected, both leave the editor and clipboard alone. Select all, Cut, Paste, Undo, and Redo use the editor's own context-menu actions. Undo and Redo use the history of the focused editor, including supported edits such as Paste or Cut. Editors can ignore the request or have no history to apply. No dispatch on cancel, after a field change, or during an eligible swipe that has already won the gesture. Never offer or execute these editing actions in a secure/password field or an incompatible raw-key editor.
- Keep normal accent behavior with the lab off. Hold delay, click, shift, rollover and swipe typing still follow their existing rules. Editing actions must use a separate dispatch path from character insertion, including when the finger lifts because rollover finalized a key.

## Code to inspect

- [KeyPlaneView.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyPlaneView.kt) builds alternatives around `typesOnLift`, where `pendingAccents`, `swipes` and rollover share a touch. Its accessibility long click calls `KeyboardView.openAccents`. The same touch finalizer handles both normal releases and rollover. It passes only character choices to the typing path.
- [LetterFeedback.kt](../app/src/main/java/ly/anoma/hex/keyboard/LetterFeedback.kt) renders and highlights the in-window popup. [KeyCap.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyCap.kt) supplies accessibility labels. The TalkBack More characters path in [KeyboardView.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyboardView.kt) goes through `SpeechMenu.accents` and returns focus to the original key. Keep its insertion behavior intact when adding named actions.
- [HexKeyboard.kt](../app/src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt) routes the strip’s Paste through [KeyboardEngine.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyboardEngine.kt), where the Paste hold uses the same editor action. The Copy hold shares the plain-text clipboard writer with the strip’s `copyField`, which can still copy the whole field if the selection is empty.
- Keep preference and label changes in Android's [TypingPreferences.kt](../app/src/main/java/ly/anoma/hex/typing/TypingPreferences.kt), [HexSettings.kt](../app/src/main/java/ly/anoma/hex/HexSettings.kt), and string resources. The separate [wrap spec](slop-wrap-hold-menus.md) can improve sizing without being a dependency.

## Acceptance checks

- With the lab on, try all six positions in a normal editor. Select all, cut or copy a partial selection, and paste over the selection. Undo and redo a Paste or Cut. Check Cut and Copy with no selection and an existing clipboard item. Check editor rejection, password and raw input, and that no action is sent after rotation, cancel, or a field change.
- Tap each key and slide from a hold to accents or symbols, including ç and shifted C. Compare the same slots on Russian, French, and German layouts. Verify that adding a number row leaves the positions on the letter rows. Exercise swiping and two-finger rollover. TalkBack must expose both editing and More characters. With the lab off, compare existing default alternatives and strip Copy with baseline. See [ClipboardKeysTest.kt](../app/src/test/java/ly/anoma/hex/keyboard/ClipboardKeysTest.kt) and [SwiftKeyLayoutTest.kt](../app/src/test/java/ly/anoma/hex/keyboard/SwiftKeyLayoutTest.kt).

## Apply and try the patch

On the fork, keep the commit titled `feat(android): add letter-hold editing shortcuts` when rebasing `vitalikda/android` onto `origin/dev`. To apply it to another branch on its own, run `git cherry-pick <commit-sha>` using the SHA of that commit.

From the repo root, build with JDK 21:

```sh
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The install command updates an existing build with the same app ID and signing key. In Hex, turn on **Settings › Labs › Fork features › Letter-hold editing shortcuts**. In a regular text field, hold a shortcut from the table above, slide to its edit icon, and lift. Holding and lifting in place enters the usual character. In TalkBack's Actions menu, use the named editing action. **Show more characters** is also available on keys with character alternatives.

## Pitfalls for the next rebase

- Keep an explicit character-or-edit choice through the popup and rollover finalization. The popup shows icons for editor actions. Localized labels belong to accessibility and must never become input text. The wrapping code must preserve the default and the edit choice as it reorders the displayed cells. The edit icon is second in the order away from the key, so it appears to the left of the default on a right-aligned menu.
- Capture the editor generation at touch down and check it at dispatch. Android can reuse the key views when it restarts the editor or changes fields without changing the key layout. For accessibility, resolve eligibility and capture the generation when the node advertises its action. Keep gesture cancellation tied to the IME lifecycle, including configuration changes, and let a swipe that already owns the touch clear the pending hold.
- Derive shortcut positions from the indices inside the letter rows before inserting Shift, Delete, and the optional digit row. A layout can change key widths and offsets, so use row slots rather than measuring pixel positions.
- Read the current selection for Cut and Copy. The selection callbacks can lag behind the editor, and the strip's Copy deliberately falls back to the whole field. Use Android's editor actions so the editor owns changes, clipboard behavior for Cut and Paste, and edit history. An input connection can report successful delivery before the editor handles the request, so check the resulting text and selection in device tests.
- Terra implemented the first gesture and accessibility pass after the editor generation interface was added. The review replaced the compact popup labels with typed, icon-backed choices and addressed accessibility actions on key views reused across fields. Luna identified the selection and lifecycle cases. Its test delegate could not edit the checkout, so the parent added the regression tests.

## Verification

- JVM regression tests check the edit choice after the usual default and the base-letter fallback. The earlier device run below predates the ordering change.

- JDK 21 built the debug APK and passed the JVM suite, including position checks on English, Russian, French, German, Arabic, and Korean, and guarded native Undo and Redo dispatch.
- The earlier implementation was exercised with a native text field on a disposable API 37 emulator. That run covered Select all, Copy, Paste, accents, focus changes, rotation, swipes, rollover, the lab-off default hold, and the accessibility action. The new position routing and Undo/Redo still need a device pass with real editor history, including undoing and redoing a Paste or Cut.
- The existing Pixel AVD booted into a locked Android user. A fresh AVD with its emulated hardware keyboard disabled let the fixture show Hex's touchscreen keyboard. Physical-device TalkBack remains a manual check.
- The earlier `:app:lintDebug` run reported four existing errors in voice subtype handling, Quick Dictation, and inline autofill.
