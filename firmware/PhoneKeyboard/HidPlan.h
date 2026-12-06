// SPDX-License-Identifier: MIT
#pragma once
#include "FrameParser.h"

struct HidStep { uint8_t modifiers; uint8_t keys[6]; uint16_t holdMs; };

// Press modifiers in order and release in reverse order, like a physical keyboard.
// Especially important for modifier-only hotkeys that are recognized on key-up.
class HidPlan {
  void add(uint8_t mods,const uint8_t* keys,uint16_t hold) {
    HidStep& step=steps[count++];step.modifiers=mods;step.holdMs=hold;
    for(uint8_t i=0;i<6;i++)step.keys[i]=keys?keys[i]:0;
  }
public:
  HidStep steps[18];uint8_t count=0;
  void clear() { count=0; }
  void build(const KeyFrame& frame) {
    clear();uint8_t mods=0;bool hasKeys=false;
    for(uint8_t key:frame.keys)hasKeys|=key!=0;
    // Keep Shift last so both Ctrl+Shift and Alt+Shift release Shift first.
    const uint8_t order[]={0,2,3,1,4,6,7,5};
    for(uint8_t bit:order)if(frame.modifiers&(1u<<bit)) {
      mods|=1u<<bit;add(mods,nullptr,8);
    }
    if(hasKeys) { add(mods,frame.keys,24);add(mods,nullptr,8); }
    else if(count)steps[count-1].holdMs=40;
    for(int position=7;position>=0;position--) { uint8_t bit=order[position];if(mods&(1u<<bit)) {
      mods&=~(1u<<bit);add(mods,nullptr,8);
    }}
    if(!count)add(0,nullptr,8);
  }
};

inline bool hidPlanSelfTest() {
  HidPlan plan;KeyFrame frame={};frame.modifiers=3;plan.build(frame);
  if(plan.count!=4)return false;
  const uint8_t ctrlShift[]={1,3,1,0};
  for(uint8_t i=0;i<4;i++)if(plan.steps[i].modifiers!=ctrlShift[i]||plan.steps[i].keys[0])return false;
  if(plan.steps[1].holdMs<40)return false;
  frame.modifiers=6;plan.build(frame);
  const uint8_t altShift[]={4,6,4,0};
  for(uint8_t i=0;i<4;i++)if(plan.steps[i].modifiers!=altShift[i])return false;
  frame.modifiers=4;frame.keys[0]=43;plan.build(frame); // Alt+Tab
  if(plan.count!=4||plan.steps[0].modifiers!=4||plan.steps[0].keys[0]
    ||plan.steps[1].keys[0]!=43||plan.steps[2].keys[0]||plan.steps[2].modifiers!=4
    ||plan.steps[3].modifiers)return false;
  frame.modifiers=0;frame.keys[0]=4;plan.build(frame);
  if(plan.count!=2||plan.steps[0].keys[0]!=4||plan.steps[1].keys[0])return false;
  frame.modifiers=255;plan.build(frame); // Largest plan must fit and end fully released.
  if(plan.count!=18||plan.steps[17].modifiers||plan.steps[17].keys[0])return false;
  // Every modifier mask must finish released and fit the app's pacing budget.
  for(unsigned mask=0;mask<256;mask++) {
    frame.modifiers=mask;frame.keys[0]=4;plan.build(frame);
    uint16_t total=0;unsigned bits=0;
    for(unsigned bit=0;bit<8;bit++)bits+=(mask>>bit)&1;
    for(uint8_t i=0;i<plan.count;i++)total+=plan.steps[i].holdMs;
    if(total!=32+16*bits||plan.steps[plan.count-1].modifiers||plan.steps[plan.count-1].keys[0])return false;
  }
  return true;
}
