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

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$(ls -d "$ANDROID_HOME"/ndk/* | sort -V | tail -1)}"
export PATH="$HOME/.cargo/bin:$PATH"
if command -v mise >/dev/null; then
  export JAVA_HOME="${JAVA_HOME_17:-$(mise where java@temurin-17)}"
  GRADLE="$(find "$(mise where gradle@8.11.1)" -maxdepth 3 -path '*/bin/gradle' -type f | head -1)"
else
  GRADLE=gradle
fi
export PATH="$JAVA_HOME/bin:$PATH"

# 1. Pinned pdfcraft engine source
if [ "$(git -C "$ROOT/third_party/pdfcraft" rev-parse HEAD 2>/dev/null)" != "$PDFCRAFT_SHA" ]; then
  rm -rf "$ROOT/third_party/pdfcraft"; mkdir -p "$ROOT/third_party/pdfcraft"
  git -C "$ROOT/third_party/pdfcraft" init -q
  git -C "$ROOT/third_party/pdfcraft" remote add origin https://github.com/storytold/pdfcraft.git
  git -C "$ROOT/third_party/pdfcraft" fetch -q --depth 1 origin "$PDFCRAFT_SHA"
  git -C "$ROOT/third_party/pdfcraft" checkout -q FETCH_HEAD
fi

# 2. Launcher icon (not committed; see .gitignore)
ICON_SRC="$ROOT/third_party/pdfcraft/assets/app-icon/hicolor/256x256/apps/ai.storyteller.pdfcraft.png"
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
