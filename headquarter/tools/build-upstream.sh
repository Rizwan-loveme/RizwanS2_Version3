#!/usr/bin/env bash
# Builds Headquarter (itsmebillah/headquarter, Apache-2.0) at the pinned commit and turns the result into Gradle library modules.
# Needs: git, python3, unzip, node 22, rustup + Android target(s), go, ANDROID_HOME, NDK_HOME.
# HQ_ABIS: comma separated, arm64-v8a and / or armeabi-v7a (default arm64-v8a).
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
SHA="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
ABIS="${HQ_ABIS:-arm64-v8a}"
OUT="$HERE/upstream"
STAMP="$SHA $ABIS $(cat "$HERE/tools/build-upstream.sh" "$HERE/tools/prepare.py" | sha256sum | cut -d' ' -f1)"
if [ -f "$OUT/.prepared" ] && [ "$(cat "$OUT/.prepared")" = "$STAMP" ]; then
  echo "Headquarter: already prepared"; exit 0
fi
: "${ANDROID_HOME:?ANDROID_HOME is not set}"
: "${NDK_HOME:?NDK_HOME is not set}"

TARGETS=(); SING=()
[[ ",$ABIS," == *",arm64-v8a,"* ]] && { TARGETS+=(aarch64); SING+=(arm64-v8a); rustup target add aarch64-linux-android; }
[[ ",$ABIS," == *",armeabi-v7a,"* ]] && { TARGETS+=(armv7); SING+=(armeabi-v7a); rustup target add armv7-linux-androideabi; }
[ "${#TARGETS[@]}" -gt 0 ] || { echo "HQ_ABIS needs arm64-v8a or armeabi-v7a"; exit 1; }

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
git init -q "$WORK/src"
cd "$WORK/src"
git remote add origin https://github.com/itsmebillah/headquarter.git
git fetch -q --depth 1 origin "$SHA"
git checkout -q FETCH_HEAD

# A very high version keeps Headquarter's own updater (stand-alone APK download and web hot updates) silent inside this app.
node -e '
const fs=require("fs");
for (const p of ["package.json","src-tauri/tauri.conf.json"]) { const j=JSON.parse(fs.readFileSync(p)); j.version="999.0.0"; fs.writeFileSync(p, JSON.stringify(j,null,2)+"\n"); }
const c="src-tauri/Cargo.toml"; fs.writeFileSync(c, fs.readFileSync(c,"utf8").replace(/^version = "[^"]+"/m, `version = "999.0.0"`));
'
npm ci
npm run tauri -- android init --ci --skip-targets-install
args=(); for t in "${TARGETS[@]}"; do args+=(--target "$t"); done
SINGBOX_ANDROID_ABIS="$(IFS=,; echo "${SING[*]}")" npm run tauri -- android build --apk "${args[@]}" --ci

rm -rf "$OUT"
python3 "$HERE/tools/prepare.py" "$WORK/src" "$OUT"
(cd src-tauri/gen/android && ./gradlew --stop) || true
echo "$STAMP" > "$OUT/.prepared"
echo "Headquarter: prepared"
