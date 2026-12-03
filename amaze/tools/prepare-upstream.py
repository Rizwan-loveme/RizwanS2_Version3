#!/usr/bin/env python3
"""
Prepares the cloned Amaze File Manager sources (amaze/upstream/) for the Win11 :amaze library module.
Run by tools/fetch-upstream.sh right after the clone. Every change is listed here (GPL "state changes", see ../README.md
and ../../NOTICE-Amaze.md). Each text patch asserts that its anchor is found exactly once, so a changed upstream fails
loudly at fetch time instead of producing a half-patched build.

  1. AppConfig / GlideApplication : Win11's `App` extends AppConfig (Amaze casts getApplication() to AppConfig in many places),
                                    so the heavy start-up (databases, SSH / SMB, Glide, ACRA crash handler) is moved out of
                                    onCreate / attachBaseContext into a lazy init that runs the first time Amaze is used.
  2. NativeOperations             : the 20-line Rust JNI library (isDirectory) is replaced by java.io.File, so no Rust / cargo build is needed.
  3. values-id/he/yi              : copies to values-in/iw/ji (what upstream's Gradle task supportOldLangCodes does).
  4. resource name clashes        : resources whose name exists in another Win11 module are renamed with the prefix "amz_" (strings, xml, ...).
  5. SecurityPrefsFragment        : android.hardware.fingerprint.FingerprintManager is not in the compileSdk 37 android.jar (unresolved reference),
                                    so the fingerprint check uses androidx.biometric.BiometricManager (the same class DecryptFingerprintDialog uses).
  6. ThemedActivity               : R.mipmap.ic_launcher is Win11's adaptive icon (mipmap clash left alone), upstream casts it to BitmapDrawable
                                    (ClassCastException in MainActivity.onCreate), so the task-description icon is drawn into a Bitmap instead.
  7. SearchView                   : reads com.google.android.material.R.color.accent_material_light, which Material 1.11 (the version :app resolves; Amaze was
                                    written for 1.5) does not have at runtime (NoSuchFieldError in MainActivity.onCreate); the same teal 500 is used as a literal.
"""
import os
import re
import shutil
import sys

UP = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "..", "upstream"))
ROOT = os.path.abspath(os.path.join(UP, "..", ".."))          # Win11 project root
MAIN = os.path.join(UP, "app", "src", "main")
JAVA = os.path.join(MAIN, "java")
RES = os.path.join(MAIN, "res")
PREFIX = "amz_"


def read(p):
    with open(p, encoding="utf-8") as f:
        return f.read()


def write(p, s):
    with open(p, "w", encoding="utf-8", newline="") as f:
        f.write(s)


def patch_once(path, old, new, what):
    s = read(path)
    n = s.count(old)
    if n != 1:
        sys.exit("prepare-upstream: %s: anchor found %d times (expected 1) in %s" % (what, n, os.path.relpath(path, UP)))
    write(path, s.replace(old, new))
    print("  patched: " + what)


# ---------------------------------------------------------------- 1. AppConfig / GlideApplication
app_config = os.path.join(JAVA, "com/amaze/filemanager/application/AppConfig.java")
glide_app = os.path.join(JAVA, "com/amaze/filemanager/application/GlideApplication.java")

