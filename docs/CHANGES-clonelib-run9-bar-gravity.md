# Run #9: `:clonelib:verifyReleaseResources` — `attr/bar_gravity` not found

## Log
```
clone res: dropped 113 enum/flag attr definitions (the host libraries define them)
> Task :clonelib:verifyReleaseResources FAILED
AAPT: error: style attribute 'attr/bar_gravity (aka com.pengyou.cloneapp:attr/bar_gravity)' not found.
```
(`:app:mergeReleaseResources` itself passed in run #9: the "Duplicate value for resource" problem of runs #6 / #7 is solved.)

## Cause
`cloneSanitizeRes` drops the clone's own definition of every enum/flag attr, assuming "the host libraries define them".
That is true for the final `:app`, but `:clonelib:verifyReleaseResources` links `:clonelib` alone with **its own** dependencies
(appcompat, material, constraintlayout). `bar_gravity` is a media3-ui / ExoPlayer attr (clone style `ExoStyledControls.TimeBar`),
no dependency of `:clonelib` defines it -> not found.

## Check of ALL 113 dropped attrs (scripted over the real CloneApp res)
Dropped attrs that the clone's styles / layouts / `?attr/` still use: every one is defined by appcompat, material, constraintlayout or media3-ui:
- appcompat: actionBarSize, autoSizeTextType, buttonGravity, displayOptions, showDividers
- material: animationMode, badgeGravity, behavior_peekHeight, boxBackgroundMode, cornerFamily, shapeCornerFamily, endIconMode, extendStrategy, fabAlignmentMode,
  fabAnchorMode, fabSize, iconGravity, indeterminateAnimationType, indicatorDirectionCircular / Linear, labelVisibilityMode, menuAlignmentMode, menuGravity,
  offsetAlignmentMode, tabGravity, tabIndicatorAnimationMode, tabIndicatorGravity, tabMode
- constraintlayout: layout_constraint*_to*Of, layout_constraintHorizontal_chainStyle, motionPath
- media3-ui: **bar_gravity** (the failing one)

Other dropped attrs (resize_mode, surface_type, show_buffering, artwork_display_mode, image_display_mode, repeat_toggle_modes, implementationMode, scaleType ...)
are only referenced as `<attr name=.../>` inside the clone's `declare-styleable`, which aapt2 accepts as weak definitions, but media3-ui is now a dependency anyway.
No style item, layout attribute or `?attr` of the clone uses an attr that is neither defined in the clone nor by those libraries
(checked: 0 undefined references). The 8 kept attrs (mbridge_report, vv* x4, buttonSize, colorScheme, imageAspectRatioAdjust) are unchanged.

## Changes (`clonelib/build.gradle.kts`)
1. `api("androidx.media3:media3-ui:1.8.0")` (same version as :video / :youtube).
2. appcompat 1.6.1 -> 1.8.0, material 1.11.0 -> 1.13.0, constraintlayout 2.1.4 -> 2.2.2: the versions the final `:app` resolves anyway (`:j2me` asks for them;
   Gradle takes the highest). The clone's styles use newer material attrs than 1.11.0 may have.
3. `cloneSanitizeRes` logs `clone res: dropped attrs still used by clone styles/layouts (...)` so the next attr problem is visible in the log at once.
4. `docs/CLONELIB.md`: new row in "Build ভাঙলে কোথায় দেখবেন".
