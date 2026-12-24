# Export and import Hex preferences

Provide an off-by-default Android Labs option for transferring portable settings between Hex Preview, debug, and regular Hex. These installs can have separate app IDs and keep separate settings. The primary use case is trying a build on the same phone with settings already configured in another install.

## Behavior

- With the lab enabled, open **Export preferences** or **Import preferences** in Hex Settings. Use Android’s document picker to save or open a versioned preferences file in a location the user chooses. The file may contain personal settings, so explain what it includes before saving.
- Transfer explicitly opted-in typing and dictation choices, including ordered quick layouts, keyboard height, hold timing, and supported Labs options. Preserve explicit values such as Automatic and off. Model selection and downloads, permissions, system integrations, updater state, dictation history, recordings, clipboard history, learned data, and custom vocabulary stay with each install.
- Show what the import will change and what was skipped before applying it. Apply recognized, valid preferences after confirmation and retain the destination values for preferences absent from the file. Reject malformed files and unsupported format versions before writing any settings.
- Keep Android automatic backup disabled. The transfer should work on a standard phone without ADB, root, or replacing either app.

## Code to inspect

- [TypingPreferences.kt](../app/src/main/java/ly/anoma/hex/typing/TypingPreferences.kt) and [SpeechOptions.kt](../app/src/main/java/ly/anoma/hex/speech/SpeechOptions.kt) define settings, defaults, and stable codes. Build an explicit allowlist and use the same validation and availability rules as Settings.
- [HexSettings.kt](../app/src/main/java/ly/anoma/hex/HexSettings.kt) has Labs controls and listeners that refresh displayed settings. Check how a batch import can refresh the IME without exposing partly applied settings.
- [PreferenceTransfer.kt](../app/src/main/java/ly/anoma/hex/preferences/PreferenceTransfer.kt) owns the file schema and import preview. [PortableStore.kt](../app/src/main/java/ly/anoma/hex/preferences/PortableStore.kt) publishes the confirmed values as one batch.
- [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) disables backup. [app/build.gradle.kts](../app/build.gradle.kts) defines the Preview app ID suffix and signing configuration.

## Acceptance checks

- Round-trip a representative configuration from Hex Preview to the debug build on the same phone. Verify both apps remain installed, the source settings are preserved, and the destination shows and uses the imported settings.
- Exercise Automatic, disabled toggles, the ordered quick-layout list, and preferences unavailable in the destination build. Check that a cancelled picker or confirmation, a corrupt or oversized file, an unsupported version, and a write failure leave destination settings intact.
- Inspect the exported file for excluded data. Verify that importing a preference cannot grant a permission, start a download, or activate a Labs option unavailable to the receiving build.

## Apply the patch

Cherry-pick the commit titled `feat(android): expand portable preferences transfer` onto a branch that includes the space-bar layout switch, selected-text capitalization, and letter-hold editing shortcuts. This commit includes the complete transfer feature. If the target branch contains the original transfer commit `24491eb41`, replay its later commits onto the parent of that commit before cherry-picking the replacement. For an offline checkout, save the replacement with `git format-patch -1 <commit> --stdout > /tmp/hex-preferences-transfer.patch` and apply it with `git am /tmp/hex-preferences-transfer.patch`.

