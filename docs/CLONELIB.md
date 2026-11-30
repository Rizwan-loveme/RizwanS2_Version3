# :clonelib — Clone App (decompiled com.pengyou.cloneapp) host অ্যাপে

## কোন ফাইল কোথায়
| পথ | কাজ |
|---|---|
| `settings.gradle.kts` | `include(":clonelib")` যোগ |
| `app/build.gradle.kts` | `implementation(project(":clonelib"))` + clone-এর `.so` নামগুলোর `pickFirsts` |
| `clonelib/build.gradle.kts` | library module: `res`, `assets`, `lib` (.so), manifest। এখানে আর কোনো class/jar নেই |
| `app/build.gradle.kts` (শেষে `cloneInjectOriginalDex`) | `decompiled/dex/classes*.dex` (আসল dex) হুবহু apk-তে host-এর dex-এর পরে যোগ করে |
| `clonelib/src/main/AndroidManifest.xml` | `tools/make_clone_manifest.py` দিয়ে বানানো manifest (নিচে কী বদলায়) |
| `tools/make_clone_manifest.py` | manifest আবার বানানোর স্ক্রিপ্ট |
| `app/src/main/kotlin/com/srizwan/win11/CloneAppLauncher.kt` | `SplashActivity` খোলার কোড |
| `app/src/main/kotlin/com/srizwan/win11/Win11Shell.kt` (`showUserMenu`) | Start menu > user menu-তে "Clone App" মেন্যু আইটেম (Settings ও Launcher theme-এর মাঝখানে)। এটা theme card নয় |
| `.gitignore` | `clonelib-repo/` যোগ |

CloneApp রিপোর ফাইল (`decompiled/dex`, `res`, `assets`, `lib`) host রিপোতে commit হয় না। CI সেগুলো `clonelib-repo/` এ checkout করে।

## CI (.github/workflows/UltimateBuild.yml) — হাতে একবার বদলান
`unzip.yml` জিপের ভেতরের `.github` ফোল্ডার ইচ্ছা করেই বাদ দেয়, তাই workflow ফাইল জিপে নেই। ব্রাউজারে ফাইলটা edit করে
**`Checkout Code` ধাপের ঠিক পরে** এই ধাপ বসান:

```yaml
      - name: Checkout CloneApp (decompiled clone library)
        uses: actions/checkout@v4
        with:
          repository: Rizwan-loveme/CloneApp
          token: ${{ secrets.CLONELIB_PAT }}
          path: clonelib-repo
          fetch-depth: 1
```

(ঐচ্ছিক, দ্রুত করতে) "Validate & Apply Package Rename" ধাপের দুটো `grep -rlF` কমান্ডে `--exclude-dir=.git` এর পাশে `--exclude-dir=clonelib-repo` যোগ করুন।

Secret: repo Settings → Secrets and variables → Actions → `CLONELIB_PAT` (fine-grained token, শুধু CloneApp, Contents: Read-only)।

## generated manifest-এ কী বদলায়
- `<application>`-এর সব attribute বাদ: Application class, icon, label, theme host-এরই থাকে।
- ১০টি `<activity-alias>` (disguise launcher icon) বাদ, সব `<activity>` থেকে `<intent-filter>` বাদ: দ্বিতীয় launcher icon বা deep link হবে না।
- boot / package / network broadcast receiver এবং system-bound service বাদ।
- ad / analytics init provider বাদ (`MobileAds`, `AppLovin`, `Firebase`, `Vungle`, `IronSource`, `Mbridge`, `androidx-startup`): এগুলো host process শুরুতেই চালাত, clone-এর নিজের Application না চলায় host crash করত।
- `com.pengyou.cloneapp.<x>` authority ও custom permission → `${applicationId}.<x>` (আসল অ্যাপে applicationId = package ছিল, apktool সেটা literal করে দিয়েছে)।
- `uses-feature` → `required="false"`।
- 288 activity, 77 service, বাকি provider (`plugin_provider_0..49`) ও `:p0..:p49`, `:hs` process থাকে।

CloneApp-এর manifest বদলালে: `python3 tools/make_clone_manifest.py clonelib-repo/clonelib/decompiled/AndroidManifest.xml clonelib/src/main/AndroidManifest.xml`

