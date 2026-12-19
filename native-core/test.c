#include "hgh.h"
#include "vad.h"
#include <assert.h>
int main(void){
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
