#!/usr/bin/env python3
"""
Patches the fetched Podroid sources (podroid/upstream/) so they build as the :podroid library (+ :podroid-terminal-emulator / :podroid-terminal-view) inside the app.
Run by tools/fetch-upstream.sh after the fetch. Every change is listed here and in ../../NOTICE-Podroid.md ("changes").
Each text patch asserts how often its anchor is found, so a changed upstream fails at fetch time instead of giving a half-patched build.

  1. Standalone parts : launcher icons, backup rules, upstream manifest removed (the module has its own manifest).
  2. Assets           : upstream's qemu / fonts / colors move next to the release files under assets/podroid/ (no name clash with other modules' assets);
                        every place that opens them is patched.
  3. Application      : PodroidApplication is no longer the Application: a ContextWrapper around the launcher's App (a Hilt application), started by PodroidInit
                        in Podroid's own process ":podroid". Its asset extraction and hidden-API exemption run there as before.
  4. Isolation        : own FileProvider authority ("<package>.podroid.fileprovider"), no in-app update check (it would offer upstream's APK).
  5. Resources        : every resource of Podroid gets the prefix "pd_", the ones of its terminal view "pdt_" (nothing clashes with the other modules).
  6. Native library   : the terminal's libtermux.so is built as libpodroidtermux.so (ndk-build module + System.loadLibrary). :openmanager ships its own libtermux.so, and
                        two libraries with the same path stop :app:mergeReleaseNativeLibs ("2 files found with path 'lib/arm64-v8a/libtermux.so'", release build #38).
                        The JNI symbol names depend on the Java class (com.termux.terminal.JNI), not on the library file name, so nothing else changes.
  7. Kotlin 2.4        : HomeViewModel.meta combines six flows of different types with the vararg combine(); Kotlin 2.4 made the inferred reified type
                        (Comparable<*> & Serializable) an error (TYPE_INTERSECTION_AS_REIFIED_ERROR, release build #39). The type argument is written out.
  8. Terminal package  : :openmanager vendors Termux's terminal too (com.termux.terminal / com.termux.view); two modules with the same classes stop :app:mergeDexRelease
                        ("Type com.termux.view.GestureAndScaleRecognizer$1 is defined multiple times", release build #40). Podroid's copy is moved to
                        com.podroid.termux.terminal / com.podroid.termux.view (folders, package / import lines, the JNI function names in termux.c).
"""
import os
import re
import shutil
import sys
import xml.etree.ElementTree as ET

UP = os.path.abspath(sys.argv[1])
HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))   # podroid/
APP = os.path.join(UP, "app", "src", "main")
JAVA = os.path.join(APP, "java")
RES = os.path.join(APP, "res")
PKG = os.path.join(JAVA, "com", "excp", "podroid")
TV = os.path.join(UP, "terminal-view", "src", "main")
OUT_ASSETS = os.path.join(UP, "assets", "podroid")


def die(msg):
    sys.exit("prepare-upstream: " + msg)


def read(p):
    with open(p, encoding="utf-8-sig") as f:
        return f.read()


def write(p, s):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8", newline="") as f:
        f.write(s)


def patch(rel, old, new, what, count=1):
    p = os.path.join(PKG, rel)
    s = read(p).replace("\r\n", "\n")
    n = s.count(old)
    if n != count:
        die("%s: anchor found %d times (expected %d) in %s" % (what, n, count, rel))
    write(p, s.replace(old, new))
    print("  patched: " + what)


def sources(*dirs, ext=(".kt", ".java")):
    for base in dirs:
        for dp, _, fns in os.walk(base):
            for fn in sorted(fns):
                if fn.endswith(ext):
                    yield os.path.join(dp, fn)


# ---------------------------------------------------------------- 1. standalone parts
for d in os.listdir(RES):
    if d.startswith("mipmap"):
        shutil.rmtree(os.path.join(RES, d))
for rel in ("xml/backup_rules.xml", "xml/data_extraction_rules.xml", "values/ic_launcher_background.xml"):
    p = os.path.join(RES, rel)
    if os.path.exists(p):
        os.remove(p)
