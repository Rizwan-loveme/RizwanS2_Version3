#!/usr/bin/env python3
"""
Patches the fetched Fulguris sources (fulguris/upstream/) for the Win11 :fulguris library modules.
Run by tools/fetch-upstream.sh right after the fetch. Every change is listed here and in ../../NOTICE-Fulguris.md ("state changes").
Each text patch asserts how often its anchor is found, so a changed upstream fails at fetch time instead of giving a half-patched build.

  1. Flavor     : slions + full + fdroid (no Firebase, no Play billing): flavor resources are merged into main.
  2. Application: the launcher's App is the Application. fulguris.App becomes a ContextWrapper around it, started by FulgurisInit
                  in Fulguris' own processes (":fulguris", ":fulguris_incognito"), each with its own WebView data folder.
  3. Isolation  : own preference files, database names and FileProvider; "clear cache" leaves the app's shared cache folder alone;
                  no launcher shortcuts and no default-browser aliases.
  4. Mezzanine  : the build plugin is replaced: the 11 bundled html / js files become Java resources.
  5. OkHttp     : the vendored PublicSuffix class moves to fulguris.publicsuffix; no OkHttp 4 internals (the project has OkHttp 5).
  6. LocaleList : generated here (upstream: a Gradle task).
  7. jsoup      : the project has jsoup 1.17.2 (upstream 1.13.1), whose nullness annotations Kotlin enforces. "!!" / safe types where upstream relied on
                  platform types: a missing element fails at the same place as before.
  8. Resources  : names that exist in another Win11 module are renamed with the prefix "fg_".
"""
import os
import re
import shutil
import sys
import xml.etree.ElementTree as ET

UP = os.path.abspath(sys.argv[1])
HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))   # fulguris/
ROOT = os.path.dirname(HERE)                                         # Win11 project root
APP = os.path.join(UP, "app", "src")
MAIN = os.path.join(APP, "main")
JAVA = os.path.join(MAIN, "java")
RES = os.path.join(MAIN, "res")
PKG = os.path.join(JAVA, "fulguris")
PREF = os.path.join(UP, "subs", "Preference", "lib", "src", "main")
EXTRA = os.path.join(UP, "extra-resources", "fulguris_files")
PREFIX = "fg_"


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


# ---------------------------------------------------------------- 1. flavor
def value_names(path):
    return {(c.tag, c.get("name")) for c in ET.parse(path).getroot() if c.get("name")}


flavor_values = os.path.join(APP, "slions", "res", "values", "donottranslate.xml")
overridden = value_names(flavor_values)
main_values = os.path.join(RES, "values")
for fn in os.listdir(main_values):
    p = os.path.join(main_values, fn)
    s = orig = read(p)
    for tag, name in overridden:
        s = re.sub(r'[ \t]*<%s\s+[^>]*?name="%s"[^>]*?(?:/>|>.*?</%s>)[ \t]*\r?\n?' % (tag, re.escape(name), tag), "", s, flags=re.S)
    if s != orig:
        write(p, s)
shutil.copy(flavor_values, os.path.join(main_values, "slions_donottranslate.xml"))
shutil.copytree(os.path.join(APP, "slions", "res", "raw"), os.path.join(RES, "raw"), dirs_exist_ok=True)
shutil.copytree(os.path.join(APP, "fdroid", "res"), RES, dirs_exist_ok=True)
# the "agent" flavor holds the Firebase-free stubs
for rel in ("Firebase.kt", os.path.join("settings", "fragment", "SponsorshipSettingsFragment.kt")):
    shutil.copy(os.path.join(APP, "agent", "java", "fulguris", rel), os.path.join(PKG, rel))
for d in ("slions", "fdroid", "agent"):
    shutil.rmtree(os.path.join(APP, d))
print("  flavor slions + full + fdroid merged into main")

# ---------------------------------------------------------------- 2. application
A = "App.kt"
patch(A, "@HiltAndroidApp\nclass App : Application(), SharedPreferences.OnSharedPreferenceChangeListener,",
      "class App : android.content.ContextWrapper(null), SharedPreferences.OnSharedPreferenceChangeListener,",
      "App: a ContextWrapper, not the Application")
