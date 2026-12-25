# Local Android emulator smoke tests

Use a disposable emulator to check Hex in a real Android input field. The helper starts a headless emulator, installs the debug APK, selects Hex as the input method, and opens the Android Settings search field.

## Setup

Follow the [Android build instructions](README.md#build-and-run). Install Android Emulator and Platform-Tools in the same SDK. In Android Studio Device Manager, create an ARM64 phone AVD with a Google APIs image and Settings search. The helper was tested with a Pixel 10 template and the Google APIs ARM64 API 37.1 image. Set `ANDROID_HOME` or `ANDROID_SDK_ROOT` if your SDK lives outside the default macOS SDK directory. Use `emulator -list-avds` to find the template name.

From the repository root:

```sh
(cd android && ./gradlew :app:assembleDebug)
android/scripts/emulator-smoke.py --avd Pixel_10
```

The script uses Python 3. It reads the template's configuration and starts with fresh guest storage. It shuts down its own emulator and removes the temporary AVD on exit. The emulator log stays under `android/build/emulator-smoke/`.

## Run checks in the guest

Pass a command after `--` to use the guest before it shuts down. The helper sets `ANDROID_SERIAL` for that command. Any tools that ignore it should take the emulator serial explicitly.

```sh
android/scripts/emulator-smoke.py --avd Pixel_10 -- adb shell settings get secure default_input_method
android/scripts/emulator-smoke.py --avd Pixel_10 -- sh -c 'adb shell wm user-rotation lock 1 && adb shell dumpsys input_method'
```

Use `--apk` for a different Hex debug APK, `--port` for a different free even emulator port, or `--timeout` for a slow cold boot. Keep feature-specific gestures and assertions in the command that calls the helper. For portrait and landscape checks, capture coordinates separately for each orientation.

## Troubleshooting

- If the emulator exits early, check the printed emulator log for an unavailable port, missing system image, or host acceleration error.
- If Android boots but stays locked, use a fresh Google APIs phone template. The helper waits for the guest user to unlock before installing Hex.
- If the Settings search field fails to open, check the system image and Settings search layout. The helper expects a searchable phone Settings app.
