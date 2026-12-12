#include "tef6686.h"

#include "config.h"
#include "tef_patch.h"

using namespace tef;

bool Tef6686::begin(TwoWire &wire, uint8_t address, uint32_t xtalHz, uint16_t xtalType,
                    uint16_t patchVersion) {
  wire_ = &wire;
  addr_ = address;
  patchLoaded_ = false;

  wire_->beginTransmission(addr_);
  if (wire_->endTransmission() != 0) {
    err_ = "no I2C answer at 0x64: check SDA/SCL wiring, pull-ups and module power";
    return false;
  }

  uint16_t st = 0;
  if (!readState(st)) return false;

  if (st == kStateBoot) {
    static const uint8_t kInitClear[] = {0x1C, 0x00, 0x00};
    if (!rawWrite(kInitClear, sizeof(kInitClear))) return false;
    if (patchVersion != 0) {
      delay(100);
      if (!loadPatch(patchVersion)) return false;
      delay(50);  // as the open-source drivers do before starting the patched firmware
    }

    static const uint8_t kStartFirmware[] = {0x14, 0x00, 0x01};
    if (!rawWrite(kStartFirmware, sizeof(kStartFirmware))) return false;
    delay(50);
    if (!readState(st)) return false;
  }

  if (st == kStateIdle) {
    const uint16_t clock[] = {
        static_cast<uint16_t>(xtalHz >> 16),
        static_cast<uint16_t>(xtalHz & 0xFFFF),
        xtalType,
    };
    if (!cmd(kAppl, kApplSetReferenceClock, clock, 3)) return false;

    const uint16_t activate[] = {1};
    if (!cmd(kAppl, kApplActivate, activate, 1)) return false;
    delay(100);
    if (!readState(st)) return false;
  }

  if (st < kStateActive || st > 10) {
    err_ = st == kStateBoot
               ? "chip stayed in boot state: it may need the NXP patch (see tef_patch.h)"
               : "chip did not become active: check TEF_XTAL_HZ in config.h";
    return false;
  }
  if (patchLoaded_ && !sendPatchInit()) return false;
  return true;
}

void Tef6686::reset(TwoWire &wire, uint8_t address) {
  // Software reset back to the boot state, so a patch can be loaded even when
  // the chip kept running while the XIAO restarted. The chip may not
  // acknowledge it, so the result is not checked.
  static const uint8_t kReset[] = {0x1E, 0x5A, 0x01, 0x5A, 0x5A};
  wire.beginTransmission(address);
  wire.write(kReset, sizeof(kReset));
  wire.endTransmission();
  patchLoaded_ = false;
  state_ = 0xFFFF;
  delay(100);
}

// Settings PE5PVB's TEF6686_ESP32 sends right after starting the patched chip
// (tuner_init_tab), then normal operating mode. Several FM commands here have
// no public name; the values are copied as they are.
// Each entry: length, then [module][command][index][params...].
bool Tef6686::sendPatchInit() {
  static const uint8_t kTable[] = {
      17, 0x20, 0x26, 0x01, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFC, 0xFF, 0xF8, 0x00, 0x00,
      9,  0x20, 0x36, 0x01, 0x00, 0x00, 0x01, 0x68, 0x01, 0x2C,  // FM Set_Highcut_Mph
      7,  0x20, 0x37, 0x01, 0x00, 0x00, 0x0F, 0xA0,              // FM Set_Highcut_Max
      7,  0x20, 0x39, 0x01, 0x00, 0x00, 0x00, 0x64,              // FM Set_Lowcut_Max
      7,  0x20, 0x3A, 0x01, 0x00, 0x00, 0x00, 0x14,              // FM Set_Lowcut_Min
      11, 0x20, 0x3C, 0x01, 0x00, 0x3C, 0x00, 0x78, 0x00, 0x64, 0x00, 0xC8,
      11, 0x20, 0x46, 0x01, 0x01, 0xF4, 0x07, 0xD0, 0x00, 0xC8, 0x00, 0xC8,
      9,  0x20, 0x48, 0x01, 0x00, 0x00, 0x02, 0x58, 0x00, 0xF0,  // FM Set_StHiBlend_Level
      9,  0x20, 0x49, 0x01, 0x00, 0x00, 0x00, 0xA0, 0x00, 0x8C,  // FM Set_StHiBlend_Noise
      9,  0x20, 0x4A, 0x01, 0x00, 0x00, 0x00, 0xA0, 0x00, 0x8C,  // FM Set_StHiBlend_Mph
      7,  0x20, 0x4B, 0x01, 0x00, 0x00, 0x0F, 0xA0,              // FM Set_StHiBlend_Max
      7,  0x30, 0x15, 0x01, 0x00, 0x80, 0x00, 0x01,              // AUDIO: DAC analog out on
      7,  0x30, 0x0D, 0x01, 0x00, 0x80, 0x00, 0xE0,              // AUDIO: DAC fed from the radio
      0,
  };
  for (size_t i = 0; kTable[i] != 0; i += kTable[i] + 1) {
    if (!rawWrite(&kTable[i + 1], kTable[i])) return false;
    delay(2);
  }
  // APPL Set_OperationMode 0 = normal (PE5PVB goes standby, then normal before the first tune).
  static const uint8_t kNormal[] = {0x40, 0x01, 0x01, 0x00, 0x00};
  return rawWrite(kNormal, sizeof(kNormal));
}

