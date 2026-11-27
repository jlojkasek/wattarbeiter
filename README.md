# wattarbeiter

**Start power intervals whenever the road suits you on your Hammerhead Karoo.** Pick a preset directly from the data page. During the effort, see time remaining, current 3-second power, and your target range at a glance. Start the next effort with one tap.

[Download APK](https://github.com/jlojkasek/wattarbeiter/releases/latest/download/wattarbeiter.apk) · [Releases and changes](https://github.com/jlojkasek/wattarbeiter/releases)

<p>
  <img src="docs/screenshots/interval.png" alt="Active interval with time remaining, power target, heart rate, and cadence" width="230">
  <img src="docs/screenshots/recovery.png" alt="Recovery after the countdown, with buttons to repeat or choose an interval" width="230">
  <img src="docs/screenshots/settings.png" alt="wattarbeiter settings for Karoo laps, the smart trainer beta, and interval presets" width="230">
</p>

The interval and recovery screenshots show sample sensor readings.

## Install and ride

1. Open the [latest release](https://github.com/jlojkasek/wattarbeiter/releases/latest) on your phone. Press and hold the link to `wattarbeiter.apk` and share it with the Hammerhead Companion App. Confirm the installation on the Karoo. Hammerhead documents this method for the latest generation of Karoo. [Hammerhead installation guide](https://support.hammerhead.io/hc/en-us/articles/31576497036827-Companion-App-Sideloading)
2. Add a data page to your ride profile and place **wattarbeiter** on it as the only data field.
3. Start recording your ride and tap a preset. A beep signals the transition between work and recovery. Pausing the ride pauses the timer.
4. Once the recovery countdown finishes, the timer counts up with a plus sign. Tap **Start** to repeat the last preset, **Choose** to pick another, or **End recovery** to ride freely.

When a new release is available, the Karoo offers the update on the installed extension's details page. Confirm the update on the device. [Hammerhead update guide](https://support.hammerhead.io/hc/en-us/articles/31576497036827-Companion-App-Sideloading)

If you are still using **v0.1.0**, install the latest APK once as a fresh installation. Starting with **v0.1.1**, the Android package ID is `io.github.jlojkasek.wattarbeiter`. Copy any custom preset settings manually, remove the old installation, and add the data field to your ride profile again if needed.

wattarbeiter follows your system language. The interface is German when German is the primary system language and English for every other system language.

## Presets and settings

| Preset | Work | Recovery |
| --- | --- | --- |
| VO₂max | 4 min | 2 min |
| Aerobic Power | 8 min | 2 min |
| Threshold | 16 min | 3 min |
| 30/15 | 13 × 30 s, with 15 s easy in between | 3 min after the set |
| Sprint | 30 s at maximum effort | 4 min |
| Tempo | 20 min | 3 min |
| Sweet Spot | 10 min | 5 min |

In Settings, you can adjust work duration, power target, and recovery for each preset. The marker on the data page shows where your current power sits relative to the target range. Outside the range, the field shows how many watts you are above or below the nearest target boundary. Heart rate and cadence appear when sensor data is available.

In Settings, you can enable **Countdown before work intervals** and set it to 1–30 seconds (5 seconds by default). It appears after you select or repeat a preset, and you can cancel it before the effort begins.

Presets track how many intervals you start during a ride. The **30/15** preset automatically alternates short efforts and recovery, and the display counts sets and repetitions. The start countdown applies to the whole set. If you enable Karoo laps, they mark the longer phases. Each 30/15 set stays together as one lap.

The 4-, 8-, and 16-minute formats draw on the work of [Seiler et al.](https://pubmed.ncbi.nlm.nih.gov/21812820/), the 30/15 format on [Rønnestad et al.](https://pubmed.ncbi.nlm.nih.gov/31977120/), and the sprint duration on a [study using 30-second sprints](https://pubmed.ncbi.nlm.nih.gov/31250088/). Power targets, recovery settings, and the Tempo and Sweet Spot presets are adjustable app defaults.

### Smart trainer beta

Enable **Smart trainer (beta)**, allow Bluetooth access, and select an FTMS trainer. Start recording in an indoor profile and tap **Connect ERG**. If Zwift or another app already controls the trainer, disconnect it there first.

The beta is off by default. It controls power via FTMS during longer intervals and recovery. Sprint and 30/15 efforts are ridden freely with on-screen guidance. Reconnect ERG after a ride pause, the end of a ride, or a lost connection. Karoo OS needs its own power source to record power, such as the same trainer paired as an ANT+ power sensor.

## Development

Build locally with JDK 17 or later and Android SDK 35.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Build releases from tags in the form `vMAJOR.MINOR.PATCH`. First update `versionName` and increment `versionCode` in [app/build.gradle.kts](app/build.gradle.kts). Use an annotated tag with the release notes. The [release workflow](.github/workflows/release.yml) tests and signs the APK and publishes the Karoo manifest. Updates require the same release package ID and signing key.

See the [repository instructions](AGENTS.md) for the English-language policy on GitHub.

wattarbeiter is licensed under the [Apache License 2.0](LICENSE). The bundled [Karoo SDK](vendor/karoo-ext/UPSTREAM.md) retains its original license and copyright notices.
