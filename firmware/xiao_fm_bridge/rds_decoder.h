// Decodes RDS groups read from the TEF6686 into PI, PS name, RadioText and PTY.
// Characters outside printable ASCII are shown as '?' for now.
#pragma once

#include <Arduino.h>

#include "tef6686.h"

class RdsDecoder {
 public:
  enum Change : uint8_t {
    kPi = 1,
    kPs = 2,
    kRt = 4,
    kPty = 8,
  };

  void reset();

  // Feed one group. Returns a mask of Change bits for fields that changed.
  uint8_t feed(const TefRdsBlock &block);

  bool hasPi() const { return piValid_; }
  uint16_t pi() const { return pi_; }
  const char *ps() const { return ps_; }
  const char *rt() const { return rt_; }
  uint8_t pty() const { return pty_; }
  bool tp() const { return tp_; }

 private:
  // Accept blocks with no errors or small corrected errors only.
  static constexpr uint8_t kMaxBlockError = 1;

  static char mapChar(uint8_t c);
  bool handlePs(uint16_t b, uint16_t d);
  bool handleRt(bool versionB, uint16_t b, uint16_t c, uint16_t d, bool cOk, bool dOk);

  uint16_t pi_ = 0;
  uint16_t piCandidate_ = 0;
  bool piValid_ = false;

  uint8_t pty_ = 0;
  bool tp_ = false;
  bool ptyValid_ = false;

  char ps_[9] = {};
  char psBuf_[8] = {};
  uint8_t psMask_ = 0;

  char rt_[65] = {};
  char rtBuf_[64] = {};
  uint16_t rtMask_ = 0;  // one bit per text segment received
  int8_t rtAb_ = -1;     // text A/B flag; a change means "new message"
  int8_t rtEnd_ = -1;    // position of the 0x0D end marker, -1 if not seen
  bool rtVersionB_ = false;
};
