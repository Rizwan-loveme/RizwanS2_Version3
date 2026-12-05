# :fulguris — built-in Fulguris browser

[Fulguris](https://github.com/Slion/Fulguris) as a built-in app, fetched at build time the same way `:openmanager` is.
License, attribution and changes: `../NOTICE-Fulguris.md` (**read "Obligations" before publishing**). The upstream sources are not in the project zip.

## Pieces

| piece | what it does |
|---|---|
| `UPSTREAM_VERSION` | pinned upstream commit (v2.1.3) |
| `tools/fetch-upstream.sh` | fetches that commit, its Preference + AppIntro submodule commits and OkHttp 4.12.0's public suffix list into `upstream/`. `FULGURIS_SKIP_FETCH=1` = offline |
| `tools/prepare-upstream.py` | the patches (listed at its top). A patch whose anchor changed upstream stops the build |
| `build.gradle.kts` | library module: data binding, Hilt (kapt) |
| `../fulguris-preference`, `../fulguris-appintro` | Gradle files for the two submodule libraries |
| `src/main/AndroidManifest.xml` | own library manifest (changes in the comment at its top) |
| `src/main/kotlin/fulguris/` | `FulgurisInit` (start-up), own FileProvider class |

## Changes outside this folder

- Root `build.gradle.kts`: Hilt Gradle plugin 2.60.1.
- `:app`: `kotlin-kapt`, Hilt, `dataBinding = true`; `App` is `@HiltAndroidApp`.
- Entry points: `FulgurisLauncher.kt`, Start menu / Home (`StartApps.kt`, `Win11Shell.kt`), section and deep link `rizwans2://fulguris?url=` (`MainActivity.kt`),
  terminal `builtin` list (`TerminalShare.kt`).
- Both release workflows: "Fetch Fulguris source" step.

## What differs from the stand-alone app

- Runs in its own processes (`:fulguris`, `:fulguris_incognito`) with its own cookies, history, bookmarks and settings. Nothing is shared with the built-in Browser.
- Opened from inside the launcher only: not offered as default browser, not in "Open with" / Share sheets. The "incoming link" setting does nothing.
- No Firebase, no Play billing, no self-update.

## Status

The fetch + patch script was run and its output checked (resource references, XML). **Nothing was compiled or run** (Google Maven was not reachable where this was written).
Run the release workflow and send `build-error-log.txt` of the first failure; it becomes a patch.

Places most likely to need that: Kotlin 2.4 against upstream's Kotlin 2.2 sources; data binding + kapt + Hilt in `:fulguris` and `:app`;
Material 1.14 against upstream's bottom-sheet reflection; sora-editor 0.23.6.
