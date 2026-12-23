// SPDX-License-Identifier: MIT
// CH58x USB register interface follows the WCH Apache-2.0 CompoundDev example.
// Composite device: keyboard, mouse, CDC ACM. USB CDC never emits HID commands.
#include "CH58x_common.h"
#include "platform.h"
#include <string.h>

static const uint8_t keyboardDescriptor[] = {
    0x05,1,0x09,6,0xA1,1,0x05,7,0x19,0xE0,0x29,0xE7,0x15,0,0x25,1,
    0x75,1,0x95,8,0x81,2,0x95,1,0x75,8,0x81,1,0x95,5,0x75,1,
    0x05,8,0x19,1,0x29,5,0x91,2,0x95,1,0x75,3,0x91,1,
    0x95,6,0x75,8,0x15,0,0x26,0xA4,0,0x05,7,0x19,0,0x2A,0xA4,0,0x81,0,0xC0
};
static const uint8_t mouseDescriptor[] = {
    0x05,1,0x09,2,0xA1,1,0x09,1,0xA1,0,0x05,9,0x19,1,0x29,3,
    0x15,0,0x25,1,0x95,3,0x75,1,0x81,2,0x95,1,0x75,5,0x81,1,
    0x05,1,0x09,0x30,0x09,0x31,0x09,0x38,0x15,0x81,0x25,0x7F,
    0x75,8,0x95,3,0x81,6,0x05,0x0C,0x0A,0x38,2,0x95,1,0x81,6,0xC0,0xC0
};
static const uint8_t deviceDescriptor[] = {
    18,1,0,2,0xEF,2,1,64,PK_USB_VID & 255,PK_USB_VID >> 8,PK_USB_PID & 255,PK_USB_PID >> 8,
    0,1,1,2,3,1
};
static const uint8_t configDescriptor[] = {
    9,2,125,0,4,1,0,0x80,50,
    9,4,0,0,1,3,1,1,0,
    9,0x21,0x11,1,0,1,0x22,sizeof(keyboardDescriptor),0,
    7,5,0x81,3,8,0,2,
    9,4,1,0,1,3,1,2,0,
    9,0x21,0x11,1,0,1,0x22,sizeof(mouseDescriptor),0,
    7,5,0x82,3,5,0,2,
    8,0x0B,2,2,2,2,1,0,
    9,4,2,0,1,2,2,1,0,
    5,0x24,0,0x10,1,
    5,0x24,1,0,3,
    4,0x24,2,2,
    5,0x24,6,2,3,
    7,5,0x84,3,8,0,16,
    9,4,3,0,2,0x0A,0,0,0,
    7,5,3,2,64,0,0,
    7,5,0x83,2,64,0,0
};
typedef char CheckConfigLength[(sizeof(configDescriptor) == 125) ? 1 : -1];

static const uint8_t language[] = {4,3,9,4};
static uint8_t manufacturer[28], product[42], serial[28];
__attribute__((aligned(4))) static uint8_t ep0[192], ep1[128], ep2[128], ep3[128];
static volatile uint8_t configured, suspended, keyBusy, mouseBusy, cdcBusy, resetPending;
static uint8_t lastKey[8], lastMouse[5], idle[2], protocol[2] = {1,1};
static uint8_t lineCoding[7] = {0,0xC2,1,0,0,0,8};
static uint8_t request, controlOut, newAddress, controlData[8];
static uint16_t remaining;
static const uint8_t *controlPtr;
static uint8_t rx[256];
static volatile uint8_t rxHead, rxTail;
static uint8_t tx[512];
static volatile uint16_t txHead, txTail;

