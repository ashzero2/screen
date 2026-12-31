# Doorkeep

A free screen-time blocker for Android. It puts a door in front of the apps you open without
meaning to, and an owl asks before it lets you in. No account, no ads, no tracking, and no internet
permission.

The app is early: every screen is built, but it has only run on an
emulator so far.

## Progress

- [x] 1. Foundation: project, colours, fonts, art and the tested blocker
- [x] 2. Core block: the pause, time's up and no opens left screens
- [x] 3. Setup and Home
- [x] 4. Modes with schedules, Block now and emergency passes
- [ ] 5. Reliability (works on the emulator, still to be tested on real phones)
- [x] 6. Usage, settings, backup, dark mode and large text
- [ ] 7. Release (0.1.0 is being tried on a real phone before anything is published)

## How it works

- `core/` is plain Kotlin with no Android code. `ForegroundTracker` works out which app is open,
  and `Rules` decides whether to allow, pause or block it.
- `BlockerService` reads Android's usage events every 250 ms while the screen is on.
- When a limited app opens, an overlay covers it at once. `BlockActivity` then takes over
  underneath, which makes the app pause. Both show the same `BlockView`.
- It does not use the Accessibility permission.
- A backup is a JSON file with the limits and modes. Restoring one follows the same rules as changing
  them by hand, so an old, looser backup can't open an app that is closed now.
- If the phone shuts the blocker down, `WatchdogJob` starts it again within about 15 minutes. If Android
  refuses, it sends a notification instead. Home says when blocking was off, and for how long.
- A limit is either a number of opens of a few minutes each, or one total for the day. A daily total counts
  only the time the app is on screen, and the door asks again after a minute away.
- A stricter limit starts at once. If the app was already opened today, a looser one starts tomorrow, and
  removing it takes effect at midnight. A new limit can be undone freely for ten minutes.
- A mode closes a set of apps on a schedule or when you start it. Loosening a mode while it is on waits
  until it ends. Block now and started modes can't be cut short.
- Two emergency passes a day each open one closed app for five minutes. After that you can ask for an app and
  wait: 1 minute, then 2, 5 and 10. The first wait can be changed or switched off, but not made easier on a
  day when the passes are gone.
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
   `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.
2. Commit and push that, then tag it `v` plus the version name and push the tag:

   ```bash
   git tag v0.1.0 && git push origin v0.1.0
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

## Known limits

- After a restart, Android wakes apps in turn, so blocking can start several seconds after the home
  screen appears. On a phone with a PIN it was ready about a second after unlocking.
- "Force stop" in Android's settings also stops the watchdog. Opening the app starts everything again.
- Split screen works. Picture-in-picture and floating windows are not tested.
- A session that runs past midnight counts towards the day it started.
- Sessions of a set length count real time from the moment you tap Open, including time spent in other apps.
- Daily limits follow the phone's date, so changing the date resets them and the
  emergency passes. Scheduled modes follow the phone's clock too. Block now and started modes do not.

## Licence

Doorkeep is free software under the [GNU General Public License, version 3](LICENSE).

## Credits

- The owl and app icon are drawn by [ashzero2](https://github.com/ashzero2) for this project
- [Familjen Grotesk](https://github.com/Familjen-Sthlm/Familjen-Grotesk) and
  [Atkinson Hyperlegible Next](https://github.com/googlefonts/atkinson-hyperlegible-next), SIL Open Font Licence
- Icons: [Material Symbols](https://github.com/google/material-design-icons) by Google, Apache License 2.0

The font and library licences are in `art/`, and the app shows them under Settings.
