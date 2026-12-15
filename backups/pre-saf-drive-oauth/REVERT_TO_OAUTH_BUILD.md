# Revert Backup: Pre-SAF Google Drive OAuth Build

This folder preserves the exact Google Drive OAuth Online Disk UI and configuration from before Folio switched to the zero-setup regular-user **Android SAF + Google Drive App** experience.

Because this folder sits outside `app/src/`, Gradle never compiles these backup files and they add **0 bytes** to your APK.

## What Was Backed Up

- `LegacyOAuthDriveView.kt.bak` — Original `DisconnectedDriveDiskView`, `DriveAndroidOAuthSetupCard`, and `OAuthCopyFieldRow` composables from `app/src/main/java/com/example/ui/screens/GoogleDrivePanel.kt`.
- `GoogleDriveAuthManager.kt.bak` — Full pre-change `app/src/main/java/com/example/network/GoogleDriveAuthManager.kt` (including `CLOUD_PROJECT_ID`).

> Note: All underlying OAuth Drive REST client methods (`GoogleDriveDiskClient.kt`, `GoogleDriveViewModel.kt` mount/browse/upload/download methods, and the connected disk view in `GoogleDrivePanel.kt`) were intentionally kept intact so reverting takes less than a minute.

## How to Revert to the OAuth Mounted-Disk Build

### Option 1: Revert via Git / GitHub (Fastest)
If you pushed the previous build to GitHub, revert the SAF migration commit directly:
```bash
git log --oneline -n 5
git revert <commit-hash>
```

### Option 2: Manual Restore from This Backup
1. **Restore `GoogleDriveAuthManager.kt`**:
   Copy `backups/pre-saf-drive-oauth/GoogleDriveAuthManager.kt.bak` over `app/src/main/java/com/example/network/GoogleDriveAuthManager.kt`.
2. **Restore the OAuth Mount UI in `GoogleDrivePanel.kt`**:
   - Re-add the imports for `GoogleDriveAuthManager`, `Icons.Rounded.CloudDone`, `Icons.Rounded.ContentCopy`, `Icons.Rounded.Key`, `LocalClipboardManager`, `LocalContext`, `AnnotatedString`, and `FontFamily` if removed.
   - Replace `RegularUserGoogleDriveView(...)` in `app/src/main/java/com/example/ui/screens/GoogleDrivePanel.kt` with `DisconnectedDriveDiskView`, `DriveAndroidOAuthSetupCard`, and `OAuthCopyFieldRow` from `backups/pre-saf-drive-oauth/LegacyOAuthDriveView.kt.bak`.
3. **Re-enable silent OAuth reconnect on startup**:
   - In `app/src/main/java/com/example/viewmodel/GoogleDriveViewModel.kt`, uncomment `trySilentReconnect()` inside `init { ... }`.
4. **Restore Drive chip labels (optional)**:
   - In `app/src/main/java/com/example/ui/components/BrowserChrome.kt`, change `"Cloud Drive"` back to `"Online Disk"` and `"Send via Drive"` back to `"Connect to upload"`.
5. Rebuild the APK normally (`./gradlew assembleDebug` or push to GitHub Actions).
