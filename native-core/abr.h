#pragma once
#include "ps.h"
#include <stdint.h>
#include <stdbool.h>

// Chiaki reports missing frames since the previous callback. A recovered
// reference is a usable sample, not another loss. Never reset its packet
// counters, which belong to the transport's own congestion control.
typedef struct {
    int kbps, ceiling, max_height, max_fps;
    unsigned stable_windows;
    uint64_t start_ms, delivered, missing, repaired;
} HGHAdapt;

static inline HGHAdapt hgh_abr_init(int height, int fps, int kbps, int ceiling) {
    // Preserve an explicitly requested cap below the ordinary 2 Mbps floor.
    if (ceiling < 1000) ceiling = 1000;
    if (ceiling > 50000) ceiling = 50000;
    if (kbps < 2000) kbps = 2000;
    if (kbps > ceiling) kbps = ceiling;
    return (HGHAdapt){.kbps=kbps, .ceiling=ceiling, .max_height=height, .max_fps=fps};
}

static inline void hgh_abr_observe(HGHAdapt *a, uint64_t now_ms, int32_t lost, bool recovered) {
    if (!a->delivered) a->start_ms = now_ms;
    ++a->delivered;
    if (lost > 0) a->missing += (uint32_t)lost;
    if (recovered) ++a->repaired;
    if (now_ms - a->start_ms < 1000) return;
    uint64_t total = a->missing + a->delivered;
    if (100 * a->missing >= 5 * total) {
        a->kbps = a->kbps * 70 / 100;
        a->stable_windows = 0;
    } else if (100 * a->missing >= 2 * total || 10 * a->repaired >= a->delivered) {
        a->kbps = a->kbps * 85 / 100;
        a->stable_windows = 0;
    } else if (a->missing || a->repaired || a->delivered < 20 || now_ms - a->start_ms > 1500) {
        a->stable_windows = 0;
    } else if (++a->stable_windows >= 5) {
        a->kbps += a->kbps / 10;
        a->stable_windows = 0;
    }
    if (a->kbps < 2000) a->kbps = 2000;
    if (a->kbps > a->ceiling) a->kbps = a->ceiling;
    a->delivered = a->missing = a->repaired = 0;
}

static inline HGHProfile hgh_abr_profile(const HGHAdapt *a) {
    int height = a->kbps < 4500 ? 540 : a->kbps < 12000 ? 720 : 1080;
    int fps = a->kbps < 7500 ? 30 : 60;
    return (HGHProfile){height < a->max_height ? height : a->max_height,
                        fps < a->max_fps ? fps : a->max_fps, a->kbps};
}
