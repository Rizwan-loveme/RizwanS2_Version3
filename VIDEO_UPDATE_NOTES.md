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
