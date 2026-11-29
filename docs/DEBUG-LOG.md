# Debug log + crash screen (ডিভাইস/PC/adb ছাড়া লগ দেখার ব্যবস্থা)

সমস্যা: অ্যাপ build হয়, কিন্তু খুললে সাদা স্ক্রিন হয়ে বন্ধ হয়ে যায়, আর লগ দেখার কোনো ডিভাইস (adb / PC) নেই।
সমাধান: অ্যাপ নিজেই ক্র্যাশ ধরে ফোনের স্ক্রিনে দেখায় এবং এক ক্লিকে একটা `.txt` ফাইলে সব লগ Downloads-এ সেভ করে।

## আসল কারণের সূত্র (কেন আগের লগ কিছুই দেখাত না)
`Bcore/.../BlackBoxCore.java`-এর `static {}` ব্লক class লোড হওয়ার মুহূর্তেই `SimpleCrashFix`, `StackTraceFilter`, `NativeCrashPrevention`, `CrashMonitor` চালু করে,
এবং প্রতিটি `Thread.setDefaultUncaughtExceptionHandler(...)` দিয়ে **আগের handler বদলে ফেলে**। এদের কয়েকটা exception **গিলে ফেলে** (`return` করে, process মারে না;
`CrashMonitor.handleCrash`-এর নিজের মন্তব্য: "this handler swallows the normal FATAL EXCEPTION print")। ফল: main thread-এ exception হলে thread মরে, process বেঁচে থাকে →
সাদা জমে-যাওয়া screen, তারপর বন্ধ, আর `AppLog`-এর handler (যেটা `App.onCreate`-এ, engine-এর পরে বসত) কখনও ডাকাই হত না। T-UI-র `StoppableThread`-ও handler বদলে `System.exit(1)` বসায়।
এখন handler (১) `attachBaseContext`-এর প্রথমে, (২) engine attach-এর পরে, (৩) `doCreate`-এর পরে এবং (৪) প্রতিটি Activity create/resume-এ **আবার সবার উপরে** বসানো হয় (`AppLog.installCrashHandler()`, idempotent)।
main thread-এ exception হলে সবসময় লগ + ক্র্যাশ screen + process শেষ; অন্য thread-এ হলে শুধু লগ/history-তে লেখা হয় এবং আগের handler (BlackBox) সিদ্ধান্ত নেয়।

## কী কী যোগ হয়েছে
| ফাইল | কাজ |
|---|---|
| `app/.../CrashLog.kt` | ক্র্যাশ screen খোলা, আগের run কীভাবে শেষ হয়েছিল তা দেখা (Android 11+ `ApplicationExitInfo`, নিচে `started` marker), নিজের অ্যাপের system log (logcat) পড়া, Downloads-এ সেভ |
| `app/.../CrashActivity.kt` | ক্র্যাশ / লগ screen। **আলাদা process (`:crash`)**-এ চলে, তাই main process মরে গেলেও খোলে। কোনো app resource / AppCompat / BlackBox / Seal / clone কোড ব্যবহার করে না |
| `app/.../AppLog.kt` (বদল) | ক্র্যাশ handler এখন stack trace + ক্র্যাশের আগের ৪০ লাইন লগ সেভ করে, `crash_history.txt`-এ জমায়, `CrashActivity` খোলে |
| `app/.../App.kt` (বদল) | `attachBaseContext`-এর **প্রথম লাইনে** লগ + ক্র্যাশ handler চালু (BlackBox engine, content provider, `Application.onCreate`-এর আগে)। `:crash` process-এ কোনো engine চালু হয় না। প্রতিটি start-up ধাপ ও প্রতিটি Activity lifecycle `BOOT` / `Life` ট্যাগে লগ হয় |
| `AndroidManifest.xml` (বদল) | `CrashActivity` (`android:process=":crash"`) + দ্বিতীয় launcher আইকন **"RizwanS2 Log"** (`LogViewerLauncher` alias) |

