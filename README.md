# PdfCraft Mobile (Android)

Free, ad-free and tracking-free PDF reader and toolbox for Android (personal use), built with **Kotlin + Jetpack Compose (Material 3)** on top of the **[storytold/pdfcraft](https://github.com/storytold/pdfcraft)** engine compiled from **Rust**. Everything runs on the phone; nothing is uploaded.

## Features

**App shell:** Inicio, Herramientas (tool catalog with search and category filters), Archivos (recent files and outputs, sort by date/name, filter PDF/Imágenes) and Ajustes. Arena light and dark theme following the system setting. Tool outputs are saved under `Download/PdfCraft`.

**Viewer:** continuous vertical scroll, pinch-to-zoom and double tap, go to page, password-protected PDFs, open directly from Files, WhatsApp or Mail (`ACTION_VIEW`), share via the Android share sheet (`FileProvider`).

**Tools available**

| Group | Tools |
|---|---|
| Organizar | Unir PDF, Dividir, Rotar, Eliminar páginas, Reordenar páginas, Extraer páginas |
| Convertir | Comprimir, Imagen a PDF, PDF a imagen (JPG/PNG), Extraer imágenes, Escala de grises |

**Coming soon** (shown as "Próximamente" in the catalog): Marca de agua, Numerar páginas, Firmar, Anotar, Recortar, Redimensionar, Aplanar, Proteger, Desbloquear, Censurar, Metadatos; reader modes (Normal/Noche/Sepia), single page, table of contents and bookmarks.

## Building locally

Builds are local only (the GitHub Actions workflow in `.github/workflows/build-apk.yml` is kept but not used for now).

Requirements: `rustup` targets `aarch64-linux-android` / `x86_64-linux-android`, `cargo-ndk`, Android SDK + NDK (`ANDROID_HOME`, `ANDROID_NDK_ROOT` autodetected under `$ANDROID_HOME/ndk`), JDK 17 and Gradle 8.11.1 (via `mise`: `java@temurin-17`, `gradle@8.11.1`).

```bash
./scripts/build-local.sh                # arm64-v8a + x86_64
./scripts/build-local.sh x86_64         # emulator only
./scripts/build-local.sh arm64-v8a      # phone only
```

The script fetches the pinned pdfcraft source into `third_party/pdfcraft`, builds `libpdfcraft_bridge.so` with `cargo-ndk` and then `android/app/build/outputs/apk/release/app-release.apk`.

Install:

```bash
emulator -avd PdfCraft_API35 -gpu host &
adb -e install -r android/app/build/outputs/apk/release/app-release.apk   # emulator
adb -d install -r android/app/build/outputs/apk/release/app-release.apk   # USB phone
```

## Tests

```bash
cd rust/pdfcraft-bridge && cargo test
cd android && JAVA_HOME=$(mise where java@temurin-17) gradle testReleaseUnitTest -Ppdfcraft.abis=x86_64
```

## Project layout

- `android/` — Kotlin/Compose app (`ui/` screens and tools, `nativebridge/` JNI bindings, `util/` file helpers).
- `rust/pdfcraft-bridge/` — JNI bridge over the pdfcraft crates.
- `scripts/build-local.sh` — local build.
- `design/` — HTML design artboards (direction "Nativo tonal", Arena palette).
- `odd/tasks/pdfcraft-libre.md` — feature specification, task list and log.
