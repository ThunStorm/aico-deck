#include <CoreFoundation/CoreFoundation.h>
#include <IOKit/IOCFPlugIn.h>
#include <IOKit/IOKitLib.h>
#include <IOKit/usb/IOUSBLib.h>
#include <stdint.h>
#include <stdio.h>

static int matches(io_service_t service) {
    CFTypeRef name = IORegistryEntryCreateCFProperty(service, CFSTR("USB Product Name"), kCFAllocatorDefault, 0);
    CFTypeRef vid = IORegistryEntryCreateCFProperty(service, CFSTR("idVendor"), kCFAllocatorDefault, 0);
    CFTypeRef pid = IORegistryEntryCreateCFProperty(service, CFSTR("idProduct"), kCFAllocatorDefault, 0);
    int vendor = 0, product = 0;
    int match = name && vid && pid && CFGetTypeID(name) == CFStringGetTypeID()
        && CFGetTypeID(vid) == CFNumberGetTypeID() && CFGetTypeID(pid) == CFNumberGetTypeID()
        && CFEqual(name, CFSTR("X08A")) && CFNumberGetValue(vid, kCFNumberIntType, &vendor)
        && CFNumberGetValue(pid, kCFNumberIntType, &product) && vendor == 0x0e8d && product == 0x201c;
    if (name) CFRelease(name);
    if (vid) CFRelease(vid);
    if (pid) CFRelease(pid);
    return match;
}

int main(void) {
    io_iterator_t iterator = IO_OBJECT_NULL;
    kern_return_t result = IOServiceGetMatchingServices(kIOMainPortDefault,
        IOServiceMatching("IOUSBHostDevice"), &iterator);
    if (result != KERN_SUCCESS) { printf("registry=0x%x\n", result); return 1; }
    io_service_t selected = IO_OBJECT_NULL, service;
    int count = 0;
    while ((service = IOIteratorNext(iterator))) {
        if (matches(service) && ++count == 1) selected = service;
        else IOObjectRelease(service);
    }
    IOObjectRelease(iterator);
    if (count != 1) {
        if (selected) IOObjectRelease(selected);
        printf("matching_devices=%d\n", count);
        return 2;
    }
    IOCFPlugInInterface **plugin = NULL;
    SInt32 score = 0;
    result = IOCreatePlugInInterfaceForService(selected, kIOUSBDeviceUserClientTypeID,
                                              kIOCFPlugInInterfaceID, &plugin, &score);
    IOObjectRelease(selected);
    if (result != KERN_SUCCESS || !plugin) { printf("usb_client=0x%x\n", result); return 3; }
    IOUSBDeviceInterface182 **device = NULL;
    HRESULT query = (*plugin)->QueryInterface(plugin, CFUUIDGetUUIDBytes(kIOUSBDeviceInterfaceID182),
                                               (LPVOID *)&device);
    IODestroyPlugInInterface(plugin);
    if (query || !device) { printf("usb_interface=0x%x\n", (unsigned int)query); return 4; }
    uint8_t bytes[2] = {0};
    IOUSBDevRequestTO request = {
        .bmRequestType = 0xc0, .bRequest = 51, .wValue = 0, .wIndex = 0,
        .wLength = sizeof(bytes), .pData = bytes, .noDataTimeout = 1000, .completionTimeout = 1000
    };
    result = (*device)->DeviceRequestTO(device, &request);
    (*device)->Release(device);
    printf("GET_PROTOCOL result=0x%x bytes=%u version=%u\n",
           result, (unsigned)request.wLenDone, (unsigned)(bytes[0] | bytes[1] << 8));
    return result == KERN_SUCCESS && request.wLenDone == 2 && (bytes[0] || bytes[1]) ? 0 : 5;
}
