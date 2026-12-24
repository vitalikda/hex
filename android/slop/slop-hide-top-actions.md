# Hide the top strip

**Hide top strip** is an off-by-default Android Labs option for a steady typing height. The standard typing plane takes the same space while typing, opening a menu, switching symbol pages, or dictating. Suggestions and toolbar buttons stay out of the typing plane. Autocorrect still works, and the IME leaves autofill to Android's regular UI.

## Apply and try the patch

Cherry-pick `feat(android): hide idle top actions` after [Enter-hold quick actions](slop-enter-hold-quick-actions.md) and [the hands-free Hex hold patch](slop-hands-free-hex-hold.md). From `android/`, build with JDK 21 and install over the same app ID and signing key.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Turn on **Settings › Labs › Fork features › Hide top strip**, then close and reopen the keyboard. Existing preference files use the same `typing.hideIdleActions` key.

- Tap the smaller Hex mark next to Space for **Keyboard settings** or **Start dictation**. Hold the Hex mark and release to finish a dictated phrase, or slide to **Hands-free** before releasing to keep recording. The recording panel covers part of the letter area at the same keyboard height. It shows the existing **Finish dictation** and **Cancel dictation** controls. Speech and permission messages use a short Android toast.
- Open **Text actions** from the bottom Hex menu for **Undo dictation**, **Undo autocorrection**, or **Insert dictation** when available. The menu works with the separate Enter-hold opt-in off. Back and Done stay inside the keyboard.
- SwiftKey keeps its key order, Emoji, comma and held-comma mic. The smaller Hex glyph keeps a roughly 40 dp touch target where screen width allows. The Hex key takes a smaller share on wider screens and returns the difference to Space. Password fields still reach Settings, with speech and text actions unavailable.
- Number, phone and date fields and hardware/voice-only modes keep their usual surfaces. On the separate symbol number pad, return to letters to reach Hex. The Emoji picker expands when opened. Search keeps that expanded height and reserves room for the query and at least one row of results above the keys. **ABC** restores the typing height.

## Pitfalls for the next change

- Emoji is an explicit mode change and can use more room than regular typing. The picker and search share a height budget. With the top strip hidden, the query cannot borrow the strip's height. Reserve a 40 dp query band plus a full result row when opening the picker, even on a short screen where this can exceed the usual panel height limit. Avoid negative query margins, which previously let the keys cover the search field.

- Measuring the recording or menu controls as an extra row moves the editor. Keep the recording view inside the key plane and the menus matched to the plane's measured height. Preserve the original touch target throughout push-to-talk. The recording panel consumes new taps in its own area and keeps the covered letter rows out of accessibility traversal.
- Closing Text actions must preserve the editor and composing state. Normal menu teardown calls `configureTyping`, which clears the pending autocorrection undo. Contextual recovery skips that reset.
- Keep retained dictation under the IME's existing expiry and same-app checks. A pending action rechecks both the editor generation and the retained result before insertion. An offer may expire while the menu is already open.
- Decide whether to request inline autofill before chip inflation. If the top strip is hidden, requesting inline chips would tell Android to use a surface the keyboard does not display. Continue the normal inline path for keyboard modes that keep the strip.
- Terra supplied the fixed-height overlay. Luna's patch did not apply to the current key code, so the integration added the Enter hold and bottom Hex changes using the existing rollover and cancellation paths.

## Verification

- The Emoji follow-up was built with JDK 21. On a disposable API 37 emulator, a 320 dp portrait display and short landscape both showed the query and results above the keys with **Hide top strip** and **Emoji favourites** enabled. The check selected a result, closed search at the same expanded height, and verified that **ABC** restored the original IME inset. The landscape check also passed with the standard strip and no favourites.

- The debug build and all 663 Android JVM tests passed.
- A disposable API 37 editor in portrait and landscape verified autocorrect without visible suggestions, Enter hold and Undo autocorrection, regular Return, and a steady IME inset through text entry, both menus, symbol and Emoji round trips, and hold-to-dictate. The bottom Hex key kept its screen position through recording and release. The emulator also verified the password menu and standalone number-pad fallback. After adding the hands-free shortcut, a fresh API 37 check confirmed the bottom key keeps recording only when the hold is released on the callout. The strip key also passed with **Hex key on the left** enabled.
- Live autofill, Undo dictation and retained insertion with actual speech, and physical-device TalkBack remain to be checked.
