# Tyshare

Send files to nearby phones. No internet, no account, no shared Wi-Fi.
Keep Bluetooth and Wi-Fi on, open Tyshare on both phones, and they find each other.

Android app written in Kotlin with Jetpack Compose. It uses Google's Nearby
Connections API for discovery and transfer.

## Features

- Send photos, videos, audio, files and installed apps (including game data) to nearby phones
- Accept or decline incoming transfers, with live speed and progress
- Works offline, nothing leaves your devices
- Light and dark themes, tuned for smooth scrolling and animation

## Build

Requirements: JDK 17, Android SDK (compileSdk 35), Gradle 8.9.

```bash
gradle assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. The release build is signed
with the debug key so it installs directly. To publish your own build, create a
keystore and replace the `signingConfig` in `app/build.gradle.kts`. Never commit
keystores (they are in `.gitignore`).

GitHub Actions builds an APK on every push (`.github/workflows/build.yml`);
download it from the run's **Artifacts**.

## Project layout

| File | What it does |
| --- | --- |
| `MainActivity.kt` | UI, screens and navigation |
| `Data.kt` | Settings storage and the Nearby Connections transfer engine |
| `Picker.kt` | File / media / app picker |
| `Installer.kt` | Installing received APKs |
| `AppIcons.kt` | Drawn icons |

## Contributing

Issues and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).

## Community

Questions or help: https://t.me/tycept

## License

[MIT](LICENSE). Third-party components are listed in [NOTICE.md](NOTICE.md).
