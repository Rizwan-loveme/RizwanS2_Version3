# Podroid integration: edits in shared files

If your copy of one of these files differs from the zip, apply just these edits by hand.

- settings.gradle.kts: the `run { ... podroid/tools/fetch-upstream.sh ... }` block before `rootProject.name`; after `include(":quickball")`: `include(":podroid")`, `include(":podroid-terminal-emulator")`, `include(":podroid-terminal-view")`.
- app/build.gradle.kts: `implementation(project(":podroid"))` after the :quickball line.
- .gitignore: `podroid/upstream/`.
- .github/workflows/UltimateBuild.yml and Build_withoutme.yml: step "Fetch Podroid source" after "Fetch QuickBall source".
- App.kt: `isPodroidProcess()`; early return in attachBaseContext; in onCreate `PodroidInit.init(this)` then return, before the `isMameProcess() || ...` line.
- StartApps.kt: BUILTIN_CLS_PODROID + PODROID_PATH constants, and the `isPodroidSupported()` entry (section "podroid") after the MAME entry.
- MainActivity.kt: `section == "podroid"` -> openPodroid(); deep link `"podroid" -> openPodroid()`.
  NOTE: this MainActivity.kt also contains the earlier explorerUi.setHostActive(...) hooks (needs FileExplorerUi.kt of RizwanS2-autorefresh-srt.zip).
- TerminalShare.kt: `add(BuiltIn("podroid", ...))`.
- Win11Shell.kt: PODROID const, icon path, colour, even-odd fill.
- New: PodroidLauncher.kt, NOTICE-Podroid.md, LICENSE-Podroid, podroid/, podroid-terminal-emulator/, podroid-terminal-view/.
