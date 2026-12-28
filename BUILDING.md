# Building Supremo-Music Radio 1.0.1

The Android project is generated in GitHub Actions, as it was in the original v1.0 repository.

1. Commit and push the contents of this folder to the repository's `main` branch (or run the workflow manually from **Actions → Build Supremo-Music Radio Android APK → Run workflow**).
2. Open the completed workflow run.
3. Download the artifact named **Supremo-Music-Radio-v1.0.1-APK**.
4. Install `app-debug.apk` on the Android phone. On the first Play action, allow notifications so the playback notification and controls are visible.

The workflow creates the Capacitor Android project, inserts the native foreground playback service and Media3 dependency, then builds the APK. The `android/` directory is generated during the build and is intentionally not committed.

The Android SDK setup uses `android-actions/setup-android@v4` and installs `platform-tools`; it does not request the retired SDK `tools` package.

Minimum supported Android version: **Android 6.0 (API 23)**, required by the Media3 version used in this build. The original Capacitor 6 default (API 22) is raised automatically by the workflow.

## Playback changes

Android playback is performed by `RadioPlaybackService` using AndroidX Media3 ExoPlayer. The WebView is only responsible for the original interface and now-playing metadata. Browser playback remains available as a fallback outside the Android app.

## Version

Application version: **1.0.1** (version code 2)

Media3 dependency: **1.11.2**.
