<p align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="Cloudsplit icon"/>
</p>

# Cloudsplit

[![CI](https://github.com/KaiFra/cloudsplit/actions/workflows/ci.yml/badge.svg)](https://github.com/KaiFra/cloudsplit/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/KaiFra/cloudsplit?include_prereleases)](https://github.com/KaiFra/cloudsplit/releases/latest)

Split shared expenses with friends, synced with [Nextcloud Cospend](https://github.com/julien-nc/cospend-nc).

Cloudsplit is a ground-up rewrite of [MoneyBuster](https://gitlab.com/eneiluj/moneybuster) by Julien Veyssier (eneiluj),
built with modern Android tools (Kotlin, Jetpack Compose, Material 3) and a refreshed design.
It focuses on Cospend only. IHateMoney and local-only projects from the original app are not supported.

> **Almost 1.0:** you can join or create projects, manage members and bills, settle up, see statistics, share and export projects and get notified about changes. See the roadmap below.

What makes it different from other shared budget managers?

Your projects live on a Nextcloud instance of your choice, so you decide where your data goes and keep your privacy.

## :sparkles: Features

* join Cospend projects with a share link, a QR code or your Nextcloud account, which finds all your projects: log in in the browser or use the account of the Nextcloud app
* profile pictures of members with a Nextcloud account
* create projects in your Nextcloud account and manage their members
* see all bills of a project and manage them, even offline: changes sync when you are back online
* search bills and filter them by payer, category and date
* see who owes whom and get a settlement plan with as few transfers as possible
* get notified about new, changed and deleted bills, without Google services: projects sync in the background every 15 minutes to 4 hours, or only when you want
* project statistics per member, category and month
* share projects as link or QR code, export them as CSV in Cospend's format
* home screen widget with who owes whom, and app shortcuts to add a bill
* English and German
* Material You: colors follow your wallpaper, with light and dark theme

## :eyes: Screenshots

| Projects | Bills | Balances | Settle up |
|:---:|:---:|:---:|:---:|
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_projects.png" width="200" alt="Projects"/> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2_bills.png" width="200" alt="Bills"/> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3_balances.png" width="200" alt="Balances"/> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_settle_up.png" width="200" alt="Settle up"/> |

| Statistics | Share project | Edit bill | Dark theme |
|:---:|:---:|:---:|:---:|
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5_statistics.png" width="200" alt="Statistics"/> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6_share.png" width="200" alt="Share project"/> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7_edit_bill.png" width="200" alt="Edit bill"/> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8_bills_dark.png" width="200" alt="Dark theme"/> |

## :construction: Roadmap

- [x] Project setup, Material 3 theme, settlement algorithm
- [x] Join projects with a share link, bills list and balances (read-only, synced from the server)
- [x] Add, edit and delete bills offline and sync them back
- [x] Settle up: fewest payments or all through one member, share the plan, record payments
- [x] Nextcloud SSO: find and join projects with the account of the Nextcloud app
- [x] Sync in the background and notify about new bills
- [x] Join via QR code
- [x] Notifications when others change or delete bills
- [x] Statistics, sharing projects
- [x] Nextcloud account login without the Nextcloud app (Login Flow v2)
- [x] Search and filter bills
- [x] Undo deleting bills, trash bin
- [x] Manage members, create projects
- [x] Balance widget and app shortcuts, CSV export
- [x] German translation, F-Droid metadata
- [ ] Release 1.0 and publish on F-Droid

## :link: Requirements

* Android >= 8.0 on an arm64 device
* A Nextcloud instance with the [Cospend](https://apps.nextcloud.com/apps/cospend) app installed
* To join a project you need a Cospend share link or a Nextcloud account on that instance; the [Nextcloud app](https://f-droid.org/packages/com.nextcloud.client/) is optional

## :bell: Notifications

Cospend can't push changes, so Cloudsplit checks your projects in the background. Choose how often in the settings.
Android may delay these checks to save battery; if notifications arrive late, set the battery usage of Cloudsplit to *Unrestricted*.

## :inbox_tray: Download

Get the APK from the [latest release](https://github.com/KaiFra/cloudsplit/releases/latest). What changed in each version is listed in the [changelog](CHANGELOG.md).

## :hammer_and_wrench: Build

You need JDK 21 and the Android SDK (platform 37). Gradle is downloaded by the wrapper.

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=$HOME/Android/Sdk

./gradlew :shared:testAndroidHostTest     # run tests
./gradlew :androidApp:assembleDebug       # build the APK
adb install androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Or open the project in Android Studio.

The code is split into two modules:

* `shared/`: Kotlin Multiplatform core (API client, database, sync, settlement math), so other platforms can be added later
* `androidApp/`: the Android app with Jetpack Compose UI

## :heart: Credits

MoneyBuster was created by [Julien Veyssier](https://gitlab.com/eneiluj) together with [many contributors](https://gitlab.com/eneiluj/moneybuster/-/blob/master/AUTHORS.md).
It is originally a fork of [PhoneTrack-Android](https://gitlab.com/eneiluj/phonetrack-android/),
which is itself a fork of [Nextcloud Notes for Android](https://github.com/stefan-niedermann/nextcloud-notes).
Many thanks to their developers!

If you like the app, consider [supporting the original author on Liberapay](https://liberapay.com/eneiluj/donate).

## :notebook: License

This project is licensed under the [GNU General Public License v3](LICENSE).
