#!/usr/bin/env bash
# Fetches Amaze File Manager (pinned commit in ../UPSTREAM_VERSION) into amaze/upstream/ and prepares it for the :amaze module
# (tools/prepare-upstream.py). Not stored in the project zip. Run by settings.gradle.kts before any project is configured,
# and by CI (cached). Does nothing when amaze/upstream/ is already fetched and prepared with the same pin + the same script.
# Offline: put the upstream files in amaze/upstream/ by hand, run  python3 tools/prepare-upstream.py upstream  and write the line
# printed by this script's "want" variable into upstream/.prepared (or set AMAZE_SKIP_FETCH=1).
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
if [ "${AMAZE_SKIP_FETCH:-}" = "1" ] && [ -d "$DEST/app/src/main" ]; then echo "Amaze: AMAZE_SKIP_FETCH=1, using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
want="$REF-$(git hash-object "$HERE/tools/prepare-upstream.py" | cut -c1-12)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then
  echo "Amaze File Manager $REF already present in $DEST"; exit 0
fi
rm -rf "$DEST"; mkdir -p "$DEST"
git -C "$DEST" init -q
git -C "$DEST" remote add origin https://github.com/TeamAmaze/AmazeFileManager.git
git -C "$DEST" fetch -q --depth 1 origin "$REF"
git -C "$DEST" checkout -q FETCH_HEAD
rm -rf "$DEST/.git"
# only what the :amaze module compiles is needed; the rest (tests, docs, fastlane, rust, other app flavors) is dropped to keep the folder small
rm -rf "$DEST/docs" "$DEST/fastlane" "$DEST/testShared" "$DEST/app/src/androidTest" "$DEST/app/src/test" "$DEST/app/src/testFdroid" \
       "$DEST/app/src/testPlay" "$DEST/app/src/testPlayRelease" "$DEST/app/src/play" "$DEST/app/src/debug" "$DEST/file_operations/src/test" \
       "$DEST/file_operations/src/main/rust" "$DEST/file_operations/doc"
python3 "$HERE/tools/prepare-upstream.py" "$DEST"
echo "$want" > "$MARK"
echo "Amaze File Manager $REF ready in $DEST"