manifest_up = os.path.join(APP, "AndroidManifest.xml")
if os.path.exists(manifest_up):
    os.remove(manifest_up)
print("  launcher icons, backup rules and upstream manifest removed")

# ---------------------------------------------------------------- 2. assets under assets/podroid/
up_assets = os.path.join(APP, "assets")
os.makedirs(OUT_ASSETS, exist_ok=True)
for entry in sorted(os.listdir(up_assets)):
    dst = os.path.join(OUT_ASSETS, entry)
    if os.path.exists(dst):
        die("assets/%s exists twice (release APK and upstream sources)" % entry)
    shutil.move(os.path.join(up_assets, entry), dst)
shutil.rmtree(up_assets)
for need in ("vmlinuz-virt", "initrd.img", "alpine-rootfs.squashfs", "qemu", "colors", "fonts", "ui-fonts"):
    if not os.path.exists(os.path.join(OUT_ASSETS, need)):
        die("assets/podroid/%s is missing" % need)
print("  assets moved to assets/podroid/")

A = "PodroidApplication.kt"
patch(A, 'copyAssetDir("qemu", filesDir, forceCopy)', 'copyAssetDir("podroid/qemu", filesDir, forceCopy)', "assets: qemu folder")
for f in ("vmlinuz-virt", "initrd.img", "alpine-rootfs.squashfs"):
    patch(A, 'copyAssetIfNeeded("%s", File(' % f, 'copyAssetIfNeeded("podroid/%s", File(' % f, "assets: " + f)
patch("ui/theme/PodroidTokens.kt", "context.assets.open(assetPath).use", 'context.assets.open("podroid/$assetPath").use', "assets: ui fonts")
T = "ui/screens/terminal/TerminalAppearanceStore.kt"
patch(T, 'context.assets.open("colors/$theme.properties")', 'context.assets.open("podroid/colors/$theme.properties")', "assets: color themes")
patch(T, 'context.assets.list("colors")', 'context.assets.list("podroid/colors")', "assets: color theme list")
patch(T, 'context.assets.list("fonts")', 'context.assets.list("podroid/fonts")', "assets: font list")
patch(T, 'context.assets.open("fonts/$font.ttf")', 'context.assets.open("podroid/fonts/$font.ttf")', "assets: terminal fonts")

# ---------------------------------------------------------------- 3. application
patch(A, "@HiltAndroidApp\nclass PodroidApplication : Application() {",
      "class PodroidApplication : android.content.ContextWrapper(null) {", "PodroidApplication: a ContextWrapper, not the Application")
patch(A, "    override fun onCreate() {\n        super.onCreate()\n        exemptHiddenApi()",
      "    /** Win11: the launcher's Application hands itself over here ([PodroidInit]); the base context is that Application. */\n"
      "    fun attach(application: Application) {\n"
      "        attachBaseContext(application)\n"
      "        instance = this\n"
      "    }\n\n"
      "    fun onCreate() {\n        exemptHiddenApi()", "PodroidApplication: attach() + onCreate()")
patch(A, '    companion object {\n        private const val TAG = "PodroidApp"\n    }',
      '    companion object {\n        private const val TAG = "PodroidApp"\n\n'
      "        /** Win11: the one instance of this process (set by [attach]); PodroidService waits on its asset extraction. */\n"
      "        @Volatile\n        var instance: PodroidApplication? = null\n    }", "PodroidApplication: instance")
patch("service/PodroidService.kt", "(application as? PodroidApplication)?.let { app ->",
      "PodroidApplication.instance?.let { app ->", "PodroidService: no cast of the Application")

# ---------------------------------------------------------------- 4. isolation
patch("ui/screens/settings/SettingsViewModel.kt", '"${context.packageName}.fileprovider"',
      '"${context.packageName}.podroid.fileprovider"', "FileProvider authority")
patch("data/repository/UpdateRepository.kt",
      "    suspend fun checkForUpdate(currentVersion: String): UpdateInfo? = withContext(Dispatchers.IO) {\n",
      "    suspend fun checkForUpdate(currentVersion: String): UpdateInfo? = withContext(Dispatchers.IO) {\n"
      "        // Win11: Podroid is part of the launcher; its own releases are no update for this app\n"
      "        if (true) return@withContext null\n", "no in-app update check")

