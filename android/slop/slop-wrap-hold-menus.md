# Wrap long key-hold menus

Limit automatically laid-out key-hold menus to five choices per row so targets remain easy to select. A useful repro is holding A in French or Italian, where the accent tables offer ten choices. Spanish A offers eleven. This is a geometry fix in the shared hold popup. Wrap whenever the count exceeds five or the row needs smaller cells than the comfortable width.

## Behavior

- Keep short holds in one row. Size against usable keyboard width, with padding/insets and enough space for the popup's cells. Use balanced rows, including on wide displays. English E with the number row hidden has nine choices, so it uses five and four. An eleven-choice hold uses four, four and three. Start from the current target cell sizing in the renderer and use the ten-choice A list at narrow phone width as the sizing check. Preserve every item, including leading symbols or digits and the preselected default.
- Put the row containing the default nearest the anchor key. Keep it highlighted on initial hold and maintain the existing away-from-near-edge reading direction for automatically laid-out lists. Dragging to any row must select the cell rendered there, including after positioning is clamped. Let the popup extend above the keyboard when the key is too close to its upper edge. Keep the menu inside the visible display in tight layouts. On early/invalid layout measurements, use a safe fallback.
- Preserve explicit multi-row punctuation geometry and ordered single-row flick menus. Tap previews are still one cell. Preserve the accessibility More characters list, existing haptics, release and cancel behavior. Include the secondary action icon when [letter-hold editing shortcuts](slop-letter-hold-editing.md) are enabled.

## Implementation

- [HoldGeometry.kt](../app/src/main/java/ly/anoma/hex/keyboard/HoldGeometry.kt) balances automatic lists and maps the default into the row nearest the key. Rows for right-edge keys read right to left and share a right edge, including when the rows have different lengths.
- [LetterFeedback.kt](../app/src/main/java/ly/anoma/hex/keyboard/LetterFeedback.kt) wraps after five choices or when a one-row menu would leave less than 36 dp per choice after system insets, edges and popup padding. Single rows keep the existing 28–38 dp target based on the key width. Wrapped rows aim for 36–38 dp per cell when space allows. Rendering and hit testing share the same viewport, row heights and row origins. Very small viewports use smaller cells and rows. An unmeasured viewport, or one too small to fit even one pixel per cell, falls back to the base key on release.
- [KeyPlaneView.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyPlaneView.kt) still supplies the choices, ordered SwiftKey period holds, and multi-row punctuation geometry. [KeyboardView.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyboardView.kt) hosts the in-keyboard overlay and the separate TalkBack list. A hold that extends above the keyboard uses a non-touchable, non-focusable popup window. It draws in screen coordinates while the original key continues to receive the drag in keyboard coordinates. Tap previews stay in the overlay.

## Acceptance checks

- Hold A in Spanish, French or Italian at typical narrow portrait width. Verify balanced rows with all choices, default release, select from both rows, and match the highlight to the committed character. Repeat on a right-side key with a long list and on a narrow or inset host. Check tall and short keyboard settings, landscape and a top-row hold with the top actions bar hidden if that patch is present.
- Check a short hold, a long list with a leading digit or symbol, symbol page holds, default period and SwiftKey period flicks. Verify drag, cancel, hold-to-type and TalkBack. If extracting pure geometry, cover row distribution, default/index remap, viewport clamping and hit testing. Existing sources of expected option order include [SwiftKeyLayoutTest.kt](../app/src/test/java/ly/anoma/hex/keyboard/SwiftKeyLayoutTest.kt) and [SymbolPagesTest.kt](../app/src/test/java/ly/anoma/hex/keyboard/SymbolPagesTest.kt).

## Apply and try the patch

Keep `fix(android): wrap long key-hold menus` when rebasing `vitalikda/android` onto `origin/dev`. To apply it to another branch, run `git cherry-pick <patch-sha>` after applying the letter-hold editing shortcuts commit. Find the patch SHA on the fork with `git log --oneline --grep='^fix(android): wrap long key-hold menus$' vitalikda/android`.

From the repo root with JDK 21, build and install over an existing build signed with the same key:

```sh
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Wrapping is automatic. In a normal editor, choose Spanish and hold A on a narrow portrait display such as 320 dp. Lift without moving to enter the default, then hold again and slide to a choice in each row. Hold O to check the right edge and a leading digit with the number row hidden. With letter-hold editing shortcuts enabled, holding Spanish A keeps the usual default and offers Select all next to it. Verify that the English E/3 menu has two rows even on a wide display.

## Pitfalls for the next rebase

- Terra and Luna identified the IME boundary as the source of the thumb overlap. Clamping the menu to the keyboard top brings it down over the first key row. Use the visible display top for holds and translate to screen coordinates only when positioning the popup window. Leave the scrim in the keyboard overlay and keep the popup out of touch and focus routing.
- A popup can outlive the view that opened it. Dismiss it on release, cancellation and host detachment. If Android rejects the window token during teardown, clear the menu state and scrim together.

- Choose rows before reversing them. Terra's first pass assumed the default was in the first half. If a caller selects a later item by default, move its whole row nearest the key and remap the index. Keep editing actions as typed choices so balancing and reversing retain both the icon and its release behavior.
- Keep the renderer and hit test on the same row origins. A shorter right-aligned row starts farther right, and a top or side clamp can move cells away from the anchor. Recheck actual drags after inset, viewport, or spacing changes. Include a no-move release and a cancellation because highlight geometry alone cannot verify what the editor receives.
- The first Luna test pass waited for the geometry API. Running tests once that API landed surfaced a test-only Int-to-Float mismatch at the row boundary. Pass the final geometry contract to the test delegate and compile the tests before validating on a device.
- When using a headless emulator, allow the keyboard opening animation to settle before reading key bounds or injecting touches. If a gesture assertion fails mid-hold, send a cancellation before retrying so the next touch starts cleanly.

## Verification

- The above-key follow-up built a debug APK and passed 660 JVM tests. Added geometry checks for a menu extending above the keyboard, far-row selection at negative keyboard coordinates, and the visible-display clamp. An API 37 emulator verified the E/3 popup above the key, a drag to the far row, default release, and cancellation. The checks covered the visible strip in portrait and the collapsed strip in SwiftKey portrait and landscape. Refresh key bounds after resetting the test editor or rotating the display. Physical devices and earlier Android versions remain to be checked.

- The follow-up tests cover the five-choice cap on wide screens, width-based wrapping for short lists, and three-row balance with default remapping. The emulator results below predate the cap.

- JDK 21 built the debug APK and passed 647 JVM tests. [HoldGeometryTest.kt](../app/src/test/java/ly/anoma/hex/keyboard/HoldGeometryTest.kt) covers balanced rows, defaults, ordered and explicit rows, exact row boundaries, selection on uneven rows, and cramped or unmeasured viewports.
- A temporary native editor on a headless API 37 emulator verified 320 dp portrait holds on Spanish A and O, default and drag releases, cancellation, a short hold, a wrapped fraction on the symbols page, the three-row period menu, and the SwiftKey period flick. It also verified Select all alongside wrapped accents and activated the separate More characters list through accessibility. Short portrait and tall landscape passed.
- Physical-device TalkBack, haptics and the top row with the actions bar hidden remain manual checks.
