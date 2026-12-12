// XIAO ESP32-S3 <-> NXP TEF6686 FM tuner bridge.
//
// - Talks to the TEF6686 over I2C (D4 = SDA, D5 = SCL).
// - Shows up on the head unit as a USB serial (CDC-ACM) device.
// - The head unit app sends text commands; the XIAO replies with JSON lines.
// - The app can also install new firmware over the same link (fwupdate.h).
//
// Audio is not handled here: wire the TEF6686 L/R outputs to the head
// unit's AUX input.
//
// Arduino IDE: board "XIAO_ESP32S3", USB Mode "Hardware CDC and JTAG",
// USB CDC On Boot "Enabled". PlatformIO: see ../platformio.ini.

#include "config.h"
#include "fwupdate.h"
#include "hostlink.h"
#include "radio.h"

Radio radio;

void setup() {
  hostlink::begin();
  // Tells the app the XIAO has (re)started, e.g. after a firmware update.
  hostlink::event("{\"t\":\"boot\",\"fw\":\"%s\",\"proto\":%d,\"tag\":\"%s\"}", FW_VERSION, PROTOCOL_VERSION,
                  fwupdate::kFirmwareTag);
  radio.begin();
}

void loop() {
  hostlink::poll(radio);
  radio.loop();
  fwupdate::loop();
}
