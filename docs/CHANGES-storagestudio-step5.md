# CHANGES — built-in Storage Studio (android-storage), step 5: Start menu, Home icon, deep link

New files
- `app/src/main/kotlin/com/srizwan/win11/StorageStudioLauncher.kt`
- `docs/CHANGES-storagestudio-step5.md`

Changed files (on top of step 4)
- `app/src/main/kotlin/com/srizwan/win11/StartApps.kt`: built-in entry "Storage Studio" (section `storagestudio`), only on API 28+
- `app/src/main/kotlin/com/srizwan/win11/MainActivity.kt`: Start-menu section `storagestudio`, deep link `rizwans2://storagestudio` / `rizwans2://studio`
- `app/src/main/kotlin/com/srizwan/win11/TerminalShare.kt`: terminal built-in list
- `app/src/main/kotlin/com/srizwan/win11/Win11Shell.kt`: icon type `STUDIO`
- `storagestudio/README.md`
