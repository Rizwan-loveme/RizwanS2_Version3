#!/usr/bin/env python3
"""
Builds clonelib/src/main/AndroidManifest.xml from the apktool manifest of the clone app.

  python3 tools/make_clone_manifest.py \
      clonelib-repo/clonelib/decompiled/AndroidManifest.xml \
      clonelib/src/main/AndroidManifest.xml

What it changes (and prints, so nothing is hidden):
  1. <application ...> attributes are dropped: the HOST app keeps its own Application class, icon, label, theme.
  2. All <activity-alias> (the 10 disguise launcher icons) are removed.
  3. <intent-filter> is removed from every <activity>: no second launcher icon, no deep links hijacked from the host.
  4. <receiver> with system-broadcast filters (boot, package, user-present ...) and system-bound <service> (BIND_* permission + filter) are removed.
  5. Ad / analytics init providers are removed: they start in the HOST process at app start and would crash it (no Application class of the clone runs).
  6. Authorities / custom permissions that start with the old package are rewritten to ${applicationId}.<rest>
     (the original had applicationId == package, so the literal text was a resolved ${applicationId}).
  7. <uses-feature> becomes android:required="false" so the host is installable on every phone it is installable on today.
"""
import sys, re
import xml.etree.ElementTree as ET

A = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", A)
ET.register_namespace("tools", "http://schemas.android.com/tools")
q = lambda n: "{%s}%s" % (A, n)

src, dst = sys.argv[1], sys.argv[2]
tree = ET.parse(src)
root = tree.getroot()
OLD_PKG = root.get("package") or "com.pengyou.cloneapp"

for k in ("package", "platformBuildVersionCode", "platformBuildVersionName",
          q("compileSdkVersion"), q("compileSdkVersionCodename")):
    root.attrib.pop(k, None)

removed = []
def note(kind, el, why):
    removed.append("%-10s %-70s %s" % (kind, (el.get(q("name")) or el.get(q("authorities")) or "")[:70], why))

SYSTEM_ACTION = re.compile(r"^android\.(intent\.action\.(BOOT_COMPLETED|QUICKBOOT_POWERON|LOCKED_BOOT_COMPLETED|PACKAGE_\w+|MY_PACKAGE_\w+|USER_PRESENT|"
                           r"SCREEN_\w+|TIME_\w+|DATE_CHANGED|TIMEZONE_CHANGED|BATTERY_\w+|POWER_\w+|HEADSET_PLUG|DEVICE_STORAGE_\w+|MEDIA_\w+|UID_REMOVED|NEW_OUTGOING_CALL)|"
                           r"net\.conn\.CONNECTIVITY_CHANGE|net\.wifi\.\w+|provider\.Telephony\.\w+|bluetooth\.\w+)$")
INIT_PROVIDER = re.compile(r"(initprovider|androidx-startup|vungle-provider|IronsourceLifecycleProvider|LevelPlayActivityLifecycleProvider|mbcomponentlifcycleprovider)", re.I)

def actions(el):
    return [a.get(q("name")) for f in el.findall("intent-filter") for a in f.findall("action")]

def rewrite(v):
    if v and v.startswith(OLD_PKG + "."):
        return "${applicationId}." + v[len(OLD_PKG) + 1:]
    return v

# ---- top level
for el in list(root):
    if el.tag == "permission":
        el.set(q("name"), rewrite(el.get(q("name"))))
    elif el.tag == "uses-permission":
        el.set(q("name"), rewrite(el.get(q("name"))))
    elif el.tag == "uses-feature":
        el.set(q("required"), "false")

app = root.find("application")
if app is not None:
    app.attrib.clear()
    for el in list(app):
        t = el.tag
        if t == "activity-alias":
            app.remove(el); note("alias", el, "disguise launcher alias"); continue
        if t == "activity":
            fl = el.findall("intent-filter")
            if fl:
                for f in fl: el.remove(f)
                if any("LAUNCHER" in ET.tostring(f, encoding="unicode") for f in fl):
                    note("filter", el, "launcher filter removed")
            continue
        if t == "receiver":
            if any(SYSTEM_ACTION.match(a or "") for a in actions(el)):
                app.remove(el); note("receiver", el, "system broadcast receiver"); continue
        if t == "service":
            perm = el.get(q("permission")) or ""
            if perm.startswith("android.permission.BIND_") and el.findall("intent-filter"):
                app.remove(el); note("service", el, "system-bound service (%s)" % perm.split(".")[-1]); continue
        if t == "provider":
            auth = el.get(q("authorities")) or ""
            if INIT_PROVIDER.search(auth) or INIT_PROVIDER.search(el.get(q("name")) or ""):
                app.remove(el); note("provider", el, "init provider (runs in host process at start)"); continue
            el.set(q("authorities"), ";".join(rewrite(a) for a in auth.split(";")))

ET.indent(tree, space="    ")
tree.write(dst, encoding="utf-8", xml_declaration=True)
print("written:", dst)
print("removed %d components:" % len(removed))
for r in removed: print("  " + r)
