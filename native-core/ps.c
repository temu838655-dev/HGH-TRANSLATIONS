#include "ps.h"
#include "vad.h"
#include "abr.h"
#include <time.h>
#include <chiaki/session.h>
#include <chiaki/opusdecoder.h>
#include <chiaki/discovery.h>
#include <pthread.h>
#include <string.h>
#include <stdlib.h>
#include <stdatomic.h>

static pthread_once_t once=PTHREAD_ONCE_INIT;
static int startup;
static ChiakiLog logger;
static void initialize(void){
    startup=chiaki_lib_init();
    chiaki_log_init(&logger,0,NULL,NULL);
}
typedef struct { uint8_t *out; int ok; } Pair;
int hgh_wake(const char *host,int ps5,const uint8_t *key){
    pthread_once(&once,initialize);
    if(startup || !host || !*host || !key)return 0;
    char value[17]={0}, *end=NULL;
    memcpy(value,key,16);
    uint64_t credential=strtoull(value,&end,16);
    if(end==value || *end || !credential)return 0;
    return chiaki_discovery_wakeup(&logger,NULL,host,credential,ps5)==CHIAKI_ERR_SUCCESS;
}
static void paired(ChiakiRegistEvent *event,void *opaque){
    Pair *ctx=opaque;
    if(event->type!=CHIAKI_REGIST_EVENT_TYPE_FINISHED_SUCCESS || !event->registered_host)return;
    memcpy(ctx->out,event->registered_host->rp_regist_key,16);
    memcpy(ctx->out+16,event->registered_host->rp_key,16);
    ctx->ok=1;
}
int hgh_pair(const char *host,int ps5,const uint8_t *account,uint32_t pin,uint8_t *out){
    pthread_once(&once,initialize);
    if(startup || !host || !*host || !account || !out || pin>99999999)return 0;
    Pair ctx={out,0};
    ChiakiRegist reg;
    ChiakiRegistInfo info={0};
    info.target=ps5?CHIAKI_TARGET_PS5_1:CHIAKI_TARGET_PS4_10;
    info.host=host;
    info.pin=pin;
    memcpy(info.psn_account_id,account,8);
    if(chiaki_regist_start(&reg,&logger,&info,paired,&ctx))return 0;
    chiaki_regist_fini(&reg);
    return ctx.ok;
}
typedef struct { uint8_t *data; size_t size; } Frame;
typedef struct { Frame slots[16]; int head,count,limit; } Queue;
struct HGHPlay {
    ChiakiSession session;
    ChiakiOpusDecoder decoder;
    pthread_mutex_t lock;
    Queue video,audio,voice;
    HGHVoice detector;
    HGHAdapt adaptation;
    atomic_int detect;
    atomic_int ended;
    int channels;
};
static void pop(Queue *q){
    free(q->slots[q->head].data);
    q->head=(q->head+1)%q->limit;
    q->count--;
}
static bool push(HGHPlay *p,Queue *q,const void *bytes,size_t size){
    if(!size || size>2097152)return false;
    uint8_t *copy=malloc(size);
    if(!copy)return false;
    memcpy(copy,bytes,size);
    pthread_mutex_lock(&p->lock);
    if(q->count==q->limit)pop(q);
    q->slots[(q->head+q->count)%q->limit]=(Frame){copy,size};
    q->count++;
    pthread_mutex_unlock(&p->lock);
    return true;
}
static bool video(uint8_t *data,size_t n,int32_t lost,bool recovered,void *user){
    HGHPlay *p=user;
    struct timespec t;
    if (clock_gettime(CLOCK_MONOTONIC, &t) == 0) {
        uint64_t ms = (uint64_t)t.tv_sec * 1000 + t.tv_nsec / 1000000;
        pthread_mutex_lock(&p->lock);
        hgh_abr_observe(&p->adaptation, ms, lost, recovered);
        pthread_mutex_unlock(&p->lock);
    }
    return push(p,&p->video,data,n);
}
static void settings(uint32_t channels,uint32_t rate,void *user){
    HGHPlay *p=user;
    p->channels=(channels==2 && rate==48000)?2:0;
}
static void audio(int16_t *data,size_t samples,void *user){
    HGHPlay *p=user;
    if(p->channels==2 && samples<=5760)push(p,&p->audio,data,samples*4);
    if(p->channels==2 && atomic_load(&p->detect)){
        int size=hgh_voice_feed(&p->detector,data,(unsigned)samples);
        if(size)push(p,&p->voice,p->detector.samples,size);
    }
}
static void event(ChiakiEvent *e,void *user){
    HGHPlay *p=user;
    if(e->type==CHIAKI_EVENT_QUIT)atomic_store(&p->ended,1);
}
HGHPlay *hgh_open(const char *host,int ps5,const uint8_t *key,int height,int fps,int bitrate){
    pthread_once(&once,initialize);
    if(startup||!key||!host||!*host)return NULL;
    HGHPlay *p=calloc(1,sizeof(*p));
    if(!p)return NULL;
    atomic_init(&p->ended,0);
    atomic_init(&p->detect,0);
    p->voice.limit=1;
    p->video.limit=6;p->audio.limit=16;
    pthread_mutex_init(&p->lock,NULL);
    ChiakiConnectInfo info={0};
    info.host=host;info.ps5=ps5;
    info.video_profile_auto_downgrade=true;
    info.enable_idr_on_fec_failure=true;
    info.packet_loss_max=0.05;
    memcpy(info.regist_key,key,16);
    memcpy(info.morning,key+16,16);
    chiaki_connect_video_profile_preset(&info.video_profile,height==1080?CHIAKI_VIDEO_RESOLUTION_PRESET_1080p:
        height==540?CHIAKI_VIDEO_RESOLUTION_PRESET_540p:CHIAKI_VIDEO_RESOLUTION_PRESET_720p,
        fps==60?CHIAKI_VIDEO_FPS_PRESET_60:CHIAKI_VIDEO_FPS_PRESET_30);
    info.video_profile.codec=CHIAKI_CODEC_H264;
    if(bitrate>=1000 && bitrate<=50000)info.video_profile.bitrate=bitrate;
    p->adaptation = hgh_abr_init(height == 540 || height == 1080 ? height : 720,
        fps == 60 ? 60 : 30, info.video_profile.bitrate,
        bitrate >= 1000 && bitrate <= 50000 ? bitrate : 50000);
    if(chiaki_session_init(&p->session,&info,&logger))goto fail;
    chiaki_opus_decoder_init(&p->decoder,&logger);
    chiaki_opus_decoder_set_cb(&p->decoder,settings,audio,p);
    ChiakiAudioSink sink={0};
    chiaki_opus_decoder_get_sink(&p->decoder,&sink);
    chiaki_session_set_audio_sink(&p->session,&sink);
    chiaki_session_set_video_sample_cb(&p->session,video,p);
    chiaki_session_set_event_cb(&p->session,event,p);
    if(!chiaki_session_start(&p->session))return p;
    chiaki_session_fini(&p->session);
    chiaki_opus_decoder_fini(&p->decoder);
fail:
    pthread_mutex_destroy(&p->lock);
    free(p);
    return NULL;
}
HGHProfile hgh_recommend(HGHPlay *p) {
    if (!p) return (HGHProfile){0};
    pthread_mutex_lock(&p->lock);
    HGHProfile profile = hgh_abr_profile(&p->adaptation);
    pthread_mutex_unlock(&p->lock);
    return profile;
}
int hgh_read(HGHPlay *p,int sound,uint8_t *out,int capacity){
    if(!p||!out||capacity<=0||atomic_load(&p->ended))return -1;
    if(sound==2)atomic_store(&p->detect,1);
    Queue *q=sound==2?&p->voice:sound?&p->audio:&p->video;
    pthread_mutex_lock(&p->lock);
    int n=0;
    if(q->count){
        Frame f=q->slots[q->head];
        if(f.size<=(size_t)capacity){n=(int)f.size;memcpy(out,f.data,n);}
        pop(q);
    }
    pthread_mutex_unlock(&p->lock);
    return n;
}
void hgh_input(HGHPlay *p,int mask,int lx,int ly,int rx,int ry,int l2,int r2){
    if(!p || atomic_load(&p->ended))return;
    ChiakiControllerState state;
    chiaki_controller_state_set_idle(&state);
    state.buttons=mask;state.left_x=lx;state.left_y=ly;state.right_x=rx;state.right_y=ry;
    state.l2_state=l2;state.r2_state=r2;
    chiaki_session_set_controller_state(&p->session,&state);
}
void hgh_close(HGHPlay *p){
    if(!p)return;
    chiaki_session_stop(&p->session);
    chiaki_session_join(&p->session);
    chiaki_session_fini(&p->session);
    chiaki_opus_decoder_fini(&p->decoder);
    while(p->audio.count)pop(&p->audio);
    while(p->voice.count)pop(&p->voice);
    while(p->video.count)pop(&p->video);
    pthread_mutex_destroy(&p->lock);
    free(p);
}
