#include "rds_decoder.h"

void RdsDecoder::reset() {
  pi_ = 0;
  piCandidate_ = 0;
  piValid_ = false;
  pty_ = 0;
  tp_ = false;
  ptyValid_ = false;
  memset(ps_, 0, sizeof(ps_));
  memset(psBuf_, ' ', sizeof(psBuf_));
  psMask_ = 0;
  memset(rt_, 0, sizeof(rt_));
  memset(rtBuf_, ' ', sizeof(rtBuf_));
  rtMask_ = 0;
  rtAb_ = -1;
  rtEnd_ = -1;
  rtVersionB_ = false;
}

uint8_t RdsDecoder::feed(const TefRdsBlock &block) {
  const uint8_t errA = (block.errors >> 14) & 0x03;
  const uint8_t errB = (block.errors >> 12) & 0x03;
  const uint8_t errC = (block.errors >> 10) & 0x03;
  const uint8_t errD = (block.errors >> 8) & 0x03;
  uint8_t changes = 0;

  // PI: accept after two identical receptions in a row.
  if (errA <= kMaxBlockError) {
    if (block.a == piCandidate_ && (!piValid_ || pi_ != block.a)) {
      pi_ = block.a;
      piValid_ = true;
      changes |= kPi;
    }
    piCandidate_ = block.a;
  }

  if (errB > kMaxBlockError) return changes;

  const uint16_t b = block.b;
  const uint8_t groupType = b >> 12;
  const bool versionB = (b >> 11) & 0x01;
  const bool tp = (b >> 10) & 0x01;
  const uint8_t pty = (b >> 5) & 0x1F;

  if (errB == 0 && (!ptyValid_ || pty != pty_ || tp != tp_)) {
    pty_ = pty;
    tp_ = tp;
    ptyValid_ = true;
    changes |= kPty;
  }

  if (groupType == 0) {
    if (errD <= kMaxBlockError && handlePs(b, block.d)) changes |= kPs;
  } else if (groupType == 2) {
    if (handleRt(versionB, b, block.c, block.d, errC <= kMaxBlockError, errD <= kMaxBlockError)) {
      changes |= kRt;
    }
  }
  return changes;
}

bool RdsDecoder::handlePs(uint16_t b, uint16_t d) {
  const uint8_t seg = b & 0x03;
  psBuf_[seg * 2] = mapChar(d >> 8);
  psBuf_[seg * 2 + 1] = mapChar(d & 0xFF);
  psMask_ |= static_cast<uint8_t>(1u << seg);
  if (psMask_ != 0x0F) return false;

  psMask_ = 0;
  if (memcmp(ps_, psBuf_, 8) == 0) return false;
  memcpy(ps_, psBuf_, 8);
  ps_[8] = '\0';
  return true;
}

bool RdsDecoder::handleRt(bool versionB, uint16_t b, uint16_t c, uint16_t d, bool cOk, bool dOk) {
  const int8_t ab = (b >> 4) & 0x01;
  if (ab != rtAb_ || versionB != rtVersionB_) {
    rtAb_ = ab;
    rtVersionB_ = versionB;
    rtMask_ = 0;
    rtEnd_ = -1;
    memset(rtBuf_, ' ', sizeof(rtBuf_));
  }

  uint8_t chars[4];
  uint8_t count = 0;
  if (!versionB) {
    if (!cOk || !dOk) return false;
    chars[0] = c >> 8;
    chars[1] = c & 0xFF;
    chars[2] = d >> 8;
    chars[3] = d & 0xFF;
    count = 4;
  } else {
    if (!dOk) return false;
    chars[0] = d >> 8;
    chars[1] = d & 0xFF;
    count = 2;
  }

  const uint8_t perSeg = versionB ? 2 : 4;
  const uint8_t seg = b & 0x0F;
  const uint8_t base = seg * perSeg;
  for (uint8_t i = 0; i < count; ++i) {
    const uint8_t pos = base + i;
    if (chars[i] == 0x0D) {
      if (rtEnd_ < 0 || pos < rtEnd_) rtEnd_ = static_cast<int8_t>(pos);
      break;
    }
    rtBuf_[pos] = mapChar(chars[i]);
  }
  rtMask_ |= static_cast<uint16_t>(1u << seg);

  const uint8_t maxLen = versionB ? 32 : 64;
  const uint8_t len = rtEnd_ >= 0 ? static_cast<uint8_t>(rtEnd_) : maxLen;
  const uint8_t segsNeeded = (len + perSeg - 1) / perSeg;
  const uint16_t needMask = segsNeeded >= 16 ? 0xFFFF : static_cast<uint16_t>((1u << segsNeeded) - 1);
  if ((rtMask_ & needMask) != needMask) return false;

  char text[65];
  memcpy(text, rtBuf_, len);
  text[len] = '\0';
  for (int i = static_cast<int>(len) - 1; i >= 0 && text[i] == ' '; --i) text[i] = '\0';

  if (strcmp(text, rt_) == 0) return false;
  strcpy(rt_, text);
  return true;
}

char RdsDecoder::mapChar(uint8_t c) {
  if (c < 0x20) return ' ';
  if (c > 0x7E) return '?';
  return static_cast<char>(c);
}
