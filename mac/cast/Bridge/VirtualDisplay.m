// Runtime class discovery and declarations adapted from ca-annex (MIT).
// See Annex-LICENSE.txt and the project handoff for the pinned revision.
#import "VirtualDisplay.h"

@interface CGVirtualDisplayMode : NSObject
- (instancetype)initWithWidth:(unsigned int)width height:(unsigned int)height refreshRate:(double)refreshRate;
@end

@interface CGVirtualDisplay : NSObject
@property (readonly) CGDirectDisplayID displayID;
- (instancetype)initWithDescriptor:(NSObject *)descriptor;
- (BOOL)applySettings:(NSObject *)settings;
@end

NSObject *AicoCreateVirtualDisplay(NSString *name, CGDirectDisplayID *displayID) {
    Class displayClass = NSClassFromString(@"CGVirtualDisplay");
    Class descriptorClass = NSClassFromString(@"CGVirtualDisplayDescriptor");
    Class settingsClass = NSClassFromString(@"CGVirtualDisplaySettings");
    Class modeClass = NSClassFromString(@"CGVirtualDisplayMode");
    if (!displayClass || !descriptorClass || !settingsClass || !modeClass) return nil;

    @try {
        NSObject *descriptor = [[descriptorClass alloc] init];
        [descriptor setValue:dispatch_get_main_queue() forKey:@"queue"];
        [descriptor setValue:name forKey:@"name"];
        [descriptor setValue:@1280 forKey:@"maxPixelsWide"];
        [descriptor setValue:@800 forKey:@"maxPixelsHigh"];
        [descriptor setValue:[NSValue valueWithSize:NSMakeSize(172, 108)] forKey:@"sizeInMillimeters"];
        [descriptor setValue:@0x5642 forKey:@"vendorID"];
        [descriptor setValue:@0x5808 forKey:@"productID"];
        if ([descriptor respondsToSelector:NSSelectorFromString(@"setSerialNum:")]) {
            [descriptor setValue:@1 forKey:@"serialNum"];
        }
        if ([descriptor respondsToSelector:NSSelectorFromString(@"setSerialNumber:")]) {
            [descriptor setValue:@1 forKey:@"serialNumber"];
        }

        CGVirtualDisplay *display = [[displayClass alloc] initWithDescriptor:descriptor];
        if (display.displayID == 0) return nil;
        CGVirtualDisplayMode *mode = [[modeClass alloc] initWithWidth:1280 height:800 refreshRate:60];
        if (!mode) return nil;
        NSObject *settings = [[settingsClass alloc] init];
        if ([settings respondsToSelector:NSSelectorFromString(@"setHiDPI:")]) {
            [settings setValue:@0 forKey:@"hiDPI"];
        }
        [settings setValue:@[mode] forKey:@"modes"];
        if (![display applySettings:settings]) return nil;
        *displayID = display.displayID;
        return display;
    } @catch (NSException *exception) {
        return nil;
    }
}
