#include "radio.h"

#include <Preferences.h>
#include <Wire.h>

#include "fwupdate.h"
#include "hostlink.h"

namespace {

Preferences prefs;

const char *boolStr(bool v) { return v ? "true" : "false"; }

}  // namespace

// ---------------------------------------------------------------------------
// Start-up and main loop
// ---------------------------------------------------------------------------

void Radio::begin() {
  pinMode(STATUS_LED_PIN, OUTPUT);
  digitalWrite(STATUS_LED_PIN, STATUS_LED_ACTIVE_LOW ? HIGH : LOW);

  prefs.begin("fmradio", false);
  freqKhz_ = prefs.getUInt("freq", FM_DEFAULT_KHZ);
  if (freqKhz_ < FM_MIN_KHZ || freqKhz_ > FM_MAX_KHZ) freqKhz_ = FM_DEFAULT_KHZ;
  volumeDb_ = prefs.getChar("vol", 0);
  if (volumeDb_ < VOL_MIN_DB || volumeDb_ > VOL_MAX_DB) volumeDb_ = 0;
  mono_ = prefs.getBool("mono", false);
  dsp_ = prefs.getBool("dsp", true);
  // "patchmode": 0 off, 1 automatic (by chip version), 102 or 205 forced.
  // Older firmware kept an on/off "patch" switch; on meant automatic.
  patchMode_ = prefs.getUShort("patchmode", prefs.getBool("patch", TEF_PATCH_DEFAULT) ? 1 : 0);
  if (patchMode_ != 1 && patchMode_ != 102 && patchMode_ != 205) patchMode_ = 0;

  Wire.begin(PIN_I2C_SDA, PIN_I2C_SCL, I2C_CLOCK_HZ);
  delay(TEF_POWERUP_DELAY_MS);
  initChip();
}

void Radio::loop() {
  updateLed();
  saveIfDue();

  const uint32_t now = millis();
  if (!ready_) {
    if (now - lastInitTry_ >= INIT_RETRY_MS) initChip();
    return;
  }

  if (op_ != Op::None) {
    pollOp();
    return;
  }

  if (now - tunedAt_ >= TUNE_SETTLE_MS && now - lastRdsPoll_ >= RDS_POLL_MS) {
    lastRdsPoll_ = now;
    pollRds();
  }

  if (ready_ && static_cast<int32_t>(now - nextStatusAt_) >= 0) {
    nextStatusAt_ = now + STATUS_INTERVAL_MS;
    sendStatus();
  }
}

bool Radio::initChip() {
  lastInitTry_ = millis();
  if (!startChip()) {
    ready_ = false;
    sendChip(tef_.lastError());
    return false;
  }
  ready_ = true;
  ioFailures_ = 0;
  sendChip(nullptr);
  if (tuneChip(freqKhz_)) onTuned(freqKhz_);
  return true;
}

// Starts the chip with the NXP patch that matches its version. The version is
// learned once from the unpatched chip and saved. If the patched start fails,
// the chip runs without a patch and the version is learned again next time.
bool Radio::startChip() {
  // Back to boot state, also after a XIAO restart, so the chip never keeps a
  // patch (or settings) from before.
  tef_.reset(Wire, TEF_I2C_ADDR);
#if TEF_HAS_PATCH
  if (patchMode_ == 0) return tef_.begin(Wire, TEF_I2C_ADDR, TEF_XTAL_HZ, TEF_XTAL_TYPE) && configureChip();
  uint16_t ver = patchMode_;  // 102 or 205 when forced
  if (ver == 1) {
    ver = prefs.getUShort("tefver", 0);
    if (ver != 102 && ver != 205) {
      if (!tef_.begin(Wire, TEF_I2C_ADDR, TEF_XTAL_HZ, TEF_XTAL_TYPE)) return false;
      TefIdentity id;
      if (!tef_.readIdentity(id)) return false;
      ver = static_cast<uint16_t>((id.hw >> 8) * 100 + (id.sw >> 8));
      if (ver != 102 && ver != 205) return configureChip();  // no patch for this version
      prefs.putUShort("tefver", ver);
      tef_.reset(Wire, TEF_I2C_ADDR);
    }
  }
  if (tef_.begin(Wire, TEF_I2C_ADDR, TEF_XTAL_HZ, TEF_XTAL_TYPE, ver)) return configureChip();
  if (patchMode_ == 1) prefs.remove("tefver");
  tef_.reset(Wire, TEF_I2C_ADDR);
#endif
  return tef_.begin(Wire, TEF_I2C_ADDR, TEF_XTAL_HZ, TEF_XTAL_TYPE) && configureChip();
}

