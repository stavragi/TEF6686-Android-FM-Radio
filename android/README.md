# Head unit FM radio app

Android app (Kotlin, Jetpack Compose) that controls the TEF6686 through the XIAO over USB.

## Build and install

A ready-built debug APK is in `../apk/`. To build it yourself:

- **Firmware in the app:** the build includes the XIAO firmware from `../firmware/.pio/build/xiao_esp32s3/firmware.bin`, so build the firmware first (`pio run -d ../firmware`). Set a different path in `gradle.properties` (`fmradio.firmwareBin`).
- **Without the firmware file:** the app is built without it, and only "Choose a firmware file" works in the update dialog.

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
| Long-press a tile | Replace it with the current station, or clear it |
| ⋮ (top right) | Scan the band, mute, forced mono, tuner output level, reconnect, firmware info |
| ⋮ → Firmware update | Install the XIAO firmware built into the app, or a `.bin` file from storage. The button says "update available" when the app holds a newer version |

Preset signal bars fill in after a band scan (⋮ → Scan band). The current station's bars update live.

## Where to change things

| To change… | Edit |
|---|---|
| Colours, text sizes, button sizes, spacing, the ruler-to-button gap | `ui/theme/Theme.kt` |
| Preset grid size, left/right width split, signal-bar thresholds, ruler labels, clock on/off | `ui/LayoutConfig.kt` |
| Where blocks sit on the screen | `ui/RadioScreen.kt` (one function) |
| One block's look | its file in `ui/components/`: `StatusBar`, `NowPlayingPanel`, `TuningRuler`, `SeekControls`, `SignalBars`, `PresetGrid`, `Dialogs`, `FirmwareDialog` |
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
protocol/    RadioCommand / RadioEvent (text commands out, JSON events in)
usb/         UsbRadioLink + CdcAcmPort (finds the XIAO, permission, serial port)
```

- The USB serial driver is built in (`CdcAcmPort`), so there's no third-party USB library.
- The connection lives in the `Application`, so it survives screen rotation and day/night changes.
- The protocol is described in `../docs/usb-protocol.md`.

## Status

- Builds with Gradle 8.11.1, Android Gradle Plugin 8.7.3 and Kotlin 2.1.0, with no compiler warnings. Android lint reports no errors; its only warnings are that newer library versions exist.
- Unit tests (`.\gradlew.bat testDebugUnitTest`) cover the firmware file checks and the update transfer against a simulated XIAO: lost replies, a damaged file, rollback, a XIAO that doesn't come back, and cancelling.
- Not tested on a head unit yet.
