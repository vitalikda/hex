# Hands-free dictation from the Hex key

Hold Hex until recording starts, slide up to the microphone icon, and release on the target to keep the same recording going. Release on Hex or outside the target to finish push-to-talk. **Finish dictation** and **Cancel dictation** still control hands-free recording.

The slide target uses the [Lucide Mic Audio Lines icon](https://lucide.dev/icons/mic-audio-lines). The icon is 24 dp inside a 100 × 40 dp target when screen width allows.

The regular strip key keeps tap-to-dictate and its existing slide-to-menu gesture before recording starts. The later **Hide top strip** patch also connects the bottom Hex key to the shared gesture. A tap of the bottom Hex key opens its menu. With TalkBack, the strip key's click and the bottom key's **Start hands-free dictation** action start hands-free capture.

## Apply and try the patch

Cherry-pick the commit titled `feat(android): add hands-free slide from the Hex key` before `feat(android): hide idle top actions`. The first commit enables the strip gesture on its own. Apply the second for the bottom-key integration. From `android/`, build with JDK 21 and install over the same app ID and signing key.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

In an editable text field with microphone permission, check a hold and release in place, a slide and release on the callout, and a slide away from the callout before release. Try the strip key on the left and right and the bottom key with **Hide top strip** on. Check Finish, Cancel, and the keyboard hiding mid-gesture. Password fields and unavailable microphone access should never offer the target.

## Pitfalls for the next change

- Wait until the hold starts a recording before showing the icon. Keep the slide target larger than the glyph. Moving early on the strip still opens its menu. The handoff must keep the current capture, without starting a second one.
- Position the callout in screen coordinates and hit-test the same bounds. The popup is non-touchable and non-focusable. The launching key owns the original pointer through release, including a second finger touching the screen. Remove the popup at the end of the hold, when capture ends, and when the view detaches. A failed window attachment or insufficient overhead leaves the usual hold behavior.
- Terra implemented the strip wiring. Luna inspected the popup implementation but had read-only workspace access, so the integration added the shared callout directly. The bottom key depends on this commit. Keep its wiring with the hide-strip patch to preserve cherry-pick order.

## Verification

The standalone strip commit built successfully and passed 663 Android unit tests. The API 37 emulator confirmed that releasing on Hex finishes, releasing on the callout keeps recording active, and sliding away before release finishes. Cancel remains available after switching to hands-free. After replacing the text with the icon, the emulator repeated these checks on the strip key and on the bottom key.
