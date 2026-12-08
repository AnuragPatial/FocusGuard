# FocusGuard — Physical Android Device Test Checklist

Use this checklist to validate FocusGuard on real Android hardware before tagging a public release. **Do not mark any item as verified without executing it on an actual physical device.**

## Test Environment Metadata
- Device model & OEM skin: `__________________`
- Android version / API level: `__________________`
- FocusGuard build version (`debug` / `release`): `__________________`
- Instagram app version (`com.instagram.android`): `__________________`
- YouTube app version (`com.google.android.youtube`): `__________________`

---

## Phase A: Fast End-to-End Validation (Developer Test Mode)

Enable **Settings → Developer Tools → Developer Test Mode** (`2m` daily limit · `1m` reminder · `2m` shared short-form with `60s`/`90s` warnings · `1m` mandatory break). Open **Settings → Developer Tools → Local Diagnostics** between checks to inspect live telemetry.

- [ ] **A1. Onboarding & Permissions**: Fresh install opens the 4-step setup wizard. Granting Usage Access, Accessibility Service, and Notifications flips each badge to **Granted** on return, and Dashboard shows **Protection Active** (Emerald) + **Test Mode** pill (Amber).
- [ ] **A2. Continuous Usage Reminder (1m Test Mode)**: Open a non-exempt user app for 60s continuous active use. Confirm compact amber `TYPE_ACCESSIBILITY_OVERLAY` pill banner + notification appear without blocking app interaction. Confirm continued usage works.
- [ ] **A3. Daily Limit Block (2m Test Mode)**: Continue using the same app until 2m total usage. Confirm automatic exit to Home and launch of `RestrictionActivity` showing app name, reason, consumed usage, midnight countdown, and only **Return to Home** (no bypass button). Confirm pressing Back returns to Home.
- [ ] **A4. Instagram Reels Detection & Auto-Exit**: Open Instagram Reels. Confirm **Local Diagnostics** shows `SHORT_FORM_CONTENT` (`INSTAGRAM_REELS`) with >= 2 matched signals. Confirm compact warning banner + notification at `60s` and final warning at `90s`.
- [ ] **A5. Shared Reels + Shorts Session (No Bypass by Switching)**: Watch Instagram Reels for 60s, briefly switch to another app for 15s, then open YouTube Shorts for 60s. Confirm `SHORT_FORM_BLOCKED` triggers at 120s combined total, automatically exits Shorts, and enforces a 1m cooldown.
- [ ] **A6. Cooldown Re-Entry Lock & Normal App Access**: During the 1m cooldown, verify reopening Instagram Reels or YouTube Shorts is blocked immediately, while Instagram Direct Messages / Home Feed and normal long-form YouTube videos remain usable (within their daily limit).
- [ ] **A7. Full Break Reset**: Stay completely out of Reels and Shorts for the full 1m cooldown. Re-open Shorts and confirm session resets to 0 and **Breaks Done** increments by 1 in Analytics & Diagnostics.
- [ ] **A8. Non-Destructive Mode Restore**: Disable **Developer Test Mode** in Settings. Verify custom per-app limits and production defaults (`120m` / `15m` / `15m` / `5m`) restore untouched.

---

## Phase B: Content Detection Accuracy & Failure Diagnostics

- [ ] **B1. Normal YouTube Video**: Watch a standard long-form YouTube video for 3+ minutes. Confirm **Local Diagnostics** reports `NORMAL_CONTENT` and short-form usage remains `0m`.
- [ ] **B2. Instagram Direct Messages**: Open an Instagram DM thread and type messages. Confirm **Local Diagnostics** reports `NORMAL_CONTENT` (`instagram_direct_messages`), zero short-form timer increment, and zero message text appears anywhere in Diagnostics.
- [ ] **B3. Unknown Layout Diagnostics**: If Instagram or YouTube ships a changed UI screen where < 2 signals match, confirm **Local Diagnostics** displays `UNKNOWN_CONTENT` along with the explicit `DetectionFailureReason` (`NODE_TREE_UNAVAILABLE`, `NO_VISIBLE_NODES`, `INSUFFICIENT_SIGNALS`, or `UNRECOGNIZED_LAYOUT`), does NOT trigger false short-form blocks, and continues enforcing app-level daily limits.

---

## Phase C: System Reliability, Persistence & Privacy

- [ ] **C1. Essential Apps Always Accessible**: Verify default launcher, Android Settings, Phone/Emergency Dialer, and FocusGuard are excluded from Applications list and never restricted.
- [ ] **C2. Newly Installed App Rule**: Install any new app from Play Store or APK. Confirm `PackageInstallReceiver` adds it automatically to **Applications** with the default `120m` daily limit.
- [ ] **C3. Device Reboot Persistence**: While an app has recorded usage and/or an active cooldown, reboot the physical device. After unlock, confirm usage counters and active restrictions persist intact.
- [ ] **C4. Midnight Rollover & Strict Mode**: Enable **Strict Mode**, increase an app limit (confirm queued for tomorrow), and verify at local `00:00` that daily usage resets to `0m` and the queued increase activates.
- [ ] **C5. Permission Revocation Alert**: Disable FocusGuard in Android Accessibility Settings. Confirm Dashboard immediately transitions to **Protection Disabled** (Red) with a 1-tap restore button and posts a disabled-protection alert.
- [ ] **C6. Zero Network Traffic & Battery Check**: Confirm Android App Info → Permissions shows **no network/internet permission**. Observe battery usage over 24 hours and confirm **Local Diagnostics → Next Scheduled Check** reflects event-driven scheduling rather than continuous high-frequency polling.
