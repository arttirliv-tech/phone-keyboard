// SPDX-License-Identifier: MIT
#include "CH58x_common.h"
#include "platform.h"

typedef struct { uint32_t magic, cause, pc, phase; } FaultRecord;
static volatile FaultRecord retained __attribute__((section(".noinit")));
static uint32_t lastCause, lastPc;
volatile uint32_t pk_start_phase;

void pk_fault_boot(void)
{
    if (retained.magic == 0x504B4641) { lastCause = retained.cause; lastPc = retained.pc; }
    retained.magic = 0;
}
uint32_t pk_fault_pc(void) { return lastPc; }
uint32_t pk_fault_cause(void) { return lastCause; }
__INTERRUPT __HIGH_CODE void HardFault_Handler(void)
{
    retained.cause = read_csr(0x342);
    retained.pc = read_csr(0x341);
    retained.phase = pk_start_phase;
    retained.magic = 0x504B4641;
    sys_safe_access_enable();
    R8_RST_WDOG_CTRL |= RB_SOFTWARE_RESET;
    sys_safe_access_disable();
    while (1) { }
}
