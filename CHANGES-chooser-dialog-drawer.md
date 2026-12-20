# Built-in chooser (file picker): dialog + drawer

Only the built-in chooser (`:chooser`, `FilePickerActivity`) is touched. Callers (`FilePicker.intent(...)`, the result format, the
`GET_CONTENT` / `OPEN_DOCUMENT` / `PICK` filters) are unchanged.

Files (under `chooser/src/main/`):
* `java/com/srizwan/chooser/picker/FilePickerActivity.kt` — dialog card, drawer wiring, categories.
* `java/com/srizwan/chooser/picker/PickerCategories.kt` — NEW: `PickerCategory` (Recent / Image / Video / Documents) and the MediaStore query.
* `java/com/srizwan/chooser/picker/PickerDrawer.kt` — NEW: the glass drawer panel.
* `res/drawable/ch_ic_menu.xml` — NEW: menu icon.
* `res/values/themes.xml` (`Theme.Chooser.Picker`), `colors.xml` (`ch_scrim`), `strings.xml`, `AndroidManifest.xml` (theme of the picker).

## Dialog
* The picker no longer fills the screen: a transparent glass card (max 620 dp wide, about 86 % of the height, 16 dp from the edges)
  floats over the screen that opened it. The screen behind is dimmed, and blurred on Android 12+.
* Tap outside the card = cancel. Back / the existing close button work as before.

## Drawer (menu button in the top bar)
* **Recent**, **Image**, **Video**, **Documents**, then **Storage**: Internal storage and every SD card / USB drive with its free space.
* Recent = newest images, videos, audio and documents; Image / Video / Documents = that kind from anywhere on the device.
  They come from the media index (newest first, at most 800), documents = pdf doc docx xls xlsx ppt pptx txt rtf odt ods odp csv epub md.
* A storage entry opens that storage's root folder. In folder-pick mode only the storages are listed.
* The search box inside a category narrows that list by name. Back leaves the category, then goes up the folders as before.
* Honest limits: the sort menu does not apply inside a category (always newest first); a file the index does not know yet is not listed
  until the media scanner sees it (it is always reachable through the folders).

Not compiled in this environment (no Android SDK here): please build once and tell me any error.
