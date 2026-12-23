// SPDX-License-Identifier: MIT
#pragma once
#include <stdint.h>
#include <stdbool.h>
#ifdef __cplusplus
extern "C" {
#endif
#ifdef PK_CH573
#define PK_FW_VERSION "0.5.0-ch573f.1"
#define PK_PLATFORM "ch573f"
#define PK_USB_PRODUCT "PhoneKeyboard CH573F"
#else
#define PK_FW_VERSION "0.5.0-ch582f.2"
#define PK_PLATFORM "ch582f"
#define PK_USB_PRODUCT "PhoneKeyboard CH582F"
#endif
#define PK_PROTOCOL 4
#define PK_USB_VID 0x1A86
#define PK_USB_PID 0x8040
// WCH SDK development VID/PID; product string distinguishes this firmware.
uint32_t pk_millis(void);
void pk_fault_boot(void);
uint32_t pk_fault_pc(void);
uint32_t pk_fault_cause(void);
extern volatile uint32_t pk_start_phase;
#ifdef PK_BLE_MANUAL
extern volatile uint8_t pk_ble_stage;
void pk_ble_step(void);
#endif
void pk_usb_init(void);
void pk_usb_poll(void);
bool pk_usb_ready(void);
bool pk_usb_suspended(void);
bool pk_usb_keyboard(const uint8_t report[8]);
bool pk_usb_mouse(const uint8_t report[5]);
void pk_usb_print(const char *text);
int pk_usb_read(void);
void pk_ble_init(void);
void pk_ble_poll(void);
void pk_ble_diagnostic(void);
bool pk_ble_connected(void);
bool pk_ble_authorized(void);
bool pk_ble_security_ok(void);
uint8_t pk_ble_init_error(void);
bool pk_ble_has_owner(void);
bool pk_ble_pairing(void);
void pk_ble_pair(const char *pin);
void pk_engine_init(void);
void pk_engine_poll(void);
bool pk_engine_feed(const uint8_t *bytes, uint16_t length);
void pk_engine_release(void);
uint32_t pk_engine_overflow(void);
bool pk_engine_selftest(void);
#ifdef __cplusplus
}
#endif
