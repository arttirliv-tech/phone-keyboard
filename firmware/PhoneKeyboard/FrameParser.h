// SPDX-License-Identifier: MIT
#pragma once
#include <stdint.h>

struct KeyFrame { uint8_t modifiers; uint8_t keys[6]; uint8_t type; };

// Fixed-size framing, independent of BLE packet boundaries. No keys emitted until validated.
class FrameParser {
  uint8_t bytes[11] = {};
  uint8_t index = 0;
public:
  void reset() { index = 0; }
  bool feed(uint8_t value, KeyFrame& result) {
    if (index == 0) { if (value == 0) index = 1; return false; }
    if ((index == 1 && value != 0xA5) || (index == 2 && value != 2 && value != 3)) {
      index = value == 0 ? 1 : 0;
      return false;
    }
    bytes[index++] = value;
    if (index != sizeof(bytes)) return false;
    index = 0;
    uint8_t checksum = 0;
    for (uint8_t i=1; i<10; i++) checksum ^= bytes[i];
    if (checksum != value) return false;
    if(bytes[2]==3){
      if(bytes[3]>7||bytes[8]||bytes[9])return false;
      for(uint8_t i=4;i<8;i++)if(bytes[i]==128)return false;
    }
    for (uint8_t i=4; bytes[2]==2 && i<10; i++) {
      uint8_t key = bytes[i];
      if (key && (key < 4 || key > 0xA4)) return false;
      if (key) for (uint8_t j=4; j<i; j++) if (key == bytes[j]) return false;
    }
    result.modifiers = bytes[3];
    result.type=bytes[2];
    for (uint8_t i=0; i<6; i++) result.keys[i] = bytes[i+4];
    return true;
  }
};

inline bool frameParserSelfTest() {
  FrameParser parser;
  KeyFrame frame = {};
  const uint8_t altF4[] = {0,0xA5,2,4,61,0,0,0,0,0,158};
  unsigned accepted = 0;
  for (uint8_t value : altF4) accepted += parser.feed(value, frame);
  if (accepted != 1 || frame.modifiers != 4 || frame.keys[0] != 61) return false;
  // Bad checksums and duplicate key usages must never produce a key press.
  for (unsigned i=0; i<sizeof(altF4); i++)
    if (parser.feed(i == 10 ? 159 : altF4[i], frame)) return false;
  const uint8_t duplicate[] = {0,0xA5,2,0,4,4,0,0,0,0,167};
  for (uint8_t value : duplicate) if (parser.feed(value, frame)) return false;
  // Header resynchronization, then a modifier-only Ctrl+Shift frame.
  const uint8_t modifiers[] = {23,0,0,0xA5,2,3,0,0,0,0,0,0,164};
  accepted = 0;
  for (uint8_t value : modifiers) accepted += parser.feed(value, frame);
  if (accepted != 1 || frame.modifiers != 3 || frame.keys[0] != 0) return false;
  parser.reset();
  for (unsigned i=0; i<5; i++) if (parser.feed(altF4[i], frame)) return false;
  parser.reset(); // Incomplete packets must be discarded on reconnect/timeouts.
  for (unsigned i=5; i<sizeof(altF4); i++) if (parser.feed(altF4[i], frame)) return false;
  uint8_t mouse[]={0,0xA5,3,1,127,129,255,1,0,0,0};
  for(uint8_t i=1;i<10;i++)mouse[10]^=mouse[i];
  accepted=0;for(uint8_t v:mouse)accepted+=parser.feed(v,frame);
  if(accepted!=1||frame.type!=3||frame.modifiers!=1||frame.keys[0]!=127||frame.keys[1]!=129)return false;
  mouse[8]=1;mouse[10]^=1;for(uint8_t v:mouse)if(parser.feed(v,frame))return false;
  return true;
}
