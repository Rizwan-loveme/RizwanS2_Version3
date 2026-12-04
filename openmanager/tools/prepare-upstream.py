#!/usr/bin/env python3
"""
Patches the fetched OpenManager sources (openmanager/upstream/) for the Win11 :openmanager library module.
Run by tools/fetch-upstream.sh right after the fetch. Every change is listed here and in ../../NOTICE-OpenManager.md (GPL-3.0 "state changes").
Each text patch asserts how often its anchor is found, so a changed upstream fails at fetch time instead of giving a half-patched build.

  1. Start-up   : the launcher's App is the Application, so upstream's AppProvider is not declared; OpenManagerInit sets `application`.
                  No second crash handler; the heavy warm-ups (BouncyCastle, SMB, app metadata, terminal tools) wait for the first screen.
  2. Lifecycle  : upstream's activity callbacks assume every activity in the process is its own; they now ignore the launcher's activities.
  3. Settings   : OpenManager gets its own SharedPreferences file (<package>_openmanager), so no key collides with :app / :amaze.
  4. Updater    : the GitHub self-updater is switched off (it would install the stand-alone OpenManager APK, not update this app).
  5. Terminal   : the host package's private folders count as the app's internal folders.
  6. Resources  : names that exist in another Win11 module are renamed with the prefix "omx_".
  7. media3 av1 : upstream bundles androidx.media3.decoder.av1 sources written for media3 1.11 (Decoder.Callback); the project uses media3 1.8.0, so
                  Dav1dDecoder gets its own small Callback interface (the 1.8.0 renderer polls dequeue*Buffer and never calls setCallback).
"""
import os
import re
import sys

UP = os.path.abspath(sys.argv[1])
HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))   # openmanager/
ROOT = os.path.dirname(HERE)                                         # Win11 project root
MAIN = os.path.join(UP, "app", "src", "main")
JAVA = os.path.join(MAIN, "java")
RES = os.path.join(MAIN, "res")
PKG = os.path.join(JAVA, "me", "zhanghai", "android", "files")
PREFIX = "omx_"


def read(p):
    with open(p, encoding="utf-8") as f:
        return f.read()


def write(p, s):
    with open(p, "w", encoding="utf-8", newline="") as f:
        f.write(s)


def patch(rel, old, new, what, count=1):
    p = os.path.join(PKG, rel)
    s = read(p)
    n = s.count(old)
    if n != count:
        sys.exit("prepare-upstream: %s: anchor found %d times (expected %d) in %s" % (what, n, count, rel))
    write(p, s.replace(old, new))
    print("  patched: " + what)


# ---------------------------------------------------------------- 1. start-up
patch("app/AppProvider.kt",
      "lateinit var application: Application private set\n",
      "lateinit var application: Application private set\n\n"
      "/** Win11: the launcher's App is the Application; OpenManagerInit hands it over (AppProvider is not declared). */\n"
      "internal fun attachOpenManagerApplication(app: Application) {\n    application = app\n}\n",
      "AppProvider: attachOpenManagerApplication")
patch("app/CrashHandler.kt",
      "    fun install(application: Application) {\n",
      "    /** Win11: only for logHandledException; the launcher's own crash handler stays the default one. */\n"
      "    fun attach(application: Application) {\n        app = application\n    }\n\n"
      "    fun install(application: Application) {\n",
      "CrashHandler: attach without replacing the default handler")
init = "app/AppInitializers.kt"
patch(init, "    ::initializeCrashHandler,\n", "", "AppInitializers: no crash handler")
patch(init, "    ::initializeTerminalBinTools,\n", "", "AppInitializers: terminal tools wait for the first screen")
patch(init,
      "    if (!PerformanceModeManager.isEnabled) {\n        AsyncTask.THREAD_POOL_EXECUTOR.execute {\n"
      "            AppMetadataCache.warmUp(application)\n        }\n    }\n",
      "", "AppInitializers: no metadata warm-up at launcher start")
p = os.path.join(PKG, init)
s = read(p)
m = re.search(r"\n    if \(!enabled\) \{\n        // Still registered eagerly.*?\n    \}\n(?=\}\n\nprivate fun initializeCustomTheme)", s, re.S)
if not m:
    sys.exit("prepare-upstream: AppInitializers: eager BouncyCastle / SMB block not found")
