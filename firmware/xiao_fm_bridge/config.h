// Build-time settings for the XIAO ESP32-S3 <-> TEF6686 bridge.
// Change the values in this file to match your hardware.
#pragma once

#include <Arduino.h>

#define FW_VERSION "0.2.0"
#define PROTOCOL_VERSION 2   // 2 = firmware updates through the app
#define FW_BOARD "xiao_esp32s3"

// ---------------------------------------------------------------------------
// Wiring (Seeed XIAO ESP32-S3)
//   XIAO D4 (GPIO5) -> TEF6686 SDA
//   XIAO D5 (GPIO6) -> TEF6686 SCL
//   XIAO GND        -> TEF6686 GND
//   Use 3.3 V logic on SDA/SCL. Add 4.7 k pull-ups to 3V3 if the module has none.
// ---------------------------------------------------------------------------
#define PIN_I2C_SDA D4
#define PIN_I2C_SCL D5
#define I2C_CLOCK_HZ 400000UL

#define TEF_I2C_ADDR 0x64

// Reference clock of the TEF6686 module. Read the marking on the module's
// crystal: common values are 4000000, 9216000 and 12000000.
// Type 0 = crystal on the module, 1 = external clock fed into the chip.
#define TEF_XTAL_HZ 12000000UL
#define TEF_XTAL_TYPE 0

// Time to wait after power-up before talking to the TEF6686.
#define TEF_POWERUP_DELAY_MS 100

// ---------------------------------------------------------------------------
// FM band (Europe). All frequencies are in kHz.
// ---------------------------------------------------------------------------
#define FM_MIN_KHZ 87500UL
#define FM_MAX_KHZ 108000UL
#define FM_STEP_KHZ 100UL
#define FM_DEFAULT_KHZ 99500UL

// De-emphasis in 0.1 us: 500 = 50 us (Europe), 750 = 75 us (Americas).
#define FM_DEEMPHASIS 500

// ---------------------------------------------------------------------------
// Seek / scan. A frequency counts as a station when every check passes.
// Units are the chip's native ones (0.1 dBuV, 0.1 %, 0.1 kHz).
// ---------------------------------------------------------------------------
#define SEEK_SETTLE_MS 45     // wait after tuning before reading quality
#define SEEK_MIN_LEVEL 250    // >= 25.0 dBuV
#define SEEK_MAX_USN 200      // <= 20.0 % ultrasonic noise
#define SEEK_MAX_WAM 230      // <= 23.0 % multipath
#define SEEK_MAX_OFFSET 100   // <= 10.0 kHz away from the tuned frequency

// ---------------------------------------------------------------------------
// Audio. Volume is in whole dB and is applied inside the TEF6686.
// Keep it at 0 and use the head unit's volume; adjust only to match levels.
// ---------------------------------------------------------------------------
#define VOL_MIN_DB -60
#define VOL_MAX_DB 24

// ---------------------------------------------------------------------------
// Timing
// ---------------------------------------------------------------------------
#define TUNE_SETTLE_MS 60         // after a tune, before status/RDS reads
#define RDS_POLL_MS 20            // RDS groups arrive about every 88 ms
#define STATUS_INTERVAL_MS 500    // periodic status event to the head unit
#define INIT_RETRY_MS 2000        // retry chip start-up while it fails
#define IO_FAILURE_LIMIT 5        // consecutive I2C errors before "chip lost"
#define SAVE_DELAY_MS 3000        // wait before saving settings to flash

// ---------------------------------------------------------------------------
// USB link to the head unit
// ---------------------------------------------------------------------------
#define CMD_MAX_LEN 2100          // long enough for an FWDATA line (2 KB of base64)
#define EVENT_MAX_LEN 400
#define USB_TX_BUFFER 2048
#define USB_RX_BUFFER 4096        // holds a whole FWDATA line
#define USB_TX_TIMEOUT_MS 20

// ---------------------------------------------------------------------------
// Firmware update through the head unit app (FWBEGIN / FWDATA / FWEND)
// ---------------------------------------------------------------------------
#define FW_CHUNK_MAX 1536           // bytes per FWDATA line (2048 base64 characters)
#define FW_IDLE_TIMEOUT_MS 15000    // give up when the app stops sending
#define FW_RESTART_DELAY_MS 500     // after FWEND: time to send the reply before restarting

// Status LED: solid when the radio is running, slow blink while the chip is
// not responding, fast blink during seek/scan.
#define STATUS_LED_PIN LED_BUILTIN
#define STATUS_LED_ACTIVE_LOW 1   // the XIAO's user LED lights when the pin is LOW