static void stringDescriptor(uint8_t *out, const char *text)
{
    uint8_t length = 0;
    while (text[length] && length < 30) { out[2 + length * 2] = text[length]; out[3 + length * 2] = 0; ++length; }
    out[0] = length * 2 + 2; out[1] = 3;
}
static void controlPacket(void)
{
    uint8_t length = remaining > 64 ? 64 : remaining;
    if (length) { memcpy(ep0, controlPtr, length); controlPtr += length; remaining -= length; }
    R8_UEP0_T_LEN = length;
}
static void setup(void)
{
    const uint8_t type = ep0[0], recipient = type & 0x1F;
    const uint16_t value = ep0[2] | ((uint16_t)ep0[3] << 8);
    const uint16_t index = ep0[4] | ((uint16_t)ep0[5] << 8);
    const uint16_t length = ep0[6] | ((uint16_t)ep0[7] << 8);
    uint16_t size = 0;
    bool valid = true;
    request = ep0[1]; controlOut = 0; remaining = 0; controlPtr = controlData;
    memset(controlData, 0, sizeof(controlData));
    if ((type & 0x60) == 0)
    {
        switch (request)
        {
            case 6: // GET_DESCRIPTOR
                switch (value >> 8)
                {
                    case 1: controlPtr = deviceDescriptor; size = sizeof(deviceDescriptor); break;
                    case 2: controlPtr = configDescriptor; size = sizeof(configDescriptor); break;
                    case 3:
                        switch (value & 255)
                        {
                            case 0: controlPtr = language; size = sizeof(language); break;
                            case 1: controlPtr = manufacturer; size = manufacturer[0]; break;
                            case 2: controlPtr = product; size = product[0]; break;
                            case 3: controlPtr = serial; size = serial[0]; break;
                            default: valid = false;
                        }
                        break;
                    case 0x21:
                        if (index > 1) { valid = false; break; }
                        controlPtr = configDescriptor + (index == 0 ? 18 : 43); size = 9; break;
                    case 0x22:
                        if (index == 0) { controlPtr = keyboardDescriptor; size = sizeof(keyboardDescriptor); }
                        else if (index == 1) { controlPtr = mouseDescriptor; size = sizeof(mouseDescriptor); }
                        else valid = false;
                        break;
                    default: valid = false;
                }
                break;
            case 5: if (recipient != 0 || value > 127) valid = false; else newAddress = value; break;
            case 9:
                if (value > 1 || recipient != 0) { valid = false; break; }
                configured = value; resetPending = 1; keyBusy = mouseBusy = cdcBusy = 0;
                R8_UEP1_CTRL = UEP_R_RES_NAK | UEP_T_RES_NAK;
                R8_UEP2_CTRL = UEP_R_RES_NAK | UEP_T_RES_NAK;
                R8_UEP3_CTRL = UEP_R_RES_ACK | UEP_T_RES_NAK;
                R8_UEP4_CTRL = UEP_R_RES_NAK | UEP_T_RES_NAK;
                break;
            case 8: controlData[0] = configured; size = 1; break;
            case 0: size = 2; break; // GET_STATUS: bus powered, remote wake disabled.
            case 10: if (index > 3) valid = false; else size = 1; break;
            case 11: if (index > 3 || value != 0) valid = false; break;
            case 1: // CLEAR_FEATURE: endpoint halt; reset data toggle to DATA0.
                if (recipient != 2 || value != 0) { valid = false; break; }
                switch (index)
                {
                    case 0x81: R8_UEP1_CTRL = UEP_R_RES_NAK | UEP_T_RES_NAK; keyBusy = 0; break;
                    case 0x82: R8_UEP2_CTRL = UEP_R_RES_NAK | UEP_T_RES_NAK; mouseBusy = 0; break;
                    case 0x83: R8_UEP3_CTRL = (R8_UEP3_CTRL & ~(RB_UEP_T_TOG | MASK_UEP_T_RES)) | UEP_T_RES_NAK; cdcBusy = 0; break;
                    case 3: R8_UEP3_CTRL = (R8_UEP3_CTRL & ~(RB_UEP_R_TOG | MASK_UEP_R_RES)) | UEP_R_RES_ACK; break;
                    case 0x84: R8_UEP4_CTRL = UEP_R_RES_NAK | UEP_T_RES_NAK; break;
                    default: valid = false;
                }
                break;
            default: valid = false;
        }
    }
    else if ((type & 0x7F) == 0x21 && index < 2)
    {
        switch (request)
        {
            case 1: controlPtr = index ? lastMouse : lastKey; size = index ? 5 : 8; break; // GET_REPORT
            case 2: controlData[0] = idle[index]; size = 1; break;
            case 3: controlData[0] = protocol[index]; size = 1; break;
            case 9: if (index != 0 || length != 1) valid = false; else controlOut = 2; break; // LEDs
            case 10: idle[index] = value >> 8; break;
            case 11: if (value > 1) valid = false; else protocol[index] = value; break;
            default: valid = false;
        }
    }
    else if ((type & 0x7F) == 0x21 && index == 2)
    {
        switch (request)
        {
            case 0x20: if (length != 7 || type != 0x21) valid = false; else controlOut = 1; break;
            case 0x21: controlPtr = lineCoding; size = 7; break;
            case 0x22: break; // DTR/RTS, accepted without changing application security.
            default: valid = false;
        }
    }
    else valid = false;
    if (!valid)
    {
        R8_UEP0_CTRL = RB_UEP_R_TOG | RB_UEP_T_TOG | UEP_R_RES_STALL | UEP_T_RES_STALL;
        return;
    }
    remaining = size < length ? size : length;
    controlPacket();
    R8_UEP0_CTRL = RB_UEP_R_TOG | RB_UEP_T_TOG | UEP_R_RES_ACK | UEP_T_RES_ACK;
}

