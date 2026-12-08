# FocusGuard Privacy Policy

**Effective Date:** December 8, 2026

FocusGuard is designed from the ground up as a strictly offline, local-only Android digital wellbeing application.

## 1. No Internet Access & No Data Collection

- FocusGuard **does not declare or use `android.permission.INTERNET`**.
- The application **cannot** transmit any data off your device.
- FocusGuard does not use cloud storage, Firebase, analytics SDKs, crash reporters, advertising networks, external AI services, or user accounts.

## 2. How Permissions Are Used Locally

### Usage Access (`PACKAGE_USAGE_STATS`)
- Used solely on-device to measure foreground application duration and reconcile daily screen-time totals accurately without double-counting.

### Accessibility Service (`BIND_ACCESSIBILITY_SERVICE`)
- Used solely on-device to:
  1. Identify the active foreground application package.
  2. Distinguish Instagram Reels (`com.instagram.android`) and YouTube Shorts (`com.google.android.youtube`) from normal browsing using structural UI metadata.
  3. Display non-blocking `TYPE_ACCESSIBILITY_OVERLAY` reminder/warning banners and trigger global Back/Home actions when a user-configured limit is reached.
- **Strict Scope Limitation**: FocusGuard inspects only view resource IDs, view class names, navigation selection/scroll flags, and sanitized short control labels (<= 42 characters, excluding digits/emails/multi-line text).
- **Zero Sensitive Content Access**: FocusGuard **never** reads `AccessibilityNodeInfo.text` (such as chat messages, emails, search queries, or passwords), **never** captures screenshots or audio, and **never** persists raw accessibility node trees to disk.

### Notifications (`POST_NOTIFICATIONS`)
- Used solely on-device to deliver 15-minute continuous reminders, 13-/14-minute short-form warnings, active restriction notices, and disabled-protection alerts.

## 3. Local Storage & Data Deletion

- Daily usage totals, per-app limits, short-form session counters, preferences, and local audit events (reminders, blocks, completed breaks) are stored strictly in private app storage (Room SQLite database and Jetpack DataStore) with `android:allowBackup="false"`.
- Recent content-detection diagnostic traces exist strictly in volatile memory (capped at 30 non-sensitive entries) and are discarded when cleared or when the process exits.
- You can permanently erase all FocusGuard data at any time via **Android Settings → Apps → FocusGuard → Storage & cache → Clear storage**, or by uninstalling FocusGuard.

## 4. Contact & Open Inspection

Because FocusGuard collects no personal information and runs entirely offline, no external data deletion requests are required. Users and reviewers may audit the source code, `AndroidManifest.xml`, and automated privacy verification tests directly in the project repository.