s = s[:m.start()] + "\n" + s[m.end():]
s += ("\n/** Win11: what upstream does at process start but only matters once an OpenManager screen is shown. */\n"
      "internal fun runOpenManagerFirstScreenInitializers() {\n"
      "    if (!PerformanceModeManager.isEnabled) {\n"
      "        AsyncTask.THREAD_POOL_EXECUTOR.execute { SecurityProviderHelper.ensureInitialized() }\n"
      "        AsyncTask.THREAD_POOL_EXECUTOR.execute { ensureSmbSingletonContextInitialized() }\n"
      "        AsyncTask.THREAD_POOL_EXECUTOR.execute { AppMetadataCache.warmUp(application) }\n"
      "    }\n"
      "    initializeTerminalBinTools()\n"
      "}\n")
write(p, s)
print("  patched: AppInitializers: first-screen initializers")
patch("app/AppActivity.kt",
      "    private var isDelegateCreated = false\n",
      "    private var isDelegateCreated = false\n\n"
      "    override fun attachBaseContext(newBase: android.content.Context) {\n"
      "        OpenManagerInit.onFirstScreen()\n"
      "        super.attachBaseContext(newBase)\n"
      "    }\n",
      "AppActivity: first-screen initializers")

# ---------------------------------------------------------------- 2. lifecycle callbacks
patch(init, "PerformanceModeManager.scheduleHiddenUiRelease()",
      "if (activity is AppActivity) PerformanceModeManager.scheduleHiddenUiRelease()",
      "AppInitializers: memory release only for OpenManager screens", count=3)
patch("theme/custom/CustomThemeHelper.kt",
      "                check(activityBaseThemes.containsKey(activity)) {",
      "                check(activity !is me.zhanghai.android.files.app.AppActivity || activityBaseThemes.containsKey(activity)) {",
      "CustomThemeHelper: ignore the launcher's activities")
patch("theme/night/NightModeHelper.kt",
      "check(activity in activities) {",
      "check(activity !is me.zhanghai.android.files.app.AppActivity || activity in activities) {",
      "NightModeHelper: ignore the launcher's activities")
patch("theme/night/NightModeHelper.kt",
      "activities -= activity as AppCompatActivity",
      "if (activity is AppCompatActivity) activities -= activity",
      "NightModeHelper: no cast of foreign activities")

# ---------------------------------------------------------------- 3. own preferences file
pref_call = re.compile(r"(?:androidx\.preference\.)?\bPreferenceManager\s*\.\s*getDefaultSharedPreferences\(")
n_pref = 0
for dp, _, fns in os.walk(PKG):
    for fn in fns:
        if fn.endswith((".kt", ".java")):
            fp = os.path.join(dp, fn)
            s = read(fp)
            s2, k = pref_call.subn("me.zhanghai.android.files.app.OpenManagerPrefs.get(", s)
            if k:
                write(fp, s2)
                n_pref += k
if n_pref < 20:
    sys.exit("prepare-upstream: preferences: only %d calls found" % n_pref)
print("  patched: %d default-preference calls -> OpenManagerPrefs" % n_pref)
patch("compat/PreferenceManagerCompat.kt", '"${context.packageName}_preferences"', '"${context.packageName}_openmanager"',
      "PreferenceManagerCompat: own file name")
for rel, res_name in (("settings/SettingsPreferenceFragment.kt", "settings"), ("ftpserver/FtpServerPreferenceFragment.kt", "ftp_server")):
    patch(rel, "        addPreferencesFromResource(R.xml.%s)\n" % res_name,
          "        preferenceManager.sharedPreferencesName =\n"
          "            me.zhanghai.android.files.compat.PreferenceManagerCompat.getDefaultSharedPreferencesName(requireContext())\n"
          "        addPreferencesFromResource(R.xml.%s)\n" % res_name,
          "%s: own preferences file" % os.path.basename(rel))

# ---------------------------------------------------------------- 4. self-updater off
patch("update/UpdateChecker.kt",
      "    fun checkOnForeground(activity: FragmentActivity) {\n",
      "    fun checkOnForeground(activity: FragmentActivity) {\n"
      "        if (SELF_UPDATE_DISABLED) return\n",
      "UpdateChecker: no automatic check")
