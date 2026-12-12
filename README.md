# Head unit FM radio

An NXP TEF6686 FM tuner controlled from an Android car head unit.

```
 Android head unit                      XIAO ESP32-S3                 TEF6686 module
┌──────────────────┐   USB (serial)   ┌───────────────┐     I2C     ┌──────────────┐
│ radio app        │ ───────────────▶ │ xiao_fm_bridge│ ──────────▶ │ tuner        │
│                  │ ◀─────────────── │               │ ◀────────── │              │
│ AUX in  ◀────────┼──────────────────┼───────────────┼──── L / R ──┤ audio out    │
└──────────────────┘                  └───────────────┘             └──────────────┘
```

- `firmware/`: XIAO ESP32-S3 code (Arduino, also builds with PlatformIO).
- `docs/usb-protocol.md`: the commands and events between the app and the XIAO.
- `android/`: the head unit app (Kotlin, Jetpack Compose). See `android/README.md`.
- `apk/fm-radio-debug.apk`: a ready-built debug APK of the app. It doesn't contain the XIAO firmware, because Windows Defender wrongly flags the APK when it does (see [android/README.md](android/README.md#build-and-install)).
- `updates.json`: the newest app and firmware, with links and checksums. The app reads it for **Radio options → Updates from GitHub**. `tools/make-updates-json.ps1` writes it; the steps are at the top of that script.
- `firmware/xiao-firmware-0.3.6.bin`: the ready-built XIAO firmware (0.3.6). Install it from the app (⚙ → Firmware update) or flash it over USB. Windows Defender may wrongly flag this file too.

Audio doesn't go through the XIAO yet: the tuner's L/R outputs go straight to the head unit's AUX input.

## Wiring

| XIAO ESP32-S3 | TEF6686 module | Notes |
|---|---|---|
| D4 (GPIO5) | SDA | 3.3 V logic |
| D5 (GPIO6) | SCL | 3.3 V logic |
| GND | GND | |
| 3V3 or 5V | VCC | Use whatever your module is rated for. Check its board or listing |

- **5 V modules and I2C:** a module that wants 5 V usually has a 3.3 V regulator on board, and the TEF6686 itself runs at 3.3 V. The 5 V is only its supply, so SDA and SCL can usually go straight to the XIAO. Check before connecting them:
  1. Power the module from 5 V with the XIAO's SDA/SCL **not** connected.
  2. Measure SDA and SCL to GND with a multimeter.
     - **About 3.3 V:** the module's pull-ups go to 3.3 V. Connect directly.
     - **About 0 V:** the module has no pull-ups. Connect directly and add 4.7 kΩ pull-ups from SDA and SCL to the XIAO's 3V3.
     - **About 5 V:** the pull-ups go to 5 V, more than the XIAO's pins are rated for (3.6 V max). Use a bidirectional I2C level shifter (BSS138 type), or move the pull-ups to 3.3 V.
- Power a 5 V module from the XIAO's 5V pin. That pin is the USB 5 V from the head unit.
- Add 4.7 kΩ pull-ups from SDA and SCL to 3.3 V if the module has none.
- Connect the module's L, R and GND to the head unit's AUX input.
- The XIAO is powered from the head unit's USB port.
- If you hear alternator whine on AUX, it's a ground loop between USB and AUX ground. A ground-loop isolator on the AUX line usually fixes it.

## Before the first build

Open `firmware/xiao_fm_bridge/config.h` and check `TEF_XTAL_HZ` against the crystal on your TEF6686 module. The value is printed on the crystal, usually 4.000, 9.216 or 12.000 MHz. Everything else can stay at the defaults.

## Build and flash

### Arduino IDE

1. Install the "esp32" board package by Espressif.
2. Open `firmware/xiao_fm_bridge/xiao_fm_bridge.ino`.
3. Board: **XIAO_ESP32S3**. USB Mode: **Hardware CDC and JTAG**. USB CDC On Boot: **Enabled**.
4. Upload.

### PlatformIO

```powershell
pio run -d firmware -t upload
```

On Windows, keep the project in a short path (for example `C:\dev\headunit-fm-radio`). Very long paths make the build fail with a `.sconsign` "No such file or directory" error.

## Test without the app

Open a serial monitor on the XIAO's USB port and type commands:

```powershell
pio device monitor -d firmware
```

```
INFO
TUNE 101.8
SEEK +
SCAN
VOL -6
MUTE 1
```

You should see JSON lines such as `{"t":"status","freq":101800,"level":52.3,...}` coming back. The XIAO's user LED is solid when the tuner is running, blinks slowly when the tuner isn't answering, and blinks fast during seek and scan.

## Updating the XIAO from the app

After the first flash with a USB cable (firmware 0.2.0 or newer), the XIAO can be updated from the head unit. The XIAO can stay where it is behind the dash, and no computer is needed.

