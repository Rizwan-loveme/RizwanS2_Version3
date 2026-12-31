#!/usr/bin/env python3
"""Patches the fetched Ananbox sources for use as the :ananbox library. Fails loudly if an anchor is missing."""
import pathlib
import sys

root = pathlib.Path(sys.argv[1]) / "app/src/main"
java = root / "java/com/github/ananbox"


def edit(path, pairs):
    text = path.read_text(encoding="utf-8")
    for old, new in pairs:
        if old not in text:
            sys.exit(f"prepare-upstream: anchor not found in {path.name}: {old!r}")
        text = text.replace(old, new)
    path.write_text(text, encoding="utf-8")


# --- replaced by this project's own files in ../src/main/java (bundled ROM, package name taken from the host at run time) ---
for name in ("MainActivity.kt", "ParcelConstructor.kt"):
    (java / name).unlink()

# --- native: the start command holds the data path twice; a long host package name overflows 255 bytes ---
edit(root / "cpp/libanbox.cpp", [
    ("static char path[255];", "static char path[1024];"),
    ("char cmd[255];", "char cmd[4096];"),
    ('sprintf(cmd, "sh %s/rootfs/run.sh %s %s", path, path, proot);',
     'snprintf(cmd, sizeof(cmd), "sh %s/rootfs/run.sh %s %s", path, path, proot);'),
])

# --- Settings screen ---
edit(java / "SettingsActivity.kt", [
    ("R.xml.preferences", "R.xml.an_preferences"),
    ("R.string.settings_shutdown_key", "R.string.an_settings_shutdown_key"),
    ("R.layout.activity_settings", "R.layout.an_activity_settings"),
    ("R.string.title_settings", "R.string.an_title_settings"),
    ("R.id.settings", "R.id.an_settings"),
])

# --- Documents provider: real data folder, no access outside it ---
edit(java / "StorageProvider.kt", [
    ('private val BASE_DIR: File = File("/data/data/com.github.ananbox/files/rootfs/storage/emulated/0")',
     'private val BASE_DIR: File by lazy { File(AnanboxInit.dataDir(context!!), "rootfs/storage/emulated/0") }'),
    ("R.string.app_name", "R.string.an_app_name"),
    ("R.mipmap.ic_launcher", "R.drawable.an_icon"),
    ('        val f = File(docId)\n',
     '        val f = File(docId)\n'
     '        val base = BASE_DIR.canonicalPath\n'
     '        val real = f.canonicalPath\n'
     '        if (real != base && !real.startsWith("$base/")) throw FileNotFoundException("outside the container storage")\n'),
])

# --- proot: unique library names, ship the loader, never build the Python binding ---
edit(root / "cpp/cmake/Proot.cmake", [
    ("make V=1 CC=", "make V=1 HAS_SWIG= CC="),
    ("cp -f ./proot ${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libproot.so",
     "cp -f ./proot ${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libanproot.so "
     "&& cp -f loader/loader ${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libanprootloader.so "
     "&& if [ -f loader/loader-m32 ]; then cp -f loader/loader-m32 ${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libanprootloader32.so; fi"),
])
print("prepare-upstream: done")
