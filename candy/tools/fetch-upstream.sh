#!/usr/bin/env bash
# Fetches Candy Browser (sk2andy/candy-browser, pinned commit in ../UPSTREAM_VERSION) into candy/upstream/ for the :candy, :candy-shared and :candy-pocket
# library modules, and patches it (prepare-upstream.py). Not stored in the project zip. Run by settings.gradle.kts before any project is configured
# (only when the Candy modules are switched on: env CANDY_ENABLE=1 or -PcandyEnable=true) and by the CandyAar workflow. Needs bash, git, python3.
# Does nothing when candy/upstream/ is already prepared with the same pin + scripts.
# Offline / own copy: CANDY_SKIP_FETCH=1 (uses candy/upstream as it is).
set -euo pipefail
export GIT_LFS_SKIP_SMUDGE=1
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
if [ "${CANDY_SKIP_FETCH:-}" = "1" ] && [ -d "$DEST/app/src/main" ]; then echo "Candy: CANDY_SKIP_FETCH=1, using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
want="$REF-$(cat "$HERE/tools/fetch-upstream.sh" "$HERE/tools/prepare-upstream.py" | git hash-object --stdin | cut -c1-12)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then
  echo "Candy $REF already present in $DEST"; exit 0
fi
rm -rf "$DEST"; mkdir -p "$DEST"
git -C "$DEST" init -q
git -C "$DEST" remote add origin https://github.com/sk2andy/candy-browser.git
git -C "$DEST" fetch -q --depth 1 origin "$REF"
git -C "$DEST" checkout -q FETCH_HEAD
rm -rf "$DEST/.git"

# keep only what the three modules compile (+ licences, release notes and the sync icon catalogue the app packs as assets); the rest
# (iOS app, website, fastlane, docs, scripts, tests of other modules, CI ...) is dropped
find "$DEST" -mindepth 1 -maxdepth 1 \
  ! -name app ! -name shared ! -name pocket-runtime ! -name sync ! -name release-notes ! -name docs \
  ! -name gradle.properties ! -name 'LICENSE*' ! -name 'LICENSING.md' ! -name README.md -exec rm -rf {} +
find "$DEST/app" -mindepth 1 -maxdepth 1 ! -name src ! -name 'proguard-*.pro' -exec rm -rf {} +
find "$DEST/app/src" -mindepth 1 -maxdepth 1 ! -name main ! -name foss ! -name gecko -exec rm -rf {} +
find "$DEST/sync" -mindepth 1 -maxdepth 1 ! -name protocol -exec rm -rf {} +
find "$DEST/docs" -mindepth 1 -maxdepth 1 ! -name screenshots -exec rm -rf {} +
python3 -I "$HERE/tools/prepare-upstream.py" "$DEST"
echo "$want" > "$MARK"
echo "Candy $REF ready in $DEST"
