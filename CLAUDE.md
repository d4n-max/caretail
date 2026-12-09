# CareTail

Local-first Android pet-care tracker: pet profiles, care reminders with local notifications, health diary, document records and care-history export. Live on Google Play under `com.caretail.app` (version 1.1.1, versionCode 11). Freemium with Google Play Billing subscriptions. It is a care-organisation tool, not veterinary advice.

`README.md` is the product overview. `docs/` holds one spec per feature (PRD, PREMIUM, DATABASE, NOTIFICATIONS, EXPORT_REPORT, BILLING_SETUP, BILLING_TEST_PLAN, PLAY_COMPLIANCE, RELEASE_SIGNING, QA_CHECKLIST and more). Read the relevant doc before changing a feature, and update it in the same change.

## Stack
- Kotlin, Java 17, Gradle (Kotlin DSL), compileSdk/targetSdk 36, minSdk 24
- Jetpack Compose, Material 3, Navigation Compose, ViewModels
- Room + DataStore for local persistence; coroutines
- Firebase Auth (optional Google sign-in via Credential Manager) and Firebase Analytics
- Google Play Billing and In-App Review
- JUnit 4 unit tests

## Layout
- `app/src/main/java/com/caretail/app/`: `ui/` (screens + view models), `data/` (Room, repositories), `domain/`, `reminders/` (alarms, notifications), `billing/` (plans, limits, entitlement), `auth/`, `analytics/`, `export/`, `review/`
- `app/src/test/java/com/caretail/app/`: unit tests for auth, billing and review logic
- Repository root also contains a Remotion/React workspace (`src/`, `public/`, `package.json`) used only to render marketing videos. It is not part of the Android app; ignore it for app work.
- `caretail/` (nested folder) is an old stray clone of this same repo, tracked as a gitlink. Do not edit it or treat it as source.

## Commands (Windows PowerShell)
- `.\gradlew.bat :app:testDebugUnitTest`
- `.\gradlew.bat :app:lintDebug`
- `.\gradlew.bat :app:assembleDebug`
- `.\gradlew.bat :app:bundleRelease`: needs signing (see below)

Run unit tests, lint and a debug build before calling a change done.

## Premium rules (see docs/PREMIUM.md)
- Free: 1 pet, 5 active reminders, 5 diary entries, 3 document records. Completed reminders don't count toward the limit.
- Premium: unlimited records, monthly/yearly repeats, report export.
- After a downgrade, users keep access to every record they already created. Never lock or delete existing data.
- The free tier must stay genuinely useful. Don't move basic health tracking behind the paywall.

## Secrets and release
- `app/google-services.json`, `keystore.properties`, `*.jks`/`*.keystore` are git-ignored and must never be committed or printed. `app/google-services.example.json` is the placeholder shape.
- Signing keys live outside the repo. Never build or upload a release, bump `versionCode` or touch Play Console configuration without Daniel's explicit go-ahead.
- Analytics events describe product actions only, never pet-record content (see docs/ANALYTICS.md).

## Known limitations
- No cloud sync or backup; data lives on the device.
- No server-side purchase-token verification.
- Repeat alarms fire, but the stored Room due date is not advanced afterwards.