## ফোনে কীভাবে ব্যবহার করবেন
1. অ্যাপ খুলুন। ক্র্যাশ হলে নিজে থেকেই লাল শিরোনামের **ক্র্যাশ screen** আসবে (stack trace সহ)।
2. না এলে অ্যাপ ড্রয়ারে **"RizwanS2 Log"** আইকন খুলুন। এটা মূল অ্যাপ চালু না করেই লগ দেখায়।
3. **Save ALL** চাপুন → `Downloads/RizwanS2-log-<তারিখ>.txt` তৈরি হবে (ক্র্যাশ, system log, app log, process exit history সব একসাথে)। ফাইলটা পাঠিয়ে দিন।
   Save ব্যর্থ হলে ফাইল `Android/data/<package>/files/logs/`-এ যায়, পথ স্ক্রিনে লেখা থাকে।
4. **Copy / Share** শুধু এখন খোলা ট্যাবের লেখা কপি / শেয়ার করে।

## ট্যাব
- **Crash**: এই ক্র্যাশ, শেষ "আগের run-এ সমস্যা" রিপোর্ট, ক্র্যাশের ইতিহাস।
- **App log**: `app.log` (সব `BOOT` ধাপ ও `Life` lifecycle লাইন)। শেষ `BOOT` লাইনটাই বলে কোথায় গিয়ে থেমেছে।
- **Errors**: এই অ্যাপের system log থেকে শুধু E/F লাইন, `FATAL EXCEPTION`, `Fatal signal` (native crash)।
- **System log**: পুরো logcat (এই অ্যাপের UID-র, কোনো permission লাগে না)।
- **Info**: ডিভাইস, process exit history (ক্র্যাশ / ANR / kill-এর কারণ), লগ ফাইলের তালিকা।

## কোন ধরনের সমস্যা কীভাবে ধরা পড়ে
| সমস্যা | কে ধরে |
|---|---|
| Java / Kotlin exception (start-up-এ, provider-এ, Activity-তে, যেকোনো thread-এ) | ক্র্যাশ handler → `CrashActivity` সঙ্গে সঙ্গে |
| Native crash (`.so` এ SIGSEGV / abort) | পরের বার খুললে `ApplicationExitInfo` (`CRASH_NATIVE`) + `Fatal signal` লাইন → "Previous run did not end normally" screen |
| ANR / হ্যাং | পরের start-এ `ApplicationExitInfo` (`ANR`) |
| `Application` class-ই লোড হয় না (VerifyError, ClassNotFound) | handler তখনও চালু নয়; system log-এর `FATAL EXCEPTION` লাইন **Errors** ট্যাবে থাকে (Android-এ নিজের process-এর log পড়া যায়) |
| Android 10 বা নিচে, screen দেখানোর আগেই মৃত্যু | `started` marker (`crashlog_state` prefs) |

## ফাইল (`Android/data/<package>/files/logs/`, না পেলে internal `files/logs/`)
`app.log`, `app.old.log`, `last_crash.txt` (MainActivity একবার dialog-এ দেখিয়ে মুছে দেয়), `crash_history.txt` (সর্বোচ্চ ~200 KB), `startup_failure.txt`.

## জানা সীমা (build / ডিভাইসে চালিয়ে দেখা হয়নি)
- এই কোড Android SDK ছাড়া লেখা, compile করে দেখা হয়নি। CI build-এ Kotlin error এলে লগটা পাঠান।
- Background-এ (অ্যাপ screen-এ না থাকলে) ক্র্যাশ হলে Android 10+ নতুন Activity খুলতে দেয় না; রিপোর্ট ফাইলে সেভ হয় এবং পরের বার খুললে দেখানো হয়।
- দ্বিতীয় আইকন চাইলে না রাখতে `AndroidManifest.xml` থেকে `LogViewerLauncher` alias মুছুন।