bool Tef6686::readState(uint16_t &state) {
  uint16_t word = 0;
  if (!read(kAppl, kApplGetOperationStatus, &word, 1)) return false;
  state_ = word;
  state = word;
  return true;
}

bool Tef6686::readIdentity(TefIdentity &id) {
  uint16_t w[3];
  if (!read(kAppl, kApplGetIdentification, w, 3)) return false;
  id.device = w[0];
  id.hw = w[1];
  id.sw = w[2];
  return true;
}

bool Tef6686::tuneFm(uint16_t freq10kHz, TuneMode mode) {
  const uint16_t p[] = {static_cast<uint16_t>(mode), freq10kHz};
  return cmd(kFm, kFmTuneTo, p, 2);
}

bool Tef6686::readQuality(TefQuality &q) {
  uint16_t w[7];
  if (!read(kFm, kFmGetQualityData, w, 7)) return false;
  q.status = w[0];
  q.level = static_cast<int16_t>(w[1]);
  q.usn = w[2];
  q.wam = w[3];
  q.offset = static_cast<int16_t>(w[4]);
  q.bandwidth = w[5];
  q.modulation = w[6];
  return true;
}

bool Tef6686::readStereo(bool &stereo) {
  uint16_t w = 0;
  if (!read(kFm, kFmGetSignalStatus, &w, 1)) return false;
  stereo = (w & 0x8000) != 0;
  return true;
}

bool Tef6686::readRds(TefRdsBlock &block) {
  uint16_t w[6];
  if (!read(kFm, kFmGetRdsData, w, 6)) return false;
  block.status = w[0];
  block.a = w[1];
  block.b = w[2];
  block.c = w[3];
  block.d = w[4];
  block.errors = w[5];
  return true;
}

bool Tef6686::setVolume(int16_t tenthsDb) {
  const uint16_t p[] = {static_cast<uint16_t>(tenthsDb)};
  return cmd(kAudio, kAudioSetVolume, p, 1);
}

bool Tef6686::setMute(bool mute) {
  const uint16_t p[] = {static_cast<uint16_t>(mute ? 1 : 0)};
  return cmd(kAudio, kAudioSetMute, p, 1);
}

bool Tef6686::setForcedMono(bool mono) {
  // FM_Set_Stereo_Min: mode 2 = forced mono, 0 = off. Second value is the
  // channel-separation limit used by mode 1 (not used here).
  const uint16_t p[] = {static_cast<uint16_t>(mono ? 2 : 0), 400};
  return cmd(kFm, kFmSetStereoMin, p, 2);
}

bool Tef6686::setDeemphasis(uint16_t tenthsUs) {
  const uint16_t p[] = {tenthsUs};
  return cmd(kFm, kFmSetDeemphasis, p, 1);
}

bool Tef6686::setSoundProcessing(bool on) {
  // Command numbers and parameter order follow NXP's TEF668x user manual as
  // used by open-source TEF6686 drivers. Mode 0 always means off.
  const uint16_t onOff = on ? 1 : 0;
  // Level/noise/multipath controls use mode 3 for "on".
  const uint16_t dyn = on ? 3 : 0;

  const uint16_t bw[] = {1, DSP_BW_AUTO_MAX, DSP_BW_SENSITIVITY, DSP_BW_LOW_LEVEL};
  if (!cmd(kFm, kFmSetBandwidth, bw, 4)) return false;
  if (!cmd(kFm, kFmSetMphSuppression, &onOff, 1)) return false;
  if (!cmd(kFm, kFmSetChannelEqualizer, &onOff, 1)) return false;
  const uint16_t nb[] = {onOff, DSP_NB_SENSITIVITY};
  if (!cmd(kFm, kFmSetNoiseBlanker, nb, 2)) return false;
  const uint16_t sm[] = {onOff, DSP_SOFTMUTE_MAX};
  if (!cmd(kFm, kFmSetSoftmuteMax, sm, 2)) return false;
  const uint16_t hc[] = {dyn, DSP_HIGHCUT_START, DSP_HIGHCUT_SLOPE};
  if (!cmd(kFm, kFmSetHighcutLevel, hc, 3)) return false;
  if (!cmd(kFm, kFmSetHighcutNoise, hc, 3)) return false;
  if (!cmd(kFm, kFmSetHighcutMph, hc, 3)) return false;
  const uint16_t hcMax[] = {onOff, DSP_HIGHCUT_MAX_HZ};
  return cmd(kFm, kFmSetHighcutMax, hcMax, 2);
}

