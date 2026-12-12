// Minimal I2C driver for the NXP TEF6686 ("Lithio") tuner, FM only.
//
// Every command is written as [module][command][index = 1][16-bit params...],
// big-endian. Reads write the 3-byte header, then read 16-bit words back.
#pragma once

#include <Arduino.h>
#include <Wire.h>

namespace tef {

enum Module : uint8_t {
  kFm = 0x20,
  kAudio = 0x30,
  kAppl = 0x40,
};

// FM module commands
constexpr uint8_t kFmTuneTo = 1;
constexpr uint8_t kFmSetBandwidth = 10;
constexpr uint8_t kFmSetMphSuppression = 20;
constexpr uint8_t kFmSetChannelEqualizer = 22;
constexpr uint8_t kFmSetNoiseBlanker = 23;
constexpr uint8_t kFmSetDeemphasis = 31;
constexpr uint8_t kFmSetSoftmuteMax = 45;
constexpr uint8_t kFmSetHighcutLevel = 52;
constexpr uint8_t kFmSetHighcutNoise = 53;
constexpr uint8_t kFmSetHighcutMph = 54;
constexpr uint8_t kFmSetHighcutMax = 55;
constexpr uint8_t kFmSetStereoMin = 66;
constexpr uint8_t kFmSetRds = 81;
constexpr uint8_t kFmGetQualityData = 129;
constexpr uint8_t kFmGetRdsData = 131;
constexpr uint8_t kFmGetSignalStatus = 133;

// AUDIO module commands
constexpr uint8_t kAudioSetVolume = 10;
constexpr uint8_t kAudioSetMute = 11;
constexpr uint8_t kAudioSetAnaOut = 20;

// APPL module commands
constexpr uint8_t kApplSetReferenceClock = 4;
constexpr uint8_t kApplActivate = 5;
constexpr uint8_t kApplGetOperationStatus = 128;
constexpr uint8_t kApplGetIdentification = 130;

enum class TuneMode : uint16_t {
  Preset = 1,  // normal tune, audio muted briefly
  Search = 2,
  AfUpdate = 3,
  Jump = 4,
  Check = 5,
};

// APPL_Get_Operation_Status values
enum State : uint16_t {
  kStateBoot = 0,     // waiting for (optional) patch and firmware start
  kStateIdle = 1,     // firmware running, reference clock not set yet
  kStateActive = 2,   // 2 and above: radio running
};

}  // namespace tef

struct TefQuality {
  uint16_t status;
  int16_t level;        // 0.1 dBuV
  uint16_t usn;         // 0.1 %  ultrasonic noise
  uint16_t wam;         // 0.1 %  wideband AM (multipath)
  int16_t offset;       // 0.1 kHz
  uint16_t bandwidth;   // 0.1 kHz
  uint16_t modulation;  // 0.1 %
};

struct TefRdsBlock {
  uint16_t status;  // bit 15 = a new group is available
  uint16_t a, b, c, d;
  uint16_t errors;  // 2 bits per block: A [15:14], B [13:12], C [11:10], D [9:8]
};

struct TefIdentity {
  uint16_t device;
  uint16_t hw;
  uint16_t sw;
};

class Tef6686 {
 public:
  // Brings the chip from power-on to the active state. Safe to call again
  // when the chip is already running (it then only checks the state).
  // patchVersion: 0 = start from ROM only, 102 or 205 = load that NXP patch
  // first (only possible while the chip is in its boot state).
  bool begin(TwoWire &wire, uint8_t address, uint32_t xtalHz, uint16_t xtalType,
             uint16_t patchVersion = 0);
  // Puts the chip back into its boot state.
  void reset(TwoWire &wire, uint8_t address);

  bool readState(uint16_t &state);
  bool readIdentity(TefIdentity &id);

  bool tuneFm(uint16_t freq10kHz, tef::TuneMode mode = tef::TuneMode::Preset);
  bool readQuality(TefQuality &q);
  bool readStereo(bool &stereo);
  bool readRds(TefRdsBlock &block);

  bool setVolume(int16_t tenthsDb);  // -599 .. +240
  bool setMute(bool mute);
  bool setForcedMono(bool mono);
  bool setDeemphasis(uint16_t tenthsUs);
  // Noise blanker, multipath suppression, channel equalizer, soft mute and
  // high cut on or off, with the values in config.h. Also sets automatic
  // bandwidth (either way).
  bool setSoundProcessing(bool on);
  bool enableRds();
  bool setAnalogOut(bool on);

  uint16_t state() const { return state_; }
  bool patchLoaded() const { return patchLoaded_; }
  // 102 or 205 while that patch is loaded, else 0.
  uint16_t patchVersion() const { return patchLoaded_ ? patchVersion_ : 0; }
  const char *lastError() const { return err_; }

 private:
  static constexpr uint8_t kMaxParams = 8;

  bool cmd(uint8_t module, uint8_t command, const uint16_t *params, uint8_t count);
  bool read(uint8_t module, uint8_t command, uint16_t *out, uint8_t words);
  bool rawWrite(const uint8_t *data, size_t len);
  bool loadPatch(uint16_t version);
  bool sendPatchInit();
  bool loadBlob(const uint8_t *data, size_t len);

  TwoWire *wire_ = nullptr;
  uint8_t addr_ = 0x64;
  uint16_t state_ = 0xFFFF;
  bool patchLoaded_ = false;
  uint16_t patchVersion_ = 0;
  const char *err_ = "";
};