#ifdef PK_CH573
__HIGH_CODE
#endif
__INTERRUPT void USB_IRQHandler(void)
{
    uint8_t flags = R8_USB_INT_FG;
    if (flags & RB_UIF_BUS_RST)
    {
        configured = suspended = keyBusy = mouseBusy = cdcBusy = 0;
        rxHead = rxTail = 0; txHead = txTail = 0; resetPending = 1;
        protocol[0] = protocol[1] = 1; idle[0] = idle[1] = 0;
        memset(lastKey, 0, sizeof(lastKey)); memset(lastMouse, 0, sizeof(lastMouse));
        R8_USB_DEV_AD = 0;
        R8_UEP0_CTRL = UEP_R_RES_ACK | UEP_T_RES_NAK;
        R8_UEP1_CTRL = R8_UEP2_CTRL = R8_UEP4_CTRL = UEP_R_RES_NAK | UEP_T_RES_NAK;
        R8_UEP3_CTRL = UEP_R_RES_ACK | UEP_T_RES_NAK;
        // A reset invalidates any transfer/suspend flags captured with it.
        R8_USB_INT_FG = flags;
        return;
    }
    if (flags & RB_UIF_TRANSFER)
    {
        uint8_t token = R8_USB_INT_ST;
        if (token & RB_UIS_SETUP_ACT) setup();
        else switch (token & (MASK_UIS_TOKEN | MASK_UIS_ENDP))
        {
            case UIS_TOKEN_IN:
                if (request == 5) { R8_USB_DEV_AD = newAddress; R8_UEP0_CTRL = UEP_R_RES_ACK | UEP_T_RES_NAK; }
                else { controlPacket(); R8_UEP0_CTRL ^= RB_UEP_T_TOG; }
                break;
            case UIS_TOKEN_OUT:
                if (controlOut == 1 && R8_USB_RX_LEN == 7) memcpy(lineCoding, ep0, 7);
                controlOut = 0;
                R8_UEP0_CTRL = (R8_UEP0_CTRL ^ RB_UEP_R_TOG) | UEP_T_RES_ACK;
                R8_UEP0_T_LEN = 0;
                break;
            case UIS_TOKEN_IN | 1:
                R8_UEP1_CTRL = ((R8_UEP1_CTRL ^ RB_UEP_T_TOG) & ~MASK_UEP_T_RES) | UEP_T_RES_NAK; keyBusy = 0; break;
            case UIS_TOKEN_IN | 2:
                R8_UEP2_CTRL = ((R8_UEP2_CTRL ^ RB_UEP_T_TOG) & ~MASK_UEP_T_RES) | UEP_T_RES_NAK; mouseBusy = 0; break;
            case UIS_TOKEN_IN | 3:
                R8_UEP3_CTRL = ((R8_UEP3_CTRL ^ RB_UEP_T_TOG) & ~MASK_UEP_T_RES) | UEP_T_RES_NAK; cdcBusy = 0; break;
            case UIS_TOKEN_OUT | 3:
                if (token & RB_UIS_TOG_OK)
                {
                    uint8_t length = R8_USB_RX_LEN;
                    if ((uint8_t)(rxTail - rxHead - 1) >= length)
                        for (uint8_t i = 0; i < length; ++i) { rx[rxHead] = ep3[i]; ++rxHead; }
                    R8_UEP3_CTRL ^= RB_UEP_R_TOG;
                }
                break;
            case UIS_TOKEN_IN | 4:
                R8_UEP4_CTRL = ((R8_UEP4_CTRL ^ RB_UEP_T_TOG) & ~MASK_UEP_T_RES) | UEP_T_RES_NAK; break;
        }
        R8_USB_INT_FG = RB_UIF_TRANSFER;
    }
    if (flags & RB_UIF_SUSPEND)
    {
        suspended = (R8_USB_MIS_ST & RB_UMS_SUSPEND) != 0;
        if (suspended) resetPending = 1;
        R8_USB_INT_FG = RB_UIF_SUSPEND;
    }
}