patch_once(
    app_config,
    "  @Override\n  public void onCreate() {\n    super.onCreate();\n    AppCompatDelegate.setCompatVectorFromResourcesEnabled(",
    "  /** Win11: true once {@link #amazeLazyInit()} has started. */\n"
    "  private volatile boolean amazeInitDone = false;\n\n"
    "  @Override\n  public void onCreate() {\n    super.onCreate();\n    // Win11: only remember the instance here. The launcher (and the BlackBox / J2ME / MAME processes) start\n"
    "    // through this class too, so databases, SSH / SMB set-up and Glide wait for the first use of Amaze.\n"
    "    instance = this;\n  }\n\n"
    "  /**\n   * Win11: upstream's onCreate (without ACRA) runs here, the first time the instance, the providers or the databases are asked for\n"
    "   * (getInstance(), getUtilsProvider(), getUtilsHandler(), getExplorerDatabase(), getUtilitiesDatabase()). Amaze's activities and services\n"
    "   * reach AppConfig through those, and also through (AppConfig) getApplication().\n   */\n"
    "  private void amazeLazyInit() {\n    if (amazeInitDone) return;\n    synchronized (AppConfig.class) {\n"
    "      if (amazeInitDone) return;\n      amazeInitDone = true;\n      amazeRealInit();\n    }\n  }\n\n"
    "  private void amazeRealInit() {\n"
    "    AppCompatDelegate.setCompatVectorFromResourcesEnabled(",
    "AppConfig.onCreate -> lazy init",
)
for getter, field in (("UtilitiesProvider getUtilsProvider", "utilsProvider"), ("UtilsHandler getUtilsHandler", "utilsHandler"),
                      ("ExplorerDatabase getExplorerDatabase", "explorerDatabase"), ("UtilitiesDatabase getUtilitiesDatabase", "utilitiesDatabase")):
    patch_once(
        app_config,
        "  public %s() {\n    return %s;" % (getter, field),
        "  public %s() {\n    amazeLazyInit();\n    return %s;" % (getter, field),
        "AppConfig.%s runs the lazy init" % getter.split()[-1],
    )
patch_once(
    app_config,
    "    super.attachBaseContext(base);\n    initACRA();\n",
    "    super.attachBaseContext(base);\n    // Win11: ACRA is not started (it would replace the launcher's own crash handler).\n",
    "AppConfig.attachBaseContext without ACRA",
)
patch_once(
    app_config,
    "  public static synchronized AppConfig getInstance() {\n    return instance;\n  }",
    "  public static synchronized AppConfig getInstance() {\n    if (instance != null) instance.amazeLazyInit();\n    return instance;\n  }",
    "AppConfig.getInstance triggers lazy init",
)
patch_once(
    glide_app,
    "    super.onCreate();\n    Glide.get(this).setMemoryCategory(MemoryCategory.HIGH);\n",
    "    super.onCreate();\n    // Win11: Glide is created on first use (Glide.get in Amaze's own code), not in every process of the launcher.\n",
    "GlideApplication.onCreate without Glide.get",
)

# ---------------------------------------------------------------- 2. NativeOperations (no Rust)
native_ops = os.path.join(UP, "file_operations/src/main/java/com/amaze/filemanager/fileoperations/filesystem/root/NativeOperations.kt")
patch_once(
    native_ops,
    'object NativeOperations {\n    init {\n        System.loadLibrary("rootoperations")\n    }\n\n    /** Whether path file is directory or not  */\n    @JvmStatic\n    external fun isDirectory(path: String?): Boolean\n}',
    'object NativeOperations {\n    /** Whether path file is directory or not (Win11: java.io.File instead of upstream\'s Rust JNI library "rootoperations") */\n'
    '    @JvmStatic\n    fun isDirectory(path: String?): Boolean = path != null && java.io.File(path).isDirectory\n}',
    "NativeOperations without Rust",
)

# ---------------------------------------------------------------- 3. old language codes
for src, dst in (("id", "in"), ("he", "iw"), ("yi", "ji")):
    s, d = os.path.join(RES, "values-" + src), os.path.join(RES, "values-" + dst)
    if os.path.isfile(os.path.join(s, "strings.xml")):
        os.makedirs(d, exist_ok=True)
        shutil.copyfile(os.path.join(s, "strings.xml"), os.path.join(d, "strings.xml"))
        print("  copied values-%s/strings.xml -> values-%s" % (src, dst))

# ---------------------------------------------------------------- 4. resource name clashes
FILE_TYPES = {"layout", "drawable", "menu", "xml", "anim", "animator", "raw", "color", "font", "interpolator", "transition"}
VALUE_TAGS = {"string": "string", "color": "color", "dimen": "dimen", "bool": "bool", "integer": "integer",
              "string-array": "array", "integer-array": "array", "array": "array", "plurals": "plurals"}
# resource type as written in R.<type>.<name> / @<type>/<name> for each values tag
REF_TYPE = {"string": "string", "color": "color", "dimen": "dimen", "bool": "bool", "integer": "integer",
            "string-array": "array", "integer-array": "array", "array": "array", "plurals": "plurals"}


