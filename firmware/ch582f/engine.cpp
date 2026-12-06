// SPDX-License-Identifier: MIT
#include "platform.h"
#include "FrameParser.h"
#include "HidPlan.h"
#include <stdio.h>
#include <string.h>

static FrameParser parser;
static HidPlan plan;
static uint8_t queue[256];
static uint16_t head, tail, used;
static uint8_t step;
static uint32_t nextAt, lastByteAt, lastMouseAt, reports, typed, skipped, overflow;
static bool parserOk, planOk, releaseKey = true, releaseMouse = true, wasAllowed;
static uint8_t mouseButtons;

bool pk_engine_selftest(void) { return parserOk && planOk; }
uint32_t pk_engine_overflow(void) { return overflow; }
void pk_engine_init(void) { parser = FrameParser(); plan = HidPlan(); parserOk = frameParserSelfTest(); planOk = hidPlanSelfTest(); }
void pk_engine_release(void)
{
    head = tail = used = 0; parser.reset(); plan.clear(); step = 0;
    releaseKey = releaseMouse = true; mouseButtons = 0;
}
bool pk_engine_feed(const uint8_t *bytes, uint16_t length)
{
    if (!pk_ble_authorized() || !pk_usb_ready() || pk_usb_suspended()) return false;
    if (length > sizeof(queue) - used) { overflow++; pk_engine_release(); return false; }
    for (uint16_t i = 0; i < length; ++i) { queue[head] = bytes[i]; head = (head + 1) % sizeof(queue); }
    used += length;
    return true;
}
static void status(void)
{
    if (pk_fault_pc()) {
        char fault[80]; snprintf(fault, sizeof(fault), "FAULT cause=%lu pc=%08lx\r\n", (unsigned long)pk_fault_cause(), (unsigned long)pk_fault_pc());
        pk_usb_print(fault);
    }
#ifdef PK_BLE_MANUAL
    char phase[32]; snprintf(phase, sizeof(phase), "BLE_STAGE=%u\r\n", pk_ble_stage); pk_usb_print(phase);
#endif
    char text[288];
    snprintf(text, sizeof(text), "PhoneKeyboard " PK_FW_VERSION "; protocol=4; platform=" PK_PLATFORM "; parserTest=%u; securityTest=%u; planTest=%u; reports=%lu; USB=%u; BLE=%u; typed=%lu; skipped=%lu; overflow=%lu; owner=%u; pairing=%u; bleInit=%u\r\n",
        parserOk, pk_ble_security_ok(), planOk, (unsigned long)reports,
        pk_usb_ready(), pk_ble_connected(), (unsigned long)typed, (unsigned long)skipped,
        (unsigned long)overflow, pk_ble_has_owner(), pk_ble_pairing(), pk_ble_init_error());
    pk_usb_print(text);
    if (pk_ble_init_error() == 0) pk_ble_diagnostic();
}
static void commands(void)
{
    static char line[24]; static uint8_t length; static bool dropping; static uint32_t last;
    int value;
    while ((value = pk_usb_read()) >= 0)
    {
        uint32_t now = pk_millis();
        if (now - last > 1000) { length = 0; dropping = false; }
        last = now;
        char ch = (char)value;
        if (!length && !dropping && ch == '?') { status(); continue; }
        if (!length && !dropping && ch == 'B') { pk_usb_print("PKBOOT MANUAL=BOOT_B22\r\n"); continue; }
        if (ch == '\r') continue;
        if (ch == '\n')
        {
            line[length] = 0;
#ifdef PK_BLE_MANUAL
            if (!dropping && strcmp(line, "STEP") == 0) { pk_ble_step(); status(); }
            else
#endif
            if (!dropping && strncmp(line, "PAIR ", 5) == 0 && length == 11) pk_ble_pair(line + 5);
            else if (!dropping && strcmp(line, "PAIR") == 0) pk_usb_print("PKPAIR1 ERROR=PIN_REQUIRED\r\n");
            memset(line, 0, sizeof(line)); length = 0; dropping = false;
        }
        else if (!dropping && length < sizeof(line) - 1) line[length++] = ch;
        else dropping = true;
    }
}
void pk_engine_poll(void)
{
    commands();
    const uint32_t now = pk_millis();
    bool allowed = pk_engine_selftest() && pk_ble_security_ok() && pk_ble_authorized() && pk_usb_ready() && !pk_usb_suspended();
    if (!allowed)
    {
        if (wasAllowed || used || plan.count) pk_engine_release();
        wasAllowed = false;
    }
    else wasAllowed = true;
    if (mouseButtons && now - lastMouseAt > 750) releaseMouse = true;
    if (releaseKey && pk_usb_ready() && !pk_usb_suspended())
    {
        const uint8_t released[8] = {};
        if (pk_usb_keyboard(released)) releaseKey = false;
    }
    if (releaseMouse && pk_usb_ready() && !pk_usb_suspended())
    {
        const uint8_t released[5] = {};
        if (pk_usb_mouse(released)) { releaseMouse = false; mouseButtons = 0; }
    }
    if (!allowed || releaseKey || releaseMouse) return;
    if (plan.count)
    {
        if ((int32_t)(now - nextAt) < 0) return;
        HidStep &current = plan.steps[step];
        uint8_t report[8] = { current.modifiers, 0 };
        memcpy(report + 2, current.keys, 6);
        if (!pk_usb_keyboard(report)) return;
        ++reports; nextAt = now + current.holdMs;
        if (++step == plan.count) { plan.clear(); step = 0; }
        return;
    }
    // Preserve the final key-release dwell before processing the next frame.
    if ((int32_t)(now - nextAt) < 0) return;
    if (now - lastByteAt > 1000) parser.reset();
    while (used)
    {
        uint8_t byte = queue[tail]; KeyFrame frame = {};
        tail = (tail + 1) % sizeof(queue); --used; lastByteAt = now;
        if (!parser.feed(byte, frame)) { ++skipped; continue; }
        if (frame.type == 3)
        {
            uint8_t report[5] = {frame.modifiers, frame.keys[0], frame.keys[1], frame.keys[2], frame.keys[3]};
            if (!pk_usb_mouse(report)) { ++overflow; pk_engine_release(); return; }
            mouseButtons = frame.modifiers; lastMouseAt = now; ++reports;
        }
        else { plan.build(frame); step = 0; nextAt = now; ++typed; }
        break;
    }
}