# ---------------------------------------------------------------- 5. resources
VT = {"string": "string", "color": "color", "style": "style", "dimen": "dimen", "bool": "bool", "integer": "integer",
      "plurals": "plurals", "string-array": "array", "integer-array": "array", "array": "array"}
xml_ref = re.compile(r"@(\w+)/([\w.]+)")
code_ref = re.compile(r"(?<!android\.)\bR\.(\w+)\.(\w+)")


def value_files(res):
    for d in sorted(os.listdir(res)):
        if d.split("-")[0] == "values" and os.path.isdir(os.path.join(res, d)):
            for f in sorted(os.listdir(os.path.join(res, d))):
                if f.endswith(".xml"):
                    yield os.path.join(res, d, f)


def collect(res):
    names = set()
    for fp in value_files(res):
        for el in ET.parse(fp).getroot():
            t = VT.get(el.tag) or (el.get("type") if el.tag == "item" else None)
            if t and el.get("name"):
                names.add((t, el.get("name")))
    for d in os.listdir(res):
        p = os.path.join(res, d)
        t = d.split("-")[0]
        if os.path.isdir(p) and t != "values":
            for f in os.listdir(p):
                names.add((t, f.split(".")[0]))
    return names


def prefix_resources(res, code_dirs, pfx):
    names = collect(res)
    under = {(t, n.replace(".", "_")): pfx + n.replace(".", "_") for t, n in names}

    def fix_xml(m):
        return "@%s/%s%s" % (m.group(1), pfx, m.group(2)) if (m.group(1), m.group(2)) in names else m.group(0)

    for fp in value_files(res):
        s = orig = read(fp)
        for t, n in names:
            tags = [tag for tag, tt in VT.items() if tt == t]
            if not tags:
                continue
            s = re.sub(r'(<(?:%s)\b[^>]*?\bname=")%s(")' % ("|".join(map(re.escape, tags)), re.escape(n)),
                       lambda m: m.group(1) + pfx + n + m.group(2), s)
            if t == "style":
                s = re.sub(r'(\bparent=")%s(")' % re.escape(n), lambda m: m.group(1) + pfx + n + m.group(2), s)
        s = xml_ref.sub(fix_xml, s)
        if s != orig:
            write(fp, s)
    for d in os.listdir(res):
        p = os.path.join(res, d)
        t = d.split("-")[0]
        if not os.path.isdir(p) or t == "values":
            continue
        for f in os.listdir(p):
            fp = os.path.join(p, f)
            base, dot, ext = f.partition(".")
            if fp.endswith(".xml"):
                s = read(fp)
                s2 = xml_ref.sub(fix_xml, s)
                if s2 != s:
                    write(fp, s2)
            if (t, base) in names:
                os.rename(fp, os.path.join(p, pfx + base + dot + ext))

    def fix_code(m):
        new = under.get((m.group(1), m.group(2)))
        return "R.%s.%s" % (m.group(1), new) if new else m.group(0)

    changed = 0
    for fp in sources(*code_dirs):
        s = orig = read(fp)
        s = code_ref.sub(fix_code, s)
        if s != orig:
            write(fp, s)
            changed += 1
    print("  %d resources prefixed with %s, references updated in %d files" % (len(names), pfx, changed))
    return {(t, pfx + n) for t, n in names}


final = prefix_resources(RES, [JAVA], "pd_")
prefix_resources(os.path.join(TV, "res"), [os.path.join(TV, "java")], "pdt_")

# every R.<type>.<name> of Podroid's code must exist now (a miss would otherwise show up as a compile error far from here)
final_under = {(t, n.replace(".", "_")) for t, n in final}
missing = set()
for fp in sources(JAVA):
    for m in code_ref.finditer(read(fp)):
        key = (m.group(1), m.group(2))
        if key[0] in ("string", "plurals", "array", "color", "drawable", "xml", "style", "dimen", "bool", "integer", "layout", "raw") and key not in final_under:
            missing.add("R.%s.%s" % key)
