Cloudsplit: rewrite of the MoneyBuster fork (https://gitlab.com/eneiluj/moneybuster), Cospend only.

## Rewrite
- Rewrite the app with native android tools
- Enhance the design

## Legacy code
- `legacy/` holds the original app. It is gitignored and read-only: use it only as a reference, never modify it.

## Build
- Modules: `:shared` (KMP core, Android target for now) and `:androidApp` (Compose UI). Versions live in `gradle/libs.versions.toml`.
- Env: `export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ANDROID_HOME=$HOME/Android/Sdk`
- Tests: `./gradlew :shared:testAndroidHostTest`
- APK: `./gradlew :androidApp:assembleDebug` (arm64-v8a only; the x86_64 emulator `mb` runs it via ARM translation)
- Emulator: `emulator -avd mb -no-window -no-audio` and app id `de.flkaiser.cloudsplit.debug` (release: `de.flkaiser.cloudsplit`)
