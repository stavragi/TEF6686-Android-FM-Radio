// NXP firmware patches for the TEF668x ("Lithio").
//
// The TEF6686 starts from firmware in its ROM. NXP's patches fix bugs in that
// ROM; they live in RAM, so the XIAO loads one over I2C at every chip start.
// There is one patch (code + lookup table) per chip version:
//   102: hw version 1.x, sw version 2.x
//   205: hw version 2.x, sw version 5.x
// The firmware reads the chip's version and picks the matching one
// (see Radio::startChip). Set TEF_HAS_PATCH to 0 in config.h to never load one.
//
// The patch data is NXP's. These two files are taken unchanged from the
// open-source PE5PVB/TEF6686_ESP32 project (src/, GPL-3.0), which carries
// them without a separate NXP licence notice.
#pragma once

#include <Arduino.h>

#include "config.h"

#if TEF_HAS_PATCH
#include "Tuner_Patch_Lithio_V102_p224.h"
#include "Tuner_Patch_Lithio_V205_p512.h"
#endif
