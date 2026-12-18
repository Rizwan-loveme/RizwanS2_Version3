# Video app update

## Fix: opening another video played the previous one

- video/src/main/java/com/srizwan/video/player/VideoPlayerActivity.kt

## Sort

Sort button (top bar): Date, Name, Duration, Size, Resolution, each in both directions.
The choice is saved. Next / Previous in the player follows the sorted order.

New:
- video/src/main/java/com/srizwan/video/home/VideoSort.kt
- video/src/main/res/drawable/vp_ic_sort.xml

Updated:
- video/src/main/java/com/srizwan/video/home/VideoHomeActivity.kt
- video/src/main/java/com/srizwan/video/player/VideoPrefs.kt
- video/src/main/java/com/srizwan/video/ui/GlassSheet.kt (comment only)
- video/src/main/res/values/strings.xml

## Auto refresh (new files show up by themselves) + SRT subtitles

### Auto refresh
- File Manager (built-in explorer): a FileObserver watches the open folder (create / delete / move / finished write).
  The list reloads quietly (no skeleton, only changed rows animate, scroll stays). A slow poll of the folder date is the
  safety net. Coming back to the app reloads at once. New / removed pictures, videos and music are also given to the
  media scanner, so the other lists learn about them too.
- Gallery (home + album): MediaStore ContentObserver + FileObserver on the picture folders -> forced reload (folder scan included).
- Video list: same watch on the video MediaStore + video folders; a change that arrives while loading loads once more.

### SRT subtitles
- Player top bar: new Subtitles chip. Sheet: Add SRT from file (file picker), Show / hide subtitles, Remove subtitle.
- A subtitle beside the video (Name.srt in the same folder) is loaded with it automatically.
- The picked file is copied into the app cache as clean UTF-8 (BOM, UTF-16 and Windows-1252 files are converted).
- Same player is used by the popup window and the background service, so the subtitle follows there too.

New:
- gallery/src/main/java/com/srizwan/gallery/data/MediaWatch.kt
- video/src/main/java/com/srizwan/video/home/MediaWatch.kt
- video/src/main/java/com/srizwan/video/player/SubtitleFiles.kt
- video/src/main/res/drawable/vp_ic_subtitles.xml
- video/src/main/res/drawable/vp_ic_subtitle_add.xml

Updated:
- app/src/main/kotlin/com/srizwan/win11/FileExplorerUi.kt
- app/src/main/kotlin/com/srizwan/win11/MainActivity.kt
- gallery/src/main/java/com/srizwan/gallery/home/GalleryHomeActivity.kt
- gallery/src/main/java/com/srizwan/gallery/album/GalleryAlbumActivity.kt
- video/src/main/java/com/srizwan/video/home/VideoHomeActivity.kt
- video/src/main/java/com/srizwan/video/player/VideoEngine.kt
- video/src/main/java/com/srizwan/video/player/VideoPlayerActivity.kt
- video/src/main/res/layout/vp_activity_player.xml
- video/src/main/res/values/strings.xml
