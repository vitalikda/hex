# Swipe the space bar to switch keyboard languages

Add an off-by-default Android Labs option to cycle through a small, ordered set of keyboard layouts, including English and Russian, without opening the full language list. Related roadmap [#2689](https://github.com/anomalyco/hex/issues/2689).

## Behavior

- Add a space-bar swipe choice in Labs › Keyboard. Cursor movement remains the default. The language choice exposes an ordered list of two to four layouts using the existing layout names and availability. Save stable layout codes, deduplicate aliases and ignore unavailable entries at runtime. Turning off a layout lab may reduce the usable list. When fewer than two remain, use the cursor gesture and retain the saved list.
- Swipe left for next and right for previous, with wraparound. If the currently shown layout is outside the list, start at the first entry for next or last for previous. A gesture switches once, on the owning finger's release, with no inserted space or cursor edit. Use deliberate horizontal travel and horizontal dominance to distinguish a flick from drift, a vertical move, or a normal space. A cancelled gesture does neither action.
- The swipe changes the typing layout. Explicit dictation language stays selected. Proposed behavior for Automatic is to follow the effective keyboard layout, consistent with the existing pinned-layout policy. Keep the previous pinned layout saved separately so turning off the feature restores the previous layout choice. Keep the active quick choice across IME recreation. In settings, distinguish the quick layout selection from the base layout. The space label must identify the active quick layout while the mode is active and preserve any existing in-flight dictation feedback.
- Keep still holds governed by the existing Hold space setting. In language-swipe mode a still hold configured as Trackpad can still move the cursor after the hold wins. Language-list and hold-to-dictate retain their existing meanings. Keep emoji-search space input, password-field typing, and hardware keys working. Provide a labelled TalkBack action or equivalent reachable control for switching layouts without a swipe.

## Code to inspect

- [KeyPlaneView.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyPlaneView.kt) owns the space pointer, `holdSpace`, `finishSpace`, rollover and `refreshSpace`. [SpaceCursor.kt](../app/src/main/java/ly/anoma/hex/keyboard/SpaceCursor.kt) has `SpaceGesture` and `CursorSlide`. The cursor classifier's 180 ms quick-tap rule is intentional. A quick language flick needs its own classification. Resolve gesture ownership before cursor movement and finalize the gesture before redrawing the keys.
- [TypingPreferences.kt](../app/src/main/java/ly/anoma/hex/typing/TypingPreferences.kt) owns layout preferences and availability-filtered `pinnedLayout`. [HexSettings.kt](../app/src/main/java/ly/anoma/hex/HexSettings.kt) has the existing layout picker and Labs Hold space controls. Reuse their vocabulary and layout filtering. Keep preference parsing and ordered cycling away from the view's touch code.
- [HexKeyboard.kt](../app/src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt) resolves `layoutLanguage` and `typingLanguage`. Route switches through [KeyboardEngine.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyboardEngine.kt)'s `configureTyping` so keys, model, accents and suggestions update together. Finish pending taps against the old layout and avoid carrying an old decoder token to a different layout. Russian has keys and accents but lacks a typing model.
- [SpeechOptions.kt](../app/src/main/java/ly/anoma/hex/speech/SpeechOptions.kt) keeps `Spoken` layouts and `DictationLanguage` separate and currently reads the raw layout preference for Automatic and its settings summary. If implementing the proposed Automatic behavior, share the effective-layout rule between IME, Automatic resolution and Settings. For layouts without a dictation mapping, retain the supported system-language fallback. Never change the options already captured by a running dictation. [SpeechMenu.kt](../app/src/main/java/ly/anoma/hex/keyboard/SpeechMenu.kt)'s recent languages are dictation history, separate from the configured list.

## Acceptance checks

- Test ordered cycling, missing current layout, duplicate and unknown codes, fallback, and disabling and re-enabling the lab. Exercise English ↔ Russian and a pair with two typing models. Verify the letters, model behavior and label together.
- On device, test tiny drift, rapid alternating taps, a fast intentional flick, a diagonal drag, a long drag, cancel, and a second finger. Check for one layout change at most, with no stray space, lost next key, or cursor edit after a recognized flick. Preserve the existing cursor and hold behavior with the feature off.
- Verify each Hold space choice, explicit vs Automatic dictation, an in-flight dictation, emoji search, and TalkBack. Start with [HoldSpaceTest.kt](../app/src/test/java/ly/anoma/hex/keyboard/HoldSpaceTest.kt) and [RecentLanguagesTest.kt](../app/src/test/java/ly/anoma/hex/speech/RecentLanguagesTest.kt) for existing contracts.

## Apply the patch

Cherry-pick the commit titled `feat(android): switch keyboard layouts with a space swipe` onto a branch based on the target `dev`. If the target cannot access the commit, export it with `git format-patch -1 <commit> --stdout > /tmp/hex-space-lang-switch.patch` and apply it with `git am /tmp/hex-space-lang-switch.patch`. The patch was prepared on local `dev`, whose Android files matched the local `origin/dev` tracking ref when work began.

Build and test from `android/` with `./gradlew :app:testDebugUnitTest :app:assembleDebug`. Use the JDK 21 setup in the [Android README](../README.md), Android SDK Platform 36, NDK 27.2.12479018, and CMake 3.22.1. Install the debug APK from `app/build/outputs/apk/debug/app-debug.apk` on a test device or emulator and select Hex as the IME.

In **Labs › Keyboard › Swipe space**, choose **Switch keyboard layouts**. English and Russian are the initial pair. Select a slot to replace its layout, or pick a layout already in another slot to swap their order. Add up to four layouts. **Keyboard › Base keyboard layout** is the setting restored when you choose **Move the cursor**. TalkBack exposes **Switch to next keyboard layout** on the space key alongside its existing long-press action.

## Pitfalls for the next change

- Classify a language flick independently of the cursor gesture's 180 ms tap window. Once a layout drag has displaced the finger past touch slop, preserve that owner's release path through rollover. Flush any pending letter against the old layout before changing the saved active code. Reset the engine's composing state, decoder token, and suggestion state when the layout changes.
- Keep the saved active layout, ordered layout codes, and base layout independent. Filter unavailable layouts when reading the usable list so a temporarily disabled layout lab can be restored. Persist Bokmål as `nb` and treat `no` and `nn` as aliases when loading.
- Resolve Automatic from the same effective pinned layout as the IME. Keep the supported system-language fallback for layouts without a dictation mapping. A running dictation keeps the speech options it captured at start. The space bar retains its speech feedback while showing the active quick layout.
- Russian takes the literal typing path with no model. Exercise a pair with two models as well so a stale decoder or composing token cannot hide behind the literal path.
- The local Android SDK initially had API 35 and a different NDK. Gradle installed the required Platform 36 and NDK after it found existing SDK license acceptance. Complete Kotlin and resource edits before building to avoid references to resource IDs from an earlier generation pass. Native packaging also fetches pinned C++ archives on a cold build.
- Prefer JDK 21 for the test suite. JDK 17's grapheme handling caused two existing `InsertionTest` cases to split 👍🏽 during cursor movement and deletion. Both passed under JDK 21.

## Verification

- JDK 21 ran all 627 Android unit tests with zero failures. `:app:assembleDebug` succeeded. The exported diff passed `git apply --check --reverse` against the working tree.
- In a headless API 37 emulator, verified the Labs default, enabled the two-layout list, and added German. In Settings search, 65 ms flicks in both directions and a 320 ms horizontal swipe cycled through English, Russian, and German. A diagonal drag and a cancelled horizontal drag left the layout and editor unchanged. Normal taps around a tiny-drift space entered `a a`.
- A still hold opened the dictation language list. After selecting German dictation and swiping to Russian, the editor still had German selected for speech and displayed Russian keys with a Русский space label.
- The requester confirmed the space-bar language switch worked on their Android phone. Finish the remaining acceptance checks on a phone with real two-finger rollover and TalkBack, the Trackpad and Dictate hold choices, switching while dictation is in flight, emoji search, password fields, and a physical keyboard.