bool Radio::configureChip() {
  if (!tef_.setAnalogOut(true)) return false;
  if (!tef_.setDeemphasis(FM_DEEMPHASIS)) return false;
  if (!tef_.enableRds()) return false;
  if (!tef_.setVolume(static_cast<int16_t>(volumeDb_ * 10))) return false;
  if (mono_ && !tef_.setForcedMono(true)) return false;
  // Sound processing is a nice-to-have: if the chip refuses it, still play.
  tef_.setSoundProcessing(dsp_);
  return tef_.setMute(mute_);
}

// ---------------------------------------------------------------------------
// Commands
// ---------------------------------------------------------------------------

const char *Radio::tune(uint32_t khz) {
  if (khz < FM_MIN_KHZ || khz > FM_MAX_KHZ) return "frequency out of band (87500..108000 kHz)";
  if (!ready_) return "radio not ready";
  if (op_ != Op::None) finishOp(opStartKhz_, "cancelled", false);
  khz = (khz + 5) / 10 * 10;  // the chip tunes in 10 kHz steps
  if (!tuneChip(khz)) return tef_.lastError();
  onTuned(khz);
  return nullptr;
}

const char *Radio::step(int dir) {
  if (!ready_) return "radio not ready";
  if (op_ != Op::None) finishOp(opStartKhz_, "cancelled", false);
  const uint32_t khz = nextGridFreq(freqKhz_, dir);
  if (!tuneChip(khz)) return tef_.lastError();
  onTuned(khz);
  return nullptr;
}

const char *Radio::seek(int dir) {
  if (!ready_) return "radio not ready";
  if (op_ != Op::None) finishOp(opStartKhz_, "cancelled", false);
  startOp(Op::Seek, dir);
  return nullptr;
}

const char *Radio::scan() {
  if (!ready_) return "radio not ready";
  if (op_ != Op::None) finishOp(opStartKhz_, "cancelled", false);
  startOp(Op::Scan, 1);
  return nullptr;
}

const char *Radio::stop() {
  if (op_ == Op::None) return "nothing to stop";
  finishOp(opStartKhz_, "cancelled", false);
  return nullptr;
}

const char *Radio::setVolume(int db) {
  if (db < VOL_MIN_DB || db > VOL_MAX_DB) return "volume out of range (-60..24 dB)";
  if (ready_ && !tef_.setVolume(static_cast<int16_t>(db * 10))) return tef_.lastError();
  volumeDb_ = db;
  markDirty();
  nextStatusAt_ = millis();
  return nullptr;
}

const char *Radio::setMute(bool mute) {
  // During seek/scan the chip stays muted; the user's choice applies after.
  if (ready_ && op_ == Op::None && !tef_.setMute(mute)) return tef_.lastError();
  mute_ = mute;
  nextStatusAt_ = millis();
  return nullptr;
}

const char *Radio::setMono(bool mono) {
  if (ready_ && !tef_.setForcedMono(mono)) return tef_.lastError();
  mono_ = mono;
  markDirty();
  nextStatusAt_ = millis();
  return nullptr;
}

