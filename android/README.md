# Head unit FM radio app

Android app (Kotlin, Jetpack Compose) that controls the TEF6686 through the XIAO over USB.

## Build and install

A ready-built debug APK is in `../apk/`. To build it yourself:

- **XIAO firmware inside the app: off by default.** Windows Defender's machine-learning scan flags an APK that contains the ESP32 firmware as `Trojan:Script/Ulthar.A!ml` and deletes it. That's a false positive, but it breaks the build. Without the firmware inside, install XIAO firmware with **Choose a firmware file**.
- **To build the firmware in anyway:** uncomment `fmradio.firmwareBin` in `gradle.properties`, or pass `-Pfmradio.firmwareBin=<path to firmware.bin>`. You may need a Defender exclusion for the build folder.

**Android Studio:** open the `android` folder, let it sync, then **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.

**Command line** (needs JDK 17 and the Android SDK with platform 35):

```powershell
$env:JAVA_HOME = "$env:USERPROFILE\.jdks\jdk-17.0.21.1+2"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat assembleDebug
```

The APK ends up in `app\build\outputs\apk\debug\app-debug.apk`. On Windows, build from a short path (for example `C:\dev\headunit-fm-radio\android`). Very long paths break the build tools.

Install the APK on the head unit: copy it to a USB stick and open it with the head unit's file manager, or use `adb install` over Wi-Fi. Most head units allow apps from unknown sources; if yours asks, allow it for the file manager.

Requirements: Android 6.0 or newer, with USB host support (every Android head unit has it).

On the first run, plug in the XIAO. Android asks whether FM Radio may use the device: tick **Always** / **Use by default**. After that the app opens and connects by itself whenever the XIAO is plugged in.

## Using it

| Control | What it does |
|---|---|
| Seek buttons (outer pair) | Search for the next station down or up |
| Step buttons (inner pair) | Move 100 kHz down or up |
| Tuning ruler | Tap to jump, or drag and let go to tune. The big frequency follows your finger |
| Empty preset tile (+) | Saves the current station there |
| Preset tile | Tunes to it |
| Long-press a tile | Replace it with the current station, rename it, change its logo, or clear it. An empty name shows just the frequency |
| ⚙ (top left of the station panel) | Scan the band, mute, forced mono, tuner sound processing, NXP patch, updates from GitHub, tuner output level, AUX input, reconnect, app and firmware versions |
| Back | Closes the radio, and the head unit leaves AUX. Home keeps the radio playing in the background |
| ⚙ → Head unit audio input | Turn the automatic switch to AUX on or off, pick the head unit's AUX app, or switch now |
| ⚙ → Firmware update | Install a XIAO firmware `.bin` file from storage, or the firmware built into the app if it has one. The button says "update available" when the app holds a newer version |

### Switching the head unit to AUX

The radio's sound reaches the head unit through its AUX input, and the head unit only switches to AUX when its own AUX app opens. So each time the radio comes to the front, the app does what you would do by hand:
1. It opens the head unit's AUX app for under a second.
2. It comes back to the radio.

This also happens after you've used another app that plays sound. It doesn't happen when you come back from the app's own file picker.

- **Which app:** the app looks for one called "AUX", "AUX IN", "AV IN" or similar. If it can't tell, it asks once. Change it in ⚙ → Head unit audio input.
- **Hiding the AUX screen:** allow FM Radio to **Display over other apps** (⚙ → Head unit audio input → Allow, or Settings → Apps → Special access). While switching, the app then covers the screen with a still picture of the radio, so the AUX app is never seen. Taps during that second are ignored. The picture is removed when the radio is back, or after 8 seconds at most.
- **Android 10 and newer:** these may stop an app from coming back to the front by itself. If that happens, the radio stays on the AUX app once; when you return to the radio, it explains how to fix it. The same **Display over other apps** permission fixes it.
- **Closing the radio:** closing it with Back, or swiping it away in Recents, takes the head unit off AUX, so the radio stops. To do that, the app holds Android's audio focus for a second and plays half a second of silence, like another app starting to play. Opening the AUX app by hand still plays the radio. If the head unit kills the app without closing it, AUX stays on.
- **If AUX doesn't always switch:** raise `settleMs` in `source/AuxSwitcher.kt` (`Timing`). That's how long the AUX app stays in front, 0.8 s by default.

**Signal bars** (current station only): the level gives the bars, but noise and multipath can hold them back, so a strong station that sounds bad doesn't show full bars. The values are averaged over the last 3 seconds. ⚙ → Signal shows them live and says what holds the bars back. The thresholds are in `ui/LayoutConfig.kt`.

## Station logos

Saving a preset looks up the station's logo online (if the head unit has internet) and shows it on the tile and, while that station plays, left of the frequency. It matches the RDS name and the frequency against:

- **e-radio.gr** and **live24.gr** (Greek stations; used when the head unit is in Greece, or Cyprus for e-radio),
- **Wikidata** (logos from Wikimedia Commons),
- **Radio Browser** (radio-browser.info, worldwide),
- the **station's website** (its app icon), when one of those lists it.

The country comes from the SIM or mobile network, else the time zone, else the language setting. Station lists are kept for a week (`cacheDir/logo-lists`), so a search makes a few small requests. Those sites see the request, but nothing about the user beyond the station searched for.

