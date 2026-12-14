# Developing PDFReader

PDFReader is a Kotlin + Jetpack Compose (Material 3) app on top of the [storytold/pdfcraft](https://github.com/storytold/pdfcraft) PDF engine, compiled from Rust and called through a JNI bridge.

## Requirements

- `rustup` targets `aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android` and `cargo-ndk`.
- Android SDK (platform 36) + NDK (`ANDROID_HOME`; `ANDROID_NDK_ROOT` is autodetected under `$ANDROID_HOME/ndk`).
- JDK 17 and Gradle 8.11.1 (via `mise`: `java@temurin-17`, `gradle@8.11.1`).

## Build

```bash
./scripts/build-local.sh                         # arm64-v8a + x86_64 APK
./scripts/build-local.sh x86_64                  # emulator only
./scripts/build-local.sh arm64-v8a               # phone only
./scripts/build-local.sh --bundle arm64-v8a armeabi-v7a x86_64   # release APK + Play Store AAB
```

The script fetches the pinned pdfcraft source into `third_party/pdfcraft`, builds `libpdfcraft_bridge.so` with `cargo-ndk` (16 KB page aligned) and then:

- `android/app/build/outputs/apk/release/app-release.apk`
- `android/app/build/outputs/bundle/release/app-release.aab` (with `--bundle`)

The GitHub Actions workflow `.github/workflows/build-apk.yml` builds an arm64 APK on every push.

## Release signing

Release builds are signed with the upload key described by a properties file **outside the repository**:

```properties
# ~/.android-keys/pdfreader-upload.properties  (chmod 600, never commit)
storeFile=/home/<you>/.android-keys/pdfreader-upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

Override the path with `-Ppdfreader.signing=<file>` or `PDFREADER_SIGNING=<file>`. Without the file, release builds fall back to the debug key (Gradle prints a warning). Google Play App Signing keeps the final app signing key; the upload key only authenticates uploads. Back up the `.jks` and the properties file somewhere safe: losing them means asking Google for an upload key reset.

## Install

```bash
emulator -avd PdfCraft_API35_T5 -port 5556 -gpu host &
adb -e install -r android/app/build/outputs/apk/release/app-release.apk   # emulator
adb -d install -r android/app/build/outputs/apk/release/app-release.apk   # USB phone
```

## Tests

```bash
cd rust/pdfcraft-bridge && cargo test
cd android && JAVA_HOME=$(mise where java@temurin-17) gradle testReleaseUnitTest lintRelease -Ppdfcraft.abis=x86_64
```

## Logo

The full logo (open book + PDF / READER) is generated: the lettering is Montserrat (SIL OFL 1.1)
converted to paths, so no font ships with the app. Download `Montserrat[wght].ttf` from
https://github.com/google/fonts/tree/main/ofl/montserrat and run:

```bash
uv run --with fonttools scripts/logo/build_logo.py /path/to/Montserrat[wght].ttf
```

It rewrites `docs/assets/logo-full.svg`, `docs/assets/logo-full-dark.svg`,
`docs/play-store/graphics/feature-graphic.svg` and the drawables `logo_full.xml` (Ajustes header)
`logo_wordmark.xml` (Android 12+ splash branding) and `logo_mark.xml` (book only, next to the Home title). Render the feature graphic PNG with
Montserrat visible to fontconfig:

```bash
mkdir -p /tmp/fonts && cp /path/to/Montserrat[wght].ttf /tmp/fonts/
printf '<fontconfig><include>/etc/fonts/fonts.conf</include><dir>/tmp/fonts</dir></fontconfig>' > /tmp/fonts/fonts.conf
FONTCONFIG_FILE=/tmp/fonts/fonts.conf rsvg-convert docs/play-store/graphics/feature-graphic.svg \
  | magick - -alpha off docs/play-store/graphics/feature-graphic.png
```

## Project layout

- `android/` — Kotlin/Compose app (`ui/` screens and tools, `nativebridge/` JNI bindings, `util/` file helpers).
- `rust/pdfcraft-bridge/` — JNI bridge over the pdfcraft crates.
- `scripts/build-local.sh` — local build.
- `design/` — HTML design artboards (palettes, logo directions).
- `docs/play-store/` — Google Play listing, graphics and publishing guide.
- `odd/tasks/` — feature specifications, task lists and logs.
