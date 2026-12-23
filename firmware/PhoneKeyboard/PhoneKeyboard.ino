// SPDX-License-Identifier: MIT
// Phone -> Nordic UART Service (BLE) -> USB HID keyboard.
// Requires Adafruit nRF52 Arduino core 1.7.0, S140 6.1.1.
#include <bluefruit.h>
#include <Adafruit_TinyUSB.h>
#include "FrameParser.h"
#include "HidPlan.h"
#include "OwnerSecurity.h"
OwnerSecurity ownerSecurity;
BLECharacteristic authorization("6e400005-b5a3-f393-e0a9-e50e24dcca9e");

static const uint8_t hidDescriptor[] = { TUD_HID_REPORT_DESC_KEYBOARD() };
Adafruit_USBD_HID keyboard;
static const uint8_t mouseDescriptor[]={TUD_HID_REPORT_DESC_MOUSE()};
Adafruit_USBD_HID mouse;
static bool releaseMouse=true;
static uint8_t mouseButtons=0;
static uint32_t lastMouseAt=0;
BLEUart uart(1024);
BLECharacteristic protocolVersion("6e400004-b5a3-f393-e0a9-e50e24dcca9e");
FrameParser parser;
static uint32_t lastByteAt = 0;
static bool parserOk = false;
static bool securityOk=false;
static bool planOk = false;
HidPlan plan;
static uint8_t nextStep = 0;
static uint32_t nextReportAt = 0;
static uint32_t reports = 0;

static bool emergencyRelease = true;
static uint32_t typed = 0;
static uint32_t skipped = 0;
static uint32_t overflow = 0;
static volatile bool connectionChanged = false;

static void disconnected(uint16_t handle, uint8_t reason) {
  (void) handle;
  (void) reason;
  connectionChanged = true;
}

static void connected(uint16_t handle) {
  authorization.write8(0);ownerSecurity.connected(handle);
  connectionChanged = true;
}

static void overflowed(uint16_t handle, uint16_t leftover) {
  (void) handle;
  overflow += leftover;
}

static void status() {
  Serial.print("PhoneKeyboard 0.6; protocol=4; parserTest=");
  Serial.print(parserOk);
  Serial.print("; securityTest=");Serial.print(securityOk);Serial.print("; planTest=");
  Serial.print(planOk);
  Serial.print("; reports=");
  Serial.print(reports);
  Serial.print("; USB=");
  Serial.print(TinyUSBDevice.mounted());
  Serial.print("; BLE=");
  Serial.print(Bluefruit.connected());
  Serial.print("; typed=");
  Serial.print(typed);
  Serial.print("; skipped=");
  Serial.print(skipped);
  Serial.print("; overflow=");
  Serial.print(overflow);Serial.print("; owner=");Serial.print(ownerSecurity.hasOwner());Serial.print("; pairing=");Serial.println(ownerSecurity.window());
}

void setup() {
  // Do not drive GPIOs: this prototype uses only the native USB and BLE radio.
  keyboard.setBootProtocol(HID_ITF_PROTOCOL_KEYBOARD);
  keyboard.setPollInterval(2);
  keyboard.setReportDescriptor(hidDescriptor, sizeof(hidDescriptor));
  keyboard.setStringDescriptor("PhoneKeyboard USB HID");
  keyboard.begin();
  mouse.setBootProtocol(HID_ITF_PROTOCOL_MOUSE);
  mouse.setPollInterval(2);
  mouse.setReportDescriptor(mouseDescriptor,sizeof(mouseDescriptor));
  mouse.setStringDescriptor("PhoneKeyboard USB Mouse");
  mouse.begin();
  Serial.begin(115200);
  parserOk = frameParserSelfTest();
  planOk = hidPlanSelfTest();

  Bluefruit.autoConnLed(false);
  Bluefruit.begin(1, 0);
  ownerSecurity.begin();
  Bluefruit.Security.setPairCompleteCallback([](uint16_t handle,uint8_t status){ownerSecurity.completed(handle,status);});
  Bluefruit.setName("PhoneKeyboard");
  Bluefruit.setTxPower(0);
  Bluefruit.Periph.setConnectCallback(connected);
  Bluefruit.Periph.setDisconnectCallback(disconnected);
  uart.setRxOverflowCallback(overflowed);
  uart.setPermission(SECMODE_ENC_WITH_MITM,SECMODE_ENC_WITH_MITM);uart.begin();
  // Existing UART attributes retain MITM permissions; only following metadata is open.
  uart.setPermission(SECMODE_OPEN,SECMODE_OPEN);
  protocolVersion.setProperties(CHR_PROPS_READ);
  protocolVersion.setPermission(SECMODE_OPEN, SECMODE_NO_ACCESS);
  protocolVersion.setFixedLen(3);
  protocolVersion.begin();
  const uint8_t capabilities[] = {'P','K',4};
  protocolVersion.write(capabilities, sizeof(capabilities));
  authorization.setProperties(CHR_PROPS_READ);authorization.setPermission(SECMODE_ENC_WITH_MITM,SECMODE_NO_ACCESS);authorization.setFixedLen(1);authorization.begin();authorization.write8(0);
  // Read back the actual SoftDevice table; fail closed if any security permission is wrong.
  ble_uuid_t uuid={};ble_gatts_attr_md_t md={};bool rxSecure=false;
  for(uint16_t handle=1;handle<=authorization.handles().value_handle;handle++){
    if(sd_ble_gatts_attr_get(handle,&uuid,&md)==NRF_SUCCESS&&uuid.type==uart.uuid._uuid.type&&uuid.uuid==2)rxSecure=md.write_perm.sm==1&&md.write_perm.lv>=3;
  }
  securityOk=rxSecure&&sd_ble_gatts_attr_get(authorization.handles().value_handle,&uuid,&md)==NRF_SUCCESS&&md.read_perm.lv>=3;
  securityOk=securityOk&&sd_ble_gatts_attr_get(protocolVersion.handles().value_handle,&uuid,&md)==NRF_SUCCESS&&md.read_perm.sm==1&&md.read_perm.lv==1;

  Bluefruit.Advertising.addFlags(BLE_GAP_ADV_FLAGS_LE_ONLY_GENERAL_DISC_MODE);
  Bluefruit.Advertising.addService(uart);
  Bluefruit.ScanResponse.addName();
  Bluefruit.Advertising.restartOnDisconnect(true);
  Bluefruit.Advertising.setInterval(32, 244);
  Bluefruit.Advertising.setFastTimeout(30);
  Bluefruit.Advertising.start(0);
}

