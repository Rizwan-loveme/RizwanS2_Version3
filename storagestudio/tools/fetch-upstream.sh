#!/usr/bin/env bash
# Fetches android-storage / Storage Studio (pinned commit in ../UPSTREAM_VERSION) into storagestudio/upstream/ for the :storagestudio module and patches it (prepare-upstream.py).
# Not stored in the project zip. Run by settings.gradle.kts before any project is configured, and by CI (cached).
# Does nothing when storagestudio/upstream/ is already prepared with the same pin + the same two scripts. Needs bash, git, python3.
# Offline: put the upstream files in storagestudio/upstream/ by hand and write the line printed by this script's "want" variable
# into upstream/.prepared (or set STORAGESTUDIO_SKIP_FETCH=1).
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
if [ "${STORAGESTUDIO_SKIP_FETCH:-}" = "1" ] && [ -d "$DEST/storage/src/main" ]; then echo "Storage Studio: STORAGESTUDIO_SKIP_FETCH=1, using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
want="$REF-$(cat "$HERE/tools/fetch-upstream.sh" "$HERE/tools/prepare-upstream.py" | git hash-object --stdin | cut -c1-12)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then
  echo "Storage Studio $REF already present in $DEST"; exit 0
fi
rm -rf "$DEST"; mkdir -p "$DEST"
git -C "$DEST" init -q
git -C "$DEST" remote add origin https://github.com/sromku/android-storage.git
git -C "$DEST" fetch -q --depth 1 origin "$REF"
git -C "$DEST" checkout -q FETCH_HEAD
rm -rf "$DEST/.git"
# only what the :storagestudio module compiles is needed; tests, docs, screenshots, the demo Gradle wrapper and signing template are dropped
rm -rf "$DEST/docs" "$DEST/assets" "$DEST/gradle" "$DEST/gradlew" "$DEST/gradlew.bat" "$DEST/keystore.properties.template" "$DEST/CHANGELOG.md" \
       "$DEST/app/src/test" "$DEST/app/src/androidTest"
for m in storage core/fs core/shell core/apps core/data core/intents core/capture core/net; do
  rm -rf "$DEST/$m/src/test" "$DEST/$m/src/androidTest"
done
python3 "$HERE/tools/prepare-upstream.py" "$DEST"
echo "$want" > "$MARK"
echo "Storage Studio $REF ready in $DEST"
