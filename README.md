# MTZ Applier

Applies HyperOS/MIUI theme files (`.mtz`) on Xiaomi, Redmi and POCO phones, including global
ROMs whose Themes app has no import button. It does what
[MTZ Tester](https://play.google.com/store/apps/details?id=com.arteneta.miuithemetester) does, as
a small open-source app with no ads.

<img src="docs/screenshot.png" width="270" alt="MTZ Applier with a theme opened, ready to apply"> <img src="docs/about.png" width="270" alt="The About page: developer, source code, support and legal">

## Using it

1. Open a theme: tap **Choose a theme**, or open a `.mtz` with MTZ Applier from a file manager or
   share it to the app. The app checks that it is a theme and shows its title, designer and what
   it changes (icons, wallpaper, lock screen, status bar…).
2. Tap **Apply**. The Themes app opens on the theme; if it asks, tap Apply there too.
   If nothing changes, tap **Try the other way**, which some Themes versions need.
3. Leave **Keep theme** on (applying turns it on). Themes treats a theme applied this way as a
   trial and switches back to the default later; Keep theme stops that. Allow notifications, and
   follow **Battery** and **Autostart** so HyperOS doesn't stop it.

The **Theme kept** notification has **Reapply**, to hand the theme to Themes again after it switched
back, and **Stop**.

The **ⓘ** button opens **About**: the developer, the source code, where to report a problem, and
the legal notes (privacy, open-source licenses, and that the app isn't affiliated with Xiaomi).
The app has no internet permission and collects no data.

## Theme editor

The **Editor** tab in the pill-shaped bar at the bottom makes themes from scratch or edits existing
ones, in the spirit of theme editors such as ChaoMe. Every change is a step you can undo or redo,
and the theme page shows a live preview of the home screen, lock screen and icons, with a
before/after slider against the theme as it was opened.

<img src="docs/editor-library.png" width="200" alt="The theme library with three themes and the pill-shaped navigation bar"> <img src="docs/editor-project.png" width="200" alt="A theme's page: home screen preview, Apply to this phone, Save .mtz and Share"> <img src="docs/editor-lockscreen.png" width="200" alt="The lock screen builder with a stacked clock over a depth layer"> <img src="docs/editor-maml.png" width="200" alt="The MAML code editor with its live preview">

- **Start** from a light, dark, blank or font-only template, open a `.mtz`, `.zip` or `.bak`
  (store themes with `.mrm`/`.mrc` rights files are refused), or edit the theme opened in Apply.
- **Library**: search, sort, duplicate, delete, share and compare two themes side by side.
- **Look**: details with translations and the system version; home and lock wallpapers; a lock
  screen builder (clock style, date, text, depth layer, separate dark mode); always-on display;
  2×4 and 2×2 clock widgets; launcher, status bar, notification shade, Control Center, volume and
  navigation bar colors, sizes and pictures; a palette, also taken from the wallpaper; presets;
  fingerprint icon and unlock animation; system fonts with weights; ringtones, system sounds and
  boot animation; contacts, dialer, Messaging, call screen, power menu, recents and app
  backgrounds; hiding status bar icons.
- **Icons**: pick a picture or two layers per app, import a zip or folder of pictures (named by
  package or app name), reshape the apps' own icons, use an installed ADW/Nova icon pack, give
  unthemed apps a shape and plate, batch effects (shape, size, plate, saturation, tint, shadow,
  border), Monet-style icons, and dynamic icons.
- **Advanced**: a file browser for every file in the theme, an XML editor, every value in every
  `theme_values.xml`, the catalogue of names themes can change, a nine-patch editor, and a MAML
  code editor with a live preview.
- **Tools**: a theme checker, store preview images, combining parts of another theme, and
  converting for another MIUI or HyperOS version.
- **Finish**: **Save .mtz**, **Share**, or **Apply to this phone**, which hands the theme to the
  Apply tab.

A theme being edited is an unpacked folder in the app's storage. Parts that are nested zips in a
`.mtz` (icons, lock screen, each app's package) are plain folders while editing and are zipped
again on export, with `description.xml` first.

## Converting icon packs

The **Convert** tab turns an icon pack in one format into another.

<img src="docs/convert-start.png" width="200" alt="The Convert tab: open an icon pack, installed packs, and the formats it reads"> <img src="docs/convert-pack.png" width="200" alt="An icon pack app opened, with its icons and the formats to convert it to">

| In | Out |
| --- | --- |
| A `.mtz` theme (its icons part) | A `.mtz` with only icons: **Save**, **Share**, **Apply** or **Edit** in the editor |
| An installed ADW / Nova icon pack, or its `.apk` file (not installed) | A launcher icon pack source: `appfilter.xml`, `drawable.xml` and `res/drawable-nodpi/` pictures |
| A launcher icon pack source zip (`appfilter.xml` and pictures) | A zip of PNGs named by package (`com.android.chrome.png`) |
| A zip of pictures named by package, component or app name | The `icons` zip that goes inside a theme |
| A theme's `icons` zip | |

A theme names an icon by package; a launcher pack names it by activity
(`ComponentInfo{package/activity}`). Converting a theme to a launcher pack takes each app's
launcher activity from the apps on the phone; icons for apps that aren't installed keep their
picture and stay out of `appfilter.xml`. Each pack's look for apps without an icon (plate, mask and
overlay) carries over as `icon_background`/`icon_mask`/`icon_border` in a theme and
`iconback`/`iconmask`/`iconupon` in a launcher pack.

Before converting you can pick the **icon size** (the format's usual size, or 144, 192, 256 or
432 pixels), cut every app icon to one **shape** (circle, squircle or rounded square; the plate,
mask and overlay keep theirs), keep **only apps on this phone**, and drop the **look for other
apps**.

The launcher pack comes out as source files laid out like an icon pack project's `app/src/main`,
not as an app: drop them into an icon pack template (such as Blueprint or CandyBar) to build one.

## How it works

Outside China the Themes app only installs store themes. Theme tools get in through
`com.android.thememanager.ApplyThemeForScreenshot`, an exported activity that applies a file by
path. MTZ Applier:

1. Copies the picked theme into its own storage (so it can reapply it later), then to
   `Download/MtzApplier/`, a path Themes can read. Earlier copies there are replaced.
2. Starts `ApplyThemeForScreenshot` with the extras MTZ Tester sends:
   `api_called_from=com.android.thememanager`, `theme_file_path=<path>` and
   `ver2_step=ver2_step_apply`. **Try the other way** sends MTZ Tester's other variant: a `VIEW`
   intent with `RestorFromConfigurationChange=false` instead of `ver2_step`.
3. When the trial is over, Themes sends the ordered broadcast `miui.intent.action.CHECK_TIME_UP`
   and its own receiver switches back to the default theme. **Keep theme** is a foreground service
   that receives that broadcast first, at the highest priority, and aborts it. It starts again
   after a reboot or an app update.

Store updates of Themes tend to close the entry point. The app checks for that (the activity is
missing or no longer exported) and points to **Uninstall updates** on the Themes app page, which
usually opens it again. Both the entry point and the broadcast are undocumented, so a Themes
update can break either one.

A `.mtz` is a zip with `description.xml` (title, designer, version) and one entry per themed
part: `icons`, `wallpaper`, `lockscreen`, or an app's package name such as `com.android.systemui`.

## Building

Requirements: JDK 17+ and the Android SDK (compileSdk 37.2). `local.properties` must point at the
SDK (`sdk.dir=/path/to/Android/Sdk`).

```sh
./gradlew :app:testDebugUnitTest    # unit tests
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease      # minified; set ANDROID_KEYSTORE_* env vars to sign with your key
```

Release signing reads `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and
`ANDROID_KEY_PASSWORD`; without them the release build is signed with the debug key.

## CI

`.github/workflows/build.yml` runs on every pull request and every push to `main`. It runs the unit
tests, builds the debug APK and attaches it to the run (Artifacts → `MTZ-Applier-debug`), so you
can install a build without setting up Android Studio.

### Releases

Two workflows publish a signed release APK to GitHub Releases. Neither runs on push; start them
from **Actions → Release / Prerelease → Run workflow**:

- **Release** takes a version such as `1.2.0`, tags `v1.2.0` and publishes it as the latest release.
- **Prerelease** takes the version it leads up to, such as `1.2.0`, and publishes
  `v1.2.0-pre.<run number>` as a prerelease.

Both run the unit tests, build the minified APK (`MTZ-Applier-<version>.apk`) with the commit count
as its version code, check that it isn't signed with the debug key, and attach it with generated
release notes. They share `.github/workflows/publish.yml`.

Every release is signed with the same key, so a new APK installs as an update over the old one.
The key comes from four repository secrets (**Settings → Secrets and variables → Actions**):

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | the keystore file, base64-encoded (`base64 -w0 release.jks`) |
| `ANDROID_KEYSTORE_PASSWORD` | the keystore password |
| `ANDROID_KEY_ALIAS` | the key's alias |
| `ANDROID_KEY_PASSWORD` | the key's password |

To make a key:

```sh
keytool -genkeypair -keystore release.jks -alias mtzapplier -keyalg RSA -keysize 4096 -validity 10000
```

Keep a backup of the keystore and its passwords: without them, later releases can't update
installed copies.

## Project layout

```
app/src/main/java/dev/mtzapplier/
  MtzFile.kt          reads description.xml and the parts of a .mtz
  SavedTheme.kt       keeps the opened theme and hands it to Themes
  ThemesApp.kt        the Themes entry point: state, intents, copy to Downloads
  ThemeKeeper.kt      Keep theme: the service that aborts CHECK_TIME_UP, and its restarter
  ReapplyActivity.kt  the notification's Reapply action
  KeepAlive.kt        battery optimization and HyperOS Autostart settings
  MainActivity.kt     the Apply, Editor and Convert tabs; opens themes from the picker, "Open with" and "Share"
  editor/             the theme editor's model, with no UI
    ThemeProject.kt     an unpacked theme, and its undo/redo journal
    ThemeArchive.kt     unpacks and packs .mtz files, nested zips included
    ThemeXml.kt         description.xml and theme_values.xml
    Maml.kt             MAML: expressions, and the lock screen, AOD, clock and dynamic icon builders
    Catalog.kt          the values, pictures and sounds each editor screen changes
    ThemeTools.kt       convert, combine, palettes, presets, nine-patches, the theme checker
    Images.kt, IconTools.kt, Apps.kt   pictures, icon effects, installed apps and icon packs
    Previews.kt         the home, lock screen and icon previews
    ProjectLibrary.kt   the saved themes, templates, import and export
    EditorViewModel.kt  the editor's state, screens and steps
  convert/            the Convert tab: icon packs from one format to another
    IconPackFormats.kt  reads and writes .mtz icons, launcher pack sources and picture zips
    IconPackSources.kt  installed icon packs and .apk files, read through Android
    ConvertViewModel.kt the tab's state, conversions and where they go
  ui/                 Compose screens in Material 3 Expressive
    PillNavBar.kt       the floating pill-shaped tab bar
    editor/             the editor's screens
    convert/            the Convert tab's screen
```

## Known limits

- Tested on Android 16 and Android 9 emulators against a stand-in Themes app that records what it
  receives, not yet on a Xiaomi phone.
- Themes may refuse a theme written for a newer or older theme engine (`uiVersion`) than it runs.
- The editor writes the file paths, value names and `uiVersion` numbers that published themes use,
  but which ones a given MIUI or HyperOS version reads hasn't been checked on a Xiaomi phone yet.
  The MAML preview draws the common elements (images, text, clocks, shapes), not every MAML
  feature.
- Convert can't build an installable icon pack app; it writes the pack's source for a template.

The app and notification icon is Material Symbols "palette" (Apache 2.0).
