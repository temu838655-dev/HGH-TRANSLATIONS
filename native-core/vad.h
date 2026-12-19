#pragma once
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
// Stereo 48 kHz to mono 16 kHz. Use game PCM before the local speech mixer.
typedef struct {
    int16_t samples[64000];
    unsigned used,silence,active;
} HGHVoice;
static inline int hgh_voice_feed(HGHVoice *v,const int16_t *pcm,unsigned frames){
    if(!pcm || frames<3 || frames>5760 || frames%3)return 0;
    unsigned count=frames/3;
    if(v->used+count>64000){v->used=v->active=v->silence=0;}
    unsigned energy=0;
    for(unsigned i=0;i<count;i++){
        int sum=0;
        for(int j=0;j<6;j++)sum+=pcm[6*i+j];
        int value=sum/6;
        energy+=abs(value);
        v->samples[v->used+i]=(int16_t)value;
    }
    if(energy/count>520){v->silence=0;v->active+=count;}
    else if(!v->active)return 0;
    else v->silence+=count;
    v->used+=count;
    if(v->silence<6400 && v->used<62080)return 0;
    int n=v->active>=3200?(int)(v->used*2):0;
    v->used=v->silence=v->active=0;
    return n;
}
