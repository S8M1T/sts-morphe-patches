# Slay the Spire Patches

Patches for **Slay the Spire** (`com.humble.SlayTheSpire` v2.6.1, `arm64-v8a`), for use with [Morphe](https://morphe.software).

## How to use

Add this repository source in Morphe: `https://github.com/S8M1T/sts-morphe-patches`

<a href="https://morphe.software/add-source?github=S8M1T/sts-morphe-patches">
  <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

Or download the `.mpp` bundle from [Releases](https://github.com/S8M1T/sts-morphe-patches/releases) and load it in [Morphe Desktop](https://github.com/MorpheApp/morphe-desktop) or Morphe Manager.

## Patches

<!-- PATCHES_START -->

| Patch | Default | Description |
|---|---|---|
| **Complete offline mode** | On | Removes Google Play Games, Play Store licensing, and network permissions/components so the game runs 100% offline with zero startup delay. |
| **Remove PDALIFE bloat** | On | Deletes unused PDALIFE native library, asset payloads, and `com.android.support` mod-menu classes. |
| **Custom save file location** | On | Redirects saves, preferences, and run history to a user-accessible folder (default: `Documents/SlayTheSpire`) instead of restricted `Android/data` storage. Supports `media` (`Android/media/com.humble.SlayTheSpire`) and `internal`, plus automatic one-time migration. |
| **Offline Daily Climb** | On | Fixes Daily Climb offline by using the device UTC clock (or an optional `YYYY-MM-DD` date override) instead of querying AWS. |
| **Enable split-screen / multi-window** | On | Enables `android:resizeableActivity` in the manifest and stops `Dialog.disableMultiWin()` from disabling system multi-window (optionally unlocks screen orientation). |
| **Extend text & seed input length** | On | Raises the 32-character cap on Android text entry dialogs (default: 128 characters, configurable 1–1024). |
| **Forward BetaLog to Logcat** | Off | Routes `BetaLogging.BetaLog(tag, message)` to `android.util.Log.d` for `adb logcat` diagnostics. |

<!-- PATCHES_END -->

## Building locally

```bash
./gradlew buildAndroid
```

The built patch bundle is written to `patches/build/libs/patches-*.mpp`.

## License

Licensed under the [GNU General Public License v3.0](LICENSE). See [NOTICE](NOTICE) for naming terms.