0. With internet on the head unit, the simplest way: **⚙ → Updates from GitHub → Get it**, or **Download** in the firmware dialog. The file is checked against `updates.json`, then shown ready to install. Otherwise:
1. Take the ready-built `firmware/xiao-firmware-0.3.6.bin`, or build the firmware (`pio run -d firmware`) and use `firmware/.pio/build/xiao_esp32s3/firmware.bin`. Copy it to a USB stick or to the head unit's storage.
2. In the app, open **⚙ → Firmware update**, tap **Choose a firmware file…**, pick the file, then tap **Install**.

If the app was built with the firmware inside (`fmradio.firmwareBin` in `android/gradle.properties`), you can instead tap **Install** next to "Included in this app".

- The radio keeps playing while the file is sent, which takes under a minute. Then the XIAO restarts and the app checks that the new version is running.
- The XIAO only switches to the new firmware after the whole file has arrived and passed its checks. If anything goes wrong before that, the old firmware stays.
- If the new firmware starts but can't talk to the app, the XIAO goes back to the previous firmware at the next reset (unplug and plug it back in).
- The app only accepts firmware built from this project for the XIAO ESP32-S3. With Arduino IDE, use **Sketch > Export Compiled Binary** and pick the `.bin` file **without** "merged" in its name.
- The XIAO's LED flickers quickly while it receives a firmware file.

The protocol is in [docs/usb-protocol.md](docs/usb-protocol.md#firmware-update).

## Troubleshooting

| What you see | Likely cause |
|---|---|
| `no I2C answer at 0x64` | Wiring, missing pull-ups, or module not powered |
| `chip stayed in boot state` | The NXP patch did not start the chip. The firmware then retries without it. The patch is off by default since 0.3.2 (Radio options switch) |
| `chip did not become active` | `TEF_XTAL_HZ` doesn't match the module's crystal |
| Status events but no sound | Check the AUX wiring and the head unit's AUX source, then send `MUTE 0` and `VOL 0` |
| The head unit doesn't switch to AUX when the radio opens | In the app, ⚙ → Head unit audio input: check the AUX app. See [android/README.md](android/README.md#switching-the-head-unit-to-aux) |
| Seek skips weak stations or stops on noise | Adjust the `SEEK_*` thresholds in `config.h` |

## Status

- The firmware (0.3.6) compiles for the XIAO ESP32-S3 (Arduino-ESP32 3.3). It hasn't been run against a real TEF6686 yet.
- The firmware can load NXP's patch for the TEF6686, picking the one for the chip's version (102 or 205). Since 0.3.2 it is off by default and switched in Radio options: on the author's module (chip 0100/0200) the 102 patch lost every station below about 101 MHz. Since 0.3.3 the patched start follows PE5PVB's order (a pause before starting, their settings table, normal mode), to see whether that was the difference. That didn't change it: the patched chip tunes about 13.4 % low (asking for 101.5 MHz lands on 87.95 MHz), while audio pitch stays normal. Since 0.3.4 the firmware divides frequencies by that ratio (`PATCH_TUNE_RATIO_PPM` in `config.h`) while the patch is loaded, as a test. That fixes the frequencies below about 93.6 MHz, but the chip can't be asked for more than 108 MHz, so higher stations stay out of reach. The chip reports 0100/0200 with the 102 patch loaded too. Since 0.3.5 Radio options can force patch 205 instead (the correction only applies to 102), to test whether 205 is the one this module needs. It is: with 205 the module tunes correctly. Since 0.3.6 the patch is chosen by hand (Off, 102 or 205) and the 102 correction is gone, because the chip version doesn't tell which patch a module needs. The patch files (`Tuner_Patch_Lithio_V102_p224.h`, `Tuner_Patch_Lithio_V205_p512.h`) are NXP's data, taken unchanged from the open-source [PE5PVB/TEF6686_ESP32](https://github.com/PE5PVB/TEF6686_ESP32) project (GPL-3.0), which carries them without a separate NXP licence notice. Radio options show "NXP patch" after the chip version when it loaded.
- Firmware updates through the app are covered by unit tests against a simulated XIAO, but haven't been tried on real hardware yet. Before relying on them in the car, try one update on the bench, with a computer nearby in case you need to reflash over USB.
- The TEF6686 command codes come from public TEF668x documentation and open-source drivers. The ones most worth checking on first power-up are forced mono (`MONO`) and the analog output setup.
- RDS shows printable ASCII only. Greek and other non-ASCII RDS characters show as `?` for now.
- The Android app (0.5.3) builds, passes lint and its unit tests. A debug APK is in `apk/`. Version 0.3.2 runs on a head unit, including the automatic switch to AUX, leaving AUX when the radio closes, and the bigger frequency and station name. The signal meter that also weighs noise and multipath (0.3.3) hasn't been tried on one yet, nor the tuner sound processing switch (0.4.0, needs firmware 0.3.0), the patch switch (needs firmware 0.3.2) and updates from GitHub (0.5.0).
