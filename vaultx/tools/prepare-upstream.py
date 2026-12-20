#!/usr/bin/env python3
"""
Patches the fetched Vault X sources (vaultx/upstream/) for the Win11 :vaultx library module.
Run by tools/fetch-upstream.sh right after the fetch. Every change is listed here and in ../../NOTICE-VaultX.md (GPL-3.0 "state changes").
Each text patch asserts how often its anchor is found, so a changed upstream fails at fetch time instead of giving a half-patched build.

  1. Start-up   : the launcher's App is the Application, not VaultXApp. Every `(application as VaultXApp).sl` / `(ctx.applicationContext as VaultXApp).sl`
                  becomes `VaultXInit.sl(...)` (VaultXInit builds the ServiceLocator once and does what VaultXApp.onCreate does).
  2. Providers  : FileProvider authority `<package>.vaultx.fileprovider` (own subclass VaultXFileProvider), documents authority `<package>.vaultx.documents`,
                  because the launcher and the other built-in apps already use `<package>.fileprovider` / `<package>.documents`.
  3. Coil       : the launcher's Application is not a Coil ImageLoaderFactory, so the three thumbnail grids get Vault X's own ImageLoader (video frames).
  4. Host rules : "Decline" on the privacy screen finishes only this activity (finishAffinity would close the launcher); the Google Drive sign-in page
                  brings Vault X's MainActivity forward (the launch intent of the package is the launcher); the GitHub self-updater is switched off.
  5. Resources  : every resource name that does not already start with vx_ / marin_ gets the prefix "vx_" (app_name, ic_launcher, file_paths ...), so nothing
                  clashes with another Win11 module.
"""
import os
import re
import sys

UP = os.path.abspath(sys.argv[1])
HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))   # vaultx/
MAIN = os.path.join(UP, "app", "src", "main")
JAVA = os.path.join(MAIN, "java")
RES = os.path.join(MAIN, "res")
PKG = os.path.join(JAVA, "com", "dparadox", "vaultx")
PREFIX = "vx_"
KEEP_PREFIXES = ("vx_", "marin_")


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


def kotlin_files():
    for dp, _, fns in os.walk(JAVA):
        for fn in fns:
            if fn.endswith((".kt", ".java")):
                yield os.path.join(dp, fn)


# ---------------------------------------------------------------- 1. start-up: ServiceLocator
sl_ref = re.compile(r"\((\w+(?:\.applicationContext)?)\s+as\s+(?:com\.dparadox\.vaultx\.)?VaultXApp\)\.sl\b")
total = 0
for fp in kotlin_files():
    s = read(fp)
    s2, n = sl_ref.subn(r"com.dparadox.vaultx.VaultXInit.sl(\1)", s)
    if n:
        write(fp, s2)
        total += n
if total < 20:
    sys.exit("prepare-upstream: only %d ServiceLocator accesses found (expected 30+): did upstream change?" % total)
for fp in kotlin_files():
    if fp.endswith(os.path.join("vaultx", "VaultXApp.kt")):
        continue
    s = read(fp)
    for m in re.finditer(r"as\s+(?:com\.dparadox\.vaultx\.)?VaultXApp\b", s):
        sys.exit("prepare-upstream: %s still casts to VaultXApp" % os.path.relpath(fp, UP))
print("  patched: ServiceLocator access (%d places)" % total)

# ---------------------------------------------------------------- 2. providers
fp_total = 0
for fp in kotlin_files():
    s = read(fp)
    n = s.count('.fileprovider"')
    if n:
        write(fp, s.replace('.fileprovider"', '.vaultx.fileprovider"'))
        fp_total += n
if fp_total < 4:
    sys.exit("prepare-upstream: only %d FileProvider authorities found (expected 7)" % fp_total)
print("  patched: FileProvider authority (%d places)" % fp_total)
patch("data/files/VaultXDocumentsProvider.kt",
      'fun authority(ctx: Context) = "${ctx.packageName}.documents"',
      'fun authority(ctx: Context) = "${ctx.packageName}.vaultx.documents"',
      "documents provider authority")

# ---------------------------------------------------------------- 3. Coil image loader (video frames)
coil_total = 0
for rel in ("ui/screens/Thumbs.kt", "ui/screens/MediaScreen.kt", "ui/screens/LibraryScreen.kt"):
    p = os.path.join(PKG, rel)
    s = read(p)
    s2, n = re.subn(r"\bAsyncImage\(", "AsyncImage(\n            imageLoader = com.dparadox.vaultx.VaultXInit.imageLoader(androidx.compose.ui.platform.LocalContext.current),", s)
    if n != 1:
        sys.exit("prepare-upstream: Coil: %s has %d AsyncImage( calls (expected 1)" % (rel, n))
    write(p, s2)
    coil_total += n
print("  patched: Coil ImageLoader in %d thumbnail grids" % coil_total)

# ---------------------------------------------------------------- 4. host rules
patch("ui/MainActivity.kt", "onDecline = { finishAffinity() }", "onDecline = { finish() }", "privacy decline closes only Vault X")
patch("data/drive/DriveClient.kt",
      "runCatching { ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }",
      "runCatching { ctx.startActivity(Intent(ctx, com.dparadox.vaultx.ui.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }",
      "Drive sign-in returns to Vault X's own screen")
patch("data/UpdateChecker.kt",
      '        runCatching {\n            val req = Request.Builder().url(API)',
      '        runCatching {\n            // Win11: self-update is off (it would offer the stand-alone Vault X APK); update the launcher instead.\n'
      '            error("Updates come with the launcher app")\n            @Suppress("UNREACHABLE_CODE")\n            val req = Request.Builder().url(API)',
      "updater switched off")