If the first match is wrong: long-press the preset → **Station logo…**. It shows every logo found (tap one), a **Station name** field with **Search** (type the name when the RDS name finds the wrong logos; a typed name must match, and Radio Browser is then also searched worldwide), **Image file…** to use a picture from the head unit, the generic **Frequency badge** (the frequency in a teal ring, always offered; also used automatically when saving finds no logo, or there is no internet), and **No logo**. Without an RDS name only the frequency is matched, so stations from other cities on the same frequency show up too.

Logos are scaled to 256 px and stored in `filesDir/logos`; a dark logo with a see-through background gets a white one. The matching is in `data/logo/LogoText.kt` (unit-tested), the sources in `LogoDirectory.kt`.

## Updates from GitHub

**⚙ → Updates from GitHub** reads `updates.json` from the repository (at most every 10 minutes, or with **Check again**). It needs internet on the head unit.

- **App:** **Download and install** downloads the APK, checks its size and SHA-256 against `updates.json`, and hands it to Android's installer, which asks you to confirm. The first time, Android asks you to allow FM Radio to install apps (**Allow** opens that page). Updates only install over an app signed with the same key: the APKs here are debug builds signed with the debug key of the PC that built them, so keep building on that PC (or keep `~/.android/debug.keystore`).
- **Radio firmware:** **Get it** (or **Download** in the firmware dialog) downloads the `.bin`, checks it the same way, and shows it as the file to install. Then tap **Install** as usual.
- Head units before Android 7.1.1 don't trust the certificate of GitHub's file server (Let's Encrypt). The app carries that root (`res/raw/isrg_root_x1.der`, ISRG Root X1, SHA-256 96BCEC06…DF08C6) and retries with it, for GitHub downloads only. When a check fails, the technical reason is shown under the message.
- The address of `updates.json` is `UPDATE_MANIFEST_URL` in `app/build.gradle.kts`.

## Where to change things

| To change… | Edit |
|---|---|
| Colours, text sizes (frequency, station name…), button sizes, spacing, the gap above the frequency, the ruler-to-button gap | `ui/theme/Theme.kt` |
| Preset grid size, longest preset name, left/right width split, signal-bar thresholds, ruler labels, clock on/off | `ui/LayoutConfig.kt` |
| Where blocks sit on the screen | `ui/RadioScreen.kt` (one function) |
| One block's look | its file in `ui/components/`: `StatusBar`, `NowPlayingPanel`, `TuningRuler`, `SeekControls`, `SignalBars`, `PresetGrid`, `PresetDialog`, `Dialogs`, `FirmwareDialog`, `AuxDialogs` |
| How the AUX app is recognised; AUX timing | `source/AuxApps.kt`; `source/AuxSwitcher.kt` (`Timing`) |
| Which firmware files are accepted, chunk size, timeouts | `data/firmware/FirmwareImage.kt`, `data/firmware/FirmwareUpdater.kt` (`Timing`) |
| Icons | `ui/theme/RadioIcons.kt` |
| Any text on screen, or adding Greek | `res/values/strings.xml` (add `res/values-el/strings.xml` for Greek) |
| Sample data in the design previews | `ui/PreviewData.kt` |

Each screen file has `@Preview` functions, so Android Studio's Split / Design view shows the screen at 1024×600 and 1280×720 without a head unit or XIAO.

The UI only reads `RadioUiState` and calls `RadioActions` (both in `ui/RadioUiState.kt`). It never touches USB or the protocol, so you can redesign the screen without breaking the radio side.

## How it's put together

```
ui/          RadioScreen + components  ← RadioUiState / RadioActions
             RadioViewModel            (turns radio state + presets into RadioUiState)
data/        RadioRepository           (radio state, sends commands, handles events)
             PresetStore               (presets saved on the head unit)
data/firmware/ FirmwareManager         (firmware in the app or a picked file; runs the update)
             FirmwareUpdater           (FWBEGIN / FWDATA / FWEND transfer, waits for the restart)
             FirmwareImage             (checks a .bin file before it's sent)
source/      AuxSwitcher               (switches the head unit to AUX when the radio comes to the front)
             AuxApps, AndroidHeadUnit  (finds the AUX app; opens it and comes back)
protocol/    RadioCommand / RadioEvent (text commands out, JSON events in)
usb/         UsbRadioLink + CdcAcmPort (finds the XIAO, permission, serial port)
```

- The USB serial driver is built in (`CdcAcmPort`), so there's no third-party USB library.
- The connection lives in the `Application`, so it survives screen rotation and day/night changes.
- The protocol is described in `../docs/usb-protocol.md`.

## Status

- Builds with Gradle 8.11.1, Android Gradle Plugin 8.7.3 and Kotlin 2.1.0, with no compiler warnings. Android lint reports no errors; its only warnings are that newer library versions exist.
- Unit tests (`.\gradlew.bat testDebugUnitTest`) cover:
  - the firmware file checks;
  - the update transfer against a simulated XIAO: lost replies, a damaged file, rollback, a XIAO that doesn't come back, and cancelling;
  - the AUX switching: the round trip, hiding the AUX app, a blocked way back, leaving AUX when the radio closes, the USB permission dialog, and recognising the AUX app.
- 0.3.2 runs on the head unit: switching to AUX with the AUX screen hidden, leaving AUX on close, the bigger frequency and station name, and the app version all work there. The new signal meter and signal details (0.3.3) haven't been tried on it yet, nor the tuner sound processing switch (0.4.0, shown with firmware 0.3.0 or newer), nor the "NXP patch" note next to the chip version (0.4.1), the patch switch (0.5.0, with firmware 0.3.2) and updates from GitHub (0.5.0).
