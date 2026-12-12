// Firmware update through the USB link.
//
// The head unit app sends the new firmware in chunks (FWBEGIN, FWDATA...,
// FWEND). It is written to the spare firmware slot, and the XIAO only
// switches to it once the whole file has passed the MD5 and ESP-IDF image
// checks. The radio keeps playing while the file is being sent.
//
// Safety net: after an update, the new firmware is only kept once the app
// has talked to it. If it can't (it crashes, or USB doesn't work), the next
// reset goes back to the previous firmware automatically.
#pragma once

#include <Arduino.h>

namespace fwupdate {

// Text the app looks for in a firmware file before sending it, so only
// firmware built from this project can be installed.
extern const char kFirmwareTag[];

// Runs FWBEGIN, FWDATA, FWEND or FWABORT. `args` is the rest of the line.
void command(const char *cmd, char *args);

// Gives up on a stalled update and restarts after a finished one. Call from loop().
void loop();

// True while a firmware file is being received.
bool active();

// Call when the app sends a command: keeps a freshly installed firmware.
void confirmRunningFirmware();

}  // namespace fwupdate
