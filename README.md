<div align="center">

<img src="art/owl/icon.png" width="140" alt="Doorkeep app icon: a brown owl on purple">

# Doorkeep

**Put a door in front of the apps you open without meaning to.**

[Download the APK](https://github.com/ashzero2/screen/releases/latest) · [How it works](#how-limits-work) · [Build it](#build-it)

Android 10 or later · Free · No ads · No account · No internet permission

</div>

You pick up your phone to check one thing, and half an hour later you are still scrolling. Doorkeep steps in
at the moment that happens. When you open an app you have limited, an owl asks first: do you really want to go
in? It shows how often you have been in today and what you wanted the time for. Then you choose: leave it,
or go in for a few minutes.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="19%" alt="The door: Open YouTube? Two opens used, three left, with a Leave it button">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="19%" alt="Home: time today as a graph, and three limited apps with their progress">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="19%" alt="A closed app: YouTube is closed until 5:00 PM because Work is on">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="19%" alt="Modes: Work, Study, Prayer and Sleep, with their schedules">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="19%" alt="Usage: the past week as bars, and today by app">
</p>

## What it does

- **Daily limits.** Allow a number of opens of a few minutes each, or one total for the day. Weekends can have
  their own limit.
- **Choose how long.** Go in for 2 minutes, 5 minutes or the whole time. Time you don't use is kept for later that day, even if you leave early.
- **The door.** A short wait before each limited app, with your own message on it and when you last opened the app.
- **A notice before time is up**, so you can finish what you are doing.
- **Modes.** Close a set of apps on a schedule, for work, study, prayer or sleep.
- **Block now.** Close your limited apps for a while. It can't be cut short.
- **Emergency passes.** Two a day, five minutes each. After that you can ask for an app and wait.
- **Usage.** See your past week, today by app, and how often you turned back at the door.
- **Your look.** Light, dark, or your wallpaper's colours.
- **Backup.** Save your limits, modes and message as a file.

## Install

1. On your phone, download the APK from the [latest release](https://github.com/ashzero2/screen/releases/latest)
   and open it. Android may ask you to allow installs from your browser.
2. Follow the setup. It explains each permission as it asks for it.

| Permission | What it is for | Needed? |
|---|---|---|
| Usage access | To see which app is open | Yes |
| Display over other apps | To show the door | Yes |
| Notifications | To tell you when time is nearly up, or if blocking stops | Optional |
| Run in the background | To stop your phone from shutting the blocker down | Optional, but recommended |

There are no automatic updates: download the new APK and open it over the old one. Your limits are kept.

## Private by design

Doorkeep has no account, ads or tracking, and it doesn't use the Accessibility permission. It has no internet
permission either, so it can't send anything anywhere. Your limits and today's counts stay on your phone.

So does an activity log: when the door opened and closed in the past week, with app names. It helps when
something goes wrong. You can save it as a file or clear it under Settings > About.

## How limits work

- A stricter limit starts at once. If you already used the app today, a looser one starts tomorrow, and
  removing it takes effect at midnight. That way a weak moment can't undo your plan.
- Changing between a number of opens and a daily total also waits until tomorrow, because it would start a
  fresh allowance.
- A new limit can be undone freely for ten minutes, in case it was a mistake.
- A daily total counts only the time the app is on screen. The door asks again after a minute away.
- Loosening a mode while it is on waits until it ends. Block now and modes you start yourself can't be cut short.
- An emergency pass opens one closed app for five minutes. When both are gone, you can ask for an app and wait:
  1 minute, then 2, 5 and 10. The first wait can be changed or switched off, but not made easier on a day
  when the passes are gone.
- Restoring a backup follows the same rules, so an old, looser one can't open an app that is closed now.

## Status

Doorkeep is new, and 0.1.0 was its first public release. Most testing so far has been on an Android 16 emulator, so
expect rough edges on some phones, mostly where the phone maker shuts down background apps. If something goes
wrong, please [open an issue](https://github.com/ashzero2/screen/issues) with your phone model and Android version.

### Known limits

- After a restart, Android wakes apps in turn, so blocking can start several seconds after the home
  screen appears. On a phone with a PIN it was ready about a second after unlocking.
- "Force stop" in Android's settings also stops the watchdog. Opening the app starts everything again.
- Split screen works, with one limited app or two. Picture-in-picture and floating windows are not tested.
- A session that runs past midnight counts towards the day it started.
- Sessions of a set length count real time from the moment you tap Open, including time spent in other apps.
- Daily limits follow the phone's date, so changing the date resets them and the
  emergency passes. Scheduled modes follow the phone's clock too. Block now and started modes do not,
  unless the clock is changed while Doorkeep isn't running and the phone is then restarted.
- Nothing stops you from uninstalling Doorkeep or turning its permissions off.

## Under the hood

Doorkeep is written in Kotlin with Jetpack Compose.

- `core/` is plain Kotlin with no Android code. `ForegroundTracker` works out which app is open,
  and `Rules` decides whether to allow, pause or block it.
- `BlockerService` reads Android's usage events every 250 ms while the screen is on, or once a second
  when there are no limits or modes. `SessionClock` adds up the time.
- When a limited app opens, an overlay covers it at once. `BlockActivity` then takes over
  underneath, which makes the app pause. Both show the same `BlockView`.
- It does not use the Accessibility permission.
- If the phone shuts the blocker down, `WatchdogJob` starts it again within about 15 minutes. If Android
  refuses, it sends a notification instead. Home says when blocking was off, and for how long.
- Rules and today's counts are saved in one JSON file on the phone (`Store`, `StateJson`).
- Colours live in `res/values/colors.xml` and `values-night`. The app and the block screen both read them through
  `tint()`, which swaps in the wallpaper's colours when that is switched on.

## Build it

You need Java 21 and the Android 37.1 SDK. Connect a phone with USB debugging on, then:

```bash
./gradlew installDebug
```

Open **Doorkeep** and follow the setup. The debug build also adds a second icon, **Doorkeep controls**,
for testing.

Run the checks:

```bash
./gradlew spotlessCheck testDebugUnitTest lintDebug
```

`./gradlew spotlessApply` formats the code. The style is ktfmt's Kotlin style, 100 columns, with no wildcard imports.

Measure how fast apps are covered on a connected phone. This replaces the rules set in the app:

```bash
tools/measure.sh 200
```

## Release it

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and add
   `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`. Phones only update to a higher `versionCode`.
2. Commit and push that, then tag it `v` plus the version name and push the tag:

   ```bash
   git tag v0.1.3 && git push origin v0.1.3
   ```

GitHub then runs the checks, builds and signs the APK, and publishes it with the changelog as its release
notes. It stops if the tag doesn't match `versionName`, the changelog is missing, or the certificate is
not the one below. A version with a dash, such as `1.0.0-beta1`, is published as a pre-release.

This needs two repository secrets, under Settings > Secrets and variables > Actions:

- `SIGNING_KEY`: the key file as text, from `base64 -i ~/.doorkeep/release.jks`
- `SIGNING_PASSWORD`: the value after `password=` in `~/.doorkeep/signing.properties`

To build a release yourself, run `./gradlew assembleRelease`. It reads the signing key from
`~/.doorkeep/signing.properties`, or from the file named in `DOORKEEP_SIGNING`. It has two lines,
`storeFile=` and `password=`. Without it the APK is left unsigned.

Official builds are signed with this certificate (SHA-256):

```text
5af45c99cc2b8527335d93c0536b6e3b1c22d3e75e99b8b39d8807b836bb0f7c
```

## Licence

Doorkeep is free software under the [GNU General Public License, version 3](LICENSE).

## Credits

- The owl and app icon are drawn by [ashzero2](https://github.com/ashzero2) for this project
- [Familjen Grotesk](https://github.com/Familjen-Sthlm/Familjen-Grotesk) and
  [Atkinson Hyperlegible Next](https://github.com/googlefonts/atkinson-hyperlegible-next), SIL Open Font Licence
- Icons: [Material Symbols](https://github.com/google/material-design-icons) by Google, Apache License 2.0

The font and library licences are in `art/licences/`, and the app shows them under Settings.
