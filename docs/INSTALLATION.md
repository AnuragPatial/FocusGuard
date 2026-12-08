# Installing FocusGuard on Android

FocusGuard operates 100% offline with zero internet permissions. Follow these steps to install and enable system-level screen-time protection on an Android device (Android 7.0 / API 24 or higher).

## 1. Verify & Install the APK

### Option A: Direct Installation from GitHub Releases
1. Download `FocusGuard-vX.Y.Z-release.apk` (or `app-debug.apk` for internal QA) and `SHA256SUMS.txt` from the GitHub Releases page.
2. Verify file integrity before installing:
   ```bash
   sha256sum -c SHA256SUMS.txt
   ```
3. On your Android device, tap the downloaded APK file. If prompted, allow installation from your browser or file manager under **Install unknown apps**.

### Option B: Install via ADB (Recommended for Device Validation)
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 2. Enable Android 13+ Restricted Settings (Sideloaded APKs)

Starting with Android 13, Android restricts sideloaded apps from enabling Accessibility Services until explicitly unlocked:

1. Open Android **Settings → Apps → FocusGuard**.
2. Tap the **⋮** menu icon in the top-right corner.
3. Tap **Allow restricted settings** and authenticate with your PIN/biometrics.

*(This step is not required when installed via Google Play.)*

## 3. Complete FocusGuard Guided Setup

Launch FocusGuard and follow the 4-step setup wizard:

1. **Usage Access**: Tap **Open Usage Access Settings**, select **FocusGuard**, and enable **Permit usage access**.
2. **Accessibility Service**: Tap **Open Accessibility Settings**, select **FocusGuard Protection Service**, and turn it **On**.
3. **Notifications**: Tap **Allow Notifications** to receive 15-minute continuous reminders, 13-/14-minute short-form warnings, and disabled-protection alerts.

## 4. Recommended OEM Battery Settings

To prevent aggressive OEM task killers from stopping the Accessibility Service in the background:

- **Google Pixel / Stock Android**: Settings → Apps → FocusGuard → App battery usage → **Unrestricted**.
- **Samsung One UI**: Settings → Apps → FocusGuard → Battery → **Unrestricted**.
- **Xiaomi / MIUI / HyperOS**: Settings → Apps → Manage apps → FocusGuard → Battery saver → **No restrictions**, and enable **Autostart**.
- **OnePlus / OxygenOS / Oppo**: Settings → Apps → FocusGuard → Battery usage → enable **Allow background activity**.
