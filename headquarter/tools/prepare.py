#!/usr/bin/env python3
"""prepare.py <built headquarter checkout> <out dir>: collect what the :headquarter modules need and patch clashes."""
import glob, os, re, shutil, sys, zipfile

src, out = sys.argv[1], sys.argv[2]
gen = os.path.join(src, 'src-tauri/gen/android')
app = os.path.join(gen, 'app/src/main')
ignore = shutil.ignore_patterns('build', '.gradle', '.tauri', 'test', 'androidTest')

def sub(path, old, new, required=True):
    text = open(path, encoding='utf-8').read()
    if old not in text:
        if required:
            sys.exit('prepare.py: anchor not found in %s: %s (upstream changed)' % (path, old))
        return
    open(path, 'w', encoding='utf-8').write(text.replace(old, new))

# 1. generated app code and assets
shutil.copytree(os.path.join(app, 'java'), os.path.join(out, 'java'))
shutil.copytree(os.path.join(app, 'assets'), os.path.join(out, 'assets'))
os.makedirs(os.path.join(out, 'res/xml'))
shutil.copy(os.path.join(app, 'res/xml/file_paths.xml'), os.path.join(out, 'res/xml/hq_file_paths.xml'))

# 2. native libraries out of the built APK
apks = glob.glob(os.path.join(gen, 'app/build/outputs/apk/**/*.apk'), recursive=True)
if not apks:
    sys.exit('prepare.py: no APK was built')
with zipfile.ZipFile(apks[0]) as z:
    for name in z.namelist():
        m = re.match(r'lib/([^/]+)/([^/]+\.so)$', name)
        if m:
            d = os.path.join(out, 'jniLibs', m.group(1))
            os.makedirs(d, exist_ok=True)
            with open(os.path.join(d, m.group(2)), 'wb') as f:
                f.write(z.read(name))
if not glob.glob(os.path.join(out, 'jniLibs/*/libheadquarter_lib.so')):
    sys.exit('prepare.py: libheadquarter_lib.so is not in the APK')

# 3. Tauri library modules, as listed by the generated Gradle settings
settings = open(os.path.join(gen, 'tauri.settings.gradle'), encoding='utf-8').read()
mods = re.findall(r"""project\(['"]:([^'"]+)['"]\)\.projectDir\s*=\s*new File\(['"]([^'"]+)['"]\)""", settings)
if not mods:
    sys.exit('prepare.py: no modules found in tauri.settings.gradle')
for name, path in mods:
    dst = os.path.join(out, 'modules', name)
    shutil.copytree(os.path.normpath(os.path.join(gen, path)), dst, ignore=ignore)
    gradle = os.path.join(dst, 'build.gradle.kts')
    if name == 'tauri-plugin-account-session':
        # the sing-box .so is already taken from the APK, so upstream's Go build task is not needed here
        open(gradle, 'w', encoding='utf-8').write("""plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ldjx.accountmanager.session"
    compileSdk = 37
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation(project(":tauri-android"))
}
""")
    else:
        sub(gradle, 'compileSdk = 36', 'compileSdk = 37', required=False)
    # every component runs in Headquarter's own process
    manifest = os.path.join(dst, 'src/main/AndroidManifest.xml')
    text = open(manifest, encoding='utf-8').read()
    text = re.sub(r'<(activity|service|receiver|provider)(?=[\s>])', r'<\1 android:process=":headquarter"', text)
    text = text.replace('android:directBootAware="true"', 'android:directBootAware="false"')
    open(manifest, 'w', encoding='utf-8').write(text)

# 4. source patches: own FileProvider authority, and "open the app" must open Headquarter, not the host launcher
sources = glob.glob(os.path.join(out, '**/*.kt'), recursive=True) + glob.glob(os.path.join(out, '**/*.java'), recursive=True)
for path in sources:
    sub(path, '.fileprovider', '.hqfileprovider', required=False)

def one(name):
    hits = [p for p in sources if os.path.basename(p) == name]
    if len(hits) != 1:
        sys.exit('prepare.py: expected one %s, found %d' % (name, len(hits)))
    return hits[0]

HQ = 'android.content.Intent().setClassName(%s, "com.headquarter.app.MainActivity")'
p = one('OAuthCallbackActivity.kt')
sub(p, 'packageManager.getLaunchIntentForPackage(packageName)\n', HQ % 'packageName' + '\n')
p = one('TauriNotificationManager.kt')
sub(p, 'context.packageManager.getLaunchIntentForPackage(packageName)!!', HQ % 'packageName')