def resources(resdir):
    """{(type, name)} defined in a res folder (values entries and resource files)."""
    out = set()
    if not os.path.isdir(resdir):
        return out
    for d in os.listdir(resdir):
        p = os.path.join(resdir, d)
        if not os.path.isdir(p):
            continue
        t = d.split("-")[0]
        if t == "values":
            for f in os.listdir(p):
                if f.endswith(".xml"):
                    for m in re.finditer(r'<([a-z-]+)\s+[^>]*?name="([^"]+)"', read(os.path.join(p, f))):
                        tag, name = m.group(1), m.group(2)
                        if tag == "item":
                            tm = re.search(r'type="([^"]+)"', m.group(0))
                            if not tm:
                                continue  # <item name="android:..."> inside a <style> is not a resource
                            tag = tm.group(1)
                        out.add((REF_TYPE.get(tag, tag), name))
        else:
            for f in os.listdir(p):
                out.add((t, f.split(".")[0]))
    return out


others = set()
for mod in sorted(os.listdir(ROOT)):
    r = os.path.join(ROOT, mod, "src", "main", "res")
    if mod != "amaze" and os.path.isdir(r):
        others |= resources(r)

clashes = sorted(c for c in (resources(RES) & others) if c[0] != "mipmap" and c[0] != "id")
renames = {}
for t, n in clashes:
    if t in FILE_TYPES or t in set(REF_TYPE.values()):
        renames[(t, n)] = PREFIX + n
    else:
        print("  WARNING: %s/%s exists in another module and cannot be renamed automatically (the app-level copy will win)" % (t, n))
print("  resource clashes renamed: %s" % (", ".join("%s/%s" % c for c in sorted(renames)) or "none"))

if renames:
    # (a) definitions
    for d in os.listdir(RES):
        p = os.path.join(RES, d)
        if not os.path.isdir(p):
            continue
        t = d.split("-")[0]
        if t == "values":
            for f in os.listdir(p):
                fp = os.path.join(p, f)
                if not f.endswith(".xml"):
                    continue
                s = read(fp)
                orig = s
                for (rt, n), new in renames.items():
                    tags = [k for k, v in REF_TYPE.items() if v == rt]
                    for tag in tags:
                        s = re.sub(r'(<%s\s+[^>]*?name=")%s(")' % (re.escape(tag), re.escape(n)), r"\g<1>%s\g<2>" % new, s)
                if s != orig:
                    write(fp, s)
        else:
            for f in os.listdir(p):
                base, dot, ext = f.partition(".")
                if (t, base) in renames:
                    os.rename(os.path.join(p, f), os.path.join(p, renames[(t, base)] + dot + ext))
    # (b) references in Java / Kotlin and in every xml of the resources
    java_ref = {(t, n): re.compile(r"(?<!android\.)\bR\.%s\.%s(?![A-Za-z0-9_])" % (re.escape(t), re.escape(n))) for (t, n) in renames}
    xml_ref = {(t, n): re.compile(r"@%s/%s(?![A-Za-z0-9_])" % (re.escape(t), re.escape(n))) for (t, n) in renames}
    changed = 0
    for base_dir in (JAVA, os.path.join(UP, "app", "src", "fdroid", "java"), RES):
        for dp, _, fns in os.walk(base_dir):
            for fn in fns:
                if not fn.endswith((".java", ".kt", ".xml")):
                    continue
                fp = os.path.join(dp, fn)
                s = read(fp)
                orig = s
                for key, new in renames.items():
                    if fn.endswith(".xml"):
                        s = xml_ref[key].sub("@%s/%s" % (key[0], new), s)
                    else:
                        s = java_ref[key].sub("R.%s.%s" % (key[0], new), s)
                if s != orig:
                    write(fp, s)
                    changed += 1
    print("  references updated in %d files" % changed)

