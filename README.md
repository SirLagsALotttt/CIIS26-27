# JoyRun Android

## Prerequisites

- Android Studio with its bundled JDK selected for Gradle.
- Android SDK Platform 37 installed through SDK Manager and an Android 17 (API 37) emulator or device with internet access.
- Access to the shared JoyRun Firebase project. The app needs a local `app/google-services.json` for `com.example.ciis2627`, and the project needs Email/Password sign-in enabled. Follow the setup below to obtain the file.

## Firebase Authentication setup

1. Ask a JoyRun project owner for access to the shared Firebase project.
2. Open the [Firebase console](https://console.firebase.google.com/) and select **JoyRun**.
3. Open **Project settings → General → Your apps**. Select the existing Android app with the package name `com.example.ciis2627` and download `google-services.json`.
4. Save the file as `app/google-services.json`, next to `app/build.gradle.kts`. Keep the original filename. Git ignores this local file. Check with `git check-ignore app/google-services.json`.
5. A project owner should enable **Email/Password** under **Authentication → Sign-in method**. If the team wants the eight-character minimum enforced on Firebase-hosted resets too, configure Firebase Authentication’s project password policy accordingly.
6. Sync Gradle in Android Studio and run the `app` configuration on an Android 17 emulator with network access. To build and run the local unit tests from PowerShell, use `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`.

The build uses the Android client configuration. Firebase Admin SDK service account keys belong in a trusted server environment.

## Emulator smoke test

1. Register with a test mailbox you control and a password of at least eight characters. Check that the temporary home greets you by name and that **Authentication → Users** shows the new account.
2. Force-stop and reopen JoyRun. It should go directly to the signed-in screen. Log out, force-stop and reopen again, and verify that it opens signed out.
3. Try an incorrect password, then sign in with the correct password. Try registering the same address again to check the duplicate-account error.
4. Log out, request a password reset for your test address, and follow the link in the email. Check spam if needed. Sign in with the new password.
5. To try the display-name recovery path, a teammate with suitable access can create a dedicated email/password test account without a display name in the Firebase console. Sign in to that account, enter a name on the temporary home, and verify the greeting. Use only dedicated test accounts for these checks.