p = os.path.join(PKG, A)
s, k = re.subn(r"    override fun attachBaseContext\(base: Context\) \{\n.*?\n    \}\n\n",
               "    /** Win11: the launcher's Application. Set by [attach] before [onCreate]. */\n"
               "    lateinit var host: Application\n        private set\n\n"
               "    fun attach(application: Application) {\n"
               "        host = application\n"
               "        attachBaseContext(application)\n"
               "    }\n\n", read(p), count=1, flags=re.S)
if k != 1:
    die("App: attachBaseContext not found")
write(p, s)
patch(A, "    override fun onCreate() {\n        app = this\n        registerActivityLifecycleCallbacks(this)\n",
      "    fun onCreate() {\n"
      "        app = this\n"
      "        // Win11: own WebView data folder per Fulguris process, before anything can touch WebView (cookies stay apart from the built-in Browser)\n"
      "        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {\n"
      "            incognito = Application.getProcessName() == \"$packageName:fulguris_incognito\"\n"
      "            WebView.setDataDirectorySuffix(if (incognito) \"fulguris_incognito\" else \"fulguris\")\n"
      "        }\n"
      "        host.registerActivityLifecycleCallbacks(this)\n", "App: onCreate")
patch(A, "        super.onCreate()\n        // No need to unregister",
      "        dagger.hilt.android.EntryPointAccessors.fromApplication(host, fulguris.di.AppInjector::class.java).inject(this)\n"
      "        // No need to unregister", "App: members injection through a Hilt entry point")
patch(A, "        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {\n            if (getProcessName() == \"$packageName:incognito\") {\n"
         "                incognito = true\n                WebView.setDataDirectorySuffix(\"incognito\")\n            }\n        }\n\n",
      "", "App: old incognito process check")
patch(A, "        fulguris.utils.ActivityAliasManager.updateEnabledActivity(this, userPreferences.incomingViewAction)\n\n        // Log build",
      "        // Log build", "App: no default-browser aliases")
patch(A, "        registerShortcuts(this)\n    }\n", "    }\n", "App: no launcher shortcuts")
patch(A, "clearNextServedView(activity, this@App)", "clearNextServedView(activity, host)", "App: clearNextServedView")
write(os.path.join(PKG, "di", "AppInjector.kt"),
      "// Win11 code (not upstream)\npackage fulguris.di\n\nimport dagger.hilt.EntryPoint\nimport dagger.hilt.InstallIn\n"
      "import dagger.hilt.components.SingletonComponent\n\n@EntryPoint\n@InstallIn(SingletonComponent::class)\n"
      "interface AppInjector {\n    fun inject(app: fulguris.App)\n}\n")
patch("di/DiExtensions.kt", "(applicationContext as App)", "fulguris.app", "DiExtensions: no cast of the Application", count=6)
patch("di/DiExtensions.kt", "import fulguris.App\n", "", "DiExtensions: unused import")

# Dagger 2.60 refuses "var" properties in an entry point (release build #24); upstream never assigns these two
for name, cls in (("tabsManager", "TabsManager"), ("clipboardManager", "ClipboardManager")):
    patch("di/EntryPoint.kt", "    var %s: %s\n" % (name, cls), "    val %s: %s\n" % (name, cls), "HiltEntryPoint: val " + name)

p = os.path.join(PKG, "utils", "ActivityAliasManager.kt")
patch("utils/ActivityAliasManager.kt", '        Timber.d("updateEnabledActivity: $action")\n',
      '        Timber.d("updateEnabledActivity: $action")\n        if (BUILT_IN) return // Win11: the aliases are not declared\n',
      "ActivityAliasManager: off")
patch("utils/ActivityAliasManager.kt", "    private const val ALIAS_BROWSER_ACTIVITY",
      "    private val BUILT_IN: Boolean get() = true\n    private const val ALIAS_BROWSER_ACTIVITY", "ActivityAliasManager: flag")

# ---------------------------------------------------------------- 3. isolation
n_default = 0
for fp in sources(PKG):
    s = read(fp)
    s2, k = re.subn(r"(?:androidx\.preference\.)?\bPreferenceManager\.getDefaultSharedPreferences\(", "fulguris.fulgurisPrefs(", s)
    # preference screens that do not name a file of their own use Fulguris' file instead of <package>_preferences
    s2, j = re.subn(r"(?m)^([ \t]*)((?:setPreferencesFromResource|addPreferencesFromResource)\()",
                    r"\1fulguris.useFulgurisPrefs(this)\n\1\2", s2)
    for name in ("developer_settings", "ad_block_settings", "userscripts", "settings", "browser_chooser_mru"):
        s2 = re.sub(r'(getSharedPreferences\(\s*|PREFS_NAME = )"%s"' % name, r'\1"fulguris_%s"' % name, s2)
    s2 = s2.replace('"userscript_$', '"fulguris_userscript_$')
    n_default += k
    if s2 != s:
        write(fp, s2)
