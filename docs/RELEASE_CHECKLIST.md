# GitHub Releases & Signed Build Guide

FocusGuard builds signed Release APKs and Android App Bundles (AABs) without storing any signing credentials in the repository.

## 1. Generate an Upload Keystore (One-Time Setup)

Run this locally outside the Git repository (never commit `.jks` files or passwords):

```bash
keytool -genkeypair -v \
  -keystore focusguard-upload.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias upload
```

## 2. Configure GitHub Repository Secrets

In your GitHub repository under **Settings → Secrets and variables → Actions**, add:

| Secret Name | Value |
| :--- | :--- |
| `SIGNING_KEYSTORE_BASE64` | Base64-encoded contents of `focusguard-upload.jks` (`base64 -w 0 focusguard-upload.jks`) |
| `SIGNING_STORE_PASSWORD` | Keystore password |
| `SIGNING_KEY_ALIAS` | Private key alias (defaults to `upload`) |
| `SIGNING_KEY_PASSWORD` | Password for the signing key in that keystore |

For an existing app, reuse its original signing keystore. Run `keytool -list -keystore focusguard-release.jks` locally and enter the store password at the prompt. Use that password for `SIGNING_STORE_PASSWORD` and the listed private key alias for `SIGNING_KEY_ALIAS` (for example, `focusguard`).

## 3. Local Signed Release Build (Without Embedded Credentials)

Export credentials into your shell environment (never edit `app/build.gradle.kts` to hardcode them):

```bash
export KEYSTORE_PATH="/absolute/path/to/focusguard-upload.jks"
export KEY_ALIAS="upload" # Replace with the alias in your keystore
export STORE_PASSWORD="your-store-password"
export KEY_PASSWORD="your-key-password"

./gradlew :app:assembleRelease :app:bundleRelease
```

Outputs:
- Signed APK: `app/build/outputs/apk/release/app-release.apk`
- Signed AAB (Google Play): `app/build/outputs/bundle/release/app-release.aab`

## 4. Publishing a GitHub Release

1. Complete the [Physical Android Device Test Checklist](PHYSICAL_DEVICE_TEST_CHECKLIST.md) on real hardware.
2. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
3. Tag and push a semantic version release:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
4. The `.github/workflows/release.yml` workflow automatically verifies zero `INTERNET` permission, runs tests, builds signed APK & AAB artifacts, computes `SHA256SUMS.txt`, and publishes the GitHub Release.
