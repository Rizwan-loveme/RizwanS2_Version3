#!/usr/bin/env python3
"""
Patches the fetched Candy Browser sources (candy/upstream/) so that its :app becomes the Android library :candy (an AAR) inside the Win11 project.
Run by tools/fetch-upstream.sh right after the fetch. Every change is listed here and in ../../NOTICE-Candy.md ("state changes").
Each text patch asserts how often its anchor is found, so a changed upstream fails at fetch time instead of giving a half-patched build.

  1. Manifest    : the <application> tag is emptied (name / icon / label / theme / allowBackup / networkSecurityConfig ... would clash with the host app's
                   own values when the manifests are merged); the host's Application is used. The theme goes on every activity instead.
                   Build-variant placeholders (${appLabel}, ${performanceDiagnosticsEnabled}) get the values of the library build. ${applicationId} stays:
                   it is filled in by the host app (permissions, authorities, task affinities).
  2. Launcher    : the default launcher alias (.LauncherIconClassic) is disabled, so the host app does not get a second launcher icon. The other aliases
                   were already disabled upstream. Start Candy with an explicit intent for dev.sk2andy.materialbrowser.MainActivity.
  3. Application : upstream's CandyApplication is not used. Its onCreate work and its shared WebContentSafeAreaSession live in CandyHost
                   (candy/src/main/kotlin/.../CandyHost.kt), which the host Application calls in every process. BrowserController reads the session from there.
"""
import os
import re
import sys

UP = os.path.abspath(sys.argv[1])
MAIN = os.path.join(UP, "app", "src", "main")
JAVA = os.path.join(MAIN, "java", "dev", "sk2andy", "materialbrowser")
MANIFEST = os.path.join(MAIN, "AndroidManifest.xml")


def die(msg):
    sys.exit("prepare-upstream: " + msg)


def read(p):
    with open(p, encoding="utf-8-sig") as f:
        return f.read().replace("\r\n", "\n")


def write(p, s):
    with open(p, "w", encoding="utf-8", newline="") as f:
        f.write(s)


def once(s, old, new, what, count=1):
    n = s.count(old)
    if n != count:
        die("%s: anchor found %d times (expected %d)" % (what, n, count))
    print("  patched: " + what)
    return s.replace(old, new)


# ---------------------------------------------------------------- 1 + 2: manifest
m = read(MANIFEST)
if m.count("<application") != 1:
    die("manifest: expected exactly one <application> tag")
tag = re.search(r"<application\b[^>]*>", m)
if not tag or tag.group(0).endswith("/>"):
    die("manifest: <application> tag not found in the expected form")
m = m.replace(tag.group(0), "<application>", 1)
print("  patched: <application> attributes removed")

# theme on every <activity> that has none (the application theme is gone)
THEME = 'android:theme="@style/Theme.MaterialBrowser"'
themed = 0


def add_theme(match):
    global themed
    head, attrs, end = match.group(1), match.group(2), match.group(3)
    if "android:theme" in attrs:
        return match.group(0)
    themed += 1
    return head + "\n            " + THEME + attrs + end


m = re.sub(r"(<activity)(\s[^>]*?)(/?>)", add_theme, m)
if themed == 0:
    die("manifest: no <activity> without a theme found (expected the upstream activities)")
print("  patched: theme added to %d activities" % themed)

m = once(m, "${appLabel}", "@string/app_name", "${appLabel} -> @string/app_name", count=m.count("${appLabel}"))
m = once(m, '<profileable android:shell="${performanceDiagnosticsEnabled}" />', '<profileable android:shell="false" />', "profileable shell=false")
m = once(m, 'android:enabled="${performanceDiagnosticsEnabled}"', 'android:enabled="false"', "performance provider disabled")
left = sorted(set(re.findall(r"\$\{(?!applicationId\})[^}]*\}", m)))
if left:
    die("manifest: unresolved placeholders left: %s" % ", ".join(left))

alias = re.compile(r'(<activity-alias\s+android:name="\.LauncherIconClassic"\s+android:targetActivity="\.MainActivity"\s+android:enabled=")true(")')
if len(alias.findall(m)) != 1:
    die("manifest: .LauncherIconClassic alias not found in the expected form")
m = alias.sub(r"\1false\2", m)
print("  patched: .LauncherIconClassic disabled")
write(MANIFEST, m)

# ---------------------------------------------------------------- 3: Application -> CandyHost
bc = os.path.join(JAVA, "browser", "BrowserController.kt")
s = read(bc)
s = once(s, "import dev.sk2andy.materialbrowser.CandyApplication\n", "import dev.sk2andy.materialbrowser.CandyHost\n", "BrowserController import")
s = once(s, "(activity.application as CandyApplication).webContentSafeAreaSession", "CandyHost.webContentSafeAreaSession", "BrowserController session")
write(bc, s)

if not os.path.isfile(os.path.join(JAVA, "CandyApplication.kt")):
    die("CandyApplication.kt not found: upstream layout changed, check CandyHost.kt against it")
print("prepare-upstream: done")
