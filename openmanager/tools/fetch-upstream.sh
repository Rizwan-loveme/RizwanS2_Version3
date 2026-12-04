#!/usr/bin/env bash
# Fetches OpenManager (pinned commit in ../UPSTREAM_VERSION) into openmanager/upstream/ for the :openmanager module and patches it (prepare-upstream.py).
# Not stored in the project zip. Run by settings.gradle.kts before any project is configured (AFTER the Amaze and Storage Studio fetches: the resource-clash
# scan of prepare-upstream.py reads their upstream resources), and by CI. Needs bash, git, python3.
# Does nothing when openmanager/upstream/ is already prepared with the same pin + scripts + resources of the other modules.
# Offline / own copy: OPENMANAGER_SKIP_FETCH=1.
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
if [ "${OPENMANAGER_SKIP_FETCH:-}" = "1" ] && [ -d "$DEST/app/src/main" ]; then echo "OpenManager: OPENMANAGER_SKIP_FETCH=1, using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
others_hash() {
  { for d in "$ROOT"/*/src/main/res "$ROOT"/amaze/upstream/app/src/main/res "$ROOT"/storagestudio/upstream/app/src/main/res; do
      case "$d" in "$HERE"/*) continue ;; esac
      if [ -d "$d" ]; then find "$d" -type f | LC_ALL=C sort | while IFS= read -r f; do echo "${f#"$ROOT"/}"; cat "$f"; done; fi
    done; } | git hash-object --stdin | cut -c1-12
}
want="$REF-$(cat "$HERE/tools/fetch-upstream.sh" "$HERE/tools/prepare-upstream.py" | git hash-object --stdin | cut -c1-12)-$(others_hash)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then
  echo "OpenManager $REF already present in $DEST"; exit 0
fi
rm -rf "$DEST"; mkdir -p "$DEST"
git -C "$DEST" init -q
git -C "$DEST" remote add origin https://github.com/uamo11/OpenManager.git
git -C "$DEST" fetch -q --depth 1 origin "$REF"
git -C "$DEST" checkout -q FETCH_HEAD
rm -rf "$DEST/.git"
# keep only what the module compiles, plus the licence / notices (upstream's keystore, website, screenshots, tests ... are dropped)
find "$DEST" -mindepth 1 -maxdepth 1 ! -name app ! -name LICENSE ! -name README_en.md ! -name PRIVACY.md -exec rm -rf {} +
rm -rf "$DEST/app/src/test" "$DEST/app/build.gradle"
python3 -I "$HERE/tools/prepare-upstream.py" "$DEST"
echo "$want" > "$MARK"
echo "OpenManager $REF ready in $DEST"
