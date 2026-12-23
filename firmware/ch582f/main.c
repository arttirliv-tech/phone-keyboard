// SPDX-License-Identifier: MIT
#include "CONFIG.h"
#include "HAL.h"
#include "platform.h"

__attribute__((aligned(4))) uint32_t MEM_BUF[BLE_MEMHEAP_SIZE / 4];
static volatile uint32_t milliseconds;
#ifdef PK_BLE_MANUAL
volatile uint8_t pk_ble_stage;
void pk_ble_step(void)
{
    switch (pk_ble_stage) {
        case 0: pk_ble_stage = 1; CH58X_BLEInit(); pk_ble_stage = 2; break;
        case 2: if (pk_ble_init_error()) break; pk_ble_stage = 3; HAL_Init(); pk_ble_stage = 4; break;
        case 4: pk_ble_stage = 5; GAPRole_PeripheralInit(); pk_ble_stage = 6; break;
        case 6: pk_ble_stage = 7; pk_ble_init(); pk_ble_stage = 8; break;
    }
}
#endif
__INTERRUPT __HIGH_CODE void TMR3_IRQHandler(void)
{
    if (TMR3_GetITFlag(TMR0_3_IT_CYC_END)) { TMR3_ClearITFlag(TMR0_3_IT_CYC_END); ++milliseconds; }
}
uint32_t pk_millis(void) { return milliseconds; }
int main(void)
{
    pk_fault_boot();
    pk_start_phase = 1;
    SetSysClock(CLK_SOURCE_PLL_60MHz);
    TMR3_TimerInit(FREQ_SYS / 1000);
    TMR3_ITCfg(ENABLE, TMR0_3_IT_CYC_END);
    PFIC_EnableIRQ(TMR3_IRQn);
    pk_start_phase = 2; pk_usb_init();
    pk_start_phase = 3;
    pk_engine_init();
#ifndef PK_USB_ONLY
#ifndef PK_CH573
    // WCH library exports complete interrupt entry points (they end in mret).
    // Install them directly; a C interrupt wrapper would create a second stack frame.
    extern void BB_IRQLibHandler(void), LLE_IRQLibHandler(void);
    extern uint32_t _highcode_vma_start;
    uint32_t *vectors = &_highcode_vma_start;
    if (!pk_fault_pc()) {
        vectors[BLEB_IRQn] = (uint32_t)BB_IRQLibHandler;
        vectors[BLEL_IRQn] = (uint32_t)LLE_IRQLibHandler;
    }
#endif
#ifndef PK_BLE_MANUAL
    if (!pk_fault_pc()) {
        pk_start_phase = 4; CH58X_BLEInit();
        if (pk_ble_init_error() == 0) {
            pk_start_phase = 5; HAL_Init();
            pk_start_phase = 6; GAPRole_PeripheralInit();
            pk_start_phase = 7; pk_ble_init();
        }
    }
#endif
#endif
    // USB diagnostics remain available even when the BLE library refuses initialization.
    for (;;) {
#ifndef PK_USB_ONLY
        if (!pk_fault_pc() && pk_ble_init_error() == 0
#ifdef PK_BLE_MANUAL
            && pk_ble_stage == 8
#endif
        ) { TMOS_SystemProcess(); pk_ble_poll(); }
#endif
        pk_usb_poll(); pk_engine_poll();
    }
}
