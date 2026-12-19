#pragma once
#include <stdint.h>
#include <stddef.h>
typedef struct HGHPlay HGHPlay;
// All calls except the internal media callbacks are serialized by the owner.
// Pair and close block and must run on a worker.
int hgh_pair(const char *host,int ps5,const uint8_t *account,uint32_t pin,uint8_t *out);
int hgh_wake(const char *host,int ps5,const uint8_t *paired);
HGHPlay *hgh_open(const char *host,int ps5,const uint8_t *paired,int height,int fps,int bitrate);
// Snapshot to consider before opening a new session. Never renegotiates a stream.
typedef struct { int height, fps, kbps; } HGHProfile;
HGHProfile hgh_recommend(HGHPlay *p);
int hgh_read(HGHPlay *p,int audio,uint8_t *out,int capacity);
void hgh_input(HGHPlay *p,int mask,int lx,int ly,int rx,int ry,int l2,int r2);
void hgh_close(HGHPlay *p);
