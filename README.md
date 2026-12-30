# Silvara

[![Android build](https://github.com/Wolfkid200444/Silvara/actions/workflows/android.yml/badge.svg)](https://github.com/Wolfkid200444/Silvara/actions/workflows/android.yml)

An unofficial Android mod manager for the **Silver Palace**.
Browse GameBanana, install mods, switch individual mods on or off and check for updates. Built with Kotlin, Jetpack Compose and Material 3.

## Screenshots

| Mods | Browse (GameBanana) | Settings |
| :---: | :---: | :---: |
| ![Mods tab](docs/screenshots/mods.png) | ![Browse tab](docs/screenshots/browse.png) | ![Settings tab](docs/screenshots/settings.png) |

## Install Silvara

1. Download the signed `Silvara-X.Y.Z.apk` from [GitHub Releases](https://github.com/Wolfkid200444/Silvara/releases/latest).
2. Open the APK on Android 9 or newer and follow the installation prompts.
3. Install and open Silver Palace. Finish the initial game download and exit the game.
4. Install [Shizuku](https://shizuku.rikka.app/download/). On Android 11 or later, pair once with Wireless debugging and tap **Start**. Alternatively, connect a computer with [Platform Tools](https://developer.android.com/tools/releases/platform-tools), enable USB debugging, approve the computer and run the command shown in Shizuku. See the [official setup guide](https://shizuku.rikka.app/guide/setup/).
5. Open Silvara and grant access in the Shizuku prompt. Once the folder check succeeds you can unplug the cable. Restart Shizuku after rebooting the phone. Browsing works without this permission.

**Switching from a development build?** Disable your active mods in the dev app first. The signed app installs separately and has its own library. Grant Shizuku access to the new app and download your mods there. Uninstalling the dev app deletes its private library and can leave enabled files in the game folder. Future signed updates keep your library in place.

## Check Shizuku

Open **Settings → Shizuku service** and tap the access button. **Check now** refreshes the timestamp and checks the Shizuku service, Silvara’s permission and read/write access to the Silver Palace folder. **Shizuku ready** means all three checks passed. If the service is off, start it in Shizuku. If permission is missing, authorize Silvara. If only the folder check fails, open the Google Play edition of Silver Palace and finish downloading game data.

## Settings and game controls

Open **Settings** to change the theme, use Android wallpaper colors on Android 12+, turn automatic update checks on or off, choose whether new mods activate automatically, or require confirmation before switching mods. Changes are saved immediately. Experimental skin installs and removals still require confirmation.

While Silvara is open and connected, the Mods tab checks whether Silver Palace is running. **Return** resumes it. **Stop game** asks before force-stopping the Google Play package. Save your progress first. Silvara never stops the game automatically.

## Browse GameBanana

Search by title, creator, character, GameBanana mod ID or link. Try `Cinderella balticag` to narrow the results to one creator’s Cinderella skins. Pick a character from the portrait row or tap the filter icon in the search bar. **Tested** shows files confirmed in game on Android. Sort by newest, likes, recent changes or name.

Tap a card to check the current download, swipe through the author’s previews and review compatibility before installing. When several eligible downloads exist, choose one explicitly. **Web** opens the original submission. **Unverified** means the catalog has no current confirmation. **Android file** means the author labeled a download for Android. **Experimental** skins need confirmation before installing. **Tested** applies only to the specific file that was verified in game.

Silvara caches the last complete GameBanana index on the device. Search and filters work offline while that cache is available. The catalog excludes obsolete submissions, entries flagged with content ratings and listings without files. Some results are for desktop. Current file checks and downloads need a connection. Tap **Refresh** to try again after a connection failure.

## Manage mods and profiles

**Mods** opens on the last active profile. **Default** is always available and receives new downloads until you choose a custom profile. All profiles share the same installed files. The number on each tab counts enabled mods.

- Tap **+** in the profile row to copy your current switches into a new profile. Tap another tab to apply its switches. Silvara asks before changing game files. Tap the active tab to manage profiles and delete inactive custom profiles.
- Tap **+** beside search to import a local ZIP or PAK. Imported files start disabled and have no automatic updates. Check the source and compatibility yourself before switching them on.
- Tap a mod to see details, including its installed files offline. Use the three-dot menu to favorite a mod or remove it from every profile.
- Tap **Filter** in the search bar to combine status, character and category, sort by date added, name, character, enabled state or size, or change the layout. Mods and Browse remember separate layouts.
- Open **Settings → Storage & game files** for device space, private mod storage, the game path and file verification. Open **App & mod updates** to check for new releases.

New downloads stay switched off if the game is running, if automatic activation is off, or if another skin for the same character is enabled. Close Silver Palace before changing active files, then turn on the downloaded mod in Mods without downloading it again. Launch the game to see changes.

## Compatibility and updates

- [SP Interactive Map](https://gamebanana.com/mods/759392) by Ovolya is confirmed working with the Android 0.8 download on a Galaxy Z Fold6. The Windows download is excluded.
- **Skins** lists GameBanana character categories. Unverified mods require a separate confirmation. Verified mobile mods are listed in [verified-mods.json](app/src/main/resources/verified-mods.json).
- **App & mod updates** checks the latest stable GitHub release and each installed mod on startup or on demand. Mod updates preserve the enabled state. A newer file must have a new GameBanana file ID and later upload order. Replacing a mod with a different set of filenames requires removing the old one first.

Silvara accepts standalone `.pak`, `.utoc` or `.ucas` files, or `.zip` and `.7z` archives containing one or more Unreal `.pak`/`.utoc`/`.ucas` files, up to 512 MiB unpacked. Bundled documentation (`.md`/`.txt`) and preview images are kept private inside Silvara so you can view them in the mod sheet without copying them into Silver Palace's `Saved/Paks` folder. Unknown executables and desktop-only loaders are unsupported. A preview or a clean scan does not establish compatibility or safety. Mods can break after patches or conflict with game rules. Use only files you trust.

### Recovery

If the game fails to start, close it fully, reconnect Shizuku and disable the last mod. Silvara checks managed file hashes before changing anything and refuses to overwrite external changes. If you lose the library, use a computer to move only the specific mod files you installed out of this folder. Keep the game's **BaseResource** directory intact.

```text
Android/data/com.elementagames.silverpalace.google/files/UnrealGame/SilverPalace/SilverPalace/Saved/Paks/
```

Silvara uses a Shizuku user service to manage these mod files, check the game process and stop Silver Palace on request. It does not modify the APK or game saves. Network requests go to GameBanana for listings, previews and downloads, and GitHub for Silvara updates. No analytics service is included.

## Building and versioning

Use JDK 17 and Android SDK platform 35 with Build Tools 35.0.0. Set `ANDROID_HOME` or configure `sdk.dir` in a local, untracked `local.properties`.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

[version.properties](version.properties) is the source of truth. Increase `VERSION_NAME` using `major.minor.patch`. Android version codes use `major × 1,000,000 + minor × 1,000 + patch`, with minor and patch limited to 999. The minimum Android API is 28. Development builds use `io.github.silvara.debug`, separate from `io.github.silvara`.

[GitHub Actions](.github/workflows/android.yml) tests and builds pushes to main, pull requests, version tags and manual runs. Temporary build artifacts contain a development APK with a temporary debug certificate, an unsigned optimized APK for verification and SHA-256 checksums.

To publish, push the version change to main, then push a matching annotated tag. The tag message becomes the release notes. For example, after bumping to 0.3.1 and committing the changes, run `git tag -a v0.3.1 -m "Describe the changes here"` and `git push origin v0.3.1`.

Only a new version tag triggers signing after the build, tests and lint pass. The GitHub `release` environment holds `SILVARA_KEYSTORE_BASE64` (PKCS12, alias `silvara`) and `SILVARA_STORE_PASSWORD`. The release job checks the package, version and signing certificate before publishing `Silvara-X.Y.Z.apk` and `SHA256SUMS`. Keep a private backup of the original key and password for future updates.

The updater verifies GitHub's SHA-256 digest, package, version code and signing certificate before opening Android's installer for approval. Development builds link to the release page instead.

## Credits

Inspired by [Silverium](https://github.com/Wolfkid200444/Silverium---open-source) and [Aurora](https://github.com/Daturaxoxo/Aurora). Uses [Shizuku](https://github.com/RikkaApps/Shizuku-API) and the GameBanana API. The app reads Silver Palace’s icon from the installed game and loads mod images from the authors’ submissions. The launcher icon uses Android Open Source Project’s Material Icons Rounded Castle, adapted for Android launcher padding and tint under [Apache 2.0](notices/Apache-2.0.txt). No game or mod files are bundled.
