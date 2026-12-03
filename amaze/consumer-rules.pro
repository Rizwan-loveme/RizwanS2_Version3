# Amaze File Manager (:amaze). :app has minify off today; these are upstream's rules (app/proguard.cfg) that matter if it is ever turned on.
-keep class com.amaze.filemanager.** { *; }
-keep class com.stealthcopter.networktools.** { *; }
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule { <init>(...); }
-keep class org.apache.http.**
-keep interface org.apache.http.**
-keep class com.github.mikephil.charting.** { *; }
-keep class org.codehaus.jackson.** { *; }
-keep class org.w3c.dom.bootstrap.** { *; }
-keep class org.joda.time.** { *; }
-keepclassmembers class * implements org.apache.mina.core.service.IoProcessor {
    public <init>(java.util.concurrent.ExecutorService);
    public <init>(java.util.concurrent.Executor);
    public <init>();
}
-dontwarn org.apache.commons.**
-dontwarn javax.security.sasl.*
-dontwarn org.ietf.jgss.*
-dontwarn org.apache.mina.core.session.DefaultIoSessionDataStructureFactory$DefaultIoSessionAttributeMap
-dontwarn org.apache.mina.util.ExpiringMap
-dontwarn javax.servlet.**
-dontwarn jcifs.http.NetworkExplorer
-dontwarn org.codehaus.**
-dontwarn org.apache.regexp.REDemo
-dontwarn org.apache.regexp.REDemo$1
-dontwarn org.apache.ftpserver.**
-dontwarn io.realm.**
-dontwarn java.lang.invoke.*
-dontwarn **$$Lambda$*
