#!/usr/bin/env python3
"""prepare-upstream.py SOURCE APK DEST: lay out AOSP Pocket for the :aosppocket module.

java/     manager Java sources (same set as the release's classes.dex)
jniLibs/  arm64 libraries of the release APK; libproot.so becomes libpocketproot.so (:ananbox also builds a libproot.so)
assets/   assets of the release APK + pocket-helper.dex (its classes.dex, copied into the guest for clipboard transfer)
"""
import shutil, sys, zipfile
from pathlib import Path

src, apk, dest = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
java = dest / "java"

for root in ("runtime/app/src", "runtime/storage/src"):
    shutil.copytree(src / root, java, dirs_exist_ok=True,
                    ignore=shutil.ignore_patterns("*.xml", "*.c", "*.cpp", "*.h"))
battery = java / "dev/kreijstal/aosppocket/runtime/BootBattery.java"
shutil.copy(src / "runtime/direct/BootBattery.java", battery)

with zipfile.ZipFile(apk) as z:
    for name in z.namelist():
        if name.startswith("lib/arm64-v8a/"):
            lib = name.rsplit("/", 1)[1]
            if lib == "libproot.so":
                lib = "libpocketproot.so"
            out = dest / "jniLibs/arm64-v8a" / lib
        elif name.startswith("assets/") and ".." not in name and not name.endswith("/"):
            out = dest / name
        elif name == "classes.dex":
            out = dest / "assets/pocket-helper.dex"
        else:
            continue
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_bytes(z.read(name))

shutil.copy(src / "LICENSE", dest / "LICENSE")


def patch(file, old, new, count):
    path = java / "dev/kreijstal/aosppocket/runtime" / file
    text = path.read_text(encoding="utf-8")
    found = text.count(old)
    if found != count:
        sys.exit(f"AOSP Pocket: {file}: expected {count} x {old!r}, found {found}")
    path.write_text(text.replace(old, new), encoding="utf-8")


patch("GuestService.java", '"/libproot.so"', '"/libpocketproot.so"', 2)
# The host app is multidex: its classes.dex is not Pocket's. Use the dex shipped as an asset.
patch("GuestTransfer.java", 'ZipEntry dex = apk.getEntry("classes.dex");', 'ZipEntry dex = apk.getEntry("assets/pocket-helper.dex");', 1)