void loop() {
  ownerSecurity.poll();
  bool allowed=securityOk&&Bluefruit.connected()&&ownerSecurity.authorized(Bluefruit.Connection(Bluefruit.connHandle()));
  authorization.write8(allowed?1:0);
  // USB serial is diagnostics only; it never generates keyboard events.
  if (Serial.available()) {
    static char line[16];static uint8_t length=0;static uint32_t last=0;
    char command=Serial.read();if(millis()-last>1000)length=0;last=millis();
    if(!length&&command=='?')status();else if(!length&&command=='B')enterUf2Dfu();
    else if(command=='\n'){line[length]=0;if(strcmp(line,"PAIR")==0)ownerSecurity.open();length=0;}
    else if(command!='\r'){if(length<sizeof(line)-1)line[length++]=command;else length=0;}
  }

  if (connectionChanged) {
    connectionChanged = false;
    while (uart.available()) uart.read();
    parser.reset();
    // Release even if the last connection disappeared during a key press.
    plan.clear();
    emergencyRelease = true;
    releaseMouse=true;
  }

  if (!TinyUSBDevice.mounted() || TinyUSBDevice.suspended() || !allowed) {
    while (uart.available()) uart.read();
    parser.reset();
    plan.clear();
    emergencyRelease = true;
    releaseMouse=true;
    if(TinyUSBDevice.mounted()&&!TinyUSBDevice.suspended()){
      if(keyboard.ready())keyboard.keyboardRelease(0);
      if(mouse.ready())mouse.mouseReport(0,0,0,0,0,0);
    }
    delay(1);
    return;
  }

  // A lost BLE release or a stalled sender must not leave a mouse button held.
  if(mouseButtons&&millis()-lastMouseAt>750)releaseMouse=true;
  if(releaseMouse&&mouse.ready()){
    if(mouse.mouseReport(0,0,0,0,0,0)){releaseMouse=false;mouseButtons=0;}
  }
  if (!keyboard.ready()||!mouse.ready()) {
    delay(1);
    return;
  }

  if (emergencyRelease) {
    if(keyboard.keyboardRelease(0))emergencyRelease=false;
    return;
  }
  if(plan.count) {
    if(static_cast<int32_t>(millis()-nextReportAt)<0) { delay(1);return; }
    if(nextStep==plan.count) { plan.clear();return; }
    HidStep& step=plan.steps[nextStep];
    if(keyboard.keyboardReport(0,step.modifiers,step.keys)) {
      nextStep++;reports++;nextReportAt=millis()+step.holdMs;
    }
    return;
  }

  if (!Bluefruit.connected() || !uart.available()) {
    delay(1);
    return;
  }

  if (millis() - lastByteAt > 1000) parser.reset();
  lastByteAt = millis();
  KeyFrame frame;
  if (!parser.feed(static_cast<uint8_t>(uart.read()), frame) || !parserOk || !planOk) return;
  if(frame.type==3){
    if(mouse.mouseReport(0,frame.modifiers,static_cast<int8_t>(frame.keys[0]),static_cast<int8_t>(frame.keys[1]),static_cast<int8_t>(frame.keys[2]),static_cast<int8_t>(frame.keys[3]))){mouseButtons=frame.modifiers;lastMouseAt=millis();reports++;}
  }else{plan.build(frame);nextStep=0;nextReportAt=millis();typed++;}
}
