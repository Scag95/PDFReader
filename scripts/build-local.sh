#!/usr/bin/env bash
# Build the APK locally, mirroring .github/workflows/build-apk.yml.
# Usage: scripts/build-local.sh [abi ...]      (default: arm64-v8a x86_64)
#   arm64-v8a -> phones, x86_64 -> Android emulator.
# Needs: rustup targets aarch64-linux-android/x86_64-linux-android, cargo-ndk,
#        ANDROID_HOME + ANDROID_NDK_ROOT, JDK 17 and Gradle 8.11.1 (mise: java@temurin-17, gradle@8.11.1).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PDFCRAFT_SHA=1c13cd68e97bca1b777a2c3c4c1f345999f141a5
ABIS=("$@"); [ ${#ABIS[@]} -eq 0 ] && ABIS=(arm64-v8a x86_64)

die() { echo "build-local: $*" >&2; exit 1; }

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
if [ -z "${ANDROID_NDK_ROOT:-}" ]; then
  ANDROID_NDK_ROOT="$(ls -d "$ANDROID_HOME"/ndk/* 2>/dev/null | sort -V | tail -1)"
fi
[ -n "$ANDROID_NDK_ROOT" ] && [ -d "$ANDROID_NDK_ROOT" ] || die "no Android NDK found (set ANDROID_NDK_ROOT or install one under $ANDROID_HOME/ndk)"
export ANDROID_NDK_ROOT
export PATH="$HOME/.cargo/bin:$PATH"

GRADLE=gradle
if command -v mise >/dev/null; then
  if [ -z "${JAVA_HOME:-}" ]; then
    JAVA_HOME="$(mise where java@temurin-17 2>/dev/null)" || die "JDK 17 missing: run 'mise install java@temurin-17'"
  fi
  GRADLE_HOME="$(mise where gradle@8.11.1 2>/dev/null)" || die "Gradle 8.11.1 missing: run 'mise install gradle@8.11.1'"
  GRADLE="$(find "$GRADLE_HOME" -maxdepth 3 -path '*/bin/gradle' -type f | head -1)"
  [ -n "$GRADLE" ] || die "gradle binary not found under $GRADLE_HOME"
fi
if [ -n "${JAVA_HOME:-}" ]; then
  export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
fi
command -v java >/dev/null || die "no JDK found (set JAVA_HOME to a JDK 17)"
command -v "$GRADLE" >/dev/null || die "gradle not found"

# 1. Pinned pdfcraft engine source
PDFCRAFT_DIR="$ROOT/third_party/pdfcraft"
if [ "$(git -C "$PDFCRAFT_DIR" rev-parse HEAD 2>/dev/null)" != "$PDFCRAFT_SHA" ]; then
  if [ -d "$PDFCRAFT_DIR/.git" ] && [ -n "$(git -C "$PDFCRAFT_DIR" status --porcelain 2>/dev/null)" ]; then
    die "$PDFCRAFT_DIR has local changes and is not at $PDFCRAFT_SHA; commit/stash them or remove the directory"
  fi
  rm -rf "$PDFCRAFT_DIR"; mkdir -p "$PDFCRAFT_DIR"
  git -C "$ROOT/third_party/pdfcraft" init -q
  git -C "$ROOT/third_party/pdfcraft" remote add origin https://github.com/storytold/pdfcraft.git
  git -C "$ROOT/third_party/pdfcraft" fetch -q --depth 1 origin "$PDFCRAFT_SHA"
  git -C "$ROOT/third_party/pdfcraft" checkout -q FETCH_HEAD
fi

# 2. Launcher icon (not committed; see .gitignore)
ICON_SRC="$ROOT/third_party/pdfcraft/assets/app-icon/hicolor/256x256/apps/ai.storyteller.pdfcraft.png"
[ -f "$ICON_SRC" ] || die "launcher icon not found in pinned pdfcraft: $ICON_SRC"
for dir in mipmap-hdpi mipmap-xhdpi mipmap-xxhdpi mipmap-xxxhdpi; do
  mkdir -p "$ROOT/android/app/src/main/res/$dir"
  cp "$ICON_SRC" "$ROOT/android/app/src/main/res/$dir/ic_launcher.png"
  cp "$ICON_SRC" "$ROOT/android/app/src/main/res/$dir/ic_launcher_round.png"
done

# 3. Rust JNI bridge
NDK_ARGS=(); for abi in "${ABIS[@]}"; do NDK_ARGS+=(-t "$abi"); done
( cd "$ROOT/rust/pdfcraft-bridge" && cargo ndk "${NDK_ARGS[@]}" -o ../../android/app/src/main/jniLibs build --release )

# 4. APK
ABI_LIST="$(IFS=,; echo "${ABIS[*]}")"
( cd "$ROOT/android" && "$GRADLE" assembleRelease "-Ppdfcraft.abis=$ABI_LIST" )
echo "APK: $ROOT/android/app/build/outputs/apk/release/app-release.apk"
