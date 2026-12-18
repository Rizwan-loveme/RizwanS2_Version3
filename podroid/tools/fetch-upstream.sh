#!/usr/bin/env bash
# Fetches Podroid (pinned commit in ../UPSTREAM_VERSION) into podroid/upstream/ for the :podroid, :podroid-terminal-emulator and :podroid-terminal-view modules,
# adds the prebuilt VM files of the official release ../RELEASE_TAG (QEMU, UML, kernel, initrd, rootfs: upstream builds them with Docker) and patches everything
# (prepare-upstream.py). Not stored in the project zip. Run by settings.gradle.kts before any project is configured, and by CI. Needs bash, git, python3, curl.
# Does nothing when podroid/upstream/ is already prepared with the same pins + scripts. Offline / own copy: PODROID_SKIP_FETCH=1.
# Own copy of the release APK (no download): PODROID_APK=/path/Podroid-v1.3.0-release.apk
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
if [ "${PODROID_SKIP_FETCH:-}" = "1" ] && [ -d "$DEST/app/src/main" ]; then echo "Podroid: PODROID_SKIP_FETCH=1, using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
TAG="$(tr -d '[:space:]' < "$HERE/RELEASE_TAG")"
want="$REF-$TAG-$(cat "$HERE/tools/fetch-upstream.sh" "$HERE/tools/fetch-native.py" "$HERE/tools/prepare-upstream.py" | git hash-object --stdin | cut -c1-12)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then
  echo "Podroid $REF ($TAG) already present in $DEST"; exit 0
fi
rm -rf "$DEST"; mkdir -p "$DEST"
git -C "$DEST" init -q
git -C "$DEST" remote add origin https://github.com/ExTV/Podroid.git
git -C "$DEST" fetch -q --depth 1 origin "$REF"
git -C "$DEST" checkout -q FETCH_HEAD
# keep only what the modules compile, plus the licence and credits
find "$DEST" -mindepth 1 -maxdepth 1 ! -name app ! -name terminal-emulator ! -name terminal-view ! -name LICENSE ! -name README.md ! -name CREDITS.md -exec rm -rf {} +
find "$DEST/app" -mindepth 1 -maxdepth 1 ! -name src -exec rm -rf {} +
find "$DEST/app/src" -mindepth 1 -maxdepth 1 ! -name main -exec rm -rf {} +
for m in terminal-emulator terminal-view; do
  find "$DEST/$m" -mindepth 1 -maxdepth 1 ! -name src -exec rm -rf {} +
  find "$DEST/$m/src" -mindepth 1 -maxdepth 1 ! -name main -exec rm -rf {} +
done
python3 -I "$HERE/tools/fetch-native.py" "$TAG" "$DEST"
python3 -I "$HERE/tools/prepare-upstream.py" "$DEST"
echo "$want" > "$MARK"
echo "Podroid $REF ($TAG) ready in $DEST"