if missing:
    die("code uses resources that do not exist: " + ", ".join(sorted(missing)))

# the module's hand-written manifest must not point at a renamed or missing resource
manifest = re.sub(r"<!--.*?-->", "", read(os.path.join(HERE, "src", "main", "AndroidManifest.xml")), flags=re.S)
for m in xml_ref.finditer(manifest):
    if (m.group(1), m.group(2)) not in final and not (m.group(1) == "style" and ("style", m.group(2)) in final):
        die("src/main/AndroidManifest.xml uses @%s/%s, which does not exist (prefixed with pd_?)" % (m.group(1), m.group(2)))
# ---------------------------------------------------------------- 6. native library name (libtermux.so -> libpodroidtermux.so)
def patch_abs(path, old, new, what):
    s = read(path).replace("\r\n", "\n")
    n = s.count(old)
    if n != 1:
        die("%s: anchor found %d times (expected 1) in %s" % (what, n, path))
    write(path, s.replace(old, new))
    print("  patched: " + what)


TE = os.path.join(UP, "terminal-emulator", "src", "main")
patch_abs(os.path.join(TE, "jni", "Android.mk"), "LOCAL_MODULE:= libtermux\n", "LOCAL_MODULE:= libpodroidtermux\n", "native: ndk-build module name")
patch_abs(os.path.join(TE, "java", "com", "termux", "terminal", "JNI.java"), 'System.loadLibrary("termux");', 'System.loadLibrary("podroidtermux");', "native: System.loadLibrary")
for dp, _, fns in os.walk(UP):
    for fn in fns:
        if fn.endswith((".kt", ".java")) and 'loadLibrary("termux")' in read(os.path.join(dp, fn)):
            die("another loadLibrary(\"termux\") is left in " + os.path.join(dp, fn))

# ---------------------------------------------------------------- 7. Kotlin 2.4: explicit type argument for the vararg combine()
patch("ui/screens/home/HomeViewModel.kt", "    val meta: StateFlow<HomeMeta> = combine(\n", "    val meta: StateFlow<HomeMeta> = combine<Any?, HomeMeta>(\n", "Kotlin 2.4: combine<Any?, HomeMeta>")

# ---------------------------------------------------------------- 8. terminal package com.termux.{terminal,view} -> com.podroid.termux.{terminal,view}
TERM_PKG = re.compile(r"\bcom\.termux\.(terminal|view)\b")
TE_JAVA = os.path.join(UP, "terminal-emulator", "src", "main", "java")
TV_JAVA = os.path.join(TV, "java")
renamed = 0
for base in (TE_JAVA, TV_JAVA, JAVA):
    for fp in sources(base):
        s = orig = read(fp)
        s = TERM_PKG.sub(lambda m: "com.podroid.termux." + m.group(1), s)
        if s != orig:
            write(fp, s)
            renamed += 1
for base in (TE_JAVA, TV_JAVA):
    old = os.path.join(base, "com", "termux")
    new = os.path.join(base, "com", "podroid", "termux")
    if not os.path.isdir(old):
        die("folder missing: " + old)
    os.makedirs(os.path.dirname(new), exist_ok=True)
    shutil.move(old, new)
patch_abs(os.path.join(TE, "jni", "termux.c"), "Java_com_termux_terminal_JNI_createSubprocess(", "Java_com_podroid_termux_terminal_JNI_createSubprocess(", "native: JNI function names")
cfile = os.path.join(TE, "jni", "termux.c")
cs = read(cfile)
cs = cs.replace("Java_com_termux_terminal_JNI_", "Java_com_podroid_termux_terminal_JNI_")
write(cfile, cs)
for base in (TE_JAVA, TV_JAVA, JAVA, os.path.join(TE, "jni")):
    for dp, _, fns in os.walk(base):
        for fn in fns:
            if fn.endswith((".kt", ".java", ".c", ".h")):
                t = read(os.path.join(dp, fn))
                if TERM_PKG.search(t) or "Java_com_termux_" in t:
                    die("old com.termux package name left in " + os.path.join(dp, fn))
print("  terminal package renamed to com.podroid.termux in %d files" % renamed)

print("prepare-upstream: done")
