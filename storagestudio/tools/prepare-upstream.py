#!/usr/bin/env python3
"""Patches the fetched Storage Studio sources (storagestudio/upstream/) for the Win11 project. Run by fetch-upstream.sh right after the fetch.
Every patch must match exactly once, otherwise the script stops: a changed upstream commit is noticed at build time, not at run time.
Each patch is listed in NOTICE-StorageStudio.md (Apache-2.0 section 4(b))."""
import re
import sys
from pathlib import Path

dest = Path(sys.argv[1])

# (file, old, new)
PATCHES = [
    # :seal already owns the authority "${applicationId}.provider"; Storage Studio's FileProvider is StorageStudioFileProvider with its own authority
    ("app/src/main/kotlin/com/snatik/storage/app/util/Intents.kt",
     'FileProvider.getUriForFile(context, "${context.packageName}.provider", file)',
     'FileProvider.getUriForFile(context, "${context.packageName}.storagestudio.provider", file)'),
]

for rel, old, new in PATCHES:
    p = dest / rel
    text = p.read_text(encoding="utf-8")
    if text.count(old) != 1:
        sys.exit(f"prepare-upstream.py: patch does not match exactly once in {rel} ({text.count(old)} matches): {old[:70]}")
    p.write_text(text.replace(old, new), encoding="utf-8")
print(f"prepare-upstream.py: {len(PATCHES)} patch(es) applied")

# ---- resources: ss_ prefix on everything upstream defines (strings, plurals, bools, colors, xml files, mipmaps), like amz_ / sl_ / pp_ / tui_ in the other modules,
# so a Storage Studio resource can never override (or be overridden by) one of :app / :amaze / :seal ... with the same name (app_name, provider_paths, ic_launcher ...).
# The style Theme.Storage keeps its name (like Theme.Seal). Only names DEFINED in upstream's res are renamed; a reference to anything else is left alone.
PREFIX = "ss_"
res = dest / "app/src/main/res"
VALUE_TAGS = ("string", "plurals", "bool", "color")            # values/*.xml tag -> R.<same>.<name>
defined = {t: set() for t in VALUE_TAGS + ("xml", "mipmap")}
tag_re = re.compile(r'(<(?P<tag>string|plurals|bool|color)\s+[^>]*?\bname=")(?P<name>[^"]+)(")')

for f in sorted(res.glob("values*/*.xml")):
    for m in tag_re.finditer(f.read_text(encoding="utf-8")):
        defined[m.group("tag")].add(m.group("name"))
for kind in ("xml", "mipmap"):
    for f in sorted(res.glob(kind + "*/*")):
        if f.is_file():
            defined[kind].add(f.stem)

# 1. definitions in values*/
n_def = 0
for f in sorted(res.glob("values*/*.xml")):
    text = f.read_text(encoding="utf-8")
    new, k = tag_re.subn(lambda m: m.group(1) + PREFIX + m.group("name") + m.group(4), text)
    if k:
        f.write_text(new, encoding="utf-8"); n_def += k
# 2. file names in xml/ and mipmap*/ (the extension and any ".9" part are kept)
n_files = 0
for kind in ("xml", "mipmap"):
    for f in sorted(res.glob(kind + "*/*")):
        if f.is_file() and not f.name.startswith(PREFIX):
            f.rename(f.with_name(PREFIX + f.name)); n_files += 1
# 3. references from other resource files (@string/x, @color/x, @mipmap/x, @xml/x)
ref_res = re.compile(r"@(string|plurals|bool|color|mipmap|xml)/([\w.]+)")
def fix_res(m):
    return f"@{m.group(1)}/{PREFIX}{m.group(2)}" if m.group(2) in defined[m.group(1)] else m.group(0)
n_xml = 0
for f in sorted(res.rglob("*.xml")):
    text = f.read_text(encoding="utf-8")
    new = ref_res.sub(fix_res, text)
    if new != text:
        f.write_text(new, encoding="utf-8"); n_xml += 1
# 4. references from Kotlin: R.string.x, com.snatik.storage.app.R.string.x ... (android.R.* is the system's and is never touched)
ref_kt = re.compile(r"(?<!android\.)\bR\.(string|plurals|bool|color|mipmap|xml)\.(\w+)")
def fix_kt(m):
    return f"R.{m.group(1)}.{PREFIX}{m.group(2)}" if m.group(2) in defined[m.group(1)] else m.group(0)
n_kt = n_refs = 0
for src in sorted(dest.glob("**/src/main/kotlin")):
    for f in sorted(src.rglob("*.kt")):
        text = f.read_text(encoding="utf-8")
        new, k = ref_kt.subn(fix_kt, text)
        if new != text:
            f.write_text(new, encoding="utf-8"); n_kt += 1
            n_refs += sum(1 for m in ref_kt.finditer(text) if m.group(2) in defined[m.group(1)])
if not n_def or not n_refs:
    sys.exit("prepare-upstream.py: resource renaming found nothing to rename (layout of upstream changed?)")
print(f"prepare-upstream.py: resources prefixed {PREFIX}: {n_def} values, {n_files} files, {n_xml} xml files, {n_refs} Kotlin references in {n_kt} files")
