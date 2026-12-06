// SPDX-License-Identifier: MIT
#include "CONFIG.h"
#include "platform.h"
#include <stddef.h>
#include <stdio.h>
#include <string.h>

// Owner journal occupies two dedicated DataFlash pages. WCH bonds use 0x7C00..0x8000.
typedef struct {
    uint32_t magic, generation;
    uint8_t identity[6], ltk[16], reserved[2];
    uint32_t checksum;
} OwnerRecord;
static OwnerRecord owner;
static uint8_t ownerSlot = 1;
static bool owned, securityOk, storageOk, pairingOpen, bondSaved;
static uint32_t pairingUntil, pin, connectionAt, candidateUntil;
static uint16_t connection = INVALID_CONNHANDLE, candidate = INVALID_CONNHANDLE;
static uint8_t taskId;
static uint8_t peerAddress[6], peerType;
static uint8_t lastEvent, lastEventStatus, lastReason, lastPairState, lastPairStatus;
static uint16_t connections, disconnections, versionReads, authReads;
static uint16_t interval, latency, timeout;

void pk_ble_diagnostic(void)
{
    char line[224];
    snprintf(line, sizeof(line), "PKBLE connects=%u disconnects=%u event=%u eventStatus=%u reason=%u pairState=%u pairStatus=%u versionReads=%u authReads=%u interval=%u latency=%u timeout=%u\r\n",
        connections, disconnections, lastEvent, lastEventStatus, lastReason,
        lastPairState, lastPairStatus, versionReads, authReads, interval, latency, timeout);
    pk_usb_print(line);
}

static uint32_t crc32(const void *data, uint16_t length)
{
    const uint8_t *bytes = data; uint32_t crc = ~0u;
    while (length--) { crc ^= *bytes++; for (uint8_t i=0; i<8; ++i) crc = (crc >> 1) ^ (0xEDB88320u & (0u-(crc & 1u))); }
    return ~crc;
}
static bool validRecord(const OwnerRecord *record)
{
    return record->magic == 0x314F4B50 && record->reserved[0] == 0 && record->reserved[1] == 0 &&
        record->checksum == crc32(record, offsetof(OwnerRecord, checksum));
}
static void loadOwner(void)
{
    OwnerRecord a, b;
    bool readA = EEPROM_READ(0, &a, sizeof(a)) == 0, readB = EEPROM_READ(256, &b, sizeof(b)) == 0;
    storageOk = readA && readB;
    bool va = readA && validRecord(&a), vb = readB && validRecord(&b);
    if (va || vb)
    {
        ownerSlot = vb && (!va || (int32_t)(b.generation-a.generation) > 0) ? 1 : 0;
        owner = ownerSlot ? b : a; owned = true;
    }
}
static bool saveOwner(const uint8_t *identity, const uint8_t *ltk)
{
    OwnerRecord next = {0}, check;
    next.magic = 0x314F4B50; next.generation = owned ? owner.generation + 1 : 1;
    memcpy(next.identity, identity, 6); memcpy(next.ltk, ltk, 16);
    next.checksum = crc32(&next, offsetof(OwnerRecord, checksum));
    uint8_t slot = ownerSlot ^ 1;
    if (EEPROM_ERASE(slot * 256, 256) || EEPROM_WRITE(slot * 256, &next, sizeof(next)) ||
        EEPROM_READ(slot * 256, &check, sizeof(check)) || memcmp(&next, &check, sizeof(next)) || !validRecord(&check)) return false;
    owner = next; ownerSlot = slot; owned = true;
    return true;
}

