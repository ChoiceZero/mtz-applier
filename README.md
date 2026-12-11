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

## Project layout

```
app/src/main/java/dev/mtzapplier/
  MtzFile.kt          reads description.xml and the parts of a .mtz
  SavedTheme.kt       keeps the opened theme and hands it to Themes
  ThemesApp.kt        the Themes entry point: state, intents, copy to Downloads
  ThemeKeeper.kt      Keep theme: the service that aborts CHECK_TIME_UP, and its restarter
  ReapplyActivity.kt  the notification's Reapply action
  KeepAlive.kt        battery optimization and HyperOS Autostart settings
  MainActivity.kt     opens themes from the picker, "Open with" and "Share"
  ui/                 Compose screens (main, About) in Material 3 Expressive
```

## Known limits

- Tested on Android 16 and Android 9 emulators against a stand-in Themes app that records what it
  receives, not yet on a Xiaomi phone.
- Themes may refuse a theme written for a newer or older theme engine (`uiVersion`) than it runs.

The app and notification icon is Material Symbols "palette" (Apache 2.0).
