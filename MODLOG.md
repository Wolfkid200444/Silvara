# Android compatibility notes

Use the Google Play build and the author's documented Saved/Paks folder.
Shizuku provides file access through a small user service. A PC can start Shizuku
over USB. No loader, executable patches, root or changes to saves are involved.

Initial target: [SP Interactive Map by Ovolya](https://gamebanana.com/mods/759392).
0.8 Android file 1952279 is a ZIP containing SPInteractiveMap_99_P.pak.
The Windows file is incompatible. Keep game and mod content out of this repository.

## Device checks

On a Samsung Galaxy Z Fold6, the Google Play package is
`com.elementagames.silverpalace.google`. The current Shizuku starter from the
installed app worked over USB. The legacy start script on this device failed.
Use the command shown in the installed Shizuku app.

| Mod | Archive check | In-game status |
| --- | --- | --- |
| [SP Interactive Map 0.8](https://gamebanana.com/mods/759392) | Android file 1952279, single PAK. Download and installed content verified. | Confirmed by player |
| [Cinderella in Ashley’s Assistant outfit](https://gamebanana.com/mods/758581) | File 1940180, matching PAK, UCAS and UTOC. All three hashes verified on device with the map still enabled. | Confirmed by player on Galaxy Z Fold6. Ashley wore the Assistant outfit when she entered combat with SP Interactive Map 0.8 enabled. |
| [Holy Cordelia](https://gamebanana.com/mods/763384) | File 1955420, all three hashes verified on the phone after stopping the game. | Experimental |
| [Santa Girl Munin](https://gamebanana.com/mods/759927) | File 1943919, background download and later activation tested with simulated game storage. | Untested in game |
| [Hatless Rex](https://gamebanana.com/mods/763819) and [Blue Rex](https://gamebanana.com/mods/761882) | Local archive parsing, simulated installation and removal passed. | Untested |
| [Cinematic Police Outfit 1.1](https://gamebanana.com/mods/761932) | Requires Aurora, includes additional global files. Rejected. | Unsupported |
| [Snow SP 1.0](https://gamebanana.com/mods/763443) | Author explicitly excludes Android. | Unsupported |

The initial Paks folder contained BaseResource only. Silvara added the map and
`cinderella_assistant_costume_100_P.{pak,ucas,utoc}` as separate entries.
Disable either entry to remove its files from the game folder. On a crash
mid-install, Silvara uses its pending record to finish or roll back the change
when access is restored. Each update backs up the previous payload in the private
library until the transaction completes.

The integration tests can use local, user-downloaded ZIPs without network access.
Set `SILVARA_MAP_ZIP` to the original 0.8 Android archive. Set `SILVARA_SKIN_DIR`
to a directory containing the six GameBanana files named 1940180.zip,
1955586.zip, 1955297.zip, 1950183.zip, 1955420.zip and 1943919.zip. Run `./gradlew testDebugUnitTest --rerun-tasks`.
These optional checks skip in CI. The synthetic rollback and validation tests
always run.
