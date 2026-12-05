#!/usr/bin/env bash
# Fetches Fulguris (pinned commit in ../UPSTREAM_VERSION) + its two library submodules (Preference, AppIntro, at the commits that commit points to)
# into fulguris/upstream/ for the :fulguris, :fulguris-preference and :fulguris-appintro modules, and patches them (prepare-upstream.py).
# Not stored in the project zip. Run by settings.gradle.kts before any project is configured (AFTER the Amaze, Storage Studio and OpenManager fetches:
# the resource-clash scan of prepare-upstream.py reads their upstream resources), and by CI. Needs bash, git, python3.
# Does nothing when fulguris/upstream/ is already prepared with the same pin + scripts + resources of the other modules.
# Offline / own copy: FULGURIS_SKIP_FETCH=1.
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
# OkHttp 4.12.0: only its public suffix list is taken (the project builds with OkHttp 5, which no longer ships that resource in this form)
OKHTTP_REF="4984568367caaf359b82c452bd28b5e192824d1c"
PSL="okhttp/src/main/resources/okhttp3/internal/publicsuffix/publicsuffixes.gz"
if [ "${FULGURIS_SKIP_FETCH:-}" = "1" ] && [ -d "$DEST/app/src/main" ]; then echo "Fulguris: FULGURIS_SKIP_FETCH=1, using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
others_hash() {
  { for d in "$ROOT"/*/src/main/res "$ROOT"/amaze/upstream/app/src/main/res "$ROOT"/storagestudio/upstream/app/src/main/res "$ROOT"/openmanager/upstream/app/src/main/res; do
      case "$d" in "$HERE"/*) continue ;; esac
      if [ -d "$d" ]; then find "$d" -type f | LC_ALL=C sort | while IFS= read -r f; do echo "${f#"$ROOT"/}"; cat "$f"; done; fi
    done; } | git hash-object --stdin | cut -c1-12
}
want="$REF-$(cat "$HERE/tools/fetch-upstream.sh" "$HERE/tools/prepare-upstream.py" | git hash-object --stdin | cut -c1-12)-$(others_hash)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then
  echo "Fulguris $REF already present in $DEST"; exit 0
fi
rm -rf "$DEST"; mkdir -p "$DEST"

fetch_at() { # <dir> <url> <commit>
  mkdir -p "$1"
  git -C "$1" init -q
  git -C "$1" remote add origin "$2"
  git -C "$1" fetch -q --depth 1 origin "$3"
  git -C "$1" checkout -q FETCH_HEAD
}

fetch_at "$DEST" https://github.com/Slion/Fulguris.git "$REF"
pref_ref="$(git -C "$DEST" ls-tree HEAD subs/Preference | awk '{print $3}')"
intro_ref="$(git -C "$DEST" ls-tree HEAD subs/AppIntro | awk '{print $3}')"
[ -n "$pref_ref" ] && [ -n "$intro_ref" ] || { echo "Fulguris: submodule commits not found in $REF" >&2; exit 1; }
rm -rf "$DEST/.git" "$DEST/subs"
fetch_at "$DEST/subs/Preference" https://github.com/Slion/Preference.git "$pref_ref"
fetch_at "$DEST/subs/AppIntro" https://github.com/Slion/AppIntro.git "$intro_ref"

tmp="$(mktemp -d)"
git -C "$tmp" init -q
git -C "$tmp" remote add origin https://github.com/square/okhttp.git
git -C "$tmp" fetch -q --depth 1 --filter=blob:none origin "$OKHTTP_REF"
mkdir -p "$DEST/extra-resources/fulguris_files"
git -C "$tmp" show "FETCH_HEAD:$PSL" > "$DEST/extra-resources/fulguris_files/publicsuffixes.gz"
rm -rf "$tmp"

# keep only what the modules compile, plus the licences (website, screenshots, scripts, tests, google-services.json ... are dropped)
find "$DEST" -mindepth 1 -maxdepth 1 ! -name app ! -name subs ! -name extra-resources ! -name 'LICENSE*' ! -name README.md -exec rm -rf {} +
find "$DEST/app" -mindepth 1 -maxdepth 1 ! -name src -exec rm -rf {} +
find "$DEST/app/src" -mindepth 1 -maxdepth 1 ! -name main ! -name slions ! -name fdroid ! -name agent -exec rm -rf {} +
find "$DEST/subs/Preference" -mindepth 1 -maxdepth 1 ! -name lib ! -name LICENSE -exec rm -rf {} +
find "$DEST/subs/AppIntro" -mindepth 1 -maxdepth 1 ! -name appintro ! -name LICENSE -exec rm -rf {} +
python3 -I "$HERE/tools/prepare-upstream.py" "$DEST"
echo "$want" > "$MARK"
echo "Fulguris $REF ready in $DEST"