patch("update/UpdateChecker.kt",
      "        onCheckFinished: (() -> Unit)? = null\n    ) {\n        ensureAutoUpdateDefaultMigrated(activity)\n",
      "        onCheckFinished: (() -> Unit)? = null\n    ) {\n"
      "        if (SELF_UPDATE_DISABLED) {\n"
      "            if (isManual) {\n"
      "                android.widget.Toast.makeText(\n"
      "                    activity, \"OpenManager is built in: it is updated together with the app\",\n"
      "                    android.widget.Toast.LENGTH_LONG\n"
      "                ).show()\n"
      "            }\n"
      "            onCheckFinished?.invoke()\n"
      "            return\n"
      "        }\n"
      "        ensureAutoUpdateDefaultMigrated(activity)\n",
      "UpdateChecker: manual check explains")
p = os.path.join(PKG, "update/UpdateChecker.kt")
s, k = re.subn(r"(\nobject UpdateChecker\b[^\n]*\{\n)", r"\1    /** Win11: the built-in copy never downloads the stand-alone APK. */\n    private val SELF_UPDATE_DISABLED: Boolean get() = true\n\n", read(p))
if k != 1:
    sys.exit("prepare-upstream: UpdateChecker object header not found")
write(p, s)

# ---------------------------------------------------------------- 5. terminal internal folders
patch("terminal/TerminalUiHelper.kt",
      '        "/data/user/0/com.y.om",\n',
      '        "/data/user/0/com.srizwan.win11",\n        "/data/data/com.srizwan.win11",\n        "/data/user/0/com.y.om",\n',
      "TerminalUiHelper: host package folders")

# ---------------------------------------------------------------- 7. media3 av1 decoder vs media3 1.8.0
# Release build #19: Dav1dDecoder.java (a copy of the media3 1.11 dav1d extension) implements Decoder.setCallback(Decoder.Callback, Executor),
# which does not exist in media3 1.8.0 (the version shared with :video / :youtube / :storagestudio). Own Callback interface, no @Override.
def patch_abs(path, old, new, what, count=1):
    s = read(path)
    n = s.count(old)
    if n != count:
        sys.exit("prepare-upstream: %s: anchor found %d times (expected %d) in %s" % (what, n, count, path))
    write(path, s.replace(old, new))
    print("  patched: " + what)


DAV1D = os.path.join(JAVA, "androidx", "media3", "decoder", "av1", "Dav1dDecoder.java")
patch_abs(DAV1D,
          "  // LINT.IfChange\n  private static final int DAV1D_ERROR = 0;\n",
          "  /** Replacement of media3 1.11's Decoder.Callback (not in media3 1.8.0). */\n"
          "  public interface Callback {\n"
          "    void onInputBufferAvailable();\n\n"
          "    void onOutputBufferAvailable();\n"
          "  }\n\n"
          "  // LINT.IfChange\n  private static final int DAV1D_ERROR = 0;\n",
          "Dav1dDecoder: own Callback interface")
patch_abs(DAV1D,
          "  @Override\n  public final void setCallback(Callback callback, Executor executor) {",
          "  public final void setCallback(Callback callback, Executor executor) {",
          "Dav1dDecoder: setCallback is not an override in media3 1.8.0")
patch_abs(DAV1D, "Decoder.Callback currentCallback", "Callback currentCallback", "Dav1dDecoder: Decoder.Callback -> Callback", count=3)

# ---------------------------------------------------------------- 6. resource name clashes
REF_TYPE = {"string": "string", "color": "color", "dimen": "dimen", "bool": "bool", "integer": "integer",
            "string-array": "array", "integer-array": "array", "array": "array", "plurals": "plurals"}


def resources(resdir):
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
                if not f.endswith(".xml"):
                    continue
                s = re.sub(r"<!--.*?-->", "", read(os.path.join(p, f)), flags=re.S)
                for m in re.finditer(r'<(string|color|dimen|bool|integer|string-array|integer-array|array|plurals|style|attr|item)\s+[^>]*?name="([^"]+)"[^>]*>', s):
                    tag, name = m.groups()
                    if tag == "item":
                        tm = re.search(r'type="([^"]+)"', m.group(0))
                        if not tm:
                            continue
                        tag = tm.group(1)
                    if not name.startswith("android:"):
                        out.add((REF_TYPE.get(tag, tag), name))
        else:
            for f in os.listdir(p):
                out.add((t, f.split(".")[0]))
    return out