const char *Radio::setPatch(uint16_t mode) {
  if (mode != 0 && mode != 1 && mode != 102 && mode != 205) return "usage: PATCH 0, 1, 102 or 205";
#if !TEF_HAS_PATCH
  if (mode != 0) return "built without NXP patches (TEF_HAS_PATCH 0)";
#endif
  if (op_ != Op::None) finishOp(opStartKhz_, "cancelled", false);
  patchMode_ = mode;
  prefs.putUShort("patchmode", mode);
  prefs.remove("patch");
  // Restart the chip so the change applies now (takes about a second).
  if (!initChip()) return tef_.lastError();
  return nullptr;
}

const char *Radio::setSoundProcessing(bool on) {
  if (ready_ && !tef_.setSoundProcessing(on)) return tef_.lastError();
  dsp_ = on;
  markDirty();
  nextStatusAt_ = millis();
  return nullptr;
}

// ---------------------------------------------------------------------------
// Events
// ---------------------------------------------------------------------------

void Radio::sendInfo() {
  TefIdentity id = {0, 0, 0};
  const bool haveId = ready_ && tef_.readIdentity(id);
  hostlink::event(
      "{\"t\":\"info\",\"fw\":\"%s\",\"proto\":%d,\"ready\":%s,\"chip_state\":%u,"
      "\"device\":\"%04X\",\"hw\":\"%04X\",\"sw\":\"%04X\",\"xtal\":%lu,\"patch\":%s,"
      "\"min\":%lu,\"max\":%lu,\"step\":%lu,\"freq\":%lu,\"vol\":%d,\"mute\":%s,\"mono\":%s,\"dsp\":%s,\"patch_on\":%s,\"patch_mode\":%u,\"patch_ver\":%u}",
      FW_VERSION, PROTOCOL_VERSION, boolStr(ready_), tef_.state(), haveId ? id.device : 0,
      haveId ? id.hw : 0, haveId ? id.sw : 0, static_cast<unsigned long>(TEF_XTAL_HZ),
      boolStr(tef_.patchLoaded()), static_cast<unsigned long>(FM_MIN_KHZ),
      static_cast<unsigned long>(FM_MAX_KHZ), static_cast<unsigned long>(FM_STEP_KHZ),
      static_cast<unsigned long>(freqKhz_), volumeDb_, boolStr(mute_), boolStr(mono_),
      boolStr(dsp_), boolStr(patchMode_ != 0), static_cast<unsigned>(patchMode_),
      static_cast<unsigned>(tef_.patchVersion()));
}

const char *Radio::sendStatus() {
  if (!ready_) return "radio not ready";
  TefQuality q;
  bool stereo = false;
  if (!tef_.readQuality(q) || !tef_.readStereo(stereo)) {
    ioFailed();
    return tef_.lastError();
  }
  ioFailures_ = 0;
  hostlink::event(
      "{\"t\":\"status\",\"freq\":%lu,\"level\":%.1f,\"usn\":%.1f,\"wam\":%.1f,"
      "\"offset\":%.1f,\"bw\":%.1f,\"mod\":%.1f,\"stereo\":%s,\"mute\":%s,\"mono\":%s,\"dsp\":%s,\"vol\":%d}",
      static_cast<unsigned long>(freqKhz_), q.level / 10.0, q.usn / 10.0, q.wam / 10.0,
      q.offset / 10.0, q.bandwidth / 10.0, q.modulation / 10.0, boolStr(stereo), boolStr(mute_),
      boolStr(mono_), boolStr(dsp_), volumeDb_);
  return nullptr;
}

void Radio::sendRds() {
  char ps[24];
  char rt[140];
  char pi[5] = "";
  hostlink::jsonEscape(rds_.ps(), ps, sizeof(ps));
  hostlink::jsonEscape(rds_.rt(), rt, sizeof(rt));
  if (rds_.hasPi()) snprintf(pi, sizeof(pi), "%04X", rds_.pi());
  hostlink::event("{\"t\":\"rds\",\"freq\":%lu,\"pi\":\"%s\",\"ps\":\"%s\",\"rt\":\"%s\",\"pty\":%u,\"tp\":%s}",
                  static_cast<unsigned long>(freqKhz_), pi, ps, rt, rds_.pty(), boolStr(rds_.tp()));
}

