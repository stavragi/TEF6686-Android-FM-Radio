# USB protocol: head unit app ↔ XIAO

Protocol version 2 (reported as `proto` in `info` and `boot`).

| Version | Firmware | What changed |
|---|---|---|
| 1 | 0.1.0 | First version |
| 2 | 0.2.0 | Firmware update through the app (`FWBEGIN`, `FWDATA`, `FWEND`, `FWABORT`), `boot` event |

## Transport

- The XIAO ESP32-S3 shows up as a USB CDC-ACM serial device (its built-in USB-Serial/JTAG port).
  - Hardware CDC mode: VID `0x303A`, PID `0x1001`.
  - If the firmware is ever built in TinyUSB mode instead: VID `0x2886`, PID `0x0056`.
- The baud rate is ignored. Use 115200, 8N1.
- **Open the port with DTR on and RTS off, and don't toggle them afterwards.** Some DTR/RTS combinations reset the ESP32-S3 or put it into download mode.
- Text is ASCII and every message ends with `\n`. The XIAO accepts `\r`, `\n` or `\r\n` on commands.

## Commands (app → XIAO)

Plain text, one per line. Command names are case-insensitive.

| Command | Example | What it does |
|---|---|---|
| `PING` | `PING` | Replies `{"t":"pong"}` |
| `INFO` | `INFO` | Replies with an `info` event (firmware, chip, band, saved settings) |
| `STATUS` | `STATUS` | Sends a `status` and an `rds` event right away |
| `TUNE <kHz>` or `TUNE <MHz>` | `TUNE 101800`, `TUNE 101.8` | Tunes to the frequency (87.5–108.0 MHz, rounded to 10 kHz) |
| `STEP +` / `STEP -` | `STEP +` | Moves one 100 kHz step up or down, wrapping at the band edges |
| `SEEK +` / `SEEK -` | `SEEK -` | Searches for the next station up or down |
| `SCAN` | `SCAN` | Sweeps the whole band and reports every station found, then returns to the starting frequency |
| `STOP` | `STOP` | Cancels a seek or scan and returns to the frequency it started from |
| `VOL <dB>` | `VOL -6` | Tuner output level, −60 to +24 dB (default 0). Use the head unit's volume for normal listening |
| `MUTE 0\|1` | `MUTE 1` | Mutes or unmutes the tuner output |
| `MONO 0\|1` | `MONO 1` | Forces mono reception (helps weak stations) |
| `DSP 0\|1` | `DSP 1` | Tuner sound processing: noise blanker, multipath suppression, channel equalizer, soft mute and high cut (firmware 0.3.0+, on by default, saved). Values in `config.h` |
| `PATCH 0\|102\|205` | `PATCH 205` | NXP patch at chip start (saved, off by default): 0 none, or the patch version to load (0.3.5+). 0.3.2 to 0.3.5 also took 1, the version matching the chip; 0.3.6 dropped it because the chip version doesn't tell which patch a module needs. Restarts the chip right away; `info` then shows `patch` (loaded), `patch_on` (setting not 0), `patch_mode` and `patch_ver` (loaded version, 0 = none; 0.3.5+) |
| `HELP` | `HELP` | Lists the commands |
| `FWBEGIN`, `FWDATA`, `FWEND`, `FWABORT` | | Firmware update, see [Firmware update](#firmware-update) |

Every command except `PING`, `INFO` and `HELP` is answered with one of these:

```json
{"t":"ok","cmd":"TUNE"}
{"t":"err","cmd":"TUNE","msg":"frequency out of band (87500..108000 kHz)"}
```

A new `TUNE`, `STEP`, `SEEK` or `SCAN` cancels a seek or scan that is still running.

## Events (XIAO → app)

One JSON object per line. The `t` field says what kind of event it is. **Ignore unknown `t` values and unknown fields**, so newer firmware doesn't break older apps. If a line won't parse, skip it.

### `boot`: the XIAO has started

Sent once at start-up: power-up, reset, or the restart at the end of a firmware update. The USB connection may stay open across a restart, so treat `boot` as "ask for `INFO` and `STATUS` again".

```json
{"t":"boot","fw":"0.2.0","proto":2,"tag":"FMBRIDGE-FW;board=xiao_esp32s3;version=0.2.0;proto=2;"}
```

### `chip`: tuner state changes

Sent at start-up, when the tuner stops answering, and when it recovers.

```json
{"t":"chip","ready":true,"chip_state":3,"msg":""}
{"t":"chip","ready":false,"chip_state":0,"msg":"chip stayed in boot state: it may need the NXP patch (see tef_patch.h)"}
```

Firmware 0.3.1 and newer reset the chip at every start, then load the chosen NXP patch (`PATCH 102` or `PATCH 205`, off by default), so the patch also loads after a XIAO restart. If the patched start fails, it starts the chip without the patch. `info` then shows `"patch":false`.

While `ready` is false, the XIAO retries every 2 seconds.

### `info`: answer to `INFO`

```json
{"t":"info","fw":"0.2.0","proto":2,"ready":true,"chip_state":3,"device":"0906","hw":"0102","sw":"0205",
 "xtal":12000000,"patch":false,"min":87500,"max":108000,"step":100,"freq":101800,"vol":0,"mute":false,"mono":false,"dsp":true,"patch_on":false,"patch_mode":0,"patch_ver":0}
```

`device`, `hw` and `sw` are the chip's identification words in hex (`0000` when the chip isn't ready).

### `status`: signal and settings

