#include "fwupdate.h"

#include <Update.h>
#include <esp_ota_ops.h>
#include <mbedtls/base64.h>

#include "config.h"
#include "hostlink.h"

#define FW_STR2(x) #x
#define FW_STR(x) FW_STR2(x)

namespace fwupdate {

// Keep this format: the app reads board, version and proto from it.
const char kFirmwareTag[] =
    "FMBRIDGE-FW;board=" FW_BOARD ";version=" FW_VERSION ";proto=" FW_STR(PROTOCOL_VERSION) ";";

namespace {

bool active_ = false;
uint32_t size_ = 0;
uint32_t received_ = 0;
uint32_t lastActivity_ = 0;
uint32_t restartAt_ = 0;  // 0 = no restart pending
bool confirmed_ = false;
uint8_t chunk_[FW_CHUNK_MAX];

void ok(const char *cmd) { hostlink::event("{\"t\":\"ok\",\"cmd\":\"%s\"}", cmd); }

void err(const char *cmd, const char *msg) {
  char e[120];
  hostlink::jsonEscape(msg, e, sizeof(e));
  hostlink::event("{\"t\":\"err\",\"cmd\":\"%s\",\"msg\":\"%s\"}", cmd, e);
}

// Error that also tells the app where to continue.
void errAt(const char *cmd, const char *msg) {
  char e[120];
  hostlink::jsonEscape(msg, e, sizeof(e));
  hostlink::event("{\"t\":\"err\",\"cmd\":\"%s\",\"msg\":\"%s\",\"next\":%lu}", cmd, e,
                  static_cast<unsigned long>(received_));
}

void ackData() {
  hostlink::event("{\"t\":\"ok\",\"cmd\":\"FWDATA\",\"next\":%lu}", static_cast<unsigned long>(received_));
}

bool parseU32(const char *s, uint32_t &out) {
  if (s == nullptr || *s == '\0') return false;
  char *end = nullptr;
  const unsigned long v = strtoul(s, &end, 10);
  if (end == s || *end != '\0') return false;
  out = static_cast<uint32_t>(v);
  return true;
}

bool isMd5(const char *s) {
  if (s == nullptr || strlen(s) != 32) return false;
  for (const char *p = s; *p; ++p) {
    if (!isxdigit(static_cast<unsigned char>(*p))) return false;
  }
  return true;
}

void stop() {
  if (active_) Update.abort();
  active_ = false;
}

// FWBEGIN <size> <md5>
void beginUpdate(char *args) {
  char *save = nullptr;
  const char *sizeArg = strtok_r(args, " \t", &save);
  const char *md5Arg = strtok_r(nullptr, " \t", &save);
  uint32_t size = 0;
  if (!parseU32(sizeArg, size) || size == 0 || !isMd5(md5Arg)) {
    err("FWBEGIN", "usage: FWBEGIN <size> <md5>");
    return;
  }
  if (restartAt_ != 0) {
    err("FWBEGIN", "restarting");
    return;
  }

  stop();
  const esp_partition_t *slot = esp_ota_get_next_update_partition(nullptr);
  if (slot == nullptr) {
    err("FWBEGIN", "no spare firmware slot");
    return;
  }
  if (size > slot->size) {
    err("FWBEGIN", "firmware too big");
    return;
  }
  if (!Update.begin(size, U_FLASH)) {
    err("FWBEGIN", Update.errorString());
    return;
  }
  if (!Update.setMD5(md5Arg)) {
    Update.abort();
    err("FWBEGIN", "bad MD5");
    return;
  }

  active_ = true;
  size_ = size;
  received_ = 0;
  lastActivity_ = millis();
  hostlink::event("{\"t\":\"ok\",\"cmd\":\"FWBEGIN\",\"chunk\":%u,\"max\":%lu}", static_cast<unsigned>(FW_CHUNK_MAX),
                  static_cast<unsigned long>(slot->size));
}

// FWDATA <offset> <base64>
void receiveData(char *args) {
  char *save = nullptr;
  const char *offsetArg = strtok_r(args, " \t", &save);
  const char *data = strtok_r(nullptr, " \t", &save);
  if (!active_) {
    err("FWDATA", "no update in progress");
    return;
  }
  uint32_t offset = 0;
  if (!parseU32(offsetArg, offset) || data == nullptr) {
    errAt("FWDATA", "usage: FWDATA <offset> <base64>");
    return;
  }
  lastActivity_ = millis();

  if (offset < received_) {
    // The app sent this chunk again because our reply got lost. It's already written.
    ackData();
    return;
  }
  if (offset > received_) {
    errAt("FWDATA", "offset mismatch");
    return;
  }

  size_t len = 0;
  const int rc = mbedtls_base64_decode(chunk_, sizeof(chunk_), &len, reinterpret_cast<const unsigned char *>(data),
                                       strlen(data));
  if (rc != 0 || len == 0) {
    errAt("FWDATA", "bad chunk");
    return;
  }
  if (received_ + len > size_) {
    stop();
    err("FWDATA", "more data than announced");
    return;
  }
  if (Update.write(chunk_, len) != len) {
    const char *why = Update.errorString();
    stop();
    err("FWDATA", why);
    return;
  }
  received_ += static_cast<uint32_t>(len);
  ackData();
}

// FWEND: checks the MD5 and the image, selects it for the next start and restarts.
void endUpdate() {
  if (!active_) {
    err("FWEND", "no update in progress");
    return;
  }
  if (received_ != size_) {
    errAt("FWEND", "firmware incomplete");
    return;
  }
  active_ = false;
  if (!Update.end()) {
    err("FWEND", Update.errorString());
    return;
  }
  ok("FWEND");
  restartAt_ = millis() + FW_RESTART_DELAY_MS;
  if (restartAt_ == 0) restartAt_ = 1;
}

}  // namespace

void command(const char *cmd, char *args) {
  if (!strcmp(cmd, "FWBEGIN")) {
    beginUpdate(args);
  } else if (!strcmp(cmd, "FWDATA")) {
    receiveData(args);
  } else if (!strcmp(cmd, "FWEND")) {
    endUpdate();
  } else if (!strcmp(cmd, "FWABORT")) {
    stop();
    ok("FWABORT");
  } else {
    err(cmd, "unknown command, send HELP");
  }
}

void loop() {
  const uint32_t now = millis();
  if (active_ && now - lastActivity_ > FW_IDLE_TIMEOUT_MS) {
    stop();
    hostlink::event("{\"t\":\"fw\",\"state\":\"aborted\",\"msg\":\"timed out\"}");
  }
  if (restartAt_ != 0 && static_cast<int32_t>(now - restartAt_) >= 0) {
    Serial.flush();
    ESP.restart();
  }
}

bool active() { return active_; }

void confirmRunningFirmware() {
  if (confirmed_) return;
  confirmed_ = true;
#ifdef CONFIG_APP_ROLLBACK_ENABLE
  const esp_partition_t *running = esp_ota_get_running_partition();
  esp_ota_img_states_t state;
  if (running != nullptr && esp_ota_get_state_partition(running, &state) == ESP_OK &&
      state == ESP_OTA_IMG_PENDING_VERIFY) {
    esp_ota_mark_app_valid_cancel_rollback();
    hostlink::event("{\"t\":\"fw\",\"state\":\"confirmed\",\"fw\":\"%s\"}", FW_VERSION);
  }
#endif
}

}  // namespace fwupdate

// Arduino-ESP32 normally keeps a new firmware as soon as it starts. Returning
// true here leaves that decision to fwupdate::confirmRunningFirmware(), so a
// firmware that can't talk to the app is undone at the next reset.
extern "C" bool verifyRollbackLater() { return true; }