## native lib
- clone-এর ২৭টি `.so` শুধু `arm64-v8a`। `armeabi-v7a` ফোনে clone অংশ native lib পাবে না।
- `libmmkv.so` ( :seal-এও আছে) ও `libc++_shared.so`-এর মতো একই নামের ফাইল `pickFirsts` দিয়ে একটা রাখা হয়। কোনটা জেতে তা নির্ধারিত নয়।

## Build ভাঙলে কোথায় দেখবেন
| error | কী করবেন |
|---|---|
| `Duplicate class` / `Type X is defined multiple times` | clone-এর class এখন Gradle-এ যায়ই না (আসল dex সরাসরি apk-তে), তাই এই error clone থেকে আসার কথা নয় |
| `java.lang.VerifyError: Rejecting class com.pengyou.cloneapp.SplashActivity ... 'this' argument Reference java.lang.Object not instance of Reference: yt1` (run #11, runtime) | কারণ: dex2jar জায়গায় জায়গায় `new-instance Le61;` + `Object.<init>` কে `new java/lang/Object` বানাত (১৪৯১ জায়গা, ৯১৭ class)। সমাধান: jar আর ব্যবহার হয় না, আসল `classes*.dex` apk-তে যায় (`cloneInjectOriginalDex`)। build log-এ `cloneInjectOriginalDex: 5 clone dex file(s) added ...` লাইন দেখা না গেলে hook চলেনি |
| `No classes*.dex in ...clonelib-repo/clonelib/decompiled/dex` | CloneApp checkout ধাপ নেই বা PAT ভুল |
| `Attribute uses-permission#...WRITE_EXTERNAL_STORAGE@maxSdkVersion` (`:app:processReleaseMainManifest`) | host-এ সর্বোচ্চ permission: `app/src/main/AndroidManifest.xml`-এ `READ/WRITE_EXTERNAL_STORAGE`-এ `tools:remove="android:maxSdkVersion"` আছে, তাই clone/gallery/camera-র কোনো `maxSdkVersion` সীমা merged manifest-এ থাকে না; `BLUETOOTH`/`BLUETOOTH_ADMIN`-এর `maxSdkVersion=30`-ও সরানো হয়েছে |
| `AAPT: error: resource style/X (aka com.pengyou.cloneapp:style/X) not found` (`:clonelib:verifyReleaseResources`) | appcompat/material `:clonelib`-এর dependency (`Theme.AppCompat.*`, `Theme.MaterialComponents.*` এর জন্য)। বাকি যেসব style/string/color manifest-এ আছে কিন্তু CloneApp res-এ নেই, `cloneSanitizeRes` সেগুলোর জন্য `values/zz_clone_manifest_stubs.xml` বানায়; log-এ `clone res: stub ...` লাইন দেখা যায় (run #4) |
| `AAPT: error: resource style/X ... not found` আবার, অথচ log-এ `:clonelib:cloneSanitizeRes` task নেই | task চলেনি, তাই `build/clone-res` খালি। `clonelib/build.gradle.kts`-এ এখন `preBuild` ও সব `*Resources` task `cloneSanitizeRes`-এর উপর নির্ভর করে (run #5) |
| `Duplicate value for resource 'attr/X'` (`:app:mergeReleaseResources`) | clone-এর values-এ appcompat/material ইত্যাদির enum/flag attr আছে, host-এও আছে; aapt2 প্রতিবার অল্প কয়েকটা দেখায়। `cloneSanitizeRes` এখন clone-এর কপি থেকে সব enum/flag attr সংজ্ঞা (এবং `public.xml`-এর লাইন) বাদ দেয় (run #6, #7)। clone-এর নিজের ৮টা enum attr (`mbridge_report`, `vv*` ৪টা, `buttonSize`, `colorScheme`, `imageAspectRatioAdjust`) রাখা হয় (আসল CloneApp রিপো দেখে নির্ধারিত); আরও লাগলে এবং link-এ `attr/X not found` এলে `-PcloneKeepAttrs=X,Y` দিন। `:clonelib` `app/build.gradle.kts`-এ সবার শেষে আছে, যাতে clone-এর পুরনো style host library-র style override না করে |
| `AAPT: error: style attribute 'attr/X (aka com.pengyou.cloneapp:attr/X)' not found` (`:clonelib:verifyReleaseResources`, run #9: `bar_gravity`) | `cloneSanitizeRes` clone-এর সব enum/flag attr সংজ্ঞা বাদ দেয় (উপরের সারি), কিন্তু `verifyReleaseResources` শুধু `:clonelib`-কে তার নিজের dependency দিয়ে link করে, পুরো app দিয়ে নয়। তাই বাদ-দেওয়া attr-এর মালিক library `:clonelib`-এর dependency-তে থাকতে হবে। `bar_gravity` (ও `resize_mode`, `surface_type`, `show_buffering` ...) media3-ui-র, তাই `api("androidx.media3:media3-ui:1.8.0")` যোগ করা হয়েছে (:video / :youtube-এর একই version, apk-তে নতুন কিছু যোগ হয় না)। appcompat / material / constraintlayout এখন `:app` যা আসলে resolve করে সেই version (1.8.0 / 1.13.0 / 2.2.2), কারণ clone-এর style নতুন material attr (`menuAlignmentMode`, `offsetAlignmentMode`, `extendStrategy`) ব্যবহার করে। কোন বাদ-দেওয়া attr এখনও ব্যবহার হচ্ছে তা build log-এর `clone res: dropped attrs still used by clone styles/layouts ...` লাইনে দেখা যায়; নতুন নাম এলে তার মালিক library dependency-তে যোগ করুন, অথবা `-PcloneKeepAttrs=X` (শুধু যদি কোনো host library সেটা না দেয়) |
| `Zip file ...apk already contains entry 'assets/dexopt/baseline.prof', cannot overwrite` (`:app:packageRelease`, run #10) | clone-এর `assets/dexopt/baseline.prof(m)` ও host-এর নিজের profile একই path-এ। `cloneCopyAssets` task clone-এর assets `build/clone-assets/`-এ কপি করে `dexopt/` বাদ দিয়ে, `:clonelib` সেই কপি ব্যবহার করে। অন্য নামের duplicate asset এলে তার path `cloneCopyAssets`-এর `exclude(...)`-এ যোগ করুন |
| `AAPT: error: resource ... not found` / `public symbol` | সাময়িক `-PcloneUseRes=false` দিয়ে দেখুন res-ই কারণ কিনা |
| `'$' is not a valid file-based resource name character` (`:clonelib:packageReleaseResources`) | কিছু করতে হবে না: `cloneSanitizeRes` task (`clonelib/build.gradle.kts`) res কপি করে `build/clone-res/`-এ খারাপ নামের ফাইল (যেমন `$avd_show_password__2.xml` → `_avd_show_password__2.xml`) rename করে এবং `@type/name` ও `public.xml`-এর রেফারেন্স ঠিক করে। কোনটা বদলেছে তা build log-এ `clone res: renamed ...` লাইনে দেখা যায়। CloneApp রিপো বদলানো হয় না |
| `More than one file was found ... lib/arm64-v8a/libX.so` | নতুন নাম, CloneApp/`lib` থেকে ঐ ফাইল সরান |

## জানা সীমা (আমি build/run করে দেখিনি)
- clone-এর `BLYApplication` চলে না। এটাই runtime crash-এর সবচেয়ে সম্ভাব্য কারণ।
- resource id: dex-এ পুরনো সংখ্যা বসানো, `res/values/public.xml` সেগুলো ধরে রাখার চেষ্টা করে। না মিললে resource-নির্ভর screen crash করবে।
- host-এ আগে থেকেই BlackBox engine (`:Bcore`) আছে, clone-এর নিজের hooking engine (`libchaos.so`, pine) একই process-এ চললে সংঘাত হতে পারে।

## Run #13: `StubBadgeProvider` ClassNotFoundException (app শুরুতেই crash)

- কারণ: `clonelib/src/main/AndroidManifest.xml`-এ `com.bly.chaos.plugin.hook.android.content.provider.StubBadgeProvider` declare করা আছে (provider app শুরুতেই load হয়), class-টা CloneApp-এর `decompiled/dex/classes.dex`-এ আছে, কিন্তু install করা APK-র dex-এ ছিল না।
- `app/build.gradle.kts`-এর শেষে `cloneVerify<Variant>`: `package<Variant>`-এর পর APK খুলে দেখে। class না থাকলে (unsigned release) clone dex APK-তে সরাসরি যোগ করে আবার check করে; signed (debug) বা তবুও না থাকলে build fail।
- `UltimateBuild.yml`-এ নতুন step "Check Clone App classes in the APK": manifest-এর ৫৫টি `com.bly.*` provider APK-র dex-এ না থাকলে run বন্ধ। অন্য component না থাকলে শুধু warning (`InappBillingServiceStub` original dex-এও নেই)।
- CI log-এ দেখুন: `cloneInjectOriginalDexRelease:` ও `cloneVerifyRelease:`। `WARNING ... had no clone classes` দেখালে injection task ঠিক করতে হবে।
- আমি build/run করে দেখিনি।

## Run #14 (logcat): `SplashActivity` - `Missing required view with ID` (resource id মিলছে না)

- লক্ষণ: app চালু হয় (`Application.onCreate finished`), কিন্তু clone-এর প্রথম screen `com.pengyou.cloneapp.SplashActivity`-তে crash: `NullPointerException: Missing required view with ID: ...:id/force_opacity_for_offscreen_keys_toggle` (এটা `:j2me`-র id)।
- কারণ: clone-এর original dex-এ পুরনো resource নম্বর বসানো (layout `activity_splash_activity` = `0x7f0d0062`, `iv_loading` = `0x7f0a01ff` ...)। `public.xml`-এ নম্বরগুলো আছে, কিন্তু Gradle resource merge-এ `<public>`-এর `id` বাদ যায়, aapt2 নতুন নম্বর দেয়।
- সমাধান (`app/build.gradle.kts`-এর শেষে): `cloneStableIds` task `build/clone-stable-ids.txt` বানায় (৬৩৬৮ লাইন), `--stable-ids` দিয়ে aapt2-কে দেওয়া হয়, `cloneVerifyIds<Variant>` build-এর পর `R.txt`-র নম্বর মিলিয়ে দেখে; না মিললে build fail।
- CI log-এ দেখুন: `cloneStableIds:` ও `cloneVerifyIds<Variant>:`।
- আলাদা, fatal নয়: `Seal init failed` (`libmmkv.so`: Bad JNI version -4, `SealInit.init`)।
- আমি build/run করে দেখিনি।

## Run #14 (চলছে): `SplashActivity`/`BaseActivity` - `NoSuchMethodError` (fix করিনি)

- `BaseActivity.onCreate` `getOnBackPressedDispatcher()` call করে, যেটার return type আসল nagad build নিজেই `androidx.activity.a`-তে rename করে রেখেছে।
- host-এর নিজের real (rename-না-করা) `androidx.activity.ComponentActivity` জেতে - **ইচ্ছাকৃতভাবে** (দেখুন `app/build.gradle.kts`-এর run #11/#12 comment): YouTube/Video/Gallery/file-picker/PPSSPP এই একই real API ব্যবহার করে। উল্টো করলে ওগুলো ভাঙবে।
- আমার কাছে dex bytecode edit করার tool নেই, তাই এই crash **ঠিক করিনি**। শুধু একটা non-blocking report যোগ করেছি (`cloneCheckOverlap<Variant>`, `app/build.gradle.kts`-এর শেষে): clone আর host-এর dex-এ common androidx/kotlin/material class-গুলো `build/clone-overlap-<Variant>.txt`-এ লেখে।
- বিস্তারিত ও বাকি option: README.md-এ "Logcat run #14 continued" অংশ দেখুন।

## Run #14, সমাধান: `BaseActivity`-র back-press call bytecode থেকে বাদ দেওয়া হয়েছে (rewrite নয়)

- আসল smali/baksmali tool (Google-এর maintained version) শুধু Google Maven-এ আছে, এখান থেকে পৌঁছানো যায় না। apktool-এর নিজের jar-এও এর public API ছাঁটা।
- তাই `androguard` (Python library, এখানে আগে থেকেই আছে) দিয়ে সরাসরি `BaseActivity.onCreate`-এর raw bytecode পড়েছি।
- পুরো rewrite করতে গেলে `Lvo2;`/`Lyc3;`-এর মতো আরও rename-করা class লাগবে, আর original nagad build-এর নিজের mapping ছাড়া সেটা নিরাপদে করা যায় না।
- তার বদলে: `app/build.gradle.kts`-এ (`clonePatchBaseActivityDex`) ৫টা instruction (২৪ byte, একটা fixed offset-এ) `nop` করে দেওয়া হয়েছে - `BaseActivity` এখন এই back-press callback register না করেই `onCreate`-এর বাকি অংশে চলে যায়।
- আমি dex structurally valid কিনা (size, class count, checksum) যাচাই করেছি। কিন্তু ART-এর আসল bytecode verifier এখানে নেই, তাই ফোনে test করে দেখা দরকার - `SplashActivity` খুলছে কিনা, আর নতুন কোনো crash (বিশেষ করে `VerifyError`) আসছে কিনা।

