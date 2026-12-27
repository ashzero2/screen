# Screen

A free screen-time blocker for Android. It puts a door in front of the apps you open without
meaning to, and an owl asks before it lets you in. No account, no ads, no tracking, and no internet
permission.

"Screen" is a working name. The app is early: setup, daily limits, modes and Block now work. Settings are
not built yet.

## Progress

- [x] 1. Foundation: project, colours, fonts, art and the tested blocker
- [x] 2. Core block: the pause, time's up and no opens left screens
- [x] 3. Setup and Home
- [x] 4. Modes with schedules, Block now and emergency passes
- [ ] 5. Reliability on real phones
- [ ] 6. Usage, settings, backup, dark mode and large text
- [ ] 7. Release

## How it works

- `core/` is plain Kotlin with no Android code. `ForegroundTracker` works out which app is open,
  and `Rules` decides whether to allow, pause or block it.
- `BlockerService` reads Android's usage events every 250 ms while the screen is on.
- When a limited app opens, an overlay covers it at once. `BlockActivity` then takes over
  underneath, which makes the app pause. Both show the same `BlockView`.
- It does not use the Accessibility permission.
- A stricter limit starts at once. If the app was already opened today, a looser one starts tomorrow.
- A mode closes a set of apps on a schedule or when you start it. Loosening a mode while it is on waits
  until it ends. Block now and started modes can't be cut short.
- Two emergency passes a day each open one closed app for five minutes.
- Rules and today's counts are saved in one JSON file on the phone (`Store`, `StateJson`).
- Colours live in `res/values/colors.xml` and `values-night`. The app and the block screen share them.

## Build it

You need Java 21 and the Android 37.1 SDK. Connect a phone with USB debugging on, then:

```bash
./gradlew installDebug
```

Open **Screen** and follow the setup. The debug build also adds a second icon, **Screen controls**,
for testing.

Run the checks:

```bash
./gradlew testDebugUnitTest lintDebug
```

Measure how fast apps are covered on a connected phone. This replaces the rules set in the app:

```bash
tools/measure.sh 200
```

## Known limits

- After a restart, Android delays the startup signal, so there is a gap of about 30 seconds before
  blocking resumes.
- Picture-in-picture and floating windows are not tested.
- A session that runs past midnight counts towards the day it started.
- Sessions count real time from the moment you tap Open, including time spent in other apps.
- Daily limits follow the phone's date, so changing the date resets them and the
  emergency passes. Scheduled modes follow the phone's clock too. Block now and started modes do not.

## Credits

- Owl adapted from [Fluent Emoji](https://github.com/microsoft/fluentui-emoji) by Microsoft, MIT licence
- [Familjen Grotesk](https://github.com/Familjen-Sthlm/Familjen-Grotesk) and
  [Atkinson Hyperlegible Next](https://github.com/googlefonts/atkinson-hyperlegible-next), SIL Open Font Licence

Their licences are in `art/`.
