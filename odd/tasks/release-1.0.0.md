# Release 1.0.0 — PDFReader
Rename the repository to the app name, turn the README into a user-facing presentation (EN + ES), ship the first signed release v1.0.0 on GitHub and prepare the Google Play publication.
Branch: feat/release-1.0.0 (from main 1c256a0). Previous feature: odd/tasks/pdfcraft-libre.md.

## Specs
- S1: "aprovecha a cambiar el nombre del repo por el nombre de la app." Answer: "PDFReader" → github.com/Scag95/PDFReader (old URL redirects).
- S2: "luego vamos a organizar el github para que el readme se vea como una presentación de la app a los usuarios ." Answer: "Inglés + Español" → README.md in English presenting the app to users (screenshots, features, download, privacy, credits) + README.es.md in Spanish; build/developer notes move out of the README.
- S3: "configuremos también el primer release de la versión 1.0.0 en github" → versionName 1.0.0, signed release APK attached to GitHub release v1.0.0. Answer on merge: "Sí, merge y publicar release" (parent merges the release PR into main, tags v1.0.0 and publishes the release).
- S4: Signing answer: "Creala vos, fuera del repo" → upload keystore generated outside the repository (~/.android-keys), never committed; build reads it from a properties file outside the repo / environment; Play App Signing holds the app signing key.
- S5: "luego la publicamos en play store" Answer: Play Console account "Todavía no" → prepare everything (signed AAB, store listing EN/ES, graphics, screenshots, privacy policy URL, data safety and content rating answers) plus a step-by-step guide; the account creation and the upload in Play Console are the user's.
- S6: License answer: "Apache-2.0" → LICENSE file for the app code; pdfcraft keeps its own MIT OR Apache-2.0 notice.

## Tasks
- [x] T1 (S1) Rename repo to PDFReader (gh repo rename), update git remote and repo description — inline — no commit (GitHub settings)
- [x] T2 (S3, S4, S6) Release build: drop the copy of the pdfcraft lion PNG into legacy mipmaps (build-local.sh + CI; trademark, adaptive icon covers minSdk 26), versionName 1.0.0 / versionCode 7, release signingConfig from a keystore outside the repo (debug fallback when absent), upload keystore in ~/.android-keys, signed APK + AAB for arm64-v8a, armeabi-v7a, x86_64; LICENSE Apache-2.0 — inline — Risk: item 2 + 5 → verify — commit 8fe98a7
- [x] T3 (S2) README.md (EN) + README.es.md presentation with screenshots (docs/screenshots), docs/DEVELOPMENT.md for build notes — inline + worker (screenshots) — commit 24e967e
- [x] T4 (S5) Play Store kit under docs/play-store/: listing EN/ES, privacy policy (docs/PRIVACY.md), 512 px icon, 1024×500 feature graphic, data safety + content rating answers, step-by-step publishing guide — inline — commit e566d83
- [ ] T5 (S3) PR → merge into main, tag v1.0.0, GitHub release with signed APK and notes — inline

## Log
- L1: "vale, aprovecha a cambiar el nombre del repo por el nombre de la app. luego vamos a organizar el github para que el readme se vea como una presentación de la app a los usuarios . configuremos también el primer release de la versión 1.0.0 en github, luego la publicamos en play store"
- L2: Answers: repo "PDFReader"; README "Inglés + Español"; firma "Creala vos, fuera del repo"; Play Console "Todavía no"; licencia "Apache-2.0"; merge "Sí, merge y publicar release". CI build-apk on PR #4 passed after merge (1c256a0).
- L3: T1 repo renamed to Scag95/PDFReader (remote updated, description set). T2: Play requires targetSdk 36 for new apps since 2026-08-31 → compileSdk/targetSdk 36; user authorized writes outside the repo ("Sí, las tres"): SDK platform 36, rustup target armv7-linux-androideabi, upload keystore ~/.android-keys/pdfreader-upload.{jks,properties} (RSA 4096, 30 years, chmod 600; SHA-256 6C:5C:C3:A7:…:23:4A). Build copied the pdfcraft lion PNG into legacy mipmaps → removed (minSdk 26 uses the adaptive icon). Release APK+AAB: signer = upload key, 1.0.0 (7), target 36, arm64-v8a/armeabi-v7a/x86_64, zipalign -P 16 OK, AAB jarsigner verified, no launcher PNG in the APK. JVM 185/185, lint OK. gentle-ai-verify unavailable (background-subagents policy off; not retried) → checks run inline: no key material committed, placeholders only in docs. Risk: item 2 + item 5.
- L4: T3/T4: README.md + README.es.md, docs/PRIVACY.md, icon, 7 screenshots (worker, demo status bar), Play listing EN/ES (title 29/24 chars, short 65/68), icon 512, feature graphic 1024x500, data safety (no data), content rating, PUBLISHING.md (account, closed test 12 testers/14 days, production). Slice: 3 commits ≈750 lines on feat/release-1.0.0.
