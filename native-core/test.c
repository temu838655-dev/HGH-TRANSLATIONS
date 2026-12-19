#include "hgh.h"
#include "vad.h"
#include "abr.h"
#include <assert.h>
static void window(HGHAdapt *a, int lost, int repaired) {
    for (int i = 0; i <= 50; ++i)
        hgh_abr_observe(a, i * 20, i == 0 ? lost : 0, i < repaired);
}

static void test_adaptation(void) {
    HGHAdapt a = hgh_abr_init(1080, 60, 16000, 16000);
    assert(hgh_abr_profile(&a).height == 1080);
    window(&a, 4, 0);
    assert(a.kbps == 11200 && hgh_abr_profile(&a).height == 720);
    window(&a, 2, 0);
    assert(a.kbps == 9520);
    window(&a, 0, 6);
    assert(a.kbps == 8092);
    for (int i=0; i<4; ++i) window(&a, 0, 0);
    assert(a.kbps == 8092);
    window(&a, 0, 1);
    for (int i=0; i<5; ++i) window(&a, 0, 0);
    assert(a.kbps == 8901);
    for (int i=0; i<10; ++i) window(&a, INT32_MAX, 0);
    assert(a.kbps == 2000 && hgh_abr_profile(&a).height == 540 && hgh_abr_profile(&a).fps == 30);
    for (int i=0; i<200; ++i) window(&a, 0, 0);
    assert(a.kbps == 16000);
    a = hgh_abr_init(540, 30, 60000, 60000);
    assert(a.kbps == 50000 && hgh_abr_profile(&a).height == 540 && hgh_abr_profile(&a).fps == 30);
    a = hgh_abr_init(720, 60, 1000, 1000);
    window(&a, 5, 0);
    assert(a.kbps == 1000);
}

int main(void){
 test_adaptation();
 HGHVoice v={0};
 int16_t pcm[960]={0};
 for(int i=0;i<100;i++)assert(!hgh_voice_feed(&v,pcm,480));
 for(int i=0;i<960;i++)pcm[i]=1200;
 for(int i=0;i<25;i++)assert(!hgh_voice_feed(&v,pcm,480));
 memset(pcm,0,sizeof(pcm));
 for(int i=0;i<39;i++)assert(!hgh_voice_feed(&v,pcm,480));
 assert(hgh_voice_feed(&v,pcm,480)==20800);
 assert(v.samples[0]==1200 && v.used==0);
 assert(hgh_port(0)==987 && hgh_port(1)==9302);
 assert(strstr(hgh_search(1),"00030010"));
 assert(hgh_status("HTTP/1.1 200 Ok\nhost-id:a")==200);
 assert(hgh_status("HTTP/1.1 620 Server Standby\nhost-id:b")==620);
 assert(!hgh_status("HTTP/1.1 200 OK") && !hgh_status(NULL));
}
