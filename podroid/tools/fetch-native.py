#!/usr/bin/env python3
"""
Takes the prebuilt VM files out of the official Podroid release APK (https://github.com/ExTV/Podroid/releases, tag given as argument 1).
Upstream builds them with Docker (kernel, initrd, Alpine rootfs, QEMU, UML, bridge, launcher), which a Gradle build cannot do; the release APK is
the project's own build of exactly these files.

  <dest>/jniLibs/arm64-v8a/lib{podroid-*,qemu-*,slirp,uml*}.so      (native libs: QEMU is run as a file, so :app packages them extracted)
  <dest>/assets/podroid/{vmlinuz-virt,initrd.img,alpine-rootfs.squashfs}

The terminal library (built as libpodroidtermux.so) is not taken: :podroid-terminal-emulator builds it from source. Own copy of the APK: PODROID_APK=/path/file.apk (no download).
"""
import os
import re
import shutil
import subprocess
import sys
import zipfile

TAG, DEST = sys.argv[1], os.path.abspath(sys.argv[2])
URL = "https://github.com/ExTV/Podroid/releases/download/%s/Podroid-%s-release.apk" % (TAG, TAG)
ASSETS = ("vmlinuz-virt", "initrd.img", "alpine-rootfs.squashfs")
LIBS = re.compile(r"^lib/arm64-v8a/lib(podroid-[\w-]+|qemu-[\w-]+|slirp|uml[\w-]*)\.so$")


def die(msg):
    sys.exit("fetch-native: " + msg)


apk = os.environ.get("PODROID_APK", "").strip()
tmp = None
if not apk:
    tmp = os.path.join(DEST, ".release.apk")
    print("  downloading %s (about 325 MB) ..." % URL)
    r = subprocess.run(["curl", "-fL", "--retry", "5", "--retry-delay", "5", "--retry-connrefused", "-sS", "-o", tmp, URL])
    if r.returncode != 0:
        die("download failed (curl exit %d): %s" % (r.returncode, URL))
    apk = tmp
elif not os.path.isfile(apk):
    die("PODROID_APK is not a file: " + apk)

libs_dir = os.path.join(DEST, "jniLibs", "arm64-v8a")
asset_dir = os.path.join(DEST, "assets", "podroid")
os.makedirs(libs_dir, exist_ok=True)
os.makedirs(asset_dir, exist_ok=True)

found_libs, found_assets = [], []
with zipfile.ZipFile(apk) as z:
    for info in z.infolist():
        name = info.filename
        if LIBS.match(name):
            target = os.path.join(libs_dir, os.path.basename(name))
            found_libs.append(os.path.basename(name))
        elif name.startswith("assets/") and name[len("assets/"):] in ASSETS:
            target = os.path.join(asset_dir, name[len("assets/"):])
            found_assets.append(name[len("assets/"):])
        else:
            continue
        with z.open(info) as src, open(target, "wb") as out:
            shutil.copyfileobj(src, out, 1 << 20)

if tmp:
    os.remove(tmp)
missing = [a for a in ASSETS if a not in found_assets]
if missing:
    die("not found in the release APK: " + ", ".join(missing))
if not any(l.startswith("libqemu-") for l in found_libs):
    die("libqemu-system-aarch64.so not found in the release APK")
print("  native libs: " + ", ".join(sorted(found_libs)))
print("  assets: " + ", ".join(sorted(found_assets)))
