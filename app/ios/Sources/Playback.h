#import <UIKit/UIKit.h>
@interface HGHPlayback : UIView
- (void)showFrame:(NSData * _Nonnull)packet;
- (void)playPCM:(NSData * _Nonnull)pcm;
- (void)halt;
@end
