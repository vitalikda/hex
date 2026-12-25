# Enter-hold quick actions

**Hold Enter for quick actions** is an off-by-default Android Labs option. It works on the full typing keyboard with the top strip visible or hidden. Tapping Enter still performs Return or the app's action.

## Apply and try the patch

Cherry-pick `feat(android): add Enter-hold quick actions` after the fork's native letter-hold editing and portable preferences patches. The hide-top-strip patch follows it in the fork's history.

From `android/`, use JDK 21 and install over a build with the same app ID and signing key.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Enable **Settings › Labs › Fork features › Hold Enter for quick actions**, then hold Enter in a normal editor. Slide to an icon and release to run that action. Releasing on Enter or outside the icons cancels. With TalkBack, use the **Quick actions** accessibility action for the labelled menu. The primary row keeps the same order and positions for Emoji, Clipboard, Undo and Redo. Emoji is offered on the letter keyboard and Clipboard when Clipboard history is enabled. Contextual actions sit in a separate row. Undo and Redo use the app editor's history when it supports those commands. Undo dictation, Undo autocorrection and Insert dictation appear only while applicable. Password fields, raw key-event editors and standalone pads keep their usual Enter behavior. The preference transfers as `typing.enterHoldQuickActions`.

## Pitfalls for the next change

- Keep the held Enter key as the touch owner. Consume Enter at the hold timeout, require an in-bounds action on release, and cancel on rollover. The accent popup's nearest-cell hit test would make releasing outside an icon select a shortcut.
- Keep native editor Undo and Redo independent of the letter-hold shortcuts toggle. The editor owns that history, so it may ignore either command.
- Preserve typing context when closing the action menu. The ordinary menu teardown can reset the autocorrection undo record. Check the editor generation before actions from an already-open menu are dispatched.
- The hide-top-strip patch offers contextual recovery through **Hex › Text actions** even with Enter shortcuts off. Keep that fallback when reordering patches or changing menu availability.

## Verification

The standalone patch and the complete stack passed the Android JVM suite. The popup follow-up adds coverage for strict hit testing across unequal rows and popup padding. The API 37 emulator verified the popup with the strip shown and hidden, release-to-cancel, sliding onto Emoji, normal Return, and the labelled accessibility menu. An API 37 emulator verified the menu with the strip visible and hidden, menu entries for Clipboard and editor history, opening Emoji, and Return on a normal tap. It also verified Undo autocorrection through **Hex › Text actions** with Enter shortcuts off. Native editor history behavior varies by app. Physical-device TalkBack and retained speech insertion remain manual checks.