typedef struct { bool found; uint8_t flags; bool hasKey; encParams_t key; uint8_t address[6]; } LinkSnapshot;
static LinkSnapshot snapshot;
static void inspectLink(linkDBItem_t *link)
{
    if (link->connectionHandle != connection) return;
    snapshot.found = true; snapshot.flags = link->stateFlags;
    memcpy(snapshot.address, link->addr, 6);
    if (link->pEncParams) { snapshot.hasKey = true; snapshot.key = *link->pEncParams; }
}
static bool secureLink(void)
{
    memset(&snapshot, 0, sizeof(snapshot));
    if (connection == INVALID_CONNHANDLE) return false;
    linkDB_PerformFunc(inspectLink);
    const uint8_t required = LINK_CONNECTED | LINK_AUTHENTICATED | LINK_ENCRYPTED | LINK_BOUND;
    return snapshot.found && (snapshot.flags & required) == required && snapshot.hasKey && snapshot.key.keySize == 16;
}
static bool currentBond(gapBondRec_t *out)
{
    // Match the active encryption key, not a potentially rotating Bluetooth address.
    // The identity in this same NV record is stable across Android RPA changes.
    for (uint8_t index=0; index<4; ++index)
    {
        gapBondRec_t record; gapBondLTK_t key;
        if (tmos_snv_read(mainRecordNvID(index), sizeof(record), &record) == SUCCESS &&
            tmos_snv_read(localLTKNvID(index), sizeof(key), &key) == SUCCESS && key.keySize == 16 &&
            memcmp(key.LTK, snapshot.key.ltk, 16) == 0)
        { *out = record; return true; }
    }
    return false;
}
bool pk_ble_connected(void) { return connection != INVALID_CONNHANDLE; }
bool pk_ble_pairing(void) { return pairingOpen && (int32_t)(pairingUntil - pk_millis()) > 0; }
bool pk_ble_has_owner(void) { return owned; }
bool pk_ble_security_ok(void) { return securityOk && storageOk; }
bool pk_ble_authorized(void)
{
    gapBondRec_t record;
    return pk_ble_security_ok() && owned && secureLink() && currentBond(&record) &&
        memcmp(record.publicAddr, owner.identity, 6) == 0 && memcmp(snapshot.key.ltk, owner.ltk, 16) == 0;
}
static void pairMode(uint8_t mode)
{
    if (GAPBondMgr_SetParameter(GAPBOND_PERI_PAIRING_MODE, 1, &mode) != SUCCESS) securityOk = false;
}
static void closePairing(void)
{
    pairingOpen = false; pin = 0; candidate = INVALID_CONNHANDLE; bondSaved = false;
    pairMode(GAPBOND_PAIRING_MODE_NO_PAIRING);
}
static void pruneBonds(void)
{
    if (!owned) { GAPBondMgr_SetParameter(GAPBOND_ERASE_ALLBONDS, 0, NULL); return; }
    for (uint8_t index=0; index<4; ++index)
    {
        gapBondRec_t record;
        if (tmos_snv_read(mainRecordNvID(index), sizeof(record), &record) != SUCCESS || !memcmp(record.publicAddr, owner.identity, 6)) continue;
        uint8_t address[7]; memcpy(address + 1, record.publicAddr, 6);
        // Bond NV does not expose address type; the API checks both type and address.
        for (address[0] = 0; address[0] < 2; ++address[0]) GAPBondMgr_SetParameter(GAPBOND_ERASE_SINGLEBOND, sizeof(address), address);
    }
}
void pk_ble_pair(const char *digits)
{
    uint32_t value = 0;
    for (uint8_t i=0; i<6; ++i)
    {
        if (digits[i] < '0' || digits[i] > '9') { pk_usb_print("PKPAIR1 ERROR=PIN_FORMAT\r\n"); return; }
        value = value * 10 + digits[i] - '0';
    }
    if (digits[6] || !pk_ble_security_ok()) { pk_usb_print("PKPAIR1 ERROR=SECURITY\r\n"); return; }
    closePairing(); pk_engine_release();
    if (pk_ble_connected()) GAPRole_TerminateLink(connection);
    pruneBonds();
    uint8_t count = 0;
    if (GAPBondMgr_GetParameter(GAPBOND_BOND_COUNT, &count) != SUCCESS || count >= 4)
    { pk_usb_print("PKPAIR1 ERROR=STORAGE_FULL\r\n"); return; }
    pin = value;
    if (GAPBondMgr_SetParameter(GAPBOND_PERI_DEFAULT_PASSCODE, sizeof(pin), &pin) != SUCCESS)
    { pk_usb_print("PKPAIR1 ERROR=SECURITY\r\n"); return; }
    pairingOpen = true; pairingUntil = pk_millis() + 60000;
    pairMode(GAPBOND_PAIRING_MODE_WAIT_FOR_REQ);
    char reply[48]; snprintf(reply, sizeof(reply), "PKPAIR1 PIN=%06lu TIMEOUT=60\r\n", (unsigned long)pin);
    pk_usb_print(reply); memset(reply, 0, sizeof(reply));
}

