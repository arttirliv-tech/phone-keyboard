#pragma once
#include "CH58x_common.h"
#define CH58X_BLEInit CH57X_BLEInit
#define read_csr(reg) ({ unsigned long value; __asm__ volatile ("csrr %0, " #reg : "=r"(value)); value; })
