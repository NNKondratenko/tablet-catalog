# Tablet presentation catalog (Android, RuStore)

**English** · [Русский](README.ru.md)

An app for a tablet in a showroom or at a trade show. Visitors browse the catalog: section → subsection → item card with photos, a description and specifications. The content is stored as JSON and image files, so it can be changed without a developer. There is a kiosk mode: visitors can't switch the tablet to another app, the catalog returns to its home screen by itself after a couple of minutes without a touch, and only a PIN turns the mode off. The build is signed and ready for publishing on RuStore (the Russian Android app store).

![Home screen on a tablet](docs/screenshots/1-home.png)

## The brief

A request posted on fl.ru (a Russian freelance marketplace): "We have the design and the content. We need an app. Basically, it's a catalog. Section — subsection — description. Publishing on RuStore."

What mattered:
- **Content separate from code.** The app owner adds items and changes prices and photos without a developer. If the file has an error, the app shows exactly where it is and doesn't crash.
- **A tablet in a public place.** A visitor must not be able to leave the catalog for the settings or a browser. The next visitor should see the home screen, not an item card opened half an hour ago.
- **Offline.** There may be no internet at a trade show, so everything ships inside the app.
- **Publishing on RuStore.** One permanent signing key; `versionCode` goes up with every build.

## What was built

| | |
|---|---|
| ![Section](docs/screenshots/2-section.png) | ![Subsection](docs/screenshots/3-subsection.png) |
| Section: subsections as tiles | Subsection: models with prices |
| ![Item card](docs/screenshots/4-item.png) | ![Full-screen photo](docs/screenshots/6-fullscreen.png) |
| Item card: gallery, description, specifications, switching to a neighboring model | Full-screen photo, swipe to browse |

- **Navigation.** Home → section → subsection → item card. On a tablet there are breadcrumbs at the top, and every level is tappable. The Back button and the system back gesture work the same way. From an item card you can go to the previous or next model in its subsection.
- **Gallery.** Swipe through the photos, with thumbnails below. A tap opens a full-screen view.
- **Adaptive layout.** On a tablet the item card has two columns (photos on the left, text on the right); on a phone it has one. Fonts are larger on a tablet.
- **Branding from the file.** The name, tagline, logo, accent color and background color are set in `catalog.json`.
- **Works offline.** The app has no network permission.

### Kiosk mode

| | |
|---|---|
| ![PIN](docs/screenshots/8-service-menu.png) | ![Kiosk](docs/screenshots/9-kiosk.png) |
| Service menu after the PIN | Catalog in kiosk mode: no system bars |

- **Getting into the service menu.** Press and hold the logo for 3 seconds, then enter the PIN. A visitor won't get there by accident. After 5 wrong PINs, entry is blocked for a minute.
- **Full lockdown.** If the tablet is set up as a dedicated device (device owner, see below), there is no status bar, no Home or Recents button and no notification shade. After a reboot, the catalog opens by itself instead of the Android home screen, and the lock screen doesn't appear (unless a lock screen PIN is set on the tablet).
- **Screen pinning.** On any tablet without that setup, Android's built-in screen pinning is turned on.
- **Back to the home screen** after 30 seconds to 10 minutes without a touch. Open photos and service windows close too.
- **The screen stays on** while kiosk mode is on.
- **Turning the mode off** is possible only from the service menu, with the PIN.

## Changing the content

The whole catalog is in the `app/src/main/assets/catalog/` folder:

```
catalog/
├── catalog.json      ← text, prices, structure
└── images/           ← photos (JPG or PNG, ideally 1200×900 or larger, 4:3)
```

The structure of `catalog.json` (the text values are in Russian, like the shipped catalog):

```jsonc
{
  "company": {
    "name": "Ольхово",                       // in the header on every screen
    "tagline": "Мебель из массива…",          // large text on the home screen (optional)
    "logo": "images/logo.png",                // optional; without it, the app icon is shown
    "footer": "Цены указаны за базовый…"      // a line at the bottom of the home screen (optional)
  },
  "theme": { "accent": "#2F4A3A", "background": "#F4F1EC" },   // optional
  "kiosk": { "pin": "1234", "idleSeconds": 120 },                // PIN (until changed on the tablet), idle timeout
  "sections": [                               // sections
    {
      "id": "dining",                         // lowercase Latin letters, digits, hyphens; unique within its list
      "title": "Столовая",
      "description": "Обеденные столы, стулья и скамьи",          // optional
      "cover": "images/cover-dining.jpg",                          // optional
      "subsections": [                        // subsections
        {
          "id": "tables",
          "title": "Обеденные столы",
          "items": [                          // items
            {
              "id": "ladoga",
              "title": "Стол «Ладога»",
              "subtitle": "На 6–8 человек",   // optional
              "price": "от 96 000 ₽",         // optional, any text
              "images": ["images/table-ladoga-1.jpg", "images/table-ladoga-2.jpg"],
              "description": "Первый абзац.\n\nВторой абзац.",
              "specs": { "Размеры": "1800 × 900 × 750 мм", "Материал": "Массив дуба" }
            }
          ]
        }
      ]
    }
  ]
}
```

- Sections, items and spec rows appear on screen in the same order as in the file.
- If a section or subsection has no `cover`, its tile shows the first photo of the first item.
- An empty line in `description` starts a new paragraph.

