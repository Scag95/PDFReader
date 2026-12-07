# PdfCraft Mobile (Android)

Lector y organizador de PDFs para Android (uso personal), construido en **Kotlin + Jetpack Compose** con el motor de renderizado y organización de **[storytold/pdfcraft](https://github.com/storytold/pdfcraft)** compilado en **Rust**.

## Funciones
- **Visor PDF:** Scroll vertical continuo, zoom táctil (*pinch-to-zoom* y doble toque), salto rápido a página, soporte para PDFs protegidos con contraseña y apertura directa desde Archivos, WhatsApp o Correo (`ACTION_VIEW`).
- **Compartir:** Hoja nativa de compartir de Android (`FileProvider`).
- **Organizar páginas:** Vista de miniaturas con selección múltiple, reordenar páginas, rotar 90° y eliminar páginas.
- **Extraer páginas:** Exporta las páginas seleccionadas a un nuevo PDF para guardarlo en el dispositivo o compartirlo directamente.

## Compilación automática (GitHub Actions)
Cada `push` a `main` (o ejecución manual desde la pestaña **Actions → Build Android APK**) compila:
1. `libpdfcraft_bridge.so` (`arm64-v8a`) usando Rust + `cargo-ndk`.
2. `app-release.apk` usando Gradle + Android SDK.

El `.apk` queda disponible para descargar en **Artifacts → `pdfcraft-reader-arm64-apk`**.
