#import "Playback.h"
#import <AVFoundation/AVFoundation.h>
#import <CoreMedia/CoreMedia.h>
#import <VideoToolbox/VideoToolbox.h>

@implementation HGHPlayback {
    NSData *_sps, *_pps;
    CMVideoFormatDescriptionRef _format;
    VTDecompressionSessionRef _decode;
    AVAudioEngine *_engine;
    AVAudioPlayerNode *_node;
    AVAudioFormat *_pcm;
    NSInteger _pending;
}
+ (Class)layerClass {return AVSampleBufferDisplayLayer.class;}
- (instancetype)initWithFrame:(CGRect)rect {
    if ((self=[super initWithFrame:rect])) {
        self.backgroundColor=UIColor.blackColor;
        ((AVSampleBufferDisplayLayer *)self.layer).videoGravity=AVLayerVideoGravityResizeAspect;
    }
    return self;
}
- (void)playPCM:(NSData *)pcm {
    if (!pcm.length || pcm.length%4 || _pending>10) return;
    if (!_engine) {
        _pcm=[[AVAudioFormat alloc] initStandardFormatWithSampleRate:48000 channels:2];
        _engine=[AVAudioEngine new];
        _node=[AVAudioPlayerNode new];
        [_engine attachNode:_node];
        [_engine connect:_node to:_engine.mainMixerNode format:_pcm];
        [[AVAudioSession sharedInstance] setCategory:AVAudioSessionCategoryPlayback error:nil];
        [[AVAudioSession sharedInstance] setActive:YES error:nil];
        if (![_engine startAndReturnError:nil]) { _engine=nil; return; }
        [_node play];
    }
    AVAudioPCMBuffer *buffer=[[AVAudioPCMBuffer alloc] initWithPCMFormat:_pcm frameCapacity:(AVAudioFrameCount)(pcm.length/4)];
    buffer.frameLength=buffer.frameCapacity;
    const int16_t *src=pcm.bytes;
    for(unsigned i=0;i<buffer.frameLength;i++){
        buffer.floatChannelData[0][i]=src[i*2]/32768.f;
        buffer.floatChannelData[1][i]=src[i*2+1]/32768.f;
    }
    _node.volume=self.duck ? 0.2f : 1.0f;
    _pending++;
    __weak HGHPlayback *weakSelf=self;
    [_node scheduleBuffer:buffer completionHandler:^{
        dispatch_async(dispatch_get_main_queue(), ^{
            HGHPlayback *v=weakSelf;
            if(v && v->_pending>0)v->_pending--;
        });
    }];
}
static size_t nextNAL(const uint8_t *b,size_t len,size_t pos,size_t *prefix){
    for(size_t i=pos;i+2<len;i++){
        if(b[i]||b[i+1])continue;
        if(b[i+2]==1){*prefix=3;return i;}
        if(i+3<len && !b[i+2] && b[i+3]==1){*prefix=4;return i;}
    }
    return len;
}
- (void)showFrame:(NSData *)packet {
    const uint8_t *b=packet.bytes;
    size_t len=packet.length,prefix=0,pos=nextNAL(b,len,0,&prefix);
    NSMutableData *payload=[NSMutableData data];
    BOOL changed=NO;
    while(pos<len){
        size_t start=pos+prefix;
        pos=nextNAL(b,len,start,&prefix);
        if(pos<=start)continue;
        size_t count=pos-start;
        int type=b[start]&31;
        if(type==7||type==8){
            NSData *param=[NSData dataWithBytes:b+start length:count];
            if(type==7){changed|=![_sps isEqual:param];_sps=param;}
            else{changed|=![_pps isEqual:param];_pps=param;}
        }else if(type==1||type==5||type==6){
            uint32_t size=CFSwapInt32HostToBig((uint32_t)count);
            [payload appendBytes:&size length:4];[payload appendBytes:b+start length:count];
        }
    }
    if(changed && _sps && _pps){
        if(_decode){VTDecompressionSessionInvalidate(_decode);CFRelease(_decode);_decode=NULL;}
        const uint8_t *params[]={_sps.bytes,_pps.bytes};
        size_t sizes[]={_sps.length,_pps.length};
        if(_format){CFRelease(_format);_format=NULL;}
        if(CMVideoFormatDescriptionCreateFromH264ParameterSets(NULL,2,params,sizes,4,&_format))return;
    }
    if(!_format || !payload.length)return;
    AVSampleBufferDisplayLayer *layer=(AVSampleBufferDisplayLayer *)self.layer;
    if(layer.status==AVQueuedSampleBufferRenderingStatusFailed)[layer flush];
    if(!layer.readyForMoreMediaData)return;
    CMBlockBufferRef block=NULL;
    CMSampleBufferRef sample=NULL;
    size_t size=payload.length;
    if(CMBlockBufferCreateWithMemoryBlock(NULL,NULL,size,NULL,NULL,0,size,0,&block))return;
    if(!CMBlockBufferReplaceDataBytes(payload.bytes,block,0,size) &&
        !CMSampleBufferCreateReady(NULL,block,_format,1,0,NULL,1,&size,&sample)){
        CFArrayRef list=CMSampleBufferGetSampleAttachmentsArray(sample,true);
        if(list)CFDictionarySetValue((CFMutableDictionaryRef)CFArrayGetValueAtIndex(list,0),kCMSampleAttachmentKey_DisplayImmediately,kCFBooleanTrue);
        if(self.frameHandler && !_decode){
            NSDictionary *opts=@{(NSString *)kCVPixelBufferPixelFormatTypeKey:@(kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange),
                                 (NSString *)kCVPixelBufferIOSurfacePropertiesKey:@{}};
            VTDecompressionSessionCreate(NULL,_format,NULL,(__bridge CFDictionaryRef)opts,NULL,&_decode);
        }
        if(_decode && self.frameHandler){
            __weak HGHPlayback *weakSelf=self;
            VTDecompressionSessionDecodeFrameWithOutputHandler(_decode,sample,kVTDecodeFrame_EnableAsynchronousDecompression,NULL,
                ^(OSStatus status,VTDecodeInfoFlags flags,CVImageBufferRef image,CMTime pts,CMTime duration){
                    if(status||!image)return;
                    CVPixelBufferRetain(image);
                    dispatch_async(dispatch_get_main_queue(),^{
                        HGHPlayback *owner=weakSelf;
                        if(owner && owner.frameHandler){
                            owner.frameHandler(image);
                            [owner presentImage:image];
                        }
                        CVPixelBufferRelease(image);
                    });
                });
        }else [layer enqueueSampleBuffer:sample];
        CFRelease(sample);
    }
    CFRelease(block);
}
- (void)presentImage:(CVPixelBufferRef)image {
    AVSampleBufferDisplayLayer *layer=(AVSampleBufferDisplayLayer *)self.layer;
    if(!layer.readyForMoreMediaData)return;
    CMVideoFormatDescriptionRef format=NULL;
    if(CMVideoFormatDescriptionCreateForImageBuffer(NULL,image,&format))return;
    CMSampleTimingInfo time={kCMTimeInvalid,CMClockGetTime(CMClockGetHostTimeClock()),kCMTimeInvalid};
    CMSampleBufferRef buf=NULL;
    if(!CMSampleBufferCreateReadyWithImageBuffer(NULL,image,format,&time,&buf)){
        CFArrayRef list=CMSampleBufferGetSampleAttachmentsArray(buf,true);
        if(list)CFDictionarySetValue((CFMutableDictionaryRef)CFArrayGetValueAtIndex(list,0),kCMSampleAttachmentKey_DisplayImmediately,kCFBooleanTrue);
        [layer enqueueSampleBuffer:buf];
        CFRelease(buf);
    }
    CFRelease(format);
}
- (void)halt {
    self.frameHandler=nil;
    if(_decode){VTDecompressionSessionInvalidate(_decode);CFRelease(_decode);_decode=NULL;}
    [_node stop];[_engine stop];_engine=nil;_node=nil;_pending=0;
    [(AVSampleBufferDisplayLayer *)self.layer flushAndRemoveImage];
    if(_format){CFRelease(_format);_format=NULL;}
    _sps=nil;_pps=nil;
}
- (void)dealloc {if(_format)CFRelease(_format);if(_decode){VTDecompressionSessionInvalidate(_decode);CFRelease(_decode);}}
@end
