# CareTail Google Play Compliance Preparation

## 1. App Data Model Summary

CareTail stores local pet care records for the MVP. Current local data includes pet profiles, care reminders, health diary entries, and document record metadata.

- Pet profiles: name, species, breed, gender, birth date, weight, photo URI, notes, timestamps.
- Reminders: pet link, title, reminder type, due date/time, repeat type, completion state, notes, timestamps.
- Health diary entries: pet link, entry date, mood, appetite, energy level, symptoms, notes, optional image URI, timestamps.
- Documents and records: pet link, title, document type, file URI, notes, timestamps.

## 2. Local-First MVP Explanation

The MVP is local-first. App records are stored on the user's device using the CareTail Room database. The MVP does not require a backend service to create, view, edit, or delete records.

## 3. Optional Account Sign-In In v1.1

CareTail v1.1 supports optional Google Sign-In through Firebase Authentication. The app remains usable without an account.

If a user signs in, Firebase Authentication may process Google account identifiers such as email address, display name, profile photo, and unique Firebase user ID. CareTail does not upload pet care records to cloud services in this version.

CareTail includes an in-app account deletion path:

```text
Settings > Account > Delete account
```

Users can delete only the Firebase account sign-in or explicitly choose to delete local app data too.

## 4. No Pet Data Backend Or Cloud Sync In v1.1

CareTail v1.1 does not send pet care records to CareTail servers and does not include cloud sync. Cloud backup or sync may be evaluated in a later release.

## 5. No Selling User Data

CareTail MVP does not sell user data. There is no advertising SDK or third-party data sale flow in the MVP.

## 6. No Broad Storage Permissions

CareTail should not request broad storage permissions such as `MANAGE_EXTERNAL_STORAGE` or legacy external storage permissions. Document records should rely on user-selected file URIs rather than broad device file access.

## 7. Storage Access Framework

Document picking uses Android user-mediated file selection. CareTail stores document metadata and the selected file URI in the local database. Deleting local app data removes CareTail's database record, but does not delete the original user file from device storage.

## 8. Notifications Permission

CareTail uses notification permission for care reminders. Reminder notifications are for user-created pet care reminders only.

## 9. Health Wording Limitation

CareTail organizes personal pet care data. It supports care notes, health notes, symptom journaling, care history, vet records, reminders, and documents.

CareTail does not diagnose or treat conditions, does not provide medical advice, and does not replace a veterinarian. Exported reports include the note: "This report is for personal pet care organization only and does not replace veterinary advice."

## 10. Target API Level

Google Play requires updates to target the latest Android API level within one year of its release. From 31 August 2026 that means Android 16 (API 36). The app sets `compileSdk = 36` and `targetSdk = 36` in `app/build.gradle.kts` (since versionCode 11 / 1.1.1). The Play Console "App must target Android 16" issue clears only after a bundle targeting API 36 is released to production and no older bundle targeting API 35 or lower remains active on any track.

Android 16 behavior changes checked for this target:

- Edge-to-edge is enforced and the opt-out is ignored. `MainActivity` calls `enableEdgeToEdge()`, screens use Material 3 `Scaffold` insets, and the theme no longer sets the ignored `statusBarColor` / `navigationBarColor`.
- Predictive back is on by default. The app has no `onBackPressed` overrides; back is handled by Navigation Compose and `BackHandler`.
- Orientation and resizability locks are ignored on large screens. The manifest sets no `screenOrientation` or `resizeableActivity`, so nothing changes.
- Exact alarms are not used (`setAndAllowWhileIdle`), so no `SCHEDULE_EXACT_ALARM` declaration is needed.
- `RECEIVE_BOOT_COMPLETED` is a normal permission used only to restore reminder alarms after a restart.

## 11. Data Deletion

Users can delete local CareTail records from Settings. The Delete Local Data action removes pet profiles, reminders, health diary entries, and document records from the local Room database. Existing user files referenced by document records are not deleted from device storage.

## 12. Future Work Before Release

- Add a hosted Privacy Policy URL.
- Add a hosted Terms of Use URL.
- Complete the Google Play Data Safety form using the final permission and data usage behavior.
- Publish the account deletion web URL.
- Confirm billing disclosures for Google Play Billing Premium.
- Re-check notification permission copy, account deletion, and onboarding before production release.