if n_default < 4:
    die("preferences: only %d default-preference calls found" % n_default)
abp = os.path.join(JAVA, "jp", "hazuki", "yuzubrowser", "adblock", "repository", "abp", "AbpDao.kt")
s = read(abp)
if s.count('"ad_block_settings"') != 1:
    die("AbpDao: preference name not found")
write(abp, s.replace('"ad_block_settings"', '"fulguris_ad_block_settings"'))
print("  patched: preference files are Fulguris' own")
for rel, name in (("database/history/HistoryDatabase.kt", "historyManager"), ("database/downloads/DownloadsDatabase.kt", "downloadManager"),
                  ("database/adblock/UserRulesDatabase.kt", "rulesDatabase"), ("database/bookmark/BookmarkDatabase.kt", "bookmarkManager")):
    patch(rel, 'DATABASE_NAME = "%s"' % name, 'DATABASE_NAME = "fulguris_%s"' % name, "database name " + name)
patch("utils/IntentUtils.kt", 'BuildConfig.APPLICATION_ID + ".fileprovider"', 'BuildConfig.APPLICATION_ID + ".fulguris.fileprovider"',
      "IntentUtils: own FileProvider")
patch("utils/Utils.java", 'getPackageName() + ".provider"', 'getPackageName() + ".fulguris.fileprovider"', "Utils: own FileProvider")
patch("utils/Utils.java", "    public static void trimCache(@NonNull Context context) {\n",
      "    public static void trimCache(@NonNull Context context) {\n"
      "        if (BuildConfig.APPLICATION_ID != null) return; // Win11: the cache folder is shared with the whole app\n",
      "Utils: keep the shared cache folder")
if "import fulguris.BuildConfig;" not in read(os.path.join(PKG, "utils", "Utils.java")):
    patch("utils/Utils.java", "package fulguris.utils;\n", "package fulguris.utils;\n\nimport fulguris.BuildConfig;\n", "Utils: import BuildConfig")
patch("utils/WebUtils.kt", "            val dir = context.cacheDir\n            deleteDir(dir)\n",
      "            // Win11: the cache folder is shared with the whole app; WebView.clearCache() above clears Fulguris' own web cache\n",
      "WebUtils: keep the shared cache folder")

# ---------------------------------------------------------------- 4. mezzanine
os.makedirs(EXTRA, exist_ok=True)
readers = {}
for fp in sources(PKG, ext=(".kt",)):
    s = read(fp)
    m = re.search(r'@FileStream\("([^"]+)"\)\s*interface (\w+)\s*\{\s*fun (\w+)\(\): String', s)
    if not m:
        continue
    src, iface, fun = m.groups()
    shutil.copy(os.path.join(UP, "app", src), os.path.join(EXTRA, os.path.basename(src)))
    readers[iface] = (fun, os.path.basename(src))
    write(fp, s.replace('@FileStream("%s")' % src, "").replace("import com.anthonycr.mezzanine.FileStream", ""))
if len(readers) != 11:
    die("mezzanine: %d @FileStream interfaces found (expected 11)" % len(readers))
mod = os.path.join(PKG, "di", "AppModule.kt")
s = read(mod).replace("import com.anthonycr.mezzanine.mezzanine\n", "")
for iface, (fun, name) in readers.items():
    s, k = re.subn(r"mezzanine<%s>\(\)" % iface,
                   'object : %s { override fun %s(): String = fulguris.bundledFile("%s") }' % (iface, fun, name), s)
    if k != 1:
        die("mezzanine: %s is not provided exactly once" % iface)
write(mod, s)
print("  patched: mezzanine -> %d Java resources" % len(readers))

