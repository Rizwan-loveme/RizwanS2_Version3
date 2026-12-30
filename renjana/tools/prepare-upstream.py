#!/usr/bin/env python3
"""Patches renjana/upstream/ so it builds as the :renjana library inside the launcher (see ../NOTICE-Renjana.md)."""
import os, re, sys
main = os.path.join(sys.argv[1], "app", "src", "main")
code, res = os.path.join(main, "java"), os.path.join(main, "res")
PKG = os.path.join(code, "com", "fesu", "renjana")

def read(p): return open(p, encoding="utf-8").read()
def write(p, t): open(p, "w", encoding="utf-8").write(t)
def patch(rel, old, new):
    p = os.path.join(PKG, rel); t = read(p)
    if old not in t: sys.exit("Renjana patch failed: %s: %r" % (rel, old))
    write(p, t.replace(old, new))

# 1. Application -> ContextWrapper around the launcher's App
A = "RenjanaApplication.kt"
patch(A, "class RenjanaApplication : Application() {", "class RenjanaApplication : android.content.ContextWrapper(null) {\n    fun attach(app: Application) = attachBaseContext(app)\n")
patch(A, "override fun onCreate() {\n        super.onCreate()", "fun onCreate() {")

# 2. the container's package is the launcher's package (which CI may rename)
for f in ("ResourcesHook", "IntentHook", "ActivityStarterHook", "CoreHooks"):
    patch("hooks/%s.kt" % f, 'private const val CONTAINER_PACKAGE = "com.fesu.renjana"',
          "private val CONTAINER_PACKAGE: String get() = com.fesu.renjana.RenjanaInit.hostPackage")

# 3. own process names (BlackBox already owns :p0...) and own FileProvider authority
patch("core/AppRuntimeRegistry.kt", '":p${', '":rjp${')
patch("core/ActivityStubManager.kt", '":p$i"', '":rjp$i"')
patch("core/CrashHandler.kt", r'Regex(":p\\d+$")', r'Regex(":rjp\\d+$")')
patch("utils/ShareUtils.kt", '.fileprovider"', '.renjana.fileprovider"')

# 3b. compileSdk 37: PackageInfo.applicationInfo and RecentTaskInfo are nullable, upstream assumes they are not
patch("core/AppManager.kt", "(it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0",
      "it.applicationInfo?.let { ai -> (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 } == true")
patch("core/AppManager.kt", "pkg.applicationInfo.loadLabel(pm)", "pkg.applicationInfo!!.loadLabel(pm)")
patch("core/AppManager.kt", "apkPath = pkg.applicationInfo.sourceDir", "apkPath = pkg.applicationInfo!!.sourceDir")
patch("core/AppRuntimeRegistry.kt", "task.taskInfo.baseIntent", "task.taskInfo?.baseIntent")
patch("core/VirtualClassLoader.kt", "val ai = pkgInfo.applicationInfo\n", "val ai = pkgInfo.applicationInfo!!\n")
patch("virtual/GuestInfoCache.kt", "val appInfo = pkgInfo.applicationInfo\n", "val appInfo = pkgInfo.applicationInfo ?: return false\n")

# 3c. stub activities and hooks must use the launcher's applicationId, not upstream's package
A = "core/ActivityStubManager.kt"
patch(A, "private val stubComponentNames = Array(TOTAL_STUBS) { i ->", "private val stubComponentNames by lazy { Array(TOTAL_STUBS) { i ->")
patch(A, 'ComponentName(STUB_PACKAGE, "$STUB_PACKAGE.core.StubActivity_$i")\n    }',
      'ComponentName(com.fesu.renjana.RenjanaInit.hostPackage, "$STUB_PACKAGE.core.StubActivity_$i")\n    } }')
patch("hooks/PineHookManager.kt", 'private const val CONTAINER_PACKAGE = "com.fesu.renjana"',
      "private val CONTAINER_PACKAGE: String get() = com.fesu.renjana.RenjanaInit.hostPackage")

