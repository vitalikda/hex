# Russian letter-hold symbols

Russian ЙЦУКЕН had its own Е/Ё and Ь/Ъ holds. The symbol lookups used Latin key names, so ordinary Cyrillic keys missed those lookups even with **Symbols on letter keys** or **SwiftKey layout** enabled.

## Apply and try the patch

Cherry-pick the commit titled `feat(android): add Russian letter-hold symbols`. On this fork it follows the selected-text Shift, letter-hold editing, popup wrapping, and portable preferences patches. From `android/`, use JDK 21 to build and install over the same app ID and signing key.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Choose **Русский** and turn on **Symbols on letter keys** or **SwiftKey layout** in **Settings › Labs › Keyboard**. Hold Ф for @, Ы for #, Б for ?, or Х for №. The straight double quote is on Ч with regular symbols and С with SwiftKey layout. Ж and Э hold « and ». Ь keeps Ъ, and Е keeps Ё. With the number row hidden, the first ten top-row keys still hold their digits first. SwiftKey layout offers its held symbols even when the separate Symbols on letter keys switch is off.

## Pitfalls for the next change

- Russian has 11, 11, and 9 letters in its rows. The shared slots correspond to QWERTY positions, and extra Cyrillic keys have explicit assignments. Keep that choice local to Russian so French and German retain their existing letter-based symbols.
- The key hint, touch popup, and accessible More characters list should resolve the same symbol. Keep currency replacement style-specific. Preserve the preceding digit or the existing Е/Ё choices where they already had a hold.
- A fixed-position editing icon can share the popup with a Russian symbol. Verify default release, sliding to the icon, and More characters separately. The JVM tests cover symbol lookup, shifted letters, both keyboard styles, digit precedence, and the preserved Cyrillic variants.
