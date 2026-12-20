#!/usr/bin/env bash
# Fetches Vault X (pinned commit in ../UPSTREAM_VERSION) into vaultx/upstream/ for the :vaultx module and patches it (prepare-upstream.py).
# Not stored in the project zip. Run by settings.gradle.kts before any project is configured (AFTER the OpenManager fetch: :vaultx compiles against the
# ARSCLib classes inside OpenManager's APKEditor jar) and by CI. Needs bash, git, python3.
# Does nothing when vaultx/upstream/ is already prepared with the same pin + scripts.
# Offline / own copy: VAULTX_SKIP_FETCH=1.
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
if [ "${VAULTX_SKIP_FETCH:-}" = "1" ] && [ -d "$DEST/app/src/main" ]; then echo "Vault X: VAULTX_SKIP_FETCH=1, using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
want="$REF-$(cat "$HERE/tools/fetch-upstream.sh" "$HERE/tools/prepare-upstream.py" | git hash-object --stdin | cut -c1-12)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then
  echo "Vault X $REF already present in $DEST"; exit 0
fi
rm -rf "$DEST"; mkdir -p "$DEST"
git -C "$DEST" init -q
git -C "$DEST" remote add origin https://github.com/paradox1905006/Vault-X.git
git -C "$DEST" fetch -q --depth 1 origin "$REF"
git -C "$DEST" checkout -q FETCH_HEAD
rm -rf "$DEST/.git"
# keep only what the module compiles, plus the licence / readme (upstream's Gradle wrapper, fastlane, branding, tools ... are dropped)
find "$DEST" -mindepth 1 -maxdepth 1 ! -name app ! -name LICENSE ! -name README.md ! -name CHANGELOG.md -exec rm -rf {} +
rm -rf "$DEST/app/src/test" "$DEST/app/src/androidTest" "$DEST/app/build.gradle.kts" "$DEST/app/proguard-rules.pro"
python3 -I "$HERE/tools/prepare-upstream.py" "$DEST"
echo "$want" > "$MARK"
echo "Vault X $REF ready in $DEST"