bool Tef6686::enableRds() {
  // mode 1 = RDS decoder, restart 1 = restart decoder, interface 0 = no pin
  const uint16_t p[] = {1, 1, 0};
  return cmd(kFm, kFmSetRds, p, 3);
}

bool Tef6686::setAnalogOut(bool on) {
  // signal 128 = DAC L/R analog output
  const uint16_t p[] = {128, static_cast<uint16_t>(on ? 1 : 0)};
  return cmd(kAudio, kAudioSetAnaOut, p, 2);
}

bool Tef6686::cmd(uint8_t module, uint8_t command, const uint16_t *params, uint8_t count) {
  if (count > kMaxParams) {
    err_ = "too many command parameters";
    return false;
  }
  uint8_t buf[3 + 2 * kMaxParams];
  buf[0] = module;
  buf[1] = command;
  buf[2] = 1;  // index, always 1
  for (uint8_t i = 0; i < count; ++i) {
    buf[3 + 2 * i] = static_cast<uint8_t>(params[i] >> 8);
    buf[4 + 2 * i] = static_cast<uint8_t>(params[i] & 0xFF);
  }
  return rawWrite(buf, 3 + 2 * count);
}

bool Tef6686::read(uint8_t module, uint8_t command, uint16_t *out, uint8_t words) {
  const uint8_t header[3] = {module, command, 1};
  if (!rawWrite(header, sizeof(header))) return false;

  const size_t want = static_cast<size_t>(words) * 2;
  if (wire_->requestFrom(addr_, want) != want) {
    err_ = "I2C read returned too few bytes";
    return false;
  }
  for (uint8_t i = 0; i < words; ++i) {
    const uint8_t hi = static_cast<uint8_t>(wire_->read());
    const uint8_t lo = static_cast<uint8_t>(wire_->read());
    out[i] = static_cast<uint16_t>((hi << 8) | lo);
  }
  return true;
}

bool Tef6686::rawWrite(const uint8_t *data, size_t len) {
  wire_->beginTransmission(addr_);
  wire_->write(data, len);
  if (wire_->endTransmission() != 0) {
    err_ = "I2C write was not acknowledged";
    return false;
  }
  return true;
}

bool Tef6686::loadPatch(uint16_t version) {
#if TEF_HAS_PATCH
  const uint8_t *patch = nullptr;
  const uint8_t *lut = nullptr;
  size_t patchLen = 0;
  size_t lutLen = 0;
  if (version == 102) {
    patch = pPatchBytes102;
    patchLen = PatchSize102;
    lut = pLutBytes102;
    lutLen = LutSize102;
  } else if (version == 205) {
    patch = pPatchBytes205;
    patchLen = PatchSize205;
    lut = pLutBytes205;
    lutLen = LutSize205;
  } else {
    err_ = "no NXP patch for this chip version";
    return false;
  }
  // Same order and pauses as the open-source drivers: code first, then the
  // lookup table, each between "enter mode" and "leave mode" writes.
  static const uint8_t kPatchMode[] = {0x1C, 0x00, 0x74};
  static const uint8_t kLutMode[] = {0x1C, 0x00, 0x75};
  static const uint8_t kInitClear[] = {0x1C, 0x00, 0x00};
  if (!rawWrite(kPatchMode, sizeof(kPatchMode))) return false;
  if (!loadBlob(patch, patchLen)) return false;
  if (!rawWrite(kInitClear, sizeof(kInitClear))) return false;
  delay(100);
  if (!rawWrite(kLutMode, sizeof(kLutMode))) return false;
  if (!loadBlob(lut, lutLen)) return false;
  if (!rawWrite(kInitClear, sizeof(kInitClear))) return false;
  patchLoaded_ = true;
  patchVersion_ = version;
  return true;
#else
  (void)version;
  err_ = "built without NXP patches (TEF_HAS_PATCH 0)";
  return false;
#endif
}

bool Tef6686::loadBlob(const uint8_t *data, size_t len) {
  uint8_t buf[1 + 24];
  buf[0] = 0x1B;
  while (len > 0) {
    const size_t n = len < 24 ? len : 24;
    memcpy(buf + 1, data, n);
    if (!rawWrite(buf, n + 1)) return false;
    delay(2);
    data += n;
    len -= n;
  }
  return true;
}