# ---------------------------------------------------------------- 5. SecurityPrefsFragment (FingerprintManager is gone from the SDK)
sec_prefs = os.path.join(JAVA, "com/amaze/filemanager/ui/fragments/preferencefragments/SecurityPrefsFragment.kt")
patch_once(
    sec_prefs,
    "import android.hardware.fingerprint.FingerprintManager\n",
    "import androidx.biometric.BiometricManager\n",
    "SecurityPrefsFragment: import BiometricManager instead of FingerprintManager",
)
patch_once(
    sec_prefs,
    "    private var fingerprintManager: FingerprintManager? = null\n",
    "    private var biometricManager: BiometricManager? = null\n",
    "SecurityPrefsFragment: biometricManager field",
)
patch_once(
    sec_prefs,
    "fingerprintManager?.hasEnrolledFingerprints() == false",
    "biometricManager?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==\n"
    "                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED",
    "SecurityPrefsFragment: not-enrolled check",
)
patch_once(
    sec_prefs,
    "                fingerprintManager =\n"
    "                    activity.getSystemService(Context.FINGERPRINT_SERVICE)\n"
    "                        as FingerprintManager?\n"
    "                if (fingerprintManager?.isHardwareDetected == true) {\n"
    "                    checkBoxFingerprint?.isEnabled = true\n"
    "                }\n",
    "                biometricManager = BiometricManager.from(activity)\n"
    "                val canAuthenticate =\n"
    "                    biometricManager?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)\n"
    "                // hardware present = ready to use or present but nothing enrolled yet (what isHardwareDetected meant)\n"
    "                if (canAuthenticate == BiometricManager.BIOMETRIC_SUCCESS ||\n"
    "                    canAuthenticate == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED\n"
    "                ) {\n"
    "                    checkBoxFingerprint?.isEnabled = true\n"
    "                }\n",
    "SecurityPrefsFragment: hardware check",
)

# ---------------------------------------------------------------- 6. ThemedActivity (ic_launcher is an AdaptiveIconDrawable, not a BitmapDrawable)
themed = os.path.join(JAVA, "com/amaze/filemanager/ui/activities/superclasses/ThemedActivity.java")
patch_once(
    themed,
    "((BitmapDrawable) ContextCompat.getDrawable(this, R.mipmap.ic_launcher)).getBitmap(),",
    "amazeIconBitmap(),",
    "ThemedActivity: task description icon no longer cast to BitmapDrawable",
)
patch_once(
    themed,
    "    setTheme();\n  }\n\n  /**\n   * Set status bar and navigation bar colors based on sdk",
    "    setTheme();\n  }\n\n"
    "  /**\n"
    "   * Win11: the launcher icon of the host app (R.mipmap.ic_launcher) is an AdaptiveIconDrawable, which cannot be cast to BitmapDrawable.\n"
    "   * Any drawable is drawn into a bitmap here; a failure only costs the task-description icon, never the activity.\n"
    "   */\n"
    "  private android.graphics.Bitmap amazeIconBitmap() {\n"
    "    try {\n"
    "      android.graphics.drawable.Drawable d = ContextCompat.getDrawable(this, R.mipmap.ic_launcher);\n"
    "      if (d == null) return null;\n"
    "      if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {\n"
    "        return ((BitmapDrawable) d).getBitmap();\n"
    "      }\n"
    "      int w = d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : 192;\n"
    "      int h = d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : 192;\n"
    "      android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);\n"
    "      android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);\n"
    "      d.setBounds(0, 0, w, h);\n"
    "      d.draw(canvas);\n"
    "      return bmp;\n"
    "    } catch (Exception e) {\n"
    "      return null;\n"
    "    }\n"
    "  }\n\n"
    "  /**\n   * Set status bar and navigation bar colors based on sdk",
    "ThemedActivity: amazeIconBitmap helper",
)

# ---------------------------------------------------------------- 7. SearchView (accent_material_light is not in Material 1.11's R class)
search_view = os.path.join(JAVA, "com/amaze/filemanager/ui/views/appbar/SearchView.java")
patch_once(
    search_view,
    "            mainActivity\n"
    "                .getResources()\n"
    "                .getColor(com.google.android.material.R.color.accent_material_light),\n",
    "            // Win11: was getResources().getColor(com.google.android.material.R.color.accent_material_light); Material 1.11 no longer has that field\n"
    "            // (NoSuchFieldError). accent_material_light is material_deep_teal_500 = #009688.\n"
    "            0xFF009688,\n",
    "SearchView: accent color literal instead of the removed Material R field",
)

print("prepare-upstream: done")