# ---------------------------------------------------------------- 4b. Ktor 3 (upstream is written for Ktor 2.3.12, this module builds with Ktor 3.5.2 like :storagestudio)
# Ktor 3 changes used by the two servers: embeddedServer() no longer takes port / host together with configure (the port and host go into connector { } inside configure),
# it returns EmbeddedServer<*, *> (not ApplicationEngine), and ByteWriteChannel.writeFully(array, startIndex, endIndex) is an extension function (import needed, end index instead of length).
patch("share/ShareServer.kt", "    var server: ApplicationEngine? = null", "    var server: EmbeddedServer<*, *>? = null", "Ktor 3: LinkState.server type")
patch("share/ShareServer.kt", "    ): ApplicationEngine {", "    ): EmbeddedServer<*, *> {", "Ktor 3: ShareServer.start() return type")
patch("share/ShareServer.kt",
      'embeddedServer(CIO, port = s.port, host = "0.0.0.0", configure = { connectionIdleTimeoutSeconds = 3600 }) {',
      'embeddedServer(CIO, configure = { connector { port = s.port; host = "0.0.0.0" }; connectionIdleTimeoutSeconds = 3600 }) {',
      "Ktor 3: ShareServer embeddedServer(connector in configure)")
patch("stream/StreamServer.kt", "    private var server: ApplicationEngine? = null", "    private var server: EmbeddedServer<*, *>? = null", "Ktor 3: StreamServer.server type")
patch("stream/StreamServer.kt",
      '        server = embeddedServer(CIO, port = port, host = if (wifiOn) "0.0.0.0" else "127.0.0.1", configure = { connectionIdleTimeoutSeconds = 3600 }) {',
      '        // copied to locals first: inside connector { } the name "port" is the connector\'s own property\n'
      '        val listenPort = port\n'
      '        val listenHost = if (wifiOn) "0.0.0.0" else "127.0.0.1"\n'
      '        server = embeddedServer(CIO, configure = { connector { port = listenPort; host = listenHost }; connectionIdleTimeoutSeconds = 3600 }) {',
      "Ktor 3: StreamServer embeddedServer(connector in configure)")
patch("stream/StreamServer.kt", "import io.ktor.utils.io.ByteWriteChannel\n", "import io.ktor.utils.io.ByteWriteChannel\nimport io.ktor.utils.io.writeFully\n", "Ktor 3: writeFully import")
patch("stream/StreamServer.kt", "out.writeFully(plain, a, b - a)", "out.writeFully(plain, a, b)", "Ktor 3: writeFully(startIndex, endIndex)")

# ---------------------------------------------------------------- 5. resources: vx_ prefix
REF_TYPE = {"string": "string", "color": "color", "dimen": "dimen", "bool": "bool", "integer": "integer",
            "string-array": "array", "integer-array": "array", "array": "array", "plurals": "plurals"}


def resources(resdir):
    out = set()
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
                for m in re.finditer(r'<(string|color|dimen|bool|integer|string-array|integer-array|array|plurals|style|attr)\s+[^>]*?name="([^"]+)"[^>]*>', s):
                    tag, name = m.groups()
                    if not name.startswith("android:"):
                        out.add((REF_TYPE.get(tag, tag), name))
        else:
            for f in os.listdir(p):
                out.add((t, f.split(".")[0]))
    return out


renames = {}
for t, n in sorted(resources(RES)):
    if t in ("style", "attr", "id") or n.startswith(KEEP_PREFIXES):
        continue
    renames[(t, n)] = PREFIX + n
print("  resources renamed: %s" % (", ".join("%s/%s" % c for c in sorted(renames)) or "none"))
if ("xml", "file_paths") not in renames or ("mipmap", "ic_launcher") not in renames:
    sys.exit("prepare-upstream: expected xml/file_paths and mipmap/ic_launcher in the resources: did upstream change?")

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
            if s != orig:
                write(fp, s)
        else:
            base, dot, ext = f.partition(".")
            if (t, base) in renames:
                os.rename(fp, os.path.join(p, renames[(t, base)] + dot + ext))

code_ref = re.compile(r"(?<![\w.])((?:com\.dparadox\.vaultx\.)?)R\.(\w+)\.(\w+)")
xml_ref = re.compile(r"@(\w+)/([\w.]+)")


def fix_code(m):
    new = renames.get((m.group(2), m.group(3)))
    return "%sR.%s.%s" % (m.group(1), m.group(2), new) if new else m.group(0)


def fix_xml(m):
    new = renames.get((m.group(1), m.group(2)))
    return "@%s/%s" % (m.group(1), new) if new else m.group(0)


changed = 0
for base_dir in (JAVA, RES):
    for dp, _, fns in os.walk(base_dir):
        for fn in fns:
            if not fn.endswith((".java", ".kt", ".xml")):
                continue
            fp = os.path.join(dp, fn)
            s = orig = read(fp)
            s = xml_ref.sub(fix_xml, s) if fn.endswith(".xml") else code_ref.sub(fix_code, s)
            if s != orig:
                write(fp, s)
                changed += 1
print("  references updated in %d files" % changed)

# the module's hand-written manifest must not point at a renamed resource
manifest = read(os.path.join(HERE, "src", "main", "AndroidManifest.xml"))
for m in xml_ref.finditer(re.sub(r"<!--.*?-->", "", manifest, flags=re.S)):
    if (m.group(1), m.group(2)) in renames:
        sys.exit("prepare-upstream: src/main/AndroidManifest.xml uses @%s/%s, which is now @%s/%s%s" % (m.group(1), m.group(2), m.group(1), PREFIX, m.group(2)))
print("prepare-upstream: done")
