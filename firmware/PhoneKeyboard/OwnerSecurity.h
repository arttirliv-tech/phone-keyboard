// SPDX-License-Identifier: MIT
#pragma once
#include <Adafruit_LittleFS.h>
#include <InternalFileSystem.h>
using namespace Adafruit_LittleFS_Namespace;

// Ownership is separate from the SDK bond cache. A cached key is not itself authorization.
class OwnerSecurity {
  uint8_t owner[7]={};bool owned=false;uint32_t until=0;
  volatile uint16_t paired=BLE_CONN_HANDLE_INVALID;
  bool same(ble_gap_addr_t address){return owned&&owner[0]==address.addr_type&&memcmp(owner+1,address.addr,6)==0;}
  bool persist(ble_gap_addr_t address){
    uint8_t record[9]={0x51,address.addr_type};memcpy(record+2,address.addr,6);record[8]=0xA7;for(uint8_t i=0;i<8;i++)record[8]^=record[i];
    InternalFS.remove("/pkowner.tmp");File file(InternalFS);if(!file.open("/pkowner.tmp",FILE_O_WRITE))return false;
    bool ok=file.write(record,sizeof(record))==sizeof(record);file.close();
    if(!ok||!InternalFS.rename("/pkowner.tmp","/pkowner"))return false;
    owner[0]=address.addr_type;memcpy(owner+1,address.addr,6);owned=true;return true;
  }
  bool randomPin(char* pin){uint32_t random=0;for(uint8_t attempt=0;attempt<50;attempt++){if(sd_rand_application_vector_get(reinterpret_cast<uint8_t*>(&random),sizeof(random))==NRF_SUCCESS){snprintf(pin,7,"%06lu",static_cast<unsigned long>(random%1000000));return true;}delay(1);}return false;}
  void close(){until=0;char hidden[7];if(randomPin(hidden))Bluefruit.Security.setPIN(hidden);}
public:
  void begin(){
    InternalFS.begin();File file(InternalFS);uint8_t record[9];
    if(file.open("/pkowner",FILE_O_READ)){if(file.read(record,sizeof(record))==sizeof(record)){uint8_t checksum=0xA7;for(uint8_t i=0;i<8;i++)checksum^=record[i];if(record[0]==0x51&&record[8]==checksum){owner[0]=record[1];memcpy(owner+1,record+2,6);owned=true;}}file.close();}
    Bluefruit.Security.setIOCaps(true,false,false);Bluefruit.Security.setMITM(true);close();
  }
  bool window(){return until&&static_cast<int32_t>(until-millis())>0;}
  bool hasOwner(){return owned;}
  bool known(BLEConnection* conn){if(!conn)return false;bond_keys_t keys;return conn->loadBondKey(&keys)&&same(keys.peer_id.id_addr_info);}
  bool authenticated(BLEConnection* conn){if(!conn||!conn->connected())return false;ble_gap_conn_sec_t security={};return sd_ble_gap_conn_sec_get(conn->handle(),&security)==NRF_SUCCESS&&security.sec_mode.sm==1&&security.sec_mode.lv>=3&&security.encr_key_size==16;}
  bool authorized(BLEConnection* conn){return authenticated(conn)&&conn->bonded()&&same(conn->getPeerAddr());}
  void connected(uint16_t handle){paired=BLE_CONN_HANDLE_INVALID;if(!window()&&!known(Bluefruit.Connection(handle)))Bluefruit.disconnect(handle);}
  void completed(uint16_t handle,uint8_t status){if(status==BLE_GAP_SEC_STATUS_SUCCESS)paired=handle;}
  void open(){
    char pin[7];if(!randomPin(pin)){Serial.println("PKPAIR1 ERROR=RNG");return;}
    if(Bluefruit.connected())Bluefruit.disconnect(Bluefruit.connHandle());
    paired=BLE_CONN_HANDLE_INVALID;until=millis()+60000;Bluefruit.Security.setPIN(pin);
    Serial.print("PKPAIR1 PIN=");Serial.print(pin);Serial.println(" TIMEOUT=60");
  }
  void poll(){
    BLEConnection* conn=Bluefruit.connected()?Bluefruit.Connection(Bluefruit.connHandle()):nullptr;
    if(paired!=BLE_CONN_HANDLE_INVALID){uint16_t handle=paired;
      if(conn&&conn->handle()==handle){ble_gap_conn_sec_mode_t mode=conn->getSecureMode();
        if(window()&&mode.lv<3)return;paired=BLE_CONN_HANDLE_INVALID;
        if(window()&&authenticated(conn)&&conn->bonded()){
          ble_gap_addr_t previous={};previous.addr_type=owner[0];memcpy(previous.addr,owner+1,6);bool had=owned;ble_gap_addr_t current=conn->getPeerAddr();
          if(persist(current)){if(had&&(previous.addr_type!=current.addr_type||memcmp(previous.addr,current.addr,6)))bond_remove_key(BLE_GAP_ROLE_PERIPH,&previous);close();Serial.println("PKPAIR1 OK");}
          else{conn->removeBondKey();Bluefruit.disconnect(handle);Serial.println("PKPAIR1 ERROR=STORAGE");}
        }else if(!authorized(conn)){conn->removeBondKey();Bluefruit.disconnect(handle);}
      }
    }
    if(until&&!window()){close();if(conn&&!authorized(conn))Bluefruit.disconnect(conn->handle());Serial.println("PKPAIR1 EXPIRED");}
  }
};

