// Optional NXP firmware patch for the TEF668x.
//
// The TEF6686 starts from ROM firmware. NXP ships patches that fix bugs in
// that ROM, and some chips may not behave without one. The patch data is
// NXP's, so it is not included here.
//
// If the chip never reaches the active state, or audio/RDS misbehave:
//   1. Send INFO over USB and note "hw" and "sw" (the chip version).
//   2. Get the matching patch and LUT byte arrays (open-source TEF6686
//      projects such as PE5PVB's TEF6686_ESP32 carry them, one pair per chip
//      version, e.g. "V102" and "V205").
//   3. Paste the raw bytes below (no 0x1B prefixes; the loader adds them)
//      and set TEF_HAS_PATCH to 1.
#pragma once

#include <stdint.h>

#define TEF_HAS_PATCH 0

#if TEF_HAS_PATCH
static const uint8_t kTefPatch[] = {
    // paste patch bytes here
};
static const uint8_t kTefPatchLut[] = {
    // paste LUT bytes here
};
#endif
