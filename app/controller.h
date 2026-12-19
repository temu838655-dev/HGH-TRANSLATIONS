#pragma once
#include <stdint.h>

// Each nibble is the destination Chiaki bit for a physical source bit.
// Virtual buttons are added after this step, so Pad and PS stay reachable.
static inline int32_t pad_buttons(int32_t raw, uint64_t map, int32_t chords) {
    const int menu = 1 << 12, share = 1 << 13, pad = 1 << 14, ps = 1 << 15;
    int out = 0;
    if (chords && (raw & share)) {
        if (raw & menu) {
            raw &= ~(menu | share);
            out |= pad;
        } else if (raw & (1 << 8)) {
            raw &= ~((1 << 8) | share);
            out |= ps;
        }
    }
    for (int i=0; i<16; ++i)
        if (raw & (1 << i)) out |= 1 << ((map >> (i*4)) & 15);
    return out;
}
