# Russian swipe typing

Russian ЙЦУКЕН now supports offline swipe typing via a bundled 1.88 MB model. The lab starts off. With it enabled, the existing swipe preview and candidate strip work on Russian, and taps still enter literal letters with the same holds for Ё and Ъ.

## Apply and try the patch

Cherry-pick `2c78f0f75` (`feat(android): add Russian swipe typing to fork features`). From `android/`, build with JDK 21 and install over the same app ID and signing key.

```sh
./gradlew :app:verifyTypingModels :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Choose **Русский**, leave **Settings › Keyboard › Swipe typing** on, and enable **Settings › Labs › Fork features › Russian swipe typing**. Try `привет`, `мой` and `съезд` in a regular text field. Swipe through Е for Ё and Ь for Ъ. For words that share a path, such as `все` and `всё`, the previous word can affect which reading wins. Tap a strip candidate to replace the inserted word. The portable preference is `typing.russianSwipe`.

## Pitfalls for the next change

- **Keep the swipe reader independent of tap typing.** Setting `Spoken.Russian.hasModel` would also create a `TypingWord` and enable tap suggestions and correction. Russian swipes load the model on the first eligible stroke and reuse the existing commit and undo path. The original suggestion picker returned early when there was no `TypingWord`, so a swipe could insert a word while tapping its alternative did nothing. Handle swipe replacements before that guard. A failed model load shows the existing unavailable notice, keeps taps usable, and suppresses repeated load attempts for that engine instance. [KeyboardEngine.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyboardEngine.kt)
- **Keep gesture geometry separate from spelling.** Unicode decomposition turns Й into И plus a breve and leaves Ъ distinct from Ь. Use the same explicit key mapping in candidate search, the slid-tap endpoint check and synthetic replay. Preserve the original spelling in results and normalize preceding editor text to NFC for context lookup. [SwipeDecoder.kt](../app/src/main/java/ly/anoma/hex/typing/SwipeDecoder.kt) · [KeyPlaneView.kt](../app/src/main/java/ly/anoma/hex/keyboard/KeyPlaneView.kt) · [swipe_paths.py](../benchmark/typing/swipe_paths.py)
- **Distinguish a caret move from an editor echo.** Editor and layout changes invalidate the stroke and its preview. After a commit, Android can echo the caret position while the next stroke is under way. Cancelling on every selection callback would drop that stroke. The engine distinguishes a pending or already-known caret from a real move. [HardwareTypingTest.kt](../app/src/test/java/ly/anoma/hex/keyboard/HardwareTypingTest.kt)
- **Refresh the asset registration when the model bytes change.** The Google Books Russian shards would take tens of gigabytes, so the model uses a pinned Tatoeba export. Update the hash in `typing/SHA256SUMS` when replacing the model. Keep `.hextm` uncompressed in the APK so `openFd` can map it. The first asset test assumed `елка` was in the frozen vocabulary and failed. It now checks `ёлка`, `все` and `всё`. The [typing benchmark README](../benchmark/typing/README.md) records rebuild commands, licensing and the holdout split.
- **Use a disposable emulator and finish Gradle builds before running replays.** A reused AVD booted with its user locked, so Hex could not become the active IME. Fresh guest storage resolved it. Capture key coordinates again after rotation. A host replay also lost access to a Kotlin class during a concurrent Gradle build. Replaying against completed build output resolved it. [Headless emulator setup](../emulator.md)

## Verification

- Model verification, all 671 Android unit tests and the debug APK build passed. A separate model build from the pinned corpus reproduced the model and evaluation fixture byte for byte.
- A headless Pixel 10 API 37 emulator accepted `привет съезд мой` in portrait and `ёлка` in landscape. With the lab off, the same gesture left the field empty and displayed the unavailable notice.
- Of 9,873 eligible synthetic swipes, 98.6% had a model entry. Strict first-choice accuracy was 96.3% on typical strokes and 82.6% on sloppy strokes. Repeated-key words scored 90.4% on the typical set. Warm decoder p99 was 4.27 ms on the emulator. The [benchmark report](../benchmark/typing/README.md) has the full breakdown.
- All seven existing swipe layouts matched their baseline rankings. Tap benchmark metrics also matched the base, including existing threshold misses for German, Italian and Bokmål.
- Native-speaker accuracy, first-swipe latency and physical-device release-to-commit timing remain open.
