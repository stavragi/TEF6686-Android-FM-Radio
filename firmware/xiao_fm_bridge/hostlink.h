// USB serial link to the head unit.
//
// The head unit sends plain-text commands, one per line ("TUNE 101800").
// The XIAO answers with one JSON object per line ({"t":"status",...}).
// See docs/usb-protocol.md for the full list.
#pragma once

#include <Arduino.h>

class Radio;

namespace hostlink {

void begin();

// Reads incoming bytes and runs complete command lines.
void poll(Radio &radio);

// Sends one event line. The format string must produce a JSON object.
void event(const char *fmt, ...) __attribute__((format(printf, 1, 2)));

// Escapes a string for use inside JSON quotes. Always NUL-terminates.
void jsonEscape(const char *in, char *out, size_t outSize);

}  // namespace hostlink