There are two ways to update the content:

1. **Through GitHub (a new app version).** Edit `catalog.json` and upload photos right on the GitHub website. CI checks the file: typos in field names, missing required fields, missing photos, duplicate `id` values. An error is shown with its place in the file, for example `sections[1].subsections[0].items[2].title: поле обязательно` (Russian for "field is required"). If there are no errors, CI builds a new APK.
2. **Directly on the tablet, without a new build.** Connect the tablet to a computer over USB and copy the `catalog` folder (the same layout: `catalog.json` and `images/`) to `Android/data/ru.nnk.tabletcatalog/files/`. In the service menu, tap "Перечитать контент" (Reload content). If the file has errors, the app shows the built-in catalog, and the service menu lists the errors. The showcase keeps working either way.

   ![Service menu: the file on the tablet has an error](docs/screenshots/13-broken-device-file.png)

## Setting up a dedicated tablet (full kiosk)

Do this once, before signing in to a Google account on the tablet (or after a factory reset):

1. Enable USB debugging on the tablet (Settings → About tablet → tap "Build number" 7 times → Developer options → USB debugging).
2. Install the app (from RuStore or as an APK) and run this from a computer:
   ```
   adb shell dpm set-device-owner ru.nnk.tabletcatalog/.kiosk.KioskAdminReceiver
   ```
3. Open the catalog, press and hold the logo for 3 seconds, enter the PIN and tap "Включить режим киоска" (Turn on kiosk mode).
4. The first time, Android shows a one-time hint about full-screen mode. Tap "Got it" and it won't appear again.

Device owner mode can only be removed by a factory reset. Without step 2, kiosk mode still works, but through Android's built-in screen pinning.

## Publishing on RuStore

GitHub Actions builds the app. For every `v*` tag (for example, `v1.0.0`) it publishes the signed `TabletCatalog.apk` and `TabletCatalog.aab` to [Releases](../../releases). `versionCode` comes from the CI run number, so it always goes up.

The signing key is kept in the repository secrets: `RELEASE_KEYSTORE_B64` (PKCS12 in base64), `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`. **Keep a backup copy of the key separately.** RuStore checks that every update is signed with the same certificate. If the signature changes, all versions will have to be uploaded and published again.

RuStore Console checklist ([RuStore help](https://www.rustore.ru/help/developers/publishing-and-verifying-apps/app-publication/)):

- [ ] A developer account in the [RuStore Console](https://console.rustore.ru/). A new app can be created by a user with the "Владелец компании" (Company owner) role.
- [ ] The file. The simplest option is the **APK** from Releases: it is already signed. An **AAB** is accepted too, but then the signing key is uploaded to the console separately, before the file.
- [ ] App name: up to 30 characters, unique. For example, "Ольхово. Каталог" (Olkhovo. Catalog).
- [ ] Short description: up to 80 characters. Full description: up to 4,000 characters.
- [ ] Category and age rating.
- [ ] Icon: 512×512 px, PNG or JPG, up to 3 MB, no transparent background.
- [ ] Screenshots: at least 3 for phones, PNG or JPG up to 3 MB. Tablet screenshots are uploaded separately, up to 5 MB; you can take them from `docs/screenshots` or the `emulator-shots` CI artifact.
- [ ] Developer contacts, at least one: email, website, a group on VK (a Russian social network) or MAX (a Russian messenger).
- [ ] "Безопасность данных" (Data safety). The app collects no user data and doesn't go online, so it doesn't need a privacy policy.
- [ ] "Что нового" (What's new) is filled in for every version.
- [ ] For an update: the signature matches the previous version, and `versionCode` is higher than before (CI takes care of both).

## Testing

- **Unit tests** (`app/src/test`):
  - `catalog.json` parsing: required fields, types, `id` values, empty lists, BOM, error messages with the path in the file;
  - navigation: the stack, Back, breadcrumbs, moving to neighboring items, keeping your place after a content reload;
  - kiosk rules: PIN, lockout after wrong attempts, idle timer;
  - the shipped catalog: no errors or warnings, every photo in place, no extra files.
- **Pixel Tablet emulator, Android 14** (`scripts/emulator-smoke.sh`): on every push, it installs the release APK and checks:
  1. Walking through the catalog to an item card, swiping the gallery, the full-screen view, moving to the next model.
  2. Kiosk mode as device owner: lock task mode, the Home button doesn't take you out of the catalog, back to the home screen after 30 seconds without a touch.
  3. A real reboot of the tablet: the catalog opens by itself instead of the Android home screen and locks again.
  4. A wrong PIN is rejected; the right PIN turns the mode off.
  5. Loading content from the tablet's folder, and falling back to the built-in catalog when the file is broken.
  6. The phone layout on the same build.

  The screenshots in this README come from this run.

| | |
|---|---|
| ![Phone: home screen](docs/screenshots/14-phone-home.png) | ![Phone: item card](docs/screenshots/15-phone-item.png) |

## Tech stack

Kotlin, Jetpack Compose (Material 3), Coil 3, kotlinx.serialization (JSON), Android Lock Task / Device Policy Manager, GitHub Actions with an emulator.

The starter content is the catalog of "Ольхово" (Olkhovo), a fictional furniture workshop; the app owner replaces it with their own content. The furniture photos are renders of our own 3D models (`tools/render/render.py`).
