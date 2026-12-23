// Compatibility names for shared PhoneKeyboard USB/application sources.
#pragma once
#include "CH57x_common.h"
#ifndef __HIGH_CODE
#define __HIGH_CODE __attribute__((section(".highcode")))
#endif
#define __INTERRUPT __attribute__((interrupt()))
