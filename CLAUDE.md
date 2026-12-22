Cloudsplit: rewrite of the MoneyBuster fork (https://gitlab.com/eneiluj/moneybuster), Cospend only.

## Rewrite
- Rewrite the app with native android tools
- Enhance the design

## Build
- Modules: `:shared` (KMP core, Android target for now) and `:androidApp` (Compose UI). Versions live in `gradle/libs.versions.toml`.
- Env: `export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ANDROID_HOME=$HOME/Android/Sdk`
- Tests: `./gradlew :shared:testAndroidHostTest` for the core and `./gradlew :androidApp:testDebugUnitTest --tests 'de.flkaiser.cloudsplit.ui.*'` for the ViewModels (against `FakeNextcloud`)
- APK: `./gradlew :androidApp:assembleDebug` (arm64-v8a only; the x86_64 emulator `mb` runs it via ARM translation)
- Emulator: `emulator -avd mb -no-window -no-audio` and app id `de.flkaiser.cloudsplit.debug` (release: `de.flkaiser.cloudsplit`)

## Workflow
- Work on branches (`feature/...`, `fix/...`) and open a pull request into `main`; don't commit to `main` directly.
- Add every user-visible change to the `[Unreleased]` section of `CHANGELOG.md` in the same pull request ([Keep a Changelog](https://keepachangelog.com/en/1.1.0/) format).

## Releases
- Versions follow semver. To release `X.Y.Z`: bump `versionName` and `versionCode` in `androidApp/build.gradle.kts`, rename `[Unreleased]` in `CHANGELOG.md` to `[X.Y.Z] - YYYY-MM-DD` with a new empty `[Unreleased]` above it, update the compare links at the bottom, merge, then tag `main`: `git tag vX.Y.Z && git push origin vX.Y.Z`.
- `.github/workflows/release.yml` then checks tag, `versionName` and changelog, runs the tests, builds the signed release APK and publishes a GitHub release with the changelog section as notes. Tags with a suffix (`v0.2.0-beta1`) become pre-releases.
- Signing uses the repository secrets `ANDROID_KEYSTORE_BASE64` (keystore as base64), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and optionally `ANDROID_KEY_PASSWORD` (defaults to the keystore password). Locally the same values can be passed as `CLOUDSPLIT_KEYSTORE_FILE` (path), `CLOUDSPLIT_KEYSTORE_PASSWORD`, `CLOUDSPLIT_KEY_ALIAS` and `CLOUDSPLIT_KEY_PASSWORD`; without them `assembleRelease` builds an unsigned APK.
