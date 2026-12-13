#!/usr/bin/env bash
# Fetches QuickBall (pinned commit in ../UPSTREAM_VERSION) into quickball/upstream/ for the :quickball module and patches it (prepare-upstream.py).
# Not stored in the project zip. Run by settings.gradle.kts before any project is configured, and by CI. Needs bash, git, python3.
# Does nothing when quickball/upstream/ is already prepared with the same pin + scripts. Offline / own copy: QUICKBALL_SKIP_FETCH=1.
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
if [ "${QUICKBALL_SKIP_FETCH:-}" = "1" ] && [ -d "$DEST/app/src/main" ]; then echo "QuickBall: QUICKBALL_SKIP_FETCH=1, using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
want="$REF-$(cat "$HERE/tools/fetch-upstream.sh" "$HERE/tools/prepare-upstream.py" | git hash-object --stdin | cut -c1-12)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then
  echo "QuickBall $REF already present in $DEST"; exit 0
fi
rm -rf "$DEST"; mkdir -p "$DEST"
git -C "$DEST" init -q
git -C "$DEST" remote add origin https://github.com/chayanforyou/QuickBall.git
git -C "$DEST" fetch -q --depth 1 origin "$REF"
git -C "$DEST" checkout -q FETCH_HEAD
# keep only what the module compiles, plus the licence
find "$DEST" -mindepth 1 -maxdepth 1 ! -name app ! -name LICENSE ! -name README.md -exec rm -rf {} +
find "$DEST/app" -mindepth 1 -maxdepth 1 ! -name src -exec rm -rf {} +
find "$DEST/app/src" -mindepth 1 -maxdepth 1 ! -name main ! -name foss -exec rm -rf {} +
python3 -I "$HERE/tools/prepare-upstream.py" "$DEST"
echo "$want" > "$MARK"
echo "QuickBall $REF ready in $DEST"
