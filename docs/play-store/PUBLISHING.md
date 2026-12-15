# Publishing PDFReader on Google Play — step by step

Everything the store needs is in this folder (`listing.md`, `graphics/`) plus `docs/screenshots/` and the signed bundle. The steps below are the ones only the account owner can do.

## 0. Before you start

- Signed bundle: `./scripts/build-local.sh --bundle arm64-v8a armeabi-v7a x86_64` → `android/app/build/outputs/bundle/release/app-release.aab` (also attached to each GitHub release as `PDFReader-<version>.aab`; GitHub Actions only builds an unsigned-for-Play arm64 APK as a compile check).
- Upload key: `~/.android-keys/pdfreader-upload.jks` + `pdfreader-upload.properties`. **Back both up now** (password manager / encrypted drive). Never commit them.
- Upload key SHA-256: `6C:5C:C3:A7:FB:CC:FA:EA:EC:BF:E9:E3:9D:05:80:20:AB:6B:D6:20:45:F9:3E:E9:96:FC:FD:B3:D9:A0:23:4A`

## 1. Create the developer account (once)

1. Go to https://play.google.com/console/signup with the Google account that will own the app.
2. Choose **Personal** account (or Organization if you have a registered company; that needs a D-U-N-S number).
3. Pay the one-time **USD 25** fee.
4. Complete **identity verification** (government ID) and verify a contact email and phone. This can take a few days.
5. Developer name shown in the store: **Scag95**.

## 2. Create the app

1. Play Console → **Create app**.
2. App name `PDFReader: Editor & PDF Tools`, default language **English (United States)**, **App**, **Free**.
3. Accept the declarations.

## 3. Set up the app (Dashboard → "Set up your app")

Copy answers from `listing.md`:

- **Privacy policy:** `https://github.com/Scag95/PDFReader/blob/main/docs/PRIVACY.md`
- **App access:** all functionality available without restrictions.
- **Ads:** No.
- **Content rating:** questionnaire → Utility/Productivity, answer No everywhere.
- **Target audience:** 13+ (13–15, 16–17, 18+).
- **Data safety:** no data collected or shared.
- **Government / financial / health apps:** No.
- **Store listing:** name, short and full description (English), icon, feature graphic, phone screenshots (`docs/play-store/screenshots/`), and optionally foldable screenshots (`docs/play-store/foldable/`, see `listing.md`). Add the Spanish translation under **Store presence → Store listings → Add translation**.
- **Category:** Productivity. Contact email: required.

## 4. Closed test (required for new personal accounts)

Personal accounts created after November 2023 must run a **closed test with at least 12 testers opted in for 14 continuous days** before they can apply for production.

1. **Testing → Closed testing → Create track**.
2. **App signing:** accept **Play App Signing** (Google generates and keeps the app signing key; your key is the upload key).
3. **Create release** → upload `app-release.aab` → release name `<versionName> (<versionCode>)`, e.g. `1.0.3 (10)` → notes from the GitHub release.
4. Add testers (email list or Google Group) and share the opt-in link. Keep at least 12 opted in for 14 days.
5. Send for review.

## 5. Production

1. After the 14 days, Dashboard → **Apply for production** and answer the short questionnaire about the test.
2. When approved: **Production → Create release** → promote the tested release (or upload the same AAB) → **Countries:** all (or your choice) → **Review and roll out**.
3. First reviews usually take a few days.

## 6. Every update

1. Raise `versionCode` (and `versionName`) in `android/app/build.gradle.kts`.
2. `./scripts/build-local.sh --bundle arm64-v8a armeabi-v7a x86_64`.
3. Upload the new AAB to a new release in the same track. Since 1.0.3 (versionCode 10) the AAB carries the native symbol table (`BUNDLE-METADATA/com.android.tools.build.debugsymbols/`), so Play shows readable native crashes and no longer warns about missing debug symbols. The "no deobfuscation file" warning is expected: R8 is off, so there is no mapping file.

## Requirements already met

- Target API 36 (required for new apps since August 31, 2026).
- Android App Bundle, 64-bit libraries (arm64-v8a, x86_64) plus armeabi-v7a.
- Native libraries aligned to 16 KB pages.
- No permissions, no ads, no data collection.
