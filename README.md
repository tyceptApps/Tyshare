<div align="center">

# Tyshare

**Send files to nearby phones. No internet, no account, no shared Wi-Fi.**

[![Build APK](https://github.com/tyceptApps/Tyshare/actions/workflows/build.yml/badge.svg)](https://github.com/tyceptApps/Tyshare/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)

[Download](https://github.com/tyceptApps/Tyshare/releases) ·
[Report a bug](https://github.com/tyceptApps/Tyshare/issues) ·
[Telegram](https://t.me/tycept)

<br>

<img src="docs/screenshots/home.jpg" width="250" alt="Home screen">
&nbsp;
<img src="docs/screenshots/picker.jpg" width="250" alt="File and app picker">
&nbsp;
<img src="docs/screenshots/receive.jpg" width="250" alt="Receive screen">

</div>

## Overview

Keep Bluetooth and Wi-Fi on, open Tyshare on both phones, and they find each
other. Pick what you want to send, tap the other phone (or tap **Scan QR code**
and scan the code on the receiver's Receive screen), and the receiver
accepts. Transfers go straight between the two devices.

## Features

- Send photos, videos, music, documents, installed apps and game data (OBB)
- Pair with a QR code: the receiver shows a code, the sender scans it and the send starts
- Receiver approves every transfer, with live speed and progress
- Works offline, with no account and no servers
- Pipelined transfers that keep the link busy between files
- Spring-based animations tuned to stay smooth on low-end phones

## Install

1. Open the [Releases](https://github.com/tyceptApps/Tyshare/releases) page and download the latest `.apk`.
2. Open it on your phone and allow installs from your browser or file manager if asked.

Or grab the newest build from the **Artifacts** of the latest
[GitHub Actions run](https://github.com/tyceptApps/Tyshare/actions).

## Build from source

Requirements: JDK 17, Android SDK (compileSdk 35), Gradle 8.9.

```bash
git clone https://github.com/tyceptApps/Tyshare.git
cd Tyshare
gradle assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`. Release builds are
signed with the debug key so they install directly. To publish your own build,
create a keystore and replace the `signingConfig` in `app/build.gradle.kts`.
Never commit keystores; they are already in `.gitignore`.

## Project layout

| File | Purpose |
| --- | --- |
| `MainActivity.kt` | Screens, navigation and animations |
| `Data.kt` | Settings storage and the Nearby Connections transfer engine |
| `Picker.kt` | File, media and app picker |
| `Installer.kt` | Installing received APKs |
| `AppIcons.kt` | App icon cache |

## Permissions

| Permission | Why it is needed |
| --- | --- |
| Bluetooth, Nearby Wi-Fi devices, Wi-Fi state, Location (older Android only) | Find and connect to nearby phones |
| Photos, videos, audio, storage | Read the files you choose to send |
| All files access | Read and write game data in `Android/obb` |
| Query all packages | List installed apps so you can send them |
| Install packages | Install APKs you receive, after you confirm |
| Network access | Local transfers between the two phones |

Scanning uses Google's code scanner, which runs inside Google Play services, so
Tyshare itself needs no camera permission. The first scan may download the
scanner module, which needs internet once.

If you publish a fork on Google Play, "Query all packages" and "All files
access" need a policy declaration there.

## Contributing

Pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and
the [Code of Conduct](CODE_OF_CONDUCT.md) first. To report a security issue, see
[SECURITY.md](SECURITY.md).

## Legal

- Licensed under the [MIT License](LICENSE). Third-party components and their
  licenses are listed in [NOTICE.md](NOTICE.md).
- Tyshare is an independent project and is not affiliated with Google, Telegram,
  or any app or game publisher. All trademarks belong to their owners.
- Tyshare only moves files that you choose, between devices you control. You
  are responsible for having the right to share them. Do not use it to
  distribute pirated or otherwise unlawful content.
- The software is provided "as is", without warranty of any kind.

## Support

Questions or help: [t.me/tycept](https://t.me/tycept)
