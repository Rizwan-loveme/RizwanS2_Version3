# CHANGES — built-in Storage Studio (android-storage), step 6c: second CI log

Log: the manifest merge now passes. New failure: `:seal:mergeReleaseConsumerProguardFiles` - "Global keep option -dontobfuscate was specified as a consumerProguardFile in seal/consumer-rules.pro" (AGP 9 rule; the AGP upgrade came with step 2).

New files
- `docs/CHANGES-storagestudio-step6c.md`

Changed files (on top of step 6b)
- `seal/consumer-rules.pro`: the line `-dontobfuscate` replaced by a comment; all other lines unchanged (taken from the repo's current file). `app/proguard-rules.pro` already has `-dontobfuscate` and `:app` has `isMinifyEnabled = false`, so nothing changes at run time
- `storagestudio/README.md`: step table row 3b

What the log showed besides the error
- `:storagestudio:compileReleaseKotlin` ran with warnings only (deprecations, always-true elvis, unnecessary `!!`); no `e:` lines anywhere in the log, so no Kotlin compile error yet
- No other `.pro` file in the repo has a global option (`-dontobfuscate`, `-dontoptimize`, `-dontshrink` ...) outside `app/proguard-rules.pro`, which is not a consumer file
- The build stopped at the seal task, so tasks after it (other modules' consumer files, `:app` compile, dex, package) are still unseen; more errors may follow