void Radio::sendChip(const char *error) {
  char msg[160];
  hostlink::jsonEscape(error ? error : "", msg, sizeof(msg));
  hostlink::event("{\"t\":\"chip\",\"ready\":%s,\"chip_state\":%u,\"msg\":\"%s\"}", boolStr(error == nullptr),
                  tef_.state(), msg);
}

// ---------------------------------------------------------------------------
// Tuning helpers
// ---------------------------------------------------------------------------

// The frequency to ask the chip for, so it lands on [khz] (see PATCH_TUNE_RATIO_PPM).
uint32_t Radio::chipKhz(uint32_t khz) const {
  if (tef_.patchVersion() != 102 || PATCH_TUNE_RATIO_PPM == 1000000UL) return khz;  // measured with 102 only
  return static_cast<uint32_t>((static_cast<uint64_t>(khz) * 1000000ULL + PATCH_TUNE_RATIO_PPM / 2) / PATCH_TUNE_RATIO_PPM);
}

bool Radio::tuneChip(uint32_t khz) {
  if (!tef_.tuneFm(static_cast<uint16_t>((chipKhz(khz) + 5) / 10))) {
    ioFailed();
    return false;
  }
  ioFailures_ = 0;
  return true;
}

void Radio::onTuned(uint32_t khz) {
  freqKhz_ = khz;
  tunedAt_ = millis();
  nextStatusAt_ = tunedAt_ + TUNE_SETTLE_MS;
  rds_.reset();
  sendRds();
  markDirty();
}

uint32_t Radio::nextGridFreq(uint32_t khz, int dir) {
  const int32_t maxIdx = static_cast<int32_t>((FM_MAX_KHZ - FM_MIN_KHZ) / FM_STEP_KHZ);
  if (khz < FM_MIN_KHZ) khz = FM_MIN_KHZ;
  const uint32_t rel = khz - FM_MIN_KHZ;
  int32_t idx = static_cast<int32_t>(rel / FM_STEP_KHZ);
  const bool onGrid = rel % FM_STEP_KHZ == 0;
  if (dir > 0) {
    idx += 1;
  } else if (onGrid) {
    idx -= 1;
  }
  if (idx > maxIdx) idx = 0;
  if (idx < 0) idx = maxIdx;
  return FM_MIN_KHZ + static_cast<uint32_t>(idx) * FM_STEP_KHZ;
}

// ---------------------------------------------------------------------------
// Seek and scan (non-blocking: one frequency per settle period)
// ---------------------------------------------------------------------------

void Radio::startOp(Op op, int dir) {
  op_ = op;
  opDir_ = dir >= 0 ? 1 : -1;
  opStartKhz_ = freqKhz_;
  opSteps_ = 0;
  opFound_ = 0;
  opCurKhz_ = op == Op::Scan ? FM_MIN_KHZ - FM_STEP_KHZ : freqKhz_;

  tef_.setMute(true);  // keep the sweep silent
  rds_.reset();
  if (op == Op::Seek) {
    hostlink::event("{\"t\":\"seek\",\"state\":\"start\",\"dir\":%d}", opDir_);
  } else {
    hostlink::event("{\"t\":\"scan\",\"state\":\"start\"}");
  }
  advanceOp();
}

void Radio::advanceOp() {
  if (op_ == Op::Scan) {
    opCurKhz_ += FM_STEP_KHZ;
    if (opCurKhz_ > FM_MAX_KHZ) {
      finishOp(opStartKhz_, "done", opFound_ > 0);
      return;
    }
  } else {
    const uint16_t bandSteps = static_cast<uint16_t>((FM_MAX_KHZ - FM_MIN_KHZ) / FM_STEP_KHZ);
    if (++opSteps_ > bandSteps + 1) {  // went all the way round
      finishOp(opStartKhz_, "done", false);
      return;
    }
    opCurKhz_ = nextGridFreq(opCurKhz_, opDir_);
  }

  if (!tuneChip(opCurKhz_)) {
    if (ready_) {
      finishOp(opStartKhz_, "error", false);
    } else {
      op_ = Op::None;
    }
    return;
  }
  opTunedAt_ = millis();
  // Let the app show the frequency moving.
  hostlink::event("{\"t\":\"%s\",\"state\":\"step\",\"freq\":%lu}", op_ == Op::Seek ? "seek" : "scan",
                  static_cast<unsigned long>(opCurKhz_));
}