#define UUID128(n) {0x9E,0xCA,0xDC,0x24,0x0E,0xE5,0xA9,0xE0,0x93,0xF3,0xA3,0xB5,n,0,0x40,0x6E}
static const uint8_t serviceUuid[16] = UUID128(1), rxUuid[16] = UUID128(2), txUuid[16] = UUID128(3),
    versionUuid[16] = UUID128(4), authUuid[16] = UUID128(5);
static const gattAttrType_t service = {16, serviceUuid};
static uint8_t rxProperties = GATT_PROP_WRITE | GATT_PROP_WRITE_NO_RSP, txProperties = GATT_PROP_NOTIFY,
    readProperties = GATT_PROP_READ, dummy, version[3] = {'P','K',PK_PROTOCOL};
static gattCharCfg_t txConfig[1];
static gattAttribute_t attributes[] = {
    {{2, primaryServiceUUID}, GATT_PERMIT_READ, 0, (uint8_t *)&service},
    {{2, characterUUID}, GATT_PERMIT_READ, 0, &rxProperties},
    {{16, rxUuid}, GATT_PERMIT_WRITE | GATT_PERMIT_AUTHEN_WRITE | GATT_PERMIT_ENCRYPT_WRITE, 0, &dummy},
    {{2, characterUUID}, GATT_PERMIT_READ, 0, &txProperties},
    {{16, txUuid}, 0, 0, &dummy},
    {{2, clientCharCfgUUID}, GATT_PERMIT_READ | GATT_PERMIT_WRITE | GATT_PERMIT_AUTHEN_READ | GATT_PERMIT_AUTHEN_WRITE, 0, (uint8_t *)txConfig},
    {{2, characterUUID}, GATT_PERMIT_READ, 0, &readProperties},
    {{16, versionUuid}, GATT_PERMIT_READ, 0, version},
    {{2, characterUUID}, GATT_PERMIT_READ, 0, &readProperties},
    {{16, authUuid}, GATT_PERMIT_READ | GATT_PERMIT_AUTHEN_READ | GATT_PERMIT_ENCRYPT_READ, 0, &dummy}
};
static bStatus_t readAttribute(uint16_t handle, gattAttribute_t *attr, uint8_t *value,
    uint16_t *length, uint16_t offset, uint16_t maxLength, uint8_t method)
{
    (void)handle; (void)method;
    if (offset) return ATT_ERR_ATTR_NOT_LONG;
    if (attr == &attributes[7]) { ++versionReads; *length = maxLength < 3 ? maxLength : 3; memcpy(value, version, *length); return SUCCESS; }
    if (attr == &attributes[9])
    {
        ++authReads;
        if (!secureLink()) return ATT_ERR_INSUFFICIENT_AUTHEN;
        *length = maxLength ? 1 : 0; if (*length) *value = pk_ble_authorized() ? 1 : 0; return SUCCESS;
    }
    return ATT_ERR_ATTR_NOT_FOUND;
}
static bStatus_t writeAttribute(uint16_t handle, gattAttribute_t *attr, uint8_t *value,
    uint16_t length, uint16_t offset, uint8_t method)
{
    if (handle != connection || !pk_ble_authorized()) return ATT_ERR_INSUFFICIENT_AUTHOR;
    if (offset || method == ATT_PREPARE_WRITE_REQ) return ATT_ERR_ATTR_NOT_LONG;
    if (attr == &attributes[2]) return pk_engine_feed(value, length) ? SUCCESS : ATT_ERR_INSUFFICIENT_RESOURCES;
    if (attr == &attributes[5]) return GATTServApp_ProcessCCCWriteReq(handle, attr, value, length, offset, GATT_CLIENT_CFG_NOTIFY);
    return ATT_ERR_WRITE_NOT_PERMITTED;
}
static gattServiceCBs_t serviceCallbacks = {readAttribute, writeAttribute, NULL};
static void passcode(uint8_t *address, uint16_t handle, uint8_t inputs, uint8_t outputs)
{
    (void)address; (void)inputs; (void)outputs;
    GAPBondMgr_PasscodeRsp(handle, pk_ble_pairing() ? SUCCESS : SMP_PAIRING_FAILED_NOT_SUPPORTED, pin);
}
static void paired(uint16_t handle, uint8_t state, uint8_t status)
{
    if (handle != connection) return;
    lastPairState = state; lastPairStatus = status;
    if (status != SUCCESS) { candidate = INVALID_CONNHANDLE; bondSaved = false; pk_engine_release(); return; }
    if (pk_ble_pairing() && (state == GAPBOND_PAIRING_STATE_COMPLETE || state == GAPBOND_PAIRING_STATE_BOND_SAVED))
    {
        candidate = handle; candidateUntil = pk_millis() + 3000;
        if (state == GAPBOND_PAIRING_STATE_BOND_SAVED) bondSaved = true;
    }
}
static void stateChanged(gapRole_States_t state, gapRoleEvent_t *event)
{
    (void)state;
    if (!event) return;
    lastEvent = event->gap.opcode; lastEventStatus = event->gap.hdr.status;
    if (event->gap.opcode == GAP_LINK_ESTABLISHED_EVENT && event->gap.hdr.status == SUCCESS)
    {
        ++connections;
        interval = event->linkCmpl.connInterval;
        latency = event->linkCmpl.connLatency;
        timeout = event->linkCmpl.connTimeout;
        connection = event->linkCmpl.connectionHandle; peerType = event->linkCmpl.devAddrType;
        memcpy(peerAddress, event->linkCmpl.devAddr, 6); connectionAt = pk_millis();
        candidate = INVALID_CONNHANDLE; bondSaved = false; pk_engine_release();
    }
    else if (event->gap.opcode == GAP_LINK_TERMINATED_EVENT)
    {
        ++disconnections; lastReason = event->linkTerminate.reason;
        connection = candidate = INVALID_CONNHANDLE; bondSaved = false;
        GATTServApp_InitCharCfg(INVALID_CONNHANDLE, txConfig); pk_engine_release();
        uint8_t advertise = TRUE; GAPRole_SetParameter(GAPROLE_ADVERT_ENABLED, 1, &advertise);
    }
}
static gapBondCBs_t bondCallbacks = {passcode, paired};
static gapRolesCBs_t roleCallbacks = {stateChanged, NULL, NULL};
static uint16_t events(uint8_t id, uint16_t pending)
{
    if (pending & SYS_EVENT_MSG)
    {
        uint8_t *message = tmos_msg_receive(id); if (message) tmos_msg_deallocate(message);
        return pending ^ SYS_EVENT_MSG;
    }
    if (pending & 1)
    {
        if (GAPRole_PeripheralStartDevice(id, &bondCallbacks, &roleCallbacks) != SUCCESS) securityOk = false;
        return pending ^ 1;
    }
    return 0;
}
static bool parameter(uint16_t id, uint8_t value) { return GAPBondMgr_SetParameter(id, 1, &value) == SUCCESS; }
void pk_ble_init(void)
{
    loadOwner();
    securityOk = crc32("123456789", 9) == 0xCBF43926;
    securityOk &= parameter(GAPBOND_PERI_MITM_PROTECTION, TRUE);
    securityOk &= parameter(GAPBOND_PERI_IO_CAPABILITIES, GAPBOND_IO_CAP_DISPLAY_ONLY);
    securityOk &= parameter(GAPBOND_PERI_BONDING_ENABLED, TRUE);
    securityOk &= parameter(GAPBOND_PERI_KEY_DIST_LIST, 0x33);
    securityOk &= parameter(GAPBOND_KEYSIZE, 16);
    securityOk &= parameter(GAPBOND_ERASE_AUTO, FALSE);
    securityOk &= parameter(GAPBOND_BOND_AUTO, TRUE);
    securityOk &= parameter(GAPBOND_AUTO_SYNC_RL, TRUE);
    closePairing();
    uint8_t advertise = TRUE;
    uint16_t min = 6, max = 24, advInterval = 80;
    uint8_t advertising[21] = {2,GAP_ADTYPE_FLAGS,GAP_ADTYPE_FLAGS_GENERAL | GAP_ADTYPE_FLAGS_BREDR_NOT_SUPPORTED,17,GAP_ADTYPE_128BIT_COMPLETE};
    memcpy(advertising + 5, serviceUuid, 16);
    uint8_t response[] = {14,GAP_ADTYPE_LOCAL_NAME_COMPLETE,'P','h','o','n','e','K','e','y','b','o','a','r','d'};
    GAPRole_SetParameter(GAPROLE_ADVERT_ENABLED, 1, &advertise);
    GAPRole_SetParameter(GAPROLE_ADVERT_DATA, sizeof(advertising), advertising);
    GAPRole_SetParameter(GAPROLE_SCAN_RSP_DATA, sizeof(response), response);
    GAPRole_SetParameter(GAPROLE_MIN_CONN_INTERVAL, 2, &min); GAPRole_SetParameter(GAPROLE_MAX_CONN_INTERVAL, 2, &max);
    GAP_SetParamValue(TGAP_DISC_ADV_INT_MIN, advInterval); GAP_SetParamValue(TGAP_DISC_ADV_INT_MAX, advInterval);
    GGS_SetParameter(GGS_DEVICE_NAME_ATT, 13, "PhoneKeyboard");
    GGS_AddService(GATT_ALL_SERVICES); GATTServApp_AddService(GATT_ALL_SERVICES);
    GATTServApp_InitCharCfg(INVALID_CONNHANDLE, txConfig);
    securityOk &= GATTServApp_RegisterService(attributes, GATT_NUM_ATTRS(attributes), 16, &serviceCallbacks) == SUCCESS;
    securityOk &= (attributes[2].permissions & GATT_PERMIT_AUTHEN_WRITE) != 0 && (attributes[9].permissions & GATT_PERMIT_AUTHEN_READ) != 0;
    taskId = TMOS_ProcessEventRegister(events); tmos_set_event(taskId, 1);
}
void pk_ble_poll(void)
{
    if (pairingOpen && !pk_ble_pairing())
    {
        closePairing(); pk_usb_print("PKPAIR1 EXPIRED\r\n");
        if (pk_ble_connected() && !pk_ble_authorized()) GAPRole_TerminateLink(connection);
    }
    if (candidate != INVALID_CONNHANDLE && bondSaved && pk_ble_pairing())
    {
        gapBondRec_t record;
        if (candidate == connection && secureLink() && currentBond(&record))
        {
            if (saveOwner(record.publicAddr, snapshot.key.ltk)) { closePairing(); pruneBonds(); pk_usb_print("PKPAIR1 OK\r\n"); }
            else { closePairing(); GAPRole_TerminateLink(connection); pk_usb_print("PKPAIR1 ERROR=STORAGE\r\n"); }
        }
        else if ((int32_t)(pk_millis() - candidateUntil) > 0)
        { closePairing(); GAPRole_TerminateLink(connection); pk_usb_print("PKPAIR1 ERROR=BOND_STORAGE\r\n"); }
    }
    if (pk_ble_connected() && !pk_ble_pairing() && pk_millis() - connectionAt > 12000 && !pk_ble_authorized())
        GAPRole_TerminateLink(connection);
}
