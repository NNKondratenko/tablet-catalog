# tablet-catalog: working notes

Portfolio case 7 (wave 1 of the fl.ru / Kwork backlog; fl.ru project 5528217, «Простое приложение для планшета — презентация»). Android catalogue for a showroom tablet: sections → subsections → item card, content in JSON + pictures, kiosk mode, signed builds for RuStore. The starter content is a furniture workshop «Ольхово» (fictional); its pictures are our own renders.

## Commands
- The Android build exists only in CI (`.github/workflows/ci.yml`). This Windows box has no JDK/SDK on purpose: never install them here.
  - Jobs: `build` (`testDebugUnitTest assembleRelease bundleRelease -PversionCode=<run number>`) → `emulator` (`scripts/emulator-smoke.sh` on `pixel_tablet`, API 34) → `release` (tags `v*` only: APK + AAB to GitHub Releases).
  - Screenshots are the `emulator-shots` artifact; `docs/screenshots/` is copied from it (downscaled to 1280 px wide).
- `python tools/render/render.py [model…]`: re-renders the catalogue pictures into `app/src/main/assets/catalog/images/` (numpy + Pillow, ~15 s a picture, single core).

## Layout
- `content/`: `Catalog` model, `CatalogParser` (JSON tree → model, errors with the place in the file, in Russian), `ContentSource` (tablet folder first, then assets).
- `nav/Navigator.kt`: back stack by ids, always mirroring the hierarchy. Pure Kotlin, tested.
- `kiosk/`: `KioskRules` + `PinGate` (pure, tested), `KioskController` (lock task, device owner, home trampoline, immersive).
- `ui/`: Compose screens. `LocalWide` (≥ 720 dp) switches the tablet layout: two-pane card, breadcrumbs, bigger type.

## Rules that matter
- Content rules live in the parser and in `ShippedCatalogTest`: the shipped catalog.json must have no errors, no warnings, no unused pictures. Editors get a red CI instead of a broken showroom.
- Customer-facing text is Russian. The content never says «демо», «пример», «тест».
- Kiosk: full lock only as device owner (`adb shell dpm set-device-owner ru.nnk.tabletcatalog/.kiosk.KioskAdminReceiver`, on a tablet with no accounts). Otherwise screen pinning, requested only when staff switch the mode on (never from onResume: it would loop the system prompt).
- The home screen of a kiosk tablet is `KioskHomeActivity`, a trampoline, NOT an activity-alias of MainActivity: disabling a component finishes its running activities, and the alias would close the catalogue when the kiosk is switched off. The trampoline has its own `taskAffinity`: otherwise MainActivity lands in the trampoline's task after a reboot, and disabling the trampoline closes that whole task (caught by the smoke test).
- A device-owner kiosk disables the keyguard (`setKeyguardDisabled`), so a reboot opens straight into the catalogue; switching the kiosk off enables it again, and after a reboot that means the swipe screen appears at once. `am force-stop` does not kill a device owner in lock task: the smoke test checks the restart with a real `adb reboot`.
- Dialogs are separate windows: their roots use `reportTouches(LocalLastTouch.current)` and `testTagsAsResourceId`, or the idle timer closes them under the visitor's finger and uiautomator can't find their tags.
- The service menu opens on a 3-second hold on the logo (adb: `input swipe x y x y 3800`). PIN from catalog.json (`kiosk.pin`) until changed on the tablet.
- Signing: the RuStore key is NOT in the repo. GitHub secrets `RELEASE_KEYSTORE_B64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`; the owner's copy is in `C:\Users\the1w\.keys\tablet-catalog\`. A tag build fails without them; a branch build without them signs with the debug key and warns.
- Release builds are minified (R8). Classes referenced only from adb or the manifest are kept by `proguard-rules.pro` / aapt rules.
