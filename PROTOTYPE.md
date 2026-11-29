# Police Chief Assistant v0.1.0

Android 14+ capture diagnostic using Kotlin, Compose, MediaProjection and a foreground service. No internet permission, frame persistence, OCR, AI or automated game interactions. Select only Police Chief in the Android consent dialog. Android controls whether capture is available; a protected window may yield blank content. The counter confirms delivery of images, not successful recognition of the game.

## Build
JDK 17, Gradle 8.9, Android SDK 35. Run `gradle :app:assembleDebug`. GitHub Actions builds the debug APK and uploads it as an artifact. Debug signing keys can differ across CI runs; uninstall the previous debug APK before installing an incompatible update (this clears its data). No persistent signing key is included.

## Phone test
Install the debug APK from the Actions artifact, open the app, grant overlay and notification permissions if desired, start capture and select Police Chief. Confirm the frame counter increases. Stop using the overlay, app or system capture controls. Revoke permission if needed. Do not capture other apps or sensitive screens. No frame leaves the device. This prototype is not an endorsed game integration; check game rules before use.

## Known limitations
No compile/device test was possible in the authoring environment. The first CI run is the compilation check. No claim of successful build or recognition is made. OAuth/API integration is intentionally deferred.
