#include "controller.h"
#include <assert.h>
int main(void) {
    uint64_t identity = UINT64_C(0xfedcba9876543210);
    for (int i=0;i<65536;i++) assert(pad_buttons(i,identity,0)==i);
    assert(pad_buttons(0x3001,identity,1)==0x4001);
    assert(pad_buttons(0x2102,identity,1)==0x8002);
    assert(pad_buttons(1,identity^0x11,0)==2);
    assert(pad_buttons(2,identity^0x11,0)==1);
    assert(pad_buttons(3,identity^1,0)==2);
}
