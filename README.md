# Silvara

[![Android build](https://github.com/Wolfkid200444/Silvara/actions/workflows/android.yml/badge.svg)](https://github.com/Wolfkid200444/Silvara/actions/workflows/android.yml)

An unofficial Android mod manager for the **Google Play edition of Silver Palace**.
Browse GameBanana, install mods, switch individual mods on or off and check for updates. Built with Kotlin, Jetpack Compose and Material 3.

## Try the development build

1. Open a successful [Android workflow run](https://github.com/Wolfkid200444/Silvara/actions/workflows/android.yml) while signed in to GitHub. Download its Silvara artifact and extract it.
2. Install the APK ending in `-dev.apk`. The unsigned APK is for build verification only.
3. Install and open Silver Palace. Finish the initial game download and exit the game.
4. Install [Shizuku](https://shizuku.rikka.app/download/). On Android 11 or later, pair once with Wireless debugging and tap **Start**. Alternatively, connect a computer with [Platform Tools](https://developer.android.com/tools/releases/platform-tools), enable USB debugging, approve the computer and run the command shown in Shizuku. See the [official setup guide](https://shizuku.rikka.app/guide/setup/).
5. Open Silvara and grant access in the Shizuku prompt. Once the folder check succeeds you can unplug the cable. Restart Shizuku after rebooting the phone. Browsing works without this permission.

CI uses temporary debug certificates. APKs from different builds may not install over one another. **Disable or remove your mods before uninstalling Silvara or clearing its data.** Android deletes the private library, while active files in the game folder can remain. A public signed release is not available yet.

## Check Shizuku

Tap the status button in the top right of Library, Discover or Updates. **Check now** refreshes the timestamp and checks the Shizuku service, Silvara’s permission and read/write access to the Silver Palace folder. **Shizuku ready** means all three checks passed. If the service is off, start it in Shizuku. If permission is missing, authorize Silvara. If only the folder check fails, open the Google Play edition of Silver Palace and finish downloading game data.

## Settings and game controls

Open the gear next to Shizuku to change the theme, use Android wallpaper colors on Android 12+, turn automatic update checks on or off, choose whether new mods activate automatically, or require confirmation before switching mods. Changes are saved immediately. Experimental skin installs and removals still require confirmation.

While Silvara is open and connected, the library checks whether Silver Palace is running. **Return to game** resumes it. **Stop game** asks before force-stopping the Google Play package. Save your progress first. Silvara never stops the game automatically.

## Using mods

New downloads are saved switched off if the game is running, if automatic activation is off, or if another skin for the same character is enabled. Close Silver Palace before changing active files, then turn on the downloaded mod in Library without downloading it again. In **Discover**, search by name, GameBanana ID or link. Open the details, check the author and download, and install. In **Library**, use the switch to disable a mod and keep it locally, or open the menu to remove it. Launch the game to see changes.

- [SP Interactive Map](https://gamebanana.com/mods/759392) by Ovolya is confirmed working with the Android 0.8 download on a Galaxy Z Fold6. The Windows download is excluded.
- **Skins** lists GameBanana character categories. Unverified skins require a separate confirmation. Try one skin per character. [Cinderella in Ashley’s Assistant outfit](https://gamebanana.com/mods/758581) was confirmed on a Galaxy Z Fold6 with SP Interactive Map enabled. File 1940180 showed the Assistant outfit when Ashley entered combat. The confirmation applies to that download only. See [compatibility notes](MODLOG.md) for the current test status.
- **Updates** checks the latest stable GitHub release and each installed mod on startup or on demand. Mod updates preserve the enabled state. A newer file must have a new GameBanana file ID and later upload order. Replacing a mod with a different set of filenames requires removing the old one first.

Silvara accepts a standalone PAK or a ZIP with one PAK and an optional matching UTOC/UCAS pair, up to 256 MiB unpacked. It ignores simple documentation and images. Unknown executables, multiple variants, mismatched sets and desktop-only packages are unsupported. A preview or a clean scan does not establish compatibility or safety. Mods can break after patches or conflict with game rules. Use only files you trust.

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

[GitHub Actions](.github/workflows/android.yml) tests and builds pushes to main, pull requests, version tags and manual runs. A tag must match the declared version, for example `v0.2.1`. The workflow uploads a development APK, an unsigned optimized APK and SHA-256 checksums as temporary artifacts. **It has read-only repository permissions and never publishes a release.**

For future signed releases, the updater expects a stable GitHub release tagged `vX.Y.Z` with an asset named `Silvara-X.Y.Z.apk` and GitHub's SHA-256 digest. It verifies the digest, package, version code and signing certificate before opening Android's installer for approval. Development builds link to the release page instead.

## Credits

Inspired by [Silverium](https://github.com/Wolfkid200444/Silverium---open-source) and [Aurora](https://github.com/Daturaxoxo/Aurora). Uses [Shizuku](https://github.com/RikkaApps/Shizuku-API) and the GameBanana API. The app reads Silver Palace’s icon from the installed game and loads mod images from the authors’ submissions. The launcher icon uses Android Open Source Project’s Material Icons Rounded Castle, adapted for Android launcher padding and tint under [Apache 2.0](notices/Apache-2.0.txt). No game or mod files are bundled.