void Radio::pollOp() {
  if (millis() - opTunedAt_ < SEEK_SETTLE_MS) return;

  TefQuality q;
  if (!tef_.readQuality(q)) {
    ioFailed();
    if (ready_) {
      finishOp(opStartKhz_, "error", false);
    } else {
      op_ = Op::None;
    }
    return;
  }
  ioFailures_ = 0;

  if (isStation(q)) {
    if (op_ == Op::Seek) {
      finishOp(opCurKhz_, "done", true);
      return;
    }
    ++opFound_;
    hostlink::event("{\"t\":\"station\",\"freq\":%lu,\"level\":%.1f}", static_cast<unsigned long>(opCurKhz_),
                    q.level / 10.0);
  }
  advanceOp();
}

void Radio::finishOp(uint32_t khz, const char *state, bool found) {
  const Op op = op_;
  op_ = Op::None;
  if (khz != opCurKhz_) tuneChip(khz);
  if (ready_) tef_.setMute(mute_);
  onTuned(khz);

  if (op == Op::Seek) {
    hostlink::event("{\"t\":\"seek\",\"state\":\"%s\",\"freq\":%lu,\"found\":%s}", state,
                    static_cast<unsigned long>(khz), boolStr(found));
  } else {
    hostlink::event("{\"t\":\"scan\",\"state\":\"%s\",\"count\":%u}", state, opFound_);
  }
}

bool Radio::isStation(const TefQuality &q) const {
  return q.level >= SEEK_MIN_LEVEL && q.usn <= SEEK_MAX_USN && q.wam <= SEEK_MAX_WAM &&
         abs(q.offset) <= SEEK_MAX_OFFSET;
}

// ---------------------------------------------------------------------------
// RDS, errors, persistence, LED
// ---------------------------------------------------------------------------

void Radio::pollRds() {
  TefRdsBlock block;
  if (!tef_.readRds(block)) {
    ioFailed();
    return;
  }
  ioFailures_ = 0;
  if ((block.status & 0x8000) == 0) return;  // no new group
  if (rds_.feed(block) != 0) sendRds();
}

void Radio::ioFailed() {
  if (++ioFailures_ < IO_FAILURE_LIMIT) return;
  ready_ = false;
  op_ = Op::None;
  lastInitTry_ = millis();
  sendChip("lost contact with the TEF6686");
}

void Radio::markDirty() {
  dirty_ = true;
  dirtyAt_ = millis();
}

void Radio::saveIfDue() {
  if (!dirty_ || millis() - dirtyAt_ < SAVE_DELAY_MS) return;
  dirty_ = false;
  if (prefs.getUInt("freq", 0) != freqKhz_) prefs.putUInt("freq", freqKhz_);
  if (prefs.getChar("vol", 0) != volumeDb_) prefs.putChar("vol", static_cast<int8_t>(volumeDb_));
  if (prefs.getBool("mono", false) != mono_) prefs.putBool("mono", mono_);
  if (prefs.getBool("dsp", true) != dsp_) prefs.putBool("dsp", dsp_);
}

void Radio::updateLed() {
  bool on;
  if (fwupdate::active()) {
    on = (millis() / 50) % 2 == 0;  // flicker while a firmware update is received
  } else if (!ready_) {
    on = (millis() / 500) % 2 == 0;
  } else if (op_ != Op::None) {
    on = (millis() / 100) % 2 == 0;
  } else {
    on = true;
  }
  digitalWrite(STATUS_LED_PIN, (on != (STATUS_LED_ACTIVE_LOW != 0)) ? HIGH : LOW);
}
