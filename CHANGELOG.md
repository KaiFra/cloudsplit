# Changelog

All notable changes to Cloudsplit are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).
The section of a version is used as the text of its [GitHub release](https://github.com/KaiFra/cloudsplit/releases).

## [Unreleased]

### Added

- Extras you can show and hide, all hidden at first to keep the app simple: in the settings, in a project's menu (Show or hide extras) and below the fields of the bill editor. Your choice is remembered
- Extra "This is me": choose which member you are in a project (menu > This is me). The overview and the widget then show your own balance instead of all payments, and new bills are paid by you unless you change it. In projects of a Nextcloud account, the member linked with your user is chosen for you
- Extra "Manage projects" (menu > Manage project): rename, archive and delete projects. With admin access this applies to everyone in Cospend; without it, you can archive a project on your device only
- Extra "Statistics by period": statistics of this month, last month, this year or any range of days, e.g. a trip, with charts of the spending over time and of the categories

### Changed

- Category, payment mode, repeat and comment are extras of the bill editor now, so new bills only ask for the basics. Show the ones you use with "Show or hide fields". Bills that already have such a value still show it
- Archived projects moved from the overview to an archive below it, and the widget leaves them out

## [1.0.1] - 2026-12-17

### Fixed

- Projects now show up for the Nextcloud users you add as members. Linking a member with a Nextcloud user didn't give that user access to the project, so it was only visible to you. Cloudsplit now shares the project with them (as participant) when you add or edit such a member, like Cospend's web interface does. If that fails, you see why
- When you create a project and add yourself, your member gets your Nextcloud display name instead of your user ID

## [1.0.0] - 2026-12-13

### Added

- Calculator in the amount field: type "12,50+8" or "3×4,20" and see the result below it. Buttons for + − × ÷ appear under the field, and "=" or the keyboard's Done key replaces the calculation with its result
- Foreign currencies: if the Cospend project has extra currencies, pick one next to the amount. Cloudsplit converts the amount to the project's currency with the project's exchange rate and notes the original amount in the bill's name ("Dinner (42.00 USD)"), like Cospend's web interface. Such bills open in their currency again for editing. Own amounts per person are typed in the chosen currency too
- Own amounts per person in the bill editor, for restaurant bills and the like: switch "For whom" to "Own amounts" and enter what each person had. Anything left of the amount (shared starters, tip) is split equally among the ticked people; leave the amount empty to use the sum. Since Cospend bills have one amount for everyone, this saves one bill per person plus one for the shared rest, like Cospend's web interface
- Choose the app color in the settings: the system colors (Material You from the wallpaper), the theming color of your Nextcloud, or a color of your own from a palette or a hue slider. With projects on several servers you pick which Nextcloud's color to use
- Notifications about bills that others changed or deleted, besides new ones. They have their own notification category, so they can be turned off separately in the system settings
- Manage the members of a project (menu > Members): add members, rename them, change their weight and color, deactivate or remove them. Needs maintainer access to the project and a connection. Members removed on the server now also disappear from the app
- Home screen widget with who owes whom in each project; tapping a project opens it. It updates after every sync
- App shortcuts (long press on the app icon) for the projects opened last: add a bill right away, or open the project if it is view-only
- Payment mode for bills (card, cash, ...): choose one of the project's payment modes in the bill editor, search for it and filter the bills by it
- Recurring bills: repeat a bill daily, weekly, every 2 weeks, on the 1st and 15th, monthly or yearly, every N days, weeks, months or years, optionally until a date and for everyone active at the time. Cospend creates the copies on the server; overdue ones right after syncing. Recurring bills carry an icon in the list and have their own filter
- Create Cospend projects in the app: "New project" in the project list of a Nextcloud account, optionally with yourself as the first member. The members screen opens next to add the others. "Add project" on the overview (formerly "Join project") offers it too: "Create project" asks for the Nextcloud account, or logs in to one first
- Link members with Nextcloud users: when adding or editing a member of a project in a Nextcloud account, matching Nextcloud users are suggested while typing the name, like in Cospend's web interface. Linked members show the user's profile picture
- Export a project as CSV (menu > Export as CSV), in the format of Cospend's own export: it can be imported into Cospend again or opened in a spreadsheet. Works offline and includes changes not synced yet
- German translation, including the app color settings, payment modes and recurring bills. On Android 13 and later the app language can be chosen in the system settings
- F-Droid store texts in English and German, with release notes

### Fixed

- Umlauts and other special characters in CSV exports show correctly in Excel: the file now starts with a UTF-8 byte order mark (placed so that Cospend can still import it)

### Changed

- Errors from a missing permission, e.g. changing members without maintainer access, no longer only mention a wrong share link or password
- CSV exports include the repeat settings of recurring bills and the project's currencies
- After a CSV export, open the folder of the file or share it right away
- "Synced …" under the project name reads "synced just now" instead of "0 minutes ago", stays up to date while the project is open, and in German no longer capitalizes "vor"
- The background sync interval in the settings is a slider instead of a list, to keep the settings short
- The README lists the new features and no longer has a roadmap

## [0.5.0] - 2026-12-11

### Added

- Log in to Nextcloud without the Nextcloud app: enter the server address, log in in the browser (two-factor authentication included) and see all your Cospend projects. Cloudsplit gets its own app password, stored encrypted on the device, and never sees your password
- Log out of such an account in its project list; this also revokes the app password on the server
- Scan the QR code of a Cospend project on the join screen, from Cospend's sharing settings or another phone's Cloudsplit
- Paste a whole message with a share link on the join screen: Cloudsplit takes the link out of it. Below Android 12, tapping a Cospend web share link also offers to open it in Cloudsplit
- Search and filter the bills of a project: by text (what, comment, payer, category), payer, category and date range, with the number and total of the bills found. Works offline
- Undo deleting a bill from the message that appears after deleting it, even once the deletion was synced
- Trash bin of a project (menu): see the deleted bills, restore them, delete them for good or empty the trash bin, like in Cospend's web interface

### Changed

- Deleting a bill no longer asks for confirmation, since it can be undone
- Clearer join screen: accounts used before and the ways to add one form a single list, with profile pictures and whether the account is logged in here or comes from the Nextcloud app; the Join button sits below the share link
- When the projects of a Nextcloud account can't be loaded, the screen explains why and what to do, instead of a message at the bottom that disappears

### Fixed

- Choosing an account of the Nextcloud app again no longer fails with "The Nextcloud account isn't available" until the app is restarted

## [0.4.0] - 2026-12-11

### Added

- Statistics tab: total spending, each member's share and payments, spending per category and per month. Reimbursements don't count
- Share a project from its menu: QR code for the phone camera and the web link for other apps

## [0.3.0] - 2026-12-10

### Added

- Notifications about bills others added: projects sync in the background, without Google services. A project without changes costs a single small request
- Settings screen to choose how often projects sync in the background: every 15, 30, 60, 120 or 240 minutes, or never
- Bills saved offline are uploaded in the background as soon as there is a connection

## [0.2.0] - 2026-12-10

### Added

- About screen with version number and links to the source code on GitHub, releases, license and MoneyBuster
- Use an account of the Nextcloud app on your phone to find all your Cospend projects and join them without share links. Projects joined this way sync through the Nextcloud app, which keeps your login
- Old MoneyBuster links that name a project instead of a share token can be joined with a Nextcloud account
- Profile pictures of members who are linked to a Nextcloud user
- GitHub releases: pushing a version tag builds a signed release APK and publishes it with the notes from this changelog

### Fixed

- The switch between share link and manual entry on the join screen no longer jumps when you change it

## [0.1.0] - 2026-10-18

First preview of the rewrite. Cloudsplit is a ground-up rewrite of MoneyBuster with Kotlin, Jetpack Compose and Material 3, focused on Nextcloud Cospend.

### Added

- Join Cospend projects with a share link (Cospend web links and `cospend://` links), with validation and a project summary before joining
- Open `cospend://` links from other apps and QR codes
- Projects list showing who owes whom in each project
- Project screen with bills and balances tabs and pull to refresh
- Add, edit and delete bills offline: changes are saved locally first and synced to Cospend on refresh; a bill edited here that was deleted on the server meanwhile is recreated
- Old MoneyBuster links that need a Nextcloud account show an explanation
- Settle up: a plan with the fewest payments or all payments through one member, share the plan and record payments as reimbursement bills
- Balances and settlement computed locally in integer cents
- Material You theme with dynamic colors, light and dark mode
- New app icon
- Separate debug build "Cloudsplit Dev" that installs next to the release app

### Changed

- Renamed the app from MoneyBuster to Cloudsplit, app id `de.flkaiser.cloudsplit`
- IHateMoney and local-only projects from MoneyBuster are no longer supported

[Unreleased]: https://github.com/KaiFra/cloudsplit/compare/v1.0.1...HEAD
[1.0.1]: https://github.com/KaiFra/cloudsplit/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/KaiFra/cloudsplit/releases/tag/v1.0.0
[0.5.0]: https://github.com/KaiFra/cloudsplit/releases/tag/v0.5.0
[0.4.0]: https://github.com/KaiFra/cloudsplit/releases/tag/v0.4.0
[0.3.0]: https://github.com/KaiFra/cloudsplit/releases/tag/v0.3.0
[0.2.0]: https://github.com/KaiFra/cloudsplit/releases/tag/v0.2.0
[0.1.0]: https://github.com/KaiFra/cloudsplit/releases/tag/v0.1.0
