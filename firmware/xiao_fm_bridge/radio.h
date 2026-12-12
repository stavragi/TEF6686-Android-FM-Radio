// Radio controller: owns the TEF6686, runs seek/scan without blocking,
// polls RDS and signal quality, and saves settings to flash.
#pragma once

#include <Arduino.h>

#include "config.h"
#include "rds_decoder.h"
#include "tef6686.h"

class Radio {
 public:
  void begin();
  void loop();

  // Commands from the head unit. Each returns nullptr on success, or an
  // error message to send back.
  const char *tune(uint32_t khz);
  const char *step(int dir);
  const char *seek(int dir);
  const char *scan();
  const char *stop();
  const char *setVolume(int db);
  const char *setMute(bool mute);
  const char *setMono(bool mono);
  const char *setSoundProcessing(bool on);
  // Turns loading the NXP patch on or off (saved) and restarts the chip.
  const char *setPatch(uint16_t mode);  // 0 off, 1 automatic, 102 or 205 forced

  void sendInfo();
  const char *sendStatus();
  void sendRds();

 private:
  enum class Op : uint8_t { None, Seek, Scan };

  bool initChip();
  bool startChip();
  bool configureChip();
  bool tuneChip(uint32_t khz);
  uint32_t chipKhz(uint32_t khz) const;
  void onTuned(uint32_t khz);

  void startOp(Op op, int dir);
  void pollOp();
  void advanceOp();
  void finishOp(uint32_t khz, const char *state, bool found);
  bool isStation(const TefQuality &q) const;
  static uint32_t nextGridFreq(uint32_t khz, int dir);

  void pollRds();
  void ioFailed();
  void markDirty();
  void saveIfDue();
  void updateLed();
  void sendChip(const char *error);

  Tef6686 tef_;
  RdsDecoder rds_;
  bool ready_ = false;

  uint32_t freqKhz_ = FM_DEFAULT_KHZ;
  int volumeDb_ = 0;
  bool mute_ = false;
  bool mono_ = false;
  bool dsp_ = true;
  uint16_t patchMode_ = 0;

  Op op_ = Op::None;
  int opDir_ = 1;
  uint32_t opStartKhz_ = 0;
  uint32_t opCurKhz_ = 0;
  uint16_t opSteps_ = 0;
  uint16_t opFound_ = 0;
  uint32_t opTunedAt_ = 0;

  uint32_t lastInitTry_ = 0;
  uint32_t lastRdsPoll_ = 0;
  uint32_t nextStatusAt_ = 0;
  uint32_t tunedAt_ = 0;
  uint8_t ioFailures_ = 0;

  bool dirty_ = false;
  uint32_t dirtyAt_ = 0;
};
