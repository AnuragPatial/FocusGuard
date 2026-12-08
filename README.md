# FocusGuard — Native Android Screen-Time & Short-Form Video Controller

FocusGuard is an offline-only native Android digital wellbeing application built with Kotlin, Jetpack Compose, Material Design 3, Room Database, DataStore, `UsageStatsManager`, and `AccessibilityService`.

## Core Capabilities

- **Automatic Per-App Protection**: Discovers installed user-facing applications via targeted manifest `<queries>` (without `QUERY_ALL_PACKAGES`) and applies independent default rules: **120-minute daily limit**, **15-minute continuous usage reminders** (allowing continued usage), and automatic **local midnight reset**. Newly installed apps receive default rules automatically via `PackageInstallReceiver`. Essential system services, emergency dialer, default launcher, Android Settings, and FocusGuard itself remain excluded.
- **Strict Shared Short-Form Video Control**: Independently detects **Instagram Reels** (`com.instagram.android`) and **YouTube Shorts** (`com.google.android.youtube`) under a shared **15-minute** continuous allowance:
  - Compact `TYPE_ACCESSIBILITY_OVERLAY` banner + notification warnings at **13 minutes** and **14 minutes**.
  - Automatic exit at **15 minutes** followed by a non-bypassable **5-minute cooldown**.
  - Normal Instagram (Messages, Feed, Profile) and standard YouTube videos remain allowed within their daily app limits.
  - Brief app switches preserve the shared short-form timer; the session resets only after an uninterrupted 5-minute break away from all short-form content.
- **Modular Multi-Signal Content Detection & Failure Diagnostics**: `InstagramReelsDetector`, `YouTubeShortsDetector`, and `ForegroundAppDetector` evaluate multiple corroborating structural signals and report `NORMAL_CONTENT`, `SHORT_FORM_CONTENT`, or `UNKNOWN_CONTENT` with explicit failure reasons (`NODE_TREE_UNAVAILABLE`, `NO_VISIBLE_NODES`, `INSUFFICIENT_SIGNALS`, `UNRECOGNIZED_LAYOUT`).
- **Developer Test Mode & Local Diagnostics**: Accessible via **Settings → Developer Tools** without cluttering the main navigation:
  - **Developer Test Mode** temporarily overrides runtime durations to **2m daily · 1m reminder · 2m shared short-form (60s/90s warnings) · 1m break** without erasing saved production limits.
  - **Local Diagnostics** displays live Accessibility Service status, foreground app & classification, event-driven next scheduled boundary check, content detection failure reasons, live session counters, and recent restriction events.
- **Deterministic State Machine**: Strict priority ordering (`PROTECTION_DISABLED` → `IDLE` → `DAILY_LIMIT_REACHED` → `SHORT_FORM_BLOCKED` → `SHORT_FORM_WARNING` → `REMINDER_REQUIRED` → `ACTIVE`) using monotonic `SystemClock.elapsedRealtime()` and idempotent `UsageStatsManager` reconciliation.
- **Strict Mode**: Delays all increases to global or individual app limits until local midnight while applying decreases immediately.

## Privacy & Offline Architecture

- **Zero `INTERNET` permission** declared in `AndroidManifest.xml` (verified by automated tests and GitHub Actions CI).
- **100% local persistence** via Room SQLite (`focusguard_local.db`) and Preferences DataStore (`focusguard_settings`) with `android:allowBackup="false"`.
- **No Firebase, no cloud sync, no accounts, no ads, no external AI APIs.**
- **Zero Sensitive Accessibility Storage**: Inspects only structural view IDs, class names, selection/scroll flags, and sanitized short control labels (<= 42 chars, stripping digits/emails/multi-line text); `node.text` is never read and raw nodes are never stored. See [PRIVACY_POLICY.md](PRIVACY_POLICY.md).

## Documentation & Distribution

- [Installation Guide](docs/INSTALLATION.md) — APK verification, ADB install, Android 13+ restricted settings, and OEM battery guidance.
- [Physical Android Device Test Checklist](docs/PHYSICAL_DEVICE_TEST_CHECKLIST.md) — Pass/fail validation suite for real Android hardware.
- [Privacy Policy](PRIVACY_POLICY.md) — Plain-language offline privacy and Accessibility Service disclosure.
- [GitHub Releases & Signed Build Guide](docs/RELEASE_CHECKLIST.md) — Zero-credential release signing (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) and CI release workflow (`.github/workflows/release.yml`).

## Build & Automated Testing

Run local JVM tests covering all 15 core scenarios, Developer Test Mode, detection failure reasons, and privacy invariants:

```bash
./gradlew :app:testDebugUnitTest --tests "com.example.FocusGuardScenariosTest" --tests "com.example.FocusGuardValidationAndPrivacyTest" --tests "com.example.ExampleUnitTest"
```

Run the full test suite including Robolectric (requires network access or a cached Robolectric `android-all` SDK 36 JAR):

```bash
./gradlew :app:testDebugUnitTest
```

Build an installable debug APK:

```bash
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.
