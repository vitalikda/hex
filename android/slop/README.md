# Developing Android changes on the Hex fork

`vitalikda/android` is the personal build branch and the default branch on the [fork](https://github.com/vitalikda/hex). `origin` points to `anomalyco/hex`, where `dev` is the upstream base. `fork` points to `vitalikda/hex`, where the personal commits are pushed. These changes are maintained for the personal APK. Keep unfinished briefs and local build artifacts out of commits.

## Sync and develop

1. Read the [repo guide](../../AGENTS.md) and the current [Android build instructions](../README.md#build-and-run). Save or commit in-progress code before rebasing. Keep each accepted feature in its own commit so it is easier to rebase or drop later.
2. Refresh upstream and rebase the personal branch when you want a newer Hex build.

   ```sh
   git switch vitalikda/android
   git fetch origin dev
   git rebase origin/dev
   ```

3. Review upstream changes in the affected code. If upstream already implements a patch, confirm the acceptance checks before dropping the redundant commit. If the rebase needs more investigation, `git rebase --abort` returns to the pre-rebase state.
4. Put new features developed for this branch under **Settings › Labs › Fork featured**, off by default. Gate the work at its entry point, keep saved preferences when the lab is off, and use Android string resources and the existing keyboard accessibility conventions. If several patches touch `KeyPlaneView`, `TypingPreferences`, `HexSettings`, or the keyboard strings, coordinate those edits.
5. Build and test before pushing. For commits added on top of the fork branch, use `git push fork vitalikda/android`. After rebasing commits already on the fork, run `git fetch fork` and review both sides with `git log --left-right --cherry-pick --oneline fork/vitalikda/android...HEAD`. Once you have accounted for the fork's commits, use `git push --force-with-lease fork vitalikda/android`.

## Build and install

Use the toolchain listed in the upstream Android README. The current build uses JDK 21, SDK Platform 36, NDK 27.2.12479018, and CMake 3.22.1. On this Mac, zsh sets `JAVA_HOME` and selects Homebrew's `openjdk@21` by default. Run `java -version` to check the active JDK. For a fresh setup, install it with `brew install openjdk@21` and update it with `brew upgrade openjdk@21`.

From the repo root, set the SDK path if needed and run the Gradle wrapper. For a shell that does not load the zsh setup, first run `export JAVA_HOME="$(brew --prefix openjdk@21)/libexec/openjdk.jdk/Contents/Home"`.

```sh
export ANDROID_HOME="$HOME/Library/Android/sdk"
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The signed debug APK is `app/build/outputs/apk/debug/app-debug.apk` relative to `android/`. With the phone connected over USB or paired and connected over wireless ADB, run:

```sh
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```

You can also copy the APK to a private synced folder and open it from the phone after sync completes. Keep the debug signing key and app ID consistent across builds so Android can update the installed copy and keep its settings. The debug build can coexist with Hex Preview. Regular Hex from Google Play uses the same app ID as this debug build and may conflict.

The optional [build helper](../scripts/build-local.sh) is local to this checkout and runs the same Gradle tasks. From the repo root, use `android/scripts/build-local.sh --output "/path/to/Hex Builds" --install` to copy the APK as `hex-android.apk` and install it on a connected device. Omit either flag when you only need one delivery method. A fresh clone can use the Gradle commands above.

Record the tested commit, build commands, device or emulator coverage, and remaining acceptance checks in the relevant brief.

Use the [headless emulator setup](../emulator.md) to check keyboard changes in a fresh test field.

## Patch queue

Recheck each brief against current upstream code before implementing it.

| Feature | Patch brief |
| --- | --- |
| Swipe the space bar to switch languages | [./slop-space-lang-switch.md](./slop-space-lang-switch.md) |
| Capitalize selected text with Shift | [./slop-caps-selected-text.md](./slop-caps-selected-text.md) |
| Long-press letter keys for editing actions | [./slop-letter-hold-editing.md](./slop-letter-hold-editing.md) |
| Wrap long key-hold menus | [./slop-wrap-hold-menus.md](./slop-wrap-hold-menus.md) |
| Transfer settings between Hex installs | [./slop-preferences-transfer.md](./slop-preferences-transfer.md) |
| Russian letter-hold symbols | [./slop-russian-hold-symbols.md](./slop-russian-hold-symbols.md) |
| Hands-free slide from the Hex key | [./slop-hands-free-slide.md](./slop-hands-free-slide.md) |
| Enter-hold quick actions | [./slop-enter-hold-quick-actions.md](./slop-enter-hold-quick-actions.md) |
| Hide the top strip | [./slop-hide-top-actions.md](./slop-hide-top-actions.md) |
| Russian swipe typing | [Implementation and pilot checks](./slop-russian-swipe-typing.md) |

Russian swipe typing is an off-by-default entry in **Settings › Labs › Fork features**. It loads its bundled Russian model only for eligible swipes and uses the existing swipe insertion and suggestion strip. The implementation brief records the Tatoeba corpus choice, the Cyrillic key mapping, and the APK asset and checksum requirements. Use fresh emulator storage if a saved image boots with its user locked. The tap benchmark's German, Italian, and Bokmål threshold failures also reproduce on the base revision.
