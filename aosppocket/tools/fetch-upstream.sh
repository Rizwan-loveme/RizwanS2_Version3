#!/usr/bin/env bash
# Fetches AOSP Pocket into aosppocket/upstream/: Java sources at the commit in ../UPSTREAM_VERSION and the native libraries / assets of the official
# release APK named in ../RELEASE_TAG (checked against ../RELEASE_SHA256). Run by settings.gradle.kts. Needs bash, git, python3, curl.
# Offline: AOSPPOCKET_SKIP_FETCH=1 (already prepared upstream/) or AOSPPOCKET_APK=/path/to/release.apk (sources are still fetched with git).
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
if [ "${AOSPPOCKET_SKIP_FETCH:-}" = "1" ] && [ -f "$MARK" ]; then echo "AOSP Pocket: using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
TAG="$(tr -d '[:space:]' < "$HERE/RELEASE_TAG")"
SHA="$(tr -d '[:space:]' < "$HERE/RELEASE_SHA256")"
want="$REF-$SHA-$(cat "$HERE/tools/fetch-upstream.sh" "$HERE/tools/prepare-upstream.py" | git hash-object --stdin | cut -c1-12)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then echo "AOSP Pocket $TAG already present"; exit 0; fi
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
APK="${AOSPPOCKET_APK:-}"
if [ -z "$APK" ]; then
  APK="$TMP/pocket.apk"
  curl -fsSL --retry 5 --retry-delay 3 -o "$APK" \
    "https://github.com/Kreijstal/aosp-pocket/releases/download/$TAG/aosp-pocket-manager-${TAG#pocket-}.apk"
fi
python3 -c 'import hashlib,sys; h=hashlib.sha256(open(sys.argv[1],"rb").read()).hexdigest(); sys.exit(0 if h==sys.argv[2] else "AOSP Pocket APK SHA-256 mismatch: "+h)' "$APK" "$SHA"
git init -q "$TMP/src"
git -C "$TMP/src" remote add origin https://github.com/Kreijstal/aosp-pocket.git
git -C "$TMP/src" fetch -q --depth 1 origin "$REF"
git -C "$TMP/src" checkout -q FETCH_HEAD
rm -rf "$DEST"; mkdir -p "$DEST"
python3 -I "$HERE/tools/prepare-upstream.py" "$TMP/src" "$APK" "$DEST"
echo "$want" > "$MARK"
echo "AOSP Pocket $TAG ready in $DEST"
