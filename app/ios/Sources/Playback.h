#import <UIKit/UIKit.h>
@interface HGHPlayback : UIView
@property(nonatomic,copy,nullable) void (^frameHandler)(CVPixelBufferRef _Nonnull);
@property(nonatomic) BOOL duck;
- (void)showFrame:(NSData * _Nonnull)packet;
- (void)playPCM:(NSData * _Nonnull)pcm;
- (void)halt;
@end
