#!/usr/bin/env python3
"""Patches the fetched QuickBall sources so they build as the :quickball library inside the app."""
import re
import shutil
import sys
from pathlib import Path
import xml.etree.ElementTree as ET

SRC = Path(sys.argv[1]) / "app" / "src"
MAIN = SRC / "main"
RES = MAIN / "res"
CODE = MAIN / "java/io/github/chayanforyou/quickball"
PREFIX = "qb_"

# 1. drop what belongs to a standalone app: launcher icons, backup rules, locale config, manifest
for d in RES.glob("mipmap*"):
    shutil.rmtree(d)
for name in ("backup_rules.xml", "data_extraction_rules.xml", "locales_config.xml"):
    (RES / "xml" / name).unlink(missing_ok=True)
(MAIN / "AndroidManifest.xml").unlink()


def patch(rel, old, new):
    """Exact replacement; stops the build if upstream no longer matches."""
    path = CODE / rel
    text = path.read_text(encoding="utf-8")
    if old not in text:
        sys.exit(f"QuickBall patch failed: {rel}: text not found: {old[:60]!r}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


# 2. the language choice must stay inside QuickBall: LocaleManager would change the whole host app
patch("utils/LanguageUtils.kt", "if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {\n            context.getSystemService",
      "if (false && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {\n            context.getSystemService")
patch("utils/LanguageUtils.kt", "if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {\n            val tag",
      "if (false && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {\n            val tag")

# 3. the package is shared with the host: only QuickBall's own accessibility service counts
patch("utils/PermissionUtils.kt", "it.resolveInfo.serviceInfo.packageName == context.packageName",
      "it.resolveInfo.serviceInfo.packageName == context.packageName && it.resolveInfo.serviceInfo.name == QuickBallService::class.java.name")

# 4. ignore the host's overlay windows (as upstream ignores its own), but not its real screens
patch("core/QuickBallService.kt", "if (!shouldHandlePackage(packageName)) {",
      'if (!shouldHandlePackage(packageName) ||\n            (packageName == this.packageName && event.className?.toString()?.endsWith("Activity") != true)\n        ) {')

# 5. no rating prompt: its Play Store link would point to the host app
patch("utils/AppRater.kt", "if (prefs.getBoolean(DONT_SHOW_AGAIN, false)) {", "if (true) {")

# 6. prefix every resource with qb_ so nothing clashes with the other modules
names = {}
for f in RES.rglob("*"):
    if not f.is_file():
        continue
    folder = f.parent.name.split("-")[0]
    if folder == "values":
        for el in ET.parse(f).getroot():
            kind = el.get("type") if el.tag == "item" else el.tag.replace("string-array", "array").replace("integer-array", "array")
            if el.get("name"):
                names.setdefault(kind, set()).add(el.get("name"))
    else:
        names.setdefault(folder, set()).add(f.stem)


def ref_sub(m):
    return m[1] + PREFIX + m[3] if m[3] in names.get(m[2], ()) else m[0]


for f in SRC.rglob("*.kt"):
    text = f.read_text(encoding="utf-8")
    f.write_text(re.sub(r"(\bR\.(\w+)\.)(\w+)", ref_sub, text), encoding="utf-8")

for f in list(RES.rglob("*.xml")):
    text = f.read_text(encoding="utf-8")
    text = re.sub(r"(@(\w+)/)(\w+)", ref_sub, text)
    if f.parent.name.startswith("values"):
        text = re.sub(r'(<(?:string|color|style|dimen|bool|integer|plurals|string-array|integer-array|item)\b[^>]*?\sname=")([^"]+)"',
                      lambda m: m[1] + PREFIX + m[2] + '"' if any(m[2] in v for v in names.values()) else m[0], text)
    f.write_text(text, encoding="utf-8")

for f in list(RES.rglob("*")):
    if f.is_file() and not f.parent.name.startswith("values"):
        f.rename(f.with_name(PREFIX + f.name))

print(f"QuickBall: {sum(map(len, names.values()))} resources prefixed with {PREFIX}")