# 3d. StubActivity: forward onPostCreate / onPostResume to the guest (FragmentActivity resumes its fragments there)
A = "core/StubActivity.kt"
patch(A, "    override fun onRestart() {",
      "    override fun onPostCreate(savedInstanceState: Bundle?) {\n"
      "        super.onPostCreate(savedInstanceState)\n"
      "        forwardToGuest(\"onPostCreate\", arrayOf<Class<*>>(Bundle::class.java), savedInstanceState)\n"
      "    }\n\n"
      "    override fun onPostResume() {\n"
      "        super.onPostResume()\n"
      "        forwardToGuest(\"onPostResume\", emptyArray())\n"
      "    }\n\n"
      "    private fun forwardToGuest(name: String, types: Array<Class<*>>, vararg args: Any?) {\n"
      "        val guest = guestActivity ?: return\n"
      "        try {\n"
      "            safeMethod(guest.javaClass, name, *types)?.invoke(guest, *args)\n"
      "        } catch (e: Exception) {\n"
      "            reportLaunchFailure(name, e)\n"
      "        }\n"
      "    }\n\n"
      "    /** Shows why the guest failed and puts the full stack trace on the clipboard. */\n"
      "    private fun reportLaunchFailure(step: String, error: Throwable) {\n"
      "        var root = error\n"
      "        while (true) root = root.cause ?: break\n"
      "        RenjanaLog.e(TAG, \"Guest $guestClassName failed at $step\", error)\n"
      "        try {\n"
      "            val report = step + \" | \" + guestClassName + \" | Android \" + android.os.Build.VERSION.SDK_INT + \"\\n\" +\n"
      "                android.util.Log.getStackTraceString(error)\n"
      "            val clipboard = applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager\n"
      "            clipboard.setPrimaryClip(android.content.ClipData.newPlainText(\"Renjana error\", report))\n"
      "        } catch (_: Throwable) {}\n"
      "        try {\n"
      "            android.widget.Toast.makeText(applicationContext, step + \": \" + root.javaClass.simpleName + \": \" + root.message,\n"
      "                android.widget.Toast.LENGTH_LONG).show()\n"
      "        } catch (_: Throwable) {}\n"
      "    }\n\n"
      "    override fun onRestart() {")
# 3e. launch failures were silent (black screen, then back): report them
patch(A, "        } catch (e: Exception) {\n            RenjanaLog.e(TAG, \"Failed to launch guest $guestClassName: ${e.message}\", e)\n",
      "        } catch (e: Throwable) {\n            reportLaunchFailure(\"onCreate\", e)\n")
patch(A, "RenjanaLog.w(TAG, \"Guest context injection partial failure: ${e.message}\")",
      "reportLaunchFailure(\"attach\", e)")

# 4. prefix every resource with rj_ (style names are already unique: Theme.Renjana*)
files, values = {}, set()
for d in os.listdir(res):
    for n in os.listdir(os.path.join(res, d)):
        p = os.path.join(res, d, n)
        if d.startswith("values"):
            for kind, name in re.findall(r'<(string-array|string|color|array|integer-array|dimen|bool|integer)\s+name="([^"]+)"', read(p)):
                values.add((kind.split("-")[-1] if "array" in kind else kind, name))
        else:
            files[(d.split("-")[0], n.split(".")[0])] = True
names = set(files) | values

def refs(t):
    for kind, name in sorted(names, key=lambda x: -len(x[1])):
        t = re.sub(r'(@%s/|(?<![\w.])R\.%s\.)%s(?![\w.])' % (kind, kind, re.escape(name)), r'\g<1>rj_' + name, t)
    return t

for root, _, fs in os.walk(main):
    for n in fs:
        if n.endswith((".kt", ".java", ".xml")):
            p = os.path.join(root, n); t = refs(read(p))
            if os.path.basename(root).startswith("values"):
                t = re.sub(r'(<(?:string-array|string|color|array|integer-array|dimen|bool|integer)\s+name=")', r'\1rj_', t)
            write(p, t)
for d in os.listdir(res):
    if not d.startswith("values"):
        for n in os.listdir(os.path.join(res, d)):
            os.rename(os.path.join(res, d, n), os.path.join(res, d, "rj_" + n))
print("Renjana: patched")
