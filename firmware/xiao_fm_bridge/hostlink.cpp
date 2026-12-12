#include "hostlink.h"

#include <stdarg.h>

#include "config.h"
#include "fwupdate.h"
#include "radio.h"

namespace hostlink {
namespace {

char line_[CMD_MAX_LEN + 1];
size_t lineLen_ = 0;
bool overflow_ = false;

void reply(const char *cmd, const char *err) {
  char c[24];
  jsonEscape(cmd, c, sizeof(c));
  if (err == nullptr) {
    event("{\"t\":\"ok\",\"cmd\":\"%s\"}", c);
  } else {
    char e[160];
    jsonEscape(err, e, sizeof(e));
    event("{\"t\":\"err\",\"cmd\":\"%s\",\"msg\":\"%s\"}", c, e);
  }
}

bool parseLong(const char *s, long &out) {
  if (s == nullptr || *s == '\0') return false;
  char *end = nullptr;
  out = strtol(s, &end, 10);
  return end != s && *end == '\0';
}

bool parseBool(const char *s, bool &out) {
  if (s == nullptr) return false;
  if (!strcmp(s, "1") || !strcasecmp(s, "ON")) {
    out = true;
    return true;
  }
  if (!strcmp(s, "0") || !strcasecmp(s, "OFF")) {
    out = false;
    return true;
  }
  return false;
}

bool parseDir(const char *s, int &dir) {
  if (s == nullptr) return false;
  if (!strcmp(s, "+") || !strcasecmp(s, "UP") || !strcmp(s, "1")) {
    dir = 1;
    return true;
  }
  if (!strcmp(s, "-") || !strcasecmp(s, "DOWN") || !strcmp(s, "-1")) {
    dir = -1;
    return true;
  }
  return false;
}

// "101800" (kHz) or "101.8" (MHz)
bool parseFreq(const char *s, uint32_t &khz) {
  if (s == nullptr || *s == '\0') return false;
  if (strchr(s, '.') != nullptr) {
    char *end = nullptr;
    const float mhz = strtof(s, &end);
    if (end == s || *end != '\0' || mhz <= 0) return false;
    khz = static_cast<uint32_t>(lroundf(mhz * 1000.0f));
    return true;
  }
  long v = 0;
  if (!parseLong(s, v) || v <= 0) return false;
  khz = static_cast<uint32_t>(v);
  return true;
}

void sendHelp() {
  event(
      "{\"t\":\"help\",\"cmds\":[\"PING\",\"INFO\",\"STATUS\",\"TUNE <kHz|MHz.x>\",\"STEP +|-\","
      "\"SEEK +|-\",\"SCAN\",\"STOP\",\"VOL <dB>\",\"MUTE 0|1\",\"MONO 0|1\",\"DSP 0|1\",\"PATCH 0|1|102|205\","
      "\"FWBEGIN <size> <md5>\",\"FWDATA <offset> <base64>\",\"FWEND\",\"FWABORT\"]}");
}

void handle(char *text, Radio &radio) {
  char *save = nullptr;
  char *cmd = strtok_r(text, " \t", &save);
  if (cmd == nullptr) return;
  for (char *p = cmd; *p; ++p) *p = static_cast<char>(toupper(static_cast<unsigned char>(*p)));

  // The app can talk to this firmware, so keep it if it was just installed.
  fwupdate::confirmRunningFirmware();

  if (!strncmp(cmd, "FW", 2)) {
    fwupdate::command(cmd, save);
    return;
  }

  char *arg = strtok_r(nullptr, " \t", &save);

  const char *err = nullptr;
  if (!strcmp(cmd, "PING")) {
    event("{\"t\":\"pong\"}");
    return;
  } else if (!strcmp(cmd, "INFO")) {
    radio.sendInfo();
    return;
  } else if (!strcmp(cmd, "HELP")) {
    sendHelp();
    return;
  } else if (!strcmp(cmd, "STATUS")) {
    err = radio.sendStatus();
    if (err == nullptr) radio.sendRds();
  } else if (!strcmp(cmd, "TUNE")) {
    uint32_t khz = 0;
    err = parseFreq(arg, khz) ? radio.tune(khz) : "usage: TUNE <kHz> or TUNE <MHz.x>";
  } else if (!strcmp(cmd, "STEP")) {
    int dir = 0;
    err = parseDir(arg, dir) ? radio.step(dir) : "usage: STEP + or STEP -";
  } else if (!strcmp(cmd, "SEEK")) {
    int dir = 0;
    err = parseDir(arg, dir) ? radio.seek(dir) : "usage: SEEK + or SEEK -";
  } else if (!strcmp(cmd, "SCAN")) {
    err = radio.scan();
  } else if (!strcmp(cmd, "STOP")) {
    err = radio.stop();
  } else if (!strcmp(cmd, "VOL")) {
    long db = 0;
    err = parseLong(arg, db) ? radio.setVolume(static_cast<int>(db)) : "usage: VOL <dB>";
  } else if (!strcmp(cmd, "MUTE")) {
    bool on = false;
    err = parseBool(arg, on) ? radio.setMute(on) : "usage: MUTE 0 or MUTE 1";
  } else if (!strcmp(cmd, "MONO")) {
    bool on = false;
    err = parseBool(arg, on) ? radio.setMono(on) : "usage: MONO 0 or MONO 1";
  } else if (!strcmp(cmd, "DSP")) {
    bool on = false;
    err = parseBool(arg, on) ? radio.setSoundProcessing(on) : "usage: DSP 0 or DSP 1";
  } else if (!strcmp(cmd, "PATCH")) {
    long mode = -1;
    err = parseLong(arg, mode) ? radio.setPatch(static_cast<uint16_t>(mode < 0 || mode > 999 ? 999 : mode))
                               : "usage: PATCH 0, 1, 102 or 205";
  } else {
    err = "unknown command, send HELP";
  }
  reply(cmd, err);
}

}  // namespace

void begin() {
#if ARDUINO_USB_CDC_ON_BOOT
  Serial.setTxBufferSize(USB_TX_BUFFER);
  Serial.setRxBufferSize(USB_RX_BUFFER);
#endif
  Serial.begin(115200);
#if ARDUINO_USB_CDC_ON_BOOT
  Serial.setTxTimeoutMs(USB_TX_TIMEOUT_MS);
#endif
}

void poll(Radio &radio) {
  while (Serial.available() > 0) {
    const int c = Serial.read();
    if (c < 0) break;
    if (c == '\n' || c == '\r') {
      if (overflow_) {
        reply("?", "command line too long");
      } else if (lineLen_ > 0) {
        line_[lineLen_] = '\0';
        handle(line_, radio);
      }
      lineLen_ = 0;
      overflow_ = false;
    } else if (lineLen_ < CMD_MAX_LEN) {
      line_[lineLen_++] = static_cast<char>(c);
    } else {
      overflow_ = true;
    }
  }
}

void event(const char *fmt, ...) {
  char buf[EVENT_MAX_LEN];
  va_list ap;
  va_start(ap, fmt);
  int n = vsnprintf(buf, sizeof(buf) - 1, fmt, ap);
  va_end(ap);
  if (n < 0) return;
  if (static_cast<size_t>(n) > sizeof(buf) - 2) n = sizeof(buf) - 2;
  buf[n++] = '\n';
  Serial.write(reinterpret_cast<const uint8_t *>(buf), static_cast<size_t>(n));
}

void jsonEscape(const char *in, char *out, size_t outSize) {
  if (outSize == 0) return;
  size_t o = 0;
  for (const char *p = in; p != nullptr && *p != '\0'; ++p) {
    const unsigned char ch = static_cast<unsigned char>(*p);
    const char *esc = nullptr;
    char tmp[7];
    if (ch == '"') {
      esc = "\\\"";
    } else if (ch == '\\') {
      esc = "\\\\";
    } else if (ch < 0x20) {
      snprintf(tmp, sizeof(tmp), "\\u%04x", ch);
      esc = tmp;
    }
    const size_t need = esc ? strlen(esc) : 1;
    if (o + need >= outSize) break;
    if (esc) {
      memcpy(out + o, esc, need);
    } else {
      out[o] = static_cast<char>(ch);
    }
    o += need;
  }
  out[o] = '\0';
}

}  // namespace hostlink
