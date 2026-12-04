# Storage Studio (:storagestudio). :app has minify off today; these rules matter if it is ever turned on.
# JNI: RawDeveloper (LibRaw, libs "rawdev") looks its native methods up by name
-keepclasseswithmembernames class com.snatik.storage.app.** { native <methods>; }
-keep class com.snatik.storage.app.feature.media.RawDeveloper { *; }
# kotlinx.serialization (Agent API, intents, history) and Koin / Room / WorkManager come with their own consumer rules
-keep class com.snatik.storage.** { *; }
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**
-dontwarn jadx.**