Sent every 500 ms while idle, shortly after every tune, and after `STATUS`, `VOL`, `MUTE`, `MONO` and `DSP`. Firmware 0.3.0 adds `dsp` to `info` and `status`; the app hides its switch when it is missing.

```json
{"t":"status","freq":101800,"level":52.3,"usn":3.1,"wam":1.2,"offset":-0.4,"bw":236.0,"mod":45.0,
 "stereo":true,"mute":false,"mono":false,"dsp":true,"vol":0}
```

| Field | Unit | Meaning |
|---|---|---|
| `freq` | kHz | Tuned frequency |
| `level` | dBµV | Signal strength at the antenna input. Interference counts too, so a high level alone doesn't mean good sound |
| `usn` | % | Ultrasonic noise (lower is better). Rises on weak signals and with interference |
| `wam` | % | Multipath (lower is better). Rises with echoes from buildings or hills |
| `offset` | kHz | Distance from the station's centre |
| `bw` | kHz | IF bandwidth the tuner picked |
| `mod` | % | Modulation depth |
| `stereo` | bool | Stereo pilot detected |

The app's meter averages the last 6 readings (3 s), gives bars for the level, and lets `usn` and `wam` hold them back (thresholds in `android/.../ui/LayoutConfig.kt`).

### `rds`: station text

Sent after every tune (with empty fields) and whenever a field changes.

```json
{"t":"rds","freq":101800,"pi":"2101","ps":"CITY FM ","rt":"Artist name - song title","pty":10,"tp":false}
```

- `pi`: programme ID in hex, empty until confirmed. Use it to recognise a station across frequencies.
- `ps`: 8-character station name, padded with spaces. Trim it before display. Some stations scroll text through it.
- `rt`: RadioText, up to 64 characters.
- `pty`: programme type code (RDS table: 1 = news, 10 = pop music, …).
- Characters the firmware can't map yet arrive as `?`.

### `seek`

Firmware 0.3.3 and newer send a `step` event with the frequency being checked, so the app can show it moving (also for `scan`).

```json
{"t":"seek","state":"start","dir":1}
{"t":"seek","state":"step","freq":101900}
{"t":"seek","state":"done","freq":102900,"found":true}
```

`state` is `start`, then `done`, `cancelled` or `error`. When nothing is found the radio goes back to the start frequency with `found` false. Audio is muted during the search.

### `scan` and `station`

```json
{"t":"scan","state":"start"}
{"t":"scan","state":"step","freq":87600}
{"t":"station","freq":89000,"level":31.5}
{"t":"station","freq":91200,"level":40.2}
{"t":"scan","state":"done","count":2}
```

A full sweep takes about 10–12 seconds with audio muted. Afterwards the radio returns to the frequency it started from.

## Firmware update

The app can install new XIAO firmware over the same serial link. The radio keeps playing while the file is sent.

| Step | App sends | XIAO replies |
|---|---|---|
| Start | `FWBEGIN <size> <md5>` | `{"t":"ok","cmd":"FWBEGIN","chunk":1536,"max":3342336}` |
| Each chunk | `FWDATA <offset> <base64>` | `{"t":"ok","cmd":"FWDATA","next":1536}` |
| Finish | `FWEND` | `{"t":"ok","cmd":"FWEND"}`, then the XIAO restarts about 0.5 s later |
| Give up | `FWABORT` | `{"t":"ok","cmd":"FWABORT"}` |

- `size` is the file size in bytes and `md5` the MD5 of the whole file (32 hex characters). `chunk` is the largest chunk the XIAO accepts in one `FWDATA`, and `max` the largest firmware that fits.
- `FWDATA` carries the bytes starting at `offset`, base64 encoded on one line. Send the next chunk only after the reply, starting at `next`.
- If a reply doesn't arrive within a few seconds, send the same chunk again. The XIAO acknowledges a chunk it already has without writing it twice.
- An error that includes `next` (`offset mismatch`, `bad chunk`) means "carry on from `next`". An error without `next` ends the update:

  ```json
  {"t":"err","cmd":"FWDATA","msg":"offset mismatch","next":3072}
  {"t":"err","cmd":"FWEND","msg":"MD5 Check Failed"}
  ```

- If no `FWDATA` arrives for 15 seconds, the XIAO gives up: `{"t":"fw","state":"aborted","msg":"timed out"}`.
- `FWEND` checks the MD5 and the firmware image. Only then does the XIAO switch to the new firmware. Until that point the old firmware stays in place.

**After the restart.** The new firmware is kept once the app sends it any command (the app sends `INFO`), and it confirms with `{"t":"fw","state":"confirmed","fw":"0.3.0"}`. If the new firmware crashes or can't talk to the app before the next reset, the XIAO goes back to the previous firmware by itself. The app checks the `fw` version in `info` to see which one is running.

**Which files the app accepts.** The app only sends a file that:
- starts with an ESP32-S3 application header, so not the "merged" file, which starts with the bootloader;
- contains the text `FMBRIDGE-FW;board=xiao_esp32s3;version=…;proto=…;`. `fwupdate.cpp` puts this text in every build of this firmware.

## Typical app flow

1. Find the device (VID/PID above), ask for USB permission, open it with DTR on and RTS off.
2. Send `INFO`. If `ready` is false, show "Radio module not responding" with the `chip` message.
3. Optionally send `TUNE <last frequency>` from the app's own saved state. The XIAO also restores the last frequency from its own flash on power-up.
4. Update the screen from `status` and `rds` events. Don't poll: the XIAO pushes them.
5. On USB detach, show a disconnected state and reconnect when the device comes back.
6. On a `boot` event, send `INFO` and `STATUS` again.