# ---------------------------------------------------------------- 5. OkHttp
old_ps = os.path.join(JAVA, "okhttp3", "internal", "publicsuffix", "PublicSuffix.kt")
s = read(old_ps).replace("\r\n", "\n")
for old, new in (
        ("package okhttp3.internal.publicsuffix\n", "package fulguris.publicsuffix\n"),
        ("import okhttp3.internal.and\n", ""),
        ("import okhttp3.internal.platform.Platform\n", ""),
        ('Platform.get().log("Failed to read public suffix list", Platform.WARN, e)',
         'timber.log.Timber.w(e, "Failed to read public suffix list")'),
        ('"/okhttp3/internal/publicsuffix/publicsuffixes.gz"', '"/fulguris_files/publicsuffixes.gz"'),
        ("        private val WILDCARD_LABEL",
         "        private infix fun Byte.and(mask: Int): Int = toInt() and mask\n\n        private val WILDCARD_LABEL")):
    if s.count(old) != 1:
        die("PublicSuffix: anchor not found: " + old.strip())
    s = s.replace(old, new)
for ch in ("*", "\\n", "."):
    s = s.replace("'%s'.toByte()" % ch, "'%s'.code.toByte()" % ch).replace("'%s'.toInt()" % ch, "'%s'.code" % ch)
if re.search(r"'\.to(Byte|Int)\(\)", s):
    die("PublicSuffix: a deprecated Char conversion is left")
write(os.path.join(PKG, "publicsuffix", "PublicSuffix.kt"), s)
shutil.rmtree(os.path.join(JAVA, "okhttp3"))
for fp in sources(JAVA):
    s = read(fp)
    if "okhttp3.internal.publicsuffix.PublicSuffix\n" in s.replace("\r\n", "\n"):
        write(fp, re.sub(r"okhttp3\.internal\.publicsuffix\.PublicSuffix\b(?!Database)", "fulguris.publicsuffix.PublicSuffix", s))
patch("settings/preferences/DomainPreferences.kt", "tpd = PublicSuffixDatabase.get()", "tpd = fulguris.publicsuffix.PublicSuffix.get()",
      "DomainPreferences: bundled public suffix list")
p = os.path.join(PKG, "settings", "preferences", "DomainPreferences.kt")
write(p, re.sub(r"(?m)^import okhttp3\.internal\.publicsuffix\.PublicSuffixDatabase\r?\n", "", read(p)))
patch("adblock/AbpBlockerManager.kt", "import okhttp3.internal.toHeaderList\n", "", "AbpBlockerManager: no toHeaderList import")
patch("adblock/AbpBlockerManager.kt",
      "        toHeaderList().forEach {\n            map[it.name.utf8()] = it.value.utf8()\n        }\n",
      "        forEach { (name, value) ->\n            map[name] = value\n        }\n", "AbpBlockerManager: public Headers API")

# ---------------------------------------------------------------- 6. LocaleList (same rules as upstream's generateLocaleList task)
langs = []
for d in os.listdir(RES):
    if d.startswith("values-") and os.path.isfile(os.path.join(RES, d, "strings.xml")):
        n = d[len("values-"):]
        if len(n) > 3 and "-r" in n:
            i = n.index("-r") + 1
            n = n[:i] + n[i + 1:]
        langs.append(n)
langs = sorted(langs + ["en-US"])
write(os.path.join(PKG, "locale", "LocaleList.java"),
      "package fulguris.locale;\n\nimport java.util.Arrays;\nimport java.util.Collections;\nimport java.util.List;\n\n"
      "public class LocaleList {\n    public static final List<String> BUNDLED_LOCALES = Collections.unmodifiableList(Arrays.asList(new String[] { "
      + ", ".join('"%s"' % x for x in langs) + " }));\n}\n")
print("  generated: LocaleList (%d locales)" % len(langs))

# ---------------------------------------------------------------- 7. jsoup 1.17.2 nullness (release build #23)
J = "html/jsoup/JsoupExtensions.kt"
patch(J, "getElementsByTag(tag).first().also(build)", "getElementsByTag(tag).first()!!.also(build)", "jsoup: Element.tag")
patch(J, "return getElementById(string).also(build)", "return getElementById(string)!!.also(build)", "jsoup: Element.id with build")
patch(J, "return getElementById(string)\n", "return getElementById(string)!!\n", "jsoup: Element.id")
patch("bookmark/NetscapeBookmarkFormatImporter.kt", "immediateChild.nextElementSibling()\n", "immediateChild.nextElementSibling()!!\n",
      "jsoup: bookmark importer sibling")
