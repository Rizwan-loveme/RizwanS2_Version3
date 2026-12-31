#!/usr/bin/env bash
# Fetches Ananbox (../UPSTREAM_VERSION), its anbox submodule (../ANBOX_VERSION) and Boost 1.83.0 into ananbox/upstream/, then patches (prepare-upstream.py)
# and puts the ROM (../ROM_URL, checked against ../ROM_SHA256) into upstream/assets/. The downloaded ROM is kept in ananbox/.cache/.
# Run by settings.gradle.kts and CI. Needs bash, git, python3, curl, tar, xz. Offline / own copy: ANANBOX_SKIP_FETCH=1.
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$HERE/upstream"
MARK="$DEST/.prepared"
CPP="$DEST/app/src/main/cpp"
if [ "${ANANBOX_SKIP_FETCH:-}" = "1" ] && [ -d "$DEST/app/src/main" ]; then echo "Ananbox: using $DEST"; exit 0; fi
REF="$(tr -d '[:space:]' < "$HERE/UPSTREAM_VERSION")"
ANBOX="$(tr -d '[:space:]' < "$HERE/ANBOX_VERSION")"
want="$REF-$ANBOX-$(cat "$HERE/ROM_SHA256" "$HERE/tools/fetch-upstream.sh" "$HERE/tools/prepare-upstream.py" | git hash-object --stdin | cut -c1-12)"
if [ -f "$MARK" ] && [ "$(cat "$MARK")" = "$want" ]; then echo "Ananbox already present in $DEST"; exit 0; fi

fetch() { # dir url commit
  mkdir -p "$1"; git -C "$1" init -q
  git -C "$1" remote add origin "$2"
  git -C "$1" fetch -q --depth 1 origin "$3"
  git -C "$1" checkout -q FETCH_HEAD
}
rm -rf "$DEST"
fetch "$DEST" https://github.com/Ananbox/ananbox.git "$REF"
rm -rf "$CPP/anbox"
fetch "$CPP/anbox" https://github.com/Ananbox/anbox.git "$ANBOX"

TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
curl -fsSL --retry 3 -o "$TMP/boost.tar.xz" https://github.com/boostorg/boost/releases/download/boost-1.83.0/boost-1.83.0.tar.xz
echo "c5a0688e1f0c05f354bbd0b32244d36085d9ffc9f932e8a18983a9908096f614  $TMP/boost.tar.xz" | sha256sum -c -
mkdir -p "$CPP/boost"
tar -xJf "$TMP/boost.tar.xz" -C "$CPP/boost" --strip-components=1

python3 -I "$HERE/tools/prepare-upstream.py" "$DEST"

ROM_URL="$(tr -d '[:space:]' < "$HERE/ROM_URL")"
ROM_SHA="$(tr -d '[:space:]' < "$HERE/ROM_SHA256")"
ROM="$HERE/.cache/rootfs-$ROM_SHA.7z"
if ! echo "$ROM_SHA  $ROM" | sha256sum -c - >/dev/null 2>&1; then
  mkdir -p "$HERE/.cache"
  curl -fsSL --retry 3 -o "$ROM.part" "$ROM_URL"
  echo "$ROM_SHA  $ROM.part" | sha256sum -c -
  mv "$ROM.part" "$ROM"
fi
mkdir -p "$DEST/assets/ananbox"
cp "$ROM" "$DEST/assets/ananbox/rootfs.7z"
echo "$want" > "$MARK"
echo "Ananbox $REF ready in $DEST"