other_dirs = [os.path.join(ROOT, m, "src", "main", "res") for m in sorted(os.listdir(ROOT)) if os.path.join(ROOT, m) != HERE]
for extra in ("amaze", "storagestudio"):
    d = os.path.join(ROOT, extra, "upstream", "app", "src", "main", "res")
    if not os.path.isdir(d):
        sys.exit("prepare-upstream: %s is missing, run %s/tools/fetch-upstream.sh first" % (d, extra))
    other_dirs.append(d)
others = set()
for d in other_dirs:
    others |= resources(d)

mine = resources(RES)
renames = {}
for t, n in sorted(mine & others):
    if t in ("mipmap", "id"):
        continue
    if t in ("style", "attr"):
        sys.exit("prepare-upstream: %s/%s clashes with another module and cannot be renamed automatically" % (t, n))
    renames[(t, n)] = PREFIX + n
print("  resource clashes renamed: %s" % (", ".join("%s/%s" % c for c in sorted(renames)) or "none"))

for d in os.listdir(RES):
    p = os.path.join(RES, d)
    if not os.path.isdir(p):
        continue
    t = d.split("-")[0]
    for f in os.listdir(p):
        fp = os.path.join(p, f)
        if t == "values":
            if not f.endswith(".xml"):
                continue
            s = orig = read(fp)
            for (rt, n), new in renames.items():
                for tag in [k for k, v in REF_TYPE.items() if v == rt]:
                    s = re.sub(r'(<%s\s+[^>]*?name=")%s(")' % (re.escape(tag), re.escape(n)), r"\g<1>%s\g<2>" % new, s)
                s = re.sub(r'(<item\s+(?=[^>]*?type="%s")[^>]*?name=")%s(")' % (rt, re.escape(n)), r"\g<1>%s\g<2>" % new, s)
            if s != orig:
                write(fp, s)
        else:
            base, dot, ext = f.partition(".")
            if (t, base) in renames:
                os.rename(fp, os.path.join(p, renames[(t, base)] + dot + ext))

# only OpenManager's own R (unqualified or me.zhanghai.android.files.R), never android.R / a library's R
code_ref = re.compile(r"(?<![\w.])((?:me\.zhanghai\.android\.files\.)?)R\.(\w+)\.(\w+)")
xml_ref = re.compile(r"@(\w+)/([\w.]+)")


def fix_code(m):
    new = renames.get((m.group(2), m.group(3)))
    return "%sR.%s.%s" % (m.group(1), m.group(2), new) if new else m.group(0)


def fix_xml(m):
    new = renames.get((m.group(1), m.group(2)))
    return "@%s/%s" % (m.group(1), new) if new else m.group(0)


def camel(n):
    return "".join(w[:1].upper() + w[1:] for w in n.split("_"))


bindings = {camel(n) + "Binding": camel(new) + "Binding" for (t, n), new in renames.items() if t == "layout"}
changed = 0
for base_dir in (JAVA, RES):
    for dp, _, fns in os.walk(base_dir):
        for fn in fns:
            if not fn.endswith((".java", ".kt", ".xml")):
                continue
            fp = os.path.join(dp, fn)
            s = orig = read(fp)
            if fn.endswith(".xml"):
                s = xml_ref.sub(fix_xml, s)
            else:
                s = code_ref.sub(fix_code, s)
                for old, new in bindings.items():
                    s = re.sub(r"\b%s\b" % old, new, s)
            if s != orig:
                write(fp, s)
                changed += 1
print("  references updated in %d files" % changed)

# a library has no generateLocaleConfig
rp = os.path.join(RES, "resources.properties")
if os.path.isfile(rp):
    os.remove(rp)

# the module's hand-written manifest must not point at a renamed resource
manifest = read(os.path.join(HERE, "src", "main", "AndroidManifest.xml"))
for m in xml_ref.finditer(re.sub(r"<!--.*?-->", "", manifest, flags=re.S)):
    if (m.group(1), m.group(2)) in renames:
        sys.exit("prepare-upstream: src/main/AndroidManifest.xml uses @%s/%s, which now clashes with another module; use @%s/%s%s there"
                 % (m.group(1), m.group(2), m.group(1), PREFIX, m.group(2)))
print("prepare-upstream: done")
