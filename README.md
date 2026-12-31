# SNIPER MACRO

Offline Android macro configuration and push-button demonstration app built with Kotlin and Jetpack Compose.

## Build

Open this directory in Android Studio with Android SDK 35 and JDK 17 installed, then build the `app` configuration. The project uses Android Gradle Plugin 8.7.3 and Kotlin 2.0.21. No network permission, ad SDK, or background service is included.

## Features

- Dashboard with transient press and release demonstration button.
- Create, edit, and delete local macro configurations.
- Sequence steps with per-step delay, default delay, and repeat count.
- Import/export JSON through Android's document picker.
- Saved configurations remain on device using app-private preferences.

Macro configurations are descriptive offline presets. The app does not inject input into other apps.

## Build APK with GitHub Actions

The workflow in `.github/workflows/build.yml` runs on pushes and pull requests targeting `main` or `master`, and can also be started manually from the Actions tab. It installs Temurin JDK 17, Gradle 8.9, and Android SDK 35, then builds `:app:assembleDebug`. Gradle dependencies are cached by `gradle/actions/setup-gradle`.

This project currently has no Gradle wrapper files. The workflow installs Gradle 8.9 directly, so no Android SDK or Gradle installation is needed in Termux. A successful run publishes `app-debug.apk` as the `sniper-macro-debug-apk` artifact. Build logs are also uploaded, including for failed builds.

### Push the project to GitHub

Create an empty repository on GitHub without initializing it with a README, license, or `.gitignore`. Then, from this project directory, run:

```sh
git init -b main
git add .
git commit -m "Prepare SNIPER MACRO Android project"
git remote add origin https://github.com/YOUR_USERNAME/YOUR_REPOSITORY.git
git push -u origin main
```

Replace the remote URL with your repository URL. On GitHub, open **Actions**, select **Build Android APK**, and wait for the workflow run. Download the APK from that run's **Artifacts** section. If a build fails, inspect the Gradle step and download the `sniper-macro-build-log` artifact.
