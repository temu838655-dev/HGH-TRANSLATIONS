#pragma once
#include <string.h>
static inline int hgh_port(int ps5){return ps5?9302:987;}
static inline const char *hgh_search(int ps5){
 return ps5?"SRCH * HTTP/1.1\ndevice-discovery-protocol-version:00030010\n":"SRCH * HTTP/1.1\ndevice-discovery-protocol-version:00020020\n";
}
static inline int hgh_status(const char *s){
 if(!s || !strstr(s,"host-id:")) return 0;
 if(!strncmp(s,"HTTP/1.1 200 ",13))return 200;
 return !strncmp(s,"HTTP/1.1 620 ",13)?620:0;
}
