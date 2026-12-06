// Adapted from WCH CH573EVT BLE/HAL/MCU.c and RTC.c.
// WCH SDK terms: use only with microcontrollers manufactured by WCH.
// Copyright (c) 2021 Nanjing Qinheng Microelectronics Co., Ltd.
#include "CONFIG.h"
#include "HAL.h"
#include "platform.h"

static uint8_t initError = 255;
uint8_t pk_ble_init_error(void) { return initError; }

__INTERRUPT __HIGH_CODE void RTC_IRQHandler(void)
{
    R8_RTC_FLAG_CTRL = RB_RTC_TMR_CLR | RB_RTC_TRIG_CLR;
}

void Lib_Calibration_LSI(void) { if(Calibration_LSI_FLASH() > 15) Calibration_LSI_FLASH(); if(Calibration_LSI_RAM() > 15) Calibration_LSI_RAM(); TMOS_Set32KTuneValue(Int32K_Tune_FLASH, Int32K_Tune_RAM); }
static uint32_t readFlash(uint32_t address, uint32_t words, uint32_t *out)
{
    if (address < BLE_SNV_ADDR || address + words * 4 > 0x8000) return 1;
    return EEPROM_READ(address, out, words * 4);
}
static uint32_t writeFlash(uint32_t address, uint32_t words, uint32_t *in)
{
    if (address < BLE_SNV_ADDR || address + words * 4 > 0x8000) return 1;
    uint32_t status = EEPROM_ERASE(address, words * 4);
    return status ? status : EEPROM_WRITE(address, in, words * 4);
}
uint16_t HAL_GetInterTempValue(void)
{
    uint8_t sensor = R8_TEM_SENSOR, channel = R8_ADC_CHANNEL, config = R8_ADC_CFG, touch = R8_TKEY_CFG;
    ADC_InterTSSampInit(); R8_ADC_CONVERT |= RB_ADC_START;
    while (R8_ADC_CONVERT & RB_ADC_START) { }
    uint16_t result = R16_ADC_DATA;
    R8_TEM_SENSOR = sensor; R8_ADC_CHANNEL = channel; R8_ADC_CFG = config; R8_TKEY_CFG = touch;
    return result;
}
void CH58X_BLEInit(void)
{
    bleConfig_t cfg;
    memset(&cfg, 0, sizeof(cfg));
    SysTick_Config(SysTick_LOAD_RELOAD_Msk); PFIC_DisableIRQ(SysTick_IRQn);
    cfg.MEMAddr = (uint32_t)MEM_BUF; cfg.MEMLen = BLE_MEMHEAP_SIZE;
    cfg.BufMaxLen = 27; cfg.BufNumber = 5; cfg.TxNumEvent = 1; cfg.TxPower = LL_TX_POWEER_0_DBM;
    cfg.SNVAddr = BLE_SNV_ADDR; cfg.SNVBlock = 256; cfg.SNVNum = 4;
    cfg.readFlashCB = readFlash; cfg.writeFlashCB = writeFlash;
    // USB-powered operation never sleeps. Use the high-speed BLE timer;
    // keep the calibrated internal 32 kHz RTC as the TMOS clock source.
    // CH58xBLE_LIB.h documents bit 7 as BLE HSE timer (sleep must be disabled).
    cfg.SelRTCClock = 0x81; cfg.ConnectNumber = 1;
    cfg.srandCB = SYS_GetSysTickCnt; // SDK seed only; pairing PIN comes from Android SecureRandom over USB.
    cfg.tsCB = HAL_GetInterTempValue; cfg.rcCB = Lib_Calibration_LSI;
    // The ISP routine writes two 32-bit words, including two trailing bytes.
    // cfg.MacAddr is only six bytes and need not be word aligned.
    uint32_t macWords[2];
    GetMACAddress(macWords);
    memcpy(cfg.MacAddr, macWords, sizeof(cfg.MacAddr));
    initError = !tmos_memcmp(VER_LIB, VER_FILE, strlen(VER_FILE)) ? 254 : BLE_LibInit(&cfg);
}
static uint16_t halEvents(uint8_t id, uint16_t events)
{
    if (events & SYS_EVENT_MSG)
    {
        uint8_t *message = tmos_msg_receive(id);
        if (message) tmos_msg_deallocate(message);
        return events ^ SYS_EVENT_MSG;
    }
    if (events & 1)
    {
        BLE_RegInit(); Lib_Calibration_LSI();
        tmos_start_task(id, 1, MS1_TO_SYSTEM_TIME(120000));
        return events ^ 1;
    }
    return 0;
}
void HAL_Init(void)
{
    sys_safe_access_enable(); R8_CK32K_CONFIG &= ~(RB_CLK_OSC32K_XT | RB_CLK_XT32K_PON);
    sys_safe_access_enable(); R8_CK32K_CONFIG |= RB_CLK_INT32K_PON; sys_safe_access_disable();
    Lib_Calibration_LSI(); RTC_InitTime(2020, 1, 1, 0, 0, 0); TMOS_TimerInit(0);
    uint8_t id = TMOS_ProcessEventRegister(halEvents);
    tmos_start_task(id, 1, MS1_TO_SYSTEM_TIME(120000));
}
