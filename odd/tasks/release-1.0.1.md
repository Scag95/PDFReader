# Release 1.0.1 — PDFReader full logo + Ko-fi
Branch: feat/release-1.0.1 (from main e366ff7). Previous feature: odd/tasks/release-1.0.0.md.
Full PDF / READER logo on the store, splash and Ajustes header; Ko-fi tip link in app and on GitHub; version 1.0.1.

## Specs
- S1: Logo: "3. hay que hacerlo." — answering the proposal "Opcional: el logo completo con el texto «PDF / READER» para la ficha de la tienda, la pantalla de inicio y el encabezado de Ajustes." Source: direction 2 «Libro abierto» (design/pdfcraft-libre/13-logo-propio.html, symbol b-full), primary colour black; lettering converted to paths with Montserrat (OFL), as decided in odd/tasks/pdfcraft-libre.md (S26, next steps).
- S2: Ko-fi: "tengo una duda. puedo poner un enlace de kofi para donaciones? va en contra de la play store?" Answer: "También en la app ahora". Conditions (Google Play Payments policy, peer-to-peer tips): the tip grants nothing in the app; wording avoids «donación»/«donar» ("Invitame un café"/"Buy me a coffee"); link also in README.md, README.es.md and .github/FUNDING.yml.
- S4: "Quiero hacer otro cambio a la app, pon como color por defecto el dynamic color" → AppPalette.DEFAULT = Color dinámico (Material You); below Android 12 it is drawn as Arena; users who already chose a palette keep it.
- S3: Ships as 1.0.1 (versionCode 8) so the Play upload already includes S1 and S2.

## Tasks
- [x] T1 (S1) Full logo asset: generator script (Montserrat → paths), docs/assets/logo-full.svg, Android vector drawables (full lockup, wordmark) with a theme-aware ink colour — inline — commit e295337
- [x] T2 (S1) Ajustes header shows the full logo, tinted for light/dark — inline — commit e295337
- [x] T3 (S1) Splash (Android 12+ attributes, no new dependency): paper icon background, book mark, PDF / READER branding image — inline — commit e295337
- [x] T4 (S1) Store feature graphic with the lockup (SVG + PNG), README headers use the logo — inline — commit e295337
- [x] T5 (S2) Ko-fi: Ajustes › Acerca de row (4 languages), README.md / README.es.md, .github/FUNDING.yml — inline — see L8
- [x] T7 (S4) Default palette = Color dinámico (PaletteLogic.kt + PaletteLogicTest) — inline — see L6
- [x] T6 (S3) versionName 1.0.1 / versionCode 8, tests, build, E2E on emulator, commit — inline — PR/release: user's decision

## Log
- L1: "vale, guarda una copia de las keys en la carpeta de OneDrive, ahí siempre van a estar seguras. o donde me recomiendas? 2. Estoy en el proceso de crear la cuenta. 3. hay que hacerlo. 4. realiza la limpieza. 5. tengo una duda. puedo poner un enlace de kofi para donaciones? va en contra de la play store?"
- L2: Answers: keys "Archivo cifrado en OneDrive (Recomendado)" (gpg AES-256, passphrase typed by the user; command handed over, not run by the agent); Ko-fi "También en la app ahora". Cleanup done: worktree ../PdfReader-t5 removed (clean), 7 local and 6 remote merged feat/* branches deleted. Explorer map: b-full is live system-ui text (no paths yet); splash has no windowSplashScreen* attributes; Ajustes header = AppHeaderCard (SettingsScreen.kt:259) drawing launcher layers; feature graphic = hand-written SVG with "PDFReader" text.
- L3: T1: scripts/logo/build_logo.py (fonttools via uv; Montserrat[wght].ttf from google/fonts, weights 500/800 for PD/F, 400 for READER; textLength 186 spacing as in b-full) → docs/assets/logo-full.svg (+ -dark), drawable/logo_full.xml, drawable/logo_wordmark.xml with @color/logo_ink (black / #EDE7E0 night); render checked against the design. T2: AppHeaderCard shows logo_full (56 dp) tinted onPrimaryContainer + tagline; app_brand kept as content description. T3: values-v31 / values-night-v31 themes add windowSplashScreen* (no core-splashscreen dependency). T4: feature graphic regenerated from the script (lockup centred + tagline, Montserrat via fontconfig), PNG 1024x500 RGB; READMEs use a <picture> logo with a dark-mode variant; docs/DEVELOPMENT.md "Logo" section. T6: versionName 1.0.1 / versionCode 8.
- L4: E2E emulator-5556 (API 35): splash shows the book on paper + PDF / READER branding; Ajustes header logo correct in light and dark. JVM 185/185, lint OK (VectorPath ignored on the generated logos). Commit e295337.
- L5: "Quiero hacer otro cambio a la app, pon como color por defecto el dynamic color". RED: 3 PaletteLogicTest failures; GREEN after DEFAULT = DINAMICO; JVM 187/187.
- L6: T7 E2E: fresh install (pm clear) on emulator-5556 API 35 opens with «Dynamic color» selected and the wallpaper-derived (blue) scheme.
- L7: Ko-fi URL: "https://ko-fi.com/scag95" + "Ayudame luego a personalizar mi cuenta de kofi." Review review-d117292a3c58ff95 approved (advisory R2-001..R3-003); R3-001/R2-001 addressed: v31 window and splash backgrounds use system_neutral1_10 / _900 (Color dinámico background) instead of Arena.
- L8: T5 E2E emulator-5556: Ajustes › About shows «Buy me a coffee · Support development on Ko-fi»; tap opens Chrome at https://ko-fi.com/scag95. Splash/window now on the dynamic neutral background. JVM 187/187, lint 0 errors. App 1.0.1 (8).
- L9: Slice: 4 commits, ~417 authored lines (1b67b44, e295337, 58f8732 reviewed+approved review-d117292a3c58ff95; 37d259a assessed medium, review not due). One PR is fine (slightly over 400; logo assets are generated). Push, PR, merge and release v1.0.1: user's decision.
- L10: "Quiero que el kofi sea una pagina de desarrollador no solo de la app. mi usuario es Scag95, puedes olvidate de ATR." Answer on scope: "Sí, todo a Scag95" → NOTICE, README.md, README.es.md, docs/PRIVACY.md, docs/play-store/PUBLISHING.md and listing.md say Scag95 instead of ATR (applicationId com.atrpdf.reader unchanged: it is permanent once on Play).