# inside upstream's try block: a null page ends in the same error message as before
patch("activity/ReadingActivity.kt", "val doc = Jsoup.parse(html)\n", "val doc = Jsoup.parse(html!!)\n", "jsoup: ReadingActivity")

# ---------------------------------------------------------------- 8. resource name clashes
# attr / styleable / id stay: equal attr declarations of two libraries are merged by the resource merger.
REF_TYPE = {"string": "string", "color": "color", "dimen": "dimen", "bool": "bool", "integer": "integer",
            "string-array": "array", "integer-array": "array", "array": "array", "plurals": "plurals", "style": "style"}


def resources(resdir):
    out = {}
    if not os.path.isdir(resdir):
        return out
    for d in os.listdir(resdir):
        p = os.path.join(resdir, d)
        if not os.path.isdir(p):
            continue
        t = d.split("-")[0]
        for f in os.listdir(p):
            if t != "values":
                out[(t, f.split(".")[0])] = 1
            elif f.endswith(".xml"):
                for c in ET.parse(os.path.join(p, f)).getroot():
                    tag = c.get("type") if c.tag == "item" else c.tag
                    if c.get("name") and tag in REF_TYPE:
                        out[(REF_TYPE[tag], c.get("name"))] = 1
                    if c.tag == "declare-styleable":
                        for a in c:
                            if a.get("format"):
                                out[("attr", a.get("name"), a.get("format"))] = 1
                    if c.tag == "attr" and c.get("format"):
                        out[("attr", c.get("name"), c.get("format"))] = 1
    return out


MINE = [RES, os.path.join(PREF, "res")]
INTRO_RES = os.path.join(UP, "subs", "AppIntro", "appintro", "src", "main", "res")
other_dirs = [os.path.join(ROOT, m, "src", "main", "res") for m in sorted(os.listdir(ROOT)) if not m.startswith("fulguris")]
for extra in ("amaze", "storagestudio", "openmanager"):
    d = os.path.join(ROOT, extra, "upstream", "app", "src", "main", "res")
    if not os.path.isdir(d):
        die("%s is missing, run %s/tools/fetch-upstream.sh first" % (d, extra))
    other_dirs.append(d)
others = {}
for d in other_dirs:
    others.update(resources(d))
mine = {}
for d in MINE:
    mine.update(resources(d))
if set(resources(INTRO_RES)) & set(k for k in others if len(k) == 2):
    die("AppIntro resources now clash with another module")
other_attr = {k[1]: k[2] for k in others if len(k) == 3}
for k in mine:
    if len(k) == 3 and other_attr.get(k[1], k[2]) != k[2]:
        die("attr/%s has another format in another module" % k[1])

renames = {}
for key in sorted(k for k in mine if len(k) == 2 and k in others):
    t, n = key
    if t == "id":
        continue
    if t == "style":
        die("style/%s clashes with another module and cannot be renamed automatically" % n)
    renames[key] = PREFIX + n
print("  resource clashes renamed: %s" % ", ".join("%s/%s" % c for c in sorted(renames)))

for res in MINE:
    for d in os.listdir(res):
        p = os.path.join(res, d)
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

code_ref = re.compile(r"(?<![\w.])((?:fulguris\.|x\.)?)R\.(\w+)\.(\w+)")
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
for fp in sources(JAVA, os.path.join(PREF, "kotlin"), *MINE, ext=(".java", ".kt", ".xml")):
    s = orig = read(fp)
    if fp.endswith(".xml"):
        s = xml_ref.sub(fix_xml, s)
    else:
        s = code_ref.sub(fix_code, s)
        for old, new in bindings.items():
            s = re.sub(r"\b%s\b" % old, new, s)
    if s != orig:
        write(fp, s)
        changed += 1
print("  references updated in %d files" % changed)

# the module's hand-written manifest must not point at a renamed or missing resource
manifest = re.sub(r"<!--.*?-->", "", read(os.path.join(HERE, "src", "main", "AndroidManifest.xml")), flags=re.S)
final = {}
for d in MINE:
    final.update(resources(d))
for m in xml_ref.finditer(manifest):
    if (m.group(1), m.group(2)) not in final:
        die("src/main/AndroidManifest.xml uses @%s/%s, which does not exist (renamed to %s%s?)" % (m.group(1), m.group(2), PREFIX, m.group(2)))
os.remove(os.path.join(MAIN, "AndroidManifest.xml"))   # upstream's app manifest is not used
print("prepare-upstream: done")