void pk_usb_init(void)
{
    uint32_t macWords[2]; uint8_t *mac = (uint8_t *)macWords;
    char id[13]; const char hex[] = "0123456789ABCDEF";
    if (pk_fault_pc()) memset(macWords, 0, sizeof(macWords));
    else GetMACAddress(macWords);
    for (uint8_t i = 0; i < 6; ++i) { id[i*2] = hex[mac[i] >> 4]; id[i*2+1] = hex[mac[i] & 15]; }
    id[12] = 0;
    stringDescriptor(manufacturer, "PhoneKeyboard"); stringDescriptor(product, PK_USB_PRODUCT); stringDescriptor(serial, id);
    pEP0_RAM_Addr = ep0; pEP1_RAM_Addr = ep1; pEP2_RAM_Addr = ep2; pEP3_RAM_Addr = ep3;
    USB_DeviceInit();
    // Manual toggles are used consistently; do not combine with RB_UEP_AUTO_TOG.
    R8_UEP1_CTRL = R8_UEP2_CTRL = R8_UEP4_CTRL = UEP_R_RES_NAK | UEP_T_RES_NAK;
    R8_UEP3_CTRL = UEP_R_RES_ACK | UEP_T_RES_NAK;
    PFIC_EnableIRQ(USB_IRQn);
}
bool pk_usb_ready(void) { return configured != 0; }
bool pk_usb_suspended(void) { return suspended != 0; }
bool pk_usb_keyboard(const uint8_t report[8])
{
    if (!configured || suspended || keyBusy) return false;
    memcpy(lastKey, report, 8); memcpy(ep1 + 64, report, 8); keyBusy = 1;
    DevEP1_IN_Deal(8); return true;
}
bool pk_usb_mouse(const uint8_t report[5])
{
    if (!configured || suspended || mouseBusy) return false;
    memcpy(lastMouse, report, 5); memcpy(ep2 + 64, report, 5); mouseBusy = 1;
    DevEP2_IN_Deal(protocol[1] == 0 ? 3 : 5); return true;
}
int pk_usb_read(void)
{
    if (rxHead == rxTail) return -1;
    uint8_t byte = rx[rxTail]; ++rxTail; return byte;
}
void pk_usb_print(const char *text)
{
    uint16_t size = strlen(text);
    if (!configured || size > ((txTail - txHead - 1) & 511)) return;
    while (*text) { tx[txHead] = *text++; txHead = (txHead + 1) & 511; }
}
void pk_usb_poll(void)
{
    if (resetPending) { resetPending = 0; pk_engine_release(); }
    if (!configured || suspended || cdcBusy || txHead == txTail) return;
    uint8_t length = 0;
    while (length < 64 && txHead != txTail) { ep3[64 + length++] = tx[txTail]; txTail = (txTail + 1) & 511; }
    cdcBusy = 1; DevEP3_IN_Deal(length);
}