With JDK 21 and the SDK from the [Android build instructions](../README.md#build-and-run), run `./gradlew :app:testDebugUnitTest :app:assembleDebug` from `android/`. The resulting debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Both the source and destination installs need builds that support preferences transfer. To update an existing install in place, use a build signed with the same key and containing the same app ID as that install.

In the source install, open **Hex Settings › Labs › Fork features**, turn on **Preferences transfer**, and choose **Export preferences**. Read the disclosure, then save `hex-preferences.json` with Android’s document picker. In the destination install, enable the same lab, choose **Import preferences**, and open the file. Review the proposed changes and skipped preferences before selecting **Apply**.

The expanded export still uses version 1. It carries the original typing and dictation choices and adds named keyboard height, hold-space and hold-delay choices, custom hold delay, held Delete timings, SwiftKey layout, punctuation choices, key pop-ups, haptics, and other keyboard Labs toggles. It also carries Capitalize selected text and Letter-hold editing shortcuts. Learn from my fixes, Learn new words, and Adaptive touch transfer their on/off choices while their learned data stays local.

JSON `null` means **Automatic** for the base layout and dictation language. An omitted key preserves the destination setting. The named keyboard height applies when the destination’s Custom height lab is off. Enable **Preferences transfer** in each install. Set up models, Clipboard history, Voice-only mode, and Android integrations separately. Turning Clipboard history off deletes the destination’s stored clips, so import never changes that switch. A publisher-signed Preview can only export from a build that already has the feature.

## Pitfalls for the next change

- The typing and speech settings live in separate `SharedPreferences` files. A sequential `commit()` can leave both memory and disk partly updated even when a write reports failure. `PortableStore` syncs a temporary snapshot and atomically replaces the prior file before publishing the batch. Keep the override generation with each normal settings edit so that a later edit still takes precedence after restart. Refresh both Settings and the IME after publication. Builds without this patch continue to read their legacy stores.
- Register each opted-in field in `PreferenceTransfer.fields`. Export, validation, and review labels use that one list. Match each persisted key used by the preference accessor (for example `typing.keyboardHeight`). Use the portable getter and edit path together so a Settings edit supersedes the imported value. Reuse the app’s preset codes and slider validation. Verify a review entry against the actual setting, especially where enum names and persisted codes differ.
- Check side effects before opting a setting in. Keep actions that start downloads, register Android components, or delete data behind their normal Settings controls. Forward imported typing changes to the same IME change handlers used by normal settings edits. Keep layout refresh batched, so it sees the proposed Arabic and Korean switches with the corresponding layout selection. Preserve the order of quick layouts and distinguish `null`, `false`, and missing keys.
- When testing edits across a forced restart, allow asynchronous SharedPreferences writes to finish before killing the app. A force-stop immediately after an edit can terminate the write in the test.
- Reject malformed UTF-8, duplicate JSON keys, excess nesting, files over 64 KiB, and unsupported versions before showing an import preview. Unsupported or invalid fields in an otherwise valid document are reported as skipped. Preserve excluded settings even if a hand-edited file names them.
- A locally signed Preview cannot update an installed Preview signed with the publisher’s key. To test a round-trip without risking existing app data, use a fresh emulator with the debug and Preview app IDs. A locked emulator may list an installed app while Android still reports that its activity does not exist. Check `adb shell dumpsys user` for `RUNNING_UNLOCKED`.
- Run Gradle verification once per checkout at a time. One delegated run failed while writing a test report. The final serial build produced all reports and both APKs.

## Verification

- The expanded debug build passed 650 JVM tests. Added coverage for preset codes, integer timing values, explicit off, version 1 files with missing fields, and excluded settings.
- On a disposable API 37 emulator, the app’s parser, apply path, and export round-tripped all 47 allowlisted fields. The check covered numeric JSON, malformed values, destination-only switches, an app restart, and a normal edit overriding an imported timing setting across another restart.
- The original document-picker and Preview checks below were run before the schema expansion. The expanded schema was verified in debug, and a fresh Preview-to-debug round trip on a physical phone remains unverified.


- JDK 21 passed all 630 unit tests, including the new import-preview cases, and assembled debug and locally signed Preview APKs. Preview lint and minification completed in the same build.
- On an API 37 emulator, the document picker opened only after enabling the lab. Cancelling the picker or review, selecting malformed JSON, selecting a 65,537-byte document, and selecting a file with an unsupported version left the destination unchanged. With a directory deliberately blocking the private snapshot path, Apply reported failure and the same change was still proposed on retry.
- A successful debug import preserved the order of the quick layouts, explicit off values, and the base layout. A file that also named Faster English dictation and custom vocabulary listed both as skipped. A normal Settings edit to an imported toggle persisted its replacement value and generation in the destination’s existing settings store.
- Exported from the locally signed Preview through Android’s save picker and imported that same file into the debug install after restarting it. The export contained only the 17 allowlisted fields, with Automatic encoded as `null` and quick layouts in the order Russian, English, French. The debug review proposed the expected toggle change, applied it, and both app IDs remained installed. A physical-phone round-trip with a publisher-signed Preview is still unverified.
